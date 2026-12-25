package com.example.autosubs;

/** Enlarging the view, the loupe and handles of small objects (docs/design.md, 11.2 and 11.3). */
public class FocusTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.02f; }

    static void lens() {
        ViewZoom z = new ViewZoom();
        check(!z.on() && z.mapX(50) == 50, "nothing at first");
        z.start(200, 300, 100);
        z.move(240, 310, 300, 400, 800);
        check(near(z.z, 3) && near(z.mapX(200), 240) && near(z.mapY(300), 310), "the point under the fingers follows them");
        check(near(z.backX(z.mapX(77)), 77) && near(z.backY(z.mapY(33)), 33), "there and back");
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 3000; i++) {
            if (r.nextInt(4) == 0) z.start(r.nextFloat() * 400, r.nextFloat() * 800, 20 + r.nextFloat() * 300);
            z.move(r.nextFloat() * 400, r.nextFloat() * 800, 20 + r.nextFloat() * 900, 400, 800);
            check(z.z >= 1 && z.z <= ViewZoom.MAX && z.mapX(0) <= 0.01f && z.mapX(400) >= 399.9f && z.mapY(0) <= 0.01f && z.mapY(800) >= 799.9f, "no empty edge");
        }
        z.reset();
        check(!z.on() && z.x == 0 && z.y == 0, "1:1");
        // a window 11 % wide becomes large enough for a finger
        float[] f = ViewZoom.fit(330, 700, 44, 78, 400, 800, 0.7f);
        z.set(f[0], f[1], f[2], 400, 800);
        check(z.mapX(330 - 22) >= 0 && z.mapX(330 + 22) <= 400 && z.mapY(700 - 39) >= 0 && z.mapY(700 + 39) <= 800 && 44 * z.z > 200, "all of the window is seen, " + 44 * z.z + " wide");
    }

    static void loupe() {
        float[] o = new float[2];
        for (int[] s : new int[][]{{360, 420}, {412, 640}, {800, 380}}) for (float x = 0; x <= s[0]; x += 4) for (float y = 0; y <= s[1]; y += 4) {
            ColorPick.loupe(x, y, 48, 40, s[0], s[1], o);
            check(o[0] >= 48 && o[0] <= s[0] - 48 && o[1] >= 48 && o[1] <= s[1] - 48, "on the screen at " + x + ", " + y);
            check(Math.hypot(o[0] - x, o[1] - y) >= 48, "not under the finger at " + x + ", " + y + ": " + o[0] + ", " + o[1]);
        }
        ColorPick.loupe(200, 300, 48, 40, 412, 640, o);
        check(o[0] == 200 && o[1] == 212, "above the finger");
    }

    /** The colour of a place in the shown frame is the colour of this place in the file. */
    static void colour() {
        int w = 200, h = 120;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = 0xFF000000 | (x < 100 ? 0x14C828 : 0xC81428);
        check(ColorPick.average(px, w, h, 0.2f, 0.5f) == 0x14C828 && ColorPick.average(px, w, h, 0.9f, 0.1f) == 0xC81428, "both halves");
        check(ColorPick.average(px, w, h, 0, 0) == 0x14C828 && ColorPick.average(px, w, h, 1, 1) == 0xC81428, "the corners");
    }

    /** A mask of a few points: its handles stand outside, far enough from the middle and from each other. */
    static void handles() {
        MaskEdit e = new MaskEdit();
        e.place(200, 200, 40, 40, 30);
        e.least = 40;
        Mask m = new Mask();
        m.kind = Mask.ELLIPSE;
        m.w = m.h = 0.3f;
        float[] a = new float[2], b = new float[2];
        e.handle(m, MaskEdit.WIDTH, a);
        e.handle(m, MaskEdit.HEIGHT, b);
        check(near((float) Math.hypot(a[0] - 200, a[1] - 200), 40) && Math.hypot(a[0] - b[0], a[1] - b[1]) > 48, "handles outside");
        check(e.down(m, a[0], a[1], 28) == MaskEdit.WIDTH && e.down(m, b[0], b[1], 28) == MaskEdit.HEIGHT && e.down(m, 200, 200, 28) == MaskEdit.MOVE, "each can be taken");
        e.down(m, a[0], a[1], 28);
        double r = Math.toRadians(30);
        e.drag(m, a[0] + (float) (6 * Math.cos(r)), a[1] + (float) (6 * Math.sin(r)));
        check(near(m.w, 0.6f), "the side moves as the finger does: " + m.w);
    }

    public static void main(String[] x) {
        lens();
        loupe();
        colour();
        handles();
        System.out.println("FocusTest ok: " + ok);
    }
}
