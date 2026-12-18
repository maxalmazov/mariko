package com.example.autosubs;

/** Track fade envelope shared by preview and export. */
public class AudioFadeTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] a) {
        long len = 10_000_000, in = 2_000_000, out = 1_000_000;
        check(near(AudioItem.fadeGain(0, len, in, out), 0f), "silent at start");
        check(near(AudioItem.fadeGain(1_000_000, len, in, out), 0.5f), "half way through fade-in");
        check(near(AudioItem.fadeGain(5_000_000, len, in, out), 1f), "full in the middle");
        check(near(AudioItem.fadeGain(9_500_000, len, in, out), 0.5f), "half way through fade-out");
        check(near(AudioItem.fadeGain(10_000_000, len, in, out), 0f), "silent at end");
        check(near(AudioItem.fadeGain(500_000, 1_000_000, 2_000_000, 2_000_000), 0.25f), "overlapping fades take the lower gain");
        check(near(AudioItem.fadeGain(3_000_000, len, 0, 0), 1f), "no fades");
        // round trip through copy/restore (undo)
        AudioItem x = new AudioItem();
        x.fadeInUs = 500_000; x.fadeOutUs = 3_000_000;
        AudioItem c = x.copy();
        check(c.fadeInUs == 500_000 && c.fadeOutUs == 3_000_000, "copy keeps fades");
        AudioItem y = new AudioItem();
        y.restore(c);
        check(y.fadeInUs == 500_000 && y.fadeOutUs == 3_000_000, "restore keeps fades");
        System.out.println("AudioFadeTest ok: " + ok);
    }
}
