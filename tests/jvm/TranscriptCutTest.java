package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/** Transcript-based editing: selected words become cut ranges and leave the text. */
public class TranscriptCutTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Cue cue(long s, long e, String t, long... ws) { Cue c = new Cue(s, e, t); c.wordStartUs = ws; return c; }

    public static void main(String[] args) {
        List<Cue> cues = new ArrayList<>();
        cues.add(cue(0, 2_000_000, "Привет это мой канал", 0, 400_000, 800_000, 1_200_000));
        cues.add(cue(2_100_000, 3_500_000, "сегодня про монтаж", 2_100_000, 2_700_000, 3_000_000));
        boolean[][] sel = {new boolean[4], new boolean[3]};
        check(TranscriptCut.ranges(cues, sel).isEmpty(), "nothing selected, nothing cut");
        sel[0][1] = true;   // «это»
        List<SmartCut.Range> r = TranscriptCut.ranges(cues, sel);
        check(r.size() == 1 && r.get(0).a == 400_000 && r.get(0).b == 800_000, "word runs to the next word");
        sel[0][2] = true;   // «мой» joins with «это»
        r = TranscriptCut.ranges(cues, sel);
        check(r.size() == 1 && r.get(0).a == 400_000 && r.get(0).b == 1_200_000, "neighbouring words merge");
        sel[0][3] = true; sel[1][0] = true;   // across the cue boundary: gap of 100 ms merges
        r = TranscriptCut.ranges(cues, sel);
        check(r.size() == 1 && r.get(0).b == 2_700_000, "selection across cues merges small gaps");
        check(TranscriptCut.count(sel) == 4, "count");
        boolean[][] last = {new boolean[4], {false, false, true}};
        r = TranscriptCut.ranges(cues, last);
        check(r.size() == 1 && r.get(0).a == 3_000_000 && r.get(0).b <= 3_500_000, "last word ends by the cue end");
        // short word gets the minimum cut length
        List<Cue> s = new ArrayList<>();
        s.add(cue(0, 1_000_000, "а вот", 0, 50_000));
        boolean[][] ss = {{true, false}};
        check(TranscriptCut.ranges(s, ss).get(0).b - TranscriptCut.ranges(s, ss).get(0).a >= TranscriptCut.MIN_US, "minimum cut length");
        // text removal
        TranscriptCut.removeWords(cues, sel);
        check(cues.size() == 2 && cues.get(0).text.equals("Привет"), "words leave the first line");
        check(cues.get(1).text.equals("Про монтаж") && cues.get(1).wordStartUs.length == 2, "second line keeps its timings");
        boolean[][] all = {{true}, {true, true}};
        TranscriptCut.removeWords(cues, all);
        check(cues.isEmpty(), "emptied lines are removed");
        System.out.println("TranscriptCutTest ok: " + ok);
    }
}
