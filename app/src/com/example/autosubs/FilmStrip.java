package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Раскадровка для таймлайна: несколько кадров по всей длине файла, а не одна картинка, повторённая по кругу.
 * Кадры грузятся в фоне по очереди, таймлайн перерисовывается по мере готовности.
 */
final class FilmStrip {
    private FilmStrip() {}

    static final int H = 96;           // высота кадра, px
    private static final int MAX = 80; // кадров на файл: даже для часового видео ≈ 5 МБ

    static final class Strip {
        long durUs;
        long stepUs;
        Bitmap[] frames;
        volatile boolean done;
    }

    private static final Map<String, Strip> MAP = new LinkedHashMap<String, Strip>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Strip> e) { return size() > 6; }
    };
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static Context app;
    static volatile Runnable onUpdate;

    static void init(Context c) { app = c.getApplicationContext(); }

    /** Кадр, ближайший к моменту srcUs исходного файла; null — пока не готов. */
    static Bitmap frame(Uri uri, long srcUs) {
        if (uri == null || app == null) return null;
        Strip s;
        String k = uri.toString();
        synchronized (MAP) {
            s = MAP.get(k);
            if (s == null) {
                s = new Strip();
                MAP.put(k, s);
                load(uri, s);
                return null;
            }
        }
        Bitmap[] fr = s.frames;
        if (fr == null || s.stepUs <= 0) return null;
        int i = (int) Math.max(0, Math.min(fr.length - 1, (srcUs + s.stepUs / 2) / s.stepUs));
        // если этот кадр ещё не загружен — ближайший готовый
        for (int d = 0; d < fr.length; d++) {
            if (i - d >= 0 && fr[i - d] != null) return fr[i - d];
            if (i + d < fr.length && fr[i + d] != null) return fr[i + d];
        }
        return null;
    }

    private static void load(final Uri uri, final Strip s) {
        POOL.submit(() -> {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(app, uri);
                String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                long dur = d == null ? 0 : Long.parseLong(d) * 1000L;
                if (dur <= 0) return;
                int n = (int) Math.max(2, Math.min(MAX, dur / 1_000_000L + 1));
                s.durUs = dur;
                s.stepUs = dur / n;
                Bitmap[] fr = new Bitmap[n + 1];
                s.frames = fr;
                // сначала каждый 8-й кадр, затем заполняем промежутки: таймлайн быстро получает разные картинки
                // короткие видео — точный кадр, длинные — ближайший ключевой (иначе загрузка шла бы минутами)
                int opt = dur < 180_000_000L ? MediaMetadataRetriever.OPTION_CLOSEST : MediaMetadataRetriever.OPTION_CLOSEST_SYNC;
                for (int stride : new int[]{8, 4, 2, 1}) {
                    for (int i = 0; i <= n; i += stride) {
                        if (fr[i] != null) continue;
                        long t = Math.min(dur - 1000, i * s.stepUs);
                        Bitmap b = OverlayFrames.frameAt(r, t, opt, 200);
                        if (b == null) continue;
                        if (b.getHeight() != H) {
                            Bitmap sc = Bitmap.createScaledBitmap(b, Math.max(2, Math.round(b.getWidth() * H / (float) b.getHeight())), H, true);
                            if (sc != b) b.recycle();
                            b = sc;
                        }
                        fr[i] = b;
                        Runnable u = onUpdate;
                        if (u != null) u.run();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                s.done = true;
                try { r.release(); } catch (Throwable ignored) { }
            }
        });
    }
}
