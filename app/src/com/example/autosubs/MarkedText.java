package com.example.autosubs;

import android.graphics.Paint;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.LineHeightSpan;
import android.text.style.RelativeSizeSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Строка субтитров с ключевыми словами: свой размер, свой цвет, эмодзи после слова. Переносы считаются по размерам,
 * которые не зависят от звучащего слова, поэтому при подсветке строки и высота блока не прыгают.
 */
final class MarkedText {
    /** Во сколько раз больше звучащее слово в режиме «Выпрыгивает». */
    static final float POP = 1.22f;
    /** Неразрывный пробел: эмодзи не уходит на другую строку от своего слова. */
    private static final char GAP = '\u00A0';
    private static final int KEEP = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;

    /** Текст заливки и обводки (в обводке эмодзи прозрачные). */
    CharSequence fill, stroke;
    /** Звучащее слово без эмодзи; −1 — нет. */
    int from = -1, to = -1;
    /** Размер звучащего слова относительно остальных. */
    float scale = 1;
    /** Ширина раскладки: строки уже разбиты, переносить их ещё раз нельзя. */
    int width;
    /** Ширина самой длинной строки без подсветки: блок не становится у́же, когда слово перестало выпрыгивать. */
    float steady;

    /** mode — подсветка или 0, если сейчас ничего не звучит. */
    static MarkedText build(String text, StyleSettings s, TextPaint paint, int maxW, int mode, int active, List<WordMark> marks) {
        List<String> words = new ArrayList<>();
        List<Integer> at = new ArrayList<>();
        Matcher m = Pattern.compile("\\S+").matcher(text);
        while (m.find()) {
            words.add(m.group());
            at.add(m.start());
        }
        int n = words.size(), act = mode > 0 ? Math.min(active, n - 1) : -1;
        WordMark[] mark = new WordMark[n];
        for (WordMark k : marks) if (k.word < n) mark[k.word] = k;
        float[] size = new float[n], spoken = new float[n];
        String[] all = new String[n];
        TextPaint big = new TextPaint(paint);
        for (int i = 0; i < n; i++) {
            all[i] = mark[i] == null || mark[i].emoji == null ? words.get(i) : words.get(i) + GAP + mark[i].emoji;
            size[i] = mark[i] == null ? 1 : Math.max(1, s.keywordPct / 100f);
            spoken[i] = i == act && mode == 3 ? Math.max(size[i], POP) : size[i];
            if (mark[i] == null) continue;
            // увеличенное слово не шире строки: иначе его пришлось бы рвать посередине
            float w = big.measureText(all[i]), fit = w <= 0 ? 1 : Math.max(1, maxW / w);
            size[i] = Math.min(size[i], fit);
            spoken[i] = Math.min(spoken[i], fit);
        }
        MarkedText r = new MarkedText();
        int[] line = new int[n];
        if (mode == 7) for (int i = 0; i < n; i++) line[i] = i == act ? 0 : -1;   // «одно слово»: видно только звучащее
        else {
            SpannableStringBuilder b = new SpannableStringBuilder();
            int[] st = new int[n];
            for (int i = 0; i < n; i++) {
                b.append(text.substring(i == 0 ? 0 : at.get(i - 1) + words.get(i - 1).length(), at.get(i)));
                st[i] = b.length();
                b.append(all[i]);
                if (size[i] != 1) b.setSpan(new RelativeSizeSpan(size[i]), st[i], b.length(), KEEP);
            }
            StaticLayout l = layout(b, paint, maxW);
            for (int i = 0; i < n; i++) line[i] = l.getLineForOffset(st[i]);
        }
        SpannableStringBuilder f = new SpannableStringBuilder(), o = new SpannableStringBuilder(), calm = new SpannableStringBuilder();
        int prev = -1;
        for (int i = 0; i < n; i++) {
            if (line[i] < 0) continue;
            if (f.length() > 0) for (SpannableStringBuilder b : new SpannableStringBuilder[]{f, o, calm}) b.append(line[i] != prev ? '\n' : ' ');
            prev = line[i];
            int a = f.length(), e = a + words.get(i).length(), end = a + all[i].length();
            f.append(all[i]);
            o.append(all[i]);
            calm.append(all[i]);
            if (spoken[i] != 1) {
                f.setSpan(new RelativeSizeSpan(spoken[i]), a, e, KEEP);
                o.setSpan(new RelativeSizeSpan(spoken[i]), a, e, KEEP);
            }
            if (size[i] != 1) {
                calm.setSpan(new RelativeSizeSpan(size[i]), a, end, KEEP);
                if (end > e) {
                    f.setSpan(new RelativeSizeSpan(size[i]), e, end, KEEP);
                    o.setSpan(new RelativeSizeSpan(size[i]), e, end, KEEP);
                }
            }
            f.setSpan(new ForegroundColorSpan(color(WordTint.of(mode, mark[i] != null, i == act, i < act), s)), a, e, KEEP);
            if (end > e) {
                f.setSpan(new ForegroundColorSpan(0xFFFFFFFF), e, end, KEEP);   // свои цвета, даже когда текст полупрозрачный
                o.setSpan(new ForegroundColorSpan(0), e, end, KEEP);
            }
            if (i == act) {
                r.from = a;
                r.to = e;
                r.scale = spoken[i];
            }
        }
        if (mode == 3) {
            // в каждой строке есть место для выпрыгнувшего слова, даже пока оно в другой
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            Room room = new Room((int) Math.floor(fm.ascent * POP), (int) Math.ceil(fm.descent * POP));
            f.setSpan(room, 0, f.length(), KEEP);
            o.setSpan(room, 0, o.length(), KEEP);
        }
        r.fill = f;
        r.stroke = o;
        r.steady = Layout.getDesiredWidth(calm, paint);
        r.width = Math.max(maxW, (int) Math.ceil(Math.max(r.steady, Layout.getDesiredWidth(f, paint))) + 2);
        return r;
    }

    static StaticLayout layout(CharSequence t, TextPaint p, int w) {
        return StaticLayout.Builder.obtain(t, 0, t.length(), p, w).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
    }

    private static int color(WordTint t, StyleSettings s) {
        switch (t) {
            case DIMMED: return (s.textColor & 0x00FFFFFF) | (0x66 << 24);
            case HIGHLIGHT: return s.hlColor;
            case ON_BOX: return SubtitleRenderer.light(s.hlColor) ? 0xFF000000 : 0xFFFFFFFF;
            case KEYWORD: return s.keywordColor;
            default: return s.textColor;
        }
    }

    private static final class Room implements LineHeightSpan {
        private final int up, down;

        Room(int up, int down) {
            this.up = up;
            this.down = down;
        }

        @Override public void chooseHeight(CharSequence text, int start, int end, int spanTop, int height, Paint.FontMetricsInt fm) {
            fm.ascent = Math.min(fm.ascent, up);
            fm.top = Math.min(fm.top, fm.ascent);
            fm.descent = Math.max(fm.descent, down);
            fm.bottom = Math.max(fm.bottom, fm.descent);
        }
    }
}
