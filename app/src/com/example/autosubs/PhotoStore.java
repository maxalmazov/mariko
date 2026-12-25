package com.example.autosubs;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Фото проекта: копия в памяти приложения, чтение уменьшенных картинок в фоне и небольшой кэш для просмотра. */
final class PhotoStore {
    private PhotoStore() { }

    /** Больше точек в память не берём даже для 4K. */
    private static final long MAX_PIXELS = 24_000_000L;
    private static final int PREVIEW_SIDE = 2048;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        d.mkdirs();
        return d;
    }

    static File file(Uri u) { return new File(u.getPath()); }

    static boolean isImage(Context c, Uri u, String name) {
        String t = null;
        try { t = c.getContentResolver().getType(u); } catch (Throwable ignored) { }
        if (t != null && !t.equals("application/octet-stream")) return t.startsWith("image/");
        return name != null && name.toLowerCase(Locale.ROOT).matches(".*\\.(jpe?g|png|webp|hei[cf])");
    }

    /** Копирует выбранное фото в приложение: доступ к исходному файлу система может закрыть. */
    static Clip add(Context c, Uri u, String name, Cancel cancel) throws Exception {
        File f = new File(dir(c), java.util.UUID.randomUUID() + ".img");
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(f)) {
                if (in == null) throw new IOException("нет доступа к файлу");
                GallerySaver.copy(in, out, 0, cancel, null);
            }
            return open(Uri.fromFile(f), name);
        } catch (Throwable t) {
            f.delete();
            throw t;
        }
    }

    /** Часть из файла, который уже лежит в приложении. */
    static Clip open(Uri file, String name) throws Exception {
        int[] size = new int[2];
        Bitmap th = decode(file(file), 200, size);
        Clip c = PhotoMotion.part(file, name, size[0], size[1]);
        c.thumb = th;
        return c;
    }

    /** Самая длинная сторона фото, которое лежит поверх видео. */
    static final int LAYER_SIDE = 2048;

    /** Копия фото для слоя: ровная, не больше нужного, прозрачные места остаются прозрачными. Не с главного потока. */
    static File layer(Context c, Uri u) throws Exception {
        File raw = new File(dir(c), java.util.UUID.randomUUID() + ".img"), f = null;
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(raw)) {
                if (in == null) throw new IOException("нет доступа к файлу");
                GallerySaver.copy(in, out, 0, new Cancel(), null);
            }
            Bitmap b = decode(raw, LAYER_SIDE, new int[2], true);
            f = new File(dir(c), java.util.UUID.randomUUID() + (b.hasAlpha() ? ".png" : ".jpg"));
            try (OutputStream out = new FileOutputStream(f)) {
                if (!b.compress(b.hasAlpha() ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 95, out)) throw new IOException("не удалось сохранить фото");
            }
            b.recycle();
            return f;
        } catch (Throwable t) {
            if (f != null) f.delete();
            throw t;
        } finally {
            raw.delete();
        }
    }

    /** Сохраняет снятый стоп-кадр. */
    static File saveStill(Context c, Bitmap b) throws IOException {
        File f = new File(dir(c), java.util.UUID.randomUUID() + ".jpg");
        try (OutputStream out = new FileOutputStream(f)) {
            if (b.compress(Bitmap.CompressFormat.JPEG, 95, out)) return f;
        } catch (IOException e) {
            f.delete();
            throw e;
        }
        f.delete();
        throw new IOException("не удалось сохранить кадр");
    }

    // ---------------------------------------------------------------- чтение
    /** Ровная картинка (поворот EXIF учтён) не больше side по длинной стороне; size — полный размер фото. */
    static Bitmap decode(File f, int side, int[] size) throws Exception { return decode(f, side, size, false); }

    private static Bitmap decode(File f, int side, int[] size, boolean clear) throws Exception {
        for (int s = Math.max(16, side); ; s /= 2) {
            try {
                if (Build.VERSION.SDK_INT >= 28) try {
                    return clear ? decodeNew(f, s, size) : opaque(decodeNew(f, s, size));
                } catch (IOException | RuntimeException e) {   // на Android 9 новый способ открывает не всё, что открывает старый
                    PerfMon.event("Фото читаю по-старому: " + e);
                }
                return clear ? decodeOld(f, s, size) : opaque(decodeOld(f, s, size));
            } catch (OutOfMemoryError e) {
                if (s < 512) throw new IOException("не хватает памяти для фото");
            } catch (IOException e) {
                throw new IOException(why(f), e);
            }
        }
    }

    /** Для экспорта: достаточно точек для кадра W×H, но не больше, чем принимает видеочип. */
    static Bitmap decodeFor(Clip c, int W, int H, int maxTexture) throws Exception {
        double k = Math.min(1, Math.sqrt(MAX_PIXELS / Math.max(1.0, c.dispW() * (double) c.dispH())));
        int side = (int) Math.min(PhotoMotion.decodeSide(c, W, H), Math.max(c.dispW(), c.dispH()) * k);
        return decode(file(c.uri), Math.min(side, maxTexture), new int[2]);
    }

    private static String why(File f) {
        byte[] h = new byte[12];
        try (InputStream in = new java.io.FileInputStream(f)) { in.read(h); } catch (Throwable ignored) { }
        String brand = new String(h, 4, 8, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (brand.matches("ftyp(hei[cxms]|hev[cxm]|mif1|msf1)"))
            return Build.VERSION.SDK_INT < 28 ? "Фото HEIC открываются на Android 9 и новее. Сохраните это фото как JPEG."
                    : "Телефон не смог открыть фото HEIC. Сохраните его как JPEG.";
        return "Это не фото или файл повреждён. Подходят JPEG, PNG, WebP и HEIC.";
    }

    @TargetApi(28)
    private static Bitmap decodeNew(File f, final int side, final int[] size) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, src) -> {   // поворот EXIF применяет сам
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            size[0] = w;
            size[1] = h;
            float k = Math.min(1f, side / (float) Math.max(w, h));
            if (k < 1f) d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));   // видео кодируется в обычных цветах
        });
    }

    private static Bitmap decodeOld(File f, int side, int[] size) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException("bounds");
        int turn = 1;
        try {
            turn = new android.media.ExifInterface(f.getPath()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
        } catch (Throwable ignored) { }   // у PNG и WebP метки нет
        boolean sw = ExifTurn.swaps(turn);
        size[0] = sw ? o.outHeight : o.outWidth;
        size[1] = sw ? o.outWidth : o.outHeight;
        int big = Math.max(o.outWidth, o.outHeight);
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (big / (o.inSampleSize * 2) >= side) o.inSampleSize *= 2;
        if (Build.VERSION.SDK_INT >= 26) o.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB);
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) throw new IOException("decode");
        int w = b.getWidth(), h = b.getHeight();
        float[] m = ExifTurn.matrix(turn, w, h);
        Matrix mx = new Matrix();
        mx.setValues(new float[]{m[0], m[1], m[2], m[3], m[4], m[5], 0, 0, 1});
        float k = Math.min(1f, side / (float) Math.max(w, h));
        mx.postScale(k, k);
        if (mx.isIdentity()) return b;
        Bitmap r = Bitmap.createBitmap(b, 0, 0, w, h, mx, true);
        if (r != b) b.recycle();
        return r;
    }

    /** Прозрачные места — чёрные, как в готовом видео. */
    private static Bitmap opaque(Bitmap b) {
        if (!b.hasAlpha() && b.getConfig() == Bitmap.Config.ARGB_8888) return b;
        Bitmap r = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(r);
        cv.drawColor(0xFF000000);
        cv.drawBitmap(b, 0, 0, new Paint());
        r.setHasAlpha(false);
        b.recycle();
        return r;
    }

    // ---------------------------------------------------------------- кэш для просмотра
    private static final BudgetCache<String, Bitmap> CACHE = new BudgetCache<>(8,
            Math.max(24L << 20, Math.min(96L << 20, Runtime.getRuntime().maxMemory() / 6)), Bitmap::getAllocationByteCount);
    private static final Set<String> BUSY = Collections.synchronizedSet(new HashSet<>());
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "photos");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Картинка готова: пора перерисовать кадр. Вызывается на главном потоке. */
    static volatile Runnable onReady;

    /** Картинка для просмотра или null, если она ещё читается. Не ждёт. Вытесненные картинки уберёт сборщик: их могут рисовать. */
    static Bitmap preview(final Clip c) {
        final String k = String.valueOf(c.uri);
        Bitmap b = CACHE.get(k);
        if (b != null || !BUSY.add(k)) return b;
        final Uri u = c.uri;
        POOL.submit(() -> {
            try {
                CACHE.put(k, decode(file(u), PREVIEW_SIDE, new int[2]));
                BUSY.remove(k);
                MAIN.post(() -> { Runnable r = onReady; if (r != null) r.run(); });
            } catch (Throwable t) {   // остаётся в BUSY: не пытаемся читать испорченный файл на каждом кадре
                PerfMon.event("Фото не прочиталось: " + t.getMessage());
            }
        });
        return null;
    }

    static void trim() { CACHE.trimToFraction(0f); }

    // ---------------------------------------------------------------- уборка
    /** Удаляет файлы, которых нет ни в черновиках, ни в открытом проекте, ни в шагах отмены. Не с главного потока. */
    static void cleanup(Context c, Set<String> live) {
        File[] fs = dir(c).listFiles();
        if (fs == null || fs.length == 0) return;
        long old = System.currentTimeMillis() - 3600_000L;   // только что добавленное ещё не попало в черновик
        List<String> names = new ArrayList<>();
        for (File f : fs) if (f.lastModified() < old) names.add(f.getName());
        if (names.isEmpty()) return;
        for (String n : PhotoFiles.unused(names, Drafts.texts(c), live)) new File(dir(c), n).delete();
    }
}
