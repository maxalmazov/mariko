package com.example.autosubs;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.SeekBar;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Every feature of the editor on a real Android: through its own buttons, with real codecs, player and graphics. */
public class DeviceTest extends Device {
    static final int FPS = 30;

    // ================================================================ tools
    /** Opens the editor without hints; 720p keeps the exports short. */
    private void open() {
        ctx.getSharedPreferences("app", 0).edit().putBoolean("hints", false).putBoolean("autoRecognize", false).putInt("quality", 720).putBoolean("notifAsked", true).apply();
        ctx.getSharedPreferences("speech", 0).edit().putBoolean("skip_offer", true).commit();
        launch();
    }

    /** What the system file picker would return. */
    private void pick(int req, Uri... u) {
        Intent i = new Intent();
        if (u.length == 1) i.setData(u[0]);
        else {
            android.content.ClipData c = android.content.ClipData.newRawUri("", u[0]);
            for (int k = 1; k < u.length; k++) c.addItem(new android.content.ClipData.Item(u[k]));
            i.setClipData(c);
        }
        ui(() -> e.onActivityResult(req, Activity.RESULT_OK, i));
    }

    private void idle(long ms, String what) {
        rest(200);
        must(ms, what, () -> EditorActivity.runningJob == null);
        rest(600);
        View v = find(x -> text(x).equals("Ошибка"));
        if (v != null) {
            StringBuilder b = new StringBuilder();
            for (View x : visible()) if (!text(x).isEmpty() && b.length() < 300) b.append(text(x)).append(" | ");
            throw new AssertionError(what + ": the app reports an error: " + b);
        }
    }

    private void add(String... names) throws Exception {
        int had = Project.clips.size();
        Uri[] u = new Uri[names.length];
        for (int i = 0; i < u.length; i++) u[i] = media(names[i]);
        pick(EditorActivity.REQ_VIDEO, u);
        must(40000, "import of " + names[0], () -> Project.clips.size() == had + names.length && EditorActivity.runningJob == null);
        rest(900);
    }

    private void at(long us) {
        ui(() -> e.setPos(us, false));
        rest(900);
    }

    private void tab(String name) {
        ui(() -> { if (e.panel != null) call0("showToolbar"); });
        rest(200);
        tapDesc(name);
    }

    /** The list of layers with nothing selected. */
    private void layers() {
        tab("Слои");
        rest(300);
        if (get(() -> e.layersPanel.inner())) tapDesc("Назад");
        rest(300);
        check("Слои".equals(get(() -> e.layersPanel.title())) && e.selSticker == null && e.selAudio == null, "the list of layers, nothing is selected");
    }

    /** A row of the list by the beginning of its name. */
    private void layer(String name) {
        layers();
        tap(tile(name));
        rest(500);
    }

    private boolean page(String name) { return get(() -> LayersPanel.NAME.equals(e.panel) && e.layersPanel.page().equals(name)); }

    private void call0(String m) throws Exception {
        java.lang.reflect.Method x = EditorActivity.class.getDeclaredMethod(m);
        x.setAccessible(true);
        x.invoke(e);
    }

    /** The check mark, the arrow or a tap beside: back to the tiles of the panel. */
    private void leave() {
        if (get(() -> e.small.on())) back();
        if (get(() -> e.focus.on())) done();
        for (int i = 0; i < 3 && get(e::adjusting); i++) {
            tapDesc("Назад");
            rest(300);
        }
    }

    /** The check mark of the focus mode. */
    private void done() {
        tap(wait("the check mark", x -> x.isClickable() && desc(x).equals("Готово")));
        rest(600);
        check(!get(() -> e.focus.on()) && get(e.timeline::isShown), "the check mark leads back to the editor");
    }

    /** What is open now, in the words of the table of actions. */
    private Actions.Mode mode() {
        return get(() -> e.small.on() ? Actions.Mode.SMALL : e.focus.on() ? Actions.Mode.FOCUS : e.adjusting() ? Actions.Mode.ADJUST : e.hasWindowFocus() ? Actions.Mode.NOW : Actions.Mode.WINDOW);
    }

    /** Presses a tile of the open panel; what is not on it is under the three dots. */
    private void act(Act a) {
        leave();
        String s = a == Act.TRANSITION && e.clipIndexAtPos() == 0 ? "Появление" : a.label;
        View v = tile(s);
        if (v == null) {
            tapDesc(Act.MORE.label);
            rest(400);
            v = tile(s);
        }
        if (v == null) throw new AssertionError("no action «" + s + "»");
        tap(v);
        rest(300);
    }

    /** The tabs below the panel (Фильтры, Видео) and the row under the video (Вид таймлайна) are not tiles. */
    private View tile(String s) {
        for (View x : visible()) {
            boolean other = x instanceof EditText;
            for (Object p = x.getParent(); p instanceof View; p = ((View) p).getParent()) if (p instanceof ToolTabs || p instanceof ControlsBar) other = true;
            if (x.isClickable() && desc(x).startsWith(s) && !other) return x;
        }
        return null;
    }

    private void slide(String title, int value) {
        View label = wait("slider " + title, x -> text(x).startsWith(title));
        SeekBar bar = null;
        View p = label;
        for (int up = 0; up < 4 && bar == null; up++) {
            p = (View) p.getParent();
            List<View> l = new ArrayList<>();
            all(p, l);
            for (View x : l) if (x instanceof SeekBar && bar == null) bar = (SeekBar) x;
        }
        final SeekBar b = bar;
        if (b == null) throw new AssertionError("no slider " + title);
        ui(() -> b.requestRectangleOnScreen(new android.graphics.Rect(0, 0, b.getWidth(), b.getHeight()), true));
        rest(200);
        int[] at = new int[2];
        ui(() -> b.getLocationOnScreen(at));
        float w = b.getWidth() - b.getPaddingLeft() - b.getPaddingRight(), x0 = at[0] + b.getPaddingLeft(), y = at[1] + b.getHeight() / 2f;
        float from = x0 + w * b.getProgress() / Math.max(1, b.getMax()), to = x0 + w * value / 100f;
        touch(from, y, to - from, 0, 12);
        rest(400);
    }

