package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Tempo tracking on synthetic clicks, and beats of trimmed, split and looping tracks. */
public class BeatsTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Drum-like hits every 60/bpm s; skip says which are missing, weak which are quiet. */
    static float[] clicks(double bpm, double seconds, double first, java.util.function.IntPredicate skip, java.util.function.IntPredicate weak) {
        float[] x = new float[(int) (seconds * Beats.RATE)];
        Random r = new Random(5);
        for (int i = 0; i < x.length; i++) x[i] = (float) (0.002 * r.nextGaussian());
        for (int k = 0; ; k++) {
            double t = first + k * 60 / bpm;
            if (t > seconds - 0.2) return x;
            if (skip.test(k)) continue;
            int at = (int) (t * Beats.RATE);
            double a = weak.test(k) ? 0.12 : 0.6;
            for (int i = 0; i < Beats.RATE / 10; i++) x[at + i] += (float) (a * Math.exp(-i / 200.0) * (Math.sin(i * 0.11) + 0.5 * r.nextGaussian()));
        }
    }

    static long[] find(float[] x) { return Beats.detect(x, x.length, new Cancel()); }

    /** Every beat is on the grid and none is lost between the first and the last. */
    static void grid(long[] b, double bpm, double first, double seconds, String m) {
        double p = 60e6 / bpm;
        check(b.length >= (seconds - first) * 1e6 / p - 3, m + ": beats found " + b.length);
        for (int i = 0; i < b.length; i++) {
            double k = (b[i] - first * 1e6) / p;
            check(Math.abs(k - Math.round(k)) * p < 45_000, m + ": beat " + i + " at " + b[i] + " is off the grid");
            if (i > 0) check(Math.round((b[i] - b[i - 1]) / p) == 1, m + ": gap before beat " + i);
        }
        check(Math.abs(Beats.bpm(b) - bpm) <= 3, m + ": tempo " + Beats.bpm(b));
    }

    public static void main(String[] a) {
        for (double bpm : new double[]{90, 97.3, 120, 150}) {
            grid(find(clicks(bpm, 60, 0.4, k -> false, k -> false)), bpm, 0.4, 60, bpm + " BPM");
            grid(find(clicks(bpm, 60, 0.4, k -> k == 20 || k == 41 || k == 42, k -> false)), bpm, 0.4, 60, bpm + " BPM, missing beats");
            grid(find(clicks(bpm, 60, 0.4, k -> false, k -> k % 4 != 0)), bpm, 0.4, 60, bpm + " BPM, weak beats");
        }
        grid(find(clicks(120, 400, 0.4, k -> k % 9 == 5, k -> k % 2 == 1)), 120, 0.4, 400, "long song");
        // music that starts late and stops early: nothing in the silence around it
        float[] part = new float[60 * Beats.RATE];
        float[] in = clicks(120, 20, 0.2, k -> false, k -> false);
        System.arraycopy(in, 0, part, 20 * Beats.RATE, in.length);
        long[] b = find(part);
        check(b.length > 34 && b[0] >= 19_900_000 && b[b.length - 1] <= 40_200_000, "only where the music is: " + b.length);
        check(find(new float[30 * Beats.RATE]).length == 0, "silence has no beats");
        check(find(new float[100]).length == 0, "too short");

        // on the timeline: beats every 0.5 s of the file, 60 s long
        long[] f = new long[120];
        for (int i = 0; i < f.length; i++) f[i] = i * 500_000L;
        AudioItem t = new AudioItem();
        t.startUs = 3_000_000; t.inUs = 10_200_000; t.durUs = 2_000_000; t.srcDurUs = 60_000_000;
        check(at(t, f, 20_000_000).equals(java.util.Arrays.asList(3_300_000L, 3_800_000L, 4_300_000L, 4_800_000L)), "trimmed track");
        List<Long> whole = at(t, f, 20_000_000);
        AudioItem tail = TrackTrim.split(t, 900_000);
        List<Long> two = at(t, f, 20_000_000);
        two.addAll(at(tail, f, 20_000_000));
        check(two.equals(whole), "a split changes nothing");
        AudioItem l = new AudioItem();
        l.inUs = 10_200_000; l.durUs = 2_000_000; l.srcDurUs = 60_000_000; l.loop = true;
        List<Long> loop = at(l, f, 7_000_000);
        check(loop.size() == 14 && loop.get(4) == 2_300_000L && loop.get(13) == 6_800_000L, "a loop repeats the beats of its range");
        List<Long> late = new ArrayList<>();
        Beats.each(l, f, 7_000_000, 5_000_000, 5_500_000, x -> late.add(x));
        check(late.equals(java.util.Arrays.asList(5_300_000L)), "a window inside a later pass");
        System.out.println("BeatsTest ok: " + ok);
    }

    static List<Long> at(AudioItem a, long[] f, long total) {
        List<Long> r = new ArrayList<>();
        Beats.each(a, f, total, 0, total, r::add);
        return r;
    }
}
