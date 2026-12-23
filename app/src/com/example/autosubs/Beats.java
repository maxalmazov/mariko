package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * Доли музыки: рост спектра (onset), темп из автокорреляции, затем сетка, которая идёт за самыми сильными ударами.
 * Числа — как в версии для iPhone. Чистая Java — проверяется тестом.
 */
final class Beats {
    private Beats() {}

    static final int RATE = 11025;
    private static final int FRAME = 1024, HOP = 256;
    private static final double FPS = RATE / (double) HOP;
    /** Столько пропущенных подряд долей ещё считаем паузой в ритме, дальше — музыка кончилась или сменилась. */
    private static final int MISS = 8;

    /** Моменты долей, мкс. x — моно 11025 Гц. */
    static long[] detect(float[] x, int len, Cancel cancel) {
        float[] on = onsets(x, len, cancel);
        int n = on.length;
        if (n <= 32) return new long[0];
        // медленный фон вычитаем: остаются только резкие изменения
        int w = (int) (FPS * 0.5);
        float[] env = new float[n];
        double sum = 0;
        float top = 0;
        for (int i = 0; i < n; i++) {
            sum += on[i];
            if (i >= w) sum -= on[i - w];
            env[i] = (float) Math.max(0, on[i] - sum / Math.min(i + 1, w));
            top = Math.max(top, env[i]);
        }
        if (top <= 1e-3f) return new long[0];
        double lag = period(env);
        if (lag <= 0) return new long[0];

        // начинаем с первого заметного удара; сдвиг сетки ищем по первым долям, чтобы неточность темпа не набежала
        int first = 0;
        while (env[first] < top * 0.3f) first++;
        int start = first, phases = (int) Math.round(lag);
        double best = -1;
        for (int p = 0; p < phases; p++) {
            double s = 0;
            for (int k = 0; k < 16; k++) {
                int i = first + p + (int) Math.round(k * lag);
                if (i >= n) break;
                s += env[i];
            }
            if (s > best) { best = s; start = first + p; }
        }
        double usual = best / Math.max(1, Math.min(16, (n - start) / lag));   // обычная сила доли

        List<Long> out = new ArrayList<>();
        int held = 0;   // последние доли, поставленные по сетке без удара
        int span = Math.max(1, (int) (lag * 0.25));
        double sigma = Math.max(1, lag * 0.12), i = start;
        while (i < n) {
            int c = (int) Math.round(i), at = c;
            double v = -1;
            for (int k = Math.max(0, c - span); k <= Math.min(n - 1, c + span); k++) {
                double d = (k - i) / sigma, e = env[k] * Math.exp(-d * d / 2);
                if (e > v) { v = e; at = k; }
            }
            boolean hit = v > usual * 0.2;
            if (hit) {
                usual += (env[at] - usual) * 0.1;
                held = 0;
                i = at;
            } else held++;
            out.add(Math.round((Math.min(n - 1, Math.round(i)) * (double) HOP + FRAME / 2.0) * 1e6 / RATE));
            if (held > MISS) {   // удары пропали: ждём следующего
                drop(out, held);
                held = 0;
                int j = (int) Math.round(i);
                while (j < n && env[j] < usual * 0.5) j++;
                i = j;
                continue;
            }
            i += lag;
        }
        drop(out, held);
        long[] r = new long[out.size()];
        for (int k = 0; k < r.length; k++) r[k] = out.get(k);
        return r;
    }

    private static void drop(List<Long> l, int n) { while (n-- > 0 && !l.isEmpty()) l.remove(l.size() - 1); }

