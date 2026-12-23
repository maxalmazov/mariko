package com.example.autosubs;

import java.util.Arrays;

/**
 * Измеренное дрожание: насколько картинка уехала от первого кадра, в долях ЦЕЛОГО повёрнутого кадра (x вправо, y вниз).
 * Отсюда считается поправка: путь сглаживается за секунду, и картинка сдвигается на разницу «ровный − настоящий».
 */
final class Shake {
    /** Кадров в секунду при измерении. */
    static final int RATE = 10;
    static final double WINDOW_US = 1_000_000, MAX_ZOOM = 1.35;
    /** Единица хранения: 1/100 000 кадра. */
    static final int UNIT = 100_000;

    /** Время кадров в файле, по возрастанию. */
    final long[] t;
    final int[] x, y;

    Shake(long[] t, int[] x, int[] y) {
        if (t.length == 0 || t.length != x.length || t.length != y.length) throw new IllegalArgumentException("shake");
        this.t = t;
        this.x = x;
        this.y = y;
    }

    static Shake of(long[] t, double[] x, double[] y) {
        int[] a = new int[t.length], b = new int[t.length];
        for (int i = 0; i < a.length; i++) {
            a[i] = (int) Math.round(x[i] * UNIT);
            b[i] = (int) Math.round(y[i] * UNIT);
        }
        return new Shake(t.clone(), a, b);
    }

    static boolean same(Shake a, Shake b) {
        return a == b || (a != null && b != null && Arrays.equals(a.t, b.t) && Arrays.equals(a.x, b.x) && Arrays.equals(a.y, b.y));
    }

    /** Измерен ли этот кусок файла (с запасом в несколько кадров). */
    boolean covers(long from, long to) { return t[0] <= from + 300_000 && t[t.length - 1] >= to - 300_000; }

    /** Поправки и увеличение для картинки, которая занимает cw×ch целого кадра. */
    static final class Path {
        final long[] t;
        /** На сколько сдвинуть содержимое, доли картинки. */
        final double[] dx, dy;
        final double zoom;

        Path(long[] t, double[] dx, double[] dy, double zoom) {
            this.t = t;
            this.dx = dx;
            this.dy = dy;
            this.zoom = zoom;
        }

        void at(double us, double[] out) {
            int i = Track.before(t, us);
            double f = Track.part(t, i, us);
            int k = Math.min(i + 1, t.length - 1);
            out[0] = dx[i] + (dx[k] - dx[i]) * f;
            out[1] = dy[i] + (dy[k] - dy[i]) * f;
        }
    }

    Path path(double cw, double ch, int pct) {
        double k = pct / 100.0 / UNIT;
        double[] dx = correct(t, x, k / cw), dy = correct(t, y, k / ch);
        double max = 0;
        for (int i = 0; i < dx.length; i++) max = Math.max(max, Math.max(Math.abs(dx[i]), Math.abs(dy[i])));
        double zoom = zoom(max);
        if (zoom >= MAX_ZOOM) limit(dx, dy, room(MAX_ZOOM));
        return new Path(t, dx, dy, zoom);
    }

    /** На сколько можно сдвинуть картинку, увеличенную в zoom раз, чтобы край не показался. */
    static double room(double zoom) { return (1 - 1 / zoom) / 2; }

    /** Увеличение, которое прячет края при самом большом сдвиге. */
    static double zoom(double max) { return max >= room(MAX_ZOOM) ? MAX_ZOOM : Math.min(MAX_ZOOM, 1 / (1 - 2 * max) + 0.01); }

    /**
     * Ровный путь минус настоящий. Ровный — прямая, проведённая по соседям за полсекунды в обе стороны: в середине это
     * обычное среднее, а у краёв части, где соседи только с одной стороны, плавное ведение камеры не принимается за дрожание.
     */
    static double[] correct(long[] t, int[] p, double k) {
        double[] out = new double[t.length];
        int lo = 0, hi = 0;
        for (int i = 0; i < t.length; i++) {
            while (t[i] - t[lo] > WINDOW_US / 2) lo++;
            while (hi + 1 < t.length && t[hi + 1] - t[i] <= WINDOW_US / 2) hi++;
            double n = hi - lo + 1, st = 0, sp = 0, stt = 0, stp = 0;
            for (int j = lo; j <= hi; j++) {
                double a = (t[j] - t[i]) / 1e6, b = p[j] - (double) p[i];
                st += a; sp += b; stt += a * a; stp += a * b;
            }
            double d = n * stt - st * st;
            out[i] = n < 3 || d < 1e-9 ? 0 : (sp * stt - st * stp) / d * k;   // значение прямой в момент i; p[i] уже вычтено
        }
        return out;
    }

    /** Там, где увеличения не хватает, поправка плавно слабеет: рывок в одном месте не портит всю часть. */
    private static void limit(double[] dx, double[] dy, double room) {
        int n = dx.length, r = RATE / 2;
        double[] m = new double[n];
        for (int i = 0; i < n; i++) {
            m[i] = 1;
            for (int j = Math.max(0, i - r); j <= Math.min(n - 1, i + r); j++) m[i] = Math.min(m[i], room / Math.max(room, Math.max(Math.abs(dx[j]), Math.abs(dy[j]))));
        }
        for (int i = 0; i < n; i++) {
            double s = 0;   // каждое слагаемое не больше допустимого в точке i, значит, и среднее тоже
            int a = Math.max(0, i - r), b = Math.min(n - 1, i + r);
            for (int j = a; j <= b; j++) s += m[j];
            s /= b - a + 1;
            dx[i] *= s;
            dy[i] *= s;
        }
    }
}
