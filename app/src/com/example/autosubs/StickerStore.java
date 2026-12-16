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
 * "f:путь" — своя картинка, "g:путь" — свой GIF (анимированный).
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

    public static String emojiKey(String e) { return "e:" + e; }

    public static int defaultAnim(String key) {
        if (key.startsWith("g:") || key.startsWith("a:")) return 0;
        if (key.startsWith("t:")) return 3;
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
                    gif("g:" + f.getPath());   // проверка, что читается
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
    private static final class Gif {
        Bitmap[] frames;
        long[] ends;     // накопленные конец каждого кадра, мс
        long total;
    }

    /** Держим в памяти не больше 4 GIF: каждый — это все его кадры. */
    private static final Map<String, Gif> GIFS = new java.util.LinkedHashMap<String, Gif>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Gif> e) { return size() > 4; }
    };

    private static synchronized Gif gif(String key) throws Exception {
        Gif g = GIFS.get(key);
        if (g != null) return g;
        GifDecoder d = GifDecoder.decode(new File(key.substring(2)), 90);
        g = new Gif();
        int n = d.frames.size();
        g.frames = new Bitmap[n];
        g.ends = new long[n];
        float k = Math.min(1f, 256f / Math.max(d.width, d.height));
        int w = Math.max(1, Math.round(d.width * k)), h = Math.max(1, Math.round(d.height * k));
        long t = 0;
        for (int i = 0; i < n; i++) {
            Bitmap b = Bitmap.createBitmap(d.frames.get(i), d.width, d.height, Bitmap.Config.ARGB_8888);
            g.frames[i] = k < 1f ? Bitmap.createScaledBitmap(b, w, h, true) : b;
            t += d.delaysMs.get(i);
            g.ends[i] = t;
        }
        g.total = Math.max(1, t);
        GIFS.put(key, g);
        return g;
    }

    public static int frameIndex(String key, long tUs) {
        if (key.startsWith("a:")) return (int) (tUs / 40000L);
        if (!key.startsWith("g:")) return 0;
        try {
            Gif g = gif(key);
            long ms = (tUs / 1000) % g.total;
            for (int i = 0; i < g.ends.length; i++) if (ms < g.ends[i]) return i;
        } catch (Throwable ignored) {
        }
        return 0;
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

    public static Bitmap frame(String key, int px, long tUs) {
        if (isOverlay(key)) return OverlayFrames.frame(key, tUs, px, false);
        if (key.startsWith("a:")) return StickerArt.animated(key.substring(2), px, tUs);
        if (key.startsWith("g:")) {
            try {
                return gif(key).frames[frameIndex(key, tUs)];
            } catch (Throwable t) {
                return bitmap("v:star", px);
            }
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
        if (key.startsWith("e:")) {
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
