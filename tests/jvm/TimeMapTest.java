package com.example.autosubs;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Speed curves: one map between the timeline and the file, exact splits and trims, subtitles, cuts and sound that follow it. */
public class TimeMapTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(double a, double b, double d) { return Math.abs(a - b) <= d; }
    static final long S = 1_000_000;

    static Clip clip(long src, long span) {
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("content://v/1");
        c.name = "v";
        c.hasAudio = true;
        c.srcStartUs = src;
        c.durationUs = span;
        c.srcDurUs = 90 * S;
        return c;
    }

    /** Timeline time from a to b in the file, summed in small steps: an independent check of the formulas. */
    static double sum(Clip c, double a, double b) {
        double t = 0;
        int n = 200_000;
        for (int i = 0; i < n; i++) {
            double x = a + (b - a) * (i + 0.5) / n, p = (x - c.curveSrcUs) / c.curveSpanUs * (c.curve.length - 1);
            int k = (int) Math.max(0, Math.min(c.curve.length - 2, Math.floor(p)));
            double f = Math.max(0, Math.min(1, p - k));
            t += (b - a) / n / (c.curve[k] + (c.curve[k + 1] - c.curve[k]) * f);
        }
        return t;
    }

    static void maths() {
        for (float[] p : SpeedCurve.PRESETS) {
            Clip c = clip(7 * S, 12 * S);
            c.changeCurve(p);
            TimeMap m = c.map();
            check(near(c.durationUs, sum(c, 7 * S, 19 * S), 5), "length " + Arrays.toString(p) + ": " + c.durationUs);
            check(near(c.srcSpanUs(), 12 * S, 2) && near(c.speed * (double) c.durationUs, 12 * S, 5), "the same piece of the file, average speed");
            check(m.source(0) == 7 * S && near(m.source(c.durationUs), 19 * S, 2), "ends");
            long prev = Long.MIN_VALUE;
            for (long t = -S; t <= c.durationUs + S; t += 7_001) {
                long s = m.source(t);
                check(s > prev, "monotonic");
                check(near(m.local(s), t, 3), "there and back at " + t);
                prev = s;
            }
            for (int k = 0; k < p.length; k++) check(near(m.speed(7 * S + 3.0 * S * k), p[k], 1e-6), "speed at the points");
            // the speed is really the slope
            for (long t = 0; t < c.durationUs - 1000; t += 333_000) check(near((m.sourceAt(t + 100) - m.sourceAt(t)) / 100, m.speed(m.sourceAt(t + 50)), 1e-3), "slope");
            check(m.slowest(7 * S, 19 * S) == Math.min(p[0], Math.min(p[1], Math.min(p[2], Math.min(p[3], p[4])))), "slowest");
            check(SpeedCurve.preset(c.curve) >= 0 && Arrays.equals(SpeedCurve.nodes(c), p), "points of the graph");
            check(SpeedCurve.lengthUs(p, 12 * S) == c.durationUs, "length shown before the finger is lifted");
        }
        // constant speed: exactly the old formulas
        for (float v : new float[]{0.25f, 0.5f, 1, 1.5f, 3, 8, 10}) {
            TimeMap m = new TimeMap(5 * S, v);
            for (long t = 0; t < 9 * S; t += 100_003) check(m.source(t) == 5 * S + Math.round(t * (double) v) && m.local(5 * S + t) == Math.round(t / (double) v), "constant " + v);
        }
        for (float h = 0; h <= 1; h += 0.05f) check(near(SpeedCurve.height(SpeedCurve.speed(h)), h, 0.03), "graph scale");
        check(SpeedCurve.speed(0) == 0.25f && SpeedCurve.speed(1) == 4 && SpeedCurve.speed(0.5f) == 1, "graph ends and middle");
    }

    static Clip curved() {
        Clip c = clip(10 * S, 8 * S);
        for (int i = 0; i < 8; i++) {
            Cue q = new Cue(i * S + 100_000, i * S + 900_000, "раз два");
            q.wordStartUs = new long[]{i * S + 100_000, i * S + 500_000};
            c.cues.add(q);
        }
        c.changeCurve(SpeedCurve.PRESETS[1]);
        return c;
    }

    static void parts() {
        Clip c = curved();
        TimeMap whole = c.map();
        for (int i = 0; i < 8; i++) {
            Cue q = c.cues.get(i);
            check(near(whole.source(q.startUs), 10 * S + i * S + 100_000, 3) && near(whole.source(q.endUs), 10 * S + i * S + 900_000, 3)
                    && near(whole.source(q.wordStartUs[1]), 10 * S + i * S + 500_000, 3), "subtitles stay on their words");
        }
        long len = c.durationUs;
        for (long at : new long[]{400_000, len / 3, len / 2, len - 500_000}) {
            Clip a = c.duplicate(), b = a.splitAt(at);
            check(a.durationUs == at && b.durationUs == len - at && near(a.srcSpanUs() + b.srcSpanUs(), 8 * S, 3), "a split changes no length");
            for (long t = 0; t < len; t += 50_000) {
                long s = t < at ? a.map().source(t) : b.map().source(t - at);
                check(near(s, whole.source(t), 3), "both halves keep their timing");
            }
            check(near(a.speed, a.srcSpanUs() / (double) a.durationUs, 1e-5) && near(b.speed, b.srcSpanUs() / (double) b.durationUs, 1e-5), "own average speeds");
            // and split again
            Clip d = b.splitAt(b.durationUs / 2);
            check(near(d.map().source(d.durationUs), 18 * S, 3), "the last piece ends where the part did");
        }
        // trimming: what stays plays as before, pulled back out it is the old part again
        Clip t = c.duplicate();
        long cut = len / 4;
        t.trimTo(t.map().source(cut), len - cut);
        for (long x = 0; x < t.durationUs; x += 50_000) check(near(t.map().source(x), whole.source(x + cut), 3), "the rest keeps its speed");
        check(near(t.cues.get(t.cues.size() - 1).startUs, c.cues.get(7).startUs - cut, 3), "subtitles move with the edge");
        t.trimTo(t.map().source(-cut), len);
        for (long x = 0; x < len; x += 50_000) check(near(t.map().source(x), whole.source(x), 4), "pulled back");
        t.trimTo(t.srcStartUs, len / 2);
        check(near(t.map().source(len / 2), whole.source(len / 2), 4) && near(t.srcSpanUs(), whole.source(len / 2) - 10 * S, 4), "right edge");
        check(TimelineSnap.trimClipStart(c, -99 * S) == c.map().local(0) && c.map().source(TimelineSnap.trimClipStart(c, -99 * S)) == 0, "not before the file");
        check(near(c.map().source(TimelineSnap.trimClipEnd(c, 999 * S)), 90 * S, 3), "not after it");
        // freeze frame
        long at = len / 2;
        check(near(FreezeFrame.sourceUs(c, at), whole.source(at), 1), "freeze frame takes the visible frame");
        java.util.List<Clip> l = new java.util.ArrayList<>();
        l.add(c.duplicate());
        FreezeFrame.insert(l, l.get(0), at, FreezeFrame.still(c.uri, 10, 10, c));
        check(l.size() == 3 && l.get(1).curve == null && l.get(2).srcStartUs == whole.source(at) && l.get(0).durationUs + l.get(2).durationUs == len, "and the part goes on around it");
        check(PlayerController.continues(l.get(0), l.get(2)), "pieces of one curve join without reopening");
        // back to a constant speed
        c.changeSpeed(1);
        check(c.curve == null && near(c.durationUs, 8 * S, 3) && near(c.cues.get(5).startUs, 5 * S + 100_000, 4) && near(c.cues.get(5).wordStartUs[1], 5 * S + 500_000, 4), "constant again");
        c.changeCurve(new float[]{2, 2, 2, 2, 2});
        check(c.curve == null && c.speed == 2f && near(c.durationUs, 4 * S, 3), "equal points are a constant speed");
        c.changeSpeed(99);
        check(c.speed == 10f && near(c.durationUs, 800_000, 2), "10 is the fastest");
        Clip ph = PhotoMotion.part(c.uri, "p", 10, 10);
        ph.changeCurve(SpeedCurve.PRESETS[0]);
        check(ph.curve == null && ph.speed == 1, "photos have no speed");
        // recognised at normal speed, placed by the curve
        Clip r = curved();
        java.util.List<Cue> heard = new java.util.ArrayList<>();
        Cue q = new Cue(4 * S, 5 * S, "слово дело");
        q.wordStartUs = new long[]{4 * S, 4_500_000};
        heard.add(q);
        heard.add(new Cue(20 * S, 21 * S, "за краем"));
        heard = r.fromSource(heard);
        check(heard.size() == 1 && near(r.map().source(q.startUs), 14 * S, 3) && near(r.map().source(q.wordStartUs[1]), 14_500_000, 3), "recognised words land on the curve");
    }

    /** Pauses are measured as they are heard, and cutting them does not disturb the rest. */
    static void cuts() {
        Clip c = curved();
        Project.clearAll();
        Project.clips.add(c);
        float[] db = new float[400];               // 8 s of file, 20 ms each
        Arrays.fill(db, -20);
        for (int i = 25; i < 65; i++) db[i] = -70;     // 0.8 s at normal speed
        for (int i = 180; i < 220; i++) db[i] = -70;   // 0.8 s in the slow middle: more than 2 s to the ear
        Map<Clip, float[]> snd = new HashMap<>();
        snd.put(c, db);
        CutPlan p = CutPlan.pauses(Project.clips, snd, S, null);
        check(p.items.size() == 1, "only the slow one lasts a second: " + p.items.size());
        long a = p.items.get(0).a, b = p.items.get(0).b;
        check(near(c.map().source(a - 150_000), 10 * S + 3_600_000, 5) && near(c.map().source(b + 150_000), 10 * S + 4_400_000, 5), "edges keep 0.15 s of timeline");
        check(CutPlan.pauses(Project.clips, snd, 500_000, null).items.size() == 2, "a shorter limit finds both");
        TimeMap was = c.map();
        long len = c.durationUs;
        p.apply(Project.clips, Project.audios, Project.stickers, Project.videoSound);
        check(Project.clips.size() == 2 && near(Project.total(), len - (b - a), 3), "one piece is gone");
        Clip x = Project.clips.get(0), y = Project.clips.get(1);
        for (long t = 0; t < x.durationUs; t += 20_000) check(near(x.map().source(t), was.source(t), 3), "before the cut");
        for (long t = 0; t < y.durationUs; t += 20_000) check(near(y.map().source(t), was.source(b + t), 4), "after the cut");
        Project.clearAll();
    }

    static double hz(short[] y, int from, int to) {
        int z = 0;
        for (int i = from + 1; i < to; i++) if (y[i * 2 - 2] < 0 && y[i * 2] >= 0) z++;
        return z * 44100.0 / (to - from);
    }

    /** A click every second of the file must sound where the map puts it; the pitch stays or follows. */
    static void sound() throws Exception {
        int L = 44100 * 8;
        short[] tone = new short[L * 2], clicks = new short[L * 2];
        for (int i = 0; i < L; i++) tone[i * 2] = tone[i * 2 + 1] = (short) (12000 * Math.sin(2 * Math.PI * 440 * i / 44100));
        for (int k = 1; k < 8; k++) for (int j = 0; j < 40; j++) clicks[(k * 44100 + j) * 2] = clicks[(k * 44100 + j) * 2 + 1] = 20000;
        Clip c = clip(0, 8 * S);
        c.changeCurve(SpeedCurve.PRESETS[5]);
        final TimeMap m = c.map();
        TimeStretch.Warp w = o -> m.sourceAt(o * 1e6 / 44100) * 0.0441;
        int M = (int) SoundStore.frame(c.durationUs);
        for (boolean keep : new boolean[]{true, false}) {
            short[] y = TimeStretch.run(clicks, L, M, w, keep, null);
            check(y.length == M * 2, "exact length");
            for (int k = 1; k < 8; k++) {
                int want = (int) (m.localAt(k * S) * 0.0441), best = 0, at = 0;
                for (int i = Math.max(0, want - 4000); i < Math.min(M, want + 4000); i++) if (Math.abs(y[i * 2]) > best) { best = Math.abs(y[i * 2]); at = i; }
                if (best > 1000) check(Math.abs(at - want) < 1300, "click " + k + " within 30 ms, pitch " + keep + ": " + (at - want));
                else check(keep, "a tape loses no clicks");   // at high speed the pitch-keeping way skips some places
            }
            short[] t = TimeStretch.run(tone, L, M, w, keep, null);
            double start = hz(t, 8000, 30000), end = hz(t, M - 12000, M - 3000);
            check(Math.abs(start - 440) < 20, "normal speed at the start: " + start);
            check(keep ? Math.abs(end - 440) < 40 : end > 1150 && end < 1330, "pitch " + (keep ? "kept" : "follows the speed") + ": " + end);
        }
        for (float sp : new float[]{0.25f, 0.5f, 2, 4, 8, 10}) {
            final double r = sp;
            int n = (int) (L / sp);
            check(Math.abs(hz(TimeStretch.run(tone, L, n, o -> o * r, false, null), n / 4, n / 4 * 3) - 440 * sp) < 440 * sp * 0.02 + 5, "tape at " + sp);
            check(Math.abs(hz(TimeStretch.run(tone, L, n, o -> o * r, true, null), n / 4, n / 4 * 3) - 440) < 45, "pitch kept at " + sp);
        }
        // no aliasing: a high tone that does not fit any more disappears
        for (int i = 0; i < L; i++) tone[i * 2] = tone[i * 2 + 1] = (short) (12000 * Math.sin(2 * Math.PI * 9000 * i / 44100));
        short[] q = TimeStretch.run(tone, L, L / 4, o -> o * 4, false, null);
        int peak = 0;
        for (int i = 2000; i < q.length - 2000; i++) peak = Math.max(peak, Math.abs(q[i]));
        check(peak < 200, "9 kHz four times faster is above hearing, not a whistle: " + peak);
    }

    public static void main(String[] x) throws Exception {
        maths();
        parts();
        cuts();
        sound();
        System.out.println("TimeMapTest ok: " + ok);
    }
}
