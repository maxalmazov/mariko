package com.example.autosubs;

import java.util.Arrays;

/** Masks: shapes, soft edge, inversion, places of the picture, and moving a mask with fingers. */
public class MaskTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(float a, float b, float d) { return Math.abs(a - b) <= d; }

    static Mask mask(int kind) { Mask m = new Mask(); m.kind = kind; return m; }

    static int[] draw(Mask m, int w, int h) {
        int[] px = new int[w * h];
        Arrays.fill(px, 0xFF336699);
        m.apply(px, w, h);
        return px;
    }

    static int a(int[] px, int w, int x, int y) { return px[y * w + x] >>> 24; }

    static void shapes() {
        int W = 200, H = 100;
        check(Arrays.stream(draw(mask(Mask.NONE), W, H)).allMatch(p -> p == 0xFF336699), "no mask: untouched");
        int[] r = draw(mask(Mask.RECT), W, H);
        check(a(r, W, 100, 50) == 255 && a(r, W, 0, 0) == 0 && a(r, W, 100, 5) == 0 && (r[50 * W + 100] & 0xFFFFFF) == 0x336699, "rectangle, colours stay");
        check(near(a(r, W, 40, 50), 128, 30) && near(a(r, W, 100, 20), 128, 30), "half transparent on the edge of 0.6 x 0.6");
        int[] e = draw(mask(Mask.ELLIPSE), W, H);
        check(a(e, W, 100, 50) == 255 && a(e, W, 45, 25) == 0 && a(r, W, 45, 25) > 200, "the ellipse has no corners");
        int[] l = draw(mask(Mask.LINEAR), W, H);
        check(a(l, W, 0, 10) == 255 && a(l, W, 199, 90) == 0 && near(a(l, W, 60, 50), 128, 30), "linear keeps the top");

        Mask sharp = mask(Mask.RECT);
        sharp.feather = 0;
        int[] s = draw(sharp, W, H);
        int between = 0;
        for (int x = 0; x < W; x++) if (a(s, W, x, 50) > 0 && a(s, W, x, 50) < 255) between++;
        check(between <= 2 && a(s, W, 41, 50) == 255 && a(s, W, 38, 50) == 0, "no soft edge");
        Mask soft = sharp.copy();
        soft.feather = 0.5f;
        int[] f = draw(soft, W, H);
        int prev = -1;
        for (int x = 0; x <= 100; x++) { check(a(f, W, x, 50) >= prev, "soft edge grows inwards"); prev = a(f, W, x, 50); }
        check(a(f, W, 20, 50) > 0 && a(f, W, 60, 50) < 255, "a wide soft edge reaches both ways");

        for (int k = Mask.RECT; k <= Mask.LINEAR; k++) {
            Mask m = mask(k);
            m.rot = 33; m.feather = 0.2f; m.cx = 0.3f;
            int[] p = draw(m, W, H);
            m.invert = true;
            int[] q = draw(m, W, H);
            for (int i = 0; i < p.length; i++) if (Math.abs((p[i] >>> 24) + (q[i] >>> 24) - 255) > 1) throw new AssertionError("inverted " + k + " at " + i);
            ok++;
        }
        // rotation is clockwise: the kept side of a line turns from up to right
        Mask t = mask(Mask.LINEAR);
        t.rot = 90;
        int[] q = draw(t, W, H);
        check(a(q, W, 190, 50) == 255 && a(q, W, 10, 50) == 0, "90 degrees keeps the right side");
        Mask u = mask(Mask.RECT);
        u.w = 0.9f; u.h = 0.1f; u.rot = 90; u.feather = 0;
        int[] v = draw(u, W, H);
        check(a(v, W, 100, 2) == 255 && a(v, W, 150, 50) == 0, "a wide bar stands up");
        u.rot = -90;
        check(Arrays.equals(v, draw(u, W, H)), "half a turn is the same bar");
        // half transparent input stays half transparent
        int[] h = {0x80FFFFFF};
        mask(Mask.RECT).apply(h, 1, 1);
        check(h[0] >>> 24 == 0x80 || h[0] >>> 24 < 0x80, "never more opaque than it was");
    }

    static Clip clip(int w, int h, int rot) {
        Clip c = new Clip();
        c.rawW = w; c.rawH = h; c.rot = rot;
        c.durationUs = 4_000_000;
        return c;
    }

    /** The matrix sent to the shader: a corner of the drawn square has the same mask coordinates as on the screen. */
    static void places() {
        for (int rot : new int[]{0, 90, 180, 270}) {
            Clip c = clip(1920, 1080, rot);
            c.setCrop(0.1f, 0.2f, 0.7f, 0.9f);
            Mask.Place p = Mask.video(c.rawW, c.rawH, rot, c.cropL, c.cropT, c.cropR, c.cropB, 0.5f, false);
            check(near(p.w, 0.6f * c.dispW() * 0.5f, 0.01f) && near(p.h, 0.7f * c.dispH() * 0.5f, 0.01f), "size of the cropped picture");
            // the decoder's top left corner is (-1, 1) of the square; turned clockwise it is somewhere else on the screen
            float x = -p.q[0] + p.q[1], y = -p.q[3] + p.q[4];
            float W = c.dispW() * 0.25f, H = c.dispH() * 0.25f;
            check(near(x, rot == 0 || rot == 270 ? -W : W, 0.1f) && near(y, rot == 0 || rot == 90 ? -H : H, 0.1f), "corner after a turn by " + rot);
        }
        Mask.Place q = Mask.video(400, 200, 0, 0, 0, 1, 1, 1f, true);
        check(q.w == 200 && q.h == 200 && q.l == -100 && q.t == -100, "a round window is the middle square");
        // mask centre has coordinates 0, 0
        Mask m = mask(Mask.RECT);
        m.cx = 0.25f; m.cy = 0.75f; m.rot = 40;
        float[] o = new float[6];
        m.toMask(q, o);
        float ax = (-100 + 50) / 200f, ay = (100 - 150) / 100f;   // square point under the mask centre
        check(near(o[0] * ax + o[1] * ay + o[2], 0, 0.001f) && near(o[3] * ax + o[4] * ay + o[5], 0, 0.001f), "centre");

        Clip ph = PhotoMotion.part(android.net.Uri.parse("file:///a"), "a", 400, 200);
        ph.photoFill = true;
        float[] r = Mask.picture(ph, 100, 100);
        check(near(r[2], 200, 0.01f) && near(r[3], 100, 0.01f) && near(r[0], -50, 0.01f), "a filling photo is wider than the frame");
        ph.photoFill = false;
        r = Mask.picture(ph, 100, 100);
        check(near(r[2], 100, 0.01f) && near(r[3], 50, 0.01f) && near(r[1], 25, 0.01f), "a whole photo has bars");
        float[] at = new float[8];
        PhotoMotion.place(ph, 0, 100, 100, at);
        Mask.Place pp = Mask.photo(ph, at, 100, 100);
        check(near(-pp.q[0] + pp.q[2], at[4], 0.01f) && near(pp.q[4] + pp.q[5], at[5], 0.01f), "photo corner");
    }

    /** Fingers on a mask of a rotated picture. */
    static void touch() {
        for (float pr : new float[]{0, 30, -120}) for (float mr : new float[]{0, 45, 170}) {
            MaskEdit e = new MaskEdit();
            e.place(500, 400, 300, 200, pr);
            Mask m = mask(Mask.RECT);
            m.cx = 0.4f; m.cy = 0.7f; m.rot = mr;
            float[] s = new float[2], b = new float[2];
            e.toScreen(m, 17, -9, s);
            e.toMask(m, s[0], s[1], b);
            check(near(b[0], 17, 0.01f) && near(b[1], -9, 0.01f), "there and back at " + pr + "/" + mr);

            // the centre follows the finger
            e.toScreen(m, 0, 0, s);
            check(e.down(m, s[0], s[1], 20) == MaskEdit.MOVE, "inside: move");
            e.drag(m, s[0] + 9, s[1] - 14);
            e.toScreen(m, 0, 0, b);
            check(near(b[0], s[0] + 9, 0.1f) && near(b[1], s[1] - 14, 0.1f), "centre under the finger at " + pr);

            // a handle follows the finger along its side, the centre stands
            float cx = m.cx, cy = m.cy, w = m.w, h = m.h;
            e.handle(m, MaskEdit.WIDTH, s);
            check(e.down(m, s[0] + 3, s[1], 20) == MaskEdit.WIDTH, "width handle");
            float[] t = new float[2];
            e.toScreen(m, e.halfW(m) + 30, 0, t);
            e.drag(m, t[0] + 3, t[1]);
            check(near(m.w, w + 60 / 300f, 0.002f) && m.h == h && m.cx == cx && m.cy == cy, "width by the handle");
            e.handle(m, MaskEdit.HEIGHT, s);
            check(e.down(m, s[0], s[1], 20) == MaskEdit.HEIGHT, "height handle");
        }
        MaskEdit e = new MaskEdit();
        e.place(100, 100, 200, 100, 0);
        Mask m = mask(Mask.ELLIPSE);
        e.pinchStart(m, 80, 100, 120, 100);
        e.pinch(m, 100, 60, 100, 140);            // twice as far, a quarter turn clockwise
        check(near(m.w, 1.2f, 0.001f) && near(m.h, 1.2f, 0.001f) && near(m.rot, 90, 0.01f), "pinch: size and turn");
        e.pinch(m, 100, -900, 100, 1100);
        check(near(m.w, Mask.MAX, 0.001f) && near(m.w, m.h, 0.001f), "largest size keeps the proportions");
        e.pinch(m, 99.5f, 100, 100.5f, 100);
        check(near(m.w, Mask.MIN, 0.001f), "smallest size");
        m = mask(Mask.ELLIPSE);
        e.pinchStart(m, 80, 100, 120, 100);
        e.pinch(m, 80, 101, 120, 102);
        check(m.rot == 0, "a small turn snaps");
        e.lift(m, 80, 100);
        float cx = m.cx;
        e.drag(m, 80, 100);
        check(m.cx == cx, "lifting one finger does not move the mask");
        e.drag(m, 9999, 100);
        check(m.cx == 1, "the centre stays inside the picture");
        Mask l = mask(Mask.LINEAR);
        check(e.down(l, 160, 100, 50) == MaskEdit.MOVE, "a line has no handles");
        e.pinchStart(l, 80, 100, 120, 100);
        e.pinch(l, 60, 60, 140, 140);
        check(l.w == 0.6f && near(l.rot, 45, 0.01f), "a line only turns");
    }

    static void values() {
        Mask m = Mask.of(new double[]{2, 0.1, 0.2, 9, 0.001, 500, 3, 1});
        check(m.kind == 2 && m.w == Mask.MAX && m.h == Mask.MIN && m.rot == 140 && m.feather == 0.5f && m.invert, "limits");
        check(Mask.of(m.values()).equals(m) && m.copy().equals(m) && m.copy() != m, "saved and copied");
        check(Mask.of(new double[0]).equals(new Mask()) && !new Mask().on() && new Mask().w == 0.6f && new Mask().feather == 0.05f, "defaults as on iOS");
        check(!Mask.of(new double[]{1, Double.NaN, 0, 1, 1, 0, 0, 0}).equals(m), "a broken number does not crash");
        check(Filters.FRAG.contains(Mask.GLSL) && VideoExporter.PIP_FRAG.contains("am * maskA()") && !VideoExporter.PIP_FRAG.contains("c * maskA()"), "shaders use it once");
    }

    public static void main(String[] x) {
        shapes();
        places();
        touch();
        values();
        System.out.println("MaskTest ok: " + ok);
    }
}
