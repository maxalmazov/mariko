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
        words();
        System.out.println("DuckingTest ok: " + ok);
    }

    static AudioItem music(int pct, int sens) {
        AudioItem a = new AudioItem();
        a.duckOn = true; a.duckPct = pct; a.duckAttackMs = 100; a.duckReleaseMs = 200; a.duckSens = sens; a.durUs = 60_000_000;
        return a;
    }

    /** Word timings, sensitivity and separate tracks. */
    static void words() {
        Clip c = new Clip();
        c.durationUs = 20_000_000;
        Cue q = new Cue(1_000_000, 6_000_000, "раз два три");
        q.wordStartUs = new long[]{1_000_000, 2_000_000, 4_500_000};   // words last 0.345 s
        c.cues.add(q);
        c.cues.add(new Cue(10_000_000, 12_000_000, "без времени слов"));
        AudioItem voice = new AudioItem();
        voice.voice = true; voice.startUs = 15_000_000; voice.durUs = 1_000_000;
        List<Clip> clips = Arrays.asList(c);
        AudioItem soft = music(70, 0), hard = music(22, 100);
        List<long[]> sp = Ducking.speechOf(clips, Arrays.asList(soft, hard, voice), 20_000_000);
        check(sp.size() == 5 && sp.get(0)[1] == 1_345_000, "three words, one line without word times, one voice recording");
        check(Ducking.gapUs(0) == 50_000 && Ducking.gapUs(50) == 350_000 && Ducking.gapUs(100) == 650_000, "gap from sensitivity");
        Ducking s = Ducking.of(soft, sp), h = Ducking.of(hard, sp);
        check(near(s.gain(1_100_000), 0.7f) && near(h.gain(1_100_000), 0.22f), "two tracks, two levels");
        check(near(s.gain(1_700_000), 1f), "low sensitivity: music returns between words");
        check(near(h.gain(3_500_000), 1f), "a long gap inside a line lets the music back");
        check(near(h.gain(11_900_000), 0.22f), "no word times: the whole line counts");
        check(near(h.gain(15_500_000), 0.22f), "a recording without subtitles counts whole");
        Cue close = new Cue(0, 3_000_000, "а б");
        close.wordStartUs = new long[]{0, 700_000};   // 0.195 s long: a gap of 0.505 s
        Clip d = new Clip();
        d.durationUs = 3_000_000;
        d.cues.add(close);
        sp = Ducking.speechOf(Arrays.asList(d), new ArrayList<>(), 3_000_000);
        check(near(Ducking.of(music(22, 100), sp).gain(450_000), 0.22f), "high sensitivity bridges the gap");
        check(Ducking.of(music(22, 50), sp).gain(450_000) > 0.8f, "medium does not");
        hard.duckOn = false;
        check(!Ducking.of(hard, sp).active(), "off");
        hard.duckOn = true; hard.voice = true;
        check(!Ducking.of(hard, sp).active(), "voice is never lowered");
        AudioItem p = new AudioItem();
        check(Ducking.preset(p) == 0, "off by default");
        for (int i = 1; i < 4; i++) { Ducking.setPreset(p, i); check(Ducking.preset(p) == i && p.duckSens == 50, "preset " + i); }
        p.duckPct = 33;
        check(Ducking.preset(p) == -1, "own values");
    }
}
