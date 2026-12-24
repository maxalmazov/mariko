package com.example.autosubs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Auto zoom by phrases: the cases shared with iOS (cases/zoom.json) and the rules on random speech. */
public class AutoZoomTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static long us(double s) { return Math.round(s * 1e6); }

    static Clip part(double seconds) {
        Clip c = new Clip();
        c.uri = android.net.Uri.parse("file:///a.mp4");
        c.rawW = 1920; c.rawH = 1080;
        c.srcStartUs = us(20);
        c.durationUs = us(seconds);
        c.srcDurUs = us(600);
        return c;
    }

    static Cue cue(double a, double b, String text, double... words) {
        Cue q = new Cue(us(a), us(b), text);
        q.wordStartUs = new long[words.length];
        for (int i = 0; i < words.length; i++) q.wordStartUs[i] = us(words[i]);
        return q;
    }

    static void shared() throws Exception {
        JSONArray all = new JSONObject(new String(Files.readAllBytes(Paths.get("tests/jvm/cases/zoom.json")), StandardCharsets.UTF_8)).getJSONArray("plan");
        check(all.length() > 10, "the cases are there");
        List<String> bad = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject c = all.getJSONObject(i);
            List<Clip> parts = new ArrayList<>();
            List<Cue> cues = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("parts").length(); k++) {
                JSONObject p = c.getJSONArray("parts").getJSONObject(k);
                Clip x = part(p.optDouble("duration"));
                x.photo = p.optBoolean("photo");
                JSONArray hand = p.optJSONArray("manual");
                if (hand != null) {
                    x.zoomKeys = new ZoomKey[hand.length()];
                    for (int h = 0; h < hand.length(); h++) x.zoomKeys[h] = new ZoomKey(us(20 + hand.getJSONArray(h).getDouble(0)), hand.getJSONArray(h).getDouble(1), 0.5, 0.5, ZoomKey.WHOLE_WAY, false);
                }
                parts.add(x);
            }
            for (int k = 0; k < c.getJSONArray("lines").length(); k++) {
                JSONObject q = c.getJSONArray("lines").getJSONObject(k);
                double[] w = new double[q.getJSONArray("words").length()];
                for (int h = 0; h < w.length; h++) w[h] = q.getJSONArray("words").getDouble(h);
                cues.add(cue(q.optDouble("start"), q.optDouble("end"), q.getString("text"), w));
            }
            AutoZoom.Settings s = new AutoZoom.Settings();
            s.smooth = c.optBoolean("smooth");
            s.spacing = c.optDouble("spacing");
            StringBuilder got = new StringBuilder(), want = new StringBuilder();
            for (AutoZoom.Plan p : AutoZoom.plan(parts, cues, s)) {
                got.append(p.entry).append(':');
                for (AutoZoom.Change x : p.changes) got.append(us(x.start)).append('-').append(us(x.end)).append(x.closer).append(' ');
                got.append('|');
            }
            for (int k = 0; k < c.getJSONArray("expect").length(); k++) {
                JSONObject x = c.getJSONArray("expect").getJSONObject(k);
                want.append(x.opt("entry") instanceof Boolean ? String.valueOf(x.opt("entry")) : "null").append(':');
                for (int h = 0; h < x.getJSONArray("changes").length(); h++) {
                    JSONArray y = x.getJSONArray("changes").getJSONArray(h);
                    want.append(us(y.getDouble(0))).append('-').append(us(y.getDouble(1))).append(y.opt(2)).append(' ');
                }
                want.append('|');
            }
            if (!got.toString().equals(want.toString())) bad.add(c.getString("name") + "\n   got  " + got + "\n   want " + want);
        }
        check(bad.isEmpty(), "shared cases: " + String.join("\n", bad));
        System.out.println("shared cases: " + all.length());
    }

    /** Uneven speech over several parts: spacing, state and limits hold for any of it. */
    static void random() throws Exception {
        for (int seed = 0; seed < 300; seed++) {
            Random r = new Random(seed);
            List<Clip> parts = new ArrayList<>();
            double total = 0;
            for (int i = 0, n = 1 + r.nextInt(5); i < n; i++) {
                Clip c = part(1 + r.nextInt(20));
                if (r.nextInt(5) == 0) c.photo = true;
                parts.add(c);
                total += c.durationUs / 1e6;
            }
            List<Cue> cues = new ArrayList<>();
            for (double t = r.nextDouble(); t < total - 1; t += r.nextDouble()) {
                int n = 1 + r.nextInt(6);
                double from = t;
                double[] w = new double[n];
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    w[i] = t;
                    int len = 2 + r.nextInt(8);
                    for (int k = 0; k < len; k++) s.append('a');
                    s.append(' ');
                    t += 0.12 + 0.075 * len + (r.nextInt(4) == 0 ? 0.5 : 0);
                }
                cues.add(cue(from, t, s.toString().trim(), w));
            }
            AutoZoom.Settings set = new AutoZoom.Settings();
            set.smooth = r.nextBoolean();
            set.spacing = AutoZoom.SPACINGS[r.nextInt(3)];
            List<AutoZoom.Plan> plan = AutoZoom.plan(parts, cues, set);
            double off = 0, last = 0;
            boolean closer = false;
            for (int i = 0; i < parts.size(); i++) {
                Clip c = parts.get(i);
                AutoZoom.Plan p = plan.get(i);
                if (c.photo) {
                    check(p.entry == null && p.changes.isEmpty(), "photos are left alone");
                    closer = false;
                    last = off + c.durationUs / 1e6;
                }
                boolean entry = p.entry != null && p.entry;   // no point at the start: the whole picture
                if (!c.photo && entry != closer) {
                    check(off - last >= set.spacing - 1e-6, "a change at a cut keeps the spacing");
                    closer = entry;
                    last = off;
                }
                for (AutoZoom.Change x : p.changes) {
                    check(x.closer != closer, "changes alternate");
                    check(x.start >= -1e-9 && x.end <= c.durationUs / 1e6 + 1e-9 && off + x.start - last >= set.spacing - 1e-6, "spacing, inside the part: seed " + seed + " part " + i + " off " + off + " last " + last + " " + x.start + ".." + x.end + " dur " + c.durationUs + " spacing " + set.spacing + " smooth " + set.smooth);
                    check(total - off - x.end >= 1.5 - 1e-6, "nothing changes at the very end");
                    closer = x.closer;
                    last = off + x.end;
                }
                ZoomKey[] k = AutoZoom.keys(p, c, set, at -> null);
                for (int j = 1; j < k.length; j++) check(k[j].us > k[j - 1].us, "points in order");
                c.zoomKeys = k;
                off += c.durationUs / 1e6;
            }
            List<AutoZoom.Plan> second = AutoZoom.plan(parts, cues, set);
            for (int i = 0; i < parts.size(); i++) check(AutoZoom.keys(second.get(i), parts.get(i), set, at -> null) == parts.get(i).zoomKeys, "the second run changes nothing");
        }
    }

    static void points() throws Exception {
        Clip c = part(12);
        List<Cue> cues = new ArrayList<>();
        for (double t : new double[]{0, 3, 6, 9}) cues.add(cue(t, t + 2, "aa bb", t, t + 0.3));
        AutoZoom.Settings s = new AutoZoom.Settings();
        s.strength = 1.3; s.spacing = 1.5;
        c.framing.faces = new FaceTrack(new long[]{us(23), us(24), us(29)}, new int[][]{{5000, 3000, 2000, 3000}, {5000, 3000, 2000, 3000}, {0, 0, 1000, 1000}});
        s.smooth = false;
        AutoZoom.Plan p = AutoZoom.plan(Arrays.asList(c), cues, s).get(0);
        check(AutoZoom.closerAt(p, c).equals(Arrays.asList(us(23), us(29))), "faces are needed only where it gets closer");
        ZoomKey[] k = AutoZoom.keys(p, c, s, at -> AutoZoom.face(c.framing.faces, c, at, 16 / 9.0));
        check(k.length == 4 && k[0].us == us(20) && !k[0].closer() && k[1].us == us(23) && k[1].closer() && k[3].closer() && k[1].travelUs == 0, "points " + Arrays.toString(k));
        check(Math.abs(k[1].cx - 0.6) < 1e-6 && Math.abs(k[1].cy - 0.45) < 1e-6, "around the face");
        check(Math.abs(k[3].cx - 0.5 / 1.3) < 1e-6 && Math.abs(k[3].cy - 0.5 / 1.3) < 1e-6, "a face in the corner: the window stays inside the picture");
        for (ZoomKey x : k) check(x.auto, "all of them are automatic");
        check(AutoZoom.face(c.framing.faces, c, us(26), 16 / 9.0) == null && AutoZoom.keys(p, c, s, at -> null)[1].window().matches(new ZoomWindow(1.3, 0.5, 0.45)), "no face: the default centre");
        // the face counts in the picture that is shown: inside the crop
        c.setCrop(0.5f, 0, 1, 1);
        double[] m = AutoZoom.face(c.framing.faces, c, us(23), 16 / 9.0);
        check(Math.abs(m[0] - 0.2) < 1e-3 && Math.abs(m[1] - 0.45) < 1e-3, "inside the crop " + Arrays.toString(m));
        c.setCrop(0, 0, 1, 1);
        // glides
        s.smooth = true;
        c.speed = 2;
        c.durationUs = us(12);
        k = AutoZoom.keys(AutoZoom.plan(Arrays.asList(c), cues, s).get(0), c, s, at -> null);
        check(k[1].us == us(26) && k[1].travelUs == us(0.8), "a glide of 0.4 s at 2x takes 0.8 s of the file");
        c.speed = 1;
        // by hand
        ZoomKey hand = new ZoomKey(us(21), 1.5, 0.3, 0.3, ZoomKey.WHOLE_WAY, false);
        c.zoomKeys = new ZoomKey[]{hand, new ZoomKey(us(25), 1.1, 0.5, 0.5, 0, true)};
        k = AutoZoom.keys(AutoZoom.plan(Arrays.asList(c), cues, s).get(0), c, s, at -> null);
        check(k[0] == hand, "a point set by hand stays");
        for (int i = 1; i < k.length; i++) check(k[i].auto && k[i].us != us(25), "old automatic points are replaced");
        c.photo = true;
        check(AutoZoom.keys(new AutoZoom.Plan(), c, s, at -> null) == c.zoomKeys, "photos keep theirs");
    }

    static void lines() {
        Clip a = part(5), b = part(5);
        a.cues.add(cue(1, 2, "aa bb", 1, 1.5));
        b.cues.add(cue(0, 4, "cc dd", 0.5, 3));
        AudioItem v = new AudioItem();
        v.subs = true;
        v.startUs = 0;
        v.durUs = us(3);
        v.cues.add(cue(1, 2, "ee", 1));
        List<Cue> all = AutoZoom.shown(Arrays.asList(a, b), Arrays.asList(v));
        check(all.size() == 2, "lines of a sound cover the lines of the video");
        List<Cue> second = AutoZoom.over(all, us(5), us(8));
        check(second.size() == 1 && second.get(0).startUs == 0 && second.get(0).endUs == us(3) && second.get(0).wordStartUs[1] == us(3) && b.cues.get(0).endUs == us(4), "cut to the chosen parts, with word times, on a copy");
        Clip was = a.duplicate();
        check(AutoZoom.untouched(a, was), "nobody touched it");
        a.cues.get(0).text = "zz bb";
        check(!AutoZoom.untouched(a, was), "a corrected line is a change");
    }

    public static void main(String[] a) throws Exception {
        shared();
        random();
        points();
        lines();
        System.out.println("AutoZoomTest ok: " + ok);
    }
}
