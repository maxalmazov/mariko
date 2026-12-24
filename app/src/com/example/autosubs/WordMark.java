package com.example.autosubs;

/** Ключевое слово строки: рисуется своим цветом всё время, пока строка видна. Неизменяемое, поэтому копии строк делят его. */
final class WordMark {
    /** Номер слова в строке. */
    final int word;
    /** Рисуется после слова, в текст не входит; null — без эмодзи. */
    final String emoji;
    /** Поставлено поиском, а не рукой: новый поиск может его заменить. */
    final boolean auto;

    WordMark(int word, String emoji, boolean auto) {
        this.word = word;
        this.emoji = emoji;
        this.auto = auto;
    }

    WordMark at(int index) { return index == word ? this : new WordMark(index, emoji, auto); }

    @Override public boolean equals(Object o) {
        return o instanceof WordMark && ((WordMark) o).word == word && ((WordMark) o).auto == auto && java.util.Objects.equals(((WordMark) o).emoji, emoji);
    }

    @Override public int hashCode() { return word * 31 + (emoji == null ? 0 : emoji.hashCode()) + (auto ? 7 : 0); }

    @Override public String toString() { return word + (emoji == null ? "" : emoji) + (auto ? "*" : ""); }
}
