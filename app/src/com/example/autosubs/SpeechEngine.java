package com.example.autosubs;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Офлайн-распознавание речи (Vosk). */
public final class SpeechEngine {
    public interface ProgressCb {
        void update(String msg, float frac);
    }

    private static Model model;
    private static String loadedPath;

    private SpeechEngine() {}

    /** Имя движка, который работает сейчас (для подписи в окне прогресса). */
    public static volatile String lastEngine = "";

    /** Выбрана ли в настройках точная модель GigaAM (она же должна быть скачана). */
    public static boolean gigaPreferred(Context c) {
        return prefs(c).getBoolean("giga", true);
    }

    public static boolean gigaEnabled(Context c) {
        return GigaEngine.available(c) && gigaPreferred(c);
    }

    public static void setGiga(Context c, boolean on) {
        prefs(c).edit().putBoolean("giga", on).apply();
        if (!on) GigaEngine.release();
    }

    /** На сколько миллисекунд сдвигать подсветку слов при распознавании GigaAM (плюс — позже). */
    public static int hlShiftMs(Context c) {
        return prefs(c).getInt("hl_shift_ms", 150);
    }

    public static void setHlShiftMs(Context c, int ms) {
        prefs(c).edit().putInt("hl_shift_ms", ms).apply();
    }

    /** Распознаёт PCM-файл (44.1 кГц стерео s16le): сначала GigaAM, если не вышло — Vosk. */
    /** Сколько распознаваний идёт сейчас: модели нельзя выгружать, пока счётчик не ноль. */
    private static int busy;

    /**
     * Нехватка памяти: выгружает модели (Vosk ~50 МБ, GigaAM ~250 МБ нативной памяти), если распознавание
     * сейчас не идёт. При следующем распознавании они загрузятся снова (несколько секунд).
     */
    public static synchronized boolean unloadIfIdle() {
        if (busy > 0) return false;
        if (model != null) {
            try { model.close(); } catch (Throwable ignored) { }
            model = null;
        }
        GigaEngine.release();
        return true;
    }

    public static List<Cue> transcribe(Context c, File pcm, Cancel cancel, int maxChars, ProgressCb cb) throws Exception {
        synchronized (SpeechEngine.class) { busy++; }
        try {
            return transcribeImpl(c, pcm, cancel, maxChars, cb);
        } finally {
            synchronized (SpeechEngine.class) { busy--; }
        }
    }

    private static List<Cue> transcribeImpl(Context c, File pcm, Cancel cancel, int maxChars, ProgressCb cb) throws Exception {
        if (gigaEnabled(c)) {
            lastEngine = "GigaAM";
            try {
                return GigaEngine.recognize(c, pcm, cancel, maxChars, cb);
            } catch (java.util.concurrent.CancellationException e) {
                throw e;
            } catch (Throwable t) {
                GigaEngine.release();
                GigaEngine.lastDiag = "GigaAM упала: " + t.getClass().getSimpleName() + " " + t.getMessage();
                saveDiag(c, GigaEngine.lastDiag);
                cb.update("GigaAM не запустилась, использую быструю модель…", -1f);
            }
        } else if (gigaPreferred(c)) {
            cb.update("Точная модель не скачана, использую быструю…", -1f);
        }
        lastEngine = "Vosk";
        saveDiag(c, "Распознавала быстрая модель Vosk" + (gigaPreferred(c) && !gigaEnabled(c) ? " (точная модель не скачана)" : ""));
        Model m = load(c, cb);
        return recognizePcm(m, pcm, cancel, maxChars, cb);
    }

    public static void saveDiag(Context c, String d) {
        prefs(c).edit().putString("diag", d).putLong("diag_at", System.currentTimeMillis()).apply();
    }

