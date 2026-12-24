package com.example.autosubs;

import android.view.View;

import java.util.Map;
import java.util.WeakHashMap;

/** Что убрано с экрана и почему. Одну и ту же часть могут попросить убрать двое: вернётся она, когда не мешает никому. */
final class Aside {
    /** Набор текста, фокус, настройка одного инструмента, маленькое окно, свёрнутая панель. */
    static final int TYPING = 1, FOCUS = 2, ADJUST = 4, WINDOW = 8, FOLDED = 16;

    private final Map<View, Integer> why = new WeakHashMap<>();

    void hide(int reason, boolean on, View... views) {
        for (View v : views) {
            if (v == null) continue;
            Integer was = why.get(v);
            int now = was == null ? 0 : was;
            now = on ? now | reason : now & ~reason;
            why.put(v, now);
            int to = now == 0 ? View.VISIBLE : View.GONE;
            if (v.getVisibility() != to) v.setVisibility(to);
        }
    }
}
