package com.example.autosubs;

/** Сколько места по высоте получает панель. Всё в пикселях; без Android, проверяется тестом. */
final class PanelRoom {
    private PanelRoom() { }

    /** Доля экрана у открытой панели. */
    static final float SHARE = 0.38f;
    /** Видео рядом с обычным таймлайном не ниже этого, содержимое панели — тоже, dp. На очень маленьком экране важнее первое. */
    static final int VIDEO = 150, CONTENT = 64;
    /** Высота обычного таймлайна с субтитрами и одной дорожкой: по ней считается панель, чтобы она не зависела от его размера, dp. */
    static final int TIMELINE = 150;
    /** Экран ниже этого (dp) — маленький. */
    static final int SHORT = 700;

    /**
     * Высота содержимого под заголовком панели. Таймлайн крупнее или мельче — меняется видео, а не она.
     *
     * @param full     весь экран
     * @param room     место редактора: без строки состояния и системных кнопок; 0 — ещё не измерено
     * @param fixed    всё, что стоит по высоте, кроме видео, таймлайна и панели
     * @param head     заголовок панели, входит в её долю
     * @param timeline обычный таймлайн
     */
    static int content(int full, int room, int fixed, int head, int timeline, int video, int least) {
        int want = Math.round(full * SHARE) - head;
        if (room > 0) want = Math.min(want, room - fixed - head - timeline - video);
        return Math.max(want, least);
    }

    /** Все группы дорожек свёрнуты, кроме той, где выбранный объект. */
    static int only(int selected) { return (1 << LaneLayout.COUNT) - 1 & ~(selected < 0 ? 0 : 1 << selected); }
}
