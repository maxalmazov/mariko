package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Инструмент «Приближение» у части видео: пальцы на просмотре, точки и автозум по фразам. */
final class ZoomPanel extends FocusMode.Tool implements ZoomView.Host, TimeStrip.Host {
    private final EditorActivity e;
    private final AutoZoom.Settings auto = new AutoZoom.Settings();
    private boolean whole;
    /** Точки до начала жеста: каждое движение считается от них, поэтому один жест — одна точка. */
    private ZoomKey[] before;
    private String built = "";
    private int page;
    private final Runnable again = this::refresh;

    ZoomPanel(EditorActivity e) { this.e = e; }

    void start() {
        if (page > 1) page = 0;
        e.focus.start(this);
    }

    @Override String title() { return "Приближение"; }

    /** Два пальца приближают само видео. */
    @Override boolean zooms() { return false; }

    /** Шейдер запускается сразу, а не посреди первого щипка, и так же сразу уходит. */
    @Override void open() { e.stage.zoom.show(this); }

    @Override void closed() {
        e.ui.removeCallbacks(again);
        e.stage.zoom.show(null);
    }

    private void refresh() {
        if (opened() && e.focus.scrubbing()) {
            e.ui.postDelayed(again, 200);
            return;
        }
        if (opened() && before == null && !e.player.isPlaying() && !state().equals(built)) e.focus.refresh();
    }

    boolean opened() { return e.focus != null && e.focus.tool() == this; }

    @Override long[] time() {
        Clip c = clip();
        return c == null ? new long[]{0, e.total()} : new long[]{e.offsetOf(c), e.offsetOf(c) + c.durationUs - 1};
    }

    @Override TimeStrip.Host strip(TimeStrip.Host h) { return this; }

    // ---------------------------------------------------------------- полоса времени: точки на ней двигаются пальцем
    private List<ZoomPoints.Shown> points() { return clip() == null ? new ArrayList<>() : ZoomPoints.shown(clip()); }

    @Override void marks(TimeStrip s) {
        List<ZoomPoints.Shown> l = points();
        long[] us = new long[l.size()];
        boolean[] near = new boolean[us.length];
        for (int i = 0; i < us.length; i++) {
            us[i] = e.offsetOf(clip()) + l.get(i).local;
            near[i] = l.get(i).key.closer();
        }
        s.marks(us, near);
    }

    @Override public void onScrub(long us) {
        e.player.pause();
        e.updatePlayUi();
        e.setPos(us, false);
    }

    @Override public void onMark(int i) { if (i < points().size()) goTo(clip(), points().get(i).local); }

    private int moving = -1;

    @Override public void onMarkStart(int i) {
        onStart();
        moving = i < points().size() ? points().get(i).index : -1;
    }

    @Override public void onMarkMove(int i, long us) {
        Clip c = clip();
        if (c == null || before == null || moving < 0) return;
        Project.gestureStep();
        c.zoomKeys = before;   // каждый раз от начала жеста: вернули на место — ничего не изменилось
        ZoomPoints.move(c, moving, us - e.offsetOf(c));
        touched();
    }

    @Override public void onMarkEnd() { onEnd(); }

    /** Часть видео под линией или null. */
    Clip clip() {
        Clip c = e.clipAt(e.posUs);
        return c == null || c.photo ? null : c;
    }

    private long local(Clip c) { return Math.max(0, Math.min(c.durationUs, e.posUs - e.offsetOf(c))); }

    // ---------------------------------------------------------------- пальцы на просмотре
    @Override public float[] picture(int W, int H) {
        Clip c = clip();
        return c == null ? null : MovingFrame.picture(c, Project.aspect(), W, H);
    }

    @Override public ZoomWindow window() {
        Clip c = clip();
        return c == null ? ZoomWindow.ALL : ZoomPoints.at(c, local(c));
    }

    @Override public void onStart() {
        e.player.pause();
        e.updatePlayUi();
        Project.beginGesture();
        Clip c = clip();
        before = c == null ? null : c.zoomKeys;
    }

    @Override public void onChange(ZoomWindow w) {
        Clip c = clip();
        if (c == null || before == null) return;
        Project.gestureStep();
        c.zoomKeys = before;
        ZoomPoints.set(c, w, local(c));
        touched();
    }

    @Override public void onEnd() {
        before = null;
        e.endSettingsGesture();
        e.scheduleAutosave();
        e.focus.refresh();
    }

