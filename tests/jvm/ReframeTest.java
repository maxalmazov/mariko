package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Port of ReframeTests.swift, plus cropped parts and false faces. */
public class ReframeTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final double WIDE = 16 / 9.0, TALL = 9 / 16.0, W = Reframe.window(WIDE, TALL);

    static double[] face(double x, double size) { return new double[]{x - size / 2, 0.4 - size / 2, size, size}; }
    static double[] face(double x) { return face(x, 0.2); }

    interface F { double[][] at(double t); }

    static List<Reframe.Sample> samples(double seconds, F f) {
        List<Reframe.Sample> l = new ArrayList<>();
        for (int i = 0; i / 3.0 <= seconds + 1e-9; i++) l.add(new Reframe.Sample(Math.round(i * 1e6 / 3), Arrays.asList(f.at(i / 3.0))));
        return l;
    }

    static double spread(double[] v) { return Arrays.stream(v).max().getAsDouble() - Arrays.stream(v).min().getAsDouble(); }

    static double[] path(double s, F f) { return Reframe.path(samples(s, f), WIDE, TALL).cx; }

    public static void main(String[] a) {
        check(Math.abs(W - 0.3164) < 0.001 && Reframe.window(0.5, TALL) == 1, "the window is the vertical slice");
        check(Arrays.stream(path(5, t -> new double[][]{face(0.7)})).allMatch(x -> Math.abs(x - 0.7) < 0.001), "a still face gives a still frame");
        check(Arrays.stream(path(3, t -> new double[0][])).allMatch(x -> x == 0.5), "no faces keep the middle");
        check(Arrays.stream(path(3, t -> new double[][]{face(0.02)})).allMatch(x -> x >= W / 2 - 1e-4 && x <= 1 - W / 2 + 1e-4), "the window never leaves the picture");
        check(spread(path(4, t -> new double[][]{face(0.5 + 0.02 * Math.sin(t * 7))})) < 0.025, "small moves inside the dead zone are ignored");
        Reframe.Path p = Reframe.path(samples(8, t -> new double[][]{face(t < 2 ? 0.25 : 0.75)}), WIDE, TALL);
        check(Math.abs(p.cx[p.cx.length - 1] - 0.75) < 0.02, "follows a moving face");
        for (int i = 1; i < p.cx.length; i++) check(Math.abs(p.cx[i] - p.cx[i - 1]) <= Reframe.MAX_SPEED * (p.t[i] - p.t[i - 1]) / 1e6 + 1e-9, "speed limit");
        check(spread(path(6, t -> {
            double[] l = face(0.25, 0.2), r = face(0.75, 0.21);
            return (int) (t * 3 + 1e-6) % 2 == 0 ? new double[][]{l, r} : new double[][]{r, l};
        })) < 0.01, "does not jump between two similar faces");
        F two = t -> t < 2 - 1e-6 ? new double[][]{face(0.25, 0.12)} : new double[][]{face(0.25, 0.12), face(0.7, 0.35)};
        p = Reframe.path(samples(6, two), WIDE, TALL);
        int k = 0;
        while (p.t[k] < 2_200_000) k++;
        check(Math.abs(p.cx[k] - 0.25) < 0.02 && p.cx[p.cx.length - 1] > 0.6, "switches to a much more prominent face only after a while");
        // the other face shows up for half a second only
        p = Reframe.path(samples(6, t -> t > 1.9 && t < 2.6 ? new double[][]{face(0.25, 0.12), face(0.7, 0.35)} : new double[][]{face(0.25, 0.12)}), WIDE, TALL);
        check(spread(p.cx) < 0.01, "a passer-by does not take the frame");
        p = new Reframe.Path(new long[]{0, 2_000_000}, new double[]{0.3, 0.7});
        check(Math.abs(Reframe.center(p, 1_000_000, 0, 0.3) - 0.5) < 1e-9 && Math.abs(Reframe.center(p, 1_000_000, 0.1, 0.3) - 0.6) < 1e-9
                && Math.abs(Reframe.center(p, 5_000_000, 0.5, 0.3) - 0.85) < 1e-9 && Reframe.center(null, 1, 0, 0.3) == 0.5, "between keys, with the manual shift");
        check(Reframe.vertical(TALL) && !Reframe.vertical(0.8) && !Reframe.vertical(1) && !Reframe.vertical(WIDE), "only vertical formats");

        // ---- cropped parts: the face is found on the whole frame, the picture is what the crop left
        Clip c = new Clip();
        c.rawW = 1920; c.rawH = 1080;
        List<Reframe.Sample> s = samples(6, t -> new double[][]{{0.55 + (t > 3 ? 0.2 : 0), 0.3, 0.1, 0.2}});
        c.framing.faces = FaceTrack.of(s);
        c.framing.follow = true;
        for (float[] cr : new float[][]{{0, 0, 1, 1}, {0.2f, 0, 1, 1}, {0.4f, 0.1f, 0.95f, 0.8f}, {0.3f, 0.2f, 0.99f, 0.6f}}) {
            c.setCrop(cr[0], cr[1], cr[2], cr[3]);
            MovingFrame m = MovingFrame.of(c, TALL);
            for (long t : new long[]{1_000_000, 6_000_000}) {
                double[] r = m.at(t);
                double x = t < 3_000_000 ? 0.6 : 0.8;   // the middle of the face
                double half = (r[2] - r[0]) / 2, want = Math.max(cr[0] + half, Math.min(cr[2] - half, x));
                check(Math.abs((r[0] + r[2]) / 2 - want) < 0.012, "crop " + Arrays.toString(cr) + " at " + t + ": " + (r[0] + r[2]) / 2 + ", wanted " + want);
                check(Math.abs((r[2] - r[0]) * 1920 / ((r[3] - r[1]) * 1080) - TALL) < 1e-3, "the window is 9:16");
            }
        }
        // a face that the crop removed is not followed
        c.setCrop(0, 0, 0.5f, 1);
        check(Math.abs(MovingFrame.of(c, TALL).at(0)[0] + MovingFrame.of(c, TALL).at(0)[2] - 0.5) < 1e-6, "nobody in the crop: the middle of it");

        // ---- false faces: seen once and nowhere near
        List<Reframe.Sample> n = Reframe.steady(samples(5, t -> Math.abs(t - 2) < 0.1 ? new double[][]{face(0.3), face(0.9, 0.4)} : new double[][]{face(0.3)}));
        check(n.stream().allMatch(x -> x.faces.size() == 1 && x.faces.get(0)[2] == 0.2), "a face seen in one frame only is dropped");
        n = Reframe.steady(samples(5, t -> (int) (t * 3 + 1e-6) % 2 == 0 ? new double[][]{face(0.3 + t * 0.05)} : new double[0][]));
        check(n.stream().filter(x -> x.faces.size() == 1).count() == 8, "a real face that is missed now and then stays");
        // ---- from the eyes to the face, as the system detector reports it
        double[] e = FaceFinder.byEyes(240, 100, 40, 0.52, 480, 270);
        check(Math.abs(e[0] + e[2] / 2 - 0.5) < 1e-9 && Math.abs(e[2] * 480 - 92) < 1e-6 && Math.abs(e[3] * 270 - 92) < 1e-6 && e[1] * 270 < 100 - 30 && (e[1] + e[3]) * 270 > 100 + 50, "a square from the brows to the chin");
        check(FaceFinder.byEyes(240, 100, 5, 0.6, 480, 270) == null && FaceFinder.byEyes(240, 100, 200, 0.6, 480, 270) == null && FaceFinder.byEyes(240, 100, 40, 0.2, 480, 270) == null
                && FaceFinder.byEyes(-3, 100, 40, 0.6, 480, 270) == null && FaceFinder.byEyes(240, 100, Double.NaN, 0.6, 480, 270) == null, "implausible faces are skipped");
        FaceTrack t = new FaceTrack(new long[]{0, 1_000_000}, new int[][]{{}, {}});
        check(!t.any() && t.covers(500_000, 1_500_000) && !t.covers(0, 3_000_000), "no faces; a part longer than the search");
        System.out.println("ReframeTest ok: " + ok);
    }
}
