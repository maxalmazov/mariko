package com.example.autosubs;

/** Highlights and shadows: the curve itself, and the pixel pass used for overlay windows in preview. */
public class ToneTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static int[] adj(int... v) { return Tone.full(v); }

    public static void main(String[] x) {
        for (int i = 0; i <= 1000; i++) check(Tone.curve(i / 1000f, 0, 0) == i / 1000f, "zero changes nothing at " + i);
        for (int hi = -100; hi <= 100; hi += 10) for (int sh = -100; sh <= 100; sh += 10) {
            float prev = -1;
            for (int i = 0; i <= 2000; i++) {
                float v = Tone.curve(i / 2000f, hi / 100f, sh / 100f);
                if (v < prev || v < 0 || v > 1) throw new AssertionError("not monotonic: " + hi + " " + sh + " at " + i);
                prev = v;
            }
            check(Tone.curve(0, hi / 100f, sh / 100f) == 0 && Tone.curve(1, hi / 100f, sh / 100f) == 1 && Tone.curve(0.5f, hi / 100f, sh / 100f) == 0.5f, "black, middle and white stay");
        }
        check(Math.abs(Tone.curve(0.75f, 1, 0) - 0.9f) < 1e-5 && Math.abs(Tone.curve(0.25f, 0, 1) - 0.4f) < 1e-5, "0.15 at the quarters, as on iOS");
        check(Tone.curve(0.25f, 1, 0) == 0.25f && Tone.curve(0.75f, 0, 1) == 0.75f, "each slider works on its own half");
        check(Tone.curve(0.75f, -1, 0) < 0.75f && Tone.curve(0.25f, 0, -1) < 0.25f, "negative values darken");

        // pixels
        int[] src = new int[256];
        for (int i = 0; i < 256; i++) src[i] = 0x80000000 | i << 16 | (255 - i) << 8 | (i * 7 & 255);
        int[] px = src.clone();
        Tone.apply(px, 0, 100, adj());
        check(java.util.Arrays.equals(px, src), "nothing set: pixels untouched");
        Tone.apply(px, 0, 100, adj(0, 0, 0, 0, 0, 60, -40));
        for (int i = 0; i < 256; i++) {
            check(px[i] >>> 24 == 0x80, "transparency stays");
            int want = Math.round(Tone.curve(i / 255f, 0.6f, -0.4f) * 255);
            check((px[i] >> 16 & 255) == want, "red " + i);
        }
        px = src.clone();
        Tone.apply(px, 4, 100, adj());
        for (int p : px) check(Math.abs((p >> 16 & 255) - (p >> 8 & 255)) <= 1, "black-and-white filter");
        int[] half = src.clone();
        Tone.apply(half, 4, 50, adj());
        for (int i = 0; i < 256; i++) check(Math.abs((half[i] >> 16 & 255) - ((px[i] >> 16 & 255) + (src[i] >> 16 & 255)) / 2f) <= 1, "filter strength");
        px = src.clone();
        Tone.apply(px, Filters.COMIC, 100, adj());
        check(java.util.Arrays.equals(px, src), "styles are not drawn here");
        check(Tone.full(new int[]{1, 2, 3, 4, 5}).length == 7 && !Tone.on(new int[]{1, 2, 3, 4, 5}), "old corrections have five values");

        // the same text is compiled into every shader
        check(Filters.FRAG.contains(Tone.GLSL) && Filters.stillFrag().contains(Tone.GLSL) && Filters.FRAG.contains("tone(c.r)"), "the shader uses this curve");
        System.out.println("ToneTest ok: " + ok);
    }
}
