package com.example.autosubs;

import android.graphics.Bitmap;
import android.view.View;
import android.widget.LinearLayout;

/** «Кадр»: какая область картинки видна — у части видео, фото или видео поверх. */
final class CropTool extends FocusMode.Tool {
    interface Frame { Bitmap read() throws Exception; }

    interface Put { void set(float l, float t, float r, float b); }

    private static final String[] NAMES = {"Свободно", "Как есть", "9:16", "1:1", "4:5", "16:9", "Сброс"};
    private static final float[] RATIOS = {0, -2, 9 / 16f, 1, 4 / 5f, 16 / 9f, -1};

    private final EditorActivity e;
    private final CropView view;
    private final Put put;
    /** Подпись переключателя «для всех» или null, если второй такой части нет. */
    private final String everywhere;
    boolean all;
    private int ratio;
    private float aspect;

    CropTool(EditorActivity e, float[] crop, float aspect, Bitmap now, Frame big, String everywhere, Put put) {
        this.e = e;
        this.put = put;
        this.everywhere = everywhere;
        this.aspect = aspect;
        all = everywhere != null;
        view = new CropView(e, e.focus.lens);
        view.setFrameAspect(aspect);
        view.setCrop(crop[0], crop[1], crop[2], crop[3]);
        if (now != null) view.setFrame(now);
        e.pool.submit(() -> {   // кадр побольше для точной обрезки
            Bitmap b = null;
            try { b = big.read(); } catch (Throwable ignored) { }
            final Bitmap f = b;
            if (f != null) e.ui.post(() -> {
                this.aspect = f.getWidth() / (float) f.getHeight();
                view.setFrame(f);
            });
        });
    }

    @Override String title() { return "Кадр"; }

    @Override View canvas() { return view; }

    @Override void fill(LinearLayout col) {
        col.addView(Ui.text(e, "Тяните углы и стороны рамки или двигайте её целиком. Двумя пальцами картинка ближе.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 4));
        LinearLayout row = new LinearLayout(e);
        for (int i = 0; i < NAMES.length; i++) {
            final int k = i;
            row.addView(Kit.chip(e, NAMES[i], i == ratio, v -> {
                float r = RATIOS[k];
                if (r == -1) view.reset(); else view.setLock(r == -2 ? aspect : r);
                ratio = r == -1 ? 0 : k;
                e.focus.refresh();
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscrollReal(e, row), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        if (everywhere != null) col.addView(Kit.chip(e, everywhere, all, v -> {
            all = !all;
            e.focus.refresh();
        }), Ui.lp(e, -2, -2, 0, 2, 0, 0));
    }

    @Override void done() {
        float[] q = view.getCrop();
        put.set(q[0], q[1], q[2], q[3]);
    }
}
