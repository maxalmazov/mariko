package com.example.autosubs;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Рисует блок субтитров в Bitmap по текущим настройкам. Один и тот же код — для превью и для экспорта. */
public final class SubtitleRenderer {
    public static class Result {
        public Bitmap bmp;
        public int x, y;
    }

    private static final Map<String, Typeface> CACHE = new HashMap<>();
    private static android.content.res.AssetManager assets;

    public static void init(android.content.Context c) {
        assets = c.getApplicationContext().getAssets();
    }

    public static synchronized Typeface typeface(StyleSettings s) {
        String key = s.family + "|" + s.bold + "|" + s.italic;
        Typeface t = CACHE.get(key);
        if (t != null) return t;
        int style = (s.bold && s.italic) ? Typeface.BOLD_ITALIC
                : s.bold ? Typeface.BOLD : s.italic ? Typeface.ITALIC : Typeface.NORMAL;
        if (s.family.startsWith("asset:") && assets != null) {
            try {
                Typeface base = Typeface.createFromAsset(assets, s.family.substring(6));
                t = s.italic ? Typeface.create(base, Typeface.ITALIC) : base;   // насыщенность зашита в сам шрифт
            } catch (Throwable e) {
                t = null;
            }
        }
        if (t == null && s.family.startsWith("file:")) {
            try {
                Typeface base = Typeface.createFromFile(s.family.substring(5));
                t = Typeface.create(base, style);
            } catch (Throwable e) {
                t = null;
            }
        }
        if (t == null) {
            String fam = (s.family.startsWith("file:") || s.family.startsWith("asset:")) ? "sans-serif" : s.family;
            t = Typeface.create(fam, style);
        }
        CACHE.put(key, t);
        return t;
    }

    public static Result render(String text, StyleSettings s, int W, int H) {
        return render(text, s, W, H, -1);
    }

    static boolean light(int c) {
        double l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
        return l > 0.6;
    }

    /**
     * @param active номер звучащего слова (для подсветки) или -1
     */
    public static Result render(String text, StyleSettings s, int W, int H, int active) {
        return render(text, s, W, H, active, java.util.Collections.emptyList());
    }

