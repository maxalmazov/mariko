package com.example.autosubs;

import android.widget.LinearLayout;

/** Инструмент «Маска» для части видео, фото или окошка: форма, точные значения и правка пальцами на видео. */
final class MaskPanel extends FocusMode.Tool implements MaskView.Host {
    private final EditorActivity e;
    /** Окошко, чью маску правят; null — часть под линией. */
    private AudioItem window;

    MaskPanel(EditorActivity e) { this.e = e; }

    private int page;

    void open(AudioItem w) {
        window = w;
        page = 0;
        if (w != null) {   // окошко должно быть видно
            Sticker st = e.overlaySticker(w);
            if (st != null && (e.posUs < st.startUs || e.posUs >= st.endUs)) e.setPos(Math.min(st.startUs + 50_000, Math.max(st.startUs, st.endUs - 10_000)), false);
        }
        e.focus.start(this);
    }

    @Override String title() { return "Маска"; }

    /** Два пальца меняют саму маску. */
    @Override boolean zooms() { return false; }

    @Override boolean shows(Sticker st) { return window != null && StickerStore.isOverlay(st.key) && StickerStore.overlayId(st.key) == window.id; }

    @Override void open() { e.stage.mask.show(this); }

    @Override void closed() { e.stage.mask.show(null); }

    @Override void moved() { e.stage.mask.invalidate(); }

    /** Маленькое окошко показано крупно: иначе на нём ни во что не попасть. */
    @Override void placed() {
        MaskEdit m = new MaskEdit();
        if (window == null || !place(m, 1, 1)) return;
        float[] r = e.stage.rest();
        e.focus.frameOn(m.px * r[0] + r[1], m.py * r[0] + r[2], m.pw * r[0], m.ph * r[0]);
    }

    @Override String[] pages() {
        Mask m = mask();
        return m == null || !m.on() ? null : m.kind == Mask.LINEAR ? new String[]{"Форма", "Край", "Место", "Поворот"} : new String[]{"Форма", "Край", "Место", "Поворот", "Размер"};
    }

    @Override int page() { return page; }

    @Override void page(int i) { page = i; }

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
        e.focus.refresh();   // ползунки показывают новые значения
    }

    @Override public void onTap() { e.togglePlay(); }

    private void note(LinearLayout col, String s) { col.addView(Ui.text(e, s, Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 4)); }

    @Override void fill(LinearLayout col) {
        final Mask m = mask();
        if (m == null) {
            note(col, window == null ? "Сначала добавьте видео." : "Этого окошка больше нет.");
            return;
        }
        if (!m.on()) page = 0;
        if (page >= 4 && m.kind == Mask.LINEAR) page = 0;
        switch (page) {
            case 0:
                note(col, !m.on() ? "Маска оставляет видимой часть картинки. " + behind() : m.kind == Mask.LINEAR ? "Палец двигает границу, два — поворачивают. Стрелка показывает видимую сторону."
                        : "Палец двигает маску, кружки меняют стороны, два пальца — размер и поворот.");
                col.addView(Kit.choice(e, "Форма", Mask.NAMES, m.kind, k -> {
                    if (k != mask().kind) edit(() -> mask().kind = k);
                }), Ui.lp(e, -1, -2, 0, 0, 0, 4));
                break;
            case 1:
                pct(col, "Мягкий край", 0, 50, () -> m().feather, v -> m().feather = v);
                col.addView(Ui.switchRow(e, "Наоборот", "Показать то, что снаружи маски", m.invert, on -> edit(() -> m().invert = on)), Ui.lp(e, -1, -2, 0, 4, 0, 0));
                break;
            case 2:
                pct(col, "Влево – вправо", 0, 100, () -> m().cx, v -> m().cx = v);
                pct(col, "Вверх – вниз", 0, 100, () -> m().cy, v -> m().cy = v);
                break;
            case 3:
                slider(col, "Поворот", -180, 180, "°", () -> Math.round(m().rot), v -> m().rot = v);
                col.addView(Kit.secondary(e, R.drawable.ic_undo, "Вернуть в центр", v -> edit(() -> {
                    Mask d = new Mask();
                    d.kind = m().kind;
                    m().set(d);
                })), Ui.lp(e, -2, -2, 0, 4, 0, 0));
                break;
            default:
                pct(col, "Ширина", 5, 150, () -> m().w, v -> m().w = v);
                pct(col, "Высота", 5, 150, () -> m().h, v -> m().h = v);
        }
    }

    private void edit(Runnable change) {
        Project.beginGesture();
        Project.gestureStep();
        change.run();
        e.endSettingsGesture();
        e.lookChanged();
        e.stage.mask.invalidate();
        e.focus.refresh();
    }

    private String behind() {
        return window == null ? "За ней чёрный фон." : "Действует вместе с формой и хромакеем.";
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
            e.stage.mask.invalidate();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
    }
}
