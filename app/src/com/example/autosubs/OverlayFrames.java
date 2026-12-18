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
        int shape, flt = -1, fpct, crop = -1;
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
                s.last = null;
            }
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
        int curF = 0, curP = 100, curC = 0;
        for (AudioItem x : Project.audios) if (x.id == id) {
            curF = x.filter;
            curP = x.filterPct;
            curC = Math.round(x.cropL * 1000) + 7 * Math.round(x.cropT * 1000) + 49 * Math.round(x.cropR * 1000) + 343 * Math.round(x.cropB * 1000);
            // хромакей и мягкий край тоже меняют готовый кадр
            curC = curC * 31 + java.util.Objects.hash(x.keyOn, x.keyColor, x.keySim, x.keySmooth, x.feather);
        }
        if (s.shape != shape || s.flt != curF || s.fpct != curP || s.crop != curC) {
            s.flt = curF;
            s.fpct = curP;
            s.crop = curC;
            s.shape = shape;
            s.lastT = Long.MIN_VALUE;
            s.last = null;
        }
        Bitmap cur = s.last;
        if (!peek && !s.busy && Math.abs(tUs - s.lastT) > 90000L && app != null) {
            s.busy = true;
            final St fs = s;
            final long want = Math.max(0, tUs);
            POOL.submit(() -> {
                try {
                    if (fs.dead) return;
                    AudioItem a = null;
                    for (AudioItem x : Project.audios) if (x.id == id) a = x;
                    if (a == null) return;
                    if (fs.r == null) fs.r = new FrameGrab(app, a.uri);
                    long t = want;
                    if (a.loop && a.durUs > 0) t = want % a.durUs;
                    t = Math.round(Math.min(t, Math.max(0, a.durUs - 1)) * (double) a.speed) + a.inUs;
                    // окошко на экране не больше ~360 px: берём кадр с запасом на обрезку, а не в полном размере
                    Bitmap f = fs.r.grab(t, 720, 3000);
                    if (f != null) {
                        Bitmap sh = shaped(f, fs.shape, a.filter, a.filterPct, a.cropL, a.cropT, a.cropR, a.cropB, a.feather, a.keyOn, a.keyColor, a.keySim, a.keySmooth);
                        if (sh != f) f.recycle();
                        fs.last = sh;
                        fs.lastT = want;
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
    static Bitmap shaped(Bitmap f, int shape, int filter, int pct, float cl, float ct, float cr, float cb,
                         int feather, boolean keyOn, int keyColor, int keySim, int keySmooth) {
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
        float k = Math.min(1f, 360f / Math.max(w, h));
        if (k < 1f) {
            f = Bitmap.createScaledBitmap(f, Math.max(2, Math.round(w * k)), Math.max(2, Math.round(h * k)), true);
            w = f.getWidth();
            h = f.getHeight();
        }
        int[] src = null;
        if (keyOn) {   // фон ищется по цветам до фильтра — как в шейдере экспорта
            src = new int[w * h];
            f.getPixels(src, 0, w, 0, 0, w, h);
        }
        if (filter != 0 && !Filters.isStyle(filter)) {
            Bitmap fb = Bitmap.createBitmap(f.getWidth(), f.getHeight(), Bitmap.Config.ARGB_8888);
            Paint fp = new Paint(Paint.FILTER_BITMAP_FLAG);
            fp.setColorFilter(new android.graphics.ColorMatrixColorFilter(Filters.matrixFor(filter, pct)));
            new Canvas(fb).drawBitmap(f, 0, 0, fp);
            f = fb;
        }
        if (keyOn || feather > 0) {   // маска с мягким краем и хромакей — по пикселям (кадр не больше 360 px)
            int[] px = new int[w * h];
            f.getPixels(px, 0, w, 0, 0, w, h);
            Keying.apply(src != null ? src : px, px, w, h, shape, feather, keyOn, keyColor, keySim, keySmooth);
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
