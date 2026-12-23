package com.example.autosubs;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/** Equalizer and noise reduction measured on synthetic sound. */
public class SoundFxTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final int RATE = 44100;
    interface Wave { double at(double t, int i); }

    static double[] run(Wave w, double seconds, SoundFx fx) throws Exception {
        File in = File.createTempFile("wave", ".in"), out = File.createTempFile("wave", ".out");
        int n = (int) (seconds * RATE);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(in))) {
            for (int i = 0; i < n; i++) {
                int s = (int) Math.round(w.at(i / (double) RATE, i) * 32767);
                for (int k = 0; k < 2; k++) { o.write(s); o.write(s >> 8); }
            }
        }
        if (fx.neutral()) throw new AssertionError("nothing to do");
        AudioFx.apply(in, out, fx, new Cancel(), null);
        byte[] b = Files.readAllBytes(out.toPath());
        double[] r = new double[n];
        for (int i = 0; i < n; i++) r[i] = (short) ((b[i * 4] & 255) | b[i * 4 + 1] << 8) / 32768.0;
        in.delete();
        out.delete();
        return r;
    }

    /** Level between two moments, dB. */
    static double db(double[] x, double from, double to) {
        double s = 0;
        int a = (int) (from * RATE), b = (int) (to * RATE);
        for (int i = a; i < b; i++) s += x[i] * x[i];
        return 10 * Math.log10(s / (b - a) + 1e-12);
    }

    static double gain(double hz, SoundFx fx) throws Exception {
        final double amp = 0.1;
        return db(run((t, i) -> amp * Math.sin(2 * Math.PI * hz * t), 1, fx), 0.5, 1) - 10 * Math.log10(amp * amp / 2);
    }

    static SoundFx eq(int l, int m, int h) { return new SoundFx(0, l, m, h, 0); }

    static void near(double a, double b, double e, String m) { check(Math.abs(a - b) <= e, m + ": " + a + " instead of " + b); }

    public static void main(String[] a) throws Exception {
        equalizer();
        noise();
        System.out.println("SoundFxTest ok: " + ok);
    }

    static void equalizer() throws Exception {
        check(eq(0, 0, 0).neutral() && eq(0, 0, 0).key().isEmpty() && !eq(0, 0, 1).neutral(), "flat changes nothing: the sound is not even processed");
        for (int g : new int[]{-12, -6, 6, 12}) {
            near(gain(30, eq(g, 0, 0)), g, 0.4, "low band");
            near(gain(150, eq(g, 0, 0)), g / 2.0, 0.4, "low shelf is half way at 150 Hz");
            near(gain(1200, eq(0, g, 0)), g, 0.2, "middle band");
            near(gain(6000, eq(0, 0, g)), g / 2.0, 0.4, "high shelf is half way at 6000 Hz");
            near(gain(18000, eq(0, 0, g)), g, 0.5, "high band");
            near(gain(1200, eq(g, 0, 0)), 0, 0.5, "low band leaves the middle alone");
            near(gain(100, eq(0, 0, g)), 0, 0.1, "high band leaves the low alone");
        }
        near(gain(1200, eq(-4, 3, 2)), 3, 0.6, "bands work together");
        double loud = 0;
        for (double x : run((t, i) -> 0.9 * Math.sin(2 * Math.PI * 60 * t), 1, eq(12, 0, 0))) loud = Math.max(loud, Math.abs(x));
        check(loud <= 1 && loud > 0.9, "a loud sound is limited, not broken");
        check(SoundFx.EQ.length == SoundFx.EQ_NAMES.length && SoundFx.EQ[1][0] == -4 && SoundFx.EQ[4][0] == -8, "presets");
        // together with a preset: the preset first, exactly as alone, then the equalizer
        Wave w = (t, i) -> ((int) (t * 2) % 2 == 0 ? 0.1 : 0.002) * Math.sin(2 * Math.PI * 1200 * t);
        near(db(run(w, 2, new SoundFx(2, 0, 6, 0, 0)), 1.1, 1.4) - db(run(w, 2, new SoundFx(2, 0, 0, 0, 0)), 1.1, 1.4), 6, 0.3, "adds to the preset");
    }

    static SoundFx nr(int pct) { return new SoundFx(0, 0, 0, 0, pct); }

    static void noise() throws Exception {
        final double[] hiss = new double[8 * RATE];
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < hiss.length; i++) hiss[i] = r.nextGaussian();
        // speech in every odd second (the gate closes 0.25 s per 9 dB, as on iOS), noise 40 dB, 30 dB and 26 dB below full scale
        for (double floor : new double[]{0.003, 0.01, 0.025}) {
            Wave w = (t, i) -> (t % 2 < 1 ? 0.35 * Math.sin(2 * Math.PI * 300 * t) : 0) + floor * hiss[i];
            double[] full = run(w, 8, nr(100)), half = run(w, 8, nr(50)), none = run(w, 8, eq(0, 0, 1));
            double was = db(none, 5.8, 5.98), said = db(none, 6.2, 6.8);
            check(was - db(full, 5.8, 5.98) > 18, "noise " + floor + " falls by " + (was - db(full, 5.8, 5.98)));
            double h = was - db(half, 5.8, 5.98);
            check(h > 8 && h < 14, "half strength is about half: " + h);
            near(db(full, 6.2, 6.8), said, 0.6, "speech stays, noise " + floor);
        }
        // quiet speech over quiet noise is still speech
        Wave quiet = (t, i) -> (t % 2 < 1 ? 0.02 * Math.sin(2 * Math.PI * 300 * t) : 0) + 0.0008 * hiss[i];
        near(db(run(quiet, 8, nr(100)), 6.2, 6.8), db(run(quiet, 8, eq(0, 0, 1)), 6.2, 6.8), 0.6, "quiet speech is not noise");
        // loud steady sound from the first sample to the last
        Wave steady = (t, i) -> 0.3 * Math.sin(2 * Math.PI * 200 * t) + 0.02 * hiss[i];
        double[] m = run(steady, 8, nr(100));
        for (int k = 0; k < 8; k++) near(db(m, k + 0.2, k + 0.9), -13.5, 0.5, "steady loud sound stays, second " + k);
        check(nr(5).key().equals("p0e0,0,0n5") && !nr(5).neutral(), "own files for every setting");
    }
}
