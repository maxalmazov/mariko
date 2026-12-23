package com.example.autosubs;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Trimming and splitting audio tracks, undo of a drag, and the source position used by preview. */
public class TrackTrimTest {
    static int ok;
    static final long S = 1_000_000L;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static AudioItem track() {
        AudioItem a = new AudioItem();
        a.uri = android.net.Uri.parse("content://a/1");
        a.name = "music";
        a.startUs = 2 * S; a.durUs = a.srcDurUs = 10 * S;
        Cue q = new Cue(3 * S, 5 * S, "раз два");
        q.wordStartUs = new long[]{3 * S, 4 * S};
        a.cues.add(q);
        a.setKey(2 * S, 100, 0);
        a.setKey(6 * S, 20, 0);
        return a;
    }

    public static void main(String[] args) throws Exception {
        AudioItem o = track(), a = o.copy();
        check(!a.ranged(), "a whole file is not ranged");
        TrackTrim.start(a, o, 4 * S);
        check(a.startUs == 6 * S && a.inUs == 4 * S && a.durUs == 6 * S && a.endUs(100 * S) == o.endUs(100 * S), "right edge stays");
        check(a.ranged(), "trimmed track is ranged");
        Cue q = a.cues.get(0);
        check(q.startUs == 0 && q.endUs == S && q.wordStartUs[1] == 0 && q.wordStartUs[0] >= 0, "subtitle keeps its place in time");
        check(a.startUs + q.endUs == o.startUs + o.cues.get(0).endUs, "subtitle stays on its words");
        check(a.kfT[0] == 0 && a.kfV[0] == 60 && a.kfT[1] == 2 * S && a.kfV[1] == 20, "volume points stay on the sound");
        TrackTrim.start(a, o, 0);
        check(a.same(o) && !a.ranged(), "dragging back restores everything");
        TrackTrim.start(a, o, -5 * S);
        check(a.startUs == 2 * S && a.inUs == 0, "not before the start of the file");
        TrackTrim.start(a, o, 60 * S);
        check(a.durUs == 300_000 && a.cues.isEmpty(), "minimum length 0.3 s");
        AudioItem t = track();
        t.inUs = 5 * S; t.durUs = 5 * S; t.startUs = S;
        a = t.copy();
        TrackTrim.start(a, t, -9 * S);
        check(a.startUs == 0 && a.inUs == 4 * S && a.durUs == 6 * S, "not before the start of the video");

        a = o.copy();
        TrackTrim.end(a, o, -6 * S);
        check(a.durUs == 4 * S && a.startUs == 2 * S && a.inUs == 0 && a.cues.get(0).endUs == 4 * S && a.cues.get(0).wordStartUs[1] < 4 * S, "right edge");
        TrackTrim.end(a, o, 60 * S);
        check(a.durUs == 10 * S && a.same(o), "not past the end of the file");
        AudioItem f = track();
        f.speed = 2f; f.durUs = 5 * S;
        a = f.copy();
        TrackTrim.start(a, f, S);
        check(a.inUs == 2 * S && a.durUs == 4 * S, "speed: the source moves twice as fast");

        a = track();
        a.loop = true; a.fadeInUs = S; a.fadeOutUs = S;
        AudioItem tail = TrackTrim.split(a, 4 * S);
        check(!a.loop && !tail.loop, "split turns looping off");
        check(a.durUs == 4 * S && tail.startUs == 6 * S && tail.inUs == 4 * S && tail.durUs == 6 * S && tail.id != a.id, "split ranges");
        check(a.cues.get(0).endUs == 4 * S && tail.cues.get(0).startUs == 0 && tail.cues.get(0).endUs == S, "a line across the cut goes to both sides");
        check(a.fadeInUs == S && a.fadeOutUs == 0 && tail.fadeInUs == 0 && tail.fadeOutUs == S, "no fade at the cut");
        check(Math.abs(AudioItem.keyGain(a.kfT, a.kfV, 4 * S) - AudioItem.keyGain(tail.kfT, tail.kfV, 0)) < 0.01f, "volume is continuous at the cut");

        // the same source time in both halves, with trimming and looping
        AudioItem w = track();
        check(PlayerController.sourceUs(w, 7 * S) == PlayerController.sourceUs(tail, 7 * S), "tail plays the same sound");
        w.loop = true; w.inUs = S; w.durUs = 3 * S;
        check(PlayerController.sourceUs(w, 2 * S) == S && PlayerController.sourceUs(w, 5 * S) == S && PlayerController.sourceUs(w, 6 * S + S / 2) == 2 * S + S / 2, "a trimmed loop repeats its range");

        // undo, redo, ready sound of another range
        Project.clearAll();
        AudioItem p = track();
        p.pcm = new java.io.File("whole.pcm");
        Project.audios.add(p);
        AudioItem before = p.copy();
        Project.beginGesture(); Project.gestureStep();
        TrackTrim.start(p, before, 2 * S);
        TrackTrim.start(p, before, 3 * S);
        Project.endGesture();
        p.pcm = new java.io.File("range.pcm");
        check(Project.pop() && p.same(before) && p.pcm == null && !Project.canUndo(), "one drag is one step; sound of the other range is dropped");
        check(Project.redo() && p.inUs == 3 * S && p.durUs == 7 * S, "redo");
        Project.clearUndo();
        before = p.copy();
        Project.beginGesture(); Project.gestureStep();
        TrackTrim.end(p, before, -S);
        TrackTrim.end(p, before, 0);
        Project.endGesture();
        check(!Project.canUndo(), "an unchanged edge adds no step");
        Project.push();
        AudioItem half = TrackTrim.split(p, 3 * S);
        Project.audios.add(half);
        check(Project.pop() && Project.audios.size() == 1 && p.durUs == 7 * S, "undo split");
        check(Project.redo() && Project.audios.size() == 2 && p.durUs == 3 * S && half.durUs == 4 * S, "redo split");

        // every field counts as a change
        for (Class<?> k : new Class<?>[]{AudioItem.class, Sticker.class}) for (Field fl : k.getFields()) {
            if (Modifier.isStatic(fl.getModifiers()) || Modifier.isFinal(fl.getModifiers())) continue;
            if (java.util.Arrays.asList("id", "video", "voice", "thumbIn", "thumbBusy").contains(fl.getName())) continue;
            Object x = k.getConstructor().newInstance(), y = k.getConstructor().newInstance();
            if (k == Sticker.class) { ((Sticker) x).key = ((Sticker) y).key = "e:x"; }
            if (fl.getType() == int.class) fl.setInt(y, fl.getInt(y) + 1);
            else if (fl.getType() == long.class) fl.setLong(y, fl.getLong(y) + 1);
            else if (fl.getType() == float.class) fl.setFloat(y, fl.getFloat(y) + 1);
            else if (fl.getType() == boolean.class) fl.setBoolean(y, !fl.getBoolean(y));
            else continue;
            check(!(k == AudioItem.class ? ((AudioItem) x).same((AudioItem) y) : ((Sticker) x).same((Sticker) y)), "same() sees " + fl.getName());
        }

        // drafts: new fields survive, an old track gets the length of its file
        Project.clearAll();
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("content://v/1"); c.durationUs = 20 * S;
        Project.clips.add(c);
        AudioItem r = track();
        TrackTrim.start(r, r.copy(), 2 * S);
        Project.audios.add(r);
        JSONObject saved = new JSONObject(Drafts.toJson(0));
        Drafts.load(saved, u -> { Clip k = new Clip(); k.uri = u; return k; }, u -> true, new StringBuilder());
        check(Project.audios.get(0).same(r), "trimmed track survives a draft");
        saved.getJSONArray("audios").getJSONObject(0).put("src", 0L).put("in", 0L);
        Drafts.load(saved, u -> { Clip k = new Clip(); k.uri = u; return k; }, u -> true, new StringBuilder());
        check(Project.audios.get(0).srcDurUs == Project.audios.get(0).durUs && !Project.audios.get(0).ranged(), "old track is a whole file");
        Project.clearAll();
        System.out.println("TrackTrimTest ok: " + ok);
    }
}
