package com.example.autosubs;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

public final class AudioDecoder {
    private AudioDecoder() {}

    /** Гарантирует, что у клипа есть PCM-файл нужной длины (с учётом скорости). */
    public static void ensureClipPcm(Context c, Clip clip, Cancel cancel) throws IOException {
        if (!clip.hasAudio) return;
        if (clip.pcm != null && clip.pcm.exists()) return;
        File f = new File(c.getCacheDir(), "clip_" + clip.id + ".pcm");
        boolean fast = Math.abs(clip.speed - 1f) > 0.005f;
        long srcFrames = fast ? Math.round(clip.frames() * (double) clip.speed) : clip.frames();
        File tmp = fast ? new File(c.getCacheDir(), "clip_" + clip.id + ".src") : f;
        long n = decodeToFile(c, clip.uri, tmp, clip.srcStartUs, srcFrames, true, cancel);
        if (n < 0) {
            clip.hasAudio = false;
            tmp.delete();
            return;
        }
        if (fast) {
            TimeStretch.stretch(tmp, f, clip.frames(), cancel);
            tmp.delete();
        }
        clip.pcm = f;
    }

    /** PCM звуковой дорожки: весь файл или отрезок, если она обрезана. */
    public static void ensureAudioPcm(Context c, AudioItem a, Cancel cancel) throws IOException {
        if (a.pcm != null && a.pcm.exists()) return;
        if (a.ranged()) {
            // дорожка или окошко с обрезкой либо скоростью: берём нужный отрезок звука, при скорости растягиваем
            File ft = new File(c.getCacheDir(), "audio_" + a.id + "_" + a.inUs + "_" + a.durUs + "_" + Math.round(a.speed * 100) + ".pcm");
            long srcFrames = a.srcSpanUs() * Resampler.OUT_RATE / 1000000L;
            boolean fast = Math.abs(a.speed - 1f) > 0.005f;
            File tmp = fast ? new File(ft.getPath() + ".src") : ft;
            long n = decodeToFile(c, a.uri, tmp, a.inUs, srcFrames, true, cancel);
            if (n > 0 && fast) {
                TimeStretch.stretch(tmp, ft, a.durUs * Resampler.OUT_RATE / 1000000L, cancel);
                tmp.delete();
            }
            if (n > 0) a.pcm = ft;
            return;
        }
        File f = new File(c.getCacheDir(), "audio_" + a.id + ".pcm");
        long n = decodeToFile(c, a.uri, f, -1, false, cancel);
        if (n > 0) {
            a.pcm = f;
            a.durUs = n * 1000000L / Resampler.OUT_RATE;
            if (!a.video) a.srcDurUs = a.durUs;   // точная длина вместо заявленной в файле
        }
    }

    /**
     * Декодирует первую аудиодорожку в 44.1 кГц стерео s16le.
     * @param maxFrames лимит кадров (-1 — без лимита)
     * @param pad       дополнить тишиной до maxFrames
     * @return число кадров или -1, если звуковой дорожки нет
     */
    public static long decodeToFile(Context c, Uri uri, File out, long maxFrames, boolean pad, Cancel cancel)
            throws IOException {
        return decodeRaw(c, uri, out, 0, maxFrames, pad, cancel, null, null);
    }

    /** То же, но с началом не с нуля: берётся отрезок файла, начиная с startUs. */
    public static long decodeToFile(Context c, Uri uri, File out, long startUs, long maxFrames, boolean pad, Cancel cancel)
            throws IOException {
        return decodeToFile(c, uri, out, startUs, maxFrames, pad, cancel, null);
    }

    /** Отрезок исходного файла для SoundStore: без дополнения тишиной, конец файла — конец данных. */
    static long decodeSpan(Context c, Uri uri, File out, long startUs, long frames, Cancel cancel, SoundStore.Part part) throws IOException {
        if (startUs > 0) return decodeToFile(c, uri, out, startUs, frames, false, cancel, part);
        return decodeRaw(c, uri, out, 0, frames, false, cancel, new long[]{-1}, part);   // звук, начинающийся позже картинки, остаётся на своём месте
    }

