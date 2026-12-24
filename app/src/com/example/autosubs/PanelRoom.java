package com.example.autosubs;

/** Сколько места по высоте получает панель. Всё в пикселях; без Android, проверяется тестом. */
final class PanelRoom {
    private PanelRoom() { }

    /** Доля экрана: у компактного, обычного и крупного таймлайна. Одна для всех вкладок. */
    static final float[] SHARE = {0.46f, 0.38f, 0.28f};
    /** Видео не ниже этого, содержимое панели — не ниже этого, dp. На очень маленьком экране важнее первое. */
    static final int VIDEO = 150, CONTENT = 64;
    /** Экран ниже этого (dp) — маленький: лишние дорожки сворачиваются. */
    static final int SHORT = 700;

    /**
     * Высота содержимого под заголовком панели.
     *
     * @param full  весь экран
     * @param room  место редактора: без строки состояния и системных кнопок; 0 — ещё не измерено
     * @param used  всё, что стоит по высоте, кроме видео и содержимого панели
     * @param head  заголовок панели с отступами, входит в долю панели
     */
    static int content(int full, int room, int used, int head, int size, int video, int least) {
        int want = Math.round(full * SHARE[size]) - head;
        if (room > 0) want = Math.min(want, room - used - video);
        return Math.max(want, least);
    }

    /** Какие группы дорожек свёрнуты: на маленьком экране с открытой панелью — все, кроме той, где выбранный объект. */
    static int folded(int user, boolean small, boolean open, int selected, int unfolded) {
        if (!small || !open) return user;
        int all = (1 << LaneLayout.COUNT) - 1, keep = unfolded | (selected < 0 ? 0 : 1 << selected);
        return (user | all) & ~keep;
    }
}
