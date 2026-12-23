package com.example.autosubs;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;

/** Processed sound in preview against the picture, on a fake MediaPlayer and a fake sound output with its own latency and clock. */
public class PreviewSoundTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Output that starts late and runs a little fast or slow, as real ones do. */
    static final class Out implements LanePlayer.Sink {
        static final List<Out> ALL = new ArrayList<>();
        static double skew = 1;
        static long latency = 60_000;
        int cap = 4500;   // not a whole number of blocks
        static boolean dead;
        long written, startAt = -1;
        final short[] last = new short[LanePlayer.BLOCK * 2];
        Out() { ALL.add(this); }
        /** Android starts a track only when its buffer is full. */
        @Override public void play() { if (dead) return; check(written == cap, "the buffer is full at the start"); startAt = MediaPlayer.nowUs + latency; }
        @Override public void stop() { written = 0; startAt = -1; }
        @Override public int free() { return (int) (cap - (written - played())); }
        @Override public void write(short[] p, int n) { written += n; System.arraycopy(p, 0, last, 0, n * 2); }
        @Override public long played() { return startAt < 0 || MediaPlayer.nowUs < startAt ? 0 : Math.min(written, (long) ((MediaPlayer.nowUs - startAt) * 0.0441 * skew)); }
        @Override public void close() { }
        boolean on() { return startAt >= 0; }
    }

    static PlayerController pl;
    static PreviewSound snd;
    static SoundStore store;
    static int ended;

    static Clip video(String u, long src, long dur, float speed) { Clip c = PreviewPlaybackTest.video(u, src, dur, speed); c.fx = 1; c.srcDurUs = 90_000_000; return c; }

    static void open(List<AudioItem> tracks, Clip... cs) throws Exception {
        MediaPlayer.ALL.clear();
        Out.ALL.clear();
        Project.clearAll();
        for (Clip c : cs) Project.clips.add(c);
        Project.audios.addAll(tracks);
        ended = 0;
        snd = new PreviewSound(Out::new);
        snd.threaded = false;
        pl = new PlayerController(new Context(), snd);
        pl.nano = () -> MediaPlayer.nowUs * 1000;
        pl.setListener(new PlayerController.Listener() {
            @Override public void onEnded() { ended++; }
            @Override public void onError(String m) { throw new AssertionError(m); }
        });
        pl.setSurface(new Surface());
        pl.reset();
        pl.refreshAudio();
        pl.setSounds(store.prepare(Project.clips, Project.audios, SoundStore.Need.PROCESSED, new Cancel(), null));
        for (int i = 0; i < 5; i++) MediaPlayer.advance(100_000);
    }

    /** One screen refresh; the sound thread runs every 8 ms in between. */
    static long tick() {
        for (int i = 0; i < 4; i++) { MediaPlayer.advance(8_250); snd.pump(); }
        return pl.positionUs();
    }

    static LanePlayer lane(String f) throws Exception {
        java.lang.reflect.Field x = PreviewSound.class.getDeclaredField(f);
        x.setAccessible(true);
        return (LanePlayer) x.get(snd);
    }

    static MediaPlayer mp() { return MediaPlayer.ALL.get(0); }

    /** Plays to the end; returns the share of time when sound and picture are more than 40 ms apart while both run. */
    static double drift(int ticks) throws Exception {
        LanePlayer v = lane("video");
        int far = 0, n = 0;
        long worstLate = 0;
        for (int i = 0; ended == 0 && i < ticks; i++) {
            long p = tick();
            if (ended > 0 || !v.running() || Out.ALL.get(0).played() == 0) continue;
            n++;
            if (Math.abs(v.heardUs() - p) > 40_000) far++;
        }
        check(n > 0, "sound was running");
        return far / (double) n;
    }

    public static void main(String[] a) throws Exception {
        store = new SoundStore(java.nio.file.Files.createTempDirectory("pv").toFile(), 1L << 30, SoundStoreTest::decode);

        // one long part: late start, wrong clock both ways
        for (double k : new double[]{1, 1.002, 0.998}) for (long lat : new long[]{0, 60_000, 180_000}) {
            Out.skew = k;
            Out.latency = lat;
            open(new ArrayList<>(), video("a", 5_000_000, 40_000_000, 1));
            pl.play();
            double early = drift(20), rest = drift(5000);
            check(rest == 0, "in step for the whole part, clock " + k + ", latency " + lat + ": " + rest);
            check(early <= 0.9, "settles at once");
            check(!Out.ALL.get(0).on() && !lane("video").running(), "silent after the end");
        }
        Out.skew = 1.001;
        Out.latency = 60_000;

        // no processing: today's path, no output is even opened
        Clip plain = video("a", 0, 3_000_000, 1);
        plain.fx = 0;
        open(new ArrayList<>(), plain);
        pl.play();
        for (int i = 0; i < 20; i++) tick();
        check(Out.ALL.isEmpty() && mp().playing && mp().volume == 1f, "untouched without processing");
        pl.pause();

        // 30 pieces of one recording, a photo between videos, different speeds
        List<Clip> cs = new ArrayList<>();
        for (int i = 0; i < 30; i++) cs.add(video("a", i * 1_500_000L, 1_000_000, 1));
        open(new ArrayList<>(), cs.toArray(new Clip[0]));
        pl.play();
        double d = drift(5000);
        check(ended == 1 && d < 0.12, "after cuts, only the moments right after a join: " + d);
        open(new ArrayList<>(), video("a", 0, 4_000_000, 1), PreviewPlaybackTest.photo(2_000_000), video("b", 9_000_000, 4_000_000, 2), video("a", 20_000_000, 4_000_000, 0.5f));
        check(mp().volume == 0f, "the plain sound is muted");
        pl.play();
        d = drift(5000);
        check(ended == 1 && d < 0.12, "photo and speeds: " + d);

        // a curve and 10x are played by us even without processing; both stay in step
        Clip cu = video("a", 0, 20_000_000, 1), fast = video("a", 20_000_000, 3_000_000, 10);
        cu.fx = fast.fx = 0;
        cu.changeCurve(SpeedCurve.PRESETS[2]);
        open(new ArrayList<>(), cu, fast);
        check(snd.plays(cu) && snd.plays(fast) && mp().volume == 0f, "our sound");
        pl.play();
        d = drift(5000);
        check(ended == 1 && d < 0.05, "curve and 10x: " + d);
        cu.changeCurve(SpeedCurve.PRESETS[1]);
        check(!snd.tick(0, true) && !snd.active(), "another curve: the prepared sound no longer fits");

        // what is heard is exactly what the export mixes at that place
        open(new ArrayList<>(), video("a", 0, 10_000_000, 1));
        pl.play();
        for (int i = 0; i < 60; i++) tick();
        Out o = Out.ALL.get(0);
        SoundMix.Files fs = new SoundMix.Files();
        SoundMix m = new SoundMix(Project.clips, Project.audios, Project.videoSound, 100, store.ready(Project.clips, Project.audios, SoundStore.Need.ALL), fs);
        long at = (lane("video").heardUs() * 441 + 5000) / 10_000 + o.written - o.played() - LanePlayer.BLOCK;
        boolean found = false;
        short[] b = new short[LanePlayer.BLOCK * 2];
        for (long k = at - 3; k <= at + 3; k++) { m.render(k, LanePlayer.BLOCK, true, true, b); found |= java.util.Arrays.equals(b, o.last); }
        check(found, "preview and export samples are the same");
        fs.close();

        // pause, seek, seek while playing
        pl.pause();
        check(!o.on(), "pause is silent at once");
        long p = pl.positionUs();
        for (int i = 0; i < 5; i++) check(tick() == p && !o.on(), "and stays silent");
        pl.seekGlobal(7_000_000);
        for (int i = 0; i < 10; i++) tick();
        check(!o.on(), "a jump on pause makes no sound");
        pl.play();
        for (int i = 0; i < 25; i++) tick();
        check(Math.abs(lane("video").heardUs() - pl.positionUs()) < 40_000, "in step after the jump");
        pl.seekGlobal(2_000_000);
        check(!lane("video").running(), "old sound stops with the jump");
        for (int i = 0; i < 25; i++) tick();
        check(Math.abs(lane("video").heardUs() - pl.positionUs()) < 40_000 && pl.positionUs() < 3_000_000, "in step after a jump on the move");

        // the output dies (another device, a fault) and comes back
        pl.pause();
        Out.dead = true;
        pl.play();
        for (int i = 0; i < 10; i++) tick();
        Out.dead = false;
        for (int i = 0; i < 60; i++) tick();
        check(o.on() && Math.abs(lane("video").heardUs() - pl.positionUs()) < 40_000, "a stuck output is restarted");
        pl.seekGlobal(2_000_000);
        for (int i = 0; i < 25; i++) tick();

        // settings changed while playing: original at once, processed again when ready, volume without restarting
        long heard = lane("video").heardUs();
        Project.origVolPct = 50;
        tick();
        check(lane("video").running() && lane("video").heardUs() > heard, "volume changes without a break");
        Project.origVolPct = 100;
        Project.clips.get(0).fx = 4;
        tick();
        check(!lane("video").running() && mp().volume == 1f && mp().playing, "the original plays while the new setting is prepared");
        pl.setSounds(store.prepare(Project.clips, Project.audios, SoundStore.Need.PROCESSED, new Cancel(), null));
        check(mp().volume == 0f, "muted again when ready");
        for (int i = 0; i < 25; i++) tick();
        check(lane("video").running() && Math.abs(lane("video").heardUs() - pl.positionUs()) < 40_000, "joins in on the move");
        Project.clips.get(0).fx = 0;
        tick();
        check(!snd.active() && mp().volume == 1f, "processing off: back to the old path");
        pl.pause();

        // music with processing goes on over photos and joins; plain music stays with its own player
        AudioItem music = new AudioItem(), other = new AudioItem();
        music.uri = Uri.parse("content://m"); music.durUs = music.srcDurUs = 90_000_000; music.fx = 3; music.volPct = 50; music.muteVideo = true;
        other.uri = Uri.parse("content://n"); other.durUs = other.srcDurUs = 90_000_000;
        List<AudioItem> tr = new ArrayList<>();
        tr.add(music); tr.add(other);
        Clip v1 = video("a", 0, 2_000_000, 1), v2 = video("b", 0, 2_000_000, 1);
        v1.fx = v2.fx = 0;
        open(tr, v1, PreviewPlaybackTest.photo(2_000_000), v2);
        pl.play();
        for (int i = 0; i < 90; i++) tick();   // inside the photo
        check(lane("music").running() && !lane("video").running() && Math.abs(lane("music").heardUs() - pl.positionUs()) < 40_000, "music follows the photo's clock");
        MediaPlayer pm = null, po = null;
        for (MediaPlayer x : MediaPlayer.ALL) { if (x.uri.equals("content://m")) pm = x; if (x.uri.equals("content://n")) po = x; }
        check(!pm.playing && po.playing, "each track sounds once");
        check(mp().volume == 0f, "a processed track still mutes the video");
        pl.setForceMute(true);
        tick();
        check(!lane("music").running(), "silent while a voice is recorded");
        pl.setForceMute(false);
        while (ended == 0) tick();
        check(!lane("music").running(), "end of the project");
        pl.release();
        Project.clearAll();
        System.out.println("PreviewSoundTest ok: " + ok);
    }
}
