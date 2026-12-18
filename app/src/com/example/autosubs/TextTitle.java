package com.example.autosubs;

/**
 * Текст в кадре (как «Текст» в версии для iPhone): любая надпись на любое время, отдельно от субтитров.
 * Живёт как стикер с ключом «x:…», поэтому сразу умеет всё, что умеют стикеры: время на таймлайне,
 * перетаскивание, масштаб и поворот пальцами, анимацию, движение по ключам, отмену, черновики и экспорт.
 * Ключ хранит текст и оформление; разбор без Android — проверяется тестом.
 */
public final class TextTitle {
    public static final String PREFIX = "x:";
    public static final int BOLD = 1, ITALIC = 2, OUTLINE = 4;

    public String text = "Текст";
    public String family = "asset:fonts/Montserrat-ExtraBold.ttf";
    public int flags = BOLD | OUTLINE;
    public int color = 0xFFFFFFFF;
    public int outlineColor = 0xFF000000;
    public int boxColor = 0xFF000000;
    public int boxOpacity = 0;   // 0..100

    public static final int[] COLORS = {0xFFFFFFFF, 0xFF000000, 0xFFFFE600, 0xFFFF4D4D, 0xFF4DA3FF, 0xFF3DDC84, 0xFFE9449F, 0xFFFF8A1F};

    public boolean bold() { return (flags & BOLD) != 0; }
    public boolean italic() { return (flags & ITALIC) != 0; }
    public boolean outline() { return (flags & OUTLINE) != 0; }

    public static boolean is(String key) { return key != null && key.startsWith(PREFIX); }

    public TextTitle copy() {
        TextTitle t = new TextTitle();
        t.text = text; t.family = family; t.flags = flags; t.color = color;
        t.outlineColor = outlineColor; t.boxColor = boxColor; t.boxOpacity = boxOpacity;
        return t;
    }

    /** «x:1|шрифт|флаги|цвет|обводка|фон|прозрачность фона|текст» — текст последним, в нём можно всё. */
    public String key() {
        String fam = family == null ? "sans-serif" : family.replace('|', '/');
        return PREFIX + "1|" + fam + "|" + flags + "|" + Integer.toHexString(color) + "|" + Integer.toHexString(outlineColor)
                + "|" + Integer.toHexString(boxColor) + "|" + Math.max(0, Math.min(100, boxOpacity)) + "|" + (text == null ? "" : text);
    }

    /** Разбор ключа; испорченный ключ даёт текст по умолчанию, а не ошибку. */
    public static TextTitle parse(String key) {
        TextTitle t = new TextTitle();
        if (!is(key)) return t;
        String[] p = key.substring(PREFIX.length()).split("\\|", 8);
        if (p.length < 8) {
            t.text = key.substring(PREFIX.length());
            return t;
        }
        try {
            t.family = p[1];
            t.flags = Integer.parseInt(p[2]);
            t.color = (int) Long.parseLong(p[3], 16);
            t.outlineColor = (int) Long.parseLong(p[4], 16);
            t.boxColor = (int) Long.parseLong(p[5], 16);
            t.boxOpacity = Integer.parseInt(p[6]);
        } catch (RuntimeException ignored) { }
        t.text = p[7];
        return t;
    }

    /** Подпись для таймлайна и списков: первая строка, не длиннее 24 знаков. */
    public static String label(String key) {
        String s = parse(key).text.trim();
        int nl = s.indexOf('\n');
        if (nl >= 0) s = s.substring(0, nl);
        return s.length() > 24 ? s.substring(0, 23) + "…" : s;
    }
}
