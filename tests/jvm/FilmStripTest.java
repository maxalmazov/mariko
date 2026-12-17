package com.example.autosubs;

import java.util.concurrent.atomic.AtomicReferenceArray;

/** Frame lookup used by the timeline: nearest loaded frame, safe while a worker fills the array. */
public class FilmStripTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) throws Exception {
        AtomicReferenceArray<String> fr = new AtomicReferenceArray<>(11);   // frames every 1 s, 0..10 s
        check(FilmStrip.pick(fr, 1_000_000, 5_000_000) == null, "nothing loaded yet");
        check(FilmStrip.pick(null, 1_000_000, 0) == null, "not started");
        fr.set(0, "f0");
        fr.set(8, "f8");
        check("f8".equals(FilmStrip.pick(fr, 1_000_000, 7_600_000)), "nearest loaded (8 s for 7.6 s)");
        check("f0".equals(FilmStrip.pick(fr, 1_000_000, 1_000_000)), "nearest loaded (0 s for 1 s)");
        fr.set(5, "f5");
        check("f5".equals(FilmStrip.pick(fr, 1_000_000, 5_200_000)), "exact frame preferred");
        check("f8".equals(FilmStrip.pick(fr, 1_000_000, 99_000_000)), "time past the end clamps to the last frames");
        check("f0".equals(FilmStrip.pick(fr, 1_000_000, -5_000_000)), "negative time clamps to start");

        // A reader never sees a torn or missing element while a writer fills the array.
        final AtomicReferenceArray<String> live = new AtomicReferenceArray<>(81);
        Thread w = new Thread(() -> { for (int i = 0; i <= 80; i++) live.set(i, "x" + i); });
        w.start();
        int seen = 0;
        while (w.isAlive() || seen == 0) {
            String s = FilmStrip.pick(live, 500_000, 20_000_000);
            if (s != null) { check(s.startsWith("x"), "valid frame"); seen++; }
        }
        w.join();
        check("x40".equals(FilmStrip.pick(live, 500_000, 20_000_000)), "after loading the exact frame is returned");
        System.out.println("FilmStripTest ok: " + ok);
    }
}
