package com.example.autosubs;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;

/** Preview playback of video, photo and mixed projects, on a fake MediaPlayer with real-like delays. */
public class PreviewPlaybackTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final long TICK = 33_000;
    static PlayerController pl;
    static int ended;

    static Clip video(String u, long src, long dur, float speed) {
        Clip c = new Clip();
        c.uri = Uri.parse("content://" + u);
        c.srcStartUs = src; c.durationUs = dur; c.speed = speed; c.srcDurUs = 60_000_000; c.hasAudio = true;
        return c;
    }

    static Clip photo(long dur) {
        Clip c = PhotoMotion.part(Uri.parse("file:///p/a.img"), "p", 400, 300);
        c.durationUs = dur;
        return c;
    }

    static void open(Clip... cs) {
        MediaPlayer.ALL.clear();
        MediaPlayer.opened = 0;
        Project.clearAll();
        for (Clip c : cs) Project.clips.add(c);
        ended = 0;
        pl = new PlayerController(new Context());
        pl.nano = () -> MediaPlayer.nowUs * 1000;
        pl.setListener(new PlayerController.Listener() {
            @Override public void onEnded() { ended++; }
            @Override public void onError(String m) { throw new AssertionError(m); }
        });
        pl.setSurface(new Surface());
        pl.reset();
        MediaPlayer.advance(400_000);
        MediaPlayer.advance(100_000);
        MediaPlayer.opened = 0;
    }

    static MediaPlayer mp() { return MediaPlayer.ALL.get(0); }

    static long tick() { MediaPlayer.advance(TICK); return pl.positionUs(); }

    /** Plays to the end. Returns how long the position stood still in total. */
    static long playThrough(boolean strict) {
        pl.play();
        long last = pl.positionUs(), stall = 0;
        for (int i = 0; ended == 0; i++) {
            check(i < 2000, "never ends, stuck at " + last);
            long p = tick();
            check(p >= last, "time never goes back: " + last + " -> " + p);
            if (p == last) stall += TICK;
            if (strict) check(p - last <= 2 * TICK + 31_000, "no jumps: " + last + " -> " + p);
            Clip c = at(p);
            if (c != null && c.photo) check(!mpPlaying(), "the video player is silent under a photo at " + p);
            if (pl.videoReady() && ended == 0) check(!at(pl.positionUs()).photo, "a video is on screen");
            last = p;
        }
        check(last == Project.total() && !pl.isPlaying(), "stops at the end");
        return stall;
    }

    static boolean mpPlaying() { return !MediaPlayer.ALL.isEmpty() && mp().playing; }

    static Clip at(long t) {
        for (Clip c : Project.clips) { if (t < c.durationUs) return c; t -= c.durationUs; }
        return null;
    }

    static Clip curved(String u, long src, long span, float[] v) {
        Clip c = video(u, src, span, 1);
        c.changeCurve(v);
        return c;
    }

    /** The picture follows the curve and the clock: within 40 ms of real time all the way. */
    static void curves() {
        for (float[] v : SpeedCurve.PRESETS) for (long at : new long[]{0, 1_500_000}) {
            open(curved("a", 5_000_000, 20_000_000, v));
            pl.seekGlobal(at);
            for (int i = 0; i < 5; i++) tick();
            check(Math.abs(pl.positionUs() - at) < 2_000, "paused at " + at + ": " + pl.positionUs());
            pl.play();
            long t0 = MediaPlayer.nowUs, worst = 0, last = pl.positionUs();
            while (ended == 0) {
                long p = tick();
                if (ended > 0) break;
                check(p > last && p - last < 2 * TICK, "smooth: " + (p - last));
                worst = Math.max(worst, Math.abs(p - at - (MediaPlayer.nowUs - t0)));
                Clip c = Project.clips.get(0);
                check(Math.abs(mp().getCurrentPosition() * 1000L - c.map().source(p)) < 3_000, "the frame of this moment");
                last = p;
            }
            check(worst <= 40_000, "in step with the clock, worst " + worst);
            check(mp().speedChanges < 13 * (MediaPlayer.nowUs - t0) / 1_000_000, "the player is not flooded with speeds: " + mp().speedChanges);
        }
        // positions with an error of up to 15 ms: the picture itself (not what the player says) stays in step
        for (float[] v : SpeedCurve.PRESETS) {
            open(curved("a", 5_000_000, 20_000_000, v));
            MediaPlayer.jitterUs = 15_000;
            pl.play();
            long t0 = MediaPlayer.nowUs, worst = 0;
            while (true) {
                tick();
                if (ended > 0) break;
                MediaPlayer.jitterUs = 0;
                long real = Project.clips.get(0).map().local(mp().getCurrentPosition() * 1000L);
                MediaPlayer.jitterUs = 15_000;
                worst = Math.max(worst, Math.abs(real - (MediaPlayer.nowUs - t0)));
            }
            MediaPlayer.jitterUs = 0;
            check(worst <= 40_000, "a trembling position does not throw it off: " + worst);
        }
        // a split curve plays on without a stop
        open(curved("a", 5_000_000, 12_000_000, SpeedCurve.PRESETS[0]));
        Project.clips.add(Project.clips.get(0).splitAt(3_000_000));
        pl.reset();
        MediaPlayer.advance(400_000);
        MediaPlayer.advance(100_000);
        int o = MediaPlayer.opened, s = mp().seeks;
        check(playThrough(true) == 0 && MediaPlayer.opened == o && mp().seeks == s, "no seek at the join");
        // curve, photo, constant speed
        open(curved("a", 5_000_000, 4_000_000, SpeedCurve.PRESETS[4]), photo(1_000_000), video("a", 9_000_000, 1_000_000, 2));
        check(playThrough(true) <= 3 * TICK && mp().speed == 2f, "next to other parts");
        // the decoder hangs for half a second: goes on from where the picture is, does not race after the clock
        open(curved("a", 5_000_000, 20_000_000, SpeedCurve.PRESETS[1]));
        pl.play();
        for (int i = 0; i < 30; i++) tick();
        mp().pause();
        for (int i = 0; i < 15; i++) MediaPlayer.advance(TICK);
        mp().start();
        for (int i = 0; i < 60; i++) { tick(); check(mp().speed < 1.2f, "no racing: " + mp().speed); }
    }

    /** 8x and 10x: the clock leads, frames are fetched by seeking. */
    static void skipping() {
        for (float v : new float[]{8, 10}) {
            open(video("a", 0, 3_000_000, v));
            check(!mpPlaying() && pl.skipping(), "marked as skipping");
            int s0 = mp().seeks;
            long t0 = MediaPlayer.nowUs;
            check(playThrough(true) == 0, "time runs evenly");
            check(Math.abs(MediaPlayer.nowUs - t0 - 3_000_000) <= 2 * TICK, "real time: " + (MediaPlayer.nowUs - t0));
            check(mp().seeks - s0 > 15 && !mpPlaying(), "frames all the way: " + (mp().seeks - s0));
        }
        // between ordinary parts of the same file: not opened again
        open(video("a", 0, 1_000_000, 1), video("a", 1_000_000, 1_000_000, 8), video("a", 9_000_000, 1_000_000, 1), photo(1_000_000), video("a", 10_000_000, 1_000_000, 10));
        check(!pl.skipping(), "an ordinary part");
        playThrough(false);
        check(MediaPlayer.opened == 0, "one file, opened once: " + MediaPlayer.opened);
        // pause, jump, go on
        open(video("a", 0, 4_000_000, 8));
        pl.seekGlobal(1_000_000);
        for (int i = 0; i < 5; i++) check(tick() == 1_000_000 && pl.positionUs() == 1_000_000, "stands on pause");
        check(mp().getCurrentPosition() == 8000 && pl.videoReady(), "on the right frame");
        pl.play();
        for (int i = 0; i < 30; i++) tick();
        long p = pl.positionUs();
        check(p > 1_850_000 && p < 2_100_000, "runs from there: " + p);
        pl.pause();
        p = pl.positionUs();
        for (int i = 0; i < 5; i++) check(tick() == p, "and stops");
        pl.play();
        tick();
        pl.seekGlobal(3_000_000);
        for (int i = 0; i < 10; i++) tick();
        check(pl.positionUs() > 3_100_000 && pl.positionUs() < 3_400_000, "jump on the move: " + pl.positionUs());
    }

    static void pitch() {
        for (boolean keep : new boolean[]{true, false}) {
            open(video("a", 0, 1_000_000, 2), curved("a", 5_000_000, 4_000_000, SpeedCurve.PRESETS[5]));
            Project.keepPitch = keep;
            pl.play();
            for (int i = 0; i < 10; i++) tick();
            check(mp().speed == 2f && mp().pitch == (keep ? 1f : 2f), "pitch of a constant speed, keep " + keep);
            for (int i = 0; i < 90; i++) tick();
            check(mp().pitch == (keep ? 1f : mp().speed), "pitch on a curve");
        }
    }

    /** A decoder that cannot keep up at 4x: the picture stands, so frames are fetched one by one, like at 8x. */
    static void frozen() {
        Clip c = video("a", 0, 6_000_000, 4);
        open(c);
        pl.play();
        for (int i = 0; i < 60; i++) { pl.clock.seenNs = MediaPlayer.nowUs * 1000; tick(); }
        check(!c.tooFast && !pl.skipping(), "frames come: ordinary playback");
        long p0 = pl.positionUs(), t0 = MediaPlayer.nowUs;
        for (int i = 0; i < 60; i++) tick();        // two seconds without a frame
        check(c.tooFast && pl.skipping() && !mpPlaying() && pl.isPlaying(), "noticed");
        int s0 = mp().seeks;
        for (int i = 0; i < 30; i++) tick();
        check(mp().seeks - s0 > 5, "frames are fetched");
        check(Math.abs(pl.positionUs() - p0 - (MediaPlayer.nowUs - t0)) < 200_000, "the line goes on: " + (pl.positionUs() - p0) + " of " + (MediaPlayer.nowUs - t0));
        c.changeSpeed(2);
        check(!c.tooFast, "another speed is tried again");
        // a picture that does not change at normal speed is not a slow decoder
        c = video("a", 0, 6_000_000, 1);
        open(c);
        pl.clock.seenNs = 1;
        pl.play();
        for (int i = 0; i < 90; i++) tick();
        check(!c.tooFast, "normal speed is left alone");
        // standing on pause for long, then playing
        c = video("a", 0, 6_000_000, 4);
        open(c);
        pl.clock.seenNs = 1;
        for (int i = 0; i < 90; i++) tick();
        pl.play();
        for (int i = 0; i < 20; i++) tick();
        check(!c.tooFast, "a pause does not count");
        pl.clock.seenNs = 0;
    }

    /** The time of the frame on the screen, by which the moving frame is placed: against the fake player's own clock. */
    static void frameTime() {
        Clip c = video("a", 2_000_000, 0, 1);
        c.durationUs = 6_000_000;
        c.changeCurve(SpeedCurve.PRESETS[1]);
        open(video("a", 0, 2_000_000, 2f), c);
        pl.seekGlobal(1_000_000);
        for (int i = 0; i < 5; i++) tick();
        check(pl.clock.at(0, MediaPlayer.nowUs * 1000) == 2_000_000, "paused: the place that was asked for");
        pl.play();
        long worst = 0;
        for (int i = 0; i < 150 && ended == 0; i++) {
            tick();
            if (i < 3 || !mp().playing) continue;
            MediaPlayer.advance(11_000);          // a frame between two ticks of the screen
            long real = mp().getCurrentPosition() * 1000L, got = pl.clock.at(MediaPlayer.nowUs * 1000, MediaPlayer.nowUs * 1000);
            worst = Math.max(worst, Math.abs(real - got));
        }
        check(worst <= 2_000, "frame time is off by " + worst + " us");
        pl.pause();
        long at = pl.clock.at(0, 0);
        check(Math.abs(at - mp().getCurrentPosition() * 1000L) <= 2_000, "and stays on the paused frame");
    }

    /** A pause was cut out: the same file is rewound while it plays, not opened again and not stopped. */
    static void jump() {
        open(video("a", 0, 1_000_000, 1), video("a", 3_000_000, 1_000_000, 1), video("a", 6_000_000, 1_000_000, 2));
        long stall = playThrough(true);
        check(MediaPlayer.opened == 0, "the file is not opened again: " + MediaPlayer.opened);
        check(stall <= 6 * TICK, "two cuts cost little: " + stall);
        check(mp().speed == 2f, "the speed of the last part is set");
    }

    /** The file is open, but the window stays empty (Android 14 now and then): the frame is asked for again. */
    static void emptyWindow() {
        open(video("a", 0, 3_000_000, 1));
        check(!pl.wakeFrame(), "half a second first");
        MediaPlayer.advance(500_000);
        check(pl.wakeFrame(), "nothing came: ask");
        check(!pl.wakeFrame(), "one at a time");
        MediaPlayer.advance(600_000);
        pl.clock.seenNs = MediaPlayer.nowUs * 1000;
        check(!pl.wakeFrame(), "a frame came");
        open(video("a", 0, 3_000_000, 1));
        int n = 0;
        for (int k = 0; k < 40; k++) { MediaPlayer.advance(300_000); if (pl.wakeFrame()) n++; }
        check(n == 8, "gives up after a while: " + n);
        pl.play();
        check(!pl.wakeFrame(), "not while playing");
    }

    public static void main(String[] a) {
        emptyWindow();
        jump();
        // only photos: no video player at all, exact length
        open(photo(2_000_000), photo(500_000), photo(1_000_000));
        long t0 = MediaPlayer.nowUs;
        check(playThrough(true) == 0, "photos never wait");
        check(MediaPlayer.ALL.isEmpty(), "nothing opened for photos");
        check(Math.abs(MediaPlayer.nowUs - t0 - 3_500_000) <= TICK, "photos keep real time, so music stays in step");
        pl.play();
        check(tick() < 100_000, "plays again from the start");

        // video, photo, another video: the second one opens while the photo is shown
        open(video("a", 5_000_000, 2_000_000, 1), photo(2_000_000), video("b", 1_000_000, 2_000_000, 1));
        check(playThrough(true) <= 2 * TICK, "no pause at either join");
        check(MediaPlayer.opened == 1, "the second video opened once");

        // the same file on both sides (freeze frame): sought, not reopened
        open(video("a", 5_000_000, 2_000_000, 1), photo(2_000_000), video("a", 7_000_000, 2_000_000, 1));
        check(playThrough(true) <= 2 * TICK, "freeze frame without pauses");
        check(MediaPlayer.opened == 0, "the file is not opened again");

        // a photo shorter than the opening: waits for the video instead of skipping it
        open(video("a", 0, 1_000_000, 1), photo(200_000), video("b", 0, 1_000_000, 1));
        check(playThrough(false) <= 300_000, "a short wait only");

        // speed around a photo
        open(video("a", 0, 1_000_000, 2), photo(1_000_000), video("a", 2_000_000, 1_000_000, 1), photo(500_000), video("a", 3_000_000, 1_000_000, 0.5f));
        playThrough(true);
        check(mp().speed == 0.5f, "every part has its own speed");

        // pause and scrubbing
        open(video("a", 5_000_000, 2_000_000, 1), photo(3_000_000), video("b", 1_000_000, 2_000_000, 1));
        check(pl.videoReady(), "video on screen");
        pl.seekGlobal(3_000_000);
        for (int i = 0; i < 20; i++) check(tick() == 3_000_000 && !mpPlaying(), "a photo stands still on pause");
        check(!pl.videoReady() && mp().uri.equals("content://b") && mp().getCurrentPosition() == 1000, "the next video waits on its first frame");
        pl.play();
        for (int i = 0; i < 10; i++) tick();
        pl.pause();
        long p = pl.positionUs();
        check(Math.abs(p - 3_330_000) <= 1, "paused inside the photo: " + p);
        for (int i = 0; i < 10; i++) check(tick() == p, "and stays there");
        pl.seekGlobal(6_000_000);
        check(!pl.videoReady(), "not before the seek is done");
        for (int i = 0; i < 5; i++) tick();
        check(pl.videoReady() && pl.positionUs() == 6_000_000 && !mpPlaying(), "video found, still paused");
        pl.seekGlobal(4_000_000);             // back to the photo: the video returns to its first frame
        for (int i = 0; i < 5; i++) tick();
        check(mp().getCurrentPosition() == 1000, "rewound for the join");
        pl.play();
        for (int i = 0; i < 35; i++) tick();
        check(mpPlaying() && pl.positionUs() > 5_000_000, "goes on into the video");
        pl.seekGlobal(2_500_000);             // while playing
        check(!mpPlaying(), "a jump to a photo stops the video");
        tick();
        check(pl.positionUs() > 2_500_000 && pl.positionUs() < 2_600_000, "and the photo runs");
        pl.seekGlobal(500_000);
        for (int i = 0; i < 20; i++) tick();
        check(mp().uri.equals("content://a") && mpPlaying() && pl.positionUs() < 1_200_000, "back to the first video");
        curves();
        frameTime();
        frozen();
        skipping();
        pitch();
        Project.clearAll();
        System.out.println("PreviewPlaybackTest ok: " + ok);
    }
}
