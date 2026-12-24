package com.example.autosubs;

import java.util.Arrays;

/** Zoom points of the main video: the window, the points, and the picture with crop, stabilization, reframe, speed, split and trim. */
public class ZoomTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(double a, double b, double e) { return Math.abs(a - b) <= e; }

    static final long S = 1_000_000;

    static Clip part(long from, long seconds, ZoomKey... k) {
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("file:///a.mp4");
        c.rawW = 1920; c.rawH = 1080;
        c.srcStartUs = from * S;
        c.durationUs = seconds * S;
        c.srcDurUs = 60 * S;
        c.zoomKeys = k;
        return c;
    }

    static ZoomKey key(double s, double zoom, double cx, double cy) { return new ZoomKey(Math.round(s * S), zoom, cx, cy, ZoomKey.WHOLE_WAY, false); }

    static boolean inside(ZoomWindow w) { return w.x >= -1e-12 && w.y >= -1e-12 && w.x + w.size <= 1 + 1e-12 && w.y + w.size <= 1 + 1e-12 && w.zoom() >= 1 - 1e-12 && w.zoom() <= 2 + 1e-9; }

    static void window() {
        for (double z : new double[]{0.5, 1, 1.3, 2, 5}) for (double c : new double[]{-1, 0, 0.1, 0.5, 0.95, 1, 3}) check(inside(new ZoomWindow(z, c, 1 - c)), "inside " + z + " " + c);
        ZoomKey[] k = {key(1, 1, 0.5, 0.5), key(3, 2, 1, 0), key(4, 1.2, 0, 1)};
        check(ZoomWindow.at(k, 0).matches(k[0].window()) && ZoomWindow.at(k, 9 * S).matches(k[2].window()), "held before the first and after the last");
        ZoomWindow last = ZoomWindow.at(k, S);
        for (long t = S; t <= 4 * S; t += 10_000) {
            ZoomWindow w = ZoomWindow.at(k, t);
            check(inside(w) && Math.abs(w.x - last.x) < 0.02 && Math.abs(w.size - last.size) < 0.02, "smooth at " + t);
            last = w;
        }
        check(near(ZoomWindow.at(k, 2 * S).size, 0.75, 1e-9), "half way");
        for (long travel : new long[]{S, 0, 10 * S}) {
            ZoomKey[] t = {key(0, 1, 0.5, 0.5), new ZoomKey(4 * S, 2, 0.5, 0.5, travel, false)};
            if (travel == S) check(ZoomWindow.at(t, 2.9 * S).size == 1 && near(ZoomWindow.at(t, 3.5 * S).size, 0.75, 1e-9), "one second of travel");
            else if (travel == 0) check(ZoomWindow.at(t, 4 * S - 1).size == 1 && near(ZoomWindow.at(t, 4 * S).size, 0.5, 1e-9), "at once");
            else check(near(ZoomWindow.at(t, 2 * S).size, 0.75, 1e-9), "longer than the way: the whole way");
        }
        ZoomWindow w = new ZoomWindow(1.5, 0.5, 0.5), c = w.pinched(1.2, 0.8, 0.3);
        check(near(c.zoom(), 1.8, 1e-9) && near(w.x + 0.8 * w.size, c.x + 0.8 * c.size, 1e-9) && near(w.y + 0.3 * w.size, c.y + 0.3 * c.size, 1e-9), "the place stays under the fingers");
        check(near(w.dragged(0.1, 0).x, w.x - 0.1 * w.size, 1e-9), "the picture moves with the finger");
        check(w.pinched(0.1, 0.8, 0.3).matches(ZoomWindow.ALL) && near(w.pinched(10, 0.8, 0.3).zoom(), 2, 1e-9), "limits");
        check(ZoomWindow.ALL.pinched(1.02, 0, 0).size == 1 && ZoomWindow.ALL.pinched(1.04, 0, 0).size < 1, "below 1.03 is the whole picture");
        check(ZoomWindow.ALL.dragged(0.5, 0.5).matches(ZoomWindow.ALL), "nothing to drag");
    }

    static void points() {
        Clip c = part(5, 10);
        ZoomPoints.set(c, ZoomWindow.ALL, 2 * S);
        check(c.zoomKeys.length == 0, "nothing to zoom, no point");
        ZoomPoints.set(c, new ZoomWindow(1.5, 0.5, 0.5), 2 * S);
        ZoomPoints.set(c, new ZoomWindow(1.4, 0.5, 0.5), 2 * S + 50_000);
        ZoomPoints.set(c, ZoomWindow.ALL, 6 * S);
        check(c.zoomKeys.length == 2 && c.zoomKeys[0].us == 7 * S && c.zoomKeys[1].us == 11 * S && near(c.zoomKeys[0].zoom, 1.4, 1e-9), "set and replaced");
        check(ZoomPoints.near(c, 6 * S + 50_000).index == 1 && ZoomPoints.near(c, 5 * S) == null, "the near one");
        ZoomPoints.move(c, 0, 9 * S);
        check(ZoomPoints.shown(c).get(0).local == 5_900_000, "not past the next one");
        ZoomPoints.move(c, 0, -3 * S);
        check(ZoomPoints.shown(c).get(0).local == 0, "not past the start");
        ZoomKey[] same = c.zoomKeys;
        ZoomPoints.move(c, 0, -5 * S);
        check(c.zoomKeys == same, "did not move: nothing changed");
        ZoomPoints.remove(c, 1);
        check(c.zoomKeys.length == 1, "removed");

        c = part(0, 10, new ZoomKey(S, 1.2, 0.5, 0.5, 400_000, true), new ZoomKey(5 * S, 1, 0.5, 0.5, ZoomKey.WHOLE_WAY, true));
        ZoomPoints.set(c, new ZoomWindow(1.2, 0.5, 0.5), S);
        check(c.zoomKeys[0].auto, "the same place: still automatic");
        ZoomPoints.set(c, new ZoomWindow(1.3, 0.5, 0.5), S);
        check(!c.zoomKeys[0].auto && c.zoomKeys[0].travelUs == 400_000, "changed: belongs to the user");
        ZoomPoints.instant(c, 1, true);
        check(!c.zoomKeys[1].auto && c.zoomKeys[1].travelUs == 0, "at once");
        ZoomPoints.instant(c, 1, false);
        check(c.zoomKeys[1].travelUs == ZoomKey.WHOLE_WAY, "and back");

        c = part(5, 4, key(1, 2, 0.5, 0.5), key(7, 1.5, 0.5, 0.5));
        ZoomPoints.remove(c, 1);
        check(c.zoomKeys.length == 0, "the last visible point takes the hidden ones with it");
    }

    static void same(Clip c, ZoomKey[] k, String what) {
        for (long t = 0; t <= c.durationUs; t += 250_000) check(ZoomPoints.at(c, t).matches(ZoomWindow.at(k, c.map().sourceAt(t))), what + " at " + t);
    }

    static void edits() {
        ZoomKey[] k = {key(4, 1, 0.5, 0.5), key(8, 1.8, 0.3, 0.6), key(12, 1, 0.5, 0.5)};
        Clip c = part(3, 10, k);
        c.changeCurve(new float[]{0.5f, 1, 3, 1, 0.5f});
        same(c, k, "curve");
        Clip copy = c.duplicate();
        long full = c.durationUs;
        long at = full * 55 / 100;
        double seam = c.map().sourceAt(at);
        Clip tail = c.splitAt(at);
        same(c, k, "head");
        same(tail, k, "tail");
        same(copy, k, "copy");
        check(ZoomPoints.at(tail, 0).matches(ZoomWindow.at(k, seam)), "the cut is not seen");
        ZoomPoints.set(copy, new ZoomWindow(2, 0.5, 0.5), 0);
        check(c.zoomKeys == k && copy.zoomKeys.length > k.length, "a copy is edited on its own");
        Clip t = part(3, 10, k);
        t.trimTo(6 * S, 3 * S);
        same(t, k, "trimmed");
        check(ZoomPoints.shown(t).size() == 1 && ZoomPoints.shown(t).get(0).local == 2 * S, "one point is left in it");
    }

    static Clip rich() {
        Clip c = part(0, 10);
        c.setCrop(0.2f, 0, 1, 1);
        long[] t = new long[301];
        int[] x = new int[301], y = new int[301];
        for (int i = 0; i < 301; i++) {
            t[i] = i * 33_333L;
            x[i] = (int) (8000 * Math.sin(i));
            y[i] = (int) (6000 * Math.cos(i * 1.3));
        }
        c.framing.shake = new Shake(t, x, y);
        c.framing.steady = true;
        c.framing.follow = true;
        c.framing.faces = new FaceTrack(new long[]{0, 5 * S, 10 * S}, new int[][]{{6500, 3000, 1000, 2000}, {4500, 3000, 1000, 2000}, {5500, 3000, 1000, 2000}});
        return c;
    }

    static void picture() {
        for (double aspect : new double[]{9 / 16.0, 16 / 9.0}) for (int mode = 0; mode < 8; mode++) {
            Clip c = rich();
            if ((mode & 1) == 0) c.setCrop(0, 0, 1, 1);
            if ((mode & 2) == 0) c.framing.steady = false;
            if ((mode & 4) == 0) c.framing.follow = false;
            MovingFrame plain = MovingFrame.of(c, aspect);
            double[] all = {c.cropL, c.cropT, c.cropR, c.cropB};
            c.zoomKeys = new ZoomKey[]{key(0, 1, 0.5, 0.5), key(4, 2, 0, 1), key(8, 1.5, 0.9, 0.2)};
            MovingFrame m = MovingFrame.of(c, aspect);
            check(m != null && m != plain && MovingFrame.of(c, aspect) == m, "noticed, and counted once");
            check(near(m.w, plain == null ? c.effW() : plain.w, 1) && near(m.h, plain == null ? c.effH() : plain.h, 1), "the picture keeps its size");
            for (long us = 0; us < 10 * S; us += 130_000) {
                double[] b = plain == null ? all : plain.at(us), r = m.at(us);
                ZoomWindow z = ZoomWindow.at(c.zoomKeys, us);
                double w = b[2] - b[0], h = b[3] - b[1];
                check(near(r[0], b[0] + w * z.x, 1e-9) && near(r[1], b[1] + h * z.y, 1e-9) && near(r[2] - r[0], w * z.size, 1e-9) && near(r[3] - r[1], h * z.size, 1e-9), "the last step, mode " + mode);
                check(r[0] >= c.cropL - 1e-9 && r[1] >= c.cropT - 1e-9 && r[2] <= c.cropR + 1e-9 && r[3] <= c.cropB + 1e-9, "never outside the crop");
                check(near(m.enlarged(r), (plain == null ? 1 : plain.zoom) * z.zoom(), 1e-9), "how much it is enlarged");
            }
            c.zoomKeys = ZoomKey.NONE;
            MovingFrame n = MovingFrame.of(c, aspect);
            check(plain == null ? n == null : Arrays.equals(n.at(3 * S), plain.at(3 * S)), "taken off: as before");
        }
        Clip c = part(0, 10, key(0, 1, 0.5, 0.5), key(4, 1, 0.5, 0.5));
        check(MovingFrame.of(c, 1) == null, "points that do not zoom: the old way of drawing");
        c.zoomKeys = new ZoomKey[]{key(0, 2, 0.5, 0.5)};
        check(MovingFrame.of(c, 1) != null, "one point zooms the whole part");
        c.photo = true;
        check(MovingFrame.of(c, 1) == null && ZoomPoints.at(c, 0).size == 1, "a photo has its own motion");

        c = part(0, 10, key(0, 1, 0.5, 0.5), key(4, 2, 0.25, 0.25));
        Clip still = FreezeFrame.still(android.net.Uri.parse("file:///s.png"), 1920, 1080, c);
        MovingFrame.freeze(still, c, 16 / 9.0, 2 * S);
        check(near(still.cropL, 0, 1e-6) && near(still.cropR, 0.75, 1e-6) && near(still.cropB, 0.75, 1e-6) && still.zoomKeys.length == 0, "a freeze frame keeps the zoom of its moment");
    }

    static void undo() {
        Project.clearAll();
        Clip c = part(0, 10);
        Project.clips.add(c);
        Project.beginGesture();
        for (double z : new double[]{1.1, 1.3, 1.5}) {
            Project.gestureStep();
            c.zoomKeys = ZoomKey.NONE;
            ZoomPoints.set(c, ZoomWindow.ALL.pinched(z, 0.5, 0.5), 2 * S);
        }
        Project.endGesture();
        check(Project.undoSteps() == 1 && c.zoomKeys.length == 1 && near(c.zoomKeys[0].zoom, 1.5, 1e-9), "one gesture is one step and one point");
        check(Project.pop() && c.zoomKeys.length == 0 && !Project.canUndo(), "undone");
        check(Project.redo() && c.zoomKeys.length == 1, "redone");
        ZoomKey[] was = c.zoomKeys;
        Project.beginGesture();
        Project.gestureStep();
        ZoomPoints.set(c, ZoomWindow.ALL, 2 * S);
        c.zoomKeys = was;
        Project.endGesture();
        check(Project.undoSteps() == 1, "came back to where it was: no step");
        Project.clearAll();
    }

    static void pick() {
        MaskEdit p = new MaskEdit();
        p.place(100, 100, 80, 40, 90);   // turned: its right side looks down
        float[] u = ColorPick.inside(p, 100, 139);
        check(u != null && near(u[0], 0.9875, 1e-4) && near(u[1], 0.5, 1e-4), "a turned window");
        u = ColorPick.inside(p, 119, 100);
        check(u != null && near(u[1], 0.025, 1e-4), "its top is on the right");
        check(ColorPick.inside(p, 139, 100) == null && ColorPick.inside(p, 100, 141) == null, "beside it");
        int[] px = new int[400];
        Arrays.fill(px, 0xFF102030);
        px[10 * 20 + 10] = 0xFF102030 + 49 * 0x010000;
        check(ColorPick.average(px, 20, 20, 0.52f, 0.52f) == 0x112030, "49 pixels are averaged");
        check(ColorPick.average(px, 20, 20, 0, 1) == 0x102030, "also in the corner");
        int[] a = {0xFF20C050}, none = a.clone(), full = a.clone(), old = a.clone();
        Keying.apply(a, none, 1, 1, 0, 0, true, 0x00B140, 5, 10, 0);
        Keying.apply(a, full, 1, 1, 0, 0, true, 0x00B140, 5, 10, 100);
        Keying.apply(a, old, 1, 1, 0, 0, true, 0x00B140, 5, 10, 80);
        check((none[0] & 0xFFFFFF) == 0x20C050 && spread(full[0]) < spread(old[0]) && spread(old[0]) < spread(none[0]), "the tint goes with the strength");
        AudioItem w = new AudioItem();
        check(w.keySpill == 80, "the old strength is the default");
        w.keySpill = 35;
        AudioItem b = w.copy();
        check(b.keySpill == 35 && b.same(w), "copied");
        b.keySpill = 20;
        check(!b.same(w), "seen by undo");
        w.restore(b);
        check(w.keySpill == 20, "restored");
    }

    static int spread(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    public static void main(String[] a) {
        window();
        points();
        edits();
        picture();
        undo();
        pick();
        System.out.println("ZoomTest ok: " + ok);
    }
}
