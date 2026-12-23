package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

/** Инструмент «Маска» для части видео, фото или окошка: форма, точные значения и правка пальцами на видео. */
final class MaskPanel implements MaskView.Host {
    private final EditorActivity e;
    /** Окошко, чью маску правят; null — часть под линией. */
    private AudioItem window;

    MaskPanel(EditorActivity e) { this.e = e; }

    void open(AudioItem w) {
        window = w;
        e.forceTop = true;
        e.showPanel("mask");
    }

    /** Вкладка, из которой открыли маску: туда же и возвращаемся. */
    String parent() { return window == null ? "video" : "overlay"; }

    boolean forWindow() { return window != null; }

    @Override public Mask mask() {
        if (window != null) return Project.audios.contains(window) ? window.mask : null;
        Clip c = e.clipAt(e.posUs);
        return c == null ? null : c.mask;
    }

    @Override public boolean place(MaskEdit m, int W, int H) {
        if (window != null) return e.stage.ov.windowPlace(StickerStore.overlayKey(window.id, 0), m);
        Clip c = e.clipAt(e.posUs);
        if (c == null) return false;
        float[] p = MovingFrame.picture(c, Project.aspect(), W, H);
        m.place(p[0] + p[2] / 2, p[1] + p[3] / 2, p[2], p[3], 0);
        return true;
    }

    @Override public void onStart() {
        e.player.pause();
        e.updatePlayUi();
        Project.beginGesture();
    }

    @Override public void onChange(Mask n) {
        Mask m = mask();
        if (m == null) return;
        Project.gestureStep();
        m.set(n);
        e.updateUndoUi();
        e.lookChanged();
    }

    @Override public void onEnd() {
        e.endSettingsGesture();
        e.showPanel("mask");   // ползунки показывают новые значения
    }

    @Override public void onTap() { e.togglePlay(); }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout hd = new LinearLayout(e);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(Ui.iconButton(e, R.drawable.ic_back, Ui.TEXT, v -> e.showPanel(parent())));
        hd.addView(Ui.text(e, window == null ? "Маска части" : "Маска окошка", 17, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(hd);
        final Mask m = mask();
        if (m == null) {
            col.addView(Ui.text(e, window == null ? "Сначала добавьте видео." : "Этого окошка больше нет.", 14, Ui.TEXT2, false));
            return col;
        }
        e.exportTiles(col, null, Mask.NAMES, null, m.kind, k -> {
            if (k == mask().kind) return;
            Project.push();
            mask().kind = k;
            e.updateUndoUi();
            e.lookChanged();
            e.showPanel("mask");
        });
        if (!m.on()) {
            col.addView(Ui.text(e, "Маска оставляет видимой только часть картинки. " + behind(), 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
            return col;
        }
        col.addView(Ui.text(e, m.kind == Mask.LINEAR ? "На видео двигайте границу пальцем, двумя пальцами поворачивайте. Стрелка показывает видимую сторону."
                : "На видео двигайте маску пальцем, кружки меняют ширину и высоту, два пальца — размер и поворот.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        pct(col, "Влево – вправо", 0, 100, () -> m().cx, v -> m().cx = v);
        pct(col, "Вверх – вниз", 0, 100, () -> m().cy, v -> m().cy = v);
        if (m.kind != Mask.LINEAR) {
            pct(col, "Ширина", 5, 150, () -> m().w, v -> m().w = v);
            pct(col, "Высота", 5, 150, () -> m().h, v -> m().h = v);
        }
        slider(col, "Поворот", -180, 180, "°", () -> Math.round(m().rot), v -> m().rot = v);
        pct(col, "Мягкий край", 0, 50, () -> m().feather, v -> m().feather = v);
        col.addView(Ui.switchRow(e, "Наоборот", "Показать то, что снаружи маски", m.invert, on -> {
            Project.push();
            m().invert = on;
            e.updateUndoUi();
            e.lookChanged();
            e.showPanel("mask");
        }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(Ui.actionChip(e, R.drawable.ic_undo, "Вернуть в центр", false, v -> {
            Project.beginGesture();
            Project.gestureStep();
            Mask d = new Mask();
            d.kind = m().kind;
            m().set(d);
            e.endSettingsGesture();
            e.lookChanged();
            e.showPanel("mask");
        }), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        col.addView(Ui.text(e, behind(), 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        return col;
    }

    private String behind() {
        return window == null ? "За маской у части видео — чёрный фон, и в просмотре, и в готовом видео." : "Действует вместе с формой окошка, мягким краем и хромакеем.";
    }

    /** Отмена подменяет объект маски, поэтому каждый раз берём нынешний. */
    private Mask m() {
        Mask m = mask();
        return m == null ? new Mask() : m;
    }

    private interface Get { float get(); }

    private interface Put { void set(float v); }

    private void pct(LinearLayout col, String title, int min, int max, Get get, Put put) {
        slider(col, title, min, max, "%", () -> Math.round(get.get() * 100), v -> put.set(v / 100f));
    }

    private void slider(LinearLayout col, String title, int min, int max, String unit, java.util.function.IntSupplier get, Ui.IntCb set) {
        col.addView(e.projectSlider(title, min, max, unit, get, v -> {
            set.on(v);
            e.lookChanged();
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
    }
}
