package com.example.autosubs;

import android.view.View;
import android.widget.ScrollView;

/** Содержимое панели с прокруткой. Не выше 40% экрана и уступает место просмотру: он не бывает уже полоски. */
final class PanelScroll extends ScrollView {
    private final View screen;
    private final View[] others;

    /** screen — всё место редактора, others — что ещё стоит по высоте, кроме просмотра. */
    PanelScroll(EditorActivity e, View screen, View... others) {
        super(e);
        this.screen = screen;
        this.others = others;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    /** Высота панели: full — весь экран, room — место редактора, used — остальные части, head — шапка панели. */
    static int limit(int full, int room, int used, int head) {
        int max = Math.round(full * 0.40f);
        if (room <= 0) return max;   // ещё не измерено
        return Math.max(Math.round(full * 0.22f), Math.min(max, room - used - head - Math.round(full * 0.22f)));
    }

    @Override protected void onMeasure(int w, int h) {
        int used = 0;
        for (View v : others) if (v != null) used += v.getMeasuredHeight();
        int max = limit(getResources().getDisplayMetrics().heightPixels, screen.getHeight(), used, Ui.dp(getContext(), 88));
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
    }
}
