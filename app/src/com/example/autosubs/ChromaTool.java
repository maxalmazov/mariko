package com.example.autosubs;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

/** Цвет хромакея: на странице «Цвет» — кадр одного окошка во весь экран с лупой, на остальных — готовый вид и ползунки. */
final class ChromaTool extends FocusMode.Tool {
    static final int GREEN = 0x00B140, BLUE = 0x0047BB;
    private static final String[] PAGES = {"Цвет", "Порог", "Мягкость края", "Убрать оттенок"};

    private final EditorActivity e;
    private final AudioItem a;
    private final ColorPickView view;
    /** Цвет, взятый с видео: к нему можно вернуться после «Зелёный» и «Синий». */
    private int picked = -1;
    private int page;
    private long asked = -1;
    private volatile Object ticket;
    private final Runnable read = this::frame;

    ChromaTool(EditorActivity e, AudioItem a) {
        this.e = e;
        this.a = a;
        if (a.keyColor != GREEN && a.keyColor != BLUE) picked = a.keyColor;
        view = new ColorPickView(e, e.focus.lens, rgb -> {
            picked = rgb;
            color(rgb);
        });
    }

    @Override String title() { return "Цвет фона"; }

    @Override View canvas() { return page == 0 ? view : null; }

    @Override long[] time() { return new long[]{a.startUs, a.startUs + a.durUs - 1}; }

    @Override boolean shows(Sticker st) { return StickerStore.isOverlay(st.key) && StickerStore.overlayId(st.key) == a.id; }

    @Override String[] pages() { return PAGES; }

    @Override int page() { return page; }

    @Override void page(int i) {
        boolean turn = (i == 0) != (page == 0);
        page = i;
        if (!turn) return;
        e.focus.lens.reset();
        if (i > 0) placed();
    }

    @Override void open() {
        a.keyOn = true;
        if (e.posUs < a.startUs || e.posUs >= a.startUs + a.durUs) e.setPos(Math.min(a.startUs + 50_000, a.startUs + a.durUs - 1), false);   // кадр берётся там, где окошко видно
        frame();
    }

    /** Результат показан на основном видео, окошко — крупно. */
    @Override void placed() {
        if (page == 0) return;
        MaskEdit m = new MaskEdit();
        if (!e.stage.ov.windowPlace(StickerStore.overlayKey(a.id, 0), m)) return;
        float[] r = e.stage.rest();
        e.focus.frameOn(m.px * r[0] + r[1], m.py * r[0] + r[2], m.pw * r[0], m.ph * r[0]);
    }

    @Override void moved() {
        e.ui.removeCallbacks(read);
        if (page == 0) e.ui.postDelayed(read, 120);
    }

    @Override void closed() {
        ticket = null;
        e.ui.removeCallbacks(read);
    }

    private void frame() {
        final long local = Math.max(0, Math.min(a.durUs - 1, e.posUs - a.startUs));
        if (local == asked) return;
        asked = local;
        final Object mine = ticket = new Object();
        final AudioItem copy = a.copy();
        final Sticker st = e.overlaySticker(a);
        final int shape = st == null ? 0 : StickerStore.overlayShape(st.key);
        e.pool.submit(() -> {
            if (ticket != mine) return;   // линию уже сдвинули или режим закрыли
            Bitmap b = null;
            try { b = OverlayFrames.plain(e, copy, shape, local); } catch (Exception ignored) { }
            final Bitmap f = b;
            final int[] px = f == null ? null : new int[f.getWidth() * f.getHeight()];
            if (f != null) f.getPixels(px, 0, f.getWidth(), 0, 0, f.getWidth(), f.getHeight());
            e.ui.post(() -> {
                if (e.isDestroyed() || ticket != mine) return;
                if (f == null) Message.show(e, "Не удалось прочитать кадр");
                else view.frame(f, px);
            });
        });
    }

    private void color(int rgb) {
        if (a.keyColor != rgb) {
            a.keyColor = rgb;
            changed();
        }
        e.focus.refresh();
    }

    private void changed() {
        e.updateStageStickers();
        e.scheduleAutosave();
    }

    @Override void fill(LinearLayout col) {
        if (page == 0) {
            col.addView(Ui.text(e, "Ведите пальцем по фону: цвет виден в лупе. Метку можно сдвинуть точнее.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 2));
            LinearLayout row = new LinearLayout(e);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Kit.chip(e, "Зелёный", a.keyColor == GREEN, v -> color(GREEN)), Ui.lp(e, -2, -2, 0, 0, 6, 0));
            row.addView(Kit.chip(e, "Синий", a.keyColor == BLUE, v -> color(BLUE)), Ui.lp(e, -2, -2, 0, 0, 10, 0));
            if (picked >= 0) {
                View dot = Kit.colour(e, picked, a.keyColor == picked, v -> color(picked));
                dot.setContentDescription("Цвет с видео" + (a.keyColor == picked ? ", выбран" : ""));
                row.addView(dot);
            }
            col.addView(row, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (page == 1) slider(col, "Порог", "", () -> a.keySim, v -> a.keySim = v, "Больше порог — убирается больше оттенков фона. Пропадают края лица или одежды — уменьшите.");
        else if (page == 2) slider(col, "Мягкость края", "", () -> a.keySmooth, v -> a.keySmooth = v, "Насколько плавно фон переходит в прозрачный.");
        else slider(col, "Убрать оттенок", "%", () -> a.keySpill, v -> a.keySpill = v, "Убирает с краёв отсвет цвета фона.");
    }

    private void slider(LinearLayout col, String title, String unit, java.util.function.IntSupplier get, Ui.IntCb set, String hint) {
        col.addView(Ui.text(e, hint, Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 4));
        col.addView(e.projectSlider(title, 0, 100, unit, get, v -> {
            set.on(v);
            changed();
        }), new LinearLayout.LayoutParams(-1, -2));
    }
}
