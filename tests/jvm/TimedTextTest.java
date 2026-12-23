package com.example.autosubs;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Separate subtitle track: the same text at the same time as the burned-in subtitles. */
public class TimedTextTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Clip part(long dur) { Clip c = new Clip(); c.durationUs = dur; return c; }

    /** What VideoExporter.drawSubtitle shows at this moment. */
    static String burned(List<Clip> clips, List<AudioItem> audios, long t) {
        AudioItem ov = Project.subOverride(audios, t);
        if (ov != null) { Cue q = Project.findCue(ov.cues, t - ov.startUs); return q == null ? "" : q.text; }
        long o = 0;
        for (Clip c : clips) {
            if (t < o + c.durationUs) { Cue q = Project.findCue(c.cues, t - o); return q == null ? "" : q.text; }
            o += c.durationUs;
        }
        return "";
    }

    static String at(List<Cue> lines, long t) {
        String s = "";
        for (Cue q : lines) if (t >= q.startUs && t < q.endUs) { check(s.isEmpty(), "lines never overlap"); s = q.text; }
        return s;
    }

    static byte[] atom(String name, byte[]... in) {
        int n = 8;
        for (byte[] b : in) n += b.length;
        java.nio.ByteBuffer o = java.nio.ByteBuffer.allocate(n).putInt(n).put(name.getBytes(StandardCharsets.ISO_8859_1));
        for (byte[] b : in) o.put(b);
        return o.array();
    }

    static byte[] trak(String kind) {
        return atom("trak", atom("tkhd", new byte[]{0, 0, 0, 3, 1, 2}), atom("mdia", atom("mdhd", new byte[4]),
                atom("hdlr", new byte[8], kind.getBytes(StandardCharsets.ISO_8859_1))));
    }

    public static void main(String[] args) throws Exception {
        List<Clip> clips = new ArrayList<>();
        List<AudioItem> audios = new ArrayList<>();
        Clip a = part(5_000_000), photo = part(2_000_000), b = part(5_000_000);
        photo.photo = true;
        a.cues.add(new Cue(0, 1_000_000, "one"));
        a.cues.add(new Cue(1_000_000, 3_000_000, "two"));
        a.cues.add(new Cue(4_500_000, 6_000_000, "cut by the part's end"));
        b.cues.add(new Cue(500_000, 4_800_000, "three"));
        clips.add(a); clips.add(photo); clips.add(b);
        AudioItem v = new AudioItem();
        v.subs = true;
        v.startUs = 8_000_000; v.durUs = 2_000_000;
        v.cues.add(new Cue(500_000, 1_000_000, "voice"));
        audios.add(v);
        AudioItem off = new AudioItem();   // has text but its subtitles are switched off
        off.durUs = 12_000_000;
        off.cues.add(new Cue(0, 9_000_000, "hidden"));
        audios.add(off);

        List<Cue> l = TimedText.lines(clips, audios);
        for (long t = 500; t < 12_000_000; t += 1_000 * 7) check(at(l, t).equals(burned(clips, audios, t)), "same as burned in at " + t);
        check(l.get(2).endUs == 5_000_000 && at(l, 6_000_000).isEmpty(), "nothing over the photo");
        check(at(l, 8_200_000).isEmpty() && at(l, 8_600_000).equals("voice") && at(l, 10_500_000).equals("three"), "a track hides the video's subtitles");

        // a trimmed, faster part keeps its subtitles in step
        b.changeSpeed(2f);
        l = TimedText.lines(clips, audios);
        for (long t = 500; t < Project.total() + 9_500_000; t += 1_000 * 13) check(at(l, t).equals(burned(clips, audios, t)), "after a speed change " + t);
        check(TimedText.lines(new ArrayList<>(), audios).isEmpty(), "no parts");

        List<Cue> odd = new ArrayList<>();
        Clip o = part(3_600_000_000L * 2);
        o.cues.add(new Cue(3_661_001_000L, 3_662_000_000L, " a < b & c > d \n\n {x} \\N "));
        List<Clip> oc = new ArrayList<>();
        oc.add(o);
        odd = TimedText.lines(oc, new ArrayList<>());
        check(TimedText.vtt(odd).equals("WEBVTT\n\n01:01:01.001 --> 01:01:02.000\na &lt; b &amp; c &gt; d\n｛x｝ ＼N\n\n"), "escaped: " + TimedText.vtt(odd));

        check(TimedText.burns(1) && TimedText.burns(3) && !TimedText.burns(0) && !TimedText.burns(2), "burned modes");
        check(!TimedText.tracks(1) && TimedText.tracks(3) && !TimedText.tracks(0) && TimedText.tracks(2), "track modes");

        File f = File.createTempFile("track", ".mp4");
        byte[] file = java.nio.ByteBuffer.allocate(1000).put(atom("ftyp", new byte[4])).put(atom("mdat", new byte[20]))
                .put(atom("moov", atom("mvhd", new byte[4]), trak("vide"), trak("soun"), trak("sbtl"))).array();
        int len = 12 + 28 + 8 + 12 + 3 * trak("vide").length;
        java.nio.file.Files.write(f.toPath(), java.util.Arrays.copyOf(file, len));
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { check(TimedText.switchOff(r) == 1, "one text track"); }
        byte[] now = java.nio.file.Files.readAllBytes(f.toPath());
        int diff = 0, where = 0;
        for (int i = 0; i < len; i++) if (now[i] != file[i]) { diff++; where = i; }
        check(now.length == len && diff == 1 && file[where] == 3 && now[where] == 2 && where > len - trak("sbtl").length, "only the text track is switched off");
        f.delete();
        System.out.println("TimedTextTest ok: " + ok);
    }
}
