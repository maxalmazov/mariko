package com.example.autosubs;

import org.json.JSONObject;

/** Appearance and disappearance of titles: the iOS formulas, the edges, very short titles, history and drafts. */
public class TitleAnimationTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(float a, double b) { return Math.abs(a - b) < 1e-4; }

    static float[] at(int kind, long anim, long t, long len) {
        float[] o = new float[3];
        TitleAnimation.look(kind, anim, t, len, o);
        return o;
    }

    public static void main(String[] x) throws Exception {
        long S = 1_000_000, D = 400_000;
        for (long t = 0; t <= 3 * S; t += 100_000) {
            float[] n = at(TitleAnimation.NONE, D, t, 3 * S);
            check(n[0] == 1 && n[1] == 1 && n[2] == 0, "no animation");
        }
        for (int k = TitleAnimation.FADE; k <= TitleAnimation.POP; k++) {
            float[] mid = at(k, D, 3 * S / 2, 3 * S), a = at(k, D, 0, 3 * S), z = at(k, D, 3 * S, 3 * S);
            check(near(mid[0], 1) && near(mid[1], 1) && near(mid[2], 0), "at rest in the middle: " + k);
            check(a[0] == 0 && z[0] == 0, "hidden on both edges: " + k);
            for (long t = 0; t <= D; t += 20_000) {
                float[] p = at(k, D, t, 3 * S), q = at(k, D, 3 * S - t, 3 * S);
                check(near(p[0], q[0]) && near(p[1], q[1]) && near(p[2], q[2]), "leaves as it came");
                check(p[0] >= 0 && p[0] <= 1, "opacity within limits");
            }
            check(near(at(k, D, D, 3 * S)[0], 1) && near(at(k, D, D, 3 * S)[1], 1), "over after 0.4 s");
            // a title shorter than both animations: they meet in the middle, nothing jumps
            check(near(at(k, D, 100_000, 200_000)[0], 1) && at(k, 2 * S, 0, 200_000)[0] == 0, "very short title: " + k);
            float prev = 0;
            for (long t = 0; t <= 200_000; t += 1_000) {
                float v = at(k, 2 * S, t, 200_000)[0];
                check(Math.abs(v - prev) < 0.05f, "smooth");
                prev = v;
            }
            check(!Float.isNaN(at(k, 0, 0, 0)[0]) && !Float.isNaN(at(k, D, 5, 1)[1]), "no division by zero");
        }
        // numbers of the iOS version, half way in: e = 1 - 0.5^3 = 0.875
        check(near(at(TitleAnimation.FADE, D, 200_000, 3 * S)[0], 0.875), "fade");
        check(near(at(TitleAnimation.RISE, D, 200_000, 3 * S)[2], 0.005), "rise");
        check(near(at(TitleAnimation.RISE, D, 0, 3 * S)[2], 0.04), "rise starts 4 % lower");
        float[] pop = at(TitleAnimation.POP, D, 200_000, 3 * S);
        check(near(pop[0], 1) && near(pop[1], 0.95 + 0.08 * Math.sin(Math.PI * 0.875)), "pop");
        check(near(at(TitleAnimation.POP, D, 0, 3 * S)[1], 0.6), "pop starts at 60 %");

        // history, copy, drafts
        Project.clearAll();
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("content://v/1");
        c.name = "v";
        c.durationUs = 5 * S;
        Project.clips.add(c);
        Sticker t = new Sticker();
        t.key = new TextTitle().key();
        t.endUs = 3 * S;
        t.anim = 2;
        check(t.appear == TitleAnimation.NONE && t.appearUs == D, "defaults");
        Project.stickers.add(t);
        String old = Drafts.toJson(0).replace("\"app\":0,", "").replace("\"appUs\":400000,", "").replace(",\"app\":0", "").replace(",\"appUs\":400000", "");
        check(!old.contains("appUs"), "a draft as 4.9.20 wrote it");
        Project.push();
        t.appear = TitleAnimation.POP; t.appearUs = 900_000;
        check(t.copy().appear == TitleAnimation.POP && Duplicates.sticker(t).appearUs == 900_000, "copies carry it");
        String now = Drafts.toJson(0);
        check(Project.pop() && t.appear == 0 && t.appearUs == D && Project.redo() && t.appear == TitleAnimation.POP && t.appearUs == 900_000, "undo and redo");
        Drafts.ClipLoader l = u -> { Clip k = new Clip(); k.uri = u; k.durationUs = 5_000_000; return k; };
        Drafts.load(new JSONObject(now), l, u -> true, new StringBuilder());
        check(Project.stickers.get(0).appear == TitleAnimation.POP && Project.stickers.get(0).appearUs == 900_000 && Project.stickers.get(0).anim == 2, "saved");
        Drafts.load(new JSONObject(old), l, u -> true, new StringBuilder());
        check(Project.stickers.get(0).appear == TitleAnimation.NONE && Project.stickers.get(0).anim == 2, "an old title keeps its animation and gets no fade");
        Project.clearAll();
        System.out.println("TitleAnimationTest ok: " + ok);
    }
}
