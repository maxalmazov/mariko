package android.media;

/** Test stand-in. */
public class PlaybackParams {
    float speed = 1f, pitch = 1f;
    public PlaybackParams setSpeed(float s) { speed = s; return this; }
    public PlaybackParams setPitch(float p) { pitch = p; return this; }
}
