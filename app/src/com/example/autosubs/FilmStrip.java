package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Раскадровка для таймлайна: несколько кадров по всей длине файла, а не одна картинка, повторённая по кругу.
 * Кадры грузятся в одном фоновом потоке, таймлайн перерисовывается по мере готовности.
 *
 * Жизненный цикл: раскадровки живут в LRU по числу файлов. При вытеснении, смене проекта (retain)
 * или нехватке памяти (trim) задача загрузки отменяется, а ссылки на кадры отпускаются. Кадры не
 * освобождаются через recycle(): таймлайн может рисовать их в этот же момент; их память вернёт сборщик.
 */
final class FilmStrip {
    private FilmStrip() {}

    static final int H = 96;           // высота кадра, px
    private static final int MAX = 80; // кадров на файл: даже для часового видео ≈ 5 МБ
    /** Раскадровок в памяти: по ~5 МБ каждая, на слабых телефонах меньше. */
    private static final int MAX_STRIPS = (int) Math.max(2, Math.min(6, Runtime.getRuntime().maxMemory() / (32L << 20)));

    static final class Strip {
        volatile long stepUs;
        /** Атомарный массив: фоновый поток пишет кадр, поток интерфейса видит его целиком. */
        volatile AtomicReferenceArray<Bitmap> frames;
        volatile boolean cancelled;
        volatile boolean done;
        Future<?> task;
    }

    private static final Map<String, Strip> MAP = new LinkedHashMap<>(8, 0.75f, true);
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "filmstrip");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static Context app;
    static volatile Runnable onUpdate;

    static void init(Context c) { app = c.getApplicationContext(); }

    private static void cancel(Strip s) {
        s.cancelled = true;
        Future<?> f = s.task;
        if (f != null) f.cancel(false);   // ещё не начатая задача не запустится; начатая увидит флаг
        s.frames = null;
    }

    /** Кадр, ближайший к моменту srcUs исходного файла; null — пока не готов. Вызывается из onDraw: ничего не ждёт. */
    static Bitmap frame(Uri uri, long srcUs) {
        if (uri == null || app == null) return null;
        Strip s;
        String k = uri.toString();
        synchronized (MAP) {
            s = MAP.get(k);
            if (s == null) {
                s = new Strip();
                MAP.put(k, s);
                Iterator<Map.Entry<String, Strip>> it = MAP.entrySet().iterator();
                while (MAP.size() > MAX_STRIPS && it.hasNext()) {
                    Map.Entry<String, Strip> e = it.next();
                    if (e.getValue() == s) continue;
                    cancel(e.getValue());
                    it.remove();
                }
                s.task = POOL.submit(load(uri, s));
                return null;
            }
        }
        return pick(s.frames, s.stepUs, srcUs);
    }

    /** Ближайший к времени загруженный кадр. Отдельно от Android, чтобы проверять на компьютере. */
    static <T> T pick(AtomicReferenceArray<T> fr, long stepUs, long srcUs) {
        if (fr == null || stepUs <= 0) return null;
        int n = fr.length();
        int i = (int) Math.max(0, Math.min(n - 1, (srcUs + stepUs / 2) / stepUs));
        for (int d = 0; d < n; d++) {
            T a = i - d >= 0 ? fr.get(i - d) : null;
            if (a != null) return a;
            T b = i + d < n ? fr.get(i + d) : null;
            if (b != null) return b;
            if (i - d < 0 && i + d >= n) break;
        }
        return null;
    }

    /** Оставить только раскадровки файлов текущего проекта; остальные отменить и отпустить. */
    static void retain(Set<String> uris) {
        synchronized (MAP) {
            Iterator<Map.Entry<String, Strip>> it = MAP.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Strip> e = it.next();
                if (!uris.contains(e.getKey())) {
                    cancel(e.getValue());
                    it.remove();
                }
            }
        }
    }

    /** Нехватка памяти: отпускаем всё, при следующей отрисовке видимые загрузятся снова. */
    static void trim() {
        synchronized (MAP) {
            for (Strip s : MAP.values()) cancel(s);
            MAP.clear();
        }
    }

    static String memoryInfo() {
        long b = 0;
        int n;
        synchronized (MAP) {
            n = MAP.size();
            for (Strip s : MAP.values()) {
                AtomicReferenceArray<Bitmap> fr = s.frames;
                if (fr == null) continue;
                for (int i = 0; i < fr.length(); i++) { Bitmap x = fr.get(i); if (x != null) b += x.getByteCount(); }
            }
        }
        return "раскадровки " + n + " шт, " + (b >> 20) + " МБ";
    }

    private static Runnable load(final Uri uri, final Strip s) {
        return () -> {
            if (s.cancelled) return;
            FrameGrab r = null;
            try {
                long dur = Media.probe(app, uri).durUs;
                if (dur <= 0 || s.cancelled) return;
                r = new FrameGrab(app, uri);
                int n = (int) Math.max(2, Math.min(MAX, dur / 1_000_000L + 1));
                long step = dur / n;
                AtomicReferenceArray<Bitmap> fr = new AtomicReferenceArray<>(n + 1);
                s.stepUs = step;
                s.frames = fr;   // volatile-запись после stepUs: читатель видит согласованную пару
                // сначала каждый 8-й кадр, затем промежутки: таймлайн быстро получает разные картинки
                for (int stride : new int[]{8, 4, 2, 1}) {
                    for (int i = 0; i <= n; i += stride) {
                        if (s.cancelled) return;
                        if (fr.get(i) != null) continue;
                        long t = Math.min(dur - 1000, i * step);
                        Bitmap b = r.grab(t, 200, 4000);
                        if (b == null) continue;
                        if (b.getHeight() != H) {
                            Bitmap sc = Bitmap.createScaledBitmap(b, Math.max(2, Math.round(b.getWidth() * H / (float) b.getHeight())), H, true);
                            if (sc != b) b.recycle();   // промежуточный кадр никто не видел
                            b = sc;
                        }
                        if (s.cancelled) return;
                        fr.set(i, b);
                        Runnable u = onUpdate;
                        if (u != null) u.run();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                s.done = true;
                if (r != null) r.close();
            }
        };
    }
}
