package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The moving frame: which part of the picture is seen, in time and in space, and what the fingers and a still get from it. */
public class MovingFrameTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(double a, double b, double d) { return Math.abs(a - b) <= d; }

    static final double TALL = 9 / 16.0;

    /** 1.7 Hz shake with a slow pan, whole frame fractions. */
    static double shakeX(double us) { return 0.012 * Math.sin(us / 1e6 * 2 * Math.PI * 1.7) + us / 1e6 * 0.004; }
    static double shakeY(double us) { return 0.009 * Math.cos(us / 1e6 * 2 * Math.PI * 1.9); }

    static Clip clip(int rot) {
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("content://v");
        c.rawW = rot % 180 == 0 ? 1920 : 1080; c.rawH = rot % 180 == 0 ? 1080 : 1920; c.rot = rot;   // upright 1920x1080
        c.srcDurUs = 30_000_000; c.srcStartUs = 4_000_000; c.durationUs = 8_000_000;
        long[] t = new long[121];
        double[] x = new double[t.length], y = new double[t.length];
        for (int i = 0; i < t.length; i++) { t[i] = 4_000_000 + i * 100_000L; x[i] = shakeX(t[i]); y[i] = shakeY(t[i]); }
        c.framing.shake = Shake.of(t, x, y);
        c.framing.steady = true;
        c.framing.steadyPct = 100;
        return c;
    }

    /** How far a fixed thing in the scene wanders over the finished picture, fractions of it, without the slow pan. */
    static double wander(Clip c, double aspect, long from, long to) {
        MovingFrame m = MovingFrame.of(c, aspect);
        double x0 = 9, x1 = -9, y0 = 9, y1 = -9;
        for (long t = from; t < to; t += 33_333) {
            double[] r = m == null ? new double[]{c.cropL, c.cropT, c.cropR, c.cropB} : m.at(t);
            double x = (0.6 + shakeX(t) - r[0]) / (r[2] - r[0]) - (t - from) / 1e6 * 0.004 / (r[2] - r[0]), y = (0.5 + shakeY(t) - r[1]) / (r[3] - r[1]);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        return Math.max(x1 - x0, y1 - y0);
    }

    static void space() {
        for (int rot : new int[]{0, 90, 180, 270}) for (float[] cr : new float[][]{{0, 0, 1, 1}, {0.3f, 0.2f, 0.9f, 0.8f}}) {
            Clip c = clip(rot);
            c.setCrop(cr[0], cr[1], cr[2], cr[3]);
            double steady = wander(c, 16 / 9.0, 5_000_000, 11_000_000);
            c.framing.steady = false;
            double raw = wander(c, 16 / 9.0, 5_000_000, 11_000_000);
            // the iOS version under-corrects a cropped part: there the rest would be about 40 % of the shake
            check(steady < raw * 0.2, "rot " + rot + " crop " + Arrays.toString(cr) + ": " + steady + " of " + raw);
        }
        Clip c = clip(0);
        c.setCrop(0.25f, 0, 1, 1);
        MovingFrame m = MovingFrame.of(c, 16 / 9.0);
        check(near(m.w, 1440, 0.01) && near(m.h, 1080, 0.01), "stabilization keeps the size of the picture");
        c.framing.steady = false;
        check(MovingFrame.of(c, 16 / 9.0) == null, "switched off: the old way of drawing");
        c.framing.follow = true;
        c.framing.faces = new FaceTrack(new long[]{4_000_000, 12_000_000}, new int[][]{{5500, 3000, 1000, 2000}, {5500, 3000, 1000, 2000}});
        check(MovingFrame.of(c, 16 / 9.0) == null && MovingFrame.of(c, 0.8) == null && MovingFrame.of(c, 1) == null, "following waits for a vertical format");
        m = MovingFrame.of(c, TALL);
        check(m != null && near(m.w, 1080 * TALL, 0.01) && MovingFrame.of(c, TALL) == m, "in 9:16 it works, and is counted once");
        c.framing.shiftPct = 10;
        MovingFrame n = MovingFrame.of(c, TALL);
        check(n != m && near(n.at(5e6)[0] - m.at(5e6)[0], 0.075, 1e-6), "the shift is a part of the picture's width");
        c.setCrop(0.4f, 0, 0.7f, 1);
        check(MovingFrame.of(c, TALL) == null, "a part that is not wider than 9:16 stays as it is");
        c.setCrop(0, 0, 1, 1);
        c.photo = true;
        check(MovingFrame.of(c, TALL) == null, "photos have no moving frame");
        // following inside a stabilized picture: the face stays where it is, the shake goes
        c = clip(0);
        c.framing.follow = true;
        c.framing.faces = new FaceTrack(new long[]{4_000_000, 12_000_000}, new int[][]{{5500, 3000, 1000, 2000}, {5500, 3000, 1000, 2000}});
        m = MovingFrame.of(c, TALL);
        double[] r = m.at(8_000_000);
        check(near((0.6 - r[0]) / (r[2] - r[0]), 0.5, 0.08) && wander(c, TALL, 5_000_000, 11_000_000) < 0.02, "face in the middle, no shake");
    }

    /** Whatever happens to the time of a part, one moment of the file has one frame. */
    static void time() {
        Clip c = clip(0);
        MovingFrame m = MovingFrame.of(c, 1);
        List<Clip> parts = new ArrayList<>();
        Clip fast = clip(0);
        fast.framing = c.framing.copy();
        fast.changeSpeed(2.5f);
        parts.add(fast);
        Clip curve = clip(0);
        curve.framing = c.framing.copy();
        curve.changeCurve(SpeedCurve.PRESETS[1]);
        Clip tail = curve.splitAt(curve.durationUs / 3), copy = curve.duplicate();
        check(tail.framing != curve.framing && tail.framing.shake == curve.framing.shake && copy.framing.same(curve.framing), "split and copy keep the measurement and own their settings");
        parts.addAll(Arrays.asList(curve, tail, copy));
        Clip trim = clip(0);
        trim.framing = c.framing.copy();
        trim.trimTo(6_000_000, 3_000_000);
        parts.add(trim);
        for (Clip p : parts) {
            MovingFrame n = MovingFrame.of(p, 1);
            check(near(n.zoom, m.zoom, 1e-12), "pieces of one part have one zoom: no jump at the cut");
            for (long l = 0; l < p.durationUs; l += 50_000) {
                double src = p.map().sourceAt(l);
                if (!Arrays.equals(n.at(src), m.at(src))) throw new AssertionError("differs at " + l);
            }
            ok++;
        }
        check(near(tail.map().sourceAt(0), curve.map().sourceAt(curve.durationUs), 1), "the join is one moment");
        copy.framing.steadyPct = 10;
        check(curve.framing.steadyPct == 100, "a copy is edited on its own");
    }

    /** Preview matrix and export matrix put every point of the frame on the same place of the picture. */
    static void matrices() {
        double[] r = {0.31, 0.12, 0.62, 0.77};
        float[] m = new float[16];
        MovingFrame.fill(r, m);
        // corners of the visible rectangle, in the -1..1 square of the whole frame, go to the corners of the window
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? r[0] : r[2]) * 2 - 1, y = 1 - (i < 2 ? r[1] : r[3]) * 2;
            check(near(m[0] * x + m[12], i % 2 == 0 ? -1 : 1, 1e-5) && near(m[5] * y + m[13], i < 2 ? 1 : -1, 1e-5), "corner " + i);
        }
        Mask.Place p = GlPreview.windowPlace(r, 300, 500);
        check(near(p.w, 300, 0.01) && near(p.h, 500, 0.01), "the mask belongs to the visible picture");
    }

    /** A mask is drawn and touched on the picture that is seen. */
    static void touch() {
        for (int k = 0; k < 2; k++) {
            Clip c = clip(0);
            c.setCrop(0.1f, 0.05f, 0.95f, 0.9f);
            double aspect = 16 / 9.0;
            float W = 800, H = 450;
            if (k == 1) {
                c.framing.follow = true;
                c.framing.faces = new FaceTrack(new long[]{4_000_000, 12_000_000}, new int[][]{{6500, 3000, 1000, 2000}, {1500, 3000, 1000, 2000}});
                aspect = TALL; W = 450; H = 800;
            }
            c.mask.kind = Mask.RECT;
            c.mask.cx = 0.3f; c.mask.cy = 0.6f; c.mask.w = 0.4f; c.mask.h = 0.2f; c.mask.rot = 20;
            float[] pic = MovingFrame.picture(c, aspect, W, H);
            if (k == 1) check(near(pic[0], 0, 0.5) && near(pic[1], 0, 0.5) && near(pic[2], W, 0.5) && near(pic[3], H, 0.5), "the picture fills the 9:16 frame");
            MaskEdit e = new MaskEdit();
            e.place(pic[0] + pic[2] / 2, pic[1] + pic[3] / 2, pic[2], pic[3], 0);
            float[] a = new float[2], row = new float[6], size = new float[4];
            for (long t : new long[]{4_300_000, 7_100_000, 11_000_000}) {
                double[] r = MovingFrame.of(c, aspect).at(t);
                // the shader's mask for this very frame, in the same picture
                Mask.Place pl = GlPreview.windowPlace(r, pic[2], pic[3]);
                c.mask.toMask(pl, row);
                c.mask.size(pl.w, pl.h, size);
                e.handle(c.mask, MaskEdit.WIDTH, a);     // the finger's handle: it must lie on the edge of the drawn mask
                double fx = r[0] + (a[0] - pic[0]) / pic[2] * (r[2] - r[0]), fy = r[1] + (a[1] - pic[1]) / pic[3] * (r[3] - r[1]);
                double qx = fx * 2 - 1, qy = 1 - fy * 2;   // the point in the -1..1 square of the whole frame
                double mx = row[0] * qx + row[1] * qy + row[2], my = row[3] * qx + row[4] * qy + row[5];
                check(near(Math.abs(mx), size[0], 0.2) && near(my, 0, 0.2), "case " + k + " at " + t + ": handle at " + mx + ", " + my + ", edge " + size[0]);
            }
        }
        Clip c = clip(0);
        c.framing = new Framing();
        check(Arrays.equals(MovingFrame.picture(c, 1, 400, 400), Mask.picture(c, 400, 400)), "an ordinary part: as before");
    }

    static void still() {
        Clip c = clip(90);
        c.framing.follow = true;
        c.framing.faces = new FaceTrack(new long[]{4_000_000, 12_000_000}, new int[][]{{6500, 3000, 1000, 2000}, {1500, 3000, 1000, 2000}});
        long src = 7_777_000;
        double[] r = MovingFrame.of(c, TALL).at(src);
        Clip s = FreezeFrame.still(android.net.Uri.parse("file:///s"), 1920, 1080, c);
        MovingFrame.freeze(s, c, TALL, src);
        check(near(s.cropL, r[0], 1e-6) && near(s.cropT, r[1], 1e-6) && near(s.cropR, r[2], 1e-6) && near(s.cropB, r[3], 1e-6), "the still shows what was seen");
        check(s.framing.blank() && MovingFrame.of(s, TALL) == null, "and does not move");
        float[] at = new float[8];
        PhotoMotion.place(s, 0, 1080, 1920, at);
        check(near(at[PhotoMotion.DR] - at[PhotoMotion.DL], 1080, 2) && near(at[PhotoMotion.DB] - at[PhotoMotion.DT], 1920, 2), "it fills the frame like the video");
        Clip plain = clip(0);
        plain.framing = new Framing();
        plain.setCrop(0.1f, 0, 1, 1);
        s = FreezeFrame.still(android.net.Uri.parse("file:///s"), 1920, 1080, plain);
        MovingFrame.freeze(s, plain, TALL, src);
        check(s.cropL == 0.1f && s.cropR == 1, "an ordinary part: the crop, as before");
    }

    static void clock() {
        FrameClock k = new FrameClock();
        k.hold(5_000_000);
        check(k.at(123, 456) == 5_000_000, "standing");
        long now = 9_000_000_000_000L;
        k.run(5_000_000, now, 2);
        check(k.at(now + 20_000_000, now + 5_000_000) == 5_040_000, "the time the frame is shown, at double speed");
        check(k.at(77, now + 5_000_000) == 5_010_000, "a strange frame stamp: the phone's clock");
        k.stop(now + 30_000_000);
        check(k.at(now + 90_000_000, now + 90_000_000) == 5_060_000, "paused");
    }

    public static void main(String[] a) {
        space();
        time();
        matrices();
        touch();
        still();
        clock();
        System.out.println("MovingFrameTest ok: " + ok);
    }
}
