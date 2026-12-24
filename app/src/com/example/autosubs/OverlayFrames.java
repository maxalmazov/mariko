package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.MediaMetadataRetriever;

import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Кадры видео-окошка для предпросмотра. Берутся из файла несколько раз в секунду, поэтому в предпросмотре окошко движется рывками; в готовом видео плавно. */
final class OverlayFrames {
    private OverlayFrames() {}

    private static final class St {
        FrameGrab r;
        volatile Bitmap last;
        volatile long lastT = Long.MIN_VALUE;
        volatile boolean busy;
        /** Состояние выброшено (release/trim): декодер закрывается в потоке POOL, а не там, где он может работать. */
        volatile boolean dead;
        volatile long look = Long.MIN_VALUE;
        /** Последний прочитанный кадр без обработки: вид меняется ползунком без нового чтения файла. Только в потоке POOL. */
        Bitmap raw;
        long rawT = Long.MIN_VALUE;
    }

    /** Всё, от чего зависит готовый кадр, кроме времени. */
    private static long look(AudioItem a, int shape) {
        return java.util.Objects.hash(shape, a.filter, a.filterPct, a.cropL, a.cropT, a.cropR, a.cropB,
                a.keyOn, a.keyColor, a.keySim, a.keySmooth, a.keySpill, a.feather, a.mask, java.util.Arrays.hashCode(a.adj),
                Filters.isStyle(a.filter) ? Math.round(size(a) * 20) + 100 * Project.aspectIdx : 0);
    }

    /** Ширина окошка в долях ширины видео: от неё зависит размер точек и штрихов стилизации. */
    private static float size(AudioItem a) {
        for (Sticker s : Project.stickers) if (StickerStore.isOverlay(s.key) && StickerStore.overlayId(s.key) == a.id) return Math.max(0.04f, s.scale);
        return 0.35f;
    }

    // ---- стилизация: шейдер в потоке POOL
    private static StyleShot style;
    private static volatile boolean noStyle;

    /** Видна ли стилизация окошек в просмотре: на слабом телефоне она отключается. */
    static boolean stylesShown() { return !noStyle; }

    private static Bitmap styled(Bitmap f, AudioItem a, int srcW, int srcH, float size, int shape, float aspect) {
        if (noStyle || !Filters.isStyle(a.filter) || a.filterPct <= 0) return null;
        Bitmap r = null;
        try {
            if (style == null) style = new StyleShot();
            r = style.draw(f, a, srcW, srcH, StyleShot.share(size, shape, a, srcW, srcH, aspect), aspect);
        } catch (Throwable t) {
            PerfMon.event("Стилизация окошка в просмотре: " + t);
        }
        if (r == null) {
            noStyle = true;
            closeStyle();
        }
        return r;
    }

    private static void closeStyle() {
        if (style != null) style.close();
        style = null;
    }

    private static final HashMap<Integer, St> MAP = new HashMap<>();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static Context app;
    /** Вызывается из фонового потока, когда пришёл новый кадр. */
    static volatile Runnable onFrame;

    static void init(Context c) {
        app = c.getApplicationContext();
    }

    /** Нехватка памяти: отпускаем кадры и декодеры окошек; при следующей отрисовке они откроются снова. */
    static void trim() {
        release();
    }

    /**
     * Закрывает декодеры окошек. Закрытие ставится в очередь того же потока, где они работают:
     * раньше декодер закрывался из главного потока прямо во время чтения кадра (возможен сбой в нативном коде).
     */
    static synchronized void release() {
        final java.util.List<St> old = new java.util.ArrayList<>(MAP.values());
        MAP.clear();
        for (St s : old) s.dead = true;
        POOL.submit(() -> {
            for (St s : old) {
                try { if (s.r != null) s.r.close(); } catch (Throwable ignored) { }
                s.r = null;
                s.last = s.raw = null;
            }
            closeStyle();
        });
    }

