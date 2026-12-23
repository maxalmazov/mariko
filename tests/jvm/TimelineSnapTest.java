package com.example.autosubs;

/** Snapping while dragging timeline items. */
public class TimelineSnapTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static boolean has(TimelineSnap.Targets t, long v) {
        for (int i = 0; i < t.n; i++) if (t.t[i] == v) return true;
        return false;
    }

    static void targets() {
        final long S = 1_000_000L;
        Clip c1 = new Clip(), c2 = new Clip();
        c1.durationUs = 10 * S; c2.durationUs = 5 * S; c2.srcStartUs = 2 * S; c2.srcDurUs = 9 * S;
        Cue q1 = new Cue(S, 2 * S, "a"), q2 = new Cue(S, 9 * S, "b");
        c1.cues.add(q1); c2.cues.add(q2);
        AudioItem m = new AudioItem(), o = new AudioItem();
        m.startUs = 3 * S; m.durUs = 4 * S; m.loop = true;
        o.startUs = 6 * S; o.durUs = 2 * S; o.video = true;
        Sticker w = new Sticker(), s = new Sticker();
        w.key = "o:" + o.id + ":1"; w.startUs = 6 * S; w.endUs = 8 * S;
        s.key = "e:x"; s.startUs = 12 * S + 1; s.endUs = 13 * S + 1;
        java.util.List<Clip> cs = java.util.Arrays.asList(c1, c2);
        java.util.List<AudioItem> as = java.util.Arrays.asList(m, o);
        java.util.List<Sticker> ss = java.util.Arrays.asList(w, s);

        TimelineSnap.Targets t = new TimelineSnap.Targets();
        TimelineSnap.collect(t, cs, as, ss, o, 7 * S, true);
        check(has(t, 0) && has(t, 10 * S) && has(t, 15 * S), "part edges");
        check(has(t, S) && has(t, 2 * S) && has(t, 11 * S), "subtitle edges on the timeline");
        check(!has(t, 19 * S), "a line past its part ends with the part");
        check(has(t, 7 * S) && has(t, 3 * S) && has(t, 12 * S + 1), "playhead, tracks and stickers");
        check(!has(t, 6 * S) && !has(t, 8 * S), "a moved window does not stick to itself");
        t = new TimelineSnap.Targets();
        TimelineSnap.collect(t, cs, as, ss, q1, -1, true);
        check(!has(t, S) && !has(t, 2 * S) && !has(t, 7 * S), "own subtitle edges and a missing playhead are skipped");
        t = new TimelineSnap.Targets();
        TimelineSnap.collect(t, cs, as, ss, c1, -1, false);
        check(!has(t, 10 * S) && !has(t, 11 * S) && !has(t, 15 * S) && has(t, 7 * S) && has(t, 8 * S), "trimming a part: later parts move, other items do not");
        TimelineSnap.collectOwn(t, c2.cues, 10 * S);
        check(has(t, 11 * S) && has(t, 19 * S), "own lines of the trimmed part");
        for (int i = 0; i < 200; i++) t.add(i);
        check(t.n > 200 && has(t, 199), "the list grows");

        check(TimelineSnap.trimClipStart(c2, -5 * S) == -2 * S && TimelineSnap.trimClipStart(c2, 60 * S) == 5 * S - 300_000, "left edge limits");
        check(TimelineSnap.trimClipEnd(c2, 60 * S) == 7 * S && TimelineSnap.trimClipEnd(c2, 0) == 300_000, "right edge limits");
        c2.durationUs = 200_000;
        check(TimelineSnap.trimClipStart(c2, 0) == 0, "a short part is not stretched by a touch");
    }

    public static void main(String[] a) {
        long[] tg = {0, 5_000_000, 12_000_000};
        long tol = 200_000;
        check(TimelineSnap.nearest(5_150_000, tg, 3, tol) == 5_000_000, "within tolerance");
        check(TimelineSnap.nearest(5_300_000, tg, 3, tol) == -1, "outside tolerance");
        check(TimelineSnap.nearest(5_150_000, tg, 0, tol) == -1, "no targets");
        long[] out = new long[2];
        TimelineSnap.snapRange(4_900_000, 2_000_000, tg, 3, tol, out);
        check(out[0] == 5_000_000 && out[1] == 5_000_000, "start snaps");
        TimelineSnap.snapRange(9_850_000, 2_000_000, tg, 3, tol, out);
        check(out[0] == 10_000_000 && out[1] == 12_000_000, "end snaps, start shifts by the same amount");
        TimelineSnap.snapRange(7_000_000, 1_000_000, tg, 3, tol, out);
        check(out[0] == 7_000_000 && out[1] == -1, "free position stays");
        TimelineSnap.snapRange(4_950_000, 7_100_000, tg, 3, tol, out);
        check(out[0] == 5_000_000, "closer edge wins (start 50 ms vs end 50 ms tie -> start)");
        targets();
        System.out.println("TimelineSnapTest ok: " + ok);
    }
}
