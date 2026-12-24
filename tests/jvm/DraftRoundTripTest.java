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
            boolean eq = x instanceof float[] ? Arrays.equals((float[]) x, (float[]) y)
                    : x instanceof long[] ? Arrays.equals((long[]) x, (long[]) y)
                    : x instanceof int[] ? Arrays.equals((int[]) x, (int[]) y)
                    : x instanceof java.util.List ? ((java.util.List<?>) x).size() == ((java.util.List<?>) y).size()
                    : java.util.Objects.equals(x, y);
            check(eq, what + "." + f.getName() + ": " + x + " / " + y);
        }
    }

    // Not saved on purpose: taken from the file, or caches.
    static final Set<String> CLIP_SKIP = new HashSet<>(Arrays.asList("id", "srcDurUs", "rawW", "rawH", "rot", "hasAudio", "pcm", "thumb", "name"));
    static final Set<String> AUDIO_SKIP = new HashSet<>(Arrays.asList("id", "pcm", "thumb", "thumbIn", "thumbBusy"));

    /** Up to 4.9.19 ducking was one setting for the project: every music track gets it, voice and overlays do not. */
    static void ducking(JSONObject was) throws Exception {
        JSONObject old = new JSONObject(was.toString());
        JSONArray au = old.getJSONArray("audios");
        au.put(new JSONObject("{\"uri\":\"content://a/3\",\"id\":5,\"name\":\"v\",\"voice\":true,\"dur\":1000000}"));
        au.put(new JSONObject("{\"uri\":\"content://a/4\",\"id\":6,\"name\":\"o\",\"video\":true,\"dur\":1000000}"));
        au.put(new JSONObject("{\"uri\":\"content://a/5\",\"id\":7,\"name\":\"m2\",\"dur\":1000000}"));
        old.put("duck", new JSONArray().put(22).put(120).put(350).put(3));
        reload(old);
        for (int i : new int[]{0, 3}) {
            AudioItem m = Project.audios.get(i);
            check(m.duckOn && m.duckPct == 22 && m.duckAttackMs == 120 && m.duckReleaseMs == 350 && m.duckSens == 100 && Ducking.preset(m) == 3, "music track " + i + " keeps the project's ducking");
        }
        check(!Project.audios.get(1).duckOn && !Project.audios.get(2).duckOn, "voice and overlay are never ducked");
        reload(new JSONObject(Drafts.toJson(0)));
        check(Project.audios.get(0).duckSens == 100 && Project.audios.get(0).duckOn && !Project.audios.get(1).duckOn, "and it is saved per track");
        old.put("duck", new JSONArray().put(100).put(180).put(450).put(0));
        reload(old);
        check(!Project.audios.get(0).duckOn && Project.audios.get(0).duckPct == 45, "switched off stays off");
    }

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

    /** The moving frame: pieces of a part share one stored measurement, and old or broken drafts still open. */
    static void framing() throws Exception {
        Project.clearAll();
        Clip a = load(Uri.parse("content://v/1"));
        a.durationUs = 6_000_000;
        check(!Drafts.toJson(0).contains("\"move\"") && !Drafts.toJson(0).contains("tracks"), "nothing extra without it");
        a.framing.shake = new Shake(new long[]{0, 100_033, 5_000_000_000L}, new int[]{0, -1234, 250_000}, new int[]{5, 6, -7});
        a.framing.faces = new FaceTrack(new long[]{0, 333_333}, new int[][]{{1, 2, 3, 4, -5, 6, 7, 8}, {}});
        a.framing.steady = a.framing.follow = true;
        a.framing.steadyPct = 30;
        a.framing.shiftPct = -20;
        Clip b = a.splitAt(2_000_000);
        b.framing.steady = false;
        Project.clips.add(a);
        Project.clips.add(b);
        JSONObject j = new JSONObject(Drafts.toJson(0));
        check(j.getJSONArray("tracks").length() == 2, "two measurements for two pieces, not four");
        reload(j);
        Clip x = Project.clips.get(0), y = Project.clips.get(1);
        check(x.framing.same(a.framing) && y.framing.same(b.framing) && x.framing.shake == y.framing.shake, "everything is back, still shared");
        j.getJSONArray("tracks").getJSONObject(0).put("x", new JSONArray().put(1));
        reload(j);
        check(Project.clips.size() == 2 && Project.clips.get(0).framing.shake == null && !Project.clips.get(0).framing.steady && Project.clips.get(0).framing.follow, "a broken measurement is dropped, the project opens");
    }

    /** Zoom points and the strength of the chroma key. */
    static void zoom() throws Exception {
        Project.clearAll();
        Clip a = load(Uri.parse("content://v/1"));
        a.durationUs = 6_000_000;
        Project.clips.add(a);
        check(!Drafts.toJson(0).contains("\"zoom\""), "nothing extra without zoom");
        a.zoomKeys = new ZoomKey[]{new ZoomKey(1_000_000, 1.35, 0.4, 0.6, ZoomKey.WHOLE_WAY, false), new ZoomKey(5_000_000_123L, 1, 0.5, 0.5, 400_000, true)};
        Clip b = a.splitAt(2_000_000);
        Project.clips.add(b);
        AudioItem w = new AudioItem();
        w.uri = Uri.parse("content://o/1");
        w.name = "o";
        w.video = true;
        w.durUs = 1_000_000;
        w.keyOn = true;
        w.keyColor = 0x123456;
        w.keySpill = 35;
        Project.audios.add(w);
        JSONObject j = new JSONObject(Drafts.toJson(0));
        ZoomKey[] was = a.zoomKeys;
        reload(j);
        check(Arrays.equals(Project.clips.get(0).zoomKeys, was) && Arrays.equals(Project.clips.get(1).zoomKeys, was), "the points are back in both pieces");
        check(Project.audios.get(0).keySpill == 35 && Project.audios.get(0).keyColor == 0x123456, "colour and strength are back");
        j.getJSONArray("clips").getJSONObject(0).put("zoom", new JSONArray().put(7).put(new JSONArray().put(1)).put(new JSONArray().put(5).put(9.0).put(0.5).put(0.5).put(-1).put(0)));
        reload(j);
        check(Project.clips.get(0).zoomKeys.length == 1 && Project.clips.get(0).zoomKeys[0].zoom == 2, "broken points are dropped, the zoom stays within its limits");
    }

    public static void main(String[] args) throws Exception {
        Project.clearAll();
        Clip c = load(Uri.parse("content://v/1"));
        c.name = "clip";
        touch(c, CLIP_SKIP);
        c.volPct = 37;
        c.curve = new float[]{0.5f, 0.3f, 4, 1, 1.8f}; c.curveSrcUs = 5_000; c.curveSpanUs = 40_000_000;
        Project.keepPitch = false;
        c.adj = new int[]{1, -2, 3, -4, 5, 60, -70};
        c.mask = Mask.of(new double[]{2, 0.25, 0.75, 0.5, 1.25, -45, 0.125, 1});
        c.cues.add(new Cue(0, 1_000_000, "раз \"два\"\nтри"));
        c.cues.get(0).wordStartUs = new long[]{0, 300_000, 600_000};
        c.cues.get(0).setMark(new WordMark(1, "\uD83D\uDD25", false));
        c.cues.get(0).setMark(new WordMark(2, null, true));
        Project.clips.add(c);
        AudioItem a = new AudioItem();
        a.uri = Uri.parse("content://a/1");
        a.name = "music";
        a.durUs = 5_000_000;
        touch(a, AUDIO_SKIP);
        a.setKey(1_000_000, 40, 1000);
        a.adj = new int[]{-7, 6, -5, 4, -3, 20, 10};
        a.mask = Mask.of(new double[]{3, 0.5, 0.25, 0.6, 0.6, 90, 0, 0});
        Project.audios.add(a);
        same(a, a.copy(), new HashSet<>(Arrays.asList("cues")), "copy");

        Project.subMode = TimedText.BOTH;
        Project.subLang = "deu";
        Project.videoSound.eqLow = -4; Project.videoSound.eqMid = 3; Project.videoSound.eqHigh = 2; Project.videoSound.noise = 45;
        JSONObject saved = new JSONObject(Drafts.toJson(123));
        check(reload(saved) == 123, "position");
        Clip c2 = Project.clips.get(0);
        same(c, c2, CLIP_SKIP, "clip");
        check(c2.cues.get(0).text.equals("раз \"два\"\nтри") && c2.cues.get(0).wordStartUs[2] == 600_000, "subtitle text and word times");
        check(c2.cues.get(0).marks().equals(c.cues.get(0).marks()) && c2.cues.get(0).marks().size() == 2, "key words and their emoji");
        same(a, Project.audios.get(0), AUDIO_SKIP, "audio");
        check(Project.subMode == TimedText.BOTH && Project.subLang.equals("deu"), "subtitle mode and language");
        AudioItem vs = Project.videoSound;
        check(vs.eqLow == -4 && vs.eqMid == 3 && vs.eqHigh == 2 && vs.noise == 45, "processing of the video sound");
        check(!Project.keepPitch, "voice pitch");
        check(saved.optBoolean("burn", false), "older versions still see the subtitles");
        photos();
        framing();
        zoom();

        JSONObject before = new JSONObject(saved.toString());   // written by 4.9.24: the key is not there
        before.getJSONArray("clips").getJSONObject(0).getJSONArray("cues").getJSONObject(0).remove("k");
        reload(before);
        check(Project.clips.get(0).cues.get(0).marks().isEmpty() && Project.clips.get(0).cues.get(0).text.startsWith("раз"), "an older draft has no key words");

        // a draft from 4.8: only the keys that existed then
        JSONObject old = new JSONObject("{\"v\":1,\"pos\":5,\"vol\":80,\"burn\":true,\"aspect\":1,\"quality\":720,\"clips\":[{\"uri\":\"content://v/2\",\"name\":\"x\","
                + "\"dur\":4000000,\"src\":1000000,\"speed\":2,\"filter\":0,\"fpct\":100,\"trans\":0,\"transUs\":500000,\"fx\":0,\"cues\":[]}],"
                + "\"audios\":[{\"uri\":\"content://a/2\",\"id\":4,\"name\":\"m\",\"start\":500000,\"dur\":9000000,\"vol\":60,\"loop\":true,\"cues\":[]}],\"stickers\":[]}");
        check(reload(old) == 5, "old draft opens");
        Clip oc = Project.clips.get(0);
        check(Project.subMode == TimedText.BURNED && Project.subLang.equals("rus"), "old draft: burned in");
        check(!oc.photo, "old parts are videos");
        check(oc.framing.blank() && MovingFrame.of(oc, 9 / 16.0) == null, "no moving frame in old drafts");
        check(oc.zoomKeys.length == 0 && Project.audios.get(0).keySpill == 80, "old drafts: no zoom, the tint is removed as before");
        check(oc.curve == null && Project.keepPitch, "no curve, the pitch is kept");
        check(oc.volPct == 100, "old parts play at full volume");
        check(oc.srcStartUs == 1_000_000 && oc.durationUs == 4_000_000 && oc.speed == 2f && !oc.hasAdj(), "old clip unchanged");
        check(oc.adj.length == Tone.SIZE && !Project.audios.get(0).hasAdj() && !oc.mask.on() && !Project.audios.get(0).mask.on(), "old drafts have no highlights, shadows or window correction");
        old.getJSONArray("clips").getJSONObject(0).put("adj", new JSONArray().put(10).put(20).put(30).put(40).put(50));
        reload(old);
        check(Arrays.equals(Project.clips.get(0).adj, new int[]{10, 20, 30, 40, 50, 0, 0}), "five old values keep their places");
        AudioItem oa = Project.audios.get(0);
        check(oa.startUs == 500_000 && oa.durUs == 9_000_000 && oa.inUs == 0 && oa.loop && oa.volPct == 60, "old track unchanged");
        check(Project.origVolPct == 80 && !oa.duckOn && !Project.videoSound.hasKeys() && Project.videoSound.noise == 0 && Project.videoSound.eqLow == 0, "old project settings");
        ducking(old);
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
