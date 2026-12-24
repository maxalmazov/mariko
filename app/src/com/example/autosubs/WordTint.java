package com.example.autosubs;

/**
 * Какого цвета слово, когда звучащее слово может быть и ключевым. Там, где подсветка — цвет или плашка, на этот миг
 * побеждает она; размер и эмодзи остаются. В остальных режимах ключевое слово сохраняет свой цвет.
 */
enum WordTint {
    TEXT, DIMMED, HIGHLIGHT, ON_BOX, KEYWORD;

    /** mode — StyleSettings.hlMode; 0, если подсветки сейчас нет. */
    static WordTint of(int mode, boolean keyword, boolean spoken, boolean said) {
        switch (mode) {
            case 1: case 3: if (spoken) return HIGHLIGHT; break;
            case 2: if (spoken) return ON_BOX; break;
            case 4: if (spoken || (said && !keyword)) return HIGHLIGHT; break;
            case 5: if (!spoken && !keyword) return DIMMED; break;
            case 7: if (!keyword) return HIGHLIGHT; break;
            default: break;
        }
        return keyword ? KEYWORD : TEXT;
    }
}
