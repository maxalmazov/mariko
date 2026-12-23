package com.example.autosubs;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Drafts: everything the user can change survives save and load, copies carry every field, and a draft
 * written by an older version opens with the values it had.
 */
public class DraftRoundTripTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Clip load(Uri u) {
        Clip c = new Clip();
        c.uri = u;
        c.srcDurUs = c.durationUs = 60_000_000;
        c.rawW = 1920; c.rawH = 1080;
        return c;
    }

    static long reload(JSONObject o) throws Exception {
        return Drafts.load(o, DraftRoundTripTest::load, u -> true, new StringBuilder());
    }

    /** Changes every plain field by a small amount, so a forgotten field shows up. */
    static void touch(Object o, Set<String> skip) throws Exception {
        for (Field f : o.getClass().getFields()) {
            if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers()) || skip.contains(f.getName())) continue;
            if (f.getType() == int.class) f.setInt(o, f.getInt(o) + 3);
            else if (f.getType() == long.class) f.setLong(o, f.getLong(o) + 7_000);
            else if (f.getType() == float.class) f.setFloat(o, f.getFloat(o) + 0.25f);
            else if (f.getType() == boolean.class) f.setBoolean(o, !f.getBoolean(o));
        }
    }

    static void same(Object a, Object b, Set<String> skip, String what) throws Exception {
        for (Field f : a.getClass().getFields()) {
            if (Modifier.isStatic(f.getModifiers()) || skip.contains(f.getName())) continue;
            Object x = f.get(a), y = f.get(b);
            boolean eq = x instanceof long[] ? Arrays.equals((long[]) x, (long[]) y)
                    : x instanceof int[] ? Arrays.equals((int[]) x, (int[]) y)
                    : x instanceof java.util.List ? ((java.util.List<?>) x).size() == ((java.util.List<?>) y).size()
                    : java.util.Objects.equals(x, y);
            check(eq, what + "." + f.getName() + ": " + x + " / " + y);
        }
    }

    // Not saved on purpose: taken from the file, or caches.
    static final Set<String> CLIP_SKIP = new HashSet<>(Arrays.asList("id", "srcDurUs", "rawW", "rawH", "rot", "hasAudio", "pcm", "thumb", "name"));
    static final Set<String> AUDIO_SKIP = new HashSet<>(Arrays.asList("id", "pcm", "thumb", "thumbIn", "thumbBusy"));

    /** A project made only of photos is saved and opened again; the photo loader gets the file. */
    static void photos() throws Exception {
        Project.clearAll();
        Clip p = PhotoMotion.part(Uri.parse("file:///files/photos/a.img"), "a", 400, 300);
        p.photoFill = false;
        p.photoMotion = PhotoMotion.PAN;
        Clip q = p.splitAt(1_500_000);
        Project.clips.add(p);
        Project.clips.add(q);
        final int[] asked = {0};
        Drafts.load(new JSONObject(Drafts.toJson(0)), new Drafts.ClipLoader() {
            @Override public Clip load(Uri u) { throw new AssertionError("a photo opened as a video"); }
            @Override public Clip photo(Uri u) { asked[0]++; return PhotoMotion.part(u, "x", 400, 300); }
        }, u -> true, new StringBuilder());
        check(asked[0] == 2 && Project.clips.size() == 2, "both parts are back");
        Set<String> skip = new HashSet<>(Arrays.asList("id", "thumb", "pcm"));
        same(p, Project.clips.get(0), skip, "photo");
        same(q, Project.clips.get(1), skip, "second half");
    }

    public static void main(String[] args) throws Exception {
        Project.clearAll();
        Clip c = load(Uri.parse("content://v/1"));
        c.name = "clip";
        touch(c, CLIP_SKIP);
        c.volPct = 37;
        c.adj = new int[]{1, -2, 3, -4, 5};
        c.cues.add(new Cue(0, 1_000_000, "раз \"два\"\nтри"));
        c.cues.get(0).wordStartUs = new long[]{0, 300_000, 600_000};
        Project.clips.add(c);
        AudioItem a = new AudioItem();
        a.uri = Uri.parse("content://a/1");
        a.name = "music";
        a.durUs = 5_000_000;
        touch(a, AUDIO_SKIP);
        a.setKey(1_000_000, 40, 1000);
        Project.audios.add(a);
        same(a, a.copy(), new HashSet<>(Arrays.asList("cues")), "copy");

        Project.subMode = TimedText.BOTH;
        Project.subLang = "deu";
        JSONObject saved = new JSONObject(Drafts.toJson(123));
        check(reload(saved) == 123, "position");
        Clip c2 = Project.clips.get(0);
        same(c, c2, CLIP_SKIP, "clip");
        check(c2.cues.get(0).text.equals("раз \"два\"\nтри") && c2.cues.get(0).wordStartUs[2] == 600_000, "subtitle text and word times");
        same(a, Project.audios.get(0), AUDIO_SKIP, "audio");
        check(Project.subMode == TimedText.BOTH && Project.subLang.equals("deu"), "subtitle mode and language");
        check(saved.optBoolean("burn", false), "older versions still see the subtitles");
        photos();

        // a draft from 4.8: only the keys that existed then
        JSONObject old = new JSONObject("{\"v\":1,\"pos\":5,\"vol\":80,\"burn\":true,\"aspect\":1,\"quality\":720,\"clips\":[{\"uri\":\"content://v/2\",\"name\":\"x\","
                + "\"dur\":4000000,\"src\":1000000,\"speed\":2,\"filter\":0,\"fpct\":100,\"trans\":0,\"transUs\":500000,\"fx\":0,\"cues\":[]}],"
                + "\"audios\":[{\"uri\":\"content://a/2\",\"id\":4,\"name\":\"m\",\"start\":500000,\"dur\":9000000,\"vol\":60,\"loop\":true,\"cues\":[]}],\"stickers\":[]}");
        check(reload(old) == 5, "old draft opens");
        Clip oc = Project.clips.get(0);
        check(Project.subMode == TimedText.BURNED && Project.subLang.equals("rus"), "old draft: burned in");
        check(!oc.photo, "old parts are videos");
        check(oc.volPct == 100, "old parts play at full volume");
        check(oc.srcStartUs == 1_000_000 && oc.durationUs == 4_000_000 && oc.speed == 2f && !oc.hasAdj(), "old clip unchanged");
        AudioItem oa = Project.audios.get(0);
        check(oa.startUs == 500_000 && oa.durUs == 9_000_000 && oa.inUs == 0 && oa.loop && oa.volPct == 60, "old track unchanged");
        check(Project.origVolPct == 80 && Project.duckPct == 100 && !Project.videoSound.hasKeys(), "old project settings");
        old.put("burn", false);
        reload(old);
        check(Project.subMode == TimedText.NONE, "old draft: no subtitles");
        StringBuilder lost = new StringBuilder();
        Drafts.load(old, DraftRoundTripTest::load, u -> false, lost);
        check(Project.audios.isEmpty() && lost.toString().equals("m"), "a missing file is reported");
        Project.clearAll();
        Project.origVolPct = 100;
        System.out.println("DraftRoundTripTest ok: " + ok);
    }
}
