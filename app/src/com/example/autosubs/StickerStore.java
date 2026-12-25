package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Стикеры. Ключ: "v:heart" — нарисованный, "e:🎄" — эмодзи с каймой, "t:WOW|1" — надпись,
 * "f:путь" — своя картинка, "p:путь" — фото поверх видео, "g:путь" — свой GIF (анимированный).
 */
public final class StickerStore {
    private StickerStore() {}

    public static final String[] PACK_NAMES = {
            "Анимированные", "Новый год", "Йога", "Миллениалы", "Дом", "Любовь", "Вечеринка", "Еда", "Путешествия",
            "Спорт", "Животные", "Эмоции", "Природа", "Хэллоуин", "Учёба и работа", "Музыка и кино",
            "Жесты", "Праздники", "Космос и технологии", "Символы", "Слова"};

    private static String[] pk(String... a) { return a; }

    public static final String[][] PACKS = {
            animatedPack(),
            pk("v:tree", "v:snowflake", "v:gift", "v:star", "t:С НОВЫМ ГОДОМ!|0", "t:Ура!|1", "e:🎄", "e:🎅", "e:⛄", "e:🥂", "e:🎆", "e:🔔"),
            pk("v:lotus", "v:sun", "v:moon", "v:leaf", "t:Дыши|2", "t:Намасте|3", "e:🕉️", "e:☮️", "e:🌿", "e:🍵", "e:🙏", "e:🌅"),
            pk("v:sparkles", "v:heart", "v:bolt", "v:crown", "v:cup", "t:Вайб|4", "t:Мне норм|1", "t:Кринж|0", "e:🥑", "e:💅", "e:🤳", "e:✨"),
            pk("v:house", "v:heart", "v:cup", "v:sun", "t:Дом, милый дом|2", "t:Уют|3", "e:🛋️", "e:🛏️", "e:🕯️", "e:🌱", "e:🍳", "e:📺"),
            pk("v:heart", "v:sparkles", "v:flower", "v:balloon", "t:Люблю|0", "t:Ты мой мир|4", "e:❤️", "e:💕", "e:😍", "e:💌", "e:🌹", "e:💋"),
            pk("v:burst", "v:balloon", "v:star", "v:sparkles", "t:Party!|1", "t:Погнали!|4", "e:🎉", "e:🎂", "e:🎊", "e:🍾", "e:🎤", "e:🍹"),
            pk("t:Вкусно!|2", "t:Ням|1", "v:cup", "v:heart", "e:🍕", "e:🍔", "e:🍟", "e:🌮", "e:🍣", "e:🍩", "e:🍦", "e:🍓", "e:🍉", "e:🥐", "e:🍜", "e:🥗"),
            pk("v:sun", "v:cloud", "v:rainbow", "t:Отпуск|1", "t:В путь!|2", "e:✈️", "e:🏖️", "e:🗺️", "e:🏔️", "e:🚗", "e:⛺", "e:📍", "e:🌍", "e:🌴"),
            pk("v:bolt", "v:star", "v:crown", "t:Сила!|0", "t:Чемпион|4", "e:🏋️", "e:⚽", "e:🏀", "e:🏃", "e:🚴", "e:🥊", "e:🏆", "e:🥇"),
            pk("v:heart", "v:star", "t:Мимими|3", "e:🐶", "e:🐱", "e:🐼", "e:🦊", "e:🐸", "e:🦁", "e:🐧", "e:🐨", "e:🐰", "e:🐻", "e:🐥"),
            pk("v:burst", "v:heart", "t:WOW|0", "t:LOL|1", "t:Омг|4", "t:Пф|2", "e:😂", "e:🤣", "e:😎", "e:🥺", "e:😭", "e:😱", "e:🤔", "e:🙃", "e:😴", "e:😆", "e:😡"),
            pk("v:sun", "v:cloud", "v:flower", "v:moon", "v:leaf", "v:rainbow", "e:🌊", "e:🔥", "e:🍀", "e:🌲", "e:🍂", "e:⚡"),
            pk("v:moon", "v:star", "t:Бу!|5", "t:Хэллоуин|5", "e:🎃", "e:👻", "e:🦇", "e:🕷️", "e:💀", "e:🕸️", "e:🍬", "e:🔮"),
            pk("v:bolt", "v:star", "v:cup", "t:Дедлайн!|0", "t:Успех|1", "e:💻", "e:📚", "e:✏️", "e:🎓", "e:📊", "e:💡", "e:📝", "e:⏰", "e:📌", "e:🚀"),
            pk("v:note", "v:star", "v:sparkles", "t:Live|0", "t:Кино|4", "e:🎵", "e:🎸", "e:🎹", "e:🥁", "e:🎬", "e:🍿", "e:🎤", "e:🎧", "e:📻", "e:🎭"),
            pk("e:👍", "e:👎", "e:👏", "e:🙌", "e:🤝", "e:✌️", "e:🤞", "e:🤟", "e:🤘", "e:👌", "e:💪", "e:🙈", "e:🙉", "e:🙊", "e:👀"),
            pk("e:🎂", "e:🎁", "e:🎈", "e:🥳", "e:🧨", "e:🐣", "e:🥚", "e:🌷", "e:💐", "e:🎓", "e:💍", "e:👰", "e:🤵", "e:🪔", "e:🎑", "e:🎍", "e:🎋"),
            pk("e:🚀", "e:🛸", "e:🌌", "e:🪐", "e:🌙", "e:☄️", "e:👽", "e:🤖", "e:🛰️", "e:🔭", "e:💾", "e:🖥️", "e:📱", "e:🎮", "e:🕹️", "e:🔋", "e:⚙️", "e:🧬"),
            pk("e:✅", "e:❌", "e:❗", "e:❓", "e:💯", "e:🔥", "e:⭐", "e:💥", "e:💫", "e:💢", "e:💤", "e:💬", "e:➡️", "e:⬅️", "e:⬆️", "e:⬇️", "e:🔴", "e:🟢", "e:🆕", "e:🔝", "e:🆒"),
            pk("t:ДА|2", "t:НЕТ|0", "t:СМОТРИ!|5", "t:СЕКРЕТ|3", "t:ВАУ!|1", "t:ТОП|2", "t:Ну такое|3", "t:Спасибо!|4", "t:Привет!|1", "t:Пока!|0", "t:Скоро|5", "t:НОВОЕ|0", "t:Часть 2|3", "t:Лайк|4", "t:Хаха|1", "t:Любимка|4")};