    @Override public void onTap() { e.togglePlay(); }

    /** Приближение изменилось: показать, не перечитывая видео. */
    private void touched() {
        e.setPos(e.posUs, true);
        e.focus.tick();
        e.stage.zoom.invalidate();
        e.updateUndoUi();
        e.scheduleAutosave();
    }

    /** Линия сдвинулась. Низ собирается заново, когда всё остановилось. */
    @Override void moved() {
        e.stage.zoom.invalidate();
        e.ui.removeCallbacks(again);
        e.ui.postDelayed(again, 200);
    }

    private String state() {
        Clip c = clip();
        if (c == null) return "";
        ZoomPoints.Shown s = ZoomPoints.near(c, local(c));
        return c.id + " " + ZoomView.label(window().zoom()) + " " + (s == null ? -1 : s.index) + " " + java.util.Arrays.hashCode(c.zoomKeys);
    }

    // ---------------------------------------------------------------- панель
    private void note(LinearLayout col, String s) { col.addView(Ui.text(e, s, Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 4)); }

    private interface Edit { void on(Clip c); }

    private void change(Edit edit) {
        Clip c = clip();
        if (c == null) return;
        e.player.pause();
        e.updatePlayUi();
        Project.beginGesture();
        Project.gestureStep();
        edit.on(c);
        Project.endGesture();
        touched();
        e.focus.refresh();
    }

    private void goTo(Clip c, long local) {
        onScrub(e.offsetOf(c) + Math.min(local + 1000, Math.max(0, c.durationUs - 10_000)));   // самый конец — уже следующая часть
        e.focus.refresh();
    }

    @Override String[] pages() { return clip() == null && page < 2 ? null : new String[]{"Приближение", "Точки", "Автозум", "Сделать автозум"}; }

    @Override int page() { return page; }

    @Override void page(int i) { page = i; }

    @Override void fill(LinearLayout col) {
        built = state();
        final Clip c = clip();
        if (page == 2) how(col);
        else if (page == 3) make(col);
        else if (c == null) note(col, "Поставьте линию на часть с видео: у фото своё движение.");
        else if (page == 0) here(col, c);
        else points(col, c);
    }

    private void here(LinearLayout col, final Clip c) {
        final ZoomWindow w = window();
        final ZoomPoints.Shown here = ZoomPoints.near(c, local(c));
        note(col, "Приближайте двумя пальцами, двигайте одним. Точка появится у линии, между точками картинка движется плавно.");
        final ZoomWindow[] from = {w};
        col.addView(Ui.sliderFmt(e, "Приближение у линии", 20, 40, (int) Math.round(w.zoom() * 20), v -> ZoomView.label(v / 20.0), () -> {
            onStart();
            from[0] = window();
        }, this::onEnd, v -> onChange(new ZoomWindow(v / 20.0, from[0].cx(), from[0].cy()))), new LinearLayout.LayoutParams(-1, -2));
        if (here != null) col.addView(Kit.danger(e, R.drawable.ic_close, "Убрать точку", v -> change(k -> ZoomPoints.remove(k, here.index))), Ui.lp(e, -2, -2, 0, 0, 0, 0));
        else if (c.zoomKeys.length > 0) col.addView(Kit.secondary(e, R.drawable.ic_add, "Точка здесь", v -> change(k -> ZoomPoints.set(k, w, local(c)))), Ui.lp(e, -2, -2, 0, 0, 0, 0));
    }

