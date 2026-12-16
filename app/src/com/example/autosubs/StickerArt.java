package com.example.autosubs;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Нарисованные в коде стикеры в стиле «рисунок с обводкой»: у каждого тёмный контур и белая кайма, как у наклеек в сторис. */
public final class StickerArt {
    private StickerArt() {}

    public static final String[] NAMES = {"heart", "star", "sun", "cloud", "snowflake", "tree", "gift", "lotus", "moon",
            "flower", "bolt", "crown", "house", "burst", "sparkles", "cup", "leaf", "rainbow", "note", "balloon"};

    private static final int INK = 0xFF2B2438;
    // фон, текст
    private static final int[][] TEXT_STYLES = {
            {0xFFFF3B5C, 0xFFFFFFFF}, {0xFFFFE14D, 0xFF2B2438}, {0xFF2EC27E, 0xFFFFFFFF},
            {0xFF7B4DFF, 0xFFFFFFFF}, {0xFFFF5FB5, 0xFFFFFFFF}, {0xFFFF8A1F, 0xFF2B2438}};

    private static Paint fill(int c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(c);
        return p;
    }

    private static Paint line(float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(INK);
        p.setStrokeWidth(w);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        return p;
    }

    /** Заливка с контуром. */
    private static void shape(Canvas c, Path path, int color, float lw) {
        c.drawPath(path, fill(color));
        c.drawPath(path, line(lw));
    }

    private static void face(Canvas c, float cx, float cy, float s) {
        Paint e = fill(INK);
        c.drawCircle(cx - s * 0.3f, cy, s * 0.09f, e);
        c.drawCircle(cx + s * 0.3f, cy, s * 0.09f, e);
        Paint m = line(s * 0.07f);
        RectF r = new RectF(cx - s * 0.2f, cy + s * 0.02f, cx + s * 0.2f, cy + s * 0.34f);
        c.drawArc(r, 20, 140, false, m);
        Paint ch = fill(0x66FF5C7A);
        c.drawCircle(cx - s * 0.52f, cy + s * 0.2f, s * 0.1f, ch);
        c.drawCircle(cx + s * 0.52f, cy + s * 0.2f, s * 0.1f, ch);
    }

