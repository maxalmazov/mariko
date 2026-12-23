package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/** Joining a subtitle with the next one. */
public class CueMergeTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Cue cue(long s, long e, String t, long... w) {
        Cue c = new Cue(s, e, t);
        c.wordStartUs = w.length == 0 ? null : w;
        return c;
    }

    public static void main(String[] args) {
        Cue a = cue(0, 1000, " раз два ", 0, 500), b = cue(1500, 2500, "три", 1500);
        a.mergeWith(b);
        check(a.text.equals("раз два три") && a.startUs == 0 && a.endUs == 2500, "text and times");
        check(java.util.Arrays.equals(a.wordStartUs, new long[]{0, 500, 1500}), "word times are kept");
        a = cue(0, 1000, "раз два", 0, 500);
        a.mergeWith(cue(1500, 2500, "три"));
        check(a.wordStartUs == null && a.wordStarts().length == 3, "estimated when one side has none");
        a = cue(0, 1000, "раз два лишнее", 0, 500);
        a.mergeWith(cue(1500, 2500, "три", 1500));
        check(a.wordStartUs == null, "edited text: old marks do not fit");
        a = cue(0, 1000, "");
        a.mergeWith(cue(1500, 2500, "три", 1500));
        check(a.text.equals("три"), "empty line adds no space");
        a = cue(0, 3000, "раз", 0);
        a.mergeWith(cue(1000, 2000, "два", 1000));
        check(a.endUs == 3000, "a longer first line keeps its end");

        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5000;
        Cue x = cue(0, 1000, "x", 0), y = cue(1000, 2000, "y", 1000), z = cue(2000, 3000, "z", 2000);
        c.cues.add(x); c.cues.add(z); c.cues.add(y);   // the list may be out of order after moving a line
        check(Cue.nextOf(c.cues, x) == y && Cue.nextOf(c.cues, z) == null, "next by time");
        Project.clips.add(c);
        Project.push();
        x.mergeWith(y);
        c.cues.remove(y);
        check(Project.pop() && c.cues.size() == 3 && c.cues.get(0).text.equals("x"), "undo");
        check(Project.redo() && c.cues.size() == 2 && c.cues.get(0).text.equals("x y"), "redo");
        Project.clearAll();
        System.out.println("CueMergeTest ok: " + ok);
    }
}
