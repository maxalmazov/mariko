package com.example.autosubs;

/**
 * Дорожки под субтитрами: окошки, стикеры, тексты и звук. Считает, где какая строка, и что под пальцем.
 * Свёрнутая группа — одна тонкая строка на всех. Чистая логика — проверяется тестом.
 */
final class LaneLayout {
    static final int WINDOWS = 0, STICKERS = 1, TITLES = 2, AUDIO = 3, COUNT = 4;
    static final String[] NAMES = {"Окошки", "Стикеры", "Тексты", "Звук"};
    /** Больше строк в группе не показываем: лишние ложатся на последнюю. */
    static final int[] MAX_ROWS = {2, 3, 3, 4};
    private static final float GAP = 3, THIN = 12;

    final float[] top = new float[COUNT], row = new float[COUNT];
    final int[] rows = new int[COUNT];
    private final boolean[] folded = new boolean[COUNT];
    private float dp = 1;
    float bottom;

    /**
     * mask — свёрнутые группы (бит на группу), used — сколько строк нужно каждой, empty — строка-подсказка у пустой группы,
     * windowH и laneH — высота строки окошек и остальных.
     */
    void set(float y, float dp, float windowH, float laneH, int mask, int[] used, boolean[] empty) {
        this.dp = dp;
        for (int g = 0; g < COUNT; g++) {
            folded[g] = (mask >> g & 1) != 0 && used[g] > 0;
            row[g] = folded[g] ? THIN * dp : g == WINDOWS ? windowH : laneH;
            rows[g] = folded[g] ? 1 : used[g] > 0 ? Math.min(MAX_ROWS[g], used[g]) : empty[g] ? 1 : 0;
            top[g] = y;
            if (rows[g] > 0) y += rows[g] * (row[g] + GAP * dp) + GAP * dp;
        }
        bottom = y;
    }

    boolean folded(int g) { return folded[g]; }

    /** Верх строки lane группы g; у свёрнутой все строки совпадают. */
    float y(int g, int lane) { return top[g] + (folded[g] ? 0 : Math.max(0, Math.min(rows[g] - 1, lane)) * (row[g] + GAP * dp)); }

    /** Группа под пальцем или −1. Промежуток между группами относится к ближней. */
    int at(float y) {
        int hit = -1;
        for (int g = 0; g < COUNT; g++) if (rows[g] > 0 && y >= top[g] - 1.5f * GAP * dp) hit = g;
        return hit;
    }

    static int toggle(int mask, int g) { return mask ^ 1 << g; }

    /** «Свёрнуто: окошки, звук» для настроек таймлайна. */
    static String describe(int mask) {
        StringBuilder b = new StringBuilder();
        for (int g = 0; g < COUNT; g++) if ((mask >> g & 1) != 0) b.append(b.length() == 0 ? "Свёрнуто: " : ", ").append(NAMES[g].toLowerCase(java.util.Locale.ROOT));
        return b.length() == 0 ? "Все дорожки развёрнуты" : b.toString();
    }
}
