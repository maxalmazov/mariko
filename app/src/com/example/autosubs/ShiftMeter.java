package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/**
 * На сколько картинка сдвинулась между двумя соседними кадрами. Кадр делится на клетки, каждая находит себя в новом кадре:
 * грубо на уменьшенной копии, затем точнее, в конце — до долей точки. Общий сдвиг выбирает большинство клеток, и голос
 * клетки у края весит больше: там обычно фон, а человек — в середине. Нет согласия — нет ответа.
 */
final class ShiftMeter {
    private ShiftMeter() { }

    /** Сторона клетки на полном размере и наибольший сдвиг, который ищем (доля длинной стороны). */
    static final int CELL = 24;
    static final double REACH = 0.13;
    /** Насколько клетка в новом кадре должна быть похожа на себя (корреляция). */
    private static final double ALIKE = 0.6;
    /** Клетки согласны, если расходятся не больше чем на столько точек (немного поворота и шума допустимо). */
    private static final double AGREE = 1.5;

    private static final class Vote {
        double dx, dy, weight;
        /** Клетка у левого, правого или верхнего края: внизу часто стоит сам человек. */
        boolean edge;
    }

    /** Сдвиг содержимого {вправо, вниз} в точках кадра b относительно a, или null, если уверенно не измерить. */
    static double[] shift(Gray a, Gray b) {
        if (a.w != b.w || a.h != b.h || a.w < 2 * CELL || a.h < 2 * CELL) return null;
        Gray[] pa = {a, a.half(), null}, pb = {b, b.half(), null};
        pa[2] = pa[1].half();
        pb[2] = pb[1].half();
        int nx = a.w / CELL, ny = a.h / CELL, ox = (a.w - nx * CELL) / 2, oy = (a.h - ny * CELL) / 2;
        List<Vote> votes = new ArrayList<>();
        double all = 0;
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) {
            int x = ox + i * CELL, y = oy + j * CELL;
            if (!textured(a, x, y)) continue;
            double border = Math.max(Math.abs((i + 0.5) / nx - 0.5), Math.abs((j + 0.5) / ny - 0.5)) * 2;   // 0 в середине, 1 у края
            double weight = 1 + 1.5 * border;
            all += weight;
            Vote v = follow(pa, pb, x, y);
            if (v == null) continue;
            v.weight = weight;
            v.edge = i == 0 || i == nx - 1 || j == 0;
            votes.add(v);
        }
        Vote best = null;
        double most = 0;
        for (Vote c : votes) {
            double s = 0;
            for (Vote v : votes) s += v.weight * near(v, c);
            if (s > most) { most = s; best = c; }
        }
        if (best == null) return null;
        double sx = 0, sy = 0, sw = 0;
        int n = 0, edges = 0;
        for (Vote v : votes) {
            if (Math.hypot(v.dx - best.dx, v.dy - best.dy) > AGREE) continue;
            double k = v.weight * near(v, best);
            sx += v.dx * k; sy += v.dy * k; sw += k;
            n++;
            if (v.edge) edges++;
        }
        // двигаться вместе должны хотя бы четыре клетки, треть заметных, и среди них — края: иначе это предмет, а не камера
        if (n < 4 || edges < 2 || most < all * 0.3) return null;
        return new double[]{sx / sw, sy / sw};
    }

    private static double near(Vote v, Vote c) { return Math.max(0, 1 - Math.hypot(v.dx - c.dx, v.dy - c.dy) / AGREE); }

    /** Есть за что зацепиться в обе стороны: гладкая стена и одна прямая линия не годятся. */
    private static boolean textured(Gray g, int x0, int y0) {
        double xx = 0, yy = 0, xy = 0;
        for (int y = y0 + 1; y < y0 + CELL - 1; y += 1) for (int x = x0 + 1; x < x0 + CELL - 1; x++) {
            int i = y * g.w + x;
            // разность через точку с усреднением по соседям: шум матрицы почти гасится
            double dx = (g.p[i + 1] & 0xFF) + (g.p[i + 1 + g.w] & 0xFF) + (g.p[i + 1 - g.w] & 0xFF) - (g.p[i - 1] & 0xFF) - (g.p[i - 1 + g.w] & 0xFF) - (g.p[i - 1 - g.w] & 0xFF);
            double dy = (g.p[i + g.w] & 0xFF) + (g.p[i + g.w + 1] & 0xFF) + (g.p[i + g.w - 1] & 0xFF) - (g.p[i - g.w] & 0xFF) - (g.p[i - g.w + 1] & 0xFF) - (g.p[i - g.w - 1] & 0xFF);
            xx += dx * dx; yy += dy * dy; xy += dx * dy;
        }
        double n = (CELL - 2) * (CELL - 2) * 36.0, t = (xx + yy) / 2, d = Math.sqrt((xx - yy) * (xx - yy) / 4 + xy * xy);
        return (t - d) / n > 0.8;   // меньшее собственное число: средний квадрат наклона, единиц яркости на точку
    }

    private static Vote follow(Gray[] a, Gray[] b, int x, int y) {
        // грубо: четверть размера, все сдвиги; окно вдвое шире клетки, чтобы не спутать похожие места
        int c = CELL / 4, pad = c / 2, X = x / 4, Y = y / 4;
        int reach = Math.max(2, (int) Math.ceil(Math.max(a[2].w, a[2].h) * REACH));
        double top = -1;
        int bx = 0, by = 0;
        for (int dy = -reach; dy <= reach; dy++) for (int dx = -reach; dx <= reach; dx++) {
            double s = alike(a[2], b[2], X - pad, Y - pad, c + 2 * pad, dx, dy) - 1e-4 * Math.hypot(dx, dy);
            if (s > top) { top = s; bx = dx; by = dy; }
        }
        if (top < 0.5) return null;
        for (int l = 1; l >= 0; l--) {
            int s = CELL >> l, cx = bx * 2, cy = by * 2;
            top = -1;
            for (int dy = cy - 2; dy <= cy + 2; dy++) for (int dx = cx - 2; dx <= cx + 2; dx++) {
                double q = alike(a[l], b[l], x >> l, y >> l, s, dx, dy);
                if (q > top) { top = q; bx = dx; by = dy; }
            }
        }
        if (top < ALIKE) return null;
        return exact(a[0], b[0], x, y, bx, by);
    }

    /** Корреляция клетки a с местом в b, сдвинутым на dx, dy: общая яркость и контраст не влияют. За краем кадра точек нет. */
    private static double alike(Gray a, Gray b, int x0, int y0, int size, int dx, int dy) {
        int xa = Math.max(Math.max(0, x0), -dx), xb = Math.min(Math.min(a.w, x0 + size), a.w - dx);
        int ya = Math.max(Math.max(0, y0), -dy), yb = Math.min(Math.min(a.h, y0 + size), a.h - dy);
        int n = (xb - xa) * (yb - ya);
        if (xb <= xa || yb <= ya || n * 2 < size * size) return -1;
        long sa = 0, sb = 0, aa = 0, bb = 0, ab = 0;
        for (int y = ya; y < yb; y++) {
            int i = y * a.w + xa, j = (y + dy) * a.w + xa + dx;
            for (int x = xa; x < xb; x++, i++, j++) {
                int p = a.p[i] & 0xFF, q = b.p[j] & 0xFF;
                sa += p; sb += q; aa += p * p; bb += q * q; ab += p * q;
            }
        }
        double va = aa - sa * (double) sa / n, vb = bb - sb * (double) sb / n;
        if (va < n * 0.5 || vb < n * 0.5) return -1;
        return (ab - sa * (double) sb / n) / Math.sqrt(va * vb);
    }

    /** Доли точки: сдвиг, при котором разница кадров наименьшая (Лукас — Канаде), с поправкой на яркость и контраст. */
    private static Vote exact(Gray a, Gray b, int x0, int y0, int ix, int iy) {
        double dx = ix, dy = iy;
        for (int it = 0; it < 12; it++) {
            int fx = (int) Math.floor(dx), fy = (int) Math.floor(dy);
            double u = dx - fx, v = dy - fy, w00 = (1 - u) * (1 - v), w10 = u * (1 - v), w01 = (1 - u) * v, w11 = u * v;
            // неизвестные: сдвиг (2), контраст, яркость
            double[][] m = new double[4][5];
            double[] r = new double[4];
            int n = 0;
            for (int y = Math.max(1, y0); y < Math.min(a.h - 1, y0 + CELL); y++) for (int x = Math.max(1, x0); x < Math.min(a.w - 1, x0 + CELL); x++) {
                int X = x + fx, Y = y + fy;
                if (X < 1 || Y < 1 || X + 2 >= b.w || Y + 2 >= b.h) continue;
                int j = Y * b.w + X;
                r[0] = mix(b.p, j + 1, b.w, w00, w10, w01, w11) - mix(b.p, j - 1, b.w, w00, w10, w01, w11);
                r[1] = mix(b.p, j + b.w, b.w, w00, w10, w01, w11) - mix(b.p, j - b.w, b.w, w00, w10, w01, w11);
                r[0] /= 2;
                r[1] /= 2;
                r[2] = -(a.p[y * a.w + x] & 0xFF);
                r[3] = -1;
                double val = mix(b.p, j, b.w, w00, w10, w01, w11);
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 4; k++) m[i][k] += r[i] * r[k];
                    m[i][4] -= r[i] * val;
                }
                n++;
            }
            if (n < CELL * CELL / 2 || !solve(m)) return null;
            dx += m[0][4];
            dy += m[1][4];
            if (Math.abs(dx - ix) > 1.5 || Math.abs(dy - iy) > 1.5) return null;   // убежал: место ненадёжное
            if (Math.abs(m[0][4]) < 0.005 && Math.abs(m[1][4]) < 0.005) break;
        }
        Vote o = new Vote();
        o.dx = dx;
        o.dy = dy;
        return o;
    }

    private static double mix(byte[] p, int i, int row, double a, double b, double c, double d) {
        return (p[i] & 0xFF) * a + (p[i + 1] & 0xFF) * b + (p[i + row] & 0xFF) * c + (p[i + row + 1] & 0xFF) * d;
    }

    private static boolean solve(double[][] m) {
        for (int i = 0; i < 4; i++) {
            int p = i;
            for (int k = i + 1; k < 4; k++) if (Math.abs(m[k][i]) > Math.abs(m[p][i])) p = k;
            if (Math.abs(m[p][i]) < 1e-6) return false;
            double[] t = m[i]; m[i] = m[p]; m[p] = t;
            for (int k = 0; k < 4; k++) if (k != i) {
                double f = m[k][i] / m[i][i];
                for (int q = i; q < 5; q++) m[k][q] -= f * m[i][q];
            }
        }
        for (int i = 0; i < 4; i++) m[i][4] /= m[i][i];
        return true;
    }

    /** Собирает путь по кадрам подряд. */
    static final class Path {
        private final List<double[]> at = new ArrayList<>();
        private Gray last;
        private double x, y;
        private int sure;

        void add(long us, Gray g) {
            if (!at.isEmpty() && us <= at.get(at.size() - 1)[0]) return;
            double[] s = last == null ? null : shift(last, g);
            if (s != null) {
                x += s[0] / g.w;
                y += s[1] / g.h;
                sure++;
            }
            last = g;
            at.add(new double[]{us, x, y});
        }

        /** Сколько раз сдвиг удалось измерить: 0 — стабилизировать нечего. */
        int sure() { return sure; }

        Shake done() {
            if (at.isEmpty()) return null;
            long[] t = new long[at.size()];
            double[] a = new double[t.length], b = new double[t.length];
            for (int i = 0; i < t.length; i++) {
                t[i] = (long) at.get(i)[0];
                a[i] = at.get(i)[1];
                b[i] = at.get(i)[2];
            }
            return Shake.of(t, a, b);
        }
    }
}
