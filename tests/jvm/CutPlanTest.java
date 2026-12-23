package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Cuts chosen one by one, the transcript selection behind them, and listening before cutting. */
public class CutPlanTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Cue cue(long s, long e, String t, long... ws) { Cue c = new Cue(s, e, t); c.wordStartUs = ws; return c; }

    static Clip clip(long dur, Cue... q) {
        Clip c = new Clip();
        c.durationUs = dur; c.srcDurUs = 100_000_000; c.srcStartUs = 5_000_000; c.hasAudio = true;
        c.cues.addAll(Arrays.asList(q));
        return c;
    }

    static final HashSet<String> WORDS = new HashSet<>(Arrays.asList("типа", "короче", "как бы"));

    static void project() {
        Project.clearAll();
        Project.clips.add(clip(10_000_000, cue(1_000_000, 4_000_000, "Я типа пришёл короче домой", 1_000_000, 1_500_000, 2_000_000, 2_600_000, 3_200_000),
                cue(6_000_000, 8_000_000, "как бы вот", 6_000_000, 6_300_000, 7_000_000)));
        Project.clips.add(clip(5_000_000, cue(1_000_000, 2_000_000, "Типа всё", 1_000_000, 1_600_000)));
        AudioItem m = new AudioItem();
        m.startUs = 5_000_000; m.durUs = 3_000_000;
        Project.audios.add(m);
        Project.videoSound.setKey(9_000_000, 40, 0);
    }

    static String text() {
        StringBuilder b = new StringBuilder();
        for (Clip c : Project.clips) for (Cue q : c.cues) b.append(q.text).append('|');
        return b.toString();
    }

    static int apply(CutPlan p) {
        Project.push();
        return p.apply(Project.clips, Project.audios, Project.stickers, Project.videoSound);
    }

    public static void main(String[] a) {
        fillers();
        pauses();
        transcript();
        guide();
        System.out.println("CutPlanTest ok: " + ok);
    }

    static void fillers() {
        project();
        String was = text();
        CutPlan p = CutPlan.fillers(Project.clips, WORDS);
        check(p.items.size() == 4 && p.chosen() == 4, "four fillers");
        check(p.items.get(0).words.equals("типа") && p.items.get(2).words.equals("как бы") && p.items.get(3).atUs == 11_030_000, "words and place on the timeline");
        check(text().equals(was) && Project.clips.size() == 2 && !Project.canUndo(), "a list changes nothing by itself");

        p.all(false);
        check(p.chosen() == 0 && p.savedUs() == 0 && apply(p) == 0 && text().equals(was) && Project.clips.size() == 2, "all rejected: nothing leaves sound or text");

        project();
        p = CutPlan.fillers(Project.clips, WORDS);
        p.items.get(1).on = false;   // keep the first part's «короче»
        p.items.get(3).on = false;   // and the second part's «Типа»
        long total = Project.total(), saved = p.savedUs();
        check(apply(p) == 2, "two pieces");
        check(text().equals("Я|Пришёл короче домой|Вот|Типа всё|") || text().equals("Я|пришёл короче домой|Вот|Типа всё|"), "rejected words stay in the text: " + text());
        check(Math.abs(total - Project.total() - saved) < 10, "exactly the chosen time is gone");
        check(Project.audios.get(0).startUs == 5_000_000 - p.items.get(0).lenUs(), "music is pulled along");
        check(Project.videoSound.kfT[0] == 9_000_000 - saved, "volume points of the video too");
        // the sound of a rejected word is still there: its source time belongs to some part
        long src = 5_000_000 + 2_700_000;
        boolean there = false;
        for (Clip c : Project.clips) there |= src >= c.srcStartUs && src < c.srcStartUs + c.srcSpanUs();
        check(there, "rejected words stay in the sound");
        check(Project.pop() && text().equals("Я типа пришёл короче домой|как бы вот|Типа всё|") && Project.clips.size() == 2 && Project.total() == total && !Project.canUndo(), "one undo step brings everything back");
        check(Project.videoSound.kfT[0] == 9_000_000 && Project.audios.get(0).startUs == 5_000_000, "with the music and the points");

        project();
        check(apply(CutPlan.fillers(Project.clips, WORDS)) == 4 && !text().toLowerCase().contains("типа") && !text().contains("короче") && !text().contains("как бы"), "all accepted: " + text());

        // a filler too short to cut stays in the text as well
        Project.clearAll();
        Project.clips.add(clip(3_000_000, cue(0, 2_000_000, "ну типа да", 0, 500_000, 600_000)));
        p = CutPlan.fillers(Project.clips, WORDS);
        check(p.items.isEmpty(), "0.1 s is not cut");
        // neighbours become one piece
        Project.clearAll();
        Project.clips.add(clip(5_000_000, cue(0, 3_000_000, "вот типа короче да", 0, 500_000, 800_000, 1_400_000)));
        p = CutPlan.fillers(Project.clips, WORDS);
        check(p.items.size() == 2, "0.06 s apart: two pieces");
        apply(p);
        check(text().replace("|", " ").trim().equalsIgnoreCase("вот да"), "both words are gone: " + text());

        // a transition before a part survives cutting its first words
        project();
        Project.clips.get(1).trans = 2;
        Project.clips.get(1).cues.get(0).startUs = 0;
        Project.clips.get(1).cues.get(0).wordStartUs = new long[]{0, 600_000};
        p = CutPlan.fillers(Project.clips, WORDS);
        for (CutPlan.Item i : p.items) i.on = i.clip == Project.clips.get(1);
        apply(p);
        check(Project.clips.size() == 2 && Project.clips.get(1).trans == 2 && Project.clips.get(1).cues.get(0).text.equalsIgnoreCase("всё"), "transition kept");
    }

    /** Speech at −20 dB with silence between the given moments, 20 ms windows. */
    static float[] levels(double len, double... silence) {
        float[] db = new float[(int) (len * 50)];
        for (int i = 0; i < db.length; i++) {
            db[i] = -20 + i % 3;
            for (int k = 0; k < silence.length; k += 2) if (i >= silence[k] * 50 && i < silence[k + 1] * 50) db[i] = -70;
        }
        return db;
    }

    static void pauses() {
        Project.clearAll();
        Clip c = clip(10_000_000, cue(0, 9_000_000, "раз два", 0, 2_000_000)), fast = clip(5_000_000);
        fast.speed = 2f;
        Project.clips.add(c);
        Project.clips.add(fast);
        Map<Clip, float[]> db = new IdentityHashMap<>();
        db.put(c, levels(10, 1, 1.5, 3, 4, 6, 8));
        db.put(fast, levels(10, 2, 4));   // measured on the source: 2 s there are 1 s on the timeline
        CutPlan p = CutPlan.pauses(Project.clips, db, 700_000, null);
        check(p.items.size() == 3 && p.items.get(0).a == 3_150_000 && p.items.get(0).b == 3_850_000, "pauses of 0.7 s and longer, some silence stays");
        check(p.items.get(2).a == 1_150_000 && p.items.get(2).b == 1_850_000 && p.items.get(2).atUs == 11_150_000, "speed is counted");
        p.items.get(1).on = false;
        CutPlan q = CutPlan.pauses(Project.clips, db, 400_000, p);
        check(q.items.size() == 4 && q.items.get(0).on && !q.items.get(2).on, "a new threshold keeps what was switched off");
        check(CutPlan.pauses(Project.clips, db, 1_500_000, q).items.size() == 1, "longer pauses only");
        check(CutPlan.pauses(Project.clips, db, 3_000_000, null).items.isEmpty(), "none that long");
        long total = Project.total();
        check(apply(q) == 3 && Math.abs(total - Project.total() - q.savedUs()) < 10, "cut");
        check(text().replace("|", " ").trim().equals("раз два"), "pauses take no words: " + text());
        check(Project.pop() && Project.total() == total && !Project.canUndo(), "one step");

        // several hundred pieces
        double[] s = new double[1200];
        for (int i = 0; i < 600; i++) { s[i * 2] = i * 3 + 1; s[i * 2 + 1] = i * 3 + 2; }
        Project.clearAll();
        Clip big = clip(1_800_000_000L);
        big.srcDurUs = 2_000_000_000L;
        Project.clips.add(big);
        db.put(big, levels(1800, s));
        p = CutPlan.pauses(Project.clips, db, 700_000, null);
        long t0 = System.nanoTime();
        check(p.items.size() == 600 && apply(p) == 600 && Project.clips.size() == 601, "600 pauses");
        check(System.nanoTime() - t0 < 3_000_000_000L, "fast enough");
        Project.clearAll();
    }

    static void transcript() {
        project();
        Transcript t = new Transcript(Project.clips);
        StringBuilder b = new StringBuilder();
        for (Transcript.Token x : t.tokens) b.append(x.pause() ? "[" + x.text + "]" : x.filler ? "*" + x.text : x.text).append(' ');
        check(b.toString().equals("Я *типа пришёл *короче домой [2,3 с] *как *бы *вот *Типа всё "), "words, fillers and pauses: " + b);
        check(t.lines.size() == 3 && t.tokens.get(5).a == 3_695_000 && t.tokens.get(5).b == 6_000_000, "the pause starts where the word ends");

        boolean[] sel = new boolean[t.tokens.size()];
        check(t.runs(sel).isEmpty() && CutPlan.words(t, sel).items.isEmpty(), "nothing selected");
        sel[1] = true;
        CutPlan p = CutPlan.words(t, sel);
        check(p.items.size() == 1 && p.items.get(0).a == 1_500_000 && p.items.get(0).b == 2_000_000, "a word lasts until the next one");
        Transcript.range(sel, 10, 7);   // from the second part back into the first
        check(sel[7] && sel[8] && sel[9] && sel[10] && !sel[6], "from the last word to the first, across parts");
        p = CutPlan.words(t, sel);
        check(p.items.size() == 3 && p.items.get(1).words.equals("бы вот") && p.items.get(2).words.equals("Типа всё") && p.items.get(2).clip == Project.clips.get(1), "one piece per part");
        List<long[]> hear = t.times(sel);
        check(hear.size() == 3 && hear.get(2)[0] == 11_000_000, "listening uses timeline time");
        p.items.get(2).on = false;
        String second = Project.clips.get(1).cues.get(0).text;
        apply(p);
        check(text().endsWith("|" + second + "|") && !text().contains("бы") && !text().contains("типа"), "only accepted words leave: " + text());
        Project.pop();

        // selecting a pause cuts the pause and no words
        t = new Transcript(Project.clips);
        sel = new boolean[t.tokens.size()];
        sel[5] = true;
        String was = text();
        apply(CutPlan.words(t, sel));
        check(text().equals(was) && Project.total() == 15_000_000 - 2_305_000, "a pause alone");
        // a word between two selected ones is not swallowed
        project();
        t = new Transcript(Project.clips);
        sel = new boolean[t.tokens.size()];
        sel[0] = sel[2] = true;
        check(t.runs(sel).size() == 2, "the word in between stays");
        Project.clearAll();
    }

    static void guide() {
        Guide g = Guide.cut(5_000_000, 6_000_000, 20_000_000);
        check(g.startUs() == 3_500_000 && g.step(4_900_000) == Guide.GO && g.step(4_990_000) == 6_000_000, "1.5 s before, then over the cut");
        check(g.step(6_020_000) == Guide.GO && g.step(7_490_000) == Guide.STOP && g.step(0) == Guide.STOP, "1.5 s after, then stop");
        g = Guide.cut(0, 1_000_000, 2_000_000);
        check(g.startUs() == 1_000_000 && g.step(1_990_000) == Guide.STOP, "a cut at the very start and near the end");
        check(Guide.cut(500_000, 2_000_000, 2_000_000).step(490_000) == Guide.STOP, "a cut at the very end");
        g = new Guide(Arrays.asList(new long[]{0, 1_000_000}, new long[]{1_000_000, 2_000_000}, new long[]{5_000_000, 5_010_000}));
        check(g.step(995_000) == Guide.GO && g.step(1_995_000) == Guide.STOP, "joined pieces play through");
        check(new Guide(new ArrayList<>()).isEmpty(), "nothing to play");
    }
}
