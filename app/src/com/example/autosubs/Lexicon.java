package com.example.autosubs;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Списки слов для ключевых слов и эмодзи: assets/keywords_ru.json, тот же файл, что у iOS.
 * Образец — основа, за которой может идти одно из окончаний, или точное слово после «=».
 */
final class Lexicon {
    private final Set<String> endings = new HashSet<>(), functionWords = new HashSet<>();
    private final List<String> numbers = new ArrayList<>(), emoji = new ArrayList<>();
    private final List<List<String>> emojiWords = new ArrayList<>();

    private static volatile Lexicon shared;

    /** Читается один раз; не на главном потоке это незаметно, на главном — около 10 мс. */
    static Lexicon get(android.content.Context c) {
        Lexicon l = shared;
        if (l != null) return l;
        try (java.io.InputStream in = c.getAssets().open("keywords_ru.json")) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            l = new Lexicon(o.toString("UTF-8"));
        } catch (Exception e) {
            throw new IllegalStateException("keywords_ru.json", e);
        }
        return shared = l;
    }

    Lexicon(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        fill(endings, o.getJSONArray("endings"));
        fill(functionWords, o.getJSONArray("functionWords"));
        fill(numbers, o.getJSONArray("numbers"));
        JSONArray e = o.getJSONArray("emoji");
        for (int i = 0; i < e.length(); i++) {
            emoji.add(e.getJSONObject(i).getString("emoji"));
            List<String> w = new ArrayList<>();
            fill(w, e.getJSONObject(i).getJSONArray("words"));
            emojiWords.add(w);
        }
    }

    private static void fill(java.util.Collection<String> to, JSONArray a) throws Exception { for (int i = 0; i < a.length(); i++) to.add(a.getString(i)); }

    private boolean matches(String key, String pattern) {
        if (pattern.startsWith("=")) return key.equals(pattern.substring(1));
        return key.startsWith(pattern) && (key.length() == pattern.length() || endings.contains(key.substring(pattern.length())));
    }

    private boolean any(String key, List<String> patterns) {
        for (String p : patterns) if (matches(key, p)) return true;
        return false;
    }

    boolean isFunctionWord(String key) { return functionWords.contains(key); }

    /** Число цифрами или словом. */
    boolean isNumber(String key) {
        for (int i = 0; i < key.length(); i++) {
            int t = Character.getType(key.charAt(i));
            if (t == Character.DECIMAL_DIGIT_NUMBER || t == Character.LETTER_NUMBER || t == Character.OTHER_NUMBER) return true;
        }
        return any(key, numbers);
    }

    /** Слово без окончания: примерно одно и то же для всех его форм. Остаётся не меньше трёх букв. */
    String root(String key) {
        for (int n = Math.min(5, key.length() - 3); n > 0; n--) if (endings.contains(key.substring(key.length() - n))) return key.substring(0, key.length() - n);
        return key;
    }

    /** Эмодзи, которые подходят слову в любой форме; самый известный первый. */
    List<String> suggest(String word) {
        List<String> out = new ArrayList<>();
        String k = WordMatching.key(word);
        if (!k.isEmpty()) for (int i = 0; i < emoji.size(); i++) if (any(k, emojiWords.get(i))) out.add(emoji.get(i));
        return out;
    }

    /** Все эмодзи списка по одному разу. */
    List<String> palette() { return new ArrayList<>(new LinkedHashSet<>(emoji)); }
}