    private static Path starPath(float cx, float cy, float ro, float ri, int n, float rot) {
        Path p = new Path();
        for (int i = 0; i < n * 2; i++) {
            double a = Math.toRadians(rot + i * 180.0 / n);
            float r = i % 2 == 0 ? ro : ri;
            float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        return p;
    }

    /** Рисунок name в квадрате size×size (без белой каймы). */
    private static Bitmap art(String name, int S) {
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float u = S / 100f, lw = 3.2f * u;
        switch (name) {
            case "heart": {
                Path p = new Path();
                p.moveTo(50 * u, 88 * u);
                p.cubicTo(8 * u, 58 * u, 6 * u, 22 * u, 30 * u, 18 * u);
                p.cubicTo(42 * u, 16 * u, 50 * u, 26 * u, 50 * u, 32 * u);
                p.cubicTo(50 * u, 26 * u, 58 * u, 16 * u, 70 * u, 18 * u);
                p.cubicTo(94 * u, 22 * u, 92 * u, 58 * u, 50 * u, 88 * u);
                p.close();
                shape(c, p, 0xFFFF4D6D, lw);
                c.drawOval(new RectF(24 * u, 26 * u, 36 * u, 38 * u), fill(0x88FFFFFF));
                face(c, 50 * u, 50 * u, 22 * u);
                break;
            }
            case "star": {
                shape(c, starPath(50 * u, 54 * u, 44 * u, 20 * u, 5, -90), 0xFFFFD43B, lw);
                face(c, 50 * u, 56 * u, 20 * u);
                break;
            }
            case "sun": {
                for (int i = 0; i < 12; i++) {
                    c.save();
                    c.rotate(i * 30, 50 * u, 50 * u);
                    Path r = new Path();
                    r.moveTo(50 * u, 6 * u);
                    r.lineTo(56 * u, 22 * u);
                    r.lineTo(44 * u, 22 * u);
                    r.close();
                    shape(c, r, 0xFFFFA62B, lw * 0.8f);
                    c.restore();
                }
                c.drawCircle(50 * u, 50 * u, 28 * u, fill(0xFFFFD43B));
                c.drawCircle(50 * u, 50 * u, 28 * u, line(lw));
                face(c, 50 * u, 48 * u, 26 * u);
                break;
            }
            case "cloud": {
                Path p = new Path();
                p.addCircle(32 * u, 58 * u, 20 * u, Path.Direction.CW);
                p.addCircle(54 * u, 42 * u, 24 * u, Path.Direction.CW);
                p.addCircle(72 * u, 60 * u, 18 * u, Path.Direction.CW);
                p.addRoundRect(new RectF(30 * u, 52 * u, 74 * u, 78 * u), 12 * u, 12 * u, Path.Direction.CW);
                Paint f = fill(0xFFEAF6FF);
                c.drawPath(p, line(lw * 2f));
                c.drawPath(p, f);
                face(c, 52 * u, 56 * u, 22 * u);
                break;
            }
            case "snowflake": {
                Paint o = line(9 * u), w = line(5 * u);
                w.setColor(0xFFD8F1FF);
                for (int pass = 0; pass < 2; pass++) {
                    Paint pt = pass == 0 ? o : w;
                    for (int i = 0; i < 6; i++) {
                        c.save();
                        c.rotate(i * 60, 50 * u, 50 * u);
                        c.drawLine(50 * u, 50 * u, 50 * u, 10 * u, pt);
                        c.drawLine(50 * u, 26 * u, 40 * u, 16 * u, pt);
                        c.drawLine(50 * u, 26 * u, 60 * u, 16 * u, pt);
                        c.drawLine(50 * u, 38 * u, 43 * u, 31 * u, pt);
                        c.drawLine(50 * u, 38 * u, 57 * u, 31 * u, pt);
                        c.restore();
                    }
                }
                break;
            }
            case "tree": {
                c.drawRoundRect(new RectF(43 * u, 78 * u, 57 * u, 94 * u), 3 * u, 3 * u, fill(0xFF9A5B2E));
                c.drawRoundRect(new RectF(43 * u, 78 * u, 57 * u, 94 * u), 3 * u, 3 * u, line(lw * 0.8f));
                float[][] t = {{52, 14, 82}, {36, 8, 92}, {26, 4, 98}};
                for (int i = 2; i >= 0; i--) {
                    float top = 10 + i * 20, hw = 22 + i * 10, bot = 38 + i * 20;
                    Path p = new Path();
                    p.moveTo(50 * u, top * u);
                    p.lineTo((50 + hw) * u, bot * u);
                    p.lineTo((50 - hw) * u, bot * u);
                    p.close();
                    shape(c, p, i == 0 ? 0xFF2FB36A : i == 1 ? 0xFF25A05C : 0xFF1C8C4D, lw);
                }
                shape(c, starPath(50 * u, 10 * u, 9 * u, 4 * u, 5, -90), 0xFFFFD43B, lw * 0.7f);
                int[] cols = {0xFFFF4D6D, 0xFF4DA3FF, 0xFFFFD43B, 0xFFFF4D6D, 0xFF4DA3FF};
                float[][] bl = {{44, 36}, {58, 52}, {38, 58}, {62, 74}, {40, 78}};
                for (int i = 0; i < 5; i++) {
                    c.drawCircle(bl[i][0] * u, bl[i][1] * u, 4 * u, fill(cols[i]));
                    c.drawCircle(bl[i][0] * u, bl[i][1] * u, 4 * u, line(lw * 0.5f));
                }
                break;
            }
            case "gift": {
                Path box = new Path();
                box.addRoundRect(new RectF(14 * u, 40 * u, 86 * u, 90 * u), 6 * u, 6 * u, Path.Direction.CW);
                shape(c, box, 0xFFFF4D6D, lw);
                Path lid = new Path();
                lid.addRoundRect(new RectF(8 * u, 30 * u, 92 * u, 48 * u), 6 * u, 6 * u, Path.Direction.CW);
                shape(c, lid, 0xFFFF7A93, lw);
                c.drawRect(44 * u, 30 * u, 56 * u, 90 * u, fill(0xFFFFE14D));
                c.drawRect(44 * u, 30 * u, 56 * u, 90 * u, line(lw * 0.8f));
                Path bow = new Path();
                bow.addOval(new RectF(24 * u, 12 * u, 50 * u, 32 * u), Path.Direction.CW);
                bow.addOval(new RectF(50 * u, 12 * u, 76 * u, 32 * u), Path.Direction.CW);
                shape(c, bow, 0xFFFFE14D, lw);
                break;
            }
            case "lotus": {
                float[] ang = {-60, 60, -30, 30, 0};
                int[] cols = {0xFFFF9EC7, 0xFFFF9EC7, 0xFFFF7FB4, 0xFFFF7FB4, 0xFFFFB3D4};
                for (int i = 0; i < 5; i++) {
                    c.save();
                    c.rotate(ang[i], 50 * u, 82 * u);
                    Path p = new Path();
                    p.moveTo(50 * u, 82 * u);
                    p.cubicTo(24 * u, 62 * u, 32 * u, 28 * u, 50 * u, 14 * u);
                    p.cubicTo(68 * u, 28 * u, 76 * u, 62 * u, 50 * u, 82 * u);
                    shape(c, p, cols[i], lw);
                    c.restore();
                }
                Path base = new Path();
                base.moveTo(14 * u, 78 * u);
                base.quadTo(50 * u, 98 * u, 86 * u, 78 * u);
                c.drawPath(base, line(lw * 1.4f));
                break;
            }
            case "moon": {
                Path p = new Path();
                p.addCircle(50 * u, 50 * u, 38 * u, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(70 * u, 40 * u, 32 * u, Path.Direction.CW);
                p.op(cut, Path.Op.DIFFERENCE);
                shape(c, p, 0xFFFFE680, lw);
                face(c, 36 * u, 54 * u, 16 * u);
                shape(c, starPath(80 * u, 24 * u, 11 * u, 5 * u, 5, -90), 0xFFFFD43B, lw * 0.7f);
                break;
            }
            case "flower": {
                for (int i = 0; i < 6; i++) {
                    c.save();
                    c.rotate(i * 60, 50 * u, 50 * u);
                    RectF r = new RectF(38 * u, 8 * u, 62 * u, 40 * u);
                    c.drawOval(r, fill(0xFFFF9EC7));
                    c.drawOval(r, line(lw));
                    c.restore();
                }
                c.drawCircle(50 * u, 50 * u, 17 * u, fill(0xFFFFD43B));
                c.drawCircle(50 * u, 50 * u, 17 * u, line(lw));
                face(c, 50 * u, 48 * u, 13 * u);
                break;
            }
            case "bolt": {
                Path p = new Path();
                p.moveTo(58 * u, 6 * u);
                p.lineTo(22 * u, 54 * u);
                p.lineTo(46 * u, 54 * u);
                p.lineTo(38 * u, 94 * u);
                p.lineTo(80 * u, 40 * u);
                p.lineTo(54 * u, 40 * u);
                p.close();
                shape(c, p, 0xFFFFE14D, lw);
                break;
            }
            case "crown": {
                Path p = new Path();
                p.moveTo(10 * u, 78 * u);
                p.lineTo(6 * u, 28 * u);
                p.lineTo(32 * u, 50 * u);
                p.lineTo(50 * u, 16 * u);
                p.lineTo(68 * u, 50 * u);
                p.lineTo(94 * u, 28 * u);
                p.lineTo(90 * u, 78 * u);
                p.close();
                shape(c, p, 0xFFFFC93C, lw);
                c.drawRect(10 * u, 78 * u, 90 * u, 90 * u, fill(0xFFFFA62B));
                c.drawRect(10 * u, 78 * u, 90 * u, 90 * u, line(lw));
                int[] cols = {0xFFFF4D6D, 0xFF4DA3FF, 0xFF2EC27E};
                for (int i = 0; i < 3; i++) c.drawCircle((30 + i * 20) * u, 84 * u, 3.5f * u, fill(cols[i]));
                break;
            }
            case "house": {
                Path roof = new Path();
                roof.moveTo(6 * u, 48 * u);
                roof.lineTo(50 * u, 10 * u);
                roof.lineTo(94 * u, 48 * u);
                roof.close();
                c.drawRect(16 * u, 46 * u, 84 * u, 90 * u, fill(0xFFFFE8C2));
                c.drawRect(16 * u, 46 * u, 84 * u, 90 * u, line(lw));
                shape(c, roof, 0xFFFF6B5E, lw);
                c.drawRoundRect(new RectF(42 * u, 62 * u, 62 * u, 90 * u), 8 * u, 8 * u, fill(0xFF9A5B2E));
                c.drawRoundRect(new RectF(42 * u, 62 * u, 62 * u, 90 * u), 8 * u, 8 * u, line(lw * 0.8f));
                c.drawRect(22 * u, 56 * u, 36 * u, 70 * u, fill(0xFF9ED8FF));
                c.drawRect(22 * u, 56 * u, 36 * u, 70 * u, line(lw * 0.7f));
                c.drawCircle(78 * u, 24 * u, 0, line(1));
                break;
            }
            case "burst": {
                shape(c, starPath(50 * u, 50 * u, 46 * u, 28 * u, 12, -90), 0xFFFF4D6D, lw);
                shape(c, starPath(50 * u, 50 * u, 30 * u, 18 * u, 12, -75), 0xFFFFE14D, lw * 0.8f);
                break;
            }
            case "sparkles": {
                float[][] s = {{40, 56, 32}, {76, 24, 16}, {78, 78, 14}};
                int[] cols = {0xFFFFE14D, 0xFFFF9EC7, 0xFF9ED8FF};
                for (int i = 0; i < 3; i++) {
                    Path p = new Path();
                    float x = s[i][0] * u, y = s[i][1] * u, r = s[i][2] * u;
                    p.moveTo(x, y - r);
                    p.quadTo(x, y, x + r, y);
                    p.quadTo(x, y, x, y + r);
                    p.quadTo(x, y, x - r, y);
                    p.quadTo(x, y, x, y - r);
                    p.close();
                    shape(c, p, cols[i], lw * 0.8f);
                }
                break;
            }
            case "cup": {
                Path cup = new Path();
                cup.moveTo(20 * u, 34 * u);
                cup.lineTo(74 * u, 34 * u);
                cup.lineTo(68 * u, 80 * u);
                cup.quadTo(66 * u, 90 * u, 56 * u, 90 * u);
                cup.lineTo(38 * u, 90 * u);
                cup.quadTo(28 * u, 90 * u, 26 * u, 80 * u);
                cup.close();
                Paint hp = line(7 * u);
                c.drawArc(new RectF(60 * u, 42 * u, 90 * u, 70 * u), -80, 170, false, hp);
                shape(c, cup, 0xFFFFFFFF, lw);
                c.drawRect(24 * u, 50 * u, 71 * u, 62 * u, fill(0xFFFF7A93));
                Paint st = line(lw * 0.9f);
                Path s1 = new Path();
                s1.moveTo(36 * u, 26 * u);
                s1.quadTo(30 * u, 18 * u, 38 * u, 10 * u);
                Path s2 = new Path();
                s2.moveTo(54 * u, 26 * u);
                s2.quadTo(48 * u, 18 * u, 56 * u, 10 * u);
                c.drawPath(s1, st);
                c.drawPath(s2, st);
                break;
            }
            case "leaf": {
                Path p = new Path();
                p.moveTo(14 * u, 86 * u);
                p.cubicTo(8 * u, 40 * u, 40 * u, 10 * u, 90 * u, 10 * u);
                p.cubicTo(92 * u, 56 * u, 62 * u, 92 * u, 14 * u, 86 * u);
                p.close();
                shape(c, p, 0xFF4CC26B, lw);
                c.drawLine(14 * u, 86 * u, 66 * u, 34 * u, line(lw * 0.8f));
                break;
            }
            case "rainbow": {
                int[] cols = {0xFFFF4D6D, 0xFFFFA62B, 0xFFFFE14D, 0xFF4CC26B, 0xFF4DA3FF};
                for (int i = 0; i < cols.length; i++) {
                    float r = 42 - i * 7;
                    Paint p = line(7.4f * u);
                    p.setColor(cols[i]);
                    c.drawArc(new RectF((50 - r) * u, (62 - r) * u, (50 + r) * u, (62 + r) * u), 180, 180, false, p);
                }
                Paint cp = fill(0xFFFFFFFF);
                c.drawCircle(12 * u, 66 * u, 10 * u, cp);
                c.drawCircle(88 * u, 66 * u, 10 * u, cp);
                c.drawCircle(12 * u, 66 * u, 10 * u, line(lw * 0.8f));
                c.drawCircle(88 * u, 66 * u, 10 * u, line(lw * 0.8f));
                break;
            }
            case "note": {
                Path stem = new Path();
                stem.moveTo(36 * u, 74 * u);
                stem.lineTo(36 * u, 16 * u);
                stem.lineTo(78 * u, 8 * u);
                stem.lineTo(78 * u, 64 * u);
                c.drawPath(stem, line(5 * u));
                c.drawOval(new RectF(16 * u, 64 * u, 42 * u, 84 * u), fill(0xFF7B4DFF));
                c.drawOval(new RectF(16 * u, 64 * u, 42 * u, 84 * u), line(lw));
                c.drawOval(new RectF(58 * u, 54 * u, 84 * u, 74 * u), fill(0xFF7B4DFF));
                c.drawOval(new RectF(58 * u, 54 * u, 84 * u, 74 * u), line(lw));
                break;
            }
            case "balloon": {
                Path p = new Path();
                p.addOval(new RectF(20 * u, 6 * u, 80 * u, 70 * u), Path.Direction.CW);
                Path knot = new Path();
                knot.moveTo(50 * u, 70 * u);
                knot.lineTo(44 * u, 78 * u);
                knot.lineTo(56 * u, 78 * u);
                knot.close();
                Path str = new Path();
                str.moveTo(50 * u, 78 * u);
                str.cubicTo(40 * u, 86 * u, 60 * u, 90 * u, 50 * u, 98 * u);
                c.drawPath(str, line(lw * 0.7f));
                shape(c, knot, 0xFFFF4D6D, lw * 0.7f);
                shape(c, p, 0xFFFF4D6D, lw);
                c.drawOval(new RectF(30 * u, 16 * u, 42 * u, 32 * u), fill(0x88FFFFFF));
                break;
            }
            default:
                c.drawCircle(50 * u, 50 * u, 30 * u, fill(0xFFFFD43B));
        }
        return b;
    }

    /** Белая вырубная кайма вокруг непрозрачной части, как у наклеек. */
    public static Bitmap dieCut(Bitmap src, int r) {
        int w = src.getWidth() + r * 2, h = src.getHeight() + r * 2;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        white.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        for (int ring = 1; ring <= 2; ring++) {
            float rr = r * ring / 2f;
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24;
                c.drawBitmap(src, r + (float) Math.cos(a) * rr, r + (float) Math.sin(a) * rr, white);
            }
        }
        // лёгкая тень под наклейкой
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(src, r, r, null);
        return out;
    }


    // ------------------------------------------------------------------ анимированные стикеры
    public static final String[] ANIMATED = {"beat", "spinstar", "hearts", "confetti", "snow", "fire", "eyes",
            "equalizer", "wave", "lol", "sparkle", "fireworks", "typing", "subscribe", "balloon", "sunspin", "clap", "rocket"};
    public static final String[] ANIMATED_TITLES = {"Сердцебиение", "Звезда", "Летящие сердца", "Конфетти", "Снегопад", "Огонь", "Глазки",
            "Эквалайзер", "Привет", "Хохот", "Блеск", "Салют", "Печатает…", "Подпишись", "Шарик", "Солнце", "Аплодисменты", "Ракета"};

    private static void drawBmp(Canvas c, Bitmap b, float cx, float cy, float scale, float rot, int alpha) {
        if (b == null) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.max(0, Math.min(255, alpha)));
        c.save();
        c.translate(cx, cy);
        c.rotate(rot);
        c.scale(scale, scale);
        c.drawBitmap(b, -b.getWidth() / 2f, -b.getHeight() / 2f, p);
        c.restore();
    }

