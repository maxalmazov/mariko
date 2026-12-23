package com.example.autosubs;

import android.net.Uri;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Sound check: one synthetic recording for every problem and a clean one, measured from real samples. */
public class SoundCheckTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Speech (tone bursts, 0.7 s of every second) of the given level over noise, both in dB; clip = share cut at the limit. */
    static SoundCheck.Measure sound(double speech, double noise, boolean clip) throws Exception {
        File f = File.createTempFile("check", ".pcm");
        Random r = new Random(2);
        double a = Math.pow(10, speech / 20) * Math.sqrt(2), n = Math.pow(10, noise / 20);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) {
            for (int i = 0; i < 44100 * 6; i++) {
                double t = i / 44100.0, x = (t % 1 < 0.7 ? a * Math.sin(2 * Math.PI * 250 * t) : 0) + n * r.nextGaussian();
                if (clip && t % 1 < 0.05) x *= 8;
                int s = (int) Math.max(-32768, Math.min(32767, Math.round(x * 32767)));
                for (int k = 0; k < 2; k++) { o.write(s); o.write(s >> 8); }
            }
        }
        SoundLevels l = SoundLevels.read(f, 0, 44100 * 6, new Cancel());
        f.delete();
        return SoundCheck.measure(l);
    }

    static final Map<Clip, SoundCheck.Measure> M = new IdentityHashMap<>();

    static void project(Object... s) {
        Project.clearAll();
        M.clear();
        for (int i = 0; i < s.length; i += 2) {
            Clip c = new Clip();
            c.uri = Uri.parse("content://" + s[i]);
            c.hasAudio = true;
            c.durationUs = 6_000_000;
            Project.clips.add(c);
            M.put(c, (SoundCheck.Measure) s[i + 1]);
        }
    }

    static String found() {
        StringBuilder b = new StringBuilder();
        for (SoundCheck.Issue i : SoundCheck.issues(Project.clips, M)) b.append(i.kind).append(' ');
        return b.toString().trim();
    }

    public static void main(String[] args) throws Exception {
        SoundCheck.Measure good = sound(-18, -55, false), noisy = sound(-18, -35, false), quiet = sound(-36, -70, false), hot = sound(-14, -60, true), soft = sound(-27, -65, false);
        check(Math.abs(good.speech + 18) < 1 && Math.abs(good.floor + 55 + 3) < 4, "levels: " + good.speech + " " + good.floor);

        project("a", good, "b", sound(-20, -55, false));
        check(found().isEmpty(), "clean sound has no problems: " + found());
        project("a", good, "a", noisy);
        check(found().equals("NOISE"), "noise: " + found());
        project("a", quiet);
        check(found().equals("QUIET"), "quiet: " + found());
        project("a", good, "b", quiet);
        check(found().equals("UNEVEN"), "one loud part is enough not to be quiet: " + found());
        project("a", hot);
        check(found().equals("CLIPPING") && SoundCheck.issues(Project.clips, M).get(0).value > 0.1, "clipping: " + found());
        project("a", good, "b", soft);
        check(found().equals("UNEVEN"), "uneven: " + found());
        project();
        check(found().isEmpty() && SoundCheck.measure(SoundLevels.read(File.createTempFile("check", ".pcm"), 0, 0, new Cancel())) == null, "nothing to measure");

        // fixes, each one undo step
        project("a", noisy);
        Project.push();
        check(SoundCheck.fix(SoundCheck.Kind.NOISE, Project.clips, M) && Project.videoSound.noise == 60, "noise reduction 60 %");
        check(!SoundCheck.fix(SoundCheck.Kind.NOISE, Project.clips, M), "already on");
        check(Project.pop() && Project.videoSound.noise == 0, "undone");
        Project.videoSound.noise = 80;
        check(!SoundCheck.fix(SoundCheck.Kind.NOISE, Project.clips, M) && Project.videoSound.noise == 80, "a stronger setting stays");

        project("a", good, "a", soft, "b", quiet);
        List<Clip> c = Project.clips;
        Project.push();
        check(SoundCheck.fix(SoundCheck.Kind.UNEVEN, c, M) && c.get(0).fx == 2 && c.get(2).fx == 2, "level preset for all");
        check(Math.abs(c.get(0).volPct - 35) <= 2 && c.get(1).volPct == 100 && c.get(2).volPct == 100, "within one recording the loud part comes down: " + c.get(0).volPct);
        check(SoundCheck.fixed(SoundCheck.Kind.UNEVEN, c, M), "counts as fixed");
        check(Project.pop() && Project.clips.get(0).volPct == 100 && Project.clips.get(0).fx == 0, "one step back");
        project("a", quiet);
        check(SoundCheck.fix(SoundCheck.Kind.QUIET, Project.clips, M) && Project.clips.get(0).fx == 2 && Project.clips.get(0).volPct == 100, "quiet speech");
        check(!SoundCheck.fix(SoundCheck.Kind.CLIPPING, Project.clips, M), "clipping cannot be repaired");
        Project.clearAll();
        System.out.println("SoundCheckTest ok: " + ok);
    }
}
