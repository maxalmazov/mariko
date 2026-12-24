package android.media;

import android.content.Context;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** Test stand-in with a manual clock: opening takes 300 ms, a seek 60 ms, and positions follow the speed. */
public class MediaPlayer {
    public interface OnPreparedListener { void onPrepared(MediaPlayer p); }
    public interface OnSeekCompleteListener { void onSeekComplete(MediaPlayer p); }
    public interface OnCompletionListener { void onCompletion(MediaPlayer p); }
    public interface OnErrorListener { boolean onError(MediaPlayer p, int what, int extra); }

    public static final int SEEK_CLOSEST = 3;
    public static long nowUs;
    public static final List<MediaPlayer> ALL = new ArrayList<>();
    public static int opened;
    /** Real players report the position with an error: it swings by this much. */
    public static long jitterUs;
    private int asked;

    public String uri;
    public float speed = 1f, pitch = 1f;
    public int seeks, speedChanges;
    public boolean prepared, playing;
    public float volume = 1f;
    long baseUs, fromUs, readyAt = -1, seekAt = -1, seekTo;
    OnPreparedListener onPrepared;
    OnSeekCompleteListener onSeek;

    public MediaPlayer() { ALL.add(this); }

    /** Moves the clock and delivers what became due. */
    public static void advance(long us) {
        nowUs += us;
        for (MediaPlayer p : new ArrayList<>(ALL)) {
            if (p.readyAt >= 0 && nowUs >= p.readyAt) { p.readyAt = -1; p.prepared = true; if (p.onPrepared != null) p.onPrepared.onPrepared(p); }
            if (p.seekAt >= 0 && nowUs >= p.seekAt) { p.seekAt = -1; p.baseUs = p.seekTo; p.fromUs = nowUs; if (p.onSeek != null) p.onSeek.onSeekComplete(p); }
        }
    }

    private void need() { if (!prepared) throw new IllegalStateException(); }
    private long at() { return baseUs + (playing ? (long) ((nowUs - fromUs) * speed) : 0); }

    public void reset() { prepared = playing = false; readyAt = seekAt = -1; baseUs = 0; speed = pitch = 1f; uri = null; }
    public void release() { reset(); ALL.remove(this); }
    public void setDataSource(Context c, Uri u) { uri = u.toString(); }
    public void setSurface(android.view.Surface s) { }
    public void setVolume(float l, float r) { volume = l; }
    public void setLooping(boolean on) { }
    public void prepareAsync() { opened++; readyAt = nowUs + 300_000; }
    public void start() { need(); if (!playing) { playing = true; fromUs = nowUs; } }
    public void pause() { need(); baseUs = at(); playing = false; }
    public boolean isPlaying() { return playing; }
    public int getDuration() { return 60_000; }
    /** During a seek the real one already reports the place it goes to. */
    public int getCurrentPosition() { return seekAt >= 0 ? (int) (seekTo / 1000) : (int) (Math.max(0, at() + (playing ? jitterUs * ((asked++ * 7) % 5 - 2) / 2 : 0)) / 1000); }
    public void seekTo(long ms, int mode) { need(); seeks++; seekAt = nowUs + 60_000; seekTo = ms * 1000; }
    public void seekTo(int ms) { seekTo(ms, 0); }
    public PlaybackParams getPlaybackParams() { return new PlaybackParams().setSpeed(speed); }
    /** Like the real one: a speed set on a paused player starts it. */
    public void setPlaybackParams(PlaybackParams p) { need(); baseUs = at(); fromUs = nowUs; speed = p.speed; pitch = p.pitch; speedChanges++; playing = true; }
    public void setOnPreparedListener(OnPreparedListener l) { onPrepared = l; }
    public void setOnSeekCompleteListener(OnSeekCompleteListener l) { onSeek = l; }
    public void setOnCompletionListener(OnCompletionListener l) { }
    public void setOnErrorListener(OnErrorListener l) { }
}
