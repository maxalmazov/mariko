package com.example.autosubs;

/** Кому сколько места, пока открыта клавиатура. Всё в пикселях; без Android, проверяется тестом. */
final class TypingRoom {
    private TypingRoom() {}

    /** Больше этой доли оставшегося места панель не берёт, если ей не тесно. */
    static final float PANEL_SHARE = 0.62f;

    /**
     * Наибольшая высота панели.
     *
     * @param left    место над клавиатурой без верхней строки, кнопки «Готово» и отступов: его делят просмотр и панель
     * @param preview столько хочется оставить просмотру
     * @param field   высота поля, в котором печатают, вместе с отступами: оно важнее просмотра
     */
    static int panel(int left, int preview, int field) {
        left = Math.max(0, left);
        int p = Math.min(Math.round(left * PANEL_SHARE), left - preview);
        return Math.min(left, Math.max(p, field));
    }

    /** Прокрутка, при которой поле [top, bottom) видно целиком. Если оно выше окна — видно строку с курсором. */
    static int scroll(int now, int view, int content, int top, int bottom, int caretTop, int caretBottom) {
        if (bottom - top > view) {
            top = Math.max(top, caretTop);
            bottom = Math.min(bottom, caretBottom);
        }
        int y = now;
        if (bottom > y + view) y = bottom - view;
        if (top < y) y = top;
        return Math.max(0, Math.min(y, Math.max(0, content - view)));
    }

    /**
     * Прижата ли к низу клавиатура: она отняла место у окна. Плавающая ничего не отнимает, а узкая полоска
     * (подсказки при внешней клавиатуре) — не повод прятать дорожки.
     */
    static boolean docked(int keyboard, int window) { return keyboard > 0 && keyboard >= window * 0.15f; }
}