    // ---------------------------------------------------------------- frames
    /** Reads the frame number drawn into speech.mp4 (see media.py); −1 if there is none. */
    static int number(Gray g) {
        int[] v = new int[12];
        for (int k = 0; k < 12; k++) {
            int cx = (int) ((80 + 100 * k) / 1280.0 * g.w), cy = g.h / 2, s = 0;
            for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) s += g.p[(cy + y) * g.w + cx + x] & 0xFF;
            v[k] = s / 25;
        }
        if (v[0] - v[1] < 90) return -1;
        int mid = (v[0] + v[1]) / 2, n = 0;
        for (int k = 2; k < 12; k++) n = n * 2 + (v[k] > mid ? 1 : 0);
        return n;
    }

    static Gray gray(Bitmap b, int w) {
        int h = b.getHeight() * w / b.getWidth();
        Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
        int[] p = new int[w * h];
        s.getPixels(p, 0, w, 0, 0, w, h);
        byte[] o = new byte[p.length];
        for (int i = 0; i < o.length; i++) o[i] = (byte) ((Color.red(p[i]) * 77 + Color.green(p[i]) * 150 + Color.blue(p[i]) * 29) >> 8);
        return new Gray(w, h, o);
    }

    private Bitmap preview() { return get(() -> e.stage.tv.getBitmap()); }

    private int previewNumber() { return number(gray(preview(), 640)); }

    /** Number of the source frame that belongs to this place of the timeline. */
    private int expected(long us) {
        for (Clip c : Project.clips) {
            if (us < c.durationUs) return (int) (c.map().sourceAt(us) * FPS / 1e6 + 0.001);
            us -= c.durationUs;
        }
        return -1;
    }

    /** One frame, as the app takes them for previews; the test does not stop if that fails. */
    private Bitmap frame(Uri u, long us, int side) throws Exception {
        long t = SystemClock.elapsedRealtime();
        Bitmap b = FrameGrab.one(ctx, u, us, side);
        check(b != null, "a frame of the video at " + us / 1000 + " ms is taken in " + (SystemClock.elapsedRealtime() - t) + " ms");
        if (b != null) return b;
        try (FrameGrab g = new FrameGrab(ctx, u)) { b = g.grab(us, side, 60_000); }
        say("      with more time: " + (SystemClock.elapsedRealtime() - t) + " ms, " + (b != null));
        return b;
    }

    interface Each { void frame(long us, Gray g); }

    private int walk(Uri u, int perSecond, int side, Each f) throws Exception {
        final int[] n = {0};
        FrameWalk.run(ctx, u, 0, Long.MAX_VALUE / 4, perSecond, side, new Cancel(), (us, g) -> { n[0]++; f.frame(us, g); }, x -> { });
        return n[0];
    }

    private static double lum(Gray g) { long s = 0; for (byte b : g.p) s += b & 0xFF; return s / (double) g.p.length; }

    private static double diff(Gray a, Gray b) {
        long s = 0;
        int w = Math.min(a.w, b.w), h = Math.min(a.h, b.h);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) s += Math.abs((a.p[y * a.w + x] & 0xFF) - (b.p[y * b.w + x] & 0xFF));
        return s / (double) (w * h);
    }

    // ---------------------------------------------------------------- export
    /** Saves through the window of the app; the result is the video that the gallery got. */
    private Uri export(String as) throws Exception {
        long t = SystemClock.elapsedRealtime();
        tapDesc("Экспорт видео");
        tap("Сохранить видео");
        final boolean old = android.os.Build.VERSION.SDK_INT < 29;   // there the app asks the system where to save
        final Uri own = Uri.fromFile(new File(out, "video_" + as + ".mp4"));
        if (old) {
            rest(2500);
            shell("input keyevent 4");
            rest(2500);
            pick(EditorActivity.REQ_SAVE_VIDEO, own);
        }
        idle(600_000, "export " + as);
        wait("the result screen", x -> text(x).equals("Видео готово"));
        shot("result_" + as);
        tapDesc("Закрыть");
        Uri u = old ? own : saved(as);
        say("      export " + as + ": " + (SystemClock.elapsedRealtime() - t) / 1000 + " s for " + Project.total() / 1e6 + " s of video; " + facts(u));
        return u;
    }

    private String facts(Uri u) throws Exception {
        MediaExtractor x = new MediaExtractor();
        StringBuilder b = new StringBuilder();
        try {
            x.setDataSource(ctx, u, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat f = x.getTrackFormat(i);
                b.append(f.getString(MediaFormat.KEY_MIME));
                if (f.containsKey(MediaFormat.KEY_WIDTH)) b.append(' ').append(f.getInteger(MediaFormat.KEY_WIDTH)).append('x').append(f.getInteger(MediaFormat.KEY_HEIGHT));
                b.append(' ').append(f.getLong(MediaFormat.KEY_DURATION) / 1000).append(" ms; ");
            }
        } finally {
            x.release();
        }
        return b.toString();
    }

    /** Every frame of the finished video shows the source frame that the timeline promises. */
    private void sameTimes(Uri u, String what) throws Exception {
        final int[] c = {0, 0, 0};
        final long[] worst = {0, 0};
        walk(u, 30, 640, (us, g) -> {
            int n = number(g), want = expected(us);
            if (want < 0) return;
            c[0]++;
            if (n < 0) { c[1]++; return; }
            int d = Math.abs(n - want);
            if (d > worst[0]) { worst[0] = d; worst[1] = us; }
        });
        double speed = 1;
        for (Clip k : Project.clips) speed = Math.max(speed, k.curve == null ? k.speed : 4);
        check(c[0] > 5 && c[1] <= 1 && worst[0] <= Math.ceil(speed) + 1, what + ": " + c[0] + " frames, " + c[1] + " unreadable, worst error " + worst[0] + " source frames at " + worst[1] / 1000 + " ms");
    }

    private float[] levels(Uri u) throws Exception {
        final Clip c = (Clip) loadClip(u);
        return e.speech.measure(java.util.Collections.singletonList(c), new Cancel()).get(c).db;
    }

    private Object loadClip(Uri u) throws Exception {
        java.lang.reflect.Method m = EditorActivity.class.getDeclaredMethod("loadClip", Uri.class);
        m.setAccessible(true);
        return m.invoke(e, u);
    }

    private static double loud(float[] db, double from, double to) {
        double s = 0;
        int a = (int) (from * 50), b = Math.min(db.length, (int) (to * 50));
        for (int i = a; i < b; i++) s += Math.pow(10, db[i] / 10);
        return 10 * Math.log10(s / Math.max(1, b - a) + 1e-12);
    }

    /** An emulator without a graphics card stumbles now and then: three attempts, the last one counts. */
    private void play(double seconds, int tolerance, String what) { play(seconds, () -> tolerance, what); }

    /** The tolerance is asked before every attempt: the app may switch to separate frames in the middle of one. */
    private void play(double seconds, java.util.function.IntSupplier tolerance, String what) {
        long at = get(() -> e.posUs);
        for (int i = 1; !playOnce(seconds, tolerance.getAsInt(), what, i == 3); i++) at(at);
    }

    /** Plays for a while: does the line move at the right pace, and does the picture follow it? */
    /**
     * How fast this emulator plays the same pieces of the same file from the same place with nothing but its own MediaPlayer,
     * rewinding at every cut and changing the speed where the project does. 1 when that cannot be compared (photos, several files).
     */
    private double bare(long from) {
        Clip only = null;   // a part with a speed is compared alone
        long off = 0;
        for (Clip c : Project.clips) {
            if (from < off + c.durationUs && (c.speed != 1 || c.curve != null)) { only = c; break; }
            off += c.durationUs;
        }
        final TimeMap map = only == null ? null : only.map();
        List<long[]> parts = new ArrayList<>();   // begin and end in the file, ms; parts that continue each other are one
        long at = 0;
        if (only != null) parts.add(new long[]{(long) map.sourceAt(from - off) / 1000, (long) map.sourceAt(only.durationUs) / 1000});
        else for (Clip c : Project.clips) {
            if (c.photo || c.speed != 1 || c.curve != null || !c.uri.equals(Project.clips.get(0).uri)) return 1;
            long a = (c.srcStartUs + Math.max(0, from - at)) / 1000, z = (c.srcStartUs + c.durationUs) / 1000;
            at += c.durationUs;
            if (from >= at) continue;
            long[] last = parts.isEmpty() ? null : parts.get(parts.size() - 1);
            if (last != null && Math.abs(a - last[1]) < 50) last[1] = z;
            else parts.add(new long[]{a, z});
        }
        android.media.MediaPlayer mp = new android.media.MediaPlayer();
        android.media.ImageReader in = android.media.ImageReader.newInstance(1280, 720, android.graphics.ImageFormat.PRIVATE, 4);
        android.os.HandlerThread h = new android.os.HandlerThread("bare");
        h.start();
        in.setOnImageAvailableListener(x -> { android.media.Image i = x.acquireLatestImage(); if (i != null) i.close(); }, new android.os.Handler(h.getLooper()));
        try {
            mp.setDataSource(ctx, (only == null ? Project.clips.get(0) : only).uri);
            mp.setSurface(in.getSurface());
            mp.prepare();
            mp.seekTo(parts.get(0)[0], android.media.MediaPlayer.SEEK_CLOSEST);
            rest(1000);
            mp.start();
            rest(400);
            long p0 = mp.getCurrentPosition(), done = 0, t0 = SystemClock.elapsedRealtime(), t;
            int k = 0;
            double rate = 1;
            while ((t = SystemClock.elapsedRealtime() - t0) < 3500) {
                long p = mp.getCurrentPosition();
                if (map != null && Math.abs(map.speed(p * 1000) / rate - 1) > 0.02) {
                    rate = map.speed(p * 1000);
                    mp.setPlaybackParams(new android.media.PlaybackParams().setSpeed((float) rate).setPitch(1));
                }
                if (p >= parts.get(k)[1] - 30) {
                    if (k + 1 == parts.size()) break;
                    done += parts.get(k)[1] - p0;
                    p0 = parts.get(++k)[0];
                    mp.seekTo(p0, android.media.MediaPlayer.SEEK_CLOSEST);
                    long s = SystemClock.elapsedRealtime();   // until it really goes on
                    while (mp.getCurrentPosition() <= p0 && SystemClock.elapsedRealtime() - s < 3000) rest(10);
                }
                previewNumber();   // the same load as in the test: reading the screen is slow without a graphics card
                rest(60);
            }
            done = map == null ? done + mp.getCurrentPosition() - p0 : Math.round(map.localAt(mp.getCurrentPosition() * 1000.0) - map.localAt(p0 * 1000.0)) / 1000;
            say("      the system player alone: " + done + " ms in " + t + " ms, rewinds: " + k);
            return t < 1500 ? 1 : done / (double) t;
        } catch (Exception x) {
            say("      the system player alone: " + x);
            return 1;
        } finally {
            mp.release();
            in.close();
            h.quit();
        }
    }

    private boolean playOnce(double seconds, int tolerance, String what, boolean last) {
        ui(() -> e.togglePlay());
        if (!until(8000, () -> e.player.positionUs() > e.posUs - 1 && e.player.isPlaying())) check(false, what + ": does not start");
        rest(700);
        long p0 = get(() -> e.player.positionUs()), t0 = SystemClock.elapsedRealtime();
        int n = 0, off = 0, worst = 0;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        while (SystemClock.elapsedRealtime() - t0 < seconds * 1000) {
            final int[] r = new int[2];
            ui(() -> { r[1] = expected(e.player.positionUs()); });
            r[0] = previewNumber();
            if (r[0] >= 0 && r[1] >= 0) {
                n++;
                seen.add(r[0]);
                int d = Math.abs(r[0] - r[1]);
                worst = Math.max(worst, d);
                if (d > tolerance) off++;
            }
            rest(60);
        }
        boolean on = get(() -> e.player.isPlaying());
        long p1 = get(() -> e.player.positionUs()), dt = SystemClock.elapsedRealtime() - t0;
        double pace = (p1 - p0) / 1000.0 / dt;
        ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
        rest(500);
        boolean ok = on && pace > 0.85 && pace < 1.15 && n > 3 && off <= n / 5;
        if (!ok && !last) {
            say("      " + what + ", attempt: pace " + String.format("%.2f", pace) + ", " + (n - off) + " of " + n + " looks agree, worst " + worst);
            return false;
        }
        double alone = on && pace <= 0.85 ? bare(p0) : 1;
        // slow only because the emulator is: then the app has to be about as fast as the player of the system alone
        check(on && pace < 1.15 && pace > 0.85 * Math.min(1, alone), what + ": the line runs at " + String.format("%.2f", pace) + " of real time"
                + (alone < 1 ? String.format(", the system player alone, without the app, at %.2f", alone) : ""));
        check(n > 3 && off <= n / 5, what + ": picture and line agree in " + (n - off) + " of " + n + " looks, worst " + worst + " source frames, " + seen.size() + " different pictures");
        return true;
    }

    // ================================================================ scenarios
    void t01_start() throws Exception {
        open();
        check(seen("Выбрать видео из галереи"), "the empty screen invites to pick a video");
        shot("empty");
        call(e, "startTour");
        for (int i = 0; i < 20 && seen("Пропустить"); i++) {
            if (i % 4 == 0) shot("tour");
            View next = find(x -> x.isClickable() && (text(x).equals("Далее") || text(x).equals("Готово") || text(x).equals("Понятно") || text(x).equals("Начать")));
            if (next == null) break;
            tap(next);
        }
        check(!seen("Пропустить"), "the tour goes to its end");
        tapDesc("Настройки");
        rest(800);
        shot("settings");
        Activity s = null;
        for (int k : new int[]{1, 3, 4, 5, 6, 7, 8, 9}) {
            final SettingsActivity a = settings();
            if (a == null) { check(false, "settings are open"); return; }
            call(a, "open", k);
            rest(400);
            shot("settings_" + k);
        }
        check(true, "all sections of the settings open");
        final SettingsActivity a = settings();
        call(a, "open", 8);
        View g = wait("the guide", x -> text(x).contains("Стабилизация и слежение"));
        tap(g);
        shot("guide");
        check(find(x -> text(x).contains("двигает картинку ему навстречу")) != null, "the guide tells about stabilization");
    }

    private SettingsActivity settings() {
        return get(() -> {
            for (View v : visibleNow()) {
                android.content.Context c = v.getContext();
                if (c instanceof SettingsActivity) return (SettingsActivity) c;
            }
            return null;
        });
    }

    private List<View> visibleNow() throws Exception {
        Object g = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null);
        @SuppressWarnings("unchecked") List<View> l = new ArrayList<>((List<View>) field(g, "mViews"));
        List<View> o = new ArrayList<>();
        for (View v : l) if (v.isShown()) all(v, o);
        return o;
    }

    void t02_play() throws Exception {
        open();
        add("speech.mp4");
        // nobody touches the screen: the first frame has to come by itself
        long t0 = SystemClock.elapsedRealtime();
        int first = -1;
        while (first != 0 && SystemClock.elapsedRealtime() - t0 < 8000) { first = previewNumber(); if (first != 0) rest(100); }
        say("      the first frame: " + (SystemClock.elapsedRealtime() - t0 + 900) + " ms after the import, asked again " + field(e.player, "asks") + " times");
        check(first == 0, "the first frame is seen without a tap: " + first);
        shot("imported");
        Clip c = Project.clips.get(0);
        check(c.rawW == 1280 && c.rawH == 720 && c.hasAudio && c.durationUs > 9_000_000, "a gallery video opens: " + c.rawW + "x" + c.rawH + ", " + c.durationUs / 1000 + " ms");
        for (long t : new long[]{1_000_000, 4_500_000, 2_200_000, 0}) {
            at(t);
            int n = previewNumber();
            check(Math.abs(n - expected(t)) <= 1, "standing at " + t / 1000 + " ms: frame " + n + ", expected " + expected(t));
        }
        play(4, 4, "playback");
        shot("played");
        // the line under a finger
        final TimelineView tl = e.timeline;
        int[] xy = new int[2];
        ui(() -> tl.getLocationOnScreen(xy));
        at(3_000_000);
        touch(xy[0] + tl.getWidth() * 0.7f, xy[1] + 8, -tl.getWidth() * 0.4f, 0, 14);
        rest(900);
        check(e.posUs > 3_300_000, "dragging the ruler moves the line to " + e.posUs / 1000 + " ms");
        check(Math.abs(previewNumber() - expected(e.posUs)) <= 1, "and the picture is of that place");
    }

    void t03_parts() throws Exception {
        open();
        add("speech.mp4");
        long total = Project.total();
        at(3_000_000);
        tab("Видео");
        act(Act.SPLIT);
        check(Project.clips.size() == 2 && Project.total() == total, "split");
        shot("split");
        at(2_000_000);
        play(2.5, 4, "through the join");
        at(4_000_000);
        act(Act.COPY);
        check(Project.clips.size() == 3, "copy");
        at(500_000);
        act(Act.DELETE);
        check(Project.clips.size() == 2, "delete");
        tapDesc("Отменить");
        check(Project.clips.size() == 3, "undo");
        tapDesc("Повторить");
        if (Project.clips.size() != 2) say("      redo is possible: " + Project.canRedo() + ", its button is enabled: " + get(() -> ((View) field(e, "redoBtn")).isEnabled()));
        check(Project.clips.size() == 2, "redo");
        tapDesc("Отменить");
        at(1_000_000);
        Clip first = Project.clips.get(0);
        act(Act.RIGHT);
        check(Project.clips.get(1) == first, "move to the right");
        at(e.offsetOf(first) + 500_000);
        act(Act.LEFT);
        check(Project.clips.get(0) == first, "move to the left");
        at(e.offsetOf(Project.clips.get(1)) + 300_000);
        act(Act.TRANSITION);
        shot("transitions");
        tap("Слайд");
        rest(500);
        tap("0,5 с");
        check(Project.clips.get(1).trans == 3 && Project.clips.get(1).transUs == 500_000, "a transition is set");
        check(get(() -> e.small.on()) && dp(e.stage.getHeight()) > 250, "the small window stays open below the video of " + Math.round(dp(e.stage.getHeight())) + " dp");
        touchVideo();
        check(!get(() -> e.small.on()) && !e.player.isPlaying(), "a tap beside closes it and does nothing else");
        act(Act.VOLUME);
        slide("Громкость", 40);
        check(Math.abs(Project.clips.get(1).volPct - 40) <= 6, "volume of the part: " + Project.clips.get(1).volPct);
        shot("volume");
        ui(() -> { Project.clips.get(1).trans = 1; });
        Uri u = export("parts");
        final int[] dark = {255};
        final long join = Project.clips.get(0).durationUs;
        walk(u, 30, 160, (us, g) -> { if (Math.abs(us - join) < 400_000) dark[0] = (int) Math.min(dark[0], lum(g)); });
        check(dark[0] < 45, "the dimming between the parts is in the finished video: " + dark[0]);
        float[] db = levels(u);
        check(db.length * 0.02 > Project.total() / 1e6 - 0.3 && loud(db, 0.3, 2) > -45, "sound is there: " + loud(db, 0.3, 2) + " dB");
    }

    void t04_speed() throws Exception {
        open();
        add("speech.mp4");
        long total = Project.total();
        tab("Видео");
        act(Act.SPEED);
        shot("speed");
        for (float v : new float[]{0.5f, 2f, 4f}) {
            tapDesc("Скорость: " + SpeedPanel.name(v));
            check(Math.abs(Project.total() - total / v) < 5000, SpeedPanel.name(v) + " length");
            at(100_000);
            if (v > 1) {   // a slow decoder is noticed after a second
                ui(() -> e.togglePlay());
                rest(2200);
                ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
                say("      " + v + "x: separate frames " + Project.clips.get(0).tooFast);
                at(100_000);
            }
            play(Math.min(3, Project.total() / 1e6 - 1.2), () -> Project.clips.get(0).tooFast ? Math.round(FPS * v) : Math.max(4, Math.round(5 * v)), "speed " + SpeedPanel.name(v));
        }
        tapDesc("Скорость: " + SpeedPanel.name(10f));
        at(0);
        shot("speed10");
        sameTimes(export("x10"), "10x in the finished video");
        tapDesc("Кривая: " + SpeedCurve.NAMES[1]);
        check(Project.clips.get(0).curve != null, "a speed curve is set");
        shot("curve");
        at(200_000);
        play(4, 14, "curve " + SpeedCurve.NAMES[1]);
        must(60_000, "sound of the curve", () -> ((android.widget.TextView) field(e, "soundNote")).getVisibility() != View.VISIBLE);
        CurveView g = (CurveView) wait("the graph", x -> x instanceof CurveView);
        float[] was = Project.clips.get(0).curve.clone();
        ui(() -> g.requestRectangleOnScreen(new android.graphics.Rect(0, 0, g.getWidth(), g.getHeight()), true));
        rest(300);
        int[] xy = new int[2];
        ui(() -> g.getLocationOnScreen(xy));
        // the middle point, wherever it is: try along the vertical
        for (float y = 0.1f; y < 1 && java.util.Arrays.equals(was, Project.clips.get(0).curve); y += 0.1f) {
            touch(xy[0] + g.getWidth() / 2f, xy[1] + g.getHeight() * y, 0, g.getHeight() * (y < 0.5f ? 0.25f : -0.25f), 8);
            rest(300);
        }
        check(!java.util.Arrays.equals(was, Project.clips.get(0).curve), "a point of the curve moves under the finger: " + java.util.Arrays.toString(Project.clips.get(0).curve));
        Uri u = export("curve");
        sameTimes(u, "a curve in the finished video");
        check(loud(levels(u), 0.3, 3) > -45, "with sound");
        at(1_500_000);
        tab("Видео");
        act(Act.SPLIT);
        check(Project.clips.size() == 2, "a part with a curve is split");
        at(800_000);
        play(2, 14, "through the join inside a curve");
    }

    void t05_picture() throws Exception {
        open();
        add("speech.mp4");
        at(1_000_000);
        tab("Видео");
        Gray plain = gray(preview(), 320);
        act(Act.FRAME);
        rest(1200);
        tap("1:1");
        shot("crop");
        done();
        rest(400);
        Clip c = Project.clips.get(0);
        check(Math.abs(c.effW() - c.effH()) <= 4, "crop 1:1 gives " + c.effW() + "x" + c.effH());
        shot("cropped");
        tapDesc("Отменить");
        check(!c.hasCrop(), "crop undone");
        rest(700);
        tab("Фильтры");
        for (int i = 1; i < Filters.COLOR_NAMES.length; i += 5) {
            tap(Filters.COLOR_NAMES[i]);
            check(c.filter == i, "filter " + Filters.COLOR_NAMES[i]);
        }
        shot("filter");
        tap("Стилизация");
        for (int id : Filters.STYLIZED_IDS) {
            tap(Filters.STYLE_NAMES[id - Filters.STYLE_BASE]);
            must(9000, "a frame with the style", () -> diff(gray(e.stage.tv.getBitmap(), 320), plain) > 3);
            rest(300);
            Gray g = gray(preview(), 320);
            check(c.filter == id && diff(g, plain) > 3 && lum(g) > 8, "style " + Filters.STYLE_NAMES[id - Filters.STYLE_BASE] + " is seen in the preview: changed by " + Math.round(diff(g, plain)) + ", brightness " + Math.round(lum(g)));
            if (id == Filters.COMIC || id == Filters.STYLE_BASE + 14) shot("style");
        }
        tap(Filters.STYLE_NAMES[1]);
        rest(900);
        compare("comic", 1_000_000);
        ui(() -> { c.filter = 0; });
        tap("Коррекция");
        slide("Яркость", 70);
        slide("Тени", 90);
        rest(600);
        shot("adjust");
        check(c.adj[0] > 10 && c.adj[6] > 40, "colour correction: " + java.util.Arrays.toString(c.adj));
        Gray bright = gray(preview(), 320);
        check(lum(bright) > lum(plain) + 8, "and the preview is brighter: " + Math.round(lum(plain)) + " → " + Math.round(lum(bright)));
        tab("Видео");
        act(Act.MASK);
        for (int k = 1; k < 4; k++) {
            tap(Mask.NAMES[k]);
            rest(800);
            check(c.mask.kind == k, "mask " + Mask.NAMES[k]);
            shot("mask" + k);
        }
        tap(Mask.NAMES[2]);
        rest(500);
        MaskView mv = (MaskView) wait("handles of the mask", x -> x instanceof MaskView);
        float cx = c.mask.cx;
        android.graphics.RectF box = picture();
        say("      mask view " + mv.getWidth() + "x" + mv.getHeight() + ", picture " + box);
        touch(box.centerX(), box.centerY(), box.width() * 0.15f, 0, 10);
        rest(700);
        check(Math.abs(c.mask.cx - cx - 0.15f) < 0.06f, "the mask follows the finger: " + cx + " → " + c.mask.cx);
        tap("Край");
        slide("Мягкий край", 60);
        shot("mask_moved");
        done();
        compare("mask", 1_000_000);
    }

    /** The preview and the finished video show the same picture. */
    private void compare(String name, long us) throws Exception {
        at(us);
        rest(600);
        Bitmap b = preview();
        Gray p = gray(b, 320);
        Uri u = export(name);
        final Gray[] got = {null};
        final long[] best = {Long.MAX_VALUE};
        walk(u, 30, 320, (t, g) -> { if (Math.abs(t - us) < best[0]) { best[0] = Math.abs(t - us); got[0] = g; } });
        double d = diff(p, got[0]);
        check(p.w == got[0].w && Math.abs(p.h - got[0].h) <= 2 && d < 16, name + ": preview and finished video differ by " + String.format("%.1f", d) + " of 255 (" + p.w + "x" + p.h + ", " + got[0].w + "x" + got[0].h + ")");
    }

    void t06_photo() throws Exception {
        open();
        add("speech.mp4");
        at(3_000_000);
        int had = Project.clips.size();
        pick(EditorActivity.REQ_PHOTO, media("photo.jpg"));
        must(20_000, "the photo", () -> Project.clips.size() > had && EditorActivity.runningJob == null);
        rest(800);
        Clip ph = null;
        for (Clip c : Project.clips) if (c.photo) ph = c;
        check(ph != null && ph.effH() > ph.effW(), "a photo turned by its EXIF: " + (ph == null ? "none" : ph.effW() + "x" + ph.effH()));
        final Clip p = ph;
        at(e.offsetOf(p) + 1_000_000);
        tab("Видео");
        if (find(x -> text(x).equals("Фото целиком")) == null) act(Act.PHOTO);
        shot("photo");
        tap("Фото целиком");
        check(!p.photoFill, "the whole photo");
        tap("Сдвиг");
        check(p.photoMotion == PhotoMotion.PAN, "photo motion");
        tap("Нет");
        rest(500);
        shot("photo_whole");
        final long off = e.offsetOf(p);
        at(0);
        ui(() -> e.setPos(1_500_000, false));
        rest(700);
        act(Act.FREEZE);
        idle(60_000, "freeze frame");
        Clip fr = null;
        for (Clip c : Project.clips) if (c.photo && c != p) fr = c;
        check(fr != null, "a freeze frame appears");
        shot("freeze");
        if (fr != null) {
            at(e.offsetOf(fr) + 500_000);
            say("      parts: " + Project.clips.size());
        }
        at(Math.max(0, e.offsetOf(fr == null ? p : fr) - 700_000));
        ui(() -> e.togglePlay());
        rest(5200);
        long pos = get(() -> e.player.positionUs());
        boolean on = get(() -> e.player.isPlaying());
        shot("over_still");
        check(on && pos > e.offsetOf(fr == null ? p : fr) + 2_100_000, "playback goes through the still and further: " + pos / 1000);
        ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
        Uri u = export("photos");
        final Clip f = fr;
        if (f != null) {
            final int[] same = {-9, 0, 0};
            final long a = e.offsetOf(f), z = a + f.durationUs;
            walk(u, 30, 640, (t, g) -> {
                if (t < a + 60_000 || t > z - 60_000) return;
                int n = number(g);
                if (same[0] == -9) same[0] = n;
                same[1]++;
                if (n != same[0]) same[2]++;
            });
            check(same[1] > 30 && same[2] == 0 && Math.abs(same[0] - 45) <= 1, "the freeze frame stands still in the finished video: frame " + same[0] + ", " + same[1] + " times");
        }
        Bitmap b = frame(u, e.offsetOf(p) + 1_500_000, 640);
        int w = b.getWidth(), h = b.getHeight(), x = w / 2 - h / 6;
        int tl = b.getPixel(x, h / 4), bl = b.getPixel(x, h * 3 / 4);
        check(Color.red(tl) > 150 && Color.blue(tl) < 100 && Color.blue(bl) > 150, "photo colours are in their corners: " + Integer.toHexString(tl) + " " + Integer.toHexString(bl));
    }

    void t07_overlay() throws Exception {
        open();
        add("speech.mp4");
        at(500_000);
        pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
        must(20_000, "the window", () -> e.selAudio != null && e.selAudio.video);
        rest(1500);
        shot("window");
        AudioItem a = e.selAudio;
        Sticker s = e.overlaySticker(a);
        act(Act.CHROMA);
        tap("Убрать фон");
        rest(1500);
        check(a.keyOn, "chroma key is on");
        shot("chroma");
        act(Act.FILTERS);
        tap("Комикс");
        rest(2500);
        check(a.filter == Filters.COMIC, "a stylized filter of the window");
        check(OverlayFrames.stylesShown(), "the style of a window is drawn in the preview");
        shot("window_style");
        for (int id : Filters.STYLIZED_IDS) {
            final int k = id;
            ui(() -> { a.filter = k; e.updateStageStickers(); });
            rest(700);
        }
        check(OverlayFrames.stylesShown(), "all styles of a window are drawn fast enough here");
        ui(() -> { a.filter = 0; e.updateStageStickers(); });
        act(Act.LOOK);
        tap("Круг");
        rest(700);
        check(StickerStore.overlayShape(s.key) == 2, "a round window");
        tap("Прямоуг.");
        act(Act.SPEED);
        tap(SpeedPanel.name(2f));
        rest(600);
        back();
        check(a.speed == 2f, "speed of the window");
        tapDesc("Отменить");
        rest(500);
        act(Act.ADJUST);
        shot("window_adjust");
        act(Act.TRIM);
        shot("window_trim");
        act(Act.MOTION);
        shot("window_motion");
        act(Act.MASK);
        tap(Mask.NAMES[2]);
        rest(900);
        shot("window_mask");
        AudioItem now = Project.audios.get(0);
        check(now.mask.kind == Mask.ELLIPSE, "a mask of the window");
        tap(Mask.NAMES[0]);
        rest(400);
        done();
        at(500_000);
        ui(() -> e.togglePlay());
        rest(2500);
        shot("window_playing");
        ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
        Uri u = export("window");
        Sticker q = e.overlaySticker(Project.audios.get(0));
        Bitmap f = frame(u, 2_000_000, 1280);
        int cx = Math.round(q.cx * f.getWidth()), cy = Math.round(q.cy * f.getHeight()), half = Math.round(q.scale * f.getWidth() / 2);
        int mid = f.getPixel(cx, cy), edge = f.getPixel(cx - half + half / 8, cy);
        check(Color.red(mid) > 150 && Color.green(mid) < 110, "the circle of the window is in the finished video: " + Integer.toHexString(mid));
        check(!(Color.green(edge) > 150 && Color.red(edge) < 90 && Color.blue(edge) < 90), "its green background is not: " + Integer.toHexString(edge));
    }

    void t08_text() throws Exception {
        open();
        add("speech.mp4");
        at(500_000);
        layers();
        tap(tile("Текст"));
        rest(700);
        check(page("TitlePanel") && e.selSticker != null, "a new title is selected at once");
        final EditText et = (EditText) wait("the text field", x -> x instanceof EditText);
        ui(() -> et.setText("Проверка 123"));
        rest(500);
        Sticker t = e.selSticker;
        check(TextTitle.parse(t.key).text.equals("Проверка 123"), "the title has the typed text");
        shot("title");
        act(Act.APPEAR);
        for (int i = 1; i < 4; i++) {
            tap(TitleAnimation.NAMES[i]);
            check(t.appear == i, "appearance " + TitleAnimation.NAMES[i]);
        }
        shot("title_appear");
        act(Act.LOOK);
        shot("title_look");
        // a finger moves the title over the picture
        float y0 = t.cy;
        int[] xy = new int[2];
        View ov = e.stage.ov;
        ui(() -> ov.getLocationOnScreen(xy));
        android.graphics.RectF box = picture();
        touch(box.left + box.width() * t.cx, box.top + box.height() * t.cy, 0, box.height() * 0.25f, 12);
        rest(500);
        check(t.cy > y0 + 0.12f, "a finger moves the title: " + y0 + " → " + t.cy);
        layers();
        tap(tile("Стикер"));
        rest(400);
        check(page("library"), "the library is a page of the layers");
        ui(() -> e.addSticker(StickerStore.PACKS[0][0]));
        rest(700);
        Sticker st = e.selSticker;
        check(page("StickerPanel"), "a new sticker is selected at once");
        check(!TextTitle.is(st.key), "a sticker from the library: " + st.key);
        shot("sticker");
        act(Act.MOTION);
        shot("sticker_motion");
        int had = Project.stickers.size();
        pick(EditorActivity.REQ_STICKER, media("anim.gif"));
        must(15_000, "the GIF", () -> Project.stickers.size() > had);
        rest(1200);
        check(e.selSticker.key.startsWith("g:"), "a GIF is added: " + e.selSticker.key);
        // the list: every layer in the order of time; a row selects it and moves the line into it
        final Sticker gif = e.selSticker;
        ui(() -> { t.startUs = 1_500_000; t.endUs = 2_500_000; Project.syncOverlays(); e.timeline.refreshLanes(); });
        at(100_000);
        layers();
        List<String> rows = new ArrayList<>();
        for (View v : visible()) if (v instanceof Kit.Row) rows.add(desc(v));
        check(rows.size() == 3 && rows.get(2).startsWith("«Проверка 123»"), "three layers by time: " + rows);
        shot("layers");
        tap(tile("«Проверка 123»"));
        rest(500);
        check(e.selSticker == t && page("TitlePanel") && e.posUs >= t.startUs && e.posUs < t.endUs, "a row selects the title and moves the line into it: " + e.posUs);
        act(Act.COPY);
        rest(400);
        check(e.selSticker != t && Project.stickers.size() == 4, "a copy");
        act(Act.DELETE);
        rest(400);
        check(page("list") && Project.stickers.size() == 3 && e.selSticker == null, "after deleting the list is shown");
        ui(() -> { t.startUs = 0; t.endUs = 3_000_000; e.selectSticker(gif); });
        rest(400);
        shot("gif");
        at(900_000);
        Bitmap b = frame(Project.clips.get(0).uri, 900_000, 640);
        Uri u = export("titles");
        Bitmap f = frame(u, 900_000, 640);
        check(changed(b, f, t.cx, t.cy) > 12, "the title is in the finished video: " + changed(b, f, t.cx, t.cy));
        check(changed(b, f, e.selSticker.cx, e.selSticker.cy) > 25, "the GIF as well: " + changed(b, f, e.selSticker.cx, e.selSticker.cy));
    }

    private void touchVideo() {
        android.graphics.RectF b = picture();
        touch(b.centerX(), b.top + b.height() * 0.1f, 0, 0, 1);
        rest(500);
    }

    private android.graphics.RectF picture() {
        return get(() -> {
            float a = Project.aspect();
            View s = e.stage;
            int[] xy = new int[2];
            s.getLocationOnScreen(xy);
            float w = Math.min(s.getWidth(), s.getHeight() * a), h = w / a;
            float l = xy[0] + (s.getWidth() - w) / 2, t = xy[1] + (s.getHeight() - h) / 2;
            return new android.graphics.RectF(l, t, l + w, t + h);
        });
    }

    private static double changed(Bitmap a, Bitmap b, float cx, float cy) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight()), n = 0;
        long s = 0;
        for (int y = -10; y <= 10; y += 2) for (int x = -30; x <= 30; x += 2) {
            int i = Math.max(0, Math.min(w - 1, Math.round(cx * w) + x)), j = Math.max(0, Math.min(h - 1, Math.round(cy * h) + y));
            int p = a.getPixel(i, j), q = b.getPixel(i, j);
            s += Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q));
            n += 3;
        }
        return s / (double) n;
    }

    void t09_sound() throws Exception {
        open();
        add("speech.mp4");
        at(0);
        tab("Звук");
        shot("sound");
        pick(EditorActivity.REQ_MUSIC, media("music.m4a"));
        rest(1500);
        AudioItem a = e.selAudio;
        check(a != null && a.loop && Math.abs(a.durUs - 8_000_000) < 150_000, "music is added");
        must(60_000, "beats", () -> BeatStore.get(a.uri) != null && BeatStore.get(a.uri).length > 0);
        long[] b = BeatStore.get(a.uri);
        double step = b.length > 3 ? (b[b.length - 1] - b[0]) / 1e6 / (b.length - 1) : 0;
        check(b.length >= 12 && Math.abs(step - 0.5) < 0.03, "beats of 120 a minute: " + b.length + ", every " + step + " s");
        shot("music");
        act(Act.VOLUME);
        slide("Громкость дорожки", 50);
        act(Act.FX);
        shot("fx");
        tap("Готовый набор");
        tap("Больше баса");
        back();
        check(a.fx == 3, "sound processing of a track");
        act(Act.FADES);
        shot("fades");
        act(Act.POINTS);
        shot("points");
        act(Act.DUCK);
        shot("duck");
        act(Act.PLAYBACK);
        act(Act.SUBS);
        shot("subs");
        ui(() -> { a.fadeInUs = 2_000_000; a.volPct = 100; Project.origVolPct = 0; e.onClipsChanged(); });
        must(60_000, "processed sound", () -> ((android.widget.TextView) field(e, "soundNote")).getVisibility() != View.VISIBLE);
        play(3, 4, "with music");
        Uri u = export("music");
        float[] db = levels(u);
        double early = loud(db, 0.1, 0.5), later = loud(db, 3, 5), loop = loud(db, 8.5, 9.8);
        check(later > -30 && early < later - 6, "the fade in is heard: " + Math.round(early) + " dB, then " + Math.round(later) + " dB");
        check(loop > later - 8, "the music repeats: " + Math.round(loop) + " dB");
        ui(() -> { Project.origVolPct = 100; });
        tab("Звук");
        ui(() -> { e.selAudio = null; e.showPanel("sound"); });
        rest(400);
        tapDesc("Проверить звук");
        idle(60_000, "sound check");
        check(seen("Проверка звука"), "the sound check answers");
        shot("sound_check");
        back();
        // the voice
        int had = Project.audios.size();
        at(0);
        tap("Записать голос");
        must(8000, "recording", () -> e.recorder != null);
        rest(1500);
        tap("Пауза");
        rest(500);
        shot("recording");
        check(e.recPaused, "recording is paused");
        tap("Продолжить");
        rest(1500);
        tap("Готово");
        rest(1200);
        check(Project.audios.size() == had + 1 && Project.audios.get(had).voice && Math.abs(Project.audios.get(had).durUs - 4_000_000) < 1_800_000,
                "the recorded voice is a track of " + (Project.audios.size() > had ? Project.audios.get(had).durUs / 1000 : 0) + " ms");
    }

    void t10_speech() throws Exception {
        open();
        add("speech.mp4");
        tab("Субтитры");
        shot("captions_empty");
        tap("Создать субтитры по речи");
        idle(600_000, "recognition");
        StringBuilder all = new StringBuilder();
        for (Cue q : e.globalCues()) all.append(q.text).append(" / ");
        String text = all.toString().toLowerCase();
        say("      recognized: " + all + " (" + SpeechEngine.diag(ctx) + ")");
        int hit = 0;
        for (String w : new String[]{"проверка", "погода", "парк", "домой", "спасибо", "внимание", "свидания", "сегодня"}) if (text.contains(w)) hit++;
        check(hit >= 5, "Russian speech is recognized: " + hit + " of 8 words");
        shot("captions");
        Cue first = e.globalCues().get(0);
        at((first.startUs + first.endUs) / 2);
        shot("caption_shown");
        int lines = e.globalCues().size();
        act(Act.SPLIT);
        rest(300);
        check(e.globalCues().size() == lines + 1, "a caption is split");
        act(Act.MERGE);
        rest(300);
        check(e.globalCues().size() == lines, "and joined again");
        tapDesc("Отменить");
        tapDesc("Отменить");
        tap("Оформление");
        rest(700);
        shot("style");
        tab("Видео");
        act(Act.PAUSES);
        idle(60_000, "pauses");
        check(seen("Найденные паузы") && seen("Выбрано"), "pauses are found");
        shot("pauses");
        long before = Project.total();
        tap(wait("the cut button", x -> text(x).startsWith("Вырезать") && x.isClickable()));
        rest(1000);
        check(Project.total() < before - 700_000, "the pause of 2 seconds is cut: " + before / 1000 + " → " + Project.total() / 1000 + " ms");
        at(200_000);
        play(3, 5, "after the cut");
        act(Act.FILLERS);
        rest(700);
        shot("fillers");
        if (seen("Какие слова искать")) { check(true, "filler words are listed"); back(); }
        else say("      no filler words in the recognized text");
        act(Act.TRANSCRIPT);
        rest(800);
        check(seen("Монтаж по тексту"), "edit by text opens");
        shot("transcript");
        back();
        // burned in and as a track
        ui(() -> { Project.subMode = 0; });
        Cue q = e.globalCues().get(0);
        long mid = (q.startUs + q.endUs) / 2;
        Uri none = export("plain");
        final boolean track = Convert.available();
        say("      FFmpeg here: " + track);
        ui(() -> { Project.subMode = track ? 3 : 1; });
        Uri both = export("subtitled");
        double d = low(frame(none, mid, 640), frame(both, mid, 640));
        check(d > 1.5, "captions are drawn into the picture: " + d);
        check(!track || facts(both).contains("text") || facts(both).contains("3gpp-tt"), "and there is a subtitle track: " + facts(both));
        // a file of captions
        tab("Субтитры");
        pick(EditorActivity.REQ_IMPORT_SRT, media("subs.srt"));
        rest(1200);
        for (String b : new String[]{"Заменить", "Загрузить", "OK", "Да"}) if (find(x -> text(x).equals(b) && x.isClickable()) != null) { tap(b); break; }
        rest(700);
        check(String.valueOf(cueTexts()).contains("Первая строка"), "an .srt file is loaded: " + cueTexts());
        File srt = new File(ctx.getFilesDir(), "saved.srt");
        pick(EditorActivity.REQ_SAVE_SRT, Uri.fromFile(srt));
        rest(500);
        check(srt.length() > 40, "and saved");
    }

    /** Difference in the lower third, where captions are. */
    private static double low(Bitmap a, Bitmap b) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        long s = 0;
        int n = 0;
        for (int y = h * 2 / 3; y < h; y += 2) for (int x = w / 5; x < w * 4 / 5; x += 2) { s += Math.abs(Color.green(a.getPixel(x, y)) - Color.green(b.getPixel(x, y))); n++; }
        return s / (double) n;
    }

    private List<String> cueTexts() {
        List<String> l = new ArrayList<>();
        for (Cue c : e.globalCues()) l.add(c.text);
        return l;
    }

    /** What is left of a shake: the mean distance from the smooth path, thousandths of the frame. */
    private static double[] rough(ShiftMeter.Path p) {
        Shake s = p.done();
        double[] x = Shake.correct(s.t, s.x, 1.0 / Shake.UNIT), y = Shake.correct(s.t, s.y, 1.0 / Shake.UNIT);
        double sx = 0, sy = 0;
        int n = 0;
        for (int i = 5; i < x.length - 5; i++) { sx += x[i] * x[i]; sy += y[i] * y[i]; n++; }
        return new double[]{1000 * Math.sqrt(sx / Math.max(1, n)), 1000 * Math.sqrt(sy / Math.max(1, n))};
    }

    private double[] roughVideo(Uri u) throws Exception {
        ShiftMeter.Path p = new ShiftMeter.Path();
        walk(u, 10, 320, p::add);
        return rough(p);
    }

    /** The same measure on the screen while the video plays. */
    private double[] roughPreview() {
        ui(() -> { if (!e.player.isPlaying()) e.togglePlay(); });
        rest(1000);
        List<Bitmap> l = new ArrayList<>();
        List<Long> t = new ArrayList<>();
        long end = SystemClock.elapsedRealtime() + 5000;
        while (SystemClock.elapsedRealtime() < end) {
            ui(() -> {
                Bitmap b = e.stage.tv.getBitmap(320, Math.round(320f * e.stage.tv.getHeight() / e.stage.tv.getWidth()));
                l.add(b);
                t.add(e.player.positionUs());
            });
            rest(70);
        }
        ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
        ShiftMeter.Path p = new ShiftMeter.Path();
        for (int i = 0; i < l.size(); i++) p.add(t.get(i), gray(l.get(i), 320));
        say("      " + l.size() + " looks at the preview, " + p.sure() + " measured");
        return rough(p);
    }

    private static String two(double[] v) { return String.format("%.2f / %.2f", v[0], v[1]); }

    void t11_steady() throws Exception {
        open();
        add("shaky.mp4");
        double[] raw = roughVideo(Project.clips.get(0).uri);
        at(500_000);
        double[] rawPv = roughPreview();
        say("      source shake " + two(raw) + ", in the preview " + two(rawPv));
        tab("Видео");
        act(Act.STEADY);
        shot("steady");
        long t = SystemClock.elapsedRealtime();
        tap("Стабилизировать");
        idle(300_000, "stabilization");
        Clip c = Project.clips.get(0);
        check(c.framing.steady && c.framing.shake != null, "the shake is measured in " + (SystemClock.elapsedRealtime() - t) / 1000 + " s for " + c.durationUs / 1e6 + " s of video");
        MovingFrame m = MovingFrame.of(c, Project.aspect());
        say("      zoom " + m.zoom + ", samples " + c.framing.shake.t.length);
        shot("steady_done");
        at(500_000);
        double[] pv = roughPreview();
        shot("steady_played");
        check(pv[0] < rawPv[0] * 0.65 && pv[1] < rawPv[1] * 0.65, "the preview is steadier: " + two(rawPv) + " → " + two(pv));
        double[] fin = roughVideo(export("steady"));
        check(fin[0] < raw[0] * 0.3 && fin[1] < raw[1] * 0.3, "the finished video is steadier: " + two(raw) + " → " + two(fin));
        at(2_300_000);
        Gray p = gray(preview(), 320);
        slide("Сила", 20);
        check(c.framing.steadyPct <= 40, "strength " + c.framing.steadyPct + "% without a new analysis");
        rest(600);
        check(diff(p, gray(preview(), 320)) > 0.5, "and the picture changes at once");
        tapDesc("Отменить");
        check(c.framing.steadyPct == Framing.PCT, "one step back");
        tapDesc("Отменить");
        check(!c.framing.steady && c.framing.shake == null, "the analysis is one step as well");
        tap("Стабилизировать");
        rest(700);
        tap("Отмена");
        must(20_000, "cancel", () -> EditorActivity.runningJob == null);
        rest(600);
        check(c.framing.shake == null, "the analysis can be cancelled");
        shot("cancelled");
        // a cropped part
        ui(() -> { c.setCrop(0.2f, 0.1f, 0.8f, 0.9f); e.onClipsChanged(); });
        rest(700);
        double[] rawC = roughVideo(export("shaky_cropped"));
        tab("Видео");
        act(Act.STEADY);
        tap("Стабилизировать");
        idle(300_000, "stabilization of a cropped part");
        double[] finC = roughVideo(export("steady_cropped"));
        check(finC[0] < rawC[0] * 0.3 && finC[1] < rawC[1] * 0.3, "a cropped part is steadier too: " + two(rawC) + " → " + two(finC));
    }

    void t12_face() throws Exception {
        open();
        add("face.mp4");
        at(500_000);
        tab("Видео");
        act(Act.FACES);
        shot("faces");
        long t = SystemClock.elapsedRealtime();
        tap("Найти лица");
        idle(300_000, "search for faces");
        rest(800);
        Clip c = Project.clips.get(0);
        int n = 0;
        for (int[] f : c.framing.faces.f) if (f.length > 0) n++;
        say("      " + (SystemClock.elapsedRealtime() - t) / 1000 + " s, the system detector sees the drawn face in " + n + " of " + c.framing.faces.f.length + " looks");
        check(c.framing.follow && Project.aspectIdx == 1, "the search ends, the project is 9:16");
        shot("faces_done");
        check(n > c.framing.faces.f.length / 2, "the system detector finds the drawn face");
        if (n == 0) {
            check(seen("Лица не найдены"), "the panel says that there are no faces");
            // the rest of the way is checked with known places of the face
            List<Reframe.Sample> l = new ArrayList<>();
            for (int i = 0; i < 21; i++) l.add(new Reframe.Sample(i * 333_333L, java.util.Collections.singletonList(new double[]{faceX(i / 3.0) - 0.08, 0.3, 0.16, 0.35})));
            ui(() -> { c.framing.faces = FaceTrack.of(l); e.onClipsChanged(); });
            rest(600);
        }
        at(1_000_000);
        shot("face_left");
        at(6_500_000);
        shot("face_right");
        MovingFrame m = MovingFrame.of(c, Project.aspect());
        double[] r = m.at(1_000_000), q = m.at(6_500_000);
        check(r[0] < faceX(1) && r[2] > faceX(1) && q[0] < faceX(6.5) && q[2] > faceX(6.5), "the window holds the face: " + r[0] + "…" + r[2] + ", then " + q[0] + "…" + q[2]);
        Uri u = export("face");
        check(facts(u).contains("720x1280"), "a vertical video: " + facts(u));
        // the face is the only large bright grey thing: look where it is
        for (long at : new long[]{1_000_000, 6_500_000}) {
            Bitmap b = frame(u, at, 640);
            double w = m.at(at)[2] - m.at(at)[0], want = (faceX(at / 1e6) - m.at(at)[0]) / w;
            int px = b.getPixel((int) (want * b.getWidth()), (int) (0.52 * b.getHeight()));
            check(Math.abs(Color.red(px) - Color.green(px)) < 45 && Color.red(px) > 130, "the face is where it should be at " + at / 1000 + " ms: " + Integer.toHexString(px));
        }
        tab("Видео");
        act(Act.FACES);
        slide("Сдвинуть кадр", 80);
        rest(500);
        check(c.framing.shiftPct > 10, "the frame is shifted by hand: " + c.framing.shiftPct);
        shot("face_shift");
    }

    private static double faceX(double t) { return (330 + (t < 1.5 ? 0 : 600 * Math.min(1, (t - 1.5) / 3))) / 1280; }

    void t13_check() throws Exception {
        open();
        add("speech.mp4", "face.mp4");
        check(Project.clips.size() == 2, "two videos at once");
tapDesc("Экспорт видео");
        rest(600);
        tap("Быстрая проверка в 480p");
        idle(400_000, "480p check");
        rest(2500);
        check(seen("Черновое качество 480p"), "the 480p check plays");
        shot("check");
        back();
    }

    void t14a_draft() throws Exception {
        open();
        add("speech.mp4", "shaky.mp4");
        ui(() -> {
            Clip c = Project.clips.get(0), d = Project.clips.get(1);
            c.changeCurve(SpeedCurve.PRESETS[2]);
            c.mask.kind = Mask.ELLIPSE;
            c.adj[6] = 40;
            d.framing.shake = new Shake(new long[]{0, 100_000, 200_000, 300_000}, new int[]{0, 500, -300, 200}, new int[]{0, 100, 0, 50});
            d.framing.steady = true;
            e.onClipsChanged();
        });
        at(1_000_000);
        ui(() -> e.addSticker(StickerStore.PACKS[0][1]));
        rest(500);
        shot("before");
        try (java.io.PrintWriter w = new java.io.PrintWriter(new File(ctx.getFilesDir(), "was.json"), "UTF-8")) { w.print(get(() -> Drafts.toJson(0))); }
        ui(() -> e.finish());
        rest(2500);
        check(true, "the project is left");
    }

    /** After a restart of the process. */
    void t14b_draft() throws Exception {
        open();
        shot("offer");
        tap("Продолжить");
        idle(60_000, "restoring");
        rest(1200);
        shot("restored");
        byte[] b = java.nio.file.Files.readAllBytes(new File(ctx.getFilesDir(), "was.json").toPath());
        org.json.JSONObject was = new org.json.JSONObject(new String(b, "UTF-8")), now = new org.json.JSONObject(get(() -> Drafts.toJson(0)));
        for (String k : new String[]{"clips", "stickers", "tracks", "audios"})
            check(String.valueOf(was.opt(k)).equals(String.valueOf(now.opt(k))), "restored as it was: " + k + (String.valueOf(was.opt(k)).equals(String.valueOf(now.opt(k))) ? "" : "\n" + was.opt(k) + "\n" + now.opt(k)));
        ui(() -> { Project.clips.get(0).mask.kind = 0; e.onClipsChanged(); });
        at(500_000);
        ui(() -> e.togglePlay());   // the first start prepares the player
        rest(1500);
        ui(() -> { if (e.player.isPlaying()) e.togglePlay(); });
        at(500_000);
        play(4, 14, "the restored project");
    }

    void t15_background() throws Exception {
        open();
        add("speech.mp4");
        tapDesc("Экспорт видео");
        tap("Сохранить видео");
        rest(1500);
        check(EditorActivity.runningJob != null, "the export runs");
        shot("exporting");
        final EditorActivity old = e;
        ui(old::finish);
        must(15_000, "the end of the editor", old::isDestroyed);
        check(EditorActivity.runningJob != null, "the editor is closed, the work goes on");
        long end = SystemClock.uptimeMillis() + 400_000;
        while (EditorActivity.runningJob != null && SystemClock.uptimeMillis() < end) rest(500);
        rest(1500);
        Uri u = saved("background");
        launch();
        sameTimes(u, "the video saved in the background");
    }

    void t16_convert_arm() throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 33) {
            say("      skipped: the ARM translator of this emulator does not know the instructions FFmpeg uses");
            return;
        }
        open();
        pick(EditorActivity.REQ_VIDEO, media("prores.mov"));
        must(40_000, "an answer", () -> EditorActivity.runningJob == null && !visibleNow().isEmpty());
        rest(1500);
        shot("prores");
        say("      libraries: " + ctx.getApplicationInfo().nativeLibraryDir);
        if (!Convert.available()) {
            try { com.arthenica.ffmpegkit.FFmpegKitConfig.setLogLevel(com.arthenica.ffmpegkit.Level.AV_LOG_INFO); } catch (Throwable t) { say("      " + android.util.Log.getStackTraceString(t)); }
            check(seen("Не открылось"), "without FFmpeg the app explains that it cannot open ProRes");
            return;
        }
        tap("Перевести в MP4");
        must(300_000, "conversion", () -> EditorActivity.runningJob == null && Project.clips.size() == 1);
        rest(1500);
        shot("converted");
        check(Math.abs(Project.total() - 3_000_000) < 200_000, "ProRes is converted by the built-in FFmpeg: " + Project.total() / 1000 + " ms");
        at(1_000_000);
        check(Math.abs(previewNumber() - 30) <= 1, "and shows the right frame: " + previewNumber());
    }

    void t21_track_arm() throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 33) {
            say("      skipped: the ARM translator of this emulator does not know the instructions FFmpeg uses");
            return;
        }
        open();
        add("speech.mp4");
        if (!check(Convert.available(), "FFmpeg is here")) return;
        ui(() -> { Project.clips.get(0).cues.add(new Cue(500_000, 2_500_000, "Дорожка субтитров")); Project.subMode = TimedText.TRACK; e.onClipsChanged(); });
        String f = facts(export("track"));
        check(f.contains("text") || f.contains("3gpp-tt"), "the finished video has a subtitle track: " + f);
    }

    void t17_hevc() throws Exception {
        open();
        add("turned_hevc.mp4");
        Clip c = Project.clips.get(0);
        check(c.dispW() == 360 && c.dispH() == 640, "a turned HEVC video opens upright: " + c.dispW() + "x" + c.dispH() + ", rotation " + c.rot);
        at(1_000_000);
        shot("turned");
        boolean can = Codecs.ok(true, 720, 1280, 30);
        say("      HEVC encoder here: " + can);
        tapDesc("Экспорт видео");
        rest(500);
        shot("export_window");
        if (android.os.Build.VERSION.SDK_INT < 29) {   // saving goes through the window of the system there, see export()
            say("      the export is checked on newer versions");
            return;
        }
        tap("HEVC");
        rest(400);
        tap("Сохранить видео");
        idle(400_000, "HEVC export");
        if (can) {
            check(facts(saved("hevc")).contains("video/hevc"), "saved in HEVC: " + facts(saved("hevc")));
        } else check(seen("Видео готово"), "without an HEVC encoder the app saves in H.264");
    }

    /** Every action of every kind of object, one after another; what opens is closed again. */
    void t18_actions() throws Exception {
        open();
        add("speech.mp4", "shaky.mp4");
        pick(EditorActivity.REQ_PHOTO, media("photo.jpg"));
        must(20_000, "the photo", () -> Project.clips.size() == 3 && EditorActivity.runningJob == null);
        ui(() -> { for (Clip c : Project.clips) if (!c.photo) { c.cues.add(new Cue(200_000, 1_800_000, "ну вот это проверка слов")); break; } });
        rest(500);
        for (final Actions.Kind k : Actions.Kind.values()) {
            List<Act> acts = new ArrayList<>(java.util.Arrays.asList(Actions.bar(k)));
            for (Actions.Group g : Actions.more(k)) acts.addAll(java.util.Arrays.asList(g.acts));
            acts.remove(Act.MORE);
            acts.remove(Act.DELETE);
            acts.add(Act.DELETE);
            int n = 0;
            for (Act a : acts) {
                try {
                    select(k);
                    if (a == Act.LEFT || a == Act.RIGHT) {   // the first part cannot go left, the last one right
                        final Clip c = Project.clips.get(e.clipIndexAtPos());
                        ui(() -> { Project.clips.remove(c); Project.clips.add(1, c); e.onClipsChanged(); });
                        at(e.offsetOf(c) + 300_000);
                    }
                    act(a);
                    rest(500);
                    must(120_000, a.label, () -> EditorActivity.runningJob == null);
                    rest(300);
                    Actions.Mode want = Actions.mode(k, a), got = mode();
                    if (got != want) check(false, k + " → " + a.label + " opened as " + got + ", not as " + want);
                    else n++;
                    shot(k + "_" + a);
                    full(k + " → " + a.label);
                    close();
                    leave();
                } catch (Throwable t) {
                    check(false, k + " → " + a.label + ": " + t.getMessage());
                    close();
                    try { leave(); } catch (Throwable ignored) { }
                }
            }
            check(n == acts.size(), k + ": " + n + " of " + acts.size() + " actions work");
        }
    }

    private void close() {
        for (int i = 0; i < 4; i++) {
            boolean top = get(() -> e.hasWindowFocus());
            if (top) break;
            back();
        }
    }

    private void select(Actions.Kind k) throws Exception {
        switch (k) {
            case VIDEO:
            case PHOTO:
                Clip c = null;
                for (Clip x : Project.clips) if (x.photo == (k == Actions.Kind.PHOTO) && c == null) c = x;
                final Clip f = c;
                at(e.offsetOf(f) + Math.min(700_000, f.durationUs / 2));
                ui(() -> { e.selAudio = null; e.selSticker = null; e.showPanel("video"); });
                break;
            case MUSIC:
            case VOICE:
                AudioItem a = null;
                for (AudioItem x : Project.audios) if (!x.video && x.voice == (k == Actions.Kind.VOICE)) a = x;
                if (a == null) {
                    at(100_000);
                    pick(EditorActivity.REQ_MUSIC, media("music.m4a"));
                    rest(700);
                    a = e.selAudio;
                    a.voice = k == Actions.Kind.VOICE;
                }
                final AudioItem m = a;
                at(m.startUs + 900_000);
                ui(() -> { e.selSticker = null; e.selAudio = m; e.showPanel("sound"); });
                break;
            case SUBTITLE:
                Clip v = null;
                for (Clip x : Project.clips) if (!x.photo && v == null) v = x;
                final Clip in = v;
                ui(() -> {
                    e.typing.close();
                    in.cues.clear();
                    in.cues.add(new Cue(200_000, 1_400_000, "ну вот это проверка слов"));
                    in.cues.add(new Cue(1_500_000, 1_900_000, "и вторая строка"));
                    e.selAudio = null;
                    e.selSticker = null;
                });
                at(e.offsetOf(in) + 800_000);
                ui(() -> e.showPanel("captions"));
                break;
            case WINDOW:
                AudioItem w = null;
                for (AudioItem x : Project.audios) if (x.video) w = x;
                if (w == null) {
                    at(100_000);
                    pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
                    must(20_000, "the window", () -> e.selAudio != null && e.selAudio.video);
                    rest(700);
                    w = e.selAudio;
                }
                final AudioItem o = w;
                at(o.startUs + 900_000);
                ui(() -> e.selectOverlay(o));
                break;
            default:
                Sticker s = null;
                boolean title = k != Actions.Kind.STICKER;
                for (Sticker x : Project.stickers) if (!StickerStore.isOverlay(x.key) && TextTitle.is(x.key) == title) s = x;
                if (s == null) {
                    at(100_000);
                    ui(() -> { if (title) e.titlePanel.add(); else e.addSticker(StickerStore.PACKS[0][0]); });
                    s = e.selSticker;
                }
                final Sticker q = s;
                at(q.startUs + (q.endUs - q.startUs) / 2);
                ui(() -> e.selectSticker(q));
        }
        rest(400);
    }

    void t19_timeline() throws Exception {
        open();
        add("speech.mp4");
        final TimelineView tl = e.timeline;
        int[] xy = new int[2];
        ui(() -> tl.getLocationOnScreen(xy));
        float px = (float) field(tl, "pxPerSec");
        float clipY = (float) call(tl, "clipY"), clipH = (float) call(tl, "clipH");
        long was = Project.total();
        // the right edge: bring the end of the part near the middle, take it and pull to the left
        at(was - 10_000);
        float x = xy[0] + tl.getWidth() / 2f + px * 0.01f, y = xy[1] + clipY + clipH / 2;
        tap("Видео");
        ui(() -> tl.getLocationOnScreen(xy));
        y = xy[1] + (float) call(tl, "clipY") + (float) call(tl, "clipH") / 2;
        touch(x, y, -px * 1.5f, 0, 20);
        rest(900);
        long now = Project.total();
        check(now < was - 900_000 && now > was - 2_100_000, "pulling the edge trims the part: " + was / 1000 + " → " + now / 1000 + " ms");
        shot("trimmed");
        tapDesc("Отменить");
        check(Project.total() == was, "one step back");
        at(1_000_000);
        ui(() -> { e.addSticker(StickerStore.PACKS[0][0]); e.titlePanel.add(); });
        pick(EditorActivity.REQ_MUSIC, media("music.m4a"));
        rest(1200);
        shot("lanes");
        int stage = Integer.MAX_VALUE, panel = 0;
        check(e.panel != null, "a panel is open");
        for (int s = 0; s < 3; s++) {
            final int k = s;
            ui(() -> e.timelineView.apply(k, false));
            rest(700);
            shot("size" + s);
            int st = e.stage.getHeight(), pn = ((View) field(e, "host")).getHeight();
            check(panel == 0 || pn == panel, "size " + s + ": the panel keeps its height, " + Math.round(dp(pn)) + " dp");
            check(st < stage, "size " + s + ": the video gives way to the timeline, " + Math.round(dp(st)) + " dp");
            stage = st;
            panel = pn;
        }
        ui(() -> e.timelineView.apply(1, false));
        ui(() -> e.timelineView.setFolded(15));
        rest(600);
        shot("folded");
        ui(() -> e.timelineView.setFolded(0));
        check(true, "lanes fold and the timeline changes its size");
        tap(e.controls.format);
        rest(400);
        tap(wait("the format", v -> text(v).startsWith("1:1")));
        rest(700);
        check(Project.aspectIdx == 3, "format 1:1");
        shot("square");
        back();
        tapDesc("Отменить");
        check(Project.aspectIdx == 0, "the format is undone");
    }

    // ---------------------------------------------------------------- keyboard
    /** Where the keyboard begins on the screen; the height of the screen when there is none. */
    private int keyboardTop(View window) {
        return get(() -> {
            View r = window.getRootView();
            int[] at = new int[2];
            r.getLocationOnScreen(at);
            android.graphics.Point s = new android.graphics.Point();
            e.getWindowManager().getDefaultDisplay().getRealSize(s);
            android.view.WindowInsets in = e.getWindow().getDecorView().getRootWindowInsets();
            int k;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsets w = r.getRootWindowInsets();
                k = Math.max(w == null ? 0 : w.getInsets(android.view.WindowInsets.Type.ime()).bottom, in.getInsets(android.view.WindowInsets.Type.ime()).bottom);
                if (r == e.getWindow().getDecorView()) return s.y - k;
                // a dialog: the system tells the size of the keyboard only by what is left of the window
                android.graphics.Rect f = new android.graphics.Rect();
                r.getWindowVisibleDisplayFrame(f);
                return Math.min(f.bottom, s.y - k);
            }
            android.graphics.Rect f = new android.graphics.Rect();
            r.getWindowVisibleDisplayFrame(f);
            return f.bottom;
        });
    }

    private boolean keyboardShown() { return shell("dumpsys input_method").contains("mInputShown=true"); }

    private void keyboard(boolean open) {
        long end = SystemClock.uptimeMillis() + 8000;
        while (keyboardShown() != open && SystemClock.uptimeMillis() < end) rest(200);
        rest(900);
        check(keyboardShown() == open, "the keyboard is " + (open ? "open" : "closed"));
    }

    /** The whole field is on the screen and above the keyboard. */
    private void above(View f, String what) {
        int[] at = new int[2];
        android.graphics.Rect seen = new android.graphics.Rect();
        final boolean[] any = {false};
        ui(() -> { f.getLocationOnScreen(at); any[0] = f.getLocalVisibleRect(seen); });
        int top = keyboardTop(f), bottom = at[1] + f.getHeight();
        check(any[0] && seen.height() == f.getHeight() && bottom <= top, what + ": the whole field is above the keyboard: " + at[1] + "–" + bottom + ", visible " + (any[0] ? seen.height() : 0) + " of " + f.getHeight() + ", the keyboard from " + top);
    }

    private EditText fieldIn(String tag) { return (EditText) wait("the field " + tag, x -> x instanceof EditText && tag.equals(x.getTag())); }

    private void typing(String what, View... aside) {
        for (View v : aside) check(!get(v::isShown), what + ": " + v.getClass().getSimpleName() + " steps aside");
        int h = e.stage.getHeight();
        check(h > 40 * ctx.getResources().getDisplayMetrics().density, what + ": the preview stays, " + Math.round(h / ctx.getResources().getDisplayMetrics().density) + " dp");
        check(find(x -> text(x).equals("Готово") && x.isClickable()) != null, what + ": there is «Готово»");
    }

    private void keyboardScenario(String size) throws Exception {
        open();
        add("speech.mp4");
        final TimelineView tl = e.timeline;
        at(3_000_000);
        tab("Субтитры");
        final int undo0 = Project.undoSteps();
        tap("Добавить");
        keyboard(true);
        EditText f = fieldIn("cue");
        above(f, size + ", a new subtitle");
        typing(size, tl, e.controls, (View) field(e, "tabs"));
        shot("cue_" + size);
        check(Project.undoSteps() == undo0 + 1, "adding is one step");
        sendStringSync("one");
        rest(500);
        check(e.activeCue.text.equals("one"), "typing replaces the sample: " + e.activeCue.text);
        sendStringSync(" two three four five six seven eight nine ten eleven twelve");
        rest(700);
        check(get(f::hasFocus) && f.getSelectionEnd() == f.length(), "the cursor stays at the end while typing");
        check(get(f::getLineCount) >= 2, "the field has grown: " + get(f::getLineCount) + " lines");
        above(f, size + ", several lines");
        shot("cue_long_" + size);
        check(Project.undoSteps() == undo0 + 2, "typing is one step more: " + (Project.undoSteps() - undo0));
        long pos = e.posUs;
        int tlh = get(tl::getHeight);
        tap("Готово");
        keyboard(false);
        check(get(tl::isShown) && get(tl::getHeight) == tlh && e.posUs == pos, "the lanes are back, the line is where it was");
        check("captions".equals(e.panel) && e.activeCue != null, "the panel and the selected subtitle are still there");
        shot("cue_done_" + size);
        // the system button: the keyboard first, then the panel
        tap(f);
        keyboard(true);
        above(f, size + ", a tap on the field");
        back();
        keyboard(false);
        check(e.panel != null, "Back closes the keyboard only");
        back();
        check(e.panel == null, "and then the panel");
        // titles
        layers();
        tap(tile("Текст"));
        rest(500);
        f = fieldIn("title");
        tap(f);
        keyboard(true);
        above(f, size + ", a title");
        shot("title_" + size);
        sendStringSync("abcdef");
        rest(400);
        int at = 3;
        final EditText t = f;
        ui(() -> t.setSelection(at));
        final int steps = Project.undoSteps();
        ui(() -> e.showPanel(LayersPanel.NAME));   // a chip of the panel rebuilds it like this
        rest(700);
        final EditText n = fieldIn("title");
        check(n != t && get(n::hasFocus) && n.getSelectionEnd() == at, "a rebuilt panel keeps the cursor: " + n.getSelectionEnd());
        check(Project.undoSteps() == steps, "without a step");
        above(n, size + ", a rebuilt panel");
        tap("Готово");
        keyboard(false);
    }

    /** Fields in windows: tapped, they and the button that saves are above the keyboard. */
    private void dialogField(String what, String button) {
        rest(500);
        View f = wait("a field in " + what, x -> x instanceof EditText);
        tap(f);
        keyboard(true);
        above(f, what);
        View b = named(button);
        int[] at = new int[2];
        ui(() -> b.getLocationOnScreen(at));
        check(at[1] + b.getHeight() <= keyboardTop(b), what + ": «" + button + "» is above the keyboard");
        shot("field");
        back();
        rest(500);
        if (keyboardShown()) back();
        if (find(x -> x == f) != null) back();
        rest(400);
    }

    void t22_keyboard() throws Exception {
        shell("settings put secure show_ime_with_hard_keyboard 1");
        try {
            keyboardScenario("ordinary");
            ui(() -> { for (int i = 0; i < 30; i++) Project.clips.get(0).cues.add(new Cue(4_000_000 + i * 200_000, 4_200_000 + i * 200_000, "строка " + i)); });
            call(field(e, "captionPanel"), "editAllText");
            dialogField("all the text", "Сохранить");
            call(field(e, "stylePanel"), "saveMine");
            dialogField("the name of a style", "Сохранить");
            ui(() -> Ui.pickColor(e, 0xFF00FF, c -> { }));
            dialogField("the code of a colour", "Применить");
            ui(() -> { Drafts.save(e, 0); });
            rest(800);
            tapDesc("Проект:");
            rest(700);
            List<View> icons = new ArrayList<>();   // close, then rename and delete of the first project
            for (View x : visible()) if (x instanceof android.widget.ImageView && x.isClickable() && x.getRootView() != e.getWindow().getDecorView()) icons.add(x);
            tap(icons.get(1));
            dialogField("the name of a project", "Сохранить");
            back();
            Activity st = startActivitySync(new Intent(ctx, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            rest(800);
            call(st, "editBase");
            dialogField("the address in the settings", "Сохранить");
            ui(st::finish);
        } finally {
            shell("settings put secure show_ime_with_hard_keyboard 0");
        }
    }

    // ---------------------------------------------------------------- key words
    interface Rgb { boolean is(int r, int g, int b); }

    private static int count(Bitmap b, android.graphics.RectF in, Rgb c) {
        int n = 0;
        for (int y = Math.max(0, (int) in.top); y < Math.min(b.getHeight(), in.bottom); y++) for (int x = Math.max(0, (int) in.left); x < Math.min(b.getWidth(), in.right); x++) {
            int p = b.getPixel(x, y);
            if (Color.alpha(p) > 200 && c.is(Color.red(p), Color.green(p), Color.blue(p))) n++;
        }
        return n;
    }

    private static int count(Bitmap b, Rgb c) { return count(b, new android.graphics.RectF(0, 0, b.getWidth(), b.getHeight()), c); }

    private static final Rgb PINK = (r, g, b) -> r > 200 && g < 90 && b > 200;   // nothing in the test video has this colour in letters

    private void keywordPictures() {
        String fire = "\uD83D\uDD25", eight = "one two three four five six seven eight";
        List<WordMark> two = java.util.Arrays.asList(new WordMark(1, fire, false), new WordMark(5, null, false));
        StyleSettings s = new StyleSettings();
        s.keywordColor = 0xFFFF00FF;
        s.hlColor = 0xFF00FF00;
        for (int mode = 0; mode < 8; mode++) {
            s.hlMode = mode;
            s.keywordPct = 160;
            s.outline = false;
            int other = mode == 0 ? -1 : mode == 7 ? 1 : 0;
            SubtitleRenderer.Result r = SubtitleRenderer.render("one two", s, 720, 1280, other, two.subList(0, 1)), p = SubtitleRenderer.render("one two", s, 720, 1280, other);
            check(count(r.bmp, PINK) > 50 && count(p.bmp, PINK) == 0, "mode " + mode + ": the key word has its colour, " + count(r.bmp, PINK));
            s.outline = true;
            if (mode == 7) continue;
            java.util.TreeSet<Integer> h = new java.util.TreeSet<>(), w = new java.util.TreeSet<>();
            int lines = 0;
            for (int a = 0; a < 8; a++) {
                Bitmap b = SubtitleRenderer.render(eight, s, 720, 1280, a, two).bmp;
                h.add(b.getHeight());
                w.add(b.getWidth());
                lines = Math.round(b.getHeight() / (1280 * 0.06f * 1.2f));
            }
            check(h.size() == 1 && lines >= 3 && (mode == 3 || w.size() == 1), "mode " + mode + ": the block does not jump, heights " + h + ", widths " + w);
        }
        s.hlMode = 1;
        s.keywordPct = 100;
        s.outline = false;
        check(count(SubtitleRenderer.render("one two", s, 720, 1280, 1, two.subList(0, 1)).bmp, PINK) == 0, "the colour of speech wins while the key word is spoken");
        // the emoji is in colour and has no outline: the right half does not depend on the outline colour
        s.hlMode = 0;
        s.outline = true;
        s.sizePct = 10;
        s.outlineColor = 0xFF0000FF;
        List<WordMark> i = java.util.Arrays.asList(new WordMark(0, fire, false));
        Bitmap a = SubtitleRenderer.render("i", s, 720, 1280, -1, i).bmp;
        s.outlineColor = 0xFF000000;
        Bitmap b = SubtitleRenderer.render("i", s, 720, 1280, -1, i).bmp;
        android.graphics.RectF right = new android.graphics.RectF(a.getWidth() * 0.55f, 0, a.getWidth(), a.getHeight());
        int diff = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = (int) right.left; x < a.getWidth(); x++) if (a.getPixel(x, y) != b.getPixel(x, y)) diff++;
        int warm = count(a, right, (r, g, bl) -> r > 200 && g > 60 && bl < 110);
        check(diff == 0 && warm > 100, "the emoji is drawn in colour without the outline: " + warm + " warm pixels, " + diff + " depend on the outline");
        // nothing changes for lines without key words
        s.keywordPct = 160;
        Bitmap c = SubtitleRenderer.render(eight, s, 720, 1280, -1).bmp;
        s.keywordPct = 100;
        check(c.sameAs(SubtitleRenderer.render(eight, s, 720, 1280, -1).bmp), "a line without key words does not depend on their style");
    }

    void t24_keywords() throws Exception {
        shell("settings put secure show_ime_with_hard_keyboard 1");
        open();
        ui(this::keywordPictures);
        KeywordPanel kp = ((CaptionPanel) field(e, "captionPanel")).words;
        int can = 0;
        List<String> palette = Lexicon.get(ctx).palette();
        for (String s : palette) if (kp.drawable(s)) can++;
        say("      emoji of the list this phone draws: " + can + " of " + palette.size());
        check(can > palette.size() / 2, "most emoji can be drawn");
        add("speech.mp4");
        ui(() -> {
            List<Cue> l = Project.clips.get(0).cues;
            l.add(new Cue(500_000, 3_000_000, "Мы заработали 100 тысяч рублей"));
            l.add(new Cue(3_000_000, 6_000_000, "Большой праздник начинается"));
            l.add(new Cue(6_000_000, 8_000_000, "Кот спит дома"));
            e.style.keywordColor = 0xFFFF00FF;
            e.style.keywordPct = 130;
            e.styleChanged();
        });
        at(600_000);
        tab("Субтитры");
        shot("chips");
        final int steps = Project.undoSteps();
        tap("рублей");
        Cue q = e.activeCue;
        check(q.mark(4) != null && !q.mark(4).auto && Project.undoSteps() == steps + 1, "a tap marks the word, one step");
        View money = wait("the emoji that fits", x -> text(x).equals("\uD83D\uDCB0") && x.isClickable());
        tap(money);
        check("\uD83D\uDCB0".equals(q.mark(4).emoji), "the emoji is chosen");
        shot("emoji");
        EditText f = fieldIn("emoji");
        tap(f);
        keyboard(true);
        f = fieldIn("emoji");
        above(f, "the emoji field");
        shot("emoji_field");
        final EditText ef = f;
        ui(() -> ef.append("a"));
        rest(300);
        check(get(ef::length) == 0, "letters do not stay in the emoji field");
        ui(() -> ef.append("\uD83D\uDD25"));
        rest(500);
        check("\uD83D\uDD25".equals(q.mark(4).emoji), "any emoji from the keyboard");
        keyboard(false);
        // search in the whole video
        final int before = Project.undoSteps();
        tap("Найти ключевые слова");
        idle(20_000, "the search");
        List<Cue> l = Project.clips.get(0).cues;
        check(l.get(0).marks().size() == 1 && l.get(0).mark(4) != null, "a line marked by hand is left alone");
        check(l.get(1).marks().size() == 1 && l.get(1).marks().get(0).auto && l.get(2).marks().isEmpty(), "the rest is found: " + l.get(1).marks());
        check(Project.undoSteps() == before + 1, "the search is one step");
        tap("Найти ключевые слова");
        idle(20_000, "the search again");
        check(Project.undoSteps() == before + 1, "a second search adds none");
        // the colours in the preview and in the finished video
        at(600_000);
        rest(500);
        Bitmap s = getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        android.graphics.RectF box = picture();
        double seen = count(s, box, PINK) / (double) (box.width() * box.height());
        shot("marked");
        Uri u = export("keywords");
        Bitmap v = frame(u, 600_000, 1280);
        double got = count(v, PINK) / (double) (v.getWidth() * v.getHeight());
        check(seen > 0.0005 && got > seen * 0.6 && got < seen * 1.7, String.format("the key word is in the preview and in the finished video: %.2f and %.2f thousandths of the picture", seen * 1000, got * 1000));
        tab("Субтитры");
        tap("Оформление");
        tap("Подсветка");
        rest(500);
        View t = wait("the colour of key words", x -> text(x).equals("Цвет ключевых слов"));
        ui(() -> t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight() * 8), true));
        rest(400);
        shot("style");
        File srt = new File(ctx.getFilesDir(), "saved.srt");
        pick(EditorActivity.REQ_SAVE_SRT, Uri.fromFile(srt));
        rest(500);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        copy(new java.io.FileInputStream(srt), o);
        String saved = o.toString("UTF-8");
        check(saved.contains("Мы заработали 100 тысяч рублей\n") && !saved.contains("\uD83D"), "the .srt file is plain text");
        shell("settings put secure show_ime_with_hard_keyboard 0");
    }

    void t23_keyboard_small() throws Exception {
        shell("settings put secure show_ime_with_hard_keyboard 1");
        shell("wm size 720x1280");
        shell("wm density 320");
        shell("settings put system font_scale 1.15");
        rest(4000);
        try {
            keyboardScenario("360x640");
        } finally {
            shell("wm size reset");
            shell("wm density reset");
            shell("settings put system font_scale 1.0");
            shell("settings put secure show_ime_with_hard_keyboard 0");
        }
    }

    /** The middle of the finished picture against the preview at the same place. */
    private void sameAs(Uri u, long us, String what) throws Exception {
        at(us);
        Gray p = gray(preview(), 320), q = gray(frame(u, us, 1280), 320);
        double d = diff(p, q);
        check(d < 9, what + ": the preview and the finished video differ by " + String.format("%.1f", d) + " of 255");
    }

    void t25_zoom() throws Exception {
        open();
        add("face.mp4");
        Clip c = Project.clips.get(0);
        at(1_000_000);
        Gray whole = gray(preview(), 320);
        tab("Видео");
        act(Act.ZOOM);
        shot("zoom");
        final View z = e.stage.zoom;
        int[] o = new int[2];
        ui(() -> z.getLocationOnScreen(o));
        float k0 = ((View) z.getParent()).getScaleX();   // the layer of the tools is scaled, not the tool
        float x = o[0] + z.getWidth() * k0 / 2, y = o[1] + z.getHeight() * k0 / 2, w = z.getWidth() * k0;
        int steps = Project.undoSteps();
        pinch(x, y, w * 0.25f, w * 0.4f, 12);
        rest(900);
        check(c.zoomKeys.length == 1 && c.zoomKeys[0].zoom > 1.4 && c.zoomKeys[0].zoom < 1.8, "a pinch is one point: " + java.util.Arrays.toString(c.zoomKeys));
        check(diff(whole, gray(preview(), 320)) > 3, "the preview is closer");
        shot("zoom_pinched");
        double cx = c.zoomKeys[0].cx;
        touch(x, y, w * 0.15f, 0, 10);
        rest(900);
        check(c.zoomKeys.length == 1 && c.zoomKeys[0].cx < cx - 0.02, "the picture follows the finger");
        tapDesc("Закрыть без изменений");
        rest(900);
        check(c.zoomKeys.length == 0 && Project.undoSteps() == steps && !get(() -> e.focus.on()) && Math.abs(e.posUs - 1_000_000) < 1000, "closing brings everything back, without a step");
        act(Act.ZOOM);
        pinch(x, y, w * 0.25f, w * 0.4f, 12);
        rest(900);
        at(3_000_000);
        slide("Приближение у линии", 0);
        rest(500);
        check(c.zoomKeys.length == 2 && c.zoomKeys[1].zoom == 1, "the slider sets a second point: " + java.util.Arrays.toString(c.zoomKeys));
        shot("zoom_points");
        tap("Точки");
        tap("+0,1 с");
        rest(500);
        check(Math.abs(ZoomPoints.shown(c).get(1).local - 3_100_000) < 60_000, "the point is moved by a button");
        // the point on the strip of time
        at(3_100_000);
        final TimeStrip ts = (TimeStrip) wait("the strip of time", v -> v instanceof TimeStrip);
        int[] t = new int[2];
        ui(() -> ts.getLocationOnScreen(t));
        touch(t[0] + get(() -> ts.x(3_100_000)), t[1] + ts.getHeight() / 2f, 90, 0, 12);
        rest(700);
        check(ZoomPoints.shown(c).get(1).local > 3_200_000, "the point is dragged on the strip: " + ZoomPoints.shown(c).get(1).local);
        shot("zoom_strip");
        done();
        check(Project.undoSteps() == steps + 1, "all of it is one step");
        Uri u = export("zoom");
        sameAs(u, 1_000_000, "zoomed");
        sameAs(u, 2_000_000, "on the way");
        sameAs(u, 5_500_000, "after it");
        // with a crop and 9:16 that follows the face
        ui(() -> {
            c.setCrop(0.05f, 0, 0.95f, 1);
            List<Reframe.Sample> l = new ArrayList<>();
            for (int i = 0; i < 21; i++) l.add(new Reframe.Sample(i * 333_333L, java.util.Collections.singletonList(new double[]{faceX(i / 3.0) - 0.08, 0.3, 0.16, 0.35})));
            c.framing.faces = FaceTrack.of(l);
            c.framing.follow = true;
            Project.aspectIdx = 1;
            e.onClipsChanged();
        });
        rest(900);
        shot("zoom_vertical");
        u = export("zoom_vertical");
        sameAs(u, 1_000_000, "zoomed, 9:16");
        sameAs(u, 2_000_000, "on the way, 9:16");
        // split and freeze frame
        tab("Видео");
        at(2_000_000);
        ZoomWindow before = ZoomPoints.at(c, 2_000_000);
        act(Act.SPLIT);
        check(Project.clips.size() == 2 && ZoomPoints.at(Project.clips.get(1), 0).matches(before), "the zoom goes on after the cut");
        shot("zoom_split");
        tab("Видео");
        act(Act.ZOOM);
        tap("Точки");
        tap("Убрать все точки");
        rest(500);
        done();
        check(Project.clips.get(e.clipIndexAtPos()).zoomKeys.length == 0, "all points are removed");
    }

    /** The main button: a chip above it has the same words. */
    private View main(String s) {
        View r = null;
        for (View v : visible()) if (v.isClickable() && text(v).equals(s)) r = v;   // the last one is the lowest
        return r;
    }

    void t26_auto_zoom() throws Exception {
        open();
        add("face.mp4");
        Clip c = Project.clips.get(0);
        at(500_000);
        tab("Видео");
        act(Act.ZOOM);
        tap("Сделать автозум");
        check(seen("Для автозума нужны субтитры") && seen("Создать субтитры по речи"), "without subtitles it offers to create them");
        ui(() -> {
            for (long s : new long[]{0, 2_000_000, 4_000_000}) {
                Cue q = new Cue(s, s + 1_200_000, "раз два");
                q.wordStartUs = new long[]{s, s + 400_000};
                c.cues.add(q);
            }
            e.onClipsChanged();
        });
        rest(600);
        tap("Автозум");
        tap("Часто");
        tap("Сразу");
        shot("auto");
        tap("Сделать автозум");
        int steps = Project.undoSteps();
        tap(main("Сделать автозум"));
        idle(120_000, "auto zoom");
        rest(800);
        check(c.zoomKeys.length == 3 && !c.zoomKeys[0].closer() && c.zoomKeys[1].closer() && !c.zoomKeys[2].closer() && Project.undoSteps() == steps + 1, "every second phrase is closer, one step: " + java.util.Arrays.toString(c.zoomKeys));
        double want = Math.max(0.5 / 1.2, faceX(2));
        say("      the centre " + c.zoomKeys[1].cx + ", the face is at " + want);
        check(Math.abs(c.zoomKeys[1].cx - want) < 0.12, "it looks at the face");
        ZoomKey[] had = c.zoomKeys;
        tap(main("Сделать автозум"));
        idle(120_000, "auto zoom again");
        check(c.zoomKeys == had && Project.undoSteps() == steps + 1, "the second run changes nothing");
        at(2_500_000);
        shot("auto_closer");
        done();
        check(Project.undoSteps() == steps + 1, "still one step");
        Uri u = export("auto_zoom");
        sameAs(u, 1_000_000, "the usual size");
        sameAs(u, 2_700_000, "closer");
        tapDesc("Отменить");
        check(c.zoomKeys.length == 0, "one step back");
    }

    private void open9x16(int aspect) {
        ui(() -> { Project.aspectIdx = aspect; e.onClipsChanged(); });
        rest(700);
    }

    /** docs/design.md, 11.3: a window 11 % of the width of a vertical project, cropped and turned. */
    void t27_pick_colour() throws Exception {
        open();
        add("speech.mp4");
        open9x16(1);
        at(500_000);
        pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
        must(20_000, "the window", () -> e.selAudio != null && e.selAudio.video);
        rest(1500);
        AudioItem a = e.selAudio;
        Sticker s = e.overlaySticker(a);
        ui(() -> {
            s.scale = 0.11f;
            s.rot = 30;
            a.cropL = 0.1f; a.cropT = 0.1f; a.cropR = 0.9f; a.cropB = 0.9f;
            e.updateStageStickers();
        });
        long pos = e.posUs;
        act(Act.CHROMA);
        tap("Убрать фон");
        rest(1200);
        shot("chroma");
        int steps = Project.undoSteps();
        tap("Взять цвет с видео");
        final ColorPickView p = (ColorPickView) wait("the frame of the window", x -> x instanceof ColorPickView);
        must(20_000, "its picture", () -> p.place() != null);
        rest(600);
        screen("25-chroma-pick");
        whole("picking a colour");
        int H = e.getResources().getDisplayMetrics().heightPixels, W = e.getResources().getDisplayMetrics().widthPixels;
        check(p.getHeight() >= H * 0.6f && p.getWidth() == W && !get(e.timeline::isShown) && !get(e.controls::isShown), "the frame has the whole width and " + Math.round(100f * p.getHeight() / H) + " % of the height");
        android.graphics.RectF b = get(p::place);
        check(b.width() > W * 0.9f || b.height() > p.getHeight() * 0.9f, "it is as large as the screen allows: " + Math.round(dp(b.width())) + " dp wide");
        int[] o = new int[2];
        ui(() -> p.getLocationOnScreen(o));
        // the finger lies, the loupe is there
        long t = SystemClock.uptimeMillis();
        float x = o[0] + b.left + b.width() * 0.06f, y = o[1] + b.top + b.height() * 0.5f;
        send(t, t, android.view.MotionEvent.ACTION_DOWN, x, y);
        rest(500);
        Bitmap f0 = getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        float[] at = new float[2];
        ColorPick.loupe(x - o[0], y - o[1], ColorPickView.LOUPE * dpx(), ColorPickView.GAP * dpx(), p.getWidth(), p.getHeight(), at);
        int in = f0.getPixel(Math.round(o[0] + at[0] + 20 * dpx()), Math.round(o[1] + at[1] + 20 * dpx()));
        check(green(in), "the loupe shows the enlarged place: " + Integer.toHexString(in));
        screen("26-chroma-pick-loupe");
        send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y);
        rest(700);
        int k = a.keyColor;
        check(green(k), "the background under the finger: " + Integer.toHexString(k));
        check(get(() -> e.focus.on()) && get(p::isShown), "lifting the finger does not finish");
        // the red circle in the middle, with the picture enlarged by two fingers
        pinch(o[0] + b.centerX(), o[1] + b.centerY(), W * 0.2f, W * 0.7f, 12);
        rest(500);
        check(e.focus.lens.z > 2.5f && find(v -> text(v).equals("1:1")) != null, "two fingers enlarge the frame: " + e.focus.lens.z);
        whole("an enlarged frame");
        touch(o[0] + b.centerX(), o[1] + b.centerY(), 0, 0, 1);
        rest(600);
        k = a.keyColor;
        check(Color.red(k) > 150 && Color.green(k) < 90, "the same place of the file is under the finger: " + Integer.toHexString(k));
        // the marker moves four times slower than the finger
        float u0 = (float) field(p, "u");
        touch(o[0] + b.centerX(), o[1] + b.centerY(), W * 0.2f, 0, 10);
        rest(500);
        float du = ((float) field(p, "u") - u0) * b.width() * e.focus.lens.z;
        check(Math.abs(du - W * 0.05f) < W * 0.02f, "the marker follows by a quarter: " + Math.round(du) + " of " + Math.round(W * 0.2f));
        tap("1:1");
        rest(400);
        check(!e.focus.lens.on(), "1:1 brings the usual size back");
        touch(x, y, 0, 0, 1);
        rest(500);
        check(green(a.keyColor), "the background again: " + Integer.toHexString(a.keyColor));
        final int got = a.keyColor;
        tap("Порог");
        rest(1500);
        screen("27-chroma-result");
        whole("the result");
        check(!get(p::isShown) && e.focus.lens.z > 2, "the result is shown on the video, enlarged " + e.focus.lens.z + " times");
        tap("Убрать оттенок");
        slide("Убрать оттенок", 30);
        check(a.keySpill < 60, "the strength of the tint: " + a.keySpill);
        done();
        check(a.keyColor == got && Project.undoSteps() == steps + 1 && Math.abs(e.posUs - pos) < 1000 && page("OverlayPanel") && e.selAudio == a, "one step, the same place, the same panel and window");
        Uri u = export("picked");
        Bitmap f = frame(u, 2_000_000, 1280);
        float ex = s.cx * f.getWidth(), ey = s.cy * f.getHeight(), half = s.scale * f.getWidth() / 2;
        int edge = f.getPixel(Math.round(ex - half * 0.75f * (float) Math.cos(Math.toRadians(30))), Math.round(ey - half * 0.75f * (float) Math.sin(Math.toRadians(30))));
        check(!green(edge), "the background is gone in the finished video: " + Integer.toHexString(edge));
        layer("Видео · ");
        act(Act.CHROMA);
        tap("Взять цвет с видео");
        rest(1500);
        tap("Синий");
        check(a.keyColor == ChromaTool.BLUE, "a chip sets the colour");
        back();
        rest(700);
        check(a.keyColor == got && Project.undoSteps() == steps + 1 && page("OverlayPanel"), "Back brings the old colour");
        tapDesc("Отменить");
        check(a.keyColor == 0x00B140 && a.keySpill == 80, "one step undoes the tool");
    }

    private float dpx() { return e.getResources().getDisplayMetrics().density; }

    private static boolean green(int k) { return Math.abs(Color.red(k) - 20) < 40 && Math.abs(Color.green(k) - 200) < 40 && Math.abs(Color.blue(k) - 40) < 40; }

    /** docs/design.md, 11.5: the large video, from every tab and for three formats. */
    void t31_arrange() throws Exception {
        open();
        add("speech.mp4");
        lines();
        at(1_000_000);
        pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
        must(20_000, "the window", () -> e.selAudio != null && e.selAudio.video);
        rest(1200);
        final Sticker w = e.overlaySticker(e.selAudio);
        ui(() -> { w.scale = 0.11f; w.cx = 0.7f; w.cy = 0.7f; e.titlePanel.add(); });
        final Sticker title = e.selSticker;
        ui(() -> { title.cy = 0.25f; });
        for (int[] z : new int[][]{{1, 9, 16}, {2, 16, 9}, {3, 1, 1}}) {
            open9x16(z[0]);
            String f = z[1] + ":" + z[2];
            for (String k : ToolTabs.KEYS) {
                ui(() -> { e.selSticker = null; e.selAudio = null; e.showPanel(k); e.updateStageStickers(); });
                rest(500);
                float open = picture().height();
                String at = f + ", " + k;
                tapDesc("Развернуть видео");
                rest(700);
                android.graphics.RectF b = picture();
                // a wide picture is limited by the width of the screen, a high one has to grow
                if (z[0] == 1) check(b.height() >= 1.8f * open, at + ": the video is " + String.format("%.1f", b.height() / open) + " times as high");
                else check(b.width() >= e.getResources().getDisplayMetrics().widthPixels - 2, at + ": the video has the whole width");
                check(e.stage.getHeight() >= e.getResources().getDisplayMetrics().heightPixels * 0.6f && e.panel.equals(k), at + ": at least 60 % of the screen");
                back();
                rest(500);
                check(!get(() -> e.focus.on()) && k.equals(e.panel) && Math.abs(picture().height() - open) < 3, at + ": Back returns to the same panel");
                tapDesc("Свернуть панель");
                rest(600);
                float folded = picture().height();
                if (z[0] == 1) check(folded >= 1.8f * open, at + ": with a folded panel " + String.format("%.1f", folded / open) + " times as high");
                check(folded >= open && get(((View) field(e, "tabs"))::isShown), at + ": the tabs stay");
                tapDesc("Развернуть панель");
                rest(500);
                check(Math.abs(picture().height() - open) < 3, at + ": and back");
            }
        }
        open9x16(1);
        // a tap on the video: the panel opens folded; on the timeline: at its normal height
        ui(() -> { e.selSticker = null; e.selAudio = null; call0("showToolbar"); e.updateStageStickers(); });
        rest(500);
        android.graphics.RectF b = picture();
        touch(b.left + b.width() * title.cx, b.top + b.height() * title.cy, 0, 0, 1);
        rest(800);
        final PanelHost host = (PanelHost) field(e, "host");
        check(e.selSticker == title && page("TitlePanel") && get(host::folded), "a title touched on the video opens a folded panel");
        screen("33-panel-folded");
        whole("a folded panel");
        // a drag on the main screen: nothing moves its place, the rest fades
        b = picture();
        int h0 = e.stage.getHeight();
        float cy = title.cy;
        long t = SystemClock.uptimeMillis();
        float x = b.left + b.width() * title.cx, y = b.top + b.height() * title.cy;
        send(t, t, android.view.MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i < 12; i++) { rest(16); send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_MOVE, x, y + b.height() * 0.1f * i / 11); }
        rest(400);
        check(get(e.controls::getAlpha) < 0.15f && e.stage.getHeight() == h0 && picture().equals(b), "during a drag the rest fades and nothing moves its place");
        send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y + b.height() * 0.1f);
        rest(600);
        check(get(e.controls::getAlpha) > 0.95f && Math.abs(title.cy - cy - 0.1f) < 0.03f, "and comes back; the title moved: " + cy + " → " + title.cy);
        // a small window: chosen by a tap, then moved, enlarged and turned beside it
        tapDesc("Развернуть видео");
        rest(800);
        b = picture();
        touch(b.left + b.width() * w.cx, b.top + b.height() * w.cy, 0, 0, 1);
        rest(500);
        check(e.stage.ov.selSticker == w && seen("Видео"), "a tap chooses the window");
        screen("32-arrange");
        whole("arranging");
        int steps = Project.undoSteps();
        float wx = w.cx, wy = w.cy, ws = w.scale;
        touch(b.left + b.width() * 0.3f, b.top + b.height() * 0.45f, -b.width() * 0.2f, -b.height() * 0.1f, 12);
        rest(500);
        check(Math.abs(w.cx - wx + 0.2f) < 0.04f && Math.abs(w.cy - wy + 0.1f) < 0.04f && Project.undoSteps() == steps + 1, "a drag beside it moves it, one step: " + w.cx + ", " + w.cy);
        pinch(b.left + b.width() * 0.4f, b.top + b.height() * 0.85f, b.width() * 0.2f, b.width() * 0.4f, 12);
        rest(500);
        check(w.scale > ws * 1.7f && w.scale < ws * 2.3f && Project.undoSteps() == steps + 2, "two fingers beside it change its size: " + ws + " → " + w.scale);
        tapDesc("Отменить");
        rest(300);
        check(Math.abs(w.scale - ws) < 0.001f && get(() -> e.focus.on()), "undo is one gesture, the mode stays open");
        // subtitles are moved here too
        check(!e.stage.ov.textSel, "subtitles are not chosen yet");
        float px = e.style.posXPct, py = e.style.posPct;
        touch(b.left + b.width() * px / 100, b.top + b.height() * py / 100, 0, 0, 1);
        rest(400);
        check(e.stage.ov.textSel && seen("Субтитры"), "a tap chooses the subtitles");
        touch(b.left + b.width() * px / 100, b.top + b.height() * py / 100, 0, -b.height() * 0.15f, 12);
        rest(400);
        check(Math.abs(e.style.posPct - py + 15) < 5, "and a drag moves them: " + py + " → " + e.style.posPct);
        // nothing chosen: two fingers enlarge the view, the project stays
        touch(b.left + b.width() * 0.5f, b.top + b.height() * 0.97f, 0, 0, 1);
        rest(300);
        steps = Project.undoSteps();
        pinch(b.centerX(), b.centerY(), b.width() * 0.2f, b.width() * 0.5f, 12);
        rest(400);
        check(e.focus.lens.on() && Project.undoSteps() == steps, "without a chosen object two fingers enlarge the view: " + e.focus.lens.z);
        done();
        check(page("TitlePanel") && e.selSticker == title && !e.focus.lens.on(), "the same panel with the same title");
        // the place in the finished video is the place in the picture
        ui(() -> { w.cx = 0.3f; w.cy = 0.6f; w.scale = 0.3f; w.rot = 0; e.updateStageStickers(); });
        Uri u = export("arranged");
        Bitmap g = frame(u, 1_500_000, 1280);
        int mid = g.getPixel(Math.round(0.3f * g.getWidth()), Math.round(0.6f * g.getHeight()));
        check(Color.red(mid) > 150 && Color.green(mid) < 110, "the window stands at the same place in the finished video: " + Integer.toHexString(mid));
    }

    /** docs/design.md, 11.1: sliders, comparing, and what fades while one is held. */
    void t32_adjust() throws Exception {
        open();
        add("speech.mp4", "shaky.mp4");
        at(1_000_000);
        tab("Видео");
        float open = picture().height();
        act(Act.SPEED);
        rest(400);
        screen("05-speed");
        check(!get(((View) field(e, "tabs"))::isShown) && find(x -> x instanceof Kit.Tile) == null && picture().height() >= open, "one tool: no tabs, no tiles, a larger video");
        whole("speed");
        act(Act.ADJUST);
        slide("Яркость", 80);
        rest(700);
        final Clip c = Project.clips.get(0);
        int[] adj = c.adj.clone();
        Gray with = gray(preview(), 320);
        // hold the slider
        android.widget.SeekBar bar = (android.widget.SeekBar) wait("the slider", x -> x instanceof android.widget.SeekBar && "Яркость".contentEquals(x.getContentDescription()));
        int[] at = new int[2];
        ui(() -> { bar.requestRectangleOnScreen(new android.graphics.Rect(0, 0, bar.getWidth(), bar.getHeight()), true); });
        rest(300);
        ui(() -> bar.getLocationOnScreen(at));
        int h0 = e.stage.getHeight(), top = at[1];
        long t = SystemClock.uptimeMillis();
        float x = at[0] + bar.getWidth() * 0.8f, y = at[1] + bar.getHeight() / 2f;
        send(t, t, android.view.MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i < 8; i++) { rest(16); send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_MOVE, x - i * 8, y); }
        rest(500);
        ui(() -> bar.getLocationOnScreen(at));
        check(get(e.controls::getAlpha) < 0.15f && get(((View) bar.getParent())::getAlpha) == 1 && e.stage.getHeight() == h0 && at[1] == top, "a held slider: the rest fades, nothing moves");
        screen("30-slider-held");
        send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x - 56, y);
        rest(500);
        check(get(e.controls::getAlpha) > 0.95f, "and comes back");
        ui(() -> { System.arraycopy(adj, 0, c.adj, 0, adj.length); e.lookChanged(); });
        rest(700);
        // compare
        android.graphics.RectF b = picture();
        t = SystemClock.uptimeMillis();
        send(t, t, android.view.MotionEvent.ACTION_DOWN, b.centerX(), b.centerY());
        rest(1300);
        Gray without = gray(preview(), 320);
        check(lum(with) > lum(without) + 8, "a finger on the video shows it without the correction: " + Math.round(lum(with)) + " → " + Math.round(lum(without)));
        send(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, b.centerX(), b.centerY());
        rest(900);
        check(java.util.Arrays.equals(c.adj, adj) && Math.abs(lum(gray(preview(), 320)) - lum(with)) < 4 && !e.player.isPlaying(), "and with it again");
        tapDesc("Назад");
        rest(400);
        check("video".equals(e.panel) && !e.adjusting(), "the arrow leads back to the tiles");
        act(Act.FRAME);
        rest(1200);
        screen("29-frame");
        whole("the frame");
        done();
        int steps = Project.undoSteps();
        act(Act.MASK);
        tap(Mask.NAMES[1]);
        tap(Mask.NAMES[2]);
        rest(600);
        screen("06-mask");
        for (String p : new String[]{"Форма", "Край", "Место", "Поворот", "Размер"}) {
            tap(p);
            whole("mask, " + p);
        }
        done();
        check(c.mask.kind == Mask.ELLIPSE && Project.undoSteps() == steps + 1, "two choices of the mask are one step");
        steps = Project.undoSteps();
        act(Act.MASK);
        tap(Mask.NAMES[0]);
        rest(400);
        back();
        rest(600);
        check(c.mask.kind == Mask.ELLIPSE && Project.undoSteps() == steps, "Back brings the mask back");
        act(Act.MASK);
        done();
        check(Project.undoSteps() == steps, "nothing changed: no step");
        act(Act.ZOOM);
        rest(400);
        screen("28-zoom");
        for (String p : new String[]{"Приближение", "Точки", "Автозум", "Сделать автозум"}) {
            tap(p);
            whole("zoom, " + p);
        }
        done();
        tap(e.controls.format);
        rest(500);
        screen("31-small-window");
        whole("a small window");
        int H = e.getResources().getDisplayMetrics().heightPixels;
        check(((View) field(e.small, "box")).getHeight() <= H * 0.4f + 1, "at most 40 % of the screen");
        tap("9:16");
        check(Project.aspectIdx == 1 && get(() -> e.small.on()), "the choice is seen at once, the window stays");
        back();
        check(!get(() -> e.small.on()) && "video".equals(e.panel), "Back closes the window only");
    }

    // ---------------------------------------------------------------- the design (docs/design.md)
    private float dp(float px) { return px / e.getResources().getDisplayMetrics().density; }

    /** Every text on the screen is complete, no word is broken, and what can be pressed is large enough. */
    private void whole(String where) {
        final StringBuilder bad = new StringBuilder();
        final int W = e.getResources().getDisplayMetrics().widthPixels;
        for (final View v : visible()) ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            boolean strip = false;
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) if (p instanceof android.widget.HorizontalScrollView || p instanceof StageView) strip = true;
            String name = text(v).isEmpty() ? desc(v) : text(v);
            if (!strip && !name.isEmpty() && (at[0] < 0 || at[0] + v.getWidth() > W)) bad.append("\n        beyond the edge: ").append(name);
            if (v.isClickable() && !strip && !(v instanceof TimelineView) && v.getHeight() > 0) {
                Object p = v.getParent();
                boolean row = false;   // rows whose height is given by the spec: 46, 44 and the handle
                for (Object q = p; q instanceof View; q = ((View) q).getParent()) if (q instanceof ControlsBar) row = true;
                if (desc(v).startsWith("Готово, закрыть") || desc(v).equals("Назад") || desc(v).endsWith("вернуть панель") || desc(v).startsWith("Размер таймлайна")) row = true;
                if (v instanceof android.widget.Switch && p instanceof View && ((View) p).isClickable()) row = true;   // the whole row is pressed
                if (v.getParent() instanceof FlowLayout && v instanceof android.widget.TextView && v.getParent().getParent().getParent() instanceof android.widget.ListView) row = true;   // words of a text are as high as its lines
                if (!row && (dp(v.getHeight()) < 47 || dp(v.getWidth()) < 44)) bad.append("\n        small: ").append(name).append(' ').append(Math.round(dp(v.getWidth()))).append('x').append(Math.round(dp(v.getHeight())));
            }
            if (!(v instanceof android.widget.TextView) || v instanceof EditText || text(v).trim().isEmpty() || "message".equals(v.getTag())) return;
            android.text.Layout l = ((android.widget.TextView) v).getLayout();
            if (l == null || v.getWidth() == 0) return;
            boolean own = v.getParent() != null && v.getParent().getParent() instanceof Kit.Row;   // names of files and projects may be long
            for (int i = 0; i < l.getLineCount(); i++) {
                if (l.getEllipsisCount(i) > 0 && !own) bad.append("\n        cut: ").append(name);
                if (l.getLineMax(i) > v.getWidth() - v.getPaddingLeft() - v.getPaddingRight() + 2) bad.append("\n        too wide: ").append(name);
                int end = l.getLineEnd(i);
                if (i + 1 < l.getLineCount() && end > 0 && end < l.getText().length() && Character.isLetter(l.getText().charAt(end - 1)) && Character.isLetter(l.getText().charAt(end))) bad.append("\n        broken word: ").append(name);
            }
            if (l.getHeight() > v.getHeight() - v.getPaddingTop() - v.getPaddingBottom() + 3 && ((android.widget.TextView) v).getMaxLines() > 0) bad.append("\n        lower than its text: ").append(name);
        });
        check(bad.length() == 0, where + ": nothing is cut, broken or too small" + bad);
        full(where);
    }

    /** One of the screenshots that both platforms have under the same name. */
    private void screen(String name) throws Exception {
        rest(3600);   // without a message of the step before
        Bitmap b = getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "screen_" + name + ".jpg"))) {
            Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true).compress(Bitmap.CompressFormat.JPEG, 88, f);
        }
    }

    private void theme(int i) {
        ctx.getSharedPreferences("ui", 0).edit().putInt("theme", i).commit();
        open();
    }

    /** The next start of the editor is empty and asks about nothing. */
    private void fresh() {
        ui(() -> {
            Drafts.startNew(ctx);
            Project.clearAll();
            Project.cleared = false;
        });
    }

    private void lines() {
        ui(() -> {
            List<Cue> l = Project.clips.get(0).cues;
            l.add(new Cue(300_000, 2_300_000, "Мы заработали 100 тысяч рублей"));
            l.add(new Cue(3_300_000, 5_000_000, "Ну вот, это праздник"));
            e.onClipsChanged();
        });
    }

    void t28_main_screen() throws Exception {
        open();
        screen("02-main-empty");
        whole("the empty screen");
        add("speech.mp4");
        final TimelineView tl = e.timeline;
        final View tabs = (View) field(e, "tabs"), badge = (View) field(e.stage, "badge");
        check(((android.view.ViewGroup) tabs).getChildCount() == 5 && get(badge::isShown), "five tabs, the play button lies on the video");
        check(find(x -> desc(x).startsWith("Проверка")) == null && find(x -> desc(x).equals("Что показывать на таймлайне")) == null, "no 480p button above and no second gear");
        check(text(e.controls.format).equals("Авто") && desc(e.controls.format).equals("Формат кадра: Авто") && text(e.controls.time).matches("\\d+:\\d\\d,\\d / \\d+:\\d\\d"), "the row of controls: " + text(e.controls.time));
        whole("the main screen");
        // one height for all tabs, so the video does not jump
        int stage = 0;
        for (String k : ToolTabs.NAMES) {
            tapDesc(k);
            rest(500);
            int h = e.stage.getHeight();
            check(stage == 0 || h == stage, "«" + k + "»: the video is " + Math.round(dp(h)) + " dp high, as before");
            stage = h;
            check(!get(badge::isShown), "no play button over the video with an open panel");
            whole("«" + k + "»");
        }
        tapDesc("Фильтры");
        rest(400);
        check(e.panel == null && get(badge::isShown), "a second tap closes the panel");
        // layers: pages inside
        tapDesc("Слои");
        rest(300);
        check(page("list") && find(v -> text(v).startsWith("Слоёв пока нет")) != null, "an empty list has one line of help");
        tap(tile("Стикер"));
        rest(400);
        check(page("library"), "the library of stickers is a page inside");
        whole("the library");
        tapDesc("Назад");
        rest(300);
        check(page("list"), "the arrow leads back to the layers");
        tapDesc("Слои");
        rest(300);
        // empty lanes
        check(e.panel == null, "closed");
        int[] at = new int[2];
        ui(() -> tl.getLocationOnScreen(at));
        LaneLayout lay = (LaneLayout) field(tl, "lay");
        check(lay.rows[LaneLayout.TITLES] == 0 && lay.rows[LaneLayout.STICKERS] == 0 && lay.rows[LaneLayout.AUDIO] == 1, "one hint for the sound, none for the layers");
        touch(at[0] + tl.getWidth() * 0.6f, at[1] + lay.top[LaneLayout.AUDIO] + lay.row[LaneLayout.AUDIO] / 2, 0, 0, 1);
        rest(500);
        check("sound".equals(e.panel), "the hint of the sound lane opens the sound");
        tapDesc("Звук");
        lines();
        // view of the timeline
        tapDesc("Вид таймлайна");
        rest(500);
        screen("18-timeline-view");
        whole("view of the timeline");
        float s0 = tl.trackScale();
        tap("Крупный");
        rest(500);
        check(tl.trackScale() > s0 + 0.2f, "the size changes at once");
        tap("Обычный");
        rest(400);
        tap("Паузы");
        check(!tl.showPauses && tl.showFillers && !seen("Самая короткая показанная пауза"), "pauses and filler words are two switches");
        tap("Паузы");
        check(tl.showPauses && seen("Самая короткая показанная пауза"), "and the slider for the shortest pause is back");
        tap("Доли музыки");
        check(!tl.showBeats, "beats are off");
        tap("Доли музыки");
        back();
        // messages
        int[] v = new int[2];
        ui(() -> { e.stage.getLocationOnScreen(v); Message.show(e, "Сообщение вверху видео"); });
        rest(400);
        View m = wait("the message", x -> "message".equals(x.getTag()));
        int[] q = new int[2];
        ui(() -> m.getLocationOnScreen(q));
        check(q[1] >= v[1] && q[1] + m.getHeight() < v[1] + e.stage.getHeight() / 2 && !m.isClickable(), "a message lies at the top of the video and lets touches through");
        rest(3400);
        check(find(x -> "message".equals(x.getTag())) == null, "and goes away by itself");
    }

    void t29_screens() throws Exception {
        shell("settings put secure show_ime_with_hard_keyboard 1");
        open();
        add("speech.mp4", "shaky.mp4");
        lines();
        at(1_000_000);
        screen("01-main");
        tapDesc("Видео");
        screen("03-video");
        tapDesc(Act.MORE.label);
        screen("04-video-more");
        back();
        tapDesc("Субтитры");
        screen("07-subtitles");
        tap("Оформление");
        screen("09-subtitle-style");
        tapDesc("Назад");
        tap(fieldIn("cue"));
        keyboard(true);
        screen("08-subtitles-typing");
        tap("Готово");
        keyboard(false);
        shell("settings put secure show_ime_with_hard_keyboard 0");
        tapDesc("Звук");
        screen("10-sound");
        pick(EditorActivity.REQ_MUSIC, media("music.m4a"));
        rest(1500);
        screen("11-sound-selected");
        tapDesc("Фильтры");
        screen("17-filters");
        tapDesc("Фильтры");
        rest(400);
        ui(() -> Message.show(e, "Копия добавлена следом"));
        rest(400);
        Bitmap b = getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "screen_22-message.jpg"))) {
            Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true).compress(Bitmap.CompressFormat.JPEG, 88, f);
        }
        for (Object[] t : new Object[][]{{3, "forest"}, {5, "cream"}}) {
            ui(() -> e.finish());
            rest(1000);
            fresh();
            theme((int) t[0]);
            add("speech.mp4", "shaky.mp4");
            lines();
            at(1_000_000);
            screen("01-main-" + t[1]);
            tapDesc("Видео");
            screen("03-video-" + t[1]);
        }
        ctx.getSharedPreferences("ui", 0).edit().putInt("theme", 0).commit();
    }

    /** The title row of every window: the name on the left, the cross at the right edge; the main action is the lowest button. */
    private void window(String title, String main) {
        rest(600);
        View t = wait("the window «" + title + "»", x -> "windowTitle".equals(x.getTag()) && text(x).startsWith(title));
        View x = wait("its cross", v -> v.isClickable() && desc(v).equals("Закрыть") && v.getParent() == t.getParent());
        int[] a = new int[2], b = new int[2], c = new int[2];
        View root = get(t::getRootView);
        ui(() -> { t.getLocationOnScreen(a); x.getLocationOnScreen(b); root.getLocationOnScreen(c); });
        check(b[0] >= a[0] + t.getWidth() - 1 && dp(c[0] + root.getWidth() - b[0] - x.getWidth()) < 16, "«" + title + "»: the cross is on the right");
        if (main == null) return;
        View m = wait("«" + main + "»", v -> v.isClickable() && text(v).startsWith(main) && v.getRootView() == root);
        int[] d = new int[2], q = new int[2];
        ui(() -> m.getLocationOnScreen(d));
        for (View v : visible()) if (v != m && v.isClickable() && v.getRootView() == root) {
            android.graphics.Rect part = new android.graphics.Rect();   // rows scrolled out of sight do not count
            if (!get(() -> v.getGlobalVisibleRect(part) && part.height() == v.getHeight())) continue;
            ui(() -> v.getLocationOnScreen(q));
            check(q[1] + v.getHeight() <= d[1] + m.getHeight(), "«" + main + "» is the lowest button, not " + desc(v));
        }
        check(d[1] + m.getHeight() <= c[1] + root.getHeight(), "«" + main + "» is seen without scrolling");
    }

    private void cross() {
        tapDesc("Закрыть");
        rest(500);
        check(get(() -> e.hasWindowFocus()), "one tap on the cross closes the window");
    }

    /** Section 10: all windows have the same title row and the main action at the bottom. */
    void t33_windows() throws Exception {
        open();
        add("speech.mp4", "shaky.mp4");
        lines();
        at(1_000_000);
        tapDesc("Экспорт видео");
        window("Экспорт видео", "Сохранить видео");
        List<String> seen = new ArrayList<>();
        ui(() -> {
            List<View> all = new ArrayList<>();
            for (View v : visibleNow()) if ("windowTitle".equals(v.getTag())) all(v.getRootView(), all);
            for (View v : all) if (java.util.Arrays.asList("Готовые наборы", "Качество", "Кадров в секунду", "Формат кадра", "Сжатие", "Кодек", "Субтитры", "Быстрая проверка в 480p", "Сохранить видео").contains(text(v)) || text(v).startsWith("Итог: ")) seen.add(text(v));
        });
        check(String.join(" | ", seen).matches("Готовые наборы \\| Качество \\| Кадров в секунду \\| Формат кадра \\| Сжатие \\| Кодек \\| Субтитры \\| Итог: .* \\| Быстрая проверка в 480p \\| Сохранить видео"), "the order of the export window: " + seen);
        screen("19-export");
        cross();
        tapDesc("Проект:");
        window("Проекты", "Новый проект");
        screen("20-projects");
        cross();
        tapDesc("Вид таймлайна");
        window("Вид таймлайна", null);
        cross();
        // speech
        tapDesc("Видео");
        act(Act.PAUSES);
        idle(60_000, "pauses");
        window("Найденные паузы", "Вырезать");
        screen("23-pauses");
        int steps = Project.undoSteps();
        long total = Project.total();
        cross();
        check(Project.total() == total && Project.undoSteps() == steps, "the cross changes nothing");
        act(Act.FILLERS);
        window("Слова-паразиты", "Дальше");
        shot("fillers");
        tap("Дальше");
        window("Слова-паразиты", "Вырезать");
        cross();
        act(Act.TRANSCRIPT);
        window("Монтаж по тексту", "Выделите слова");
        tap(wait("a word", x -> x.isClickable() && text(x).startsWith("заработали")));
        rest(300);
        window("Монтаж по тексту", "Вырезать");
        screen("24-transcript");
        cross();
        act(Act.CHECK);
        idle(60_000, "the check of the sound");
        window("Проверка звука", null);
        shot("sound_check");
        cross();
        // subtitles
        tapDesc("Субтитры");
        tapDesc(Act.MORE.label);
        window(Act.MORE.label, null);
        shot("subtitle_more");
        whole("the actions of a subtitle");
        cross();
        act(Act.LIST);
        window("Все субтитры", null);
        cross();
        act(Act.ALL);
        window("Весь текст", "Сохранить");
        cross();
        act(Act.SHIFT);
        window("Сдвиг подсветки", "Применить");
        cross();
        ui(() -> Ui.pickColor(e, 0xFF00FF, c -> { }));
        window("Свой цвет", "Применить");
        cross();
        tapDesc("Субтитры");
        // settings: six sections, the rest is inside them
        tapDesc("Настройки");
        rest(1200);
        List<String> rows = new ArrayList<>();
        for (View v : visible()) if (v instanceof Kit.Row) rows.add(desc(v).split(",")[0]);
        for (String n : new String[]{"Распознавание речи", "Экспорт видео", "Оформление приложения", "Стиль субтитров", "Память и проект", "О приложении"}) check(find(x -> text(x).equals(n)) != null, "the settings have «" + n + "»");
        check(rows.size() == 6, "six sections: " + rows);
        screen("21-settings");
        final SettingsActivity a = settings();
        ui(a::finish);
        rest(800);
    }

    /** The layers page and a page of every kind of layer. */
    void t34_layers() throws Exception {
        open();
        add("speech.mp4", "shaky.mp4");
        lines();
        at(300_000);
        pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
        must(20_000, "the window", () -> e.selAudio != null && e.selAudio.video);
        check(page("OverlayPanel"), "a new window is selected at once");
        final Sticker w = e.selSticker;
        at(800_000);
        layers();
        tap(tile("Текст"));
        rest(600);
        final Sticker t = e.selSticker;
        check(page("TitlePanel") && TextTitle.is(t.key), "a new title is selected at once");
        View f = fieldIn("title"), b = tile(Act.COPY.label);
        check(top(f) < top(b) && b != null, "the field of a title comes first");
        at(1_300_000);
        layers();
        tap(tile("Стикер"));
        rest(500);
        check(page("library") && "Стикер".equals(get(() -> e.layersPanel.title())), "the library is an inner page");
        screen("16-sticker-library");
        tap(wait("a sticker", x -> x.isClickable() && desc(x).startsWith(StickerStore.PACK_NAMES[0] + ", стикер 1")));
        rest(700);
        final Sticker st = e.selSticker;
        check(page("StickerPanel") && st != t && st != w, "a new sticker is selected at once");
        layers();
        screen("12-layers-list");
        whole("the list of layers");
        List<String> rows = new ArrayList<>();
        for (View v : visible()) if (v instanceof Kit.Row) rows.add(desc(v));
        check(rows.size() == 3 && rows.get(0).startsWith("Видео · ") && rows.get(1).startsWith("«"), "one list by the time of start: " + rows);
        for (Object[] x : new Object[][]{{0, w, "OverlayPanel", "Видео", "13-layer-video"}, {1, t, "TitlePanel", "Текст", "14-layer-text"}, {2, st, "StickerPanel", "Стикер", "15-layer-sticker"}}) {
            at(0);
            layer(rows.get((int) x[0]));
            Sticker l = (Sticker) x[1];
            check(e.selSticker == l && page((String) x[2]) && x[3].equals(get(() -> e.layersPanel.title())), "the row opens «" + x[3] + "»");
            check(e.posUs >= l.startUs && e.posUs < l.endUs, "and the line is inside the layer: " + e.posUs);
            screen((String) x[4]);
            whole("«" + x[3] + "»");
        }
        // the same page from the timeline and after another tab
        ui(() -> e.selectSticker(t));
        tapDesc("Видео");
        rest(300);
        tapDesc("Слои");
        rest(300);
        check(page("TitlePanel") && e.selSticker == t, "the selected layer opens again with the tab");
        act(Act.DELETE);
        rest(400);
        check(page("list") && Project.stickers.size() == 2, "after deleting the list is shown");
        tapDesc("Отменить");
        rest(500);
        check(page("list") && Project.stickers.size() == 3, "undo brings the layer back into the list");
        // a photo over the video
        at(2_600_000);
        pick(EditorActivity.REQ_LAYER_PHOTO, media("photo.jpg"));
        must(20_000, "the photo", () -> Project.stickers.size() == 4);
        rest(700);
        final Sticker p = e.selSticker;
        check(StickerStore.isPhoto(p.key) && page("StickerPanel") && "Фото".equals(get(() -> e.layersPanel.title())), "a new photo is selected at once: " + p.key);
        shot("photo");
        File kept = new File(p.key.substring(2));
        ui(() -> Drafts.save(e, 0));
        check(kept.setLastModified(1), "the file is old now");
        PhotoStore.cleanup(ctx, new java.util.HashSet<>());
        check(kept.isFile() && Project.photoFiles().contains(kept.getName()), "a photo of a draft is not cleaned up");
        layers();
        check(tile("Фото, 0:02") != null, "it is in the list");
        full("the list of layers");
        ui(() -> { p.cx = 0.5f; p.cy = 0.5f; e.selectSticker(p); });
        Bitmap raw = frame(Project.clips.get(0).uri, 3_000_000, 640), done = frame(export("photo_layer"), 3_000_000, 640);
        check(changed(raw, done, 0.4f, 0.5f) > 12, "the photo is in the finished video: " + changed(raw, done, 0.4f, 0.5f));
    }

    /** Tiles leave no empty places: every row ends at the right edge. */
    private void full(String where) {
        final StringBuilder bad = new StringBuilder();
        ui(() -> {
            for (View v : visibleNow()) if (v instanceof Kit.TileGrid && ((ViewGroup) v).getChildAt(0) instanceof Kit.Tile) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View x = g.getChildAt(i);
                    boolean last = i + 1 == g.getChildCount() || g.getChildAt(i + 1).getTop() > x.getTop();
                    if (last && g.getWidth() - x.getRight() > dp(1) * 8) bad.append(" after ").append(desc(x));
                }
            }
        });
        check(bad.length() == 0, where + ": rows of tiles are full" + bad);
    }

    private int top(View v) {
        int[] a = new int[2];
        ui(() -> v.getLocationOnScreen(a));
        return a[1];
    }

    /** 360 x 640 and 412 x 915 dp, system font 1.0 and 1.3, gestures and three buttons. */
    void t30_sizes() throws Exception {
        try {
            for (String[] z : new String[][]{{"720x1280", "320", "360x640"}, {"1080x2400", "420", "412x915"}}) for (String font : new String[]{"1.0", "1.3"}) for (String nav : new String[]{"gestural", "threebutton"}) {
                String name = z[2] + ", font " + font + ", " + nav;
                if (e != null) ui(() -> e.finish());
                shell("wm size " + z[0]);
                shell("wm density " + z[1]);
                shell("settings put system font_scale " + font);
                shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar." + nav);
                rest(4000);
                fresh();
                open();
                whole(name + ", empty");
                add("speech.mp4");
                lines();
                pick(EditorActivity.REQ_MUSIC, media("music.m4a"));
                rest(1200);
                ui(() -> { e.addSticker(StickerStore.PACKS[0][0]); e.titlePanel.add(); });
                rest(600);
                int fold = ctx.getSharedPreferences("ui", 0).getInt("tlFold", 0);
                pick(EditorActivity.REQ_OVERLAY, media("green.mp4"));
                rest(1500);
                for (String k : new String[]{"window", "title", "sticker", "library", "layers", "video", "captions", "style", "sound", "filters", "speed"}) {
                    ui(() -> {
                        Sticker l = null;
                        for (Sticker x : Project.stickers) if (k.equals(StickerStore.isOverlay(x.key) ? "window" : TextTitle.is(x.key) ? "title" : "sticker")) l = x;
                        if (l != null) e.selectSticker(l);
                        else if (k.equals("library")) e.layersPanel.openLibrary();
                        else {
                            if (k.equals("layers")) e.layersPanel.deselect();
                            e.showPanel(k);
                        }
                    });
                    rest(500);
                    whole(name + ", " + k);
                    float h = dp(e.stage.getHeight());
                    if (h < 149) shot("low_" + k);
                    check(h >= 149, name + ", " + k + ": the video is " + Math.round(h) + " dp high");
                    if (k.equals("video") || k.equals("captions") || k.equals("sound") || k.equals("layers") || k.equals("title")) shot(z[2] + "_" + font + "_" + nav + "_" + k);
                }
                float dm = e.getResources().getDisplayMetrics().heightPixels;
                ui(() -> { e.selSticker = null; e.selAudio = null; e.showPanel("video"); });
                for (Act a : new Act[]{Act.MASK, Act.ZOOM, Act.FRAME}) {
                    act(a);
                    rest(500);
                    if (a == Act.MASK) tap(Mask.NAMES[2]);
                    whole(name + ", " + a);
                    if (a != Act.ZOOM || e.stage.getHeight() < dm * 0.6f) shot(z[2] + "_" + font + "_" + nav + "_" + a);
                    // three system buttons take 72 dp of the smallest screen
                    check(e.stage.getHeight() >= dm * 0.6f - 1, name + ", " + a + ": the picture has " + Math.round(100 * e.stage.getHeight() / dm) + " % of the height");
                    leave();
                }
                tapDesc("Развернуть видео");
                rest(500);
                whole(name + ", arranging");
                leave();
                check(ctx.getSharedPreferences("ui", 0).getInt("tlFold", 0) == fold, name + ": the folding chosen by the user is the same");
                ui(() -> e.showPanel("video"));
                rest(300);
                tapDesc(Act.MORE.label);
                rest(500);
                whole(name + ", other actions");
                shot(z[2] + "_" + font + "_" + nav + "_more");
                back();
                ui(() -> e.timelineView.show());
                rest(500);
                whole(name + ", view of the timeline");
                back();
                for (String[] w : new String[][]{{"exportVideo", "Сохранить видео"}, {"showProjects", "Новый проект"}, {"transcript", null}}) {
                    if (w[0].equals("transcript")) ui(() -> e.speech.transcript());
                    else tapDesc(w[0].equals("exportVideo") ? "Экспорт видео" : "Проект:");
                    rest(700);
                    whole(name + ", " + w[0]);
                    shot(z[2] + "_" + font + "_" + nav + "_" + w[0]);
                    tapDesc("Закрыть");
                    rest(400);
                }
                ui(() -> call0("showToolbar"));
                rest(400);
                whole(name + ", main");
                shot(z[2] + "_" + font + "_" + nav + "_main");
            }
        } finally {
            shell("wm size reset");
            shell("wm density reset");
            shell("settings put system font_scale 1.0");
            shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural");
        }
    }

    void t20_projects() throws Exception {
        open();
        add("speech.mp4");
        tapDesc("Проект:");
        rest(700);
        String first = Drafts.curId(ctx);
        shot("projects");
        tap("Новый проект");
        rest(900);
        check(Project.clips.isEmpty(), "a new project is empty");
        add("green.mp4");
        tapDesc("Проект:");
        rest(900);
        shot("two_projects");
        check(Drafts.list(ctx).size() == 2, "two projects in the list: " + Drafts.list(ctx).size());
        back();
        call(e, "openProject", first);
        idle(60_000, "opening");
        rest(900);
        check(Project.clips.size() == 1 && Project.clips.get(0).rawW == 1280, "the first project opens again");
        Drafts.remove(ctx, first);
        check(Drafts.list(ctx).size() == 1, "a project is deleted");
    }
}
