package com.example.autosubs;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Огибающие звука для таймлайна. Считаются в одном фоновом потоке, по одному разу на файл,
 * хранятся в памяти (ограниченный кэш) и на диске (переживают перезапуск). Отрисовка ничего не ждёт.
 */
final class Waveform {
    private Waveform() {}

    private static Context app;
    static volatile Runnable onUpdate;
    private static final BudgetCache<String, WaveData> MEM = new BudgetCache<>(24, 8L << 20, WaveData::bytes);
    // тип — Map: у самого ConcurrentHashMap keySet() до Android 10 другой, и приложение падало при запуске
    private static final java.util.Map<String, Future<?>> LOADING = new ConcurrentHashMap<>();
    /** Файлы без звука или с ошибкой: не пытаемся заново в этом запуске. */
    private static final Set<String> NONE = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "waveform");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    static void init(Context c) { app = c.getApplicationContext(); }

    /** Готовая огибающая или null (тогда запускает расчёт). Безопасно звать из onDraw. */
    static WaveData get(Uri uri) {
        if (uri == null || app == null) return null;
        final String k = uri.toString();
        WaveData w = MEM.get(k);
        if (w != null || NONE.contains(k)) return w;
        LOADING.computeIfAbsent(k, key -> POOL.submit(() -> {
            try {
                WaveData d = load(uri, key);
                if (d == null) NONE.add(key);
                else {
                    MEM.put(key, d);
                    Runnable u = onUpdate;
                    if (u != null) u.run();
                }
            } catch (Throwable t) {
                NONE.add(key);
            } finally {
                LOADING.remove(key);
            }
        }));
        return null;
    }

    /** Отменить расчёт для файлов, которых больше нет в проекте. */
    static void retain(Set<String> uris) {
        live = new java.util.HashSet<>(uris);
        trimDisk();
        for (String k : LOADING.keySet()) {
            if (!uris.contains(k)) {
                Future<?> f = LOADING.remove(k);
                if (f != null) f.cancel(true);
            }
        }
    }

    /** Файлы открытого проекта. */
    private static volatile Set<String> live = java.util.Collections.emptySet();
    private static volatile boolean trimmed;

    /** Чистит папку один раз за запуск и после каждого нового файла. Проект ещё не открыт — не трогаем ничего. */
    private static void trimDisk() {
        if (trimmed || app == null || live.isEmpty()) return;
        trimmed = true;
        POOL.submit(() -> {
            Set<String> keep = new java.util.HashSet<>();
            for (String u : live) {
                keep.add(fileName(u));
                keep.add(BeatStore.fileName(u));
            }
            DiskTrim.run(new File(app.getFilesDir(), "wave"), keep);
        });
    }

    static String fileName(String key) { return "w" + Integer.toHexString(key.hashCode()) + "_" + key.length() + ".bin"; }

    static void trim() { MEM.trimToFraction(0f); }

    private static File diskFile(String key) {
        File d = new File(app.getFilesDir(), "wave");
        d.mkdirs();
        return new File(d, fileName(key));
    }

    private static WaveData load(Uri uri, String key) throws Exception {
        File f = diskFile(key);
        if (f.isFile() && f.length() > 0) {
            f.setLastModified(System.currentTimeMillis());   // пользуются — значит, не давний
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0, n;
                while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            }
            return new WaveData(b);
        }
        byte[] base = decode(uri);
        if (base == null) return null;
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(base);
        }
        tmp.renameTo(f);
        trimmed = false;
        trimDisk();
        return new WaveData(base);
    }

    /** Пики по 10 мс через аппаратный/программный декодер. null — в файле нет звука. */
    private static byte[] decode(Uri uri) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            if ("file".equals(uri.getScheme())) ex.setDataSource(uri.getPath());
            else ex.setDataSource(app, uri, null);
            int t = Media.track(ex, "audio/");
            if (t < 0) return null;
            ex.selectTrack(t);
            MediaFormat f = ex.getTrackFormat(t);
            long dur = f.containsKey(MediaFormat.KEY_DURATION) ? f.getLong(MediaFormat.KEY_DURATION) : 0;
            int[] peaks = new int[(int) Math.max(16, Math.min(6L * 3600 * 100, dur / WaveData.BUCKET_US + 2))];
            int used = 0;
            dec = Media.openDecoder(f, null);
            dec.start();
            int sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int enc = 2;   // 16 бит
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long idle = System.currentTimeMillis();
            while (!outDone) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                if (System.currentTimeMillis() - idle > 15000) break;   // декодер завис — что успели, то покажем
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(5000);
                    if (ii >= 0) {
                        int n = ex.readSampleData(dec.getInputBuffer(ii), 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(bi, 5000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) enc = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    continue;
                }
                if (oi < 0) continue;
                idle = System.currentTimeMillis();
                if (bi.size > 0) {
                    ByteBuffer ob = dec.getOutputBuffer(oi);
                    ob.position(bi.offset);
                    ob.limit(bi.offset + bi.size);
                    ob.order(ByteOrder.LITTLE_ENDIAN);
                    long first = bi.presentationTimeUs * sr / 1_000_000L;
                    boolean flt = enc == 4;   // ENCODING_PCM_FLOAT
                    int frames = bi.size / ((flt ? 4 : 2) * ch);
                    for (int i = 0; i < frames; i++) {
                        int m = 0;
                        for (int c = 0; c < ch; c++) {
                            int v = flt ? (int) (Math.abs(ob.getFloat()) * 32767) : Math.abs((int) ob.getShort());
                            if (v > m) m = v;
                        }
                        int b = (int) ((first + i) * 100 / sr);
                        if (b < 0) continue;
                        if (b >= peaks.length) {
                            if (b >= 6 * 3600 * 100) break;
                            peaks = java.util.Arrays.copyOf(peaks, Math.max(b + 1, peaks.length * 3 / 2));
                        }
                        if (m > peaks[b]) peaks[b] = m;
                        if (b + 1 > used) used = b + 1;
                    }
                }
                dec.releaseOutputBuffer(oi, false);
                if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
            }
            byte[] out = new byte[Math.max(1, used)];
            for (int i = 0; i < out.length; i++) out[i] = WaveData.level(peaks[i] / 32767.0);
            return out;
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Throwable ignored) { }
                try { dec.release(); } catch (Throwable ignored) { }
            }
            ex.release();
        }
    }
}