    /** Итоги последнего распознавания; переживают перезапуск приложения. */
    public static String diag(Context c) {
        String d = prefs(c).getString("diag", "");
        if (d.isEmpty()) return "";
        long t = prefs(c).getLong("diag_at", 0);
        return java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(t)) + ": " + d;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("speech", Context.MODE_PRIVATE);
    }

    public static File builtinDir(Context c) {
        return new File(c.getFilesDir(), "models/builtin-ru");
    }

    public static String modelTitle(Context c) {
        return prefs(c).getString("model_name", "Русский (встроенная, small 0.22)");
    }

    public static void useBuiltin(Context c) {
        prefs(c).edit().remove("model_dir").remove("model_name").apply();
    }

    private static File activeDir(Context c) {
        String d = prefs(c).getString("model_dir", null);
        if (d != null && new File(d, "am").isDirectory()) return new File(d);
        return builtinDir(c);
    }

    public static synchronized Model load(Context c, ProgressCb cb) throws IOException {
        File dir = activeDir(c);
        if (dir.equals(builtinDir(c)) && !new File(dir, ".ok").exists()) {
            cb.update("Подготовка модели (только при первом запуске)…", 0f);
            File tmp = new File(c.getFilesDir(), "models/tmp-builtin");
            deleteRec(tmp);
            copyAssetDir(c.getAssets(), "model", tmp);
            deleteRec(dir);
            dir.getParentFile().mkdirs();
            if (!tmp.renameTo(dir)) throw new IOException("Не удалось установить модель");
            new File(dir, ".ok").createNewFile();
        }
        String path = dir.getAbsolutePath();
        if (model != null && path.equals(loadedPath)) return model;
        if (model != null) {
            model.close();
            model = null;
        }
        cb.update("Загрузка модели в память…", 0f);
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        model = new Model(path);
        loadedPath = path;
        return model;
    }

    /** Распознаёт речь клипа. Времена в результате — внутри клипа. */
    public static List<Cue> recognize(Model m, Clip clip, Cancel cancel, ProgressCb cb) throws Exception {
        return recognize(m, clip, cancel, 40, cb);
    }

    public static List<Cue> recognize(Model m, Clip clip, Cancel cancel, int maxChars, ProgressCb cb) throws Exception {
        return recognizePcm(m, clip.pcm, cancel, maxChars, cb);
    }

    /** То же для готового PCM-файла (44.1 кГц стерео s16le), например записи голоса. */
    public static List<Cue> recognizePcm(Model m, File pcmFile, Cancel cancel, int maxChars, ProgressCb cb) throws Exception {
        List<CueBuilder.Word> words = new ArrayList<>();
        if (pcmFile == null || !pcmFile.exists()) return new ArrayList<>();
        long total = pcmFile.length();
        Recognizer rec = new Recognizer(m, 16000f);
        try {
            rec.setWords(true);
            Downsampler ds = new Downsampler(Resampler.OUT_RATE, 16000);
            byte[] buf = new byte[4 * 8192];
            short[] pcm16 = new short[8192];
            long done = 0;
            try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new FileInputStream(pcmFile), 1 << 16))) {
                while (true) {
                    cancel.check();
                    int n = readFull(in, buf);
                    if (n <= 0) break;
                    n -= n % 4;
                    int k = ds.process(buf, n, pcm16);
                    if (k > 0 && rec.acceptWaveForm(pcm16, k)) collect(rec.getResult(), words);
                    done += n;
                    cb.update("Распознаю речь…", total > 0 ? Math.min(1f, done / (float) total) : 0f);
                }
            }
            collect(rec.getFinalResult(), words);
        } finally {
            rec.close();
        }
        return CueBuilder.build(words, maxChars, 4.5, 0.8);
    }

    private static int readFull(DataInputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int r = in.read(b, off, b.length - off);
            if (r < 0) break;
            off += r;
        }
        return off;
    }

    private static void collect(String json, List<CueBuilder.Word> out) {
        try {
            JSONObject o = new JSONObject(json);
            JSONArray a = o.optJSONArray("result");
            if (a == null) return;
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                out.add(new CueBuilder.Word(x.getString("word"), x.getDouble("start"), x.getDouble("end")));
            }
        } catch (Exception ignored) {
        }
    }

    /** Пределы распаковки: модели Vosk бывают до ~2 ГБ, а «zip-бомба» не должна забить память телефона. */
    static final long ZIP_MAX_TOTAL = 3L << 30;
    static final int ZIP_MAX_ENTRIES = 20000;

    /**
     * Распаковка с защитой: пути вне папки (zip-slip, «../», абсолютные) отклоняются,
     * общий объём и число файлов ограничены. Чистая Java — проверяется тестом.
     */
    static int unzipSafely(java.io.InputStream src, File root, ProgressCb cb) throws IOException {
        String canon = root.getCanonicalPath() + File.separator;
        int count = 0;
        long total = 0;
        try (ZipInputStream zin = new ZipInputStream(src)) {
            ZipEntry e;
            byte[] buf = new byte[1 << 16];
            while ((e = zin.getNextEntry()) != null) {
                if (++count > ZIP_MAX_ENTRIES) throw new IOException("В архиве слишком много файлов");
                File f = new File(root, e.getName());
                if (!f.getCanonicalPath().startsWith(canon)) throw new IOException("В архиве недопустимый путь: " + e.getName());
                if (e.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                f.getParentFile().mkdirs();
                try (OutputStream os = new FileOutputStream(f)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        total += n;
                        if (total > ZIP_MAX_TOTAL) throw new IOException("Архив слишком большой после распаковки");
                        os.write(buf, 0, n);
                    }
                }
                if (cb != null && (count % 20) == 0) cb.update("Распаковка модели…", 0f);
            }
        }
        return count;
    }

    /** Импорт своей модели из ZIP (для другого языка). */
    public static String importZip(Context c, Uri zip, ProgressCb cb) throws IOException {
        File root = new File(c.getFilesDir(), "models/user-" + System.currentTimeMillis());
        root.mkdirs();
        String canon = root.getCanonicalPath() + File.separator;
        int count = 0;
        try {
            unzipSafely(c.getContentResolver().openInputStream(zip), root, cb);
        } catch (IOException | RuntimeException ex) {
            deleteRec(root);   // не оставляем полураспакованную модель
            throw ex;
        }
        File modelRoot = findRoot(root, 0);
        if (modelRoot == null) {
            deleteRec(root);
            throw new IOException("В архиве нет модели Vosk (нужна папка am/conf/graph)");
        }
        String name = modelRoot.getName();
        prefs(c).edit().putString("model_dir", modelRoot.getAbsolutePath())
                .putString("model_name", name).apply();
        return name;
    }

    private static File findRoot(File d, int depth) {
        if (new File(d, "am").isDirectory() && new File(d, "conf").isDirectory()) return d;
        if (depth >= 3) return null;
        File[] ch = d.listFiles();
        if (ch == null) return null;
        for (File f : ch) {
            if (f.isDirectory()) {
                File r = findRoot(f, depth + 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void copyAssetDir(AssetManager am, String path, File dst) throws IOException {
        String[] list = am.list(path);
        if (list == null || list.length == 0) {
            dst.getParentFile().mkdirs();
            try (InputStream in = am.open(path); OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        } else {
            dst.mkdirs();
            for (String n : list) copyAssetDir(am, path + "/" + n, new File(dst, n));
        }
    }

    static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] ch = f.listFiles();
        if (ch != null) for (File c : ch) deleteRec(c);
        f.delete();
    }
}