    /**
     * Кадр видео не больше maxSide по большей стороне. На Android 8.1+ телефон сразу декодирует уменьшенный кадр,
     * иначе кадр 4K (≈33 МБ) создавался бы целиком ради превью в пару сотен пикселей.
     */
    static Bitmap frameAt(MediaMetadataRetriever r, long tUs, int option, int maxSide) {
        Bitmap f;
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            f = r.getScaledFrameAtTime(tUs, option, maxSide, maxSide);
            if (f != null) return f;
        }
        f = r.getFrameAtTime(tUs, option);
        if (f == null) return null;
        float k = Math.min(1f, maxSide / (float) Math.max(f.getWidth(), f.getHeight()));
        if (k >= 1f) return f;
        Bitmap s = Bitmap.createScaledBitmap(f, Math.max(1, Math.round(f.getWidth() * k)), Math.max(1, Math.round(f.getHeight() * k)), true);
        if (s != f) f.recycle();
        return s;
    }

    private static final Bitmap[] PLACEHOLDER = new Bitmap[3];

    private static Bitmap placeholder(int shape) {
        int k = Math.max(0, Math.min(2, shape));
        if (PLACEHOLDER[k] != null) return PLACEHOLDER[k];
        Bitmap b = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
        PLACEHOLDER[k] = b;
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2A2D38);
        cv.drawRoundRect(new RectF(0, 0, 160, 90), 12, 12, p);
        return b;
    }

    /** Кадр для рисования; сам запускает загрузку следующего. peek=true — только то, что уже есть. */
    static Bitmap frame(String key, long tUs, int px, boolean peek) {
        int id = StickerStore.overlayId(key), shape = StickerStore.overlayShape(key);
        St s;
        synchronized (OverlayFrames.class) {
            s = MAP.get(id);
            if (s == null) {
                s = new St();
                MAP.put(id, s);
            }
        }
        long look = 17;
        for (AudioItem x : Project.audios) if (x.id == id) look = look(x, shape);
        if (s.look != look) {   // прежний вид остаётся на экране, пока не готов новый
            s.look = look;
            s.lastT = Long.MIN_VALUE;
        }
        Bitmap cur = s.last;
        if (!peek && !s.busy && (s.lastT == Long.MIN_VALUE || Math.abs(tUs - s.lastT) > 90000L) && app != null) {
            s.busy = true;
            final St fs = s;
            final long want = Math.max(0, tUs);
            final boolean restyle = s.lastT == Long.MIN_VALUE;
            final float aspect = Project.aspect();
            float sz = 0.35f;
            for (AudioItem x : Project.audios) if (x.id == id) sz = size(x);
            final float size = sz;
            POOL.submit(() -> {
                try {
                    if (fs.dead) return;
                    AudioItem a = null;
                    for (AudioItem x : Project.audios) if (x.id == id) a = x;
                    if (a == null) return;
                    if (fs.r == null) fs.r = new FrameGrab(app, a.uri);
                    long t = source(a, want);
                    // окошко на экране не больше ~360 px: берём кадр с запасом на обрезку, а не в полном размере
                    long asked = fs.look;
                    int form = StickerStore.overlayShape(key);
                    Bitmap f = restyle && fs.raw != null && Math.abs(t - fs.rawT) < 1000L ? fs.raw : fs.r.grab(t, 720, 3000);
                    if (f != null) {
                        if (fs.raw != null && fs.raw != f && fs.raw != fs.last) fs.raw.recycle();
                        fs.raw = f;
                        fs.rawT = t;
                        fs.last = shaped(f, styled(f, a, fs.r.srcW, fs.r.srcH, size, form, aspect), form, a);
                        fs.lastT = fs.look == asked ? want : Long.MIN_VALUE;   // вид сменили, пока рисовали: ещё раз
                        Runnable r = onFrame;
                        if (r != null) r.run();
                    }
                } catch (Throwable ignored) {
                } finally {
                    fs.busy = false;
                    if (fs.dead && fs.r != null) {   // выброшено во время чтения кадра
                        try { fs.r.close(); } catch (Throwable ignored) { }
                        fs.r = null;
                    }
                }
            });
        }
        return cur != null ? cur : placeholder(shape);
    }

    /** Уменьшает кадр и применяет форму: 0 — прямоугольник, 1 — скруглённый, 2 — круг. */
    private static Bitmap shaped(Bitmap f, Bitmap styled, int shape, AudioItem a) {
        f = cut(f, shape, a);
        if (styled != null) styled = cut(styled, shape, a);
        return finish(f, styled, shape, a);
    }

    /** Место файла, которое окошко показывает через local мкс от своего начала. */
    static long source(AudioItem a, long local) {
        long t = Math.max(0, local);
        if (a.loop && a.durUs > 0) t %= a.durUs;
        return Math.round(Math.min(t, Math.max(0, a.durUs - 1)) * (double) a.speed) + a.inUs;
    }

    /** Кадр окошка, каким он снят: только кадрирование и форма, без фильтра, хромакея и маски. Не с главного потока. */
    static Bitmap plain(Context c, AudioItem a, int shape, long local) throws Exception {
        try (FrameGrab g = new FrameGrab(c, a.uri)) {
            Bitmap f = g.grab(source(a, local), 1280, 3000);
            return f == null ? null : cut(f, shape, a, 1280);
        }
    }

    private static Bitmap cut(Bitmap f, int shape, AudioItem a) { return cut(f, shape, a, 360); }

    /** Кадрирование, квадрат для круга и размер не больше max точек. */
    private static Bitmap cut(Bitmap f, int shape, AudioItem a, int max) {
        float cl = a.cropL, ct = a.cropT, cr = a.cropR, cb = a.cropB;
        int w = f.getWidth(), h = f.getHeight();
        if (cl > 0.001f || ct > 0.001f || cr < 0.999f || cb < 0.999f) {
            int x0 = Math.round(cl * w), y0 = Math.round(ct * h);
            int x1 = Math.max(x0 + 2, Math.round(cr * w)), y1 = Math.max(y0 + 2, Math.round(cb * h));
            f = Bitmap.createBitmap(f, Math.min(x0, w - 2), Math.min(y0, h - 2), Math.min(x1, w) - Math.min(x0, w - 2), Math.min(y1, h) - Math.min(y0, h - 2));
            w = f.getWidth();
            h = f.getHeight();
        }
        if (shape == 2) {
            int side = Math.min(w, h);
            Bitmap sq = Bitmap.createBitmap(f, (w - side) / 2, (h - side) / 2, side, side);
            f = sq;
            w = h = side;
        }
        float k = Math.min(1f, max / (float) Math.max(w, h));
        if (k < 1f) {
            f = Bitmap.createScaledBitmap(f, Math.max(2, Math.round(w * k)), Math.max(2, Math.round(h * k)), true);
        }
        return f;
    }

    /** styled — тот же кадр после шейдера (стиль и коррекция уже в нём) или null. */
    private static Bitmap finish(Bitmap f, Bitmap styled, int shape, AudioItem a) {
        int w = f.getWidth(), h = f.getHeight();
        boolean color = a.filter != 0 && !Filters.isStyle(a.filter) || a.hasAdj();
        if (styled != null || color || a.keyOn || a.feather > 0 || a.mask.on()) {   // по пикселям теми же формулами, что в шейдере (кадр не больше 360 px)
            int[] src = new int[w * h];
            f.getPixels(src, 0, w, 0, 0, w, h);
            int[] px = src;
            if (styled != null) {
                px = new int[w * h];
                styled.getPixels(px, 0, w, 0, 0, w, h);
            } else if (color) {   // фон для хромакея ищется по цветам до фильтра
                px = src.clone();
                Tone.apply(px, a.filter, a.filterPct, a.adj);
            }
            Keying.apply(src, px, w, h, shape, a.feather, a.keyOn, a.keyColor, a.keySim, a.keySmooth, a.keySpill);
            a.mask.apply(px, w, h);
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, w, 0, 0, w, h);
            return out;
        }
        if (shape == 0) return f;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        float r = shape == 2 ? Math.min(w, h) / 2f : Math.min(w, h) * 0.12f;
        cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
        return out;
    }
}
