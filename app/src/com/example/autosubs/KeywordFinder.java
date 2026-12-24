package com.example.autosubs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Выбирает в каждой строке не больше одного ключевого слова: число, иначе имя, иначе длинное слово, редкое в этом видео.
 * Без сети; правила общие с iOS. Правила про имена из языковой системы iOS на Android нет.
 */
final class KeywordFinder {
    private static final int LONG = 7, RARE = 2;

    private static final class Word {
        String key, root;
        /** Первое в предложении (или строке): его заглавная буква ничего не значит. */
        boolean first;
        boolean capital;
        /** Заглавная после первой буквы: аббревиатуры, названия. */
        boolean inner;
    }

    private final Lexicon lex;
    private final Predicate<String> drawable;

    /** drawable — умеет ли телефон нарисовать этот эмодзи. */
    KeywordFinder(Lexicon lex, Predicate<String> drawable) {
        this.lex = lex;
        this.drawable = drawable;
    }

    private static String letters(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().filter(Character::isLetter).forEach(b::appendCodePoint);
        return b.toString();
    }

    private static boolean upper(String s, int from) {
        for (int i = from; i < s.length(); i++) if (Character.isUpperCase(s.charAt(i))) return true;
        return false;
    }

    private List<Word> parse(String line) {
        String[] words = Cue.words(line);
        int spelled = 0;
        boolean shout = true;   // в строке заглавными имён не видно
        for (String w : words) if (!letters(w).isEmpty()) {
            spelled++;
            shout &= w.equals(w.toUpperCase(Locale.ROOT));
        }
        shout &= spelled > 1;
        List<Word> out = new ArrayList<>();
        boolean first = true;
        for (String w : words) {
            Word x = new Word();
            String l = letters(w);
            x.key = WordMatching.key(w);
            x.root = lex.root(x.key);
            x.first = first;
            x.capital = !shout && !l.isEmpty() && Character.isUpperCase(l.charAt(0));
            x.inner = !shout && upper(l, 1);
            out.add(x);
            int e = w.length() - 1;
            while (e >= 0 && "»\"”')".indexOf(w.charAt(e)) >= 0) e--;
            if (e >= 0 && ".!?…".indexOf(w.charAt(e)) >= 0) first = true;
            else if (!x.key.isEmpty()) first = false;
        }
        return out;
    }

    /** Номер ключевого слова каждой строки или −1. */
    int[] find(List<String> lines, Cancel cancel) {
        List<List<Word>> parsed = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (String s : lines) {
            cancel.check();
            List<Word> l = parse(s);
            parsed.add(l);
            for (Word w : l) if (!w.key.isEmpty()) {
                counts.merge(w.root, 1, Integer::sum);
                if (w.capital && !w.first && !lex.isFunctionWord(w.key)) names.add(w.root);
            }
        }
        int[] out = new int[lines.size()];
        for (int n = 0; n < out.length; n++) {
            cancel.check();
            out[n] = -1;
            int kind = 0, rare = 0, len = 0;
            List<Word> l = parsed.get(n);
            for (int i = 0; i < l.size(); i++) {
                Word w = l.get(i);
                if (w.key.isEmpty() || lex.isFunctionWord(w.key)) continue;
                int count = counts.get(w.root), k, r = 0, c = 0;
                if (lex.isNumber(w.key)) k = 3;
                else if (w.inner || (w.capital && names.contains(w.root))) k = 2;
                else if (w.key.length() >= LONG && plain(w.key) && count <= RARE) {
                    k = 1;
                    r = -count;
                    c = w.key.length();
                } else continue;
                // из равных остаётся первое
                if (out[n] >= 0 && (k != kind ? k < kind : r != rare ? r < rare : c <= len)) continue;
                out[n] = i;
                kind = k;
                rare = r;
                len = c;
            }
        }
        return out;
    }

    private static boolean plain(String key) { return key.codePoints().allMatch(c -> Character.isLetter(c) || c == '-'); }

    /** Новые метки строк. Строка, где есть метка, поставленная рукой, остаётся как есть. */
    List<List<WordMark>> mark(List<Cue> cues, boolean emoji, Cancel cancel) {
        List<String> texts = new ArrayList<>();
        for (Cue c : cues) texts.add(c.text);
        int[] at = find(texts, cancel);
        List<List<WordMark>> out = new ArrayList<>();
        for (int n = 0; n < at.length; n++) {
            Cue c = cues.get(n);
            boolean hand = false;
            for (WordMark m : c.marks()) hand |= !m.auto;
            List<WordMark> l = new ArrayList<>();
            if (hand) l = c.marks();
            else if (at[n] >= 0) {
                String e = null;
                if (emoji) for (String s : lex.suggest(Cue.words(c.text)[at[n]])) if (e == null && drawable.test(s)) e = s;
                l.add(new WordMark(at[n], e, true));
            }
            out.add(l);
        }
        return out;
    }
}
