package com.example.autosubs;

/** The scale and the place of a window style drawn for the preview. */
public class WindowStyleTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        // dots and hatching of a window style have the size they have in the finished video
        AudioItem w = new AudioItem();
        float[] s = StyleShot.share(0.4f, 0, w, 1920, 1080, 9 / 16f);
        check(Math.abs(s[0] - 0.4f) < 1e-6 && Math.abs(s[1] - 0.4f * 1080 / 1920 * 9 / 16) < 1e-6, "a whole window");
        w.cropL = 0.25f; w.cropR = 0.75f;
        check(Math.abs(StyleShot.share(0.4f, 0, w, 1920, 1080, 1)[0] - 0.8f) < 1e-6, "half of the frame is as wide as the window");
        check(Math.abs(StyleShot.share(0.4f, 2, w, 1920, 1080, 1)[0] - 0.4f * 1920 / 960) < 1e-6, "a circle is measured by the shorter side");
        float[] m = StyleShot.corner(0.4f, 0.2f);
        check(Math.abs(m[0] - 1 * 1 + 1 - 0.4f) < 1e-6 && Math.abs(-m[0] + m[12] + 1) < 1e-6 && Math.abs(m[0] + m[12] - (2 * 0.4f - 1)) < 1e-6, "the frame takes 0.4 of the width");
        check(Math.abs(m[5] + m[13] + 1) < 1e-6 && Math.abs(-m[5] + m[13] - (2 * 0.2f - 1)) < 1e-6, "upside down for glReadPixels");
        System.out.println("WindowStyleTest ok: " + ok);
    }
}
