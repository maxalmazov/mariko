package com.example.autosubs;

import android.net.Uri;

/** Copies of parts, tracks, overlay windows and stickers. */
public class DuplicatesTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] args) {
        final long S = 1_000_000L;
        Clip c = new Clip();
        c.uri = Uri.parse("content://v/1");
        c.srcStartUs = 2 * S; c.durationUs = 4 * S; c.srcDurUs = 20 * S;
        c.speed = 2f; c.filter = 3; c.trans = 2; c.setCrop(0.1f, 0.2f, 0.8f, 0.9f); c.adj[1] = 30;
        c.cues.add(new Cue(0, S, "слово"));
        Clip d = c.duplicate();
        check(d.id != c.id && d.uri.equals(c.uri) && d.srcStartUs == 2 * S && d.durationUs == 4 * S && d.srcDurUs == 20 * S, "same source range");
        check(d.speed == 2f && d.filter == 3 && d.cropR == 0.8f && d.adj[1] == 30, "same look");
        check(d.trans == 0 && c.trans == 2, "no transition on the copy");
        d.cues.get(0).text = "другое"; d.adj[1] = 0;
        check(c.cues.get(0).text.equals("слово") && c.adj[1] == 30, "the copy is independent");

        AudioItem a = new AudioItem();
        a.startUs = S; a.durUs = 3 * S; a.loop = true; a.volPct = 70;
        a.setKey(S, 40, 0);
        AudioItem t = Duplicates.track(a, 20 * S);
        check(t.id != a.id && t.startUs == 4 * S && t.durUs == 3 * S && !t.loop && a.loop && t.volPct == 70 && t.kfV[0] == 40, "track goes after the first pass, no loop");
        check(Duplicates.track(a, 3 * S).startUs == 3 * S - 200_000, "track near the end stays visible");
        check(Duplicates.track(a, 100_000).startUs == 0, "never before zero");

        AudioItem o = new AudioItem();
        o.video = true; o.startUs = S; o.durUs = 3 * S;
        Sticker st = new Sticker();
        st.key = "o:" + o.id + ":2"; st.startUs = S; st.endUs = 4 * S; st.scale = 0.4f;
        AudioItem w = Duplicates.window(o, 6 * S);
        Sticker ws = Duplicates.windowSticker(st, w);
        check(w.startUs == 4 * S && w.durUs == 2 * S, "window is cut at the end of the video");
        check(ws.key.equals("o:" + w.id + ":2") && ws.id != st.id && ws.startUs == 4 * S && ws.endUs == 6 * S && ws.scale == 0.4f, "window sticker follows its track");

        Sticker s = new Sticker();
        s.key = "e:x"; s.cx = 0.5f; s.cy = 0.93f; s.startUs = S; s.endUs = 2 * S;
        s.setKey(0);
        Sticker n = Duplicates.sticker(s);
        check(n.id != s.id && Math.abs(n.cx - 0.55f) < 1e-5 && Math.abs(n.cy - 0.95f) < 1e-5 && n.startUs == S && n.endUs == 2 * S, "sticker is shifted, same time");
        check(Math.abs(n.keys.get(0).cx - 0.55f) < 1e-5 && s.keys.get(0).cx == 0.5f, "motion moves with the copy");

        // one step back and forward
        Project.clearAll();
        Project.clips.add(c);
        Project.stickers.add(s);
        Project.push();
        Project.clips.add(1, d);
        Project.stickers.add(n);
        check(Project.pop() && Project.clips.size() == 1 && Project.stickers.size() == 1, "undo removes the copies");
        check(Project.redo() && Project.clips.get(1) == d && Project.stickers.get(1) == n, "redo returns them");
        Project.clearAll();
        System.out.println("DuplicatesTest ok: " + ok);
    }
}
