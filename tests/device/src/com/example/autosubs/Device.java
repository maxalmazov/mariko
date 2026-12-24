package com.example.autosubs;

import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * A finger, eyes and a stopwatch for the tests that run on a device: finds views by their text or description, really
 * touches them, takes screenshots. One scenario is one start of the process, so a crash ends only that scenario.
 */
abstract class Device extends Instrumentation {
    static final String TAG = "MarikoTest";
    EditorActivity e;
    Context ctx;
    File out;
    private PrintWriter log;
    private String test;
    private int bad, good, shots;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        test = b.getString("t");
        start();
    }

    @Override public void onStart() {
        super.onStart();
        ctx = getTargetContext();
        out = new File(ctx.getExternalFilesDir(null), "out");
        out.mkdirs();
        try {
            log = new PrintWriter(new FileOutputStream(new File(out, test + ".txt")), true);
            Method m = getClass().getDeclaredMethod(test);
            m.setAccessible(true);
            m.invoke(this);
        } catch (Throwable t) {
            Throwable c = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
            StringWriter w = new StringWriter();
            c.printStackTrace(new PrintWriter(w));
            check(false, "stopped: " + w);
            shot("stopped");
        }
        say("DONE " + test + ": " + good + " ok, " + bad + " bad");
        Bundle r = new Bundle();
        r.putString("stream", "\n" + test + ": " + good + " ok, " + bad + " bad\n");
        finish(bad == 0 ? -1 : 0, r);
    }

    void say(String s) {
        Log.i(TAG, s);
        log.println(s);
    }

    /** Goes on after a failure: one run shows everything that is wrong. */
    boolean check(boolean ok, String what) {
        if (ok) good++; else bad++;
        say((ok ? "ok    " : "FAIL  ") + what);
        if (!ok && e != null) shot("fail");
        return ok;
    }

    // ---------------------------------------------------------------- time and threads
    interface Do { void run() throws Exception; }

    void ui(Do r) {
        final Throwable[] t = {null};
        runOnMainSync(() -> { try { r.run(); } catch (Throwable x) { t[0] = x; } });
        if (t[0] != null) throw new RuntimeException(t[0]);
    }

    <T> T get(Callable<T> c) {
        final Object[] v = {null};
        ui(() -> v[0] = c.call());
        @SuppressWarnings("unchecked") T r = (T) v[0];
        return r;
    }

    void rest(long ms) { SystemClock.sleep(ms); }

    boolean until(long ms, Callable<Boolean> c) {
        long end = SystemClock.uptimeMillis() + ms;
        do {
            if (get(c)) return true;
            rest(60);
        } while (SystemClock.uptimeMillis() < end);
        return false;
    }

    void must(long ms, String what, Callable<Boolean> c) { if (!until(ms, c)) {
        if (ms >= 60_000) for (java.util.Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) {
            String s = java.util.Arrays.toString(t.getValue());
            if (s.contains("autosubs") || s.contains("MediaCodec") || s.contains("ffmpeg")) say("      thread " + t.getKey().getName() + ": " + s);
        }
        throw new AssertionError("waited " + ms + " ms for: " + what);
    } }

    /** Private methods and fields of the app. */
    Object call(Object o, String name, Object... args) {
        return get(() -> {
            for (Class<?> k = o instanceof Class ? (Class<?>) o : o.getClass(); k != null; k = k.getSuperclass())
                for (Method m : k.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    return m.invoke(o instanceof Class ? null : o, args);
                }
            throw new NoSuchMethodException(name);
        });
    }

    static Object field(Object o, String name) {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) try {
            java.lang.reflect.Field f = k.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (NoSuchFieldException next) {
            // in a parent class
        } catch (Exception x) {
            throw new RuntimeException(x);
        }
        throw new RuntimeException("no field " + name);
    }

    // ---------------------------------------------------------------- views
    interface Is { boolean ok(View v); }

    /** Windows of the app, the upper one first. */
    @SuppressWarnings("unchecked") private static List<View> windows() throws Exception {
        Object g = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null);
        List<View> l = new ArrayList<>((List<View>) field(g, "mViews"));
        java.util.Collections.reverse(l);
        return l;
    }

    static void all(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all(((ViewGroup) v).getChildAt(i), out);
    }

    List<View> visible() {
        return get(() -> {
            List<View> l = new ArrayList<>();
            for (View w : windows()) if (w.isShown()) all(w, l);
            return l;
        });
    }

    View find(Is is) {
        for (View v : visible()) if (is.ok(v)) return v;
        return null;
    }

    static String text(View v) { return v instanceof TextView ? String.valueOf(((TextView) v).getText()) : ""; }

    static String desc(View v) { return v.getContentDescription() == null ? "" : v.getContentDescription().toString(); }

    boolean seen(String s) { return find(v -> text(v).contains(s)) != null; }

    View wait(String what, Is is) {
        final View[] r = {null};
        long end = SystemClock.uptimeMillis() + 8000;
        while ((r[0] = find(is)) == null) {
            if (SystemClock.uptimeMillis() > end) throw new AssertionError("not on the screen: " + what);
            rest(80);
        }
        return r[0];
    }

    /** Text first (exact), then a description that starts with it. */
    View named(String s) {
        long end = SystemClock.uptimeMillis() + 8000;
        while (true) {
            View v = find(x -> text(x).equals(s));
            if (v == null) v = find(x -> x.isClickable() && desc(x).startsWith(s));
            if (v != null) return v;
            if (SystemClock.uptimeMillis() > end) throw new AssertionError("not on the screen: «" + s + "»");
            rest(80);
        }
    }

    void tap(String s) { tap(named(s)); }

    void tapDesc(String s) { tap(wait("description «" + s + "»", x -> x.isClickable() && desc(x).startsWith(s))); }

    /** Scrolls to the view and touches its middle, as a finger does. */
    void tap(View v) {
        ui(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        rest(250);
        int[] at = new int[2];
        ui(() -> v.getLocationOnScreen(at));
        touch(at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f, 0, 0, 1);
        rest(350);
    }

    void touch(float x, float y, float dx, float dy, int steps) {
        long t = SystemClock.uptimeMillis();
        send(t, t, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= steps && (dx != 0 || dy != 0); i++) {
            rest(16);
            send(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x + dx * i / steps, y + dy * i / steps);
        }
        rest(40);
        send(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x + dx, y + dy);
    }

    /** Two fingers on a level line around x, y; the distance between them goes from a to b. */
    void pinch(float x, float y, float a, float b, int steps) {
        long t = SystemClock.uptimeMillis();
        two(t, MotionEvent.ACTION_DOWN, 1, x, y, a);
        two(t, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, a);
        for (int i = 1; i <= steps; i++) {
            rest(16);
            two(t, MotionEvent.ACTION_MOVE, 2, x, y, a + (b - a) * i / steps);
        }
        rest(40);
        two(t, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, b);
        two(t, MotionEvent.ACTION_UP, 1, x, y, b);
    }

    private void two(long down, int act, int n, float x, float y, float d) {
        MotionEvent.PointerProperties[] id = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] at = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            id[i] = new MotionEvent.PointerProperties();
            id[i].id = i;
            id[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            at[i] = new MotionEvent.PointerCoords();
            at[i].x = x + (i == 0 ? -d : d) / 2;
            at[i].y = y;
            at[i].pressure = at[i].size = 1;
        }
        MotionEvent m = MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, n, id, at, 0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        if (!getUiAutomation().injectInputEvent(m, true)) say("      a touch with two fingers was not accepted");
        m.recycle();
    }

    private void send(long down, long now, int act, float x, float y) {
        MotionEvent m = MotionEvent.obtain(down, now, act, x, y, 0);
        m.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        if (!getUiAutomation().injectInputEvent(m, true)) say("      the touch at " + x + ", " + y + " was not accepted");
        m.recycle();
    }

    /** A shell command on the device, as "adb shell" runs it. */
    String shell(String cmd) {
        try (InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(cmd))) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            copy(in, o);
            return o.toString("UTF-8");
        } catch (Exception x) {
            throw new RuntimeException(x);
        }
    }

    void back() {
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        rest(450);
    }

    void shot(String name) {
        try {
            rest(150);
            Bitmap b = getUiAutomation().takeScreenshot();
            if (b == null) return;
            Bitmap s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), b.getWidth() / 2, b.getHeight() / 2, true);
            try (FileOutputStream f = new FileOutputStream(new File(out, String.format("%s_%02d_%s.jpg", test, ++shots, name)))) { s.compress(Bitmap.CompressFormat.JPEG, 80, f); }
        } catch (Exception x) {
            say("      no screenshot: " + x);
        }
    }

    // ---------------------------------------------------------------- files
    /** Puts a test file where a real gallery keeps it and gives its content:// address. */
    Uri media(String name) throws Exception {
        String ext = name.substring(name.lastIndexOf('.') + 1);
        boolean pic = ext.equals("jpg") || ext.equals("gif"), snd = ext.equals("m4a");
        if (ext.equals("srt")) {
            File f = new File(ctx.getFilesDir(), name);
            copy(getContext().getAssets().open(name), new FileOutputStream(f));
            return Uri.fromFile(f);
        }
        if (android.os.Build.VERSION.SDK_INT < 29) {   // there the gallery takes only files that are already in its folders
            File f = new File(ctx.getFilesDir(), name);
            copy(getContext().getAssets().open(name), new FileOutputStream(f));
            return Uri.fromFile(f);
        }
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, pic ? "image/" + (ext.equals("jpg") ? "jpeg" : ext) : snd ? "audio/mp4" : ext.equals("mov") ? "video/quicktime" : "video/mp4");
        Uri u = ctx.getContentResolver().insert(pic ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : snd ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        copy(getContext().getAssets().open(name), ctx.getContentResolver().openOutputStream(u));
        return u;
    }

    static void copy(InputStream in, OutputStream o) throws Exception {
        byte[] b = new byte[1 << 16];
        try (InputStream i = in; OutputStream q = o) { for (int n; (n = i.read(b)) > 0; ) q.write(b, 0, n); }
    }

    /** The newest video in the album, copied next to the log. */
    Uri saved(String as) throws Exception {
        try (Cursor c = ctx.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, new String[]{"_id"}, "_display_name like 'video!_%' escape '!'", null, "_id desc")) {
            if (c == null || !c.moveToFirst()) throw new AssertionError("there is no saved video in the gallery");
            Uri u = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getString(0));
            copy(ctx.getContentResolver().openInputStream(u), new FileOutputStream(new File(out, test + "_" + as + ".mp4")));
            return u;
        }
    }

    void launch() {
        Intent i = new Intent(Intent.ACTION_MAIN).setClassName(ctx, "com.example.autosubs.EditorActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        e = (EditorActivity) startActivitySync(i);
        rest(1200);
    }
}
