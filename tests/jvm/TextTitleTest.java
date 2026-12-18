package com.example.autosubs;

/** Text titles live in a sticker key: round trip, odd characters, broken keys, labels. */
public class TextTitleTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] args) {
        TextTitle t = new TextTitle();
        t.text = "Привет | мир\nвторая строка";
        t.family = "asset:fonts/Lobster-Regular.ttf";
        t.flags = TextTitle.ITALIC | TextTitle.OUTLINE;
        t.color = 0xFFFFE600;
        t.outlineColor = 0xFF112233;
        t.boxColor = 0x80000000;
        t.boxOpacity = 55;
        String k = t.key();
        check(TextTitle.is(k) && !TextTitle.is("t:WOW|1") && !TextTitle.is(null), "prefix");
        TextTitle b = TextTitle.parse(k);
        check(b.text.equals(t.text), "text with | and newline survives");
        check(b.family.equals(t.family) && b.flags == t.flags, "font and flags survive");
        check(b.color == t.color && b.outlineColor == t.outlineColor && b.boxColor == t.boxColor && b.boxOpacity == 55, "colours survive");
        check(b.italic() && b.outline() && !b.bold(), "flag helpers");
        check(b.key().equals(k), "key is stable");
        TextTitle bad = TextTitle.parse("x:1|fam|zz|qq|0|0|0|Текст");
        check(bad.text.equals("Текст"), "broken numbers keep the text");
        TextTitle old = TextTitle.parse("x:Просто текст");
        check(old.text.equals("Просто текст"), "short key is plain text");
        t.boxOpacity = 300;
        check(TextTitle.parse(t.key()).boxOpacity == 100, "background clamped");
        t.family = "file:/a|b.ttf";
        check(TextTitle.parse(t.key()).text.equals(t.text), "| in a font path does not break the key");
        check(TextTitle.label(k).equals("Привет | мир"), "label is the first line");
        t.text = "Очень длинная надпись для проверки подписи";
        check(TextTitle.label(t.key()).length() == 24 && TextTitle.label(t.key()).endsWith("…"), "long label is shortened");
        check(TextTitle.parse(t.key()).copy().key().equals(TextTitle.parse(t.key()).key()), "copy");
        System.out.println("TextTitleTest ok: " + ok);
    }
}
