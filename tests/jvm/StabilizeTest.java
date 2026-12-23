package com.example.autosubs;

import java.util.Random;

/** Stabilization maths: smoothing, zoom and the promise that no black edge ever shows. */
public class StabilizeTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    interface F { double at(int i); }

    static Shake track(int n, F x, F y) {
        long[] t = new long[n];
        double[] a = new double[n], b = new double[n];
        for (int i = 0; i < n; i++) { t[i] = i * 100_000L; a[i] = x.at(i); b[i] = y.at(i); }
        return Shake.of(t, a, b);
    }

    public static void main(String[] args) {
        // a slow pan with a back-and-forth shake on top (as in EffectsTests.swift)
        Shake s = track(40, i -> i * 0.002 + (i % 2 == 0 ? 0.01 : -0.01), i -> 0);
        Shake.Path p = s.path(1, 1, 100), half = s.path(1, 1, 50);
        for (int i = 10; i < 30; i++) check(Math.abs(s.x[i] / (double) Shake.UNIT + p.dx[i] - i * 0.002) < 0.004, "steady pan at " + i + ": " + p.dx[i]);
        check(Math.abs(half.dx[15] - p.dx[15] / 2) < 1e-9 && half.zoom < p.zoom, "strength scales the correction and the zoom");
        check(p.dy[15] == 0, "nothing to correct vertically");

        // panning is not shake, not even at the ends of the part
        Shake.Path pan = track(40, i -> i * 0.03, i -> i * -0.02).path(1, 1, 100);
        for (int i = 0; i < 40; i++) check(Math.abs(pan.dx[i]) < 1e-4 && Math.abs(pan.dy[i]) < 1e-4, "a steady pan is left alone at " + i + ": " + pan.dx[i]);

        check(Math.abs(Shake.zoom(0) - 1.01) < 1e-9 && Math.abs(Shake.zoom(0.05) - (1 / 0.9 + 0.01)) < 1e-9 && Shake.zoom(0.5) == 1.35 && Shake.zoom(9) == 1.35, "zoom covers the largest shift, at most 1.35");
        for (double m = 0; m < 0.2; m += 0.001) check(Shake.room(Shake.zoom(m)) >= Math.min(m, Shake.room(1.35)) - 1e-12, "the zoom is enough for " + m);

        // one violent jerk: the correction weakens around it and not elsewhere
        Shake jerk = track(100, i -> (i % 2 == 0 ? 0.01 : -0.01) + (i >= 50 ? 1.5 : 0), i -> 0);
        Shake.Path j = jerk.path(1, 1, 100);
        double small = 0;
        for (int i = 0; i < 100; i++) check(Math.abs(j.dx[i]) <= Shake.room(j.zoom) + 1e-9, "inside the zoom at " + i);
        for (int i = 10; i < 30; i++) small = Math.max(small, Math.abs(j.dx[i]));
        check(j.zoom == 1.35 && small > 0.008, "the calm part keeps its full correction: " + small);

        // interpolation, and holding beyond the ends
        Shake.Path q = new Shake.Path(new long[]{0, 1_000_000}, new double[]{0, 0.1}, new double[]{0, -0.1}, 1.3);
        double[] o = new double[2];
        q.at(500_000, o);
        check(Math.abs(o[0] - 0.05) < 1e-9 && Math.abs(o[1] + 0.05) < 1e-9, "between keys");
        q.at(3_000_000, o);
        check(o[0] == 0.1, "after the last key");
        q.at(-5, o);
        check(o[0] == 0, "before the first key");
        Shake one = track(1, i -> 0, i -> 0);
        one.path(1, 1, 100).at(77, o);
        check(o[0] == 0 && track(2, i -> i, i -> 0).path(1, 1, 100).dx[1] == 0, "one or two frames: nothing to smooth");

        // no path shows a black edge or something outside the crop
        Random r = new Random(5);
        double[] v = new double[4];
        for (int n = 0; n < 400; n++) {
            Clip c = new Clip();
            c.rawW = 1920; c.rawH = 1080; c.rot = 90 * r.nextInt(4);
            if (n % 2 == 0) c.setCrop(r.nextFloat() * 0.4f, r.nextFloat() * 0.4f, 0.6f + r.nextFloat() * 0.4f, 0.6f + r.nextFloat() * 0.4f);
            final double amp = Math.pow(10, -3 + 4 * r.nextDouble());
            c.framing.shake = track(30, i -> amp * r.nextGaussian(), i -> amp * r.nextGaussian());
            c.framing.steady = true;
            c.framing.steadyPct = 10 + 10 * r.nextInt(10);
            if (n % 3 == 0) {
                c.framing.faces = new FaceTrack(new long[]{0, 900_000, 1_900_000}, new int[][]{{r.nextInt(8000), 3000, 2000, 2000}, {}, {r.nextInt(8000), 2000, 1500, 2500}});
                c.framing.follow = true;
                c.framing.shiftPct = r.nextInt(101) - 50;
            }
            MovingFrame m = MovingFrame.of(c, 9 / 16.0);
            double w = 0;
            for (long t = -200_000; t < 3_500_000; t += 41_000) {
                m.at(t, v);
                if (v[0] < c.cropL - 1e-6 || v[1] < c.cropT - 1e-6 || v[2] > c.cropR + 1e-6 || v[3] > c.cropB + 1e-6) throw new AssertionError("outside the crop at " + t + ", case " + n);
                double now = (v[2] - v[0]) * c.dispW() * m.zoom;
                if (Math.abs(now - m.w) > 0.01 || Math.abs((v[3] - v[1]) * c.dispH() * m.zoom - m.h) > 0.01) throw new AssertionError("the size changes: " + now + " / " + m.w);
            }
            ok++;
        }
        System.out.println("StabilizeTest ok: " + ok);
    }
}
