package com.example.autosubs;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Сохранение готового видео в галерею (Android 10+, без разрешений) и копирование в выбранное место. */
final class GallerySaver {
    private GallerySaver() { }

    static final String FOLDER = "Movies/Mariko";

    interface Part { void on(float frac); }

    /** На Android 7–9 запись в галерею требует доступа ко всей памяти, поэтому там остаётся выбор файла. */
    static boolean available() { return available(Build.VERSION.SDK_INT); }

    static boolean available(int sdk) { return sdk >= 29; }

    /** Пока копирование не закончено, видео скрыто (IS_PENDING); при ошибке и отмене запись удаляется. */
    @TargetApi(29)
    static Uri save(Context c, File f, String name, Cancel cancel, Part part) throws Exception {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, FOLDER);
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri u = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (u == null) throw new IOException("Галерея не приняла файл");
        try {
            try (InputStream in = new FileInputStream(f); OutputStream out = r.openOutputStream(u, "w")) {
                copy(in, out, f.length(), cancel, part);
            }
            v.clear();
            v.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (r.update(u, v, null, null) < 1) throw new IOException("Галерея не сохранила файл");
            return u;
        } catch (Throwable t) {
            try { r.delete(u, null, null); } catch (Throwable ignored) { }
            throw t;
        }
    }

    static void copy(InputStream in, OutputStream out, long total, Cancel cancel, Part part) throws Exception {
        if (out == null) throw new IOException("Нет доступа к выбранному месту");
        byte[] b = new byte[1 << 16];
        long done = 0;
        for (int n; (n = in.read(b)) > 0; ) {
            cancel.check();
            out.write(b, 0, n);
            done += n;
            if (part != null) part.on(total > 0 ? Math.min(1f, done / (float) total) : 1f);
        }
        out.flush();
        if (total > 0 && done != total) throw new IOException("Файл скопирован не полностью");
    }
}
