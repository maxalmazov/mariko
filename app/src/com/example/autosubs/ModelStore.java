package com.example.autosubs;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;

/** Точная модель распознавания GigaAM: докачка из интернета (по желанию) или импорт файлов. Лежит в памяти приложения. */
public final class ModelStore {
    private ModelStore() {}

    public static final String[] FILES = {"model.int8.onnx", "tokens.txt", "silero_vad.onnx"};
    public static final String[] TITLES = {"Модель GigaAM", "Словарь", "Детектор речи"};
    private static final long[] MIN_SIZE = {100_000_000L, 100L, 100_000L};
    private static final long[] EST_SIZE = {225_000_000L, 2_000L, 650_000L};

    public static final String DEFAULT_BASE =
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-ctc-giga-am-v3-russian-2025-12-16/resolve/main/";
    private static final String VAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("speech", Context.MODE_PRIVATE);
    }

    public static File dir(Context c) {
        return new File(c.getFilesDir(), "models/gigaam");
    }

    public static File file(Context c, int i) {
        return new File(dir(c), FILES[i]);
    }

    private static boolean valid(File f, int i) {
        return f.isFile() && f.length() >= MIN_SIZE[i];
    }

    public static boolean installed(Context c) {
        for (int i = 0; i < FILES.length; i++) if (!valid(file(c, i), i)) return false;
        return true;
    }

    public static long installedBytes(Context c) {
        long n = 0;
        for (int i = 0; i < FILES.length; i++) n += file(c, i).length();
        return n;
    }

    public static String base(Context c) {
        String b = prefs(c).getString("giga_base", DEFAULT_BASE);
        if (!b.endsWith("/")) b += "/";
        return b;
    }

    public static void setBase(Context c, String b) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (b == null || b.trim().isEmpty()) e.remove("giga_base");
        else e.putString("giga_base", b.trim());
        e.apply();
    }

    private static String urlFor(Context c, int i) {
        return i == 2 ? VAD_URL : base(c) + FILES[i];
    }

    public static void delete(Context c) {
        GigaEngine.release();
        SpeechEngine.deleteRec(dir(c));
    }

    /** Скачивает недостающие файлы с докачкой при обрыве. Нужен интернет только на это время. */
    /** Скачивание одно на всё приложение: два одновременных писали бы в один и тот же .part. */
    private static final java.util.concurrent.locks.ReentrantLock DL = new java.util.concurrent.locks.ReentrantLock();

    // Что делать с ответом сервера на запрос продолжения (чистая логика, проверяется тестом).
    static final int RESUME = 1, RESTART = 2, COMPLETE = 3, FAIL = 4;

    /**
     * have — сколько байт уже лежит в .part; contentRange — заголовок Content-Range или null.
     * 206 принимаем, только если сервер продолжает ровно с нашего байта; 416 считаем «уже всё скачано»,
     * только если сервер подтверждает, что полный размер равен тому, что у нас есть.
     */
    static int decide(int code, long have, String contentRange) {
        if (code == 200) return RESTART;                      // сервер не умеет продолжать: начинаем заново
        if (code == 206) {
            if (have <= 0) return RESTART;
            long start = rangeStart(contentRange);
            return start == have ? RESUME : RESTART;          // кусок не с того места — не склеиваем
        }
        if (code == 416) {
            long total = rangeTotal(contentRange);
            if (have > 0 && total > 0 && total == have) return COMPLETE;
            return RESTART;                                   // .part длиннее файла или испорчен
        }
        return FAIL;
    }

    /** «bytes 100-199/1000» → 100; иначе -1. */
    static long rangeStart(String cr) {
        try {
            if (cr == null) return -1;
            String s = cr.trim();
            if (!s.startsWith("bytes ")) return -1;
            s = s.substring(6);
            if (s.startsWith("*")) return -1;
            return Long.parseLong(s.substring(0, s.indexOf('-')).trim());
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Полный размер из Content-Range: «bytes 100-199/1000» → 1000; звёздочка вместо размера или ошибка → -1. */
    static long rangeTotal(String cr) {
        try {
            if (cr == null) return -1;
            String t = cr.substring(cr.lastIndexOf('/') + 1).trim();
            return "*".equals(t) ? -1 : Long.parseLong(t);
        } catch (Throwable t) {
            return -1;
        }
    }

    public static void download(Context c, Cancel cancel, SpeechEngine.ProgressCb cb) throws Exception {
        if (!DL.tryLock()) throw new IOException("Модель уже скачивается");
        try {
            downloadLocked(c, cancel, cb);
        } finally {
            DL.unlock();
        }
    }

    private static void downloadLocked(Context c, Cancel cancel, SpeechEngine.ProgressCb cb) throws Exception {
        File d = dir(c);
        d.mkdirs();
        long totalEst = 0;
        for (long e : EST_SIZE) totalEst += e;
        long base = 0;
        for (int i = 0; i < FILES.length; i++) {
            File f = file(c, i);
            if (valid(f, i)) {
                base += f.length();
                continue;
            }
            fetch(urlFor(c, i), f, i, base, totalEst, cancel, cb);
            if (!valid(f, i)) {
                f.delete();
                throw new IOException(TITLES[i] + ": файл неполный или не тот. Проверьте адрес в настройках.");
            }
            base += f.length();
        }
        cb.update("Готово", 1f);
    }

    private static void fetch(String url, File dst, int idx, long base, long totalEst, Cancel cancel, SpeechEngine.ProgressCb cb) throws Exception {
        File part = new File(dst.getParentFile(), dst.getName() + ".part");
        IOException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            cancel.check();
            HttpURLConnection con = null;
            try {
                long have = part.exists() ? part.length() : 0;
                con = (HttpURLConnection) new URL(url).openConnection();
                con.setConnectTimeout(20000);
                con.setReadTimeout(30000);
                con.setInstanceFollowRedirects(true);
                con.setRequestProperty("User-Agent", "Mariko/2.8");
                if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                int code = con.getResponseCode();
                int act = decide(code, have, con.getHeaderField("Content-Range"));
                if (act == FAIL) throw new IOException("Сервер ответил " + code);
                if (act == COMPLETE) {   // сервер подтвердил: у нас уже весь файл
                    if (!part.renameTo(dst)) throw new IOException("Не удалось сохранить файл");
                    return;
                }
                if (code == 416) {       // .part не совпадает с файлом на сервере: начнём заново
                    part.delete();
                    throw new IOException("Докачка не совпала с файлом на сервере, начинаю заново");
                }
                boolean resume = act == RESUME;
                if (!resume) have = 0;
                long len = con.getContentLengthLong();
                long fileTotal = len > 0 ? have + len : EST_SIZE[idx];
                long scaledTotal = totalEst - EST_SIZE[idx] + fileTotal;
                long lastUi = 0;
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(part, resume)) {
                    byte[] buf = new byte[1 << 16];
                    long got = have;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        cancel.check();
                        out.write(buf, 0, n);
                        got += n;
                        long now = System.currentTimeMillis();
                        if (now - lastUi > 250) {
                            lastUi = now;
                            float fr = Math.min(1f, (base + got) / (float) scaledTotal);
                            cb.update(String.format(Locale.ROOT, "Скачиваю «%s»: %d из %d МБ", TITLES[idx].toLowerCase(Locale.ROOT), (base + got) / 1000000, scaledTotal / 1000000), fr);
                        }
                    }
                }
                if (len > 0 && part.length() < have + len) throw new IOException("Соединение оборвалось");
                if (!part.renameTo(dst)) throw new IOException("Не удалось сохранить файл");
                return;
            } catch (CancellationException e) {
                throw e;
            } catch (IOException e) {
                last = e;
                cb.update("Связь прервалась, пробую продолжить…", -1f);
                try {
                    Thread.sleep(1500L * (attempt + 1));
                } catch (InterruptedException ie) {
                    throw new CancellationException();
                }
            } finally {
                if (con != null) con.disconnect();
            }
        }
        throw last != null ? last : new IOException("Не удалось скачать");
    }

    /** Импорт уже имеющихся файлов (model.int8.onnx, tokens.txt, silero_vad.onnx) — работает и без интернета. */
    public static String importFiles(Context c, List<Uri> uris) throws IOException {
        File d = dir(c);
        d.mkdirs();
        int ok = 0;
        StringBuilder skipped = new StringBuilder();
        for (Uri u : uris) {
            String name = displayName(c, u);
            int idx = -1;
            String low = name == null ? "" : name.toLowerCase(Locale.ROOT);
            if (low.contains("silero") || low.contains("vad")) idx = 2;
            else if (low.contains("token")) idx = 1;
            else if (low.endsWith(".onnx")) idx = 0;
            if (idx < 0) {
                skipped.append(name).append(' ');
                continue;
            }
            File dst = file(c, idx);
            File tmp = new File(d, dst.getName() + ".part");
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (tmp.length() < MIN_SIZE[idx]) {
                tmp.delete();
                skipped.append(name).append(" (слишком мал) ");
                continue;
            }
            dst.delete();
            tmp.renameTo(dst);
            ok++;
        }
        GigaEngine.release();
        String miss = "";
        for (int i = 0; i < FILES.length; i++) if (!valid(file(c, i), i)) miss += (miss.isEmpty() ? "" : ", ") + FILES[i];
        String msg = "Добавлено файлов: " + ok + ".";
        if (!miss.isEmpty()) msg += " Ещё не хватает: " + miss + ".";
        if (skipped.length() > 0) msg += " Пропущено: " + skipped.toString().trim() + ".";
        return msg;
    }

    private static String displayName(Context c, Uri u) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) return q.getString(0);
        } catch (Exception ignored) {
        }
        String p = u.getLastPathSegment();
        return p == null ? "" : p.substring(p.lastIndexOf('/') + 1);
    }
}
