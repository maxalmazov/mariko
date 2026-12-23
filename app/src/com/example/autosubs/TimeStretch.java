package com.example.autosubs;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Изменение длительности звука без изменения высоты (WSOLA). Вход/выход: 44.1 кГц стерео s16le. */
public final class TimeStretch {
    private TimeStretch() {}

    /** Растягивает/сжимает in в out так, чтобы длина стала outFrames. Возвращает out. */
    public static void stretch(File in, File out, long outFrames, Cancel cancel) throws IOException {
        stretch(in, 0, in.length() / 4, out, outFrames, cancel);
    }

    /** То же для отрезка файла: srcFrames кадров, начиная с кадра from. */
    static void stretch(File in, long from, long srcFrames, File out, long outFrames, Cancel cancel) throws IOException {
        int L = (int) srcFrames;
        short[] x = new short[L * 2];
        try (RandomAccessFile r = new RandomAccessFile(in, "r")) {
            r.seek(from * 4);
            byte[] b = new byte[1 << 16];
            int p = 0;
            while (p < x.length) {
                int n = 0;
                while (n < b.length) {   // отсчёт не должен разорваться на границе чтения
                    int k = r.read(b, n, b.length - n);
                    if (k < 0) break;
                    n += k;
                }
                if (n < 2) break;
                for (int i = 0; i + 1 < n && p < x.length; i += 2) x[p++] = (short) ((b[i] & 0xFF) | (b[i + 1] << 8));
            }
        }
        int M = (int) outFrames;
        short[] y = stretch(x, L, M, cancel);
        try (BufferedOutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            byte[] b = new byte[y.length * 2];
            for (int i = 0; i < y.length; i++) {
                b[i * 2] = (byte) y[i];
                b[i * 2 + 1] = (byte) (y[i] >> 8);
            }
            os.write(b);
        }
    }

    /** Чистая функция для тестов: x — стерео чередованием, L кадров на входе, M на выходе. */
    public static short[] stretch(short[] x, int L, int M, Cancel cancel) throws IOException {
        short[] y = new short[M * 2];
        if (L < 16 || M < 16) return y;
        final int N = 1764, Hs = N / 2, D = 441;
        double ratio = L / (double) M;
        float[] win = new float[N];
        for (int i = 0; i < N; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * (i + 0.5) / N));
        float[] acc = new float[M * 2 + N * 2];
        float[] mono = new float[L];
        for (int i = 0; i < L; i++) mono[i] = (x[i * 2] + x[i * 2 + 1]) * 0.5f;

        int prev = 0;     // позиция предыдущего выбранного окна во входе
        boolean first = true;
        int count = 0;
        for (long o = 0; o < M; o += Hs, count++) {
            if ((count & 63) == 0 && cancel != null) cancel.check();
            int t = (int) Math.round(o * ratio);
            int pos;
            if (first) {
                pos = Math.max(0, Math.min(L - 1, t));
                first = false;
            } else {
                int ref = prev + Hs;   // что естественно продолжало бы прошлое окно
                int best = t;
                if (ref + N <= L && t - D >= 0) {
                    double bc = -1e30;
                    int lo = Math.max(0, t - D), hi = Math.min(L - N, t + D);
                    for (int c = lo; c <= hi; c += 2) {
                        double s = 0;
                        for (int k = 0; k < N; k += 4) s += mono[c + k] * mono[ref + k];
                        if (s > bc) { bc = s; best = c; }
                    }
                }
                pos = Math.max(0, Math.min(L - 1, best));
            }
            prev = pos;
            for (int k = 0; k < N; k++) {
                int si = pos + k;
                if (si >= L) break;
                int di = (int) o + k;
                if (di >= M) break;
                float w = win[k];
                acc[di * 2] += x[si * 2] * w;
                acc[di * 2 + 1] += x[si * 2 + 1] * w;
            }
        }
        for (int i = 0; i < M * 2; i++) {
            int s = Math.round(acc[i]);
            y[i] = (short) Math.max(-32768, Math.min(32767, s));
        }
        return y;
    }
}
