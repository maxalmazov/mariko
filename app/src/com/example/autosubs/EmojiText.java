package com.example.autosubs;

/** Эмодзи в набранном тексте. Своя таблица: свойства символов в самой системе есть не на всех телефонах. */
final class EmojiText {
    private EmojiText() {}

    /** Знаки основной плоскости, которые сразу рисуются цветной картинкой (Emoji_Presentation). */
    private static final int[] PICTURES = {0x231A, 0x231B, 0x23E9, 0x23EC, 0x23F0, 0x23F0, 0x23F3, 0x23F3, 0x25FD, 0x25FE, 0x2614, 0x2615, 0x2648, 0x2653,
            0x267F, 0x267F, 0x2693, 0x2693, 0x26A1, 0x26A1, 0x26AA, 0x26AB, 0x26BD, 0x26BE, 0x26C4, 0x26C5, 0x26CE, 0x26CE, 0x26D4, 0x26D4, 0x26EA, 0x26EA,
            0x26F2, 0x26F3, 0x26F5, 0x26F5, 0x26FA, 0x26FA, 0x26FD, 0x26FD, 0x2705, 0x2705, 0x270A, 0x270B, 0x2728, 0x2728, 0x274C, 0x274C, 0x274E, 0x274E,
            0x2753, 0x2755, 0x2757, 0x2757, 0x2795, 0x2797, 0x27B0, 0x27B0, 0x27BF, 0x27BF, 0x2B1B, 0x2B1C, 0x2B50, 0x2B50, 0x2B55, 0x2B55};

    private static boolean picture(int c) {
        if (c >= 0x1F000 && c <= 0x1FAFF) return !tone(c);
        for (int i = 0; i < PICTURES.length; i += 2) if (c >= PICTURES[i] && c <= PICTURES[i + 1]) return true;
        return false;
    }

    private static boolean tone(int c) { return c >= 0x1F3FB && c <= 0x1F3FF; }

    private static boolean flag(int c) { return c >= 0x1F1E6 && c <= 0x1F1FF; }

    /** Последний эмодзи в тексте целиком (с цветом кожи, флагом, семьёй) или null. */
    static String last(String s) {
        String found = null;
        for (int i = 0; i < s.length(); ) {
            int a = i, c = s.codePointAt(i);
            boolean pic = picture(c);
            i += Character.charCount(c);
            if (flag(c) && i < s.length() && flag(s.codePointAt(i))) i += 2;
            while (i < s.length()) {
                int n = s.codePointAt(i);
                if (n == 0xFE0F || n == 0x20E3) pic = true;
                else if (n == 0x200D && i + 1 < s.length()) i += 1;   // дальше — ещё одна картинка той же группы
                else if (!tone(n) && !(n >= 0xE0020 && n <= 0xE007F)) break;
                if (n == 0x200D) n = s.codePointAt(i);
                i += Character.charCount(n);
            }
            if (pic) found = s.substring(a, i);
        }
        return found;
    }
}