    private static String[] animatedPack() {
        String[] r = new String[StickerArt.ANIMATED.length];
        for (int i = 0; i < r.length; i++) r[i] = "a:" + StickerArt.ANIMATED[i];
        return r;
    }

    public static final String[] ANIM_NAMES = {"Без анимации", "Прыжок", "Качание", "Пульс", "Вращение", "Парение", "Появление", "Дрожь"};

    /** Кэш картинок по объёму памяти (КБ), а не по штукам: 64 картинки по 512 px — это уже 64 МБ. */
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) Math.min(32 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 10)) {
        @Override protected int sizeOf(String k, Bitmap b) { return Math.max(1, b.getByteCount() / 1024); }
    };

    /** Размер картинки с шагом 32 px: при щипке не плодим десятки почти одинаковых копий. */
    public static int bucket(int px) {
        return Math.max(64, Math.min(512, (px + 31) / 32 * 32));
    }

    /** У фото шаг крупнее и предел выше: оно бывает во весь кадр. */
    static int bucket(String key, int px) {
        if (!isPhoto(key)) return bucket(px);
        int s = 256;
        while (s < px && s < PhotoStore.LAYER_SIDE) s *= 2;
        return s;
    }

    static boolean isPhoto(String key) { return key != null && key.startsWith("p:"); }

    public static String emojiKey(String e) { return "e:" + e; }

    public static int defaultAnim(String key) {
        if (key.startsWith("g:") || key.startsWith("a:") || isPhoto(key)) return 0;
        if (key.startsWith("t:")) return 3;
        if (TextTitle.is(key)) return 0;
        int[] pool = {1, 2, 3, 5};
        return pool[Math.abs(key.hashCode()) % pool.length];
    }

    /** Сдвиг (доли высоты), масштаб и поворот для анимации в момент tUs от начала стикера. out = {dx, dy, scale, rot}. */
    public static void anim(int a, long tUs, float[] out) {
        double t = tUs / 1e6;
        out[0] = 0; out[1] = 0; out[2] = 1; out[3] = 0;
        switch (a) {
            case 1: out[1] = (float) (-0.14 * Math.abs(Math.sin(Math.PI * t / 0.8))); break;
            case 2: out[3] = (float) (9 * Math.sin(2 * Math.PI * t / 1.1)); break;
            case 3: out[2] = (float) (1 + 0.09 * Math.sin(2 * Math.PI * t / 0.9)); break;
            case 4: out[3] = (float) ((t / 3.0 % 1.0) * 360); break;
            case 5: out[1] = (float) (0.05 * Math.sin(2 * Math.PI * t / 2.2)); out[0] = (float) (0.03 * Math.cos(2 * Math.PI * t / 3.1)); break;
            case 6: {
                double k = Math.min(1, t / 0.45);
                double s = k >= 1 ? 1 : 1 - Math.pow(1 - k, 3) * Math.cos(k * 10) ;
                out[2] = (float) Math.max(0.01, s);
                break;
            }
            case 7: out[3] = (float) (4 * Math.sin(2 * Math.PI * t * 7)); out[0] = (float) (0.012 * Math.sin(2 * Math.PI * t * 9)); break;
            default: break;
        }
    }

    // ---------------------------------------------------------------- свои файлы
    public static List<File> mine(Context c) {
        List<File> r = new ArrayList<>();
        File[] fs = new File(c.getFilesDir(), "stickers").listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs);
            for (File f : fs) r.add(f);
        }
        return r;
    }

    public static String keyFor(File f) {
        return (f.getName().endsWith(".gif") ? "g:" : "f:") + f.getPath();
    }

    /** Импортирует PNG/WebP/JPG или GIF в «Мои». Возвращает ключ или null. */
    public static String importUri(Context c, Uri u) {
        try {
            File d = new File(c.getFilesDir(), "stickers");
            d.mkdirs();
            byte[] head = new byte[6];
            try (InputStream in = c.getContentResolver().openInputStream(u)) {
                if (in.read(head) < 6) return null;
            }
            if (head[0] == 'G' && head[1] == 'I' && head[2] == 'F') {
                File f = new File(d, "s" + System.currentTimeMillis() + ".gif");
                try (InputStream in = c.getContentResolver().openInputStream(u); FileOutputStream os = new FileOutputStream(f)) {
                    byte[] buf = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                try {
                    gifBlocking("g:" + f.getPath());   // проверка, что читается (импорт идёт не на главном потоке)
                } catch (Throwable t) {
                    f.delete();
                    return null;
                }
                return "g:" + f.getPath();
            }
            File f = new File(d, "s" + System.currentTimeMillis() + ".png");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            int ss = 1;
            while (Math.max(o.outWidth, o.outHeight) / ss > 768) ss *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = ss;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return null;
            try (FileOutputStream os = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, os); }
            b.recycle();
            return "f:" + f.getPath();
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- GIF
    /** Разобранный GIF: уменьшенные кадры и время каждого. Неизменяем после создания. */
    public static final class GifAnim {
        final Bitmap[] frames;
        final long[] ends;     // накопленный конец каждого кадра, мс
        final long total;
        final long bytes;

        GifAnim(Bitmap[] frames, long[] ends) {
            this.frames = frames;
            this.ends = ends;
            this.total = Math.max(1, ends.length == 0 ? 1 : ends[ends.length - 1]);
            long b = 0;
            for (Bitmap f : frames) b += f.getByteCount();
            this.bytes = b;
        }

        public int index(long tUs) {
            long ms = (tUs / 1000) % total;
            for (int i = 0; i < ends.length; i++) if (ms < ends[i]) return i;
            return 0;
        }

        public Bitmap frame(long tUs) { return frames[index(tUs)]; }
    }

    private static final int GIF_MAX_FRAMES = 90;
    private static final int GIF_SIDE = 256;
    /** Бюджет на все разобранные GIF: не больше 24 МБ и не больше 1/12 доступной Java-памяти. */
    private static final BudgetCache<String, GifAnim> GIFS = new BudgetCache<>(6,
            Math.min(24L << 20, Runtime.getRuntime().maxMemory() / 12), g -> g.bytes);
    /** Разбор идёт в одном фоновом потоке; один и тот же GIF не разбирается дважды. */
    private static final java.util.concurrent.ExecutorService GIF_POOL = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gif-decode");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final java.util.Map<String, java.util.concurrent.Future<GifAnim>> LOADING = new java.util.concurrent.ConcurrentHashMap<>();
    /** Вызывается (из фонового потока), когда очередной GIF готов: экран перерисовывает стикеры. */
    public static volatile Runnable onGifReady;
    private static Bitmap EMPTY;

    /** Прозрачная заглушка, пока GIF разбирается: на экране просто ничего, без ошибок. */
    private static synchronized Bitmap empty() {
        if (EMPTY == null) EMPTY = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        return EMPTY;
    }

    /** Разбор GIF: кадры по одному сразу уменьшаются, полноразмерный кадр живёт только на время конвертации. */
    static GifAnim decodeGif(String key) throws Exception {
        final List<Bitmap> out = new ArrayList<>();
        final List<Long> ends = new ArrayList<>();
        final long[] t = {0};
        try {
            GifDecoder.decode(new File(key.substring(2)), GIF_MAX_FRAMES, (argb, w, h, delay) -> {
                float k = Math.min(1f, GIF_SIDE / (float) Math.max(w, h));
                Bitmap full = Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888);
                Bitmap f = full;
                if (k < 1f) {
                    f = Bitmap.createScaledBitmap(full, Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), true);
                    if (f != full) full.recycle();
                }
                out.add(f);
                t[0] += delay;
                ends.add(t[0]);
            });
        } catch (Throwable e) {
            for (Bitmap b : out) b.recycle();   // никто ещё не видел эти кадры — можно освободить сразу
            throw e instanceof Exception ? (Exception) e : new Exception(e);
        }
        long[] e = new long[ends.size()];
        for (int i = 0; i < e.length; i++) e[i] = ends.get(i);
        return new GifAnim(out.toArray(new Bitmap[0]), e);
    }

    private static java.util.concurrent.Future<GifAnim> request(final String key) {
        return LOADING.computeIfAbsent(key, k -> GIF_POOL.submit(() -> {
            try {
                GifAnim g = decodeGif(k);
                GIFS.put(k, g);   // вытесненные не освобождаем: их кадр может ещё рисоваться
                Runnable r = onGifReady;
                if (r != null) r.run();
                return g;
            } finally {
                LOADING.remove(k);
            }
        }));
    }

    /** Готовый GIF или null; если не готов — запускает разбор в фоне. Безопасно звать из onDraw. */
    public static GifAnim gifIfReady(String key) {
        GifAnim g = GIFS.get(key);
        if (g == null) request(key);
        return g;
    }

    /** Дождаться разбора (для экспорта и проверки при импорте). Не вызывать на главном потоке. */
    public static GifAnim gifBlocking(String key) throws Exception {
        GifAnim g = GIFS.get(key);
        if (g != null) return g;
        try {
            return request(key).get(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause();
            throw c instanceof Exception ? (Exception) c : new Exception(c);
        }
    }

    public static int frameIndex(String key, long tUs) {
        if (key.startsWith("a:")) return (int) (tUs / 40000L);
        if (!key.startsWith("g:")) return 0;
        GifAnim g = gifIfReady(key);
        return g == null ? 0 : g.index(tUs);
    }

    /** Ответ на нехватку памяти: level как в onTrimMemory. Используемое сейчас не освобождается, только ссылки. */
    public static void trimMemory(int level) {
        if (level >= 60 /* TRIM_MEMORY_MODERATE */ || level == 15 /* RUNNING_CRITICAL */) {
            GIFS.trimToFraction(0f);
            CACHE.evictAll();
        } else if (level >= 40 /* BACKGROUND */ || level == 10 /* RUNNING_LOW */) {
            GIFS.trimToFraction(0.5f);
            CACHE.trimToSize(CACHE.maxSize() / 2);
        }
    }

    public static String memoryInfo() {
        return "GIF " + GIFS.size() + " шт, " + (GIFS.bytes() >> 20) + " МБ; стикеры " + (CACHE.size() >> 10) + " МБ";
    }

    /** Картинка стикера в момент tUs (для анимированных GIF — нужный кадр). */
    public static boolean isOverlay(String key) {
        return key != null && key.startsWith("o:");
    }

    /** Ключ окошка с видео: «o:НОМЕР_ДОРОЖКИ:ФОРМА». */
    public static int overlayId(String key) {
        try { return Integer.parseInt(key.split(":")[1]); } catch (Exception e) { return -1; }
    }

    public static int overlayShape(String key) {
        try { return Integer.parseInt(key.split(":")[2]); } catch (Exception e) { return 1; }
    }

    public static String overlayKey(int id, int shape) {
        return "o:" + id + ":" + shape;
    }

    /** Картинка текста шириной около px: тем же рисовальщиком, что и субтитры (шрифт, обводка, фон). */
    static Bitmap renderTitle(TextTitle t, int px) {
        StyleSettings s = new StyleSettings();
        s.family = t.family;
        s.bold = t.bold();
        s.italic = t.italic();
        s.outline = t.outline();
        s.outlineColor = t.outlineColor;
        s.textColor = t.color;
        s.boxColor = t.boxColor;
        s.boxOpacity = t.boxOpacity;
        s.hlMode = 0;
        s.sizePct = 10f;
        s.maxWidthPct = 85;
        String text = t.text == null || t.text.trim().isEmpty() ? " " : t.text;
        // первый проход — узнать ширину блока, второй — нарисовать так, чтобы ширина вышла около px
        SubtitleRenderer.Result r = SubtitleRenderer.render(text, s, 1000, 1000);
        if (r == null || r.bmp == null) return Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        int bw = r.bmp.getWidth();
        r.bmp.recycle();
        int side = Math.max(100, Math.min(4000, Math.round(1000f * px / Math.max(1, bw))));
        SubtitleRenderer.Result q = SubtitleRenderer.render(text, s, side, side);
        return q != null && q.bmp != null ? q.bmp : Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
    }

    public static Bitmap frame(String key, int px, long tUs) {
        if (isOverlay(key)) return OverlayFrames.frame(key, tUs, px, false);
        if (key.startsWith("a:")) return StickerArt.animated(key.substring(2), px, tUs);
        if (key.startsWith("g:")) {
            GifAnim g = gifIfReady(key);
            return g != null ? g.frame(tUs) : empty();
        }
        return bitmap(key, px);
    }

    public static synchronized Bitmap bitmap(String key, int px) {
        if (isOverlay(key)) return OverlayFrames.frame(key, 0, px, true);
        if (key.startsWith("g:")) return frame(key, px, 0);
        if (key.startsWith("a:")) return StickerArt.animated(key.substring(2), px, 300000);
        px = Math.max(48, px);
        String ck = key + "@" + px;
        Bitmap b = CACHE.get(ck);
        if (b != null && !b.isRecycled()) return b;
        if (TextTitle.is(key)) {
            b = renderTitle(TextTitle.parse(key), px);
        } else if (key.startsWith("e:")) {
            b = StickerArt.emoji(key.substring(2), px);
        } else if (key.startsWith("v:")) {
            b = StickerArt.vector(key.substring(2), px);
        } else if (key.startsWith("t:")) {
            String body = key.substring(2);
            int bar = body.lastIndexOf('|');
            int style = 0;
            String text = body;
            if (bar >= 0) {
                text = body.substring(0, bar);
                try { style = Integer.parseInt(body.substring(bar + 1)); } catch (Exception ignored) { }
            }
            b = StickerArt.text(text, style, px);
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            String path = key.substring(2);
            BitmapFactory.decodeFile(path, o);
            int ss = 1;
            while (Math.max(o.outWidth, o.outHeight) / ss > px * 2) ss *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = ss;
            b = BitmapFactory.decodeFile(path, o);
            if (b == null) b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        }
        CACHE.put(ck, b);
        return b;
    }
}
