package com.example.autosubs;

import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** Freeze frame: where the still goes, which source moment it shows, and what it inherits. */
public class FreezeFrameTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static Clip video(float speed) {
        Clip c = new Clip();
        c.uri = Uri.parse("content://v/1");
        c.rawW = 1920; c.rawH = 1080; c.rot = 90;
        c.srcDurUs = 60_000_000;
        c.srcStartUs = 10_000_000;
        c.durationUs = 6_000_000;
        c.speed = speed;
        c.setCrop(0.1f, 0.2f, 0.8f, 0.9f);
        c.filter = 4; c.filterPct = 60; c.adj = new int[]{1, 2, 3, 4, 5}; c.mask.kind = Mask.ELLIPSE;
        c.trans = 2; c.transUs = 800_000;
        return c;
    }

    static List<Clip> run(Clip c, long at) {
        List<Clip> l = new ArrayList<>();
        l.add(video(1));
        l.add(c);
        int i = FreezeFrame.insert(l, c, at, FreezeFrame.still(Uri.parse("file:///p/s.jpg"), 1080, 1920, c));
        check(l.get(i).photo && l.get(i).durationUs == 2_000_000, "two second still at " + i);
        return l;
    }

    public static void main(String[] a) {
        Clip c = video(2f);
        check(FreezeFrame.sourceUs(c, 3_000_000) == 16_000_000, "playhead goes through the speed");
        check(FreezeFrame.sourceUs(c, 6_000_000) < 22_000_000, "the very end stays inside the part");
        check(FreezeFrame.sourceUs(video(0.25f), 4_000_000) == 11_000_000, "slow motion");

        List<Clip> l = run(c, 3_000_000);
        check(l.size() == 4 && l.get(1) == c && l.get(2).photo, "middle: before, still, after");
        check(c.durationUs == 3_000_000 && l.get(3).durationUs == 3_000_000 && l.get(3).srcStartUs == 16_000_000 && l.get(3).speed == 2f, "the video goes on from the same frame");
        Clip s = l.get(2);
        check(s.photoMotion == PhotoMotion.NONE && !s.photoFill && s.cropL == 0.1f && s.cropB == 0.9f && s.filter == 4 && s.filterPct == 60 && s.adj[4] == 5 && s.mask.kind == Mask.ELLIPSE && s.mask != c.mask, "same look");
        check(s.adj != c.adj && s.trans == 0 && c.trans == 2 && s.speed == 1f && !s.hasAudio, "own values, no transition");
        // the still lies exactly where the video frame was
        float[] p = new float[8];
        PhotoMotion.place(s, 1_000_000, 1080, 1920, p);
        float k = Math.min(1080f / c.effW(), 1920f / c.effH());
        check(Math.abs(p[6] - p[4] - c.effW() * k) < 1 && Math.abs(p[7] - p[5] - c.effH() * k) < 1, "same place as the video");

        c = video(1);
        l = run(c, 20_000);
        check(l.size() == 3 && l.get(1).photo && l.get(2) == c && c.durationUs == 6_000_000, "start: before the part, nothing is cut");
        check(l.get(1).trans == 2 && l.get(1).transUs == 800_000 && c.trans == 0, "the transition moves to the still");
        c = video(1);
        l = run(c, 5_980_000);
        check(l.size() == 3 && l.get(2).photo && c.durationUs == 6_000_000 && c.trans == 2, "end: after the part");
        check(FreezeFrame.insert(new ArrayList<>(), c, 0, s) == -1, "the part is gone");

        Project.clearAll();
        c = video(2f);
        Project.clips.add(c);
        Project.push();
        FreezeFrame.insert(Project.clips, c, 0, FreezeFrame.still(Uri.parse("file:///p/s.jpg"), 1080, 1920, c));
        check(Project.pop() && Project.clips.size() == 1 && c.trans == 2, "one undo step brings back the transition");
        check(Project.redo() && Project.clips.size() == 2 && c.trans == 0, "redo");
        Project.clearAll();
        System.out.println("FreezeFrameTest ok: " + ok);
    }
}
