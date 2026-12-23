package android.content;

/** Test stand-in: no system services. */
public class Context {
    public static final String AUDIO_SERVICE = "audio";
    public Context getApplicationContext() { return this; }
    public Object getSystemService(String name) { return null; }
}
