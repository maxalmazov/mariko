package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Лица, найденные в части: время в файле и прямоугольники {слева, сверху, ширина, высота} в долях ЦЕЛОГО повёрнутого кадра. */
final class FaceTrack {
    static final int UNIT = 10_000;

    final long[] t;
    /** По четыре числа на лицо, единица — 1/10 000 кадра. */
    final int[][] f;

    FaceTrack(long[] t, int[][] f) {
        if (t.length == 0 || t.length != f.length) throw new IllegalArgumentException("faces");
        for (int[] a : f) if (a.length % 4 != 0) throw new IllegalArgumentException("faces");
        this.t = t;
        this.f = f;
    }

    static FaceTrack of(List<Reframe.Sample> s) {
        long[] t = new long[s.size()];
        int[][] f = new int[t.length][];
        for (int i = 0; i < t.length; i++) {
            t[i] = s.get(i).us;
            List<double[]> l = s.get(i).faces;
            f[i] = new int[l.size() * 4];
            for (int k = 0; k < f[i].length; k++) f[i][k] = (int) Math.round(l.get(k / 4)[k % 4] * UNIT);
        }
        return new FaceTrack(t, f);
    }

    static boolean same(FaceTrack a, FaceTrack b) {
        return a == b || (a != null && b != null && Arrays.equals(a.t, b.t) && Arrays.deepEquals(a.f, b.f));
    }

    boolean any() { for (int[] a : f) if (a.length > 0) return true; return false; }

    boolean covers(long from, long to) { return t[0] <= from + 700_000 && t[t.length - 1] >= to - 700_000; }

    /** Те же лица в долях картинки после кадрирования. Лицо, чей центр срезан, не видно — за ним не следим. */
    List<Reframe.Sample> inside(double cl, double ct, double cr, double cb) {
        List<Reframe.Sample> out = new ArrayList<>(t.length);
        double w = cr - cl, h = cb - ct;
        for (int i = 0; i < t.length; i++) {
            List<double[]> l = new ArrayList<>();
            for (int k = 0; k < f[i].length; k += 4) {
                double fw = f[i][k + 2] / (double) UNIT, fh = f[i][k + 3] / (double) UNIT, x = f[i][k] / (double) UNIT, y = f[i][k + 1] / (double) UNIT;
                double mx = (x + fw / 2 - cl) / w, my = (y + fh / 2 - ct) / h;
                if (mx < 0 || mx > 1 || my < 0 || my > 1) continue;
                l.add(new double[]{(x - cl) / w, (y - ct) / h, fw / w, fh / h});
            }
            out.add(new Reframe.Sample(t[i], l));
        }
        return out;
    }
}
