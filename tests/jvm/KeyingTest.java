package com.example.autosubs;

/** Chroma key and soft mask shared by overlay preview (CPU) and export (shader). */
public class KeyingTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static int argb(int a, int r, int g, int b) { return (a << 24) | (r << 16) | (g << 8) | b; }

    public static void main(String[] args) {
        float gr = 0x00 / 255f, gg = 0xB1 / 255f, gb = 0x40 / 255f;
        float kcb = Keying.cb(gr, gg, gb), kcr = Keying.cr(gr, gg, gb);
        float sim = Keying.sim(40), sm = Keying.smooth(10);
        check(Keying.keyAlpha(gr, gg, gb, kcb, kcr, sim, sm) == 0f, "key colour becomes transparent");
        check(Keying.keyAlpha(0.1f, 0.8f, 0.2f, kcb, kcr, sim, sm) == 0f, "similar green is removed too");
        check(Keying.keyAlpha(0.85f, 0.65f, 0.55f, kcb, kcr, sim, sm) == 1f, "skin tone is kept");
        check(Keying.keyAlpha(0.5f, 0.5f, 0.5f, kcb, kcr, sim, sm) > 0.99f, "grey is kept");
        check(Keying.keyAlpha(0.1f, 0.8f, 0.2f, kcb, kcr, Keying.sim(0), sm) > 0f, "zero threshold keeps near colours");
        // mask shapes
        check(Keying.sdf(0, 0, 50, 30, 0) < 0 && Keying.sdf(60, 0, 50, 30, 0) > 0, "rectangle inside/outside");
        check(Math.abs(Keying.sdf(40, 0, 50, 40, 2)) < 1e-4f, "circle edge at radius");
        check(Keying.sdf(49, 29, 50, 30, 1) > 0 && Keying.sdf(49, 29, 50, 30, 0) < 0, "rounded corner is cut");
        check(Keying.maskAlpha(-10, 50, 50, 0, 1f) == 1f, "hard mask opaque inside");
        float soft = Keying.maskAlpha(-10, 50, 50, 50, 1f);
        check(soft > 0f && soft < 1f, "feather fades near the edge");
        check(Keying.maskAlpha(-40, 50, 50, 50, 1f) == 1f, "feather leaves the centre opaque");
        // pixel pass: green background goes, red subject stays
        int w = 8, h = 8;
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = argb(255, 0x00, 0xB1, 0x40);
        px[3 * w + 3] = argb(255, 220, 40, 40);
        Keying.apply(px, px, w, h, 0, 0, true, 0x00B140, 40, 10, 80);
        check((px[0] >>> 24) == 0, "background pixel transparent");
        check((px[3 * w + 3] >>> 24) == 255, "subject pixel opaque");
        int[] q = new int[w * h];
        java.util.Arrays.fill(q, argb(255, 200, 200, 200));
        Keying.apply(q, q, w, h, 2, 0, false, 0, 0, 0, 80);
        check((q[0] >>> 24) == 0 && (q[3 * w + 4] >>> 24) == 255, "circle mask clears corners only");
        System.out.println("KeyingTest ok: " + ok);
    }
}
