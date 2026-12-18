package com.example.autosubs;

/** Colour correction matrix shared by preview (ColorMatrix) and export (shader). */
public class ColorAdjustTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Applies a 4x5 ColorMatrix to an RGB colour in 0..255, like Android does. */
    static float[] apply(float[] m, float r, float g, float b) {
        float[] o = new float[3];
        for (int i = 0; i < 3; i++) o[i] = m[i * 5] * r + m[i * 5 + 1] * g + m[i * 5 + 2] * b + m[i * 5 + 4];
        return o;
    }

    public static void main(String[] a) {
        check(Filters.isIdentity(Filters.adjust(0, 0, 0, 0, 0)), "all zero is identity");
        float[] grey = {128, 128, 128};
        float[] up = apply(Filters.adjust(50, 0, 0, 0, 0), grey[0], grey[1], grey[2]);
        float[] down = apply(Filters.adjust(-50, 0, 0, 0, 0), grey[0], grey[1], grey[2]);
        check(up[0] > 128 && down[0] < 128, "exposure brightens and darkens");
        float[] hiC = apply(Filters.adjust(0, 60, 0, 0, 0), 200, 200, 200);
        float[] loC = apply(Filters.adjust(0, 60, 0, 0, 0), 50, 50, 50);
        check(hiC[0] > 200 && loC[0] < 50, "contrast spreads around the middle");
        float[] mid = apply(Filters.adjust(0, 60, 0, 0, 0), 127.5f, 127.5f, 127.5f);
        check(Math.abs(mid[0] - 127.5f) < 0.5f, "contrast keeps the middle grey");
        float[] bw = apply(Filters.adjust(0, 0, -100, 0, 0), 200, 40, 40);
        check(Math.abs(bw[0] - bw[1]) < 0.5f && Math.abs(bw[1] - bw[2]) < 0.5f, "saturation -100 is greyscale");
        float[] sat = apply(Filters.adjust(0, 0, 50, 0, 0), 200, 100, 100);
        check(sat[0] - sat[1] > 100, "saturation up widens channel spread");
        float[] warm = apply(Filters.adjust(0, 0, 0, 80, 0), grey[0], grey[1], grey[2]);
        check(warm[0] > warm[2], "warm is redder than blue");
        float[] cool = apply(Filters.adjust(0, 0, 0, -80, 0), grey[0], grey[1], grey[2]);
        check(cool[2] > cool[0], "cool is bluer than red");
        float[] mag = apply(Filters.adjust(0, 0, 0, 0, 80), grey[0], grey[1], grey[2]);
        check(mag[1] < mag[0] && mag[1] < mag[2], "tint + is magenta");
        // preview = correction after colour filter; style filters contribute no matrix
        float[] adj = Filters.adjust(30, 0, 0, 0, 0);
        float[] pv = Filters.previewMatrix(0, 100, adj);
        for (int i = 0; i < 20; i++) check(Math.abs(pv[i] - adj[i]) < 1e-5f, "no filter: preview equals correction");
        float[] bwFilter = Filters.previewMatrix(4, 100, Filters.adjust(0, 0, 0, 80, 0));
        float[] out = apply(bwFilter, 200, 40, 40);
        check(out[0] > out[2], "warmth is applied after black-and-white filter");
        // GL conversion keeps the offset in 0..1 units
        float[] off = Filters.glOffset(Filters.adjust(0, 50, 0, 0, 0));
        check(off[0] < 0 && off[0] > -1, "contrast offset in GL units");
        System.out.println("ColorAdjustTest ok: " + ok);
    }
}