    private void points(LinearLayout col, final Clip c) {
        List<ZoomPoints.Shown> shown = ZoomPoints.shown(c);
        final ZoomPoints.Shown here = ZoomPoints.near(c, local(c));
        if (shown.isEmpty()) {
            note(col, c.zoomKeys.length == 0 ? "Точек пока нет. Одна точка приближает всю часть; чтобы приближение менялось, добавьте ещё одну."
                    : "Приближение здесь задают точки, оставшиеся в обрезанном видео.");
        } else {
            LinearLayout row = new LinearLayout(e);
            for (final ZoomPoints.Shown s : shown) {
                String t = Ui.fmtHund(s.local) + " · " + ZoomView.label(s.key.zoom);
                View chip = Kit.chip(e, t, here != null && here.index == s.index, v -> goTo(c, s.local));
                chip.setContentDescription("Точка " + t);
                row.addView(chip, Ui.lp(e, -2, -2, 0, 0, 6, 0));
            }
            col.addView(Ui.hscrollReal(e, row), new LinearLayout.LayoutParams(-1, -2));
        }
        if (here != null) col.addView(Ui.switchRow(e, "Сменить сразу", "Без движения от предыдущей точки", here.key.travelUs == 0,
                on -> change(k -> ZoomPoints.instant(k, here.index, on))), Ui.lp(e, -1, -2, 0, 2, 0, 2));
        LinearLayout row = new LinearLayout(e);
        if (here != null) {
            View less = Kit.chip(e, "−0,1 с", false, v -> shift(here, -100_000)), more = Kit.chip(e, "+0,1 с", false, v -> shift(here, 100_000));
            less.setContentDescription("Сдвинуть точку раньше");
            more.setContentDescription("Сдвинуть точку позже");
            row.addView(less, Ui.lp(e, -2, -2, 0, 0, 6, 0));
            row.addView(more, Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        if (c.zoomKeys.length > 0) row.addView(Kit.danger(e, R.drawable.ic_delete, "Убрать все точки", v -> change(k -> k.zoomKeys = ZoomKey.NONE)));
        col.addView(Ui.hscrollReal(e, row), new LinearLayout.LayoutParams(-1, -2));
    }

    private void shift(ZoomPoints.Shown s, long by) {
        change(c -> ZoomPoints.move(c, s.index, s.local + by));
        Clip c = clip();
        if (c != null) for (ZoomPoints.Shown n : ZoomPoints.shown(c)) if (n.index == s.index) { goTo(c, n.local); return; }
    }

    // ---------------------------------------------------------------- автоприближение
    /** Части, которые меняет автоприближение; пусто — выбрано фото или видео нет. */
    private List<Clip> scope() {
        if (whole) return new ArrayList<>(Project.clips);
        List<Clip> l = new ArrayList<>();
        if (clip() != null) l.add(clip());
        return l;
    }

    private static List<Cue> cues(List<Clip> parts) {
        if (parts.isEmpty()) return new ArrayList<>();
        long from = 0, len = 0;
        for (int i = 0; Project.clips.get(i) != parts.get(0); i++) from += Project.clips.get(i).durationUs;
        for (Clip c : parts) len += c.durationUs;
        return AutoZoom.over(AutoZoom.shown(Project.clips, Project.audios), from, from + len);
    }

    /** Название слева, выбор справа: три настройки помещаются в низкую полосу. */
    private void pair(LinearLayout col, String title, String[] names, int on, Ui.IntCb cb) {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Ui.text(e, title, Kit.SMALL, Ui.TEXT2, false), new LinearLayout.LayoutParams(Ui.dp(e, 84), -2));
        row.addView(Kit.choice(e, title, names, on, cb), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void how(LinearLayout col) {
        String[] s = new String[3];
        int si = 0, pi = 0;
        for (int i = 0; i < 3; i++) {
            s[i] = ZoomView.label(AutoZoom.STRENGTHS[i]);
            if (AutoZoom.STRENGTHS[i] == auto.strength) si = i;
            if (AutoZoom.SPACINGS[i] == auto.spacing) pi = i;
        }
        pair(col, "Сила", s, si, k -> set(() -> auto.strength = AutoZoom.STRENGTHS[k]));
        pair(col, "Как часто", new String[]{"Часто", "Обычно", "Редко"}, pi, k -> set(() -> auto.spacing = AutoZoom.SPACINGS[k]));
        pair(col, "Движение", new String[]{"Плавно", "Сразу"}, auto.smooth ? 0 : 1, k -> set(() -> auto.smooth = k == 0));
    }

    private void make(LinearLayout col) {
        List<Clip> parts = scope();
        boolean none = !parts.isEmpty() && cues(parts).isEmpty();
        note(col, none ? "Для автозума нужны субтитры: по ним видно, где фразы." : "Одни фразы ближе, другие в обычном размере, к лицу, если оно есть. Ваши точки останутся.");
        pair(col, "Где", new String[]{"Эта часть", "Всё видео"}, whole ? 1 : 0, k -> set(() -> whole = k == 1));
        if (parts.isEmpty()) return;
        col.addView(none ? Kit.primary(e, "Создать субтитры по речи", v -> {
            e.focus.finish(true);
            e.askRecognize();
        }) : Kit.primary(e, "Сделать автозум", v -> run()), Ui.lp(e, -1, -2, 0, 4, 0, 0));
    }

    private void set(Runnable r) {
        r.run();
        e.focus.refresh();
    }

    private void toast(String s) { Message.show(e, s); }

    private void run() {
        final List<Clip> parts = scope(), copies = new ArrayList<>();
        final List<Cue> cues = cues(parts);
        if (parts.isEmpty() || cues.isEmpty() || e.busyElsewhere()) return;
        for (Clip c : parts) copies.add(c.duplicate());   // фон работает с копиями: проект меняет только главный поток
        final AutoZoom.Settings set = new AutoZoom.Settings();
        set.strength = auto.strength;
        set.smooth = auto.smooth;
        set.spacing = auto.spacing;
        final double aspect = Project.aspect();
        e.player.pause();
        e.updatePlayUi();
        e.showProgress("Автозум");
        final Cancel cn = e.cancel;
        e.pool.submit(() -> {
            try {
                e.progress("Ищу лица в части", 0f);
                final List<ZoomKey[]> keys = keys(copies, cues, set, aspect, cn);
                cn.check();
                e.ui.post(() -> apply(parts, copies, keys));
                e.hideProgress();
            } catch (Throwable t) {
                e.fail(t instanceof java.util.concurrent.CancellationException ? t : new Exception("Автозум не получился: " + t.getMessage(), t));
            }
        });
    }

    private List<ZoomKey[]> keys(List<Clip> parts, List<Cue> cues, AutoZoom.Settings set, double aspect, Cancel cn) throws Exception {
        List<AutoZoom.Plan> plans = AutoZoom.plan(parts, cues, set);
        int all = 0, done = 0;
        for (int i = 0; i < parts.size(); i++) all += AutoZoom.closerAt(plans.get(i), parts.get(i)).size();
        List<ZoomKey[]> out = new ArrayList<>();
        final FaceFinder finder = new SystemFaces();
        for (int i = 0; i < parts.size(); i++) {
            Clip c = parts.get(i);
            Map<Long, double[]> at = new HashMap<>();
            for (long us : AutoZoom.closerAt(plans.get(i), c)) {
                cn.check();
                double[] m = AutoZoom.face(c.framing.faces, c, us, aspect);
                if (m == null) {   // три взгляда на начало фразы: в одном кадре глаза могут быть закрыты
                    final List<Reframe.Sample> l = new ArrayList<>();
                    long to = Math.min(us + 900_000, c.srcStartUs + c.srcSpanUs());
                    FrameWalk.run(e, c.uri, us, Math.max(us + 1, to), Reframe.RATE, 480, cn, (t, g) -> l.add(new Reframe.Sample(t, finder.find(g))), p -> { });
                    if (!l.isEmpty()) m = AutoZoom.face(FaceTrack.of(l), c, us, aspect);
                }
                at.put(us, m);
                e.progress("Ищу лица в части", ++done / (float) all);
            }
            out.add(AutoZoom.keys(plans.get(i), c, set, at::get));
        }
        return out;
    }

    /** Записывает точки одним шагом отмены, если эти части за это время никто не изменил. */
    private void apply(List<Clip> parts, List<Clip> copies, List<ZoomKey[]> keys) {
        int from = Project.clips.indexOf(parts.get(0)), closer = 0;
        boolean fresh = from >= 0 && from + parts.size() <= Project.clips.size(), differs = false;
        for (int i = 0; fresh && i < parts.size(); i++) fresh = Project.clips.get(from + i) == parts.get(i) && AutoZoom.untouched(parts.get(i), copies.get(i));
        if (!fresh) {
            toast("Части за это время изменились: автозум не применён");
            return;
        }
        for (int i = 0; i < parts.size(); i++) {
            for (ZoomKey k : keys.get(i)) if (k.auto && k.closer()) closer++;
            differs |= !java.util.Arrays.equals(keys.get(i), parts.get(i).zoomKeys);
        }
        String none = "Фраз слишком мало или они слишком короткие для автозума";
        if (!differs) {
            toast(closer == 0 ? none : "Автозум уже такой");
            return;
        }
        Project.push();
        for (int i = 0; i < parts.size(); i++) parts.get(i).zoomKeys = keys.get(i);
        toast(closer == 0 ? none : "Приближений: " + closer + ". Точки можно изменить.");
        if (e.isDestroyed()) return;
        e.onClipsChanged();
        e.focus.refresh();
        e.scheduleAutosave();
    }
}