    private static final int[] CONF = {0xFFFF3B5C, 0xFFFFD43B, 0xFF2EC27E, 0xFF7B4DFF, 0xFFFF5FB5, 0xFF38BDF8};

    /** Кадр анимированного стикера в момент tUs. Зациклен, фон прозрачный. */
    /** Холст для кадров анимации: один на поток и размер, чтобы не создавать новую картинку 60 раз в секунду. */
    private static final ThreadLocal<java.util.HashMap<String, Bitmap>> ANIM_BUF = new ThreadLocal<java.util.HashMap<String, Bitmap>>() {
        @Override protected java.util.HashMap<String, Bitmap> initialValue() { return new java.util.HashMap<>(); }
    };

    /** Кадр анимированного стикера. Возвращаемая картинка переиспользуется следующим вызовом с тем же размером. */
    public static Bitmap animated(String name, int px, long tUs) {
        int S = Math.max(64, px);
        java.util.HashMap<String, Bitmap> buf = ANIM_BUF.get();
        String bk = name + "@" + S;
        Bitmap out = buf.get(bk);
        if (out == null || out.isRecycled()) {
            if (buf.size() > 12) {   // размеров накопилось много (щипок): старые не нужны
                buf.clear();
            }
            out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
            buf.put(bk, out);
        } else {
            out.eraseColor(0);
        }
        Canvas c = new Canvas(out);
        double t = tUs / 1e6;
        float u = S / 100f;
        int base = Math.max(48, S * 3 / 4);
        switch (name) {
            case "beat": {
                double ph = (t % 1.1) / 1.1;
                double s = 1 + 0.16 * Math.exp(-Math.pow((ph - 0.12) * 12, 2)) + 0.11 * Math.exp(-Math.pow((ph - 0.34) * 12, 2));
                drawBmp(c, StickerStore.bitmap("v:heart", base), S / 2f, S / 2f, (float) s, 0, 255);
                break;
            }
            case "spinstar": {
                float s = (float) (1 + 0.08 * Math.sin(t * 6));
                drawBmp(c, StickerStore.bitmap("v:star", base), S / 2f, S / 2f, s, (float) (Math.sin(t * 3) * 14), 255);
                for (int i = 0; i < 4; i++) {
                    double a = t * 2 + i * Math.PI / 2;
                    float tw = (float) Math.max(0, Math.sin(t * 5 + i * 1.7));
                    Path sp = starPath(S / 2f + (float) Math.cos(a) * 44 * u, S / 2f + (float) Math.sin(a) * 44 * u, 6 * u * tw, 2 * u * tw, 4, 0);
                    c.drawPath(sp, fill(0xFFFFFFFF));
                }
                break;
            }
            case "hearts": {
                for (int i = 0; i < 6; i++) {
                    double ph = ((t / 2.4) + i / 6.0) % 1.0;
                    float x = (float) (50 + Math.sin(ph * 6.28 * 2 + i * 2) * 18 + (i - 2.5) * 6) * u;
                    float y = (float) (100 - ph * 110) * u;
                    float sc = (float) (0.35 + 0.25 * ((i * 37) % 5) / 5.0);
                    int al = (int) (255 * Math.min(1, Math.min(ph * 6, (1 - ph) * 3)));
                    drawBmp(c, StickerStore.bitmap("v:heart", Math.max(48, S / 2)), x, y, sc, (float) Math.sin(ph * 9 + i) * 15, al);
                }
                break;
            }
            case "confetti": {
                for (int i = 0; i < 26; i++) {
                    double ph = ((t / 2.0) + (i * 0.6180339) % 1.0) % 1.0;
                    float x = (float) (((i * 53) % 100) + Math.sin(ph * 12 + i) * 5) * u;
                    float y = (float) (ph * 120 - 10) * u;
                    c.save();
                    c.rotate((float) (ph * 720 + i * 40), x, y);
                    c.drawRect(x - 2.6f * u, y - 1.4f * u, x + 2.6f * u, y + 1.4f * u, fill(CONF[i % CONF.length]));
                    c.restore();
                }
                break;
            }
            case "snow": {
                Bitmap sf = StickerStore.bitmap("v:snowflake", Math.max(48, S / 3));
                for (int i = 0; i < 9; i++) {
                    double ph = ((t / 3.0) + i / 9.0) % 1.0;
                    float x = (float) (((i * 41 + 12) % 90) + 5 + Math.sin(ph * 8 + i) * 6) * u;
                    float y = (float) (ph * 115 - 8) * u;
                    drawBmp(c, sf, x, y, 0.45f + 0.3f * ((i * 7) % 4) / 4f, (float) (ph * 360 * (i % 2 == 0 ? 1 : -1)), 255);
                }
                break;
            }
            case "fire": {
                for (int k = 0; k < 3; k++) {
                    float w = (k == 0 ? 36 : k == 1 ? 25 : 14) * u;
                    float h = (k == 0 ? 78 : k == 1 ? 56 : 32) * u;
                    float fl = (float) (Math.sin(t * (9 + k * 3) + k) * 3 * u);
                    float tipx = 50 * u + (float) (Math.sin(t * 7 + k * 2) * 6 * u) * (1 - k * 0.2f);
                    float by = 94 * u, hh = h * (1 + (float) Math.sin(t * 11 + k) * 0.06f);
                    Path p = new Path();
                    p.moveTo(50 * u - w, by - h * 0.25f);
                    p.cubicTo(50 * u - w, by + 4 * u, 50 * u + w, by + 4 * u, 50 * u + w, by - h * 0.25f);
                    p.cubicTo(50 * u + w + fl, by - hh * 0.6f, tipx + 4 * u, by - hh * 0.7f, tipx, by - hh);
                    p.cubicTo(tipx - 4 * u, by - hh * 0.7f, 50 * u - w - fl, by - hh * 0.6f, 50 * u - w, by - h * 0.25f);
                    p.close();
                    int col = k == 0 ? 0xFFFF5A1F : k == 1 ? 0xFFFFA928 : 0xFFFFE14D;
                    c.drawPath(p, fill(col));
                    if (k == 0) c.drawPath(p, line(3f * u));
                }
                break;
            }
            case "eyes": {
                double lk = (t % 3.0);
                float blink = lk > 2.8 ? 0.1f : 1f;
                float lx = (float) Math.sin(t * 1.7) * 5 * u, ly = (float) Math.cos(t * 1.3) * 3 * u;
                for (int i = 0; i < 2; i++) {
                    float cx = (i == 0 ? 30 : 70) * u, cy = 50 * u;
                    RectF r = new RectF(cx - 17 * u, cy - 26 * u * blink, cx + 17 * u, cy + 26 * u * blink);
                    c.drawOval(r, fill(0xFFFFFFFF));
                    c.drawOval(r, line(3.2f * u));
                    if (blink > 0.5f) c.drawCircle(cx + lx, cy + ly, 8 * u, fill(INK));
                }
                break;
            }
            case "equalizer": {
                int[] cs = {0xFFFF3B5C, 0xFFFFD43B, 0xFF2EC27E, 0xFF38BDF8, 0xFF7B4DFF};
                for (int i = 0; i < 5; i++) {
                    float h = (float) (22 + 60 * Math.abs(Math.sin(t * (3.1 + i * 0.7) + i * 1.3))) * u;
                    RectF r = new RectF((10 + i * 17) * u, 90 * u - h, (22 + i * 17) * u, 90 * u);
                    c.drawRoundRect(r, 4 * u, 4 * u, fill(cs[i]));
                    c.drawRoundRect(r, 4 * u, 4 * u, line(2.6f * u));
                }
                break;
            }
            case "wave": {
                Bitmap h = StickerStore.bitmap("e:👋", base);
                drawBmp(c, h, S / 2f, S * 0.58f, 1f, (float) (Math.sin(t * 9) * 22), 255);
                break;
            }
            case "lol": {
                Bitmap h = StickerStore.bitmap("e:😂", base);
                float s = (float) (1 + 0.07 * Math.abs(Math.sin(t * 8)));
                drawBmp(c, h, S / 2f, S / 2f, s, (float) (Math.sin(t * 16) * 7), 255);
                break;
            }
            case "sparkle": {
                for (int i = 0; i < 5; i++) {
                    double ph = ((t / 1.6) + i * 0.21) % 1.0;
                    float sc = (float) Math.sin(ph * Math.PI);
                    float cx = (i == 0 ? 50 : i == 1 ? 24 : i == 2 ? 76 : i == 3 ? 32 : 70) * u;
                    float cy = (i == 0 ? 46 : i == 1 ? 30 : i == 2 ? 34 : i == 3 ? 72 : 70) * u;
                    float r = (i == 0 ? 26 : 14) * u * sc;
                    Path sp = starPath(cx, cy, r, r * 0.28f, 4, 0);
                    c.drawPath(sp, fill(i % 2 == 0 ? 0xFFFFE14D : 0xFFFFFFFF));
                    c.drawPath(sp, line(2.2f * u * sc));
                }
                break;
            }
            case "fireworks": {
                for (int k = 0; k < 3; k++) {
                    double ph = ((t / 1.8) + k / 3.0) % 1.0;
                    float cx = (k == 0 ? 50 : k == 1 ? 24 : 76) * u, cy = (k == 0 ? 36 : k == 1 ? 62 : 58) * u;
                    float rr = (float) (ph * 26) * u;
                    int al = (int) (255 * (1 - ph));
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6;
                        Paint p = fill(CONF[(i + k) % CONF.length]);
                        p.setAlpha(al);
                        c.drawCircle(cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr + (float) (ph * ph * 6) * u, (3.2f - (float) ph * 1.6f) * u, p);
                    }
                }
                break;
            }
            case "typing": {
                RectF r = new RectF(8 * u, 30 * u, 92 * u, 70 * u);
                c.drawRoundRect(r, 20 * u, 20 * u, fill(0xFFFFFFFF));
                c.drawRoundRect(r, 20 * u, 20 * u, line(3f * u));
                for (int i = 0; i < 3; i++) {
                    float dy = (float) (Math.max(0, Math.sin(t * 6 - i * 0.9)) * -7 * u);
                    c.drawCircle((30 + i * 20) * u, 50 * u + dy, 6 * u, fill(0xFF7B4DFF));
                }
                break;
            }
            case "subscribe": {
                float s = (float) (1 + 0.06 * Math.sin(t * 6));
                Bitmap tb = StickerStore.bitmap("t:ПОДПИШИСЬ|0", base);
                drawBmp(c, tb, S / 2f, S / 2f, s, 0, 255);
                float cl = (float) ((t % 1.5) / 1.5);
                drawBmp(c, StickerStore.bitmap("e:👆", Math.max(48, S / 3)), (62 + (float) Math.sin(cl * 6.28) * 4) * u, (78 - (float) Math.abs(Math.sin(cl * 6.28)) * 5) * u, 1f, -10, 255);
                break;
            }
            case "balloon": {
                float y = (float) Math.sin(t * 2.2) * 5 * u;
                drawBmp(c, StickerStore.bitmap("v:balloon", base), S / 2f + (float) Math.sin(t * 1.4) * 3 * u, S / 2f + y, 1f, (float) (Math.sin(t * 1.4) * 6), 255);
                break;
            }
            case "sunspin": {
                drawBmp(c, StickerStore.bitmap("v:sun", base), S / 2f, S / 2f, (float) (1 + 0.05 * Math.sin(t * 4)), (float) ((t / 8.0 % 1.0) * 360), 255);
                break;
            }
            case "clap": {
                float sp = (float) Math.abs(Math.sin(t * 7));
                Bitmap h = StickerStore.bitmap("e:👏", base);
                drawBmp(c, h, S / 2f, S / 2f, 1f + 0.12f * sp, (float) (Math.sin(t * 7) * 8), 255);
                for (int i = 0; i < 3; i++) {
                    float a = (float) (-40 + i * 40);
                    Paint p = line(2.4f * u);
                    p.setAlpha((int) (255 * sp));
                    c.save();
                    c.rotate(a, S / 2f, S / 2f);
                    c.drawLine(S / 2f, 4 * u, S / 2f, 12 * u, p);
                    c.restore();
                }
                break;
            }
            default: {
                double ph = (t % 2.4) / 2.4;
                float y = (float) (80 - Math.sin(ph * Math.PI) * 60) * u;
                float x = (float) (20 + ph * 60) * u;
                for (int i = 0; i < 6; i++) {
                    float tp = (float) (ph - i * 0.03);
                    if (tp < 0) continue;
                    float tx = (float) (20 + tp * 60) * u, ty = (float) (80 - Math.sin(tp * Math.PI) * 60) * u;
                    Paint p = fill(i % 2 == 0 ? 0xFFFFA928 : 0xFFFF5A1F);
                    p.setAlpha(200 - i * 30);
                    c.drawCircle(tx - 4 * u, ty + 6 * u, (6 - i) * u, p);
                }
                drawBmp(c, StickerStore.bitmap("e:🚀", Math.max(48, S / 2)), x, y, 1f, (float) (Math.cos(ph * Math.PI) * -35 + 45 - 90 + 45), 255);
                break;
            }
        }
        return out;
    }

    public static Bitmap vector(String name, int px) {
        int pad = Math.max(3, px / 22);
        Bitmap a = art(name, px - pad * 2);
        Bitmap d = dieCut(a, pad);
        a.recycle();
        return d;
    }

    /** Эмодзи с белой каймой. */
    public static Bitmap emoji(String e, int px) {
        int pad = Math.max(3, px / 22);
        int inner = px - pad * 2;
        Bitmap b = Bitmap.createBitmap(inner, inner, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(inner * 0.78f);
        p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(e, inner / 2f, inner / 2f - (fm.ascent + fm.descent) / 2f, p);
        Bitmap d = dieCut(b, pad);
        b.recycle();
        return d;
    }

    /** Текстовая наклейка «WOW», «Люблю»… style — номер цветовой пары. */
    public static Bitmap text(String text, int style, int px) {
        int[] st = TEXT_STYLES[Math.abs(style) % TEXT_STYLES.length];
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        tp.setTextSize(px * 0.22f);
        tp.setColor(st[1]);
        tp.setTextAlign(Paint.Align.CENTER);
        float tw = tp.measureText(text);
        float padX = px * 0.09f, h = px * 0.36f;
        int w = Math.max((int) (tw + padX * 2), (int) h);
        int pad = Math.max(3, px / 28);
        Bitmap inner = Bitmap.createBitmap(w + 6, (int) h + 6, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(inner);
        RectF r = new RectF(3, 3, w + 3, h + 3);
        c.drawRoundRect(r, h * 0.45f, h * 0.45f, fill(st[0]));
        Paint o = line(Math.max(2f, px * 0.016f));
        c.drawRoundRect(r, h * 0.45f, h * 0.45f, o);
        Paint.FontMetrics fm = tp.getFontMetrics();
        c.drawText(text, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, tp);
        Bitmap d = dieCut(inner, pad);
        inner.recycle();
        return d;
    }
}
