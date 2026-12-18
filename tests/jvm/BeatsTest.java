package com.example.autosubs;

/** Beat detection on a synthetic 120 BPM envelope. */
public class BeatsTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        // 20 s, quiet bed with noise; a sharp hit every 0.5 s (120 BPM) decaying over 150 ms
        byte[] e = new byte[2000];
        java.util.Random rnd = new java.util.Random(1);
        for (int i = 0; i < e.length; i++) e[i] = (byte) (40 + rnd.nextInt(8));
        for (int b = 30; b < e.length; b += 50) for (int k = 0; k < 15; k++) e[b + k] = (byte) Math.max(40, 230 - k * 12);
        long[] beats = Beats.detect(new WaveData(e));
        check(beats.length >= 35 && beats.length <= 40, "beat count " + beats.length);
        for (long t : beats) check(Math.abs(((t / 10_000) - 30) % 50) <= 1 || Math.abs(((t / 10_000) - 30) % 50) >= 49, "beat on a hit: " + t);
        check(Math.abs(Beats.bpm(beats) - 120) <= 2, "tempo " + Beats.bpm(beats));
        // silence and steady tone produce no beats
        byte[] flat = new byte[1000];
        java.util.Arrays.fill(flat, (byte) 120);
        check(Beats.detect(new WaveData(flat)).length == 0, "steady sound has no beats");
        check(Beats.detect(new WaveData(new byte[5])).length == 0, "too short");
        System.out.println("BeatsTest ok: " + ok);
    }
}
