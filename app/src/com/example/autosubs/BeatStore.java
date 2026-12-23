package com.example.autosubs;

import android.content.Context;
import android.net.Uri;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Доли музыкальных файлов: считаются в фоне по одному, хранятся на диске. Отрисовка ничего не ждёт. */
final class BeatStore {
    private BeatStore() { }

    /** Десяти минут достаточно, дальше доли не ищем. */
    private static final int MAX = 600 * Beats.RATE;

    private static Context app;
    private static final Map<String, long[]> MEM = new ConcurrentHashMap<>();
    private static final Map<String, Cancel> LOADING = new ConcurrentHashMap<>();
    private static final long[] NONE = new long[0];
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "beats");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    static void init(Context c) { app = c.getApplicationContext(); }

    /** Готовые доли или пустой список (тогда запускает расчёт). Безопасно звать из onDraw. */
    static long[] get(final Uri u) {
        if (u == null || app == null) return NONE;
        final String k = u.toString();
        long[] b = MEM.get(k);
        if (b != null) return b;
        final Cancel c = new Cancel();
        if (LOADING.putIfAbsent(k, c) != null) return NONE;
        POOL.submit(() -> {
            try {
                c.check();
                MEM.put(k, load(u, k, c));
                Runnable r = Waveform.onUpdate;
                if (r != null) r.run();
            } catch (java.util.concurrent.CancellationException ignored) {
            } catch (Throwable t) {
                MEM.put(k, NONE);   // не читается — в этом запуске больше не пробуем
                PerfMon.event("Доли музыки: " + t);
            } finally {
                LOADING.remove(k, c);
            }
        });
        return NONE;
    }

    /** Отменить расчёт для файлов, которых больше нет в проекте. */
    static void retain(Set<String> uris) {
        for (Map.Entry<String, Cancel> e : LOADING.entrySet()) if (!uris.contains(e.getKey())) {
            e.getValue().flag = true;
            LOADING.remove(e.getKey(), e.getValue());
        }
        MEM.keySet().retainAll(uris);
    }

    static String fileName(String key) { return "beats2_" + Integer.toHexString(key.hashCode()) + "_" + key.length() + ".bin"; }

    private static long[] load(Uri u, String key, Cancel c) throws Exception {
        File d = new File(app.getFilesDir(), "wave");
        d.mkdirs();
        // номер способа в имени: посчитанное по-старому не подхватится
        File f = new File(d, fileName(key));
        if (f.isFile()) try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new FileInputStream(f)))) {
            f.setLastModified(System.currentTimeMillis());
            long[] r = new long[in.readInt()];
            for (int i = 0; i < r.length; i++) r[i] = in.readLong();
            return r;
        } catch (java.io.IOException broken) {
            f.delete();
        }
        Mono m = new Mono();
        if (AudioDecoder.decodeTo(app, u, m, MAX * 4L, c) < 0) return NONE;
        long[] r = Beats.detect(m.x, m.n, c);
        File t = new File(f.getPath() + ".tmp");
        try (DataOutputStream o = new DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(t)))) {
            o.writeInt(r.length);
            for (long v : r) o.writeLong(v);
        }
        t.renameTo(f);
        return r;
    }

    /** 44.1 кГц стерео → 11025 Гц моно в память. */
    static final class Mono extends OutputStream {
        float[] x = new float[60 * Beats.RATE];
        int n;
        private int at, lo, sum;

        @Override public void write(int b) {
            if ((at & 1) == 0) lo = b & 0xFF;
            else sum += (short) (lo | b << 8);
            if (++at < 16) return;   // четыре стереокадра — один отсчёт
            if (n == x.length) x = java.util.Arrays.copyOf(x, n * 2);
            x[n++] = sum / (8f * 32768f);
            at = sum = 0;
        }

        @Override public void write(byte[] b, int off, int len) { for (int i = 0; i < len; i++) write(b[off + i]); }
    }
}
