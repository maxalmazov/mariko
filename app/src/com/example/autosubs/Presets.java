package com.example.autosubs;

/** Готовые стили субтитров: меняют только внешний вид, положение и размер остаются. */
public final class Presets {
    public static final String[] NAMES = {"Классика", "Кино", "Жёлтый", "Плашка", "Неон", "Комикс", "Тонкий", "Красный", "Mariko", "Постер", "Рукопись", "Журнал"};

    /** Шаблоны: оформление вместе с подсветкой слов и размером. */
    public static final String[] TEMPLATE_NAMES = {"Блогер", "Хайп", "Минимал", "Новости", "Караоке", "Ретро", "Нуар", "Конфетти"};

    private Presets() {}

    public static StyleSettings makeTemplate(StyleSettings base, int i) {
        StyleSettings s = make(base, 0);
        switch (i) {
            case 0: // Блогер: жирный шрифт, жёлтое слово «выпрыгивает»
                s.family = "asset:fonts/Montserrat-ExtraBold.ttf"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000; s.hlMode = 3; s.hlColor = 0xFFFFE600; s.sizePct = 6.5f;
                break;
            case 1: // Хайп
                s.family = "asset:fonts/Unbounded-Bold.ttf"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF6A3DFF; s.hlMode = 2; s.hlColor = 0xFFE9449F; s.sizePct = 6f;
                break;
            case 2: // Минимал
                s.family = "sans-serif-light"; s.bold = false; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFF000000; s.boxOpacity = 35; s.outline = false; s.hlMode = 6; s.hlColor = 0xFFFFFFFF; s.sizePct = 4.8f;
                break;
            case 3: // Новости
                s.family = "asset:fonts/RussoOne-Regular.ttf"; s.bold = false; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFF0B3D91; s.boxOpacity = 92; s.outline = false; s.hlMode = 1; s.hlColor = 0xFFFFD600; s.sizePct = 5f;
                break;
            case 4: // Караоке
                s.family = "casual"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF1A237E; s.hlMode = 4; s.hlColor = 0xFF00E5FF; s.sizePct = 7f;
                break;
            case 5: // Ретро
                s.family = "serif"; s.bold = true; s.textColor = 0xFFFFE0B2;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF5D4037; s.hlMode = 1; s.hlColor = 0xFFFF7043; s.sizePct = 6f;
                break;
            case 6: // Нуар
                s.family = "serif"; s.bold = false; s.italic = true; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFF000000; s.boxOpacity = 70; s.outline = false; s.hlMode = 5; s.hlColor = 0xFFFFFFFF; s.sizePct = 5.5f;
                break;
            default: // Конфетти
                s.family = "asset:fonts/Caveat-Bold.ttf"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFFE9449F; s.hlMode = 3; s.hlColor = 0xFF69F0AE; s.sizePct = 8f;
                break;
        }
        s.posPct = base.posPct;
        s.posXPct = base.posXPct;
        s.rotDeg = base.rotDeg;
        s.maxWidthPct = base.maxWidthPct;
        return s;
    }

    /** Применяет шаблон или сохранённый стиль: всё, кроме положения и поворота. */
    public static void applyFull(StyleSettings target, StyleSettings p) {
        target.family = p.family; target.bold = p.bold; target.italic = p.italic; target.sizePct = p.sizePct;
        target.textColor = p.textColor; target.boxColor = p.boxColor; target.boxOpacity = p.boxOpacity;
        target.outline = p.outline; target.outlineColor = p.outlineColor; target.hlMode = p.hlMode; target.hlColor = p.hlColor;
        target.keywordColor = p.keywordColor; target.keywordPct = p.keywordPct;
    }

    public static StyleSettings make(StyleSettings base, int i) {
        StyleSettings s = new StyleSettings();
        s.posPct = base.posPct;
        s.posXPct = base.posXPct;
        s.rotDeg = base.rotDeg;
        s.hlMode = base.hlMode;
        s.hlColor = base.hlColor;
        s.keywordColor = base.keywordColor;
        s.keywordPct = base.keywordPct;
        s.sizePct = base.sizePct;
        s.maxWidthPct = base.maxWidthPct;
        switch (i) {
            case 0: // Классика
                s.family = "sans-serif"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            case 1: // Кино
                s.family = "sans-serif"; s.bold = false; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFF000000; s.boxOpacity = 60; s.outline = false;
                break;
            case 2: // Жёлтый
                s.family = "sans-serif"; s.bold = true; s.textColor = 0xFFFFEB3B;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            case 3: // Плашка
                s.family = "sans-serif-medium"; s.bold = true; s.textColor = 0xFF000000;
                s.boxColor = 0xFFFFFFFF; s.boxOpacity = 92; s.outline = false;
                break;
            case 4: // Неон
                s.family = "sans-serif"; s.bold = true; s.textColor = 0xFF00E5FF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF1A237E;
                break;
            case 5: // Комикс
                s.family = "casual"; s.bold = true; s.textColor = 0xFFFFD600;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            case 6: // Тонкий
                s.family = "sans-serif-light"; s.bold = false; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            case 7: // Красный
                s.family = "sans-serif"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFFE53935; s.boxOpacity = 92; s.outline = false;
                break;
            case 8: // Mariko
                s.family = "asset:fonts/Unbounded-Bold.ttf"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF6A3DFF;
                break;
            case 9: // Постер
                s.family = "asset:fonts/Montserrat-ExtraBold.ttf"; s.bold = true; s.textColor = 0xFFFFE600;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            case 10: // Рукопись
                s.family = "asset:fonts/Caveat-Bold.ttf"; s.bold = true; s.textColor = 0xFFFFFFFF;
                s.boxOpacity = 0; s.outline = true; s.outlineColor = 0xFF000000;
                break;
            default: // Журнал
                s.family = "asset:fonts/RussoOne-Regular.ttf"; s.bold = false; s.textColor = 0xFFFFFFFF;
                s.boxColor = 0xFFE9449F; s.boxOpacity = 95; s.outline = false;
                break;
        }
        return s;
    }

    public static void apply(StyleSettings target, int i) {
        StyleSettings p = make(target, i);
        target.family = p.family;
        target.bold = p.bold;
        target.italic = p.italic;
        target.textColor = p.textColor;
        target.boxColor = p.boxColor;
        target.boxOpacity = p.boxOpacity;
        target.outline = p.outline;
        target.outlineColor = p.outlineColor;
    }
}