    private static long decodeToFile(Context c, Uri uri, File out, long startUs, long maxFrames, boolean pad, Cancel cancel, SoundStore.Part part)
            throws IOException {
        if (startUs <= 0) return decodeRaw(c, uri, out, 0, maxFrames, pad, cancel, null, part);
        File raw = new File(out.getPath() + ".raw");
        long[] first = {-1};
        final long margin = 2L * Resampler.OUT_RATE;
        try {
            long n = decodeRaw(c, uri, raw, startUs, maxFrames < 0 ? -1 : maxFrames + margin, false, cancel, first, part);
            if (n < 0) return -1;
            long skip = Math.max(0, (startUs - Math.max(0, first[0])) * Resampler.OUT_RATE / 1000000L);
            long want = maxFrames < 0 ? Long.MAX_VALUE : maxFrames;
            long written = 0;
            try (java.io.InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(raw), 1 << 16);
                 OutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
                long toSkip = skip * 4;
                while (toSkip > 0) {
                    long k = in.skip(toSkip);
                    if (k <= 0) break;
                    toSkip -= k;
                }
                byte[] b = new byte[1 << 16];
                while (written < want) {
                    int r = in.read(b, 0, (int) Math.min(b.length, (want - written) * 4));
                    if (r <= 0) break;
                    r -= r % 4;
                    os.write(b, 0, r);
                    written += r / 4;
                }
                if (pad && maxFrames >= 0 && written < maxFrames) {
                    byte[] zeros = new byte[1 << 16];
                    long left = (maxFrames - written) * 4;
                    while (left > 0) {
                        int k = (int) Math.min(left, zeros.length);
                        os.write(zeros, 0, k);
                        left -= k;
                    }
                    written = maxFrames;
                }
            }
            return written;
        } finally {
            raw.delete();
        }
    }

    private static final byte[] ZERO = new byte[4];

    /** Весь звук файла (не больше maxFrames кадров) в поток. −1 — звука нет. */
    static long decodeTo(Context c, Uri uri, OutputStream os, long maxFrames, Cancel cancel) throws IOException {
        return decodeRaw(c, uri, os, 0, maxFrames, false, cancel, new long[]{-1}, null);
    }

    private static long decodeRaw(Context c, Uri uri, File out, long startUs, long maxFrames, boolean pad, Cancel cancel, long[] firstPts, SoundStore.Part part)
            throws IOException {
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            return decodeRaw(c, uri, os, startUs, maxFrames, pad, cancel, firstPts, part);
        }
    }

    private static long decodeRaw(Context c, Uri uri, OutputStream os, long startUs, long maxFrames, boolean pad, Cancel cancel, long[] firstPts, SoundStore.Part part)
            throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(c, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0) return -1;
            ex.selectTrack(track);
            if (startUs > 0) ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            try {
                dec = Media.openDecoder(fmt, null);
            } catch (Throwable t) {
                return -1;   // звук в формате, который телефон не декодирует: считаем, что звука нет
            }
            dec.start();

            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int enc = AudioFormat.ENCODING_PCM_16BIT;

            Resampler rs = new Resampler(os, maxFrames);
            rs.setSourceRate(rate);
            boolean full = false;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            while (!outDone && !full) {
                cancel.check();
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    enc = of.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ? of.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                    rs.setSourceRate(rate);
                } else if (oi >= 0) {
                    if (info.size > 0) {
                        if (firstPts != null && firstPts[0] < 0) {
                            firstPts[0] = info.presentationTimeUs;
                            if (startUs <= 0) for (long z = Math.min(info.presentationTimeUs, 60_000_000L) * Resampler.OUT_RATE / 1000000L; z > 0; z--) os.write(ZERO);
                        }
                        if (part != null && maxFrames > 0) part.on(Math.min(1f, rs.written / (float) maxFrames));
                        ByteBuffer ob = dec.getOutputBuffer(oi);
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.LITTLE_ENDIAN);
                        if (!feed(rs, ob, ch, enc)) full = true;
                    }
                    dec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            rs.flush();
            long written = rs.written;
            if (pad && maxFrames >= 0 && written < maxFrames) {
                byte[] zeros = new byte[1 << 16];
                long left = (maxFrames - written) * 4;
                while (left > 0) {
                    int n = (int) Math.min(left, zeros.length);
                    os.write(zeros, 0, n);
                    left -= n;
                }
                written = maxFrames;
            }
            return written;
        } finally {
            try {
                if (dec != null) {
                    dec.stop();
                    dec.release();
                }
            } catch (Throwable ignored) {
            }
            ex.release();
        }
    }

    private static boolean feed(Resampler rs, ByteBuffer ob, int ch, int enc) throws IOException {
        if (ch < 1) ch = 1;
        if (enc == AudioFormat.ENCODING_PCM_FLOAT) {
            FloatBuffer fb = ob.asFloatBuffer();
            while (fb.remaining() >= ch) {
                float l = fb.get() * 32768f;
                float r = l;
                if (ch >= 2) r = fb.get() * 32768f;
                for (int k = 2; k < ch; k++) fb.get();
                if (!rs.push(l, r)) return false;
            }
        } else {
            ShortBuffer sb = ob.asShortBuffer();
            while (sb.remaining() >= ch) {
                float l = sb.get();
                float r = l;
                if (ch >= 2) r = sb.get();
                for (int k = 2; k < ch; k++) sb.get();
                if (!rs.push(l, r)) return false;
            }
        }
        return true;
    }
}
