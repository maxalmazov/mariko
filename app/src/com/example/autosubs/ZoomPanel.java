package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.util.List;

/** Инструмент «Приближение» у части видео: пальцы на просмотре и точки. */
final class ZoomPanel implements ZoomView.Host {
    private final EditorActivity e;
    /** Точки до начала жеста: каждое движение считается от них, поэтому один жест — одна точка. */
    private ZoomKey[] before;
    private String built = "";
    private final Runnable again = this::refresh;

    ZoomPanel(EditorActivity e) { this.e = e; }

    void open() {
        e.forceTop = true;
        e.showPanel("zoom");
    }

    private boolean showing;

    /** Панель открылась или закрылась. Шейдер запускается сразу, а не посреди первого щипка, и так же сразу уходит. */
    void show(boolean on) {
        if (on == showing) return;
        showing = on;
        e.stage.zoom.show(on ? this : null);
        e.stageLook.apply();
    }

    private void refresh() { if (opened() && before == null && !e.player.isPlaying() && !state().equals(built)) e.showPanel("zoom"); }

    boolean opened() { return "zoom".equals(e.panel); }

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
        moved();
    }

    @Override public void onEnd() {
        before = null;
        e.endSettingsGesture();
        e.scheduleAutosave();
        e.showPanel("zoom");
    }

    @Override public void onTap() { e.togglePlay(); }

    /** Приближение изменилось: показать, не перечитывая видео. */
    void moved() {
        e.setPos(e.posUs, true);
        e.timeline.invalidate();
        e.stage.zoom.invalidate();
        e.updateUndoUi();
        e.scheduleAutosave();
    }

    /** Линия сдвинулась. Панель собирается заново, когда всё остановилось. */
    void tick() {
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
    private void note(LinearLayout col, String s) { col.addView(Ui.text(e, s, 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0)); }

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
        moved();
        e.showPanel("zoom");
    }

    private void goTo(Clip c, long local) {
        e.player.pause();
        e.updatePlayUi();
        e.setPos(e.offsetOf(c) + Math.min(local + 1000, Math.max(0, c.durationUs - 10_000)), false);   // самый конец — уже следующая часть
        e.showPanel("zoom");
    }

    View build() {
        LinearLayout col = new LinearLayout(e), hd = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        View back = Ui.iconButton(e, R.drawable.ic_back, Ui.TEXT, v -> e.showPanel("video"));
        back.setContentDescription("Назад к видео");
        hd.addView(back);
        hd.addView(Ui.text(e, "Приближение", 17, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(hd);
        built = state();
        Clip c = clip();
        if (c == null) note(col, "Поставьте линию на часть с видео: у фото своё движение.");
        else points(col, c);
        return col;
    }

    private void points(LinearLayout col, final Clip c) {
        final long local = local(c);
        final ZoomWindow w = window();
        note(col, "Приближайте видео двумя пальцами и двигайте одним: точка появится там, где стоит линия. Между точками картинка движется плавно.");
        final ZoomWindow[] from = {w};
        col.addView(Ui.sliderFmt(e, "Приближение у линии", 20, 40, (int) Math.round(w.zoom() * 20), v -> ZoomView.label(v / 20.0), () -> {
            onStart();
            from[0] = window();
        }, this::onEnd, v -> onChange(new ZoomWindow(v / 20.0, from[0].cx(), from[0].cy()))), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        List<ZoomPoints.Shown> shown = ZoomPoints.shown(c);
        final ZoomPoints.Shown here = ZoomPoints.near(c, local);
        if (shown.isEmpty()) note(col, c.zoomKeys.length == 0 ? "Точек пока нет. Одна точка приближает всю часть; чтобы приближение менялось, добавьте ещё одну."
                : "Приближение здесь задают точки, оставшиеся в обрезанном видео.");
        else {
            note(col, "Точек: " + shown.size() + ". Коснитесь точки, чтобы перейти к ней; на таймлайне её можно двигать.");
            LinearLayout row = new LinearLayout(e);
            for (final ZoomPoints.Shown s : shown) {
                String t = Ui.fmtHund(s.local) + " · " + ZoomView.label(s.key.zoom);
                View chip = Ui.chip(e, t, here != null && here.index == s.index, v -> goTo(c, s.local));
                chip.setContentDescription("Точка " + t);
                row.addView(chip, Ui.lp(e, -2, -2, 0, 0, 6, 0));
            }
            col.addView(Ui.hscrollReal(e, row), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        }
        if (here != null) {
            LinearLayout row = new LinearLayout(e);
            View less = Ui.chip(e, "−0,1 с", false, v -> shift(here, -100_000)), more = Ui.chip(e, "+0,1 с", false, v -> shift(here, 100_000));
            less.setContentDescription("Сдвинуть точку раньше");
            more.setContentDescription("Сдвинуть точку позже");
            row.addView(less, Ui.lp(e, -2, -2, 0, 0, 6, 0));
            row.addView(more, Ui.lp(e, -2, -2, 0, 0, 6, 0));
            row.addView(Ui.actionChip(e, R.drawable.ic_close, "Убрать точку", true, v -> change(k -> ZoomPoints.remove(k, here.index))));
            col.addView(row, Ui.lp(e, -1, -2, 0, 8, 0, 0));
            col.addView(Ui.switchRow(e, "Сменить сразу", "Без движения от предыдущей точки", here.key.travelUs == 0,
                    on -> change(k -> ZoomPoints.instant(k, here.index, on))), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        } else if (c.zoomKeys.length > 0)
            col.addView(Ui.actionChip(e, R.drawable.ic_add, "Точка здесь", false, v -> change(k -> ZoomPoints.set(k, w, local))), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        if (c.zoomKeys.length > 0)
            col.addView(Ui.actionChip(e, R.drawable.ic_delete, "Убрать все точки", true, v -> change(k -> k.zoomKeys = ZoomKey.NONE)), Ui.lp(e, -2, -2, 0, 8, 0, 0));
    }

    private void shift(ZoomPoints.Shown s, long by) {
        change(c -> ZoomPoints.move(c, s.index, s.local + by));
        Clip c = clip();
        if (c != null) for (ZoomPoints.Shown n : ZoomPoints.shown(c)) if (n.index == s.index) { goTo(c, n.local); return; }
    }
}
