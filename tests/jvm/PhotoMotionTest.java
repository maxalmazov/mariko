package com.example.autosubs;

import android.net.Uri;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Photo parts: motion, fit, split, trim, preview clock, EXIF turns and file clean-up. */
public class PhotoMotionTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static void near(double a, double b, double e, String m) { check(Math.abs(a - b) <= e, m + ": " + a + " / " + b); }

    static Clip photo(int w, int h) { return PhotoMotion.part(Uri.parse("file:///p/a.img"), "p", w, h); }

    static float[] state(Clip c, long t) { float[] s = new float[2]; PhotoMotion.state(c, t, s); return s; }

    static float[] place(Clip c, long t, int W, int H) { float[] p = new float[8]; PhotoMotion.place(c, t, W, H, p); return p; }

    public static void main(String[] a) {
        motion();
        split();
        trim();
        fit();
        decode();
        clock();
        exif();
        files();
        System.out.println("PhotoMotionTest ok: " + ok);
    }

    static void motion() {
        Clip c = photo(4000, 3000);
        check(c.durationUs == 4_000_000 && c.photoFill && c.photoMotion == PhotoMotion.ZOOM_IN && !c.hasAudio, "defaults");
        near(state(c, 0)[0], 1, 1e-6, "zoom in starts at 1");
        near(state(c, 4_000_000)[0], 1.25, 1e-6, "zoom in ends at 1.25");
        c.photoMotion = PhotoMotion.ZOOM_OUT;
        near(state(c, 0)[0], 1.25, 1e-6, "zoom out start");
        near(state(c, 4_000_000)[0], 1, 1e-6, "zoom out end");
        c.photoMotion = PhotoMotion.PAN;
        near(state(c, 0)[1], 0.4, 1e-6, "pan start");
        near(state(c, 4_000_000)[1], 0.6, 1e-6, "pan end");
        near(state(c, 1_000_000)[0], 1.15, 1e-6, "pan zoom");
        c.photoMotion = PhotoMotion.NONE;
        near(state(c, 2_000_000)[0], 1, 0, "no motion");
        c.photoMotion = PhotoMotion.ZOOM_IN;
        PhotoMotion.setLength(c, 1_500_000);
        near(state(c, 1_500_000)[0], 1.25, 1e-6, "own length: motion is over");
        near(state(c, 4_000_000)[0], 1.25, 1e-6, "then it holds");
        PhotoMotion.setLength(c, 4_000_000);
        check(c.motionUs == 0, "full length means the whole part");
        c.changeSpeed(2f);
        check(c.speed == 1f && c.durationUs == 4_000_000, "a photo has no speed");
    }

    static void split() {
        for (int m = 0; m < 4; m++) for (long own : new long[]{0, 2_500_000}) {
            Clip whole = photo(4000, 3000), head = photo(4000, 3000);
            whole.photoMotion = head.photoMotion = m;
            whole.motionUs = head.motionUs = own;
            Clip tail = head.splitAt(1_300_000), last = tail.splitAt(900_000);   // twice
            check(head.durationUs + tail.durationUs + last.durationUs == 4_000_000 && tail.photo && last.photo, "lengths");
            for (long t = 0; t < 4_000_000; t += 100_000) {
                Clip p = t < 1_300_000 ? head : t < 2_200_000 ? tail : last;
                long l = t < 1_300_000 ? t : t < 2_200_000 ? t - 1_300_000 : t - 2_200_000;
                float[] x = place(whole, t, 1080, 1920), y = place(p, l, 1080, 1920);
                for (int i = 0; i < 8; i++) near(x[i], y[i], 1e-4, "motion " + m + " continues at " + t);
            }
        }
        Clip c = photo(100, 100);
        c.motionOffUs = 5;
        c.motionUs = 7;
        c.photoFill = false;
        Clip d = c.duplicate();
        check(d.photo && !d.photoFill && d.motionUs == 7 && d.motionOffUs == 5 && d.photoMotion == c.photoMotion, "copy keeps everything");
    }

    static void trim() {
        Clip c = photo(4000, 3000);
        check(TimelineSnap.trimClipStart(c, -90_000_000) == -26_000_000, "left edge: up to 30 s");
        check(TimelineSnap.trimClipStart(c, 90_000_000) == 3_500_000, "left edge: at least 0.5 s");
        check(TimelineSnap.trimClipEnd(c, 90_000_000) == 30_000_000 && TimelineSnap.trimClipEnd(c, 1) == 500_000, "right edge");
        long d = TimelineSnap.trimClipStart(c, -2_000_000);
        c.trimTo(c.srcStartUs + d, c.durationUs - d);
        check(c.durationUs == 6_000_000 && c.motionUs == 0, "longer to the left");
        near(state(c, 6_000_000)[0], 1.25, 1e-6, "motion for the whole part follows the length");
        PhotoMotion.setLength(c, 3_000_000);
        float before = state(c, 2_000_000)[0];
        c.trimTo(c.srcStartUs + 1_000_000, 5_000_000);
        near(state(c, 1_000_000)[0], before, 1e-6, "own length: motion stays on its moment");
        c.trimTo(c.srcStartUs - 1_000_000, 6_000_000);
        check(c.motionOffUs == 0, "and comes back");
    }

    static void fit() {
        Clip c = photo(4000, 3000);
        c.photoMotion = PhotoMotion.NONE;
        float[] p = place(c, 0, 1080, 1920);
        check(p[4] == 0 && p[5] == 0 && p[6] == 1080 && p[7] == 1920, "fill covers the frame");
        near(p[2] - p[0], 1080.0 * 3000 / 1920 / 4000, 1e-5, "fill crops the sides");
        near(p[0] + p[2], 1, 1e-5, "around the middle");
        c.photoFill = false;
        p = place(c, 0, 1080, 1920);
        near(p[0], 0, 1e-6, "whole photo left"); near(p[3], 1, 1e-6, "whole photo bottom");
        near(p[7] - p[5], 810, 1e-2, "whole photo height"); near(p[5], 555, 1e-2, "centred");
        c.setCrop(0.25f, 0.1f, 0.75f, 0.6f);   // 2000x1500 of it, still 4:3
        p = place(c, 0, 1080, 1920);
        near(p[0], 0.25, 1e-6, "crop left"); near(p[3], 0.6, 1e-6, "crop bottom"); near(p[7] - p[5], 810, 1e-2, "crop height");
        // nothing ever leaves the photo or the frame, and pixels stay square
        for (int m = 0; m < 4; m++) for (int f = 0; f < 2; f++) for (int[] s : new int[][]{{1080, 1920}, {3840, 2160}, {1080, 1080}}) for (long t = 0; t <= 4_000_000; t += 250_000) {
            c.photoMotion = m;
            c.photoFill = f == 0;
            p = place(c, t, s[0], s[1]);
            check(p[0] >= 0.25 - 1e-6 && p[2] <= 0.75 + 1e-6 && p[1] >= 0.1 - 1e-6 && p[3] <= 0.6 + 1e-6, "inside the crop");
            check(p[4] >= 0 && p[5] >= 0 && p[6] <= s[0] && p[7] <= s[1], "inside the frame");
            near((p[2] - p[0]) * 4000 / (p[6] - p[4]), (p[3] - p[1]) * 3000 / (p[7] - p[5]), 1e-3, "square pixels");
        }
    }

    static void decode() {
        Clip c = photo(8000, 6000);
        c.photoFill = false;
        near(PhotoMotion.decodeSide(c, 3840, 2160), 3600, 1, "2160 lines of 6000, times 1.25");
        c.photoMotion = PhotoMotion.NONE;
        near(PhotoMotion.decodeSide(c, 3840, 2160), 2880, 1, "no zoom, fewer pixels");
        c.setCrop(0.4f, 0.4f, 0.6f, 0.6f);
        check(PhotoMotion.decodeSide(c, 3840, 2160) == 8000, "a tight crop needs the full photo, never more");
        check(PhotoMotion.frameUs(30, 30) == 1_000_000 && PhotoMotion.frameUs(1, 24) == 41_666, "frame times");
    }

    static void clock() {
        StillClock k = new StillClock();
        k.set(500_000, 0);
        check(k.at(9_000_000_000L) == 500_000, "stands still");
        k.run(1_000_000_000L);
        check(k.at(1_250_000_000L) == 750_000, "runs");
        k.run(1_200_000_000L);
        check(k.at(1_250_000_000L) == 750_000, "a second start changes nothing");
        k.stop(2_000_000_000L);
        check(k.at(5_000_000_000L) == 1_500_000, "paused");
        k.run(6_000_000_000L);
        k.set(0, 6_500_000_000L);
        check(k.at(6_600_000_000L) == 100_000, "a jump while running");
    }

    /** Where the top left and bottom right corners of a stored 40x30 picture must be shown. */
    static void exif() {
        int[][] want = {{0, 0, 40, 30}, {40, 0, 0, 30}, {40, 30, 0, 0}, {0, 30, 40, 0}, {0, 0, 30, 40}, {30, 0, 0, 40}, {30, 40, 0, 0}, {0, 40, 30, 0}};
        for (int o = 1; o <= 8; o++) {
            float[] m = ExifTurn.matrix(o, 40, 30);
            int[] w = want[o - 1];
            check(m[2] == w[0] && m[5] == w[1], "turn " + o + " first corner");
            check(m[0] * 40 + m[1] * 30 + m[2] == w[2] && m[3] * 40 + m[4] * 30 + m[5] == w[3], "turn " + o + " last corner");
            check(ExifTurn.swaps(o) == (o >= 5), "turn " + o + " size");
        }
        check(ExifTurn.matrix(0, 4, 3)[0] == 1 && !ExifTurn.swaps(0), "no tag");
    }

    static void files() {
        Set<String> live = new HashSet<>(Arrays.asList("open.img"));
        List<String> all = Arrays.asList("open.img", "draft.img", "old.img");
        check(PhotoFiles.unused(all, Arrays.asList("{\"uri\":\"file:\\/\\/x\\/draft.img\"}"), live).equals(Arrays.asList("old.img")), "only the unused one");
        check(PhotoFiles.unused(all, Arrays.asList("{}", null), live).isEmpty(), "an unreadable draft stops the clean-up");
        // the open project and every history step keep their files
        Project.clearAll();
        Clip c = photo(10, 10);
        Project.clips.add(c);
        Project.push();
        Project.clips.clear();
        check(Project.photoFiles().equals(new HashSet<>(Arrays.asList("a.img"))), "undo keeps the file");
        Project.pop();
        Project.push();
        Clip d = PhotoMotion.part(Uri.parse("file:///p/b.img"), "p", 1, 1);
        Project.clips.add(d);
        Project.pop();
        check(Project.photoFiles().equals(new HashSet<>(Arrays.asList("a.img", "b.img"))), "redo keeps the file");
        Project.clearAll();
        check(Project.photoFiles().isEmpty(), "nothing after clearing");
    }
}