    /** Длина доли в шагах: 60–180 ударов в минуту, при равных — ближе к 110. Дробная, чтобы сетка не уползала. */
    private static double period(float[] env) {
        int lo = (int) (FPS * 60 / 180), hi = (int) (FPS * 60 / 60);
        double[] s = new double[hi + 2];
        int best = 0;
        double top = 0;
        for (int lag = lo - 1; lag <= hi + 1 && lag < env.length / 2; lag++) {
            double c = 0;
            for (int i = 0; i + lag < env.length; i++) c += env[i] * env[i + lag];
            double o = Math.log(60 * FPS / lag / 110) / Math.log(2);
            s[lag] = c * Math.exp(-o * o / 0.8);
            if (lag >= lo && lag <= hi && s[lag] > top) { top = s[lag]; best = lag; }
        }
        if (best == 0) return 0;
        double a = s[best - 1], b = s[best], c = s[best + 1], den = a - 2 * b + c;
        return den < 0 ? best + Math.max(-0.5, Math.min(0.5, 0.5 * (a - c) / den)) : best;
    }

    /** Сила ударов: насколько вырос спектр между соседними окнами. */
    private static float[] onsets(float[] x, int len, Cancel cancel) {
        if (len < FRAME * 2) return new float[0];
        int bins = FRAME / 2, n = (len - FRAME) / HOP + 1;
        double[] win = new double[FRAME], re = new double[FRAME], im = new double[FRAME];
        for (int i = 0; i < FRAME; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / FRAME);
        double[] cos = new double[FRAME / 2], sin = new double[FRAME / 2];
        for (int i = 0; i < FRAME / 2; i++) { cos[i] = Math.cos(2 * Math.PI * i / FRAME); sin[i] = -Math.sin(2 * Math.PI * i / FRAME); }
        float[] prev = new float[bins], out = new float[n];
        for (int f = 0; f < n; f++) {
            if ((f & 255) == 0) cancel.check();
            for (int i = 0; i < FRAME; i++) { re[i] = x[f * HOP + i] * win[i]; im[i] = 0; }
            fft(re, im, cos, sin);
            float flux = 0;
            for (int k = 1; k < bins; k++) {
                float m = (float) Math.log1p(Math.sqrt(re[k] * re[k] + im[k] * im[k]));
                if (m > prev[k]) flux += m - prev[k];
                prev[k] = m;
            }
            out[f] = f == 0 ? 0 : flux;   // у первого окна не с чем сравнивать
        }
        return out;
    }

    private static void fft(double[] re, double[] im, double[] cos, double[] sin) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            int h = len / 2, st = n / len;
            for (int i = 0; i < n; i += len) for (int k = 0; k < h; k++) {
                double c = cos[k * st], s = sin[k * st], a = re[i + k + h], b = im[i + k + h];
                double tr = a * c - b * s, ti = a * s + b * c;
                re[i + k + h] = re[i + k] - tr; im[i + k + h] = im[i + k] - ti;
                re[i + k] += tr; im[i + k] += ti;
            }
        }
    }

    /** Темп по медианному интервалу между долями (ударов в минуту), 0 — не определить. */
    static int bpm(long[] beats) {
        if (beats.length < 4) return 0;
        long[] d = new long[beats.length - 1];
        for (int i = 1; i < beats.length; i++) d[i - 1] = beats[i] - beats[i - 1];
        java.util.Arrays.sort(d);
        long med = d[d.length / 2];
        return med <= 0 ? 0 : (int) Math.round(60_000_000.0 / med);
    }

    /**
     * Доли дорожки на таймлайне в окне [from, to]: с учётом обрезки, скорости и повтора.
     * out вернёт false — дальше не нужно. Возвращает, сколько долей отдано.
     */
    static int each(AudioItem a, long[] beats, long total, long from, long to, LongPredicate out) {
        long end = a.endUs(total), len = a.loop ? a.durUs : end - a.startUs;
        if (len <= 0 || beats.length == 0) return 0;
        int n = 0;
        long skip = a.loop && from > a.startUs ? (from - a.startUs) / len : 0;   // длинный ролик, короткий повтор: лишние проходы не перебираем
        for (long rep = a.startUs + skip * len; rep < end && rep <= to; rep += len) {
            for (long s : beats) {
                long t = rep + (long) ((s - a.inUs) / (double) a.speed);
                if (s < a.inUs || t >= Math.min(end, rep + len) || t < from) continue;
                if (t > to) break;
                n++;
                if (!out.test(t)) return n;
            }
            if (!a.loop) break;
        }
        return n;
    }
}
