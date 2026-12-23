package com.example.autosubs;

import java.nio.ByteBuffer;
import java.util.Random;

/** Measuring the camera shift on generated pictures. */
public class ShiftMeterTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final int W = 320, H = 180;

    /** A smooth random scene known at every real point. */
    static final class Scene {
        final double[] fx, fy, ph, am;
        Scene(long seed, int n) {
            Random r = new Random(seed);
            fx = new double[n]; fy = new double[n]; ph = new double[n]; am = new double[n];
            for (int i = 0; i < n; i++) {
                double f = 0.03 + 0.35 * r.nextDouble(), d = r.nextDouble() * Math.PI * 2;
                fx[i] = f * Math.cos(d); fy[i] = f * Math.sin(d); ph[i] = r.nextDouble() * 6.28; am[i] = 1 / (1 + 6 * f);
            }
        }
        double at(double x, double y) {
            double s = 0;
            for (int i = 0; i < fx.length; i++) s += am[i] * Math.sin(fx[i] * x + fy[i] * y + ph[i]);
            return s * 45 / Math.sqrt(fx.length);
        }
    }

    static final Scene A = new Scene(1, 24), B = new Scene(2, 24), MAN = new Scene(3, 24);

    interface P { double at(int x, int y); }

    static Gray draw(P p, double noise, long seed) {
        Random r = new Random(seed);
        byte[] b = new byte[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) b[y * W + x] = (byte) Math.max(0, Math.min(255, Math.round(p.at(x, y) + noise * r.nextGaussian())));
        return new Gray(W, H, b);
    }

    static Gray scene(Scene s, double dx, double dy, double gain, double add, double noise, long seed) {
        return draw((x, y) -> 128 + add + gain * s.at(x - dx, y - dy), noise, seed);
    }

    static void near(double[] got, double dx, double dy, double tol, String what) {
        check(got != null, what + ": no answer");
        check(Math.hypot(got[0] - dx, got[1] - dy) <= tol, what + ": " + got[0] + ", " + got[1] + " instead of " + dx + ", " + dy);
    }

    static boolean man(double x, double y) { return Math.abs(x - 160) < 62 && y > 40; }

    public static void main(String[] a) {
        Gray base = scene(A, 0, 0, 1, 0, 0, 0);
        for (double[] d : new double[][]{{0, 0}, {1, 0}, {-3, 5}, {12, -7}, {-26, 14}, {38, -20}, {0.25, -0.5}, {0.1, 0.05}, {7.3, -2.6}, {-15.45, 9.8}})
            near(ShiftMeter.shift(base, scene(A, d[0], d[1], 1, 0, 0, 0)), d[0], d[1], 0.06, "shift");
        near(ShiftMeter.shift(scene(A, 0, 0, 1, 0, 6, 1), scene(A, 4.4, -1.7, 1, 0, 6, 2)), 4.4, -1.7, 0.15, "camera noise");
        near(ShiftMeter.shift(base, scene(A, 2.5, 3.25, 1, 35, 0, 0)), 2.5, 3.25, 0.08, "brighter");
        near(ShiftMeter.shift(base, scene(A, 2.5, 3.25, 0.7, -30, 1, 5)), 2.5, 3.25, 0.1, "darker with less contrast");

        check(ShiftMeter.shift(draw((x, y) -> 140, 0, 0), draw((x, y) -> 140, 0, 0)) == null, "a flat wall");
        check(ShiftMeter.shift(draw((x, y) -> 140, 3, 1), draw((x, y) -> 140, 3, 2)) == null, "a flat wall with noise");
        check(ShiftMeter.shift(draw((x, y) -> 5, 2, 3), draw((x, y) -> 5, 2, 4)) == null, "a dark frame");
        check(ShiftMeter.shift(draw((x, y) -> 60 + 0.4 * x, 0, 0), draw((x, y) -> 60 + 0.4 * (x - 4), 0, 0)) == null, "an even gradient tells nothing");
        check(ShiftMeter.shift(draw((x, y) -> y < 90 ? 60 : 180, 1, 1), draw((x, y) -> y < 93 ? 60 : 180, 1, 2)) == null, "one straight line tells half: no answer");
        for (int i = 0; i < 8; i++) check(ShiftMeter.shift(scene(new Scene(20 + i, 24), 0, 0, 1, 0, 2, i), scene(new Scene(40 + i, 24), 0, 0, 1, 0, 2, 9)) == null, "another scene " + i);

        // a person takes a third of the frame and moves another way than the background
        for (double[] m : new double[][]{{0, 0, 9, 0}, {0, 0, -5, 6}, {3.5, -2, -8, 1}, {-1.25, 0.5, 14, -3}}) {
            Gray p = draw((x, y) -> 128 + (man(x, y) ? MAN.at(x, y) : A.at(x, y)), 1, 1);
            Gray q = draw((x, y) -> 128 + (man(x - m[2], y - m[3]) ? MAN.at(x - m[2], y - m[3]) : A.at(x - m[0], y - m[1])), 1, 2);
            near(ShiftMeter.shift(p, q), m[0], m[1], 0.15, "the background, not the person");
        }
        // the same person in front of a plain wall: nothing is known about the camera
        check(ShiftMeter.shift(draw((x, y) -> man(x, y) ? 128 + MAN.at(x, y) : 170, 1, 1), draw((x, y) -> man(x - 6, y) ? 128 + MAN.at(x - 6, y) : 170, 1, 2)) == null, "a person before a plain wall");
        // a small turn of the camera does not break the shift of the middle
        double c = Math.cos(0.006), s = Math.sin(0.006);
        near(ShiftMeter.shift(base, draw((x, y) -> {
            double u = x - 2 - 160, v = y + 1 - 90;
            return 128 + A.at(160 + u * c + v * s, 90 - u * s + v * c);
        }, 1, 1)), 2, -1, 0.5, "a small turn as well");

        path();
        planes();
        long t = System.nanoTime();
        Gray n = scene(A, 5, 5, 1, 0, 2, 7);
        for (int i = 0; i < 20; i++) ShiftMeter.shift(base, n);
        System.out.println("one pair: " + (System.nanoTime() - t) / 20_000_000 + " ms");
        System.out.println("ShiftMeterTest ok: " + ok);
    }

    /** A shaken "video" from frames to corrections: the picture stands still. */
    static void path() {
        ShiftMeter.Path p = new ShiftMeter.Path();
        Random r = new Random(4);
        double[] x = new double[40], y = new double[40];
        for (int i = 0; i < 40; i++) {
            x[i] = 4 * r.nextGaussian(); y[i] = 3 * r.nextGaussian();
            Scene s = i < 25 ? A : B;     // a cut in the middle
            p.add(i * 100_000L, scene(s, x[i], y[i], 1, 0, 2, i));
        }
        p.add(3_900_000, scene(B, 50, 50, 1, 0, 0, 0));       // the same time again is ignored
        Shake s = p.done();
        check(s.t.length == 40 && p.sure() == 38, "every pair but the cut: " + p.sure());
        for (int i = 1; i < 40; i++) {
            if (i == 25) {
                check(s.x[i] == s.x[i - 1] && s.y[i] == s.y[i - 1], "no shift at the cut");
                continue;
            }
            check(Math.abs((s.x[i] - s.x[i - 1]) / (double) Shake.UNIT * W - (x[i] - x[i - 1])) < 0.2, "step " + i);
        }
        Shake.Path c = s.path(1, 1, 100);
        double before = 0, after = 0;
        for (int i = 8; i < 18; i++) {
            double m = 0;
            for (int k = i - 5; k <= i + 5; k++) m += x[k] / 11;
            before = Math.max(before, Math.abs(x[i] - m));
            after = Math.max(after, Math.abs(x[i] - m + c.dx[i] * W));
        }
        check(after < before * 0.1, "shake left: " + after + " px of " + before);
    }

    /** Decoder planes: stride, pixel step, offset, rotation. */
    static void planes() {
        int w = 64, h = 36, row = 150;
        for (int step = 1; step <= 2; step++) for (int rot : new int[]{0, 90, 180, 270}) {
            ByteBuffer b = ByteBuffer.allocate(20 + row * h);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) b.put(20 + y * row + x * step, (byte) (x < w / 2 ? y < h / 2 ? 10 : 200 : y < h / 2 ? 90 : 250));
            Gray g = Gray.shrink(b, 20, row, step, w, h, 32, rot);
            check(rot % 180 == 0 ? g.w == 32 && g.h == 18 : g.w == 18 && g.h == 32, "size");
            int[] q = {g.p[0] & 255, g.p[g.w - 1] & 255, g.p[(g.h - 1) * g.w] & 255, g.p[g.w * g.h - 1] & 255};   // corners: top left, top right, bottom left, bottom right
            int[] want = rot == 0 ? new int[]{10, 90, 200, 250} : rot == 90 ? new int[]{200, 10, 250, 90} : rot == 180 ? new int[]{250, 200, 90, 10} : new int[]{90, 250, 10, 200};
            check(java.util.Arrays.equals(q, want), "turned by " + rot + ": " + java.util.Arrays.toString(q));
        }
        Gray big = Gray.shrink(ByteBuffer.wrap(new byte[1921 * 1081]), 0, 1921, 1, 1921, 1081, 480, 90);
        check(big.w % 2 == 0 && big.h % 2 == 0 && Math.max(big.w, big.h) <= 480, "even sides for the face detector");
        check(Gray.shrink(ByteBuffer.wrap(new byte[200 * 100]), 0, 200, 1, 200, 100, 320, 0).w == 200, "small videos are not enlarged");
    }
}
