package com.example.autosubs;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

/** Key words and emoji: the cases shared with iOS (tests/jvm/cases/keywords.json, unchanged) and marks after every kind of edit. */
public class KeywordsTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static final String FIRE = "\uD83D\uDD25";

    static String read(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    static Cue cue(String text, double from, int... marked) {
        int n = Cue.words(text).length;
        long s = (long) (from * 1e6);
        Cue c = new Cue(s, s + n * 1_000_000L, text);
        c.wordStartUs = new long[n];
        for (int i = 0; i < n; i++) c.wordStartUs[i] = s + i * 1_000_000L;
        for (int m : marked) c.setMark(new WordMark(m, FIRE, false));
        return c;
    }

    static String marked(List<Cue> l) {
        StringBuilder b = new StringBuilder();
        for (Cue c : l) {
            String[] w = Cue.words(c.text);
            b.append('[');
            for (WordMark m : c.marks()) b.append(b.charAt(b.length() - 1) == '[' ? "" : " ").append(w[m.word]);
            b.append(']');
        }
        return b.toString();
    }

    static String marked(Cue... c) { return marked(Arrays.asList(c)); }

    static List<Cue> list(Cue... c) { return new ArrayList<>(Arrays.asList(c)); }

    public static void main(String[] a) throws Exception {
        Lexicon lex = new Lexicon(read("app/assets/keywords_ru.json"));
        JSONObject cases = new JSONObject(read("tests/jvm/cases/keywords.json"));
        KeywordFinder f = new KeywordFinder(lex, e -> true);
        shared(lex, f, cases);
        rules(lex, f);
        marks();
        emoji(lex);
        tints();
        System.out.println("KeywordsTest ok: " + ok);
    }

    static void shared(Lexicon lex, KeywordFinder f, JSONObject cases) throws Exception {
        JSONArray find = cases.getJSONArray("find"), em = cases.getJSONArray("emoji"), ed = cases.getJSONArray("edits");
        check(find.length() == 18 && em.length() == 17 && ed.length() == 11, "all the cases are there");
        for (int i = 0; i < find.length(); i++) {
            JSONObject c = find.getJSONObject(i);
            List<Cue> cues = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("lines").length(); k++) cues.add(new Cue(0, 1_000_000, c.getJSONArray("lines").getString(k)));
            JSONArray hand = c.optJSONArray("manual");
            for (int k = 0; hand != null && k < hand.length(); k++) cues.get(hand.getJSONArray(k).getInt(0)).setMark(new WordMark(hand.getJSONArray(k).getInt(1), null, false));
            List<List<WordMark>> r = f.mark(cues, false, new Cancel());
            for (int k = 0; k < cues.size(); k++) {
                int want = c.getJSONArray("expect").isNull(k) ? -1 : c.getJSONArray("expect").getInt(k), got = -1;
                for (WordMark m : r.get(k)) if (m.auto) got = m.word;
                check(got == want, c.getString("name") + ", line " + k + ": " + got + " instead of " + want);
            }
        }
        for (int i = 0; i < em.length(); i++) {
            JSONObject c = em.getJSONObject(i);
            List<String> want = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("expect").length(); k++) want.add(c.getJSONArray("expect").getString(k));
            check(lex.suggest(c.getString("word")).equals(want), c.getString("word") + ": " + lex.suggest(c.getString("word")));
        }
        for (int i = 0; i < ed.length(); i++) {
            JSONObject c = ed.getJSONObject(i);
            Cue q = new Cue(0, 1_000_000, c.getString("before"));
            for (int k = 0; k < c.getJSONArray("marked").length(); k++) q.setMark(new WordMark(c.getJSONArray("marked").getInt(k), null, false));
            q.setText(c.getString("after"));
            List<Integer> want = new ArrayList<>(), got = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("expect").length(); k++) want.add(c.getJSONArray("expect").getInt(k));
            for (WordMark m : q.marks()) got.add(m.word);
            check(got.equals(want) && q.text.equals(c.getString("after")), c.getString("name") + ": " + got);
        }
    }

    static void rules(Lexicon lex, KeywordFinder f) {
        Cue hand = new Cue(0, 1, "Мы купили 5 билетов");
        hand.setMark(new WordMark(1, FIRE, false));
        check(f.mark(list(hand), true, new Cancel()).get(0).equals(hand.marks()), "a mark set by hand stays");
        Cue old = new Cue(0, 1, "Мы купили 5 билетов");
        old.setMark(new WordMark(1, null, true));
        check(f.mark(list(old), false, new Cancel()).get(0).equals(Arrays.asList(new WordMark(2, null, true))), "an automatic one is found again");
        Cue fun = new Cue(0, 1, "наш праздник");
        check(f.mark(list(fun), false, new Cancel()).get(0).get(0).emoji == null, "no emoji unless asked");
        check("\uD83C\uDF89".equals(f.mark(list(fun), true, new Cancel()).get(0).get(0).emoji), "asked");
        check(new KeywordFinder(lex, e -> false).mark(list(fun), true, new Cancel()).get(0).get(0).emoji == null, "never one the phone cannot draw");
        Cancel stop = new Cancel();
        stop.flag = true;
        try { f.find(Arrays.asList("раз"), stop); check(false, "must stop"); } catch (java.util.concurrent.CancellationException e) { ok++; }
    }

    static void marks() throws Exception {
        Cue m = cue("a b", 0, 1);
        m.mergeWith(cue("c d e", 2, 0, 2));
        check(marked(m).equals("[b c e]") && FIRE.equals(m.marks().get(2).emoji), "merged: " + marked(m));
        Cue h = cue("a b c d", 0, 0, 2, 3), t = h.splitAfterWord(2, 2_000_000);
        check(marked(h, t).equals("[a][c d]"), "split: " + marked(h, t));
        Cue r = cue("a b c d e", 0, 0, 2, 4);
        SmartCut.removeWord(r, 1, 2);
        check(marked(r).equals("[A e]"), "words removed: " + marked(r));
        List<Cue> l = list(cue("a b c d", 0, 1, 3));
        SmartCut.prepareCues(l, Arrays.asList(new SmartCut.Range(1_800_000, 2_000_000)));
        check(marked(l).equals("[b][d]"), "a pause cut inside a line: " + marked(l));

        // a cut of a word and of a pause through the plan, as the windows of the app do it
        Clip c = new Clip();
        c.srcDurUs = c.durationUs = 6_000_000;
        c.cues = list(cue("a b c d", 0, 0, 3), cue("e f", 4, 1));
        Transcript tr = new Transcript(Arrays.asList(c));
        boolean[] sel = new boolean[tr.tokens.size()];
        int at = 0;
        for (; !"b".equals(tr.tokens.get(at).text); at++) { }
        sel[at] = true;
        CutPlan plan = CutPlan.words(tr, sel);
        List<Clip> clips = new ArrayList<>(Arrays.asList(c));
        plan.apply(clips, new ArrayList<>(), new ArrayList<>(), new AudioItem());
        StringBuilder b = new StringBuilder();
        for (Clip k : clips) b.append(marked(k.cues));
        check(b.toString().replace("[]", "").equals("[A][d][f]"), "a word cut in the transcript: " + b);

        // speed, split and trim of a part
        Clip p = new Clip();
        p.srcDurUs = p.durationUs = 6_000_000;
        p.cues = list(cue("a b", 0, 1), cue("c d", 3, 0));
        p.changeSpeed(2);
        Clip q = p.splitAt(1_250_000);
        check((marked(p.cues) + marked(q.cues)).equals("[b][c]"), "speed and split");
        p.trimTo(500_000, 1_000_000);
        check(marked(p.cues).equals("[b]"), "trim");
        check(marked(p.duplicate().cues).equals("[b]"), "a copy of the part");

        // new recognition: other lines, other times, one word heard differently
        List<Cue> now = WordMatching.keepMarks(list(cue("one two three", 0, 1), cue("two four", 10, 0, 1)),
                list(cue("one", 0), cue("two three", 1.3), cue("Two, five", 10.4)));
        check(marked(now).equals("[][two][Two,]") && FIRE.equals(now.get(1).marks().get(0).emoji), "new recognition: " + marked(now));
        check(marked(WordMatching.keepMarks(list(cue("two", 0, 0)), list(cue("two", 30)))).equals("[]"), "the same word far away is another word");

        // plain text for files
        check(CueBuilder.toSrt(list(cue("one two", 0, 1))).equals("1\n00:00:00,000 --> 00:00:02,000\none two\n\n"), "an .srt file has the text only");
        Clip s = new Clip();
        s.durationUs = 3_000_000;
        s.cues = list(cue("one two", 0, 1));
        List<Cue> track = TimedText.lines(Arrays.asList(s), new ArrayList<>());
        check(track.size() == 1 && track.get(0).text.equals("one two"), "and so does the track");

        // copies and comparison
        Cue x = cue("a b", 0, 1), y = x.copy();
        check(Cue.same(list(x), list(y)), "a copy is the same");
        y.setMark(new WordMark(1, null, false));
        check(!Cue.same(list(x), list(y)) && x.marks().get(0).emoji != null, "and independent");

        // the style
        StyleSettings st = new StyleSettings(), other = st.copy();
        check(st.keywordPct == 100 && st.keywordColor == 0xFF69F0AE, "defaults");
        other.keywordPct = 130;
        check(!st.same(other) && other.copy().same(other) && StyleSettings.fromJson(other.toJson()).same(other), "in copies and saved styles");
        check(StyleSettings.fromJson(new JSONObject("{\"hlMode\":3}")).keywordPct == 100, "an old saved style");
        other.keywordColor = 0xFF010203;
        check(Presets.make(other, 3).keywordColor == 0xFF010203 && Presets.makeTemplate(other, 2).keywordPct == 130, "ready-made looks keep key words as they are");
        Presets.applyFull(st, other);
        check(st.keywordPct == 130, "my own style brings its own");
    }

    static void emoji(Lexicon lex) {
        for (String e : lex.palette()) check(e.equals(EmojiText.last(e)), "a picture of the list: " + e);
        check(EmojiText.last("5 a # * ©") == null, "digits and signs are not pictures");
        check("\u2764\uFE0F".equals(EmojiText.last("x\u2764\uFE0F y")), "a heart with its selector");
        check("\uD83D\uDC4D\uD83C\uDFFD".equals(EmojiText.last("ok \uD83D\uDC4D\uD83C\uDFFD")), "with a skin tone");
        check("\uD83C\uDDF7\uD83C\uDDFA".equals(EmojiText.last("\uD83D\uDD25\uD83C\uDDF7\uD83C\uDDFA")), "a flag is one, the last wins");
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
        check(family.equals(EmojiText.last(family)), "a family is one");
        check("5\uFE0F\u20E3".equals(EmojiText.last("5\uFE0F\u20E3")), "a keycap");
        check("\uD83D\uDC68".equals(EmojiText.last("\uD83D\uDC68\u200D").substring(0, 2)), "a cut sequence does not break anything");
    }

    static void tints() {
        WordTint k = WordTint.KEYWORD, h = WordTint.HIGHLIGHT, x = WordTint.TEXT;
        WordTint[] spoken = {k, h, WordTint.ON_BOX, h, h, k, k, k}, plain = {x, h, WordTint.ON_BOX, h, h, x, x, h}, silent = {x, x, x, x, x, WordTint.DIMMED, x};
        for (int m = 0; m < 8; m++) {
            check(WordTint.of(m, true, true, false) == spoken[m], "the spoken key word, mode " + m);
            check(WordTint.of(m, true, false, true) == k, "the key word at another time, mode " + m);
            check(WordTint.of(m, false, true, false) == plain[m], "another spoken word, mode " + m);
            if (m < 7) check(WordTint.of(m, false, false, false) == silent[m], "another word, mode " + m);
        }
        check(WordTint.of(4, false, false, true) == h, "words already said stay highlighted");
    }
}