    /** marks — ключевые слова строки. Без них блок рисуется точно так же, как до их появления. */
    static Result render(String text, StyleSettings s, int W, int H, int active, List<WordMark> marks) {
        if (text == null || text.trim().isEmpty()) return null;
        float ts = Math.max(10f, H * s.sizePct / 100f);
        TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        fill.setTextSize(ts);
        fill.setTypeface(typeface(s));
        fill.setColor(s.textColor);

        float stroke = s.outline ? ts * 0.14f : 0f;
        float pad = ts * 0.35f;
        int maxTextW = Math.max(60, (int) (W * s.maxWidthPct / 100f - 2 * pad - stroke));

        int mode = s.hlMode;
        boolean hl = mode > 0 && active >= 0;
        // слова и их позиции в итоговой строке
        CharSequence body = text;
        CharSequence strokeBody = text;
        int ws = -1, we = -1, layW = maxTextW;
        MarkedText marked = null;
        if (!marks.isEmpty()) {
            marked = MarkedText.build(text, s, fill, maxTextW, hl ? mode : 0, active, marks);
            body = marked.fill;
            strokeBody = marked.stroke;
            ws = marked.from;
            we = marked.to;
            layW = marked.width;
        } else if (hl) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+").matcher(text);
            List<int[]> orig = new ArrayList<>();
            while (m.find()) orig.add(new int[]{m.start(), m.end()});
            if (orig.isEmpty()) {
                hl = false;
            } else {
                int act = Math.min(active, orig.size() - 1);
                if (mode == 7) {   // «одно слово»: показываем только звучащее
                    int[] o = orig.get(act);
                    String one = text.substring(o[0], o[1]);
                    SpannableStringBuilder sw = new SpannableStringBuilder(one);
                    sw.setSpan(new ForegroundColorSpan(s.hlColor), 0, one.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    body = sw;
                    strokeBody = one;
                    ws = 0;
                    we = one.length();
                } else {
                    // стабильный перенос строк: считаем по обычному тексту, чтобы слова не прыгали при подсветке
                    StaticLayout base = StaticLayout.Builder.obtain(text, 0, text.length(), fill, maxTextW)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
                    StringBuilder sb = new StringBuilder();
                    int prevLine = -1;
                    int[] st = new int[orig.size()], en = new int[orig.size()];
                    for (int i = 0; i < orig.size(); i++) {
                        int line = base.getLineForOffset(orig.get(i)[0]);
                        if (i > 0) sb.append(line != prevLine ? '\n' : ' ');
                        prevLine = line;
                        st[i] = sb.length();
                        sb.append(text, orig.get(i)[0], orig.get(i)[1]);
                        en[i] = sb.length();
                    }
                    ws = st[act];
                    we = en[act];
                    body = sb.toString();
                    strokeBody = body;
                    SpannableStringBuilder sp = new SpannableStringBuilder(body);
                    SpannableStringBuilder sps = new SpannableStringBuilder(body);
                    switch (mode) {
                        case 1:
                            sp.setSpan(new ForegroundColorSpan(s.hlColor), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        case 2:
                            sp.setSpan(new ForegroundColorSpan(light(s.hlColor) ? 0xFF000000 : 0xFFFFFFFF), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        case 3:
                            sp.setSpan(new ForegroundColorSpan(s.hlColor), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            sp.setSpan(new RelativeSizeSpan(1.22f), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            sps.setSpan(new RelativeSizeSpan(1.22f), ws, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        case 4:
                            sp.setSpan(new ForegroundColorSpan(s.hlColor), 0, we, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        case 5: {
                            int dim = (s.textColor & 0x00FFFFFF) | (0x66 << 24);
                            if (ws > 0) sp.setSpan(new ForegroundColorSpan(dim), 0, ws, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            if (we < body.length()) sp.setSpan(new ForegroundColorSpan(dim), we, body.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        }
                        default:
                            break;
                    }
                    body = sp;
                    strokeBody = sps;
                }
            }
        }

        StaticLayout fl = StaticLayout.Builder.obtain(body, 0, body.length(), fill, layW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        StaticLayout plain = fl;
        if (hl && mode == 3 && marked == null) {   // размер блока не должен «дышать» от увеличения слова: берём большее
            plain = StaticLayout.Builder.obtain(text, 0, text.length(), fill, maxTextW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        }
        float tw = 0;
        for (int i = 0; i < fl.getLineCount(); i++) tw = Math.max(tw, fl.getLineWidth(i));
        for (int i = 0; i < plain.getLineCount(); i++) tw = Math.max(tw, plain.getLineWidth(i));
        if (marked != null) tw = Math.max(tw, marked.steady);
        int bw = Math.max(2, Math.min(W, (int) Math.ceil(tw + 2 * pad + stroke)));
        int bh = Math.max(2, (int) Math.ceil(Math.max(fl.getHeight(), plain.getHeight()) + 2 * pad + stroke));

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        int alpha = Math.round(255f * s.boxOpacity / 100f * Color.alpha(s.boxColor) / 255f);
        if (alpha > 0) {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(s.boxColor);
            bg.setAlpha(alpha);
            float r = ts * 0.3f;
            cv.drawRoundRect(0, 0, bw, bh, r, r, bg);
        }
        float ox = (bw - layW) / 2f, oy = pad + stroke / 2f + Math.max(0, (Math.max(fl.getHeight(), plain.getHeight()) - fl.getHeight()) / 2f);
        cv.translate(ox, oy);
        if (hl && (mode == 2 || mode == 6) && ws >= 0) {   // плашка или подчёркивание под звучащим словом
            int line = fl.getLineForOffset(ws);
            float x0 = fl.getPrimaryHorizontal(ws), x1 = fl.getPrimaryHorizontal(we);
            if (x1 < x0) { float t = x0; x0 = x1; x1 = t; }
            Paint hp = new Paint(Paint.ANTI_ALIAS_FLAG);
            hp.setColor(s.hlColor);
            if (mode == 2) {
                float px = ts * 0.2f, py = ts * 0.05f;
                float top = fl.getLineTop(line), bottom = fl.getLineBottom(line);
                if (marked != null) {   // строка бывает выше звучащего слова: плашка — по слову
                    Paint.FontMetrics fm = fill.getFontMetrics();
                    top = fl.getLineBaseline(line) + fm.ascent * marked.scale;
                    bottom = fl.getLineBaseline(line) + fm.descent * marked.scale;
                }
                cv.drawRoundRect(x0 - px, top - py, x1 + px, bottom + py, ts * 0.3f, ts * 0.3f, hp);
            } else {
                float h = Math.max(3f, ts * 0.11f);
                float y = fl.getLineBaseline(line) + ts * 0.08f;
                cv.drawRoundRect(x0, y, x1, y + h, h / 2f, h / 2f, hp);
            }
        }
        if (stroke > 0) {
            TextPaint sp = new TextPaint(fill);
            sp.setStyle(Paint.Style.STROKE);
            sp.setStrokeWidth(stroke);
            sp.setStrokeJoin(Paint.Join.ROUND);
            sp.setColor(s.outlineColor);
            StaticLayout sl = StaticLayout.Builder.obtain(strokeBody, 0, strokeBody.length(), sp, layW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
            sl.draw(cv);
        }
        fl.draw(cv);

        // поворот: рисуем в увеличенный Bitmap, чтобы дальше (OpenGL / превью) он оставался обычным прямоугольником
        if (s.rotDeg != 0) {
            double a = Math.toRadians(s.rotDeg);
            int rw = (int) Math.ceil(Math.abs(bw * Math.cos(a)) + Math.abs(bh * Math.sin(a)));
            int rh = (int) Math.ceil(Math.abs(bw * Math.sin(a)) + Math.abs(bh * Math.cos(a)));
            Bitmap rb = Bitmap.createBitmap(Math.max(2, rw), Math.max(2, rh), Bitmap.Config.ARGB_8888);
            Canvas rc = new Canvas(rb);
            rc.translate(rw / 2f, rh / 2f);
            rc.rotate(s.rotDeg);
            rc.drawBitmap(bmp, -bw / 2f, -bh / 2f, new Paint(Paint.FILTER_BITMAP_FLAG));
            bmp.recycle();
            bmp = rb;
            bw = rb.getWidth();
            bh = rb.getHeight();
        }

        Result r = new Result();
        r.bmp = bmp;
        // центр блока — в точке (posXPct, posPct); центр не выходит за границы кадра
        float cx = Math.max(0f, Math.min(W, W * s.posXPct / 100f));
        float cy = Math.max(0f, Math.min(H, H * s.posPct / 100f));
        r.x = Math.round(cx - bw / 2f);
        r.y = Math.round(cy - bh / 2f);
        return r;
    }
}
