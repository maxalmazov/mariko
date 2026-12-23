package com.example.autosubs;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/**
 * Скорость звука. Вход и выход: 44.1 кГц стерео s16le. Высота голоса прежняя (WSOLA). Скорость может меняться по ходу: место во входе для каждого кадра выхода даёт Warp.
 * Файлы читаются по кускам: длина записи памяти не требует.
 */
public final class TimeStretch {
    private TimeStretch() {}

    /** Какой кадр входа (дробный) звучит в кадре выхода. Не убывает. */
    interface Warp { double at(double outFrame); }

    /** Растягивает/сжимает in в out так, чтобы длина стала outFrames. */
    public static void stretch(File in, File out, long outFrames, Cancel cancel) throws IOException {
        stretch(in, 0, in.length() / 4, out, outFrames, cancel);
    }

    /** То же для отрезка файла: srcFrames кадров, начиная с кадра from. */
    static void stretch(File in, long from, long srcFrames, File out, long outFrames, Cancel cancel) throws IOException {
        final double ratio = srcFrames / (double) outFrames;
        run(in, from, srcFrames, out, outFrames, o -> o * ratio, cancel);
    }

    static void run(File in, long from, long srcFrames, File out, long outFrames, Warp w, Cancel cancel) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(in, "r"); BufferedOutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            Input x = new Input(r, from, srcFrames);
            wsola(x, srcFrames, outFrames, w, os, cancel);
        }
    }

    /** Чистая функция для тестов: x — стерео чередованием, L кадров на входе, M на выходе. */
    public static short[] stretch(short[] x, int L, int M, Cancel cancel) throws IOException {
        final double ratio = L / (double) M;
        return run(x, L, M, o -> o * ratio, cancel);
    }

    static short[] run(short[] x, int L, int M, Warp w, Cancel cancel) throws IOException {
        java.io.ByteArrayOutputStream os = new java.io.ByteArrayOutputStream(M * 4);
        Input in = new Input(x, L);
        wsola(in, L, M, w, os, cancel);
        byte[] b = os.toByteArray();
        short[] y = new short[M * 2];
        for (int i = 0; i < y.length; i++) y[i] = (short) ((b[i * 2] & 0xFF) | (b[i * 2 + 1] << 8));
        return y;
    }

    /** Окно во вход: держит в памяти только нужное место. */
    private static final class Input {
        private final RandomAccessFile f;
        private final long from, len;
        private byte[] raw;
        short[] buf;
        /** Кадр входа, с которого начинается buf. */
        long base;
        private int have;

        Input(RandomAccessFile f, long from, long len) { this.f = f; this.from = from; this.len = len; }

        Input(short[] all, int len) { f = null; from = 0; this.len = len; buf = all; have = len; }

        /** Кадры [a, b) есть в buf; за концом записи — тишина. */
        void need(long a, long b) throws IOException {
            if (f == null || (buf != null && a >= base && b <= base + have)) return;
            int cap = (int) Math.max(1 << 16, (b - a) * 2);
            if (buf == null || buf.length < cap * 2) {
                buf = new short[cap * 2];
                raw = new byte[cap * 4];
            }
            base = a;
            have = buf.length / 2;
            int want = (int) Math.max(0, Math.min(have, len - a)) * 4, got = 0;
            f.seek((from + a) * 4);
            while (got < want) {
                int k = f.read(raw, got, want - got);
                if (k < 0) break;
                got += k;
            }
            got -= got % 4;
            for (int i = 0; i < got / 2; i++) buf[i] = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
            java.util.Arrays.fill(buf, got / 2, buf.length, (short) 0);
        }

        float mono(long i) {
            int k = (int) (i - base) * 2;
            return (buf[k] + buf[k + 1]) * 0.5f;
        }
    }

    private static void put(OutputStream os, float v, byte[] b, int at) {
        int s = Math.max(-32768, Math.min(32767, Math.round(v)));
        b[at] = (byte) s;
        b[at + 1] = (byte) (s >> 8);
    }

    private static final int N = 1764, HS = N / 2, D = 441;

    private static void wsola(Input x, long L, long M, Warp w, OutputStream os, Cancel cancel) throws IOException {
        if (L < 16 || M < 16) {
            os.write(new byte[(int) (M * 4)]);
            return;
        }
        float[] win = new float[N];
        for (int i = 0; i < N; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / N));
        float[] acc = new float[N * 2], ref = new float[N];   // окна перекрываются наполовину: первая половина acc уже готова
        byte[] ob = new byte[HS * 4];
        long prev = 0;     // позиция предыдущего выбранного окна во входе
        int count = 0;
        for (long o = 0; o < M; o += HS, count++) {
            if ((count & 63) == 0 && cancel != null) cancel.check();
            long t = Math.round(w.at(o)), pos;
            if (o == 0) {
                pos = Math.max(0, Math.min(L - 1, t));
            } else {
                long r = prev + HS, best = t;   // r — что естественно продолжало бы прошлое окно
                if (r + N <= L && t - D >= 0) {
                    x.need(r, r + N);
                    for (int k = 0; k < N; k += 4) ref[k] = x.mono(r + k);
                    double bc = -1e30;
                    long lo = Math.max(0, t - D), hi = Math.min(L - N, t + D);
                    if (lo <= hi) x.need(lo, hi + N);
                    for (long c = lo; c <= hi; c += 2) {
                        double s = 0;
                        for (int k = 0; k < N; k += 4) s += x.mono(c + k) * ref[k];
                        if (s > bc) { bc = s; best = c; }
                    }
                }
                pos = Math.max(0, Math.min(L - 1, best));
            }
            prev = pos;
            int n = (int) Math.min(N, L - pos);
            x.need(pos, pos + n);
            int at = (int) (pos - x.base) * 2;
            for (int k = 0; k < n; k++) {
                acc[k * 2] += x.buf[at + k * 2] * win[k];
                acc[k * 2 + 1] += x.buf[at + k * 2 + 1] * win[k];
            }
            int ready = (int) Math.min(HS, M - o);
            for (int i = 0; i < ready * 2; i++) put(os, acc[i], ob, i * 2);
            os.write(ob, 0, ready * 4);
            System.arraycopy(acc, HS * 2, acc, 0, HS * 2);
            java.util.Arrays.fill(acc, HS * 2, N * 2, 0f);
        }
    }
}
