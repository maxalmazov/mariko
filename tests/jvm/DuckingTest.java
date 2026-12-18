package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Music ducking under speech: shared gain curve for preview and export. */
public class DuckingTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] a) {
        List<long[]> sp = new ArrayList<>(Arrays.asList(new long[]{5_000_000, 8_000_000}, new long[]{2_000_000, 3_000_000},
                new long[]{7_500_000, 9_000_000}));   // unsorted and overlapping on purpose
        Ducking d = new Ducking(40, 200_000, 500_000, sp);
        check(d.starts.length == 2 && d.ends[1] == 9_000_000, "intervals sorted and merged");
        check(near(d.gain(0), 1f), "no speech -> full music");
        check(near(d.gain(2_500_000), 0.4f), "inside speech -> level");
        check(near(d.gain(1_900_000), 0.4f + 0.6f * 0.5f), "half way through attack before speech");
        check(near(d.gain(3_250_000), 0.4f + 0.6f * 0.5f), "half way through release after speech");
        check(near(d.gain(4_000_000), 1f), "back to full between phrases");
        check(near(d.gain(8_500_000), 0.4f), "merged overlap still ducked");
        // short gap: release of the first and attack of the next overlap -> never jumps to full
        Ducking g = new Ducking(40, 300_000, 300_000, Arrays.asList(new long[]{0, 1_000_000}, new long[]{1_200_000, 2_000_000}));
        check(g.gain(1_100_000) < 0.8f, "short pause stays low (no pumping)");
        // continuity: no step bigger than a small amount between 1 ms samples
        float prev = d.gain(0), maxStep = 0;
        for (long t = 1000; t < 10_000_000; t += 1000) { float x = d.gain(t); maxStep = Math.max(maxStep, Math.abs(x - prev)); prev = x; }
        check(maxStep < 0.01f, "smooth, no abrupt volume change: " + maxStep);
        Ducking off = new Ducking(100, 1, 1, sp);
        check(!off.active() && near(off.gain(2_500_000), 1f), "off");
        check(!new Ducking(40, 1, 1, new ArrayList<>()).active(), "no speech -> inactive");
        System.out.println("DuckingTest ok: " + ok);
    }
}
