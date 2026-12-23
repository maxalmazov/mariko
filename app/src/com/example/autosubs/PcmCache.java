package com.example.autosubs;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Готовые звуковые файлы на диске. Имя: ключ_отМс_доМс.pcm — какой звук и какой отрезок исходного файла внутри.
 * Чистая Java — проверяется тестом.
 */
final class PcmCache {
    final File dir;
    private final long budget;

    PcmCache(File dir, long budget) {
        this.dir = dir;
        this.budget = budget;
        dir.mkdirs();
    }

    /** Короткое имя для длинного ключа. */
    static String hash(String key) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 10; i++) b.append(Character.forDigit((h[i] >> 4) & 15, 16)).append(Character.forDigit(h[i] & 15, 16));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    File file(String key, long fromMs, long toMs) { return new File(dir, hash(key) + "_" + fromMs + "_" + toMs + ".pcm"); }

    static long fromMs(File f) { return Long.parseLong(f.getName().split("_")[1]); }

    /** Файл с этим звуком, в котором есть весь отрезок. Из нескольких — самый большой: уровень в нём измерен по большему куску. */
    File find(String key, long fromMs, long toMs) {
        final String h = hash(key) + "_";
        File best = null;
        long len = -1;
        File[] fs = dir.listFiles((d, n) -> n.startsWith(h) && n.endsWith(".pcm"));
        if (fs != null) for (File f : fs) {
            String[] p = f.getName().substring(0, f.getName().length() - 4).split("_");
            long a = Long.parseLong(p[1]), b = Long.parseLong(p[2]);
            if (a > fromMs || b < toMs || b - a <= len) continue;
            best = f;
            len = b - a;
        }
        if (best != null) best.setLastModified(System.currentTimeMillis());
        return best;
    }

    /** Куда писать: имя появится только у законченного файла. */
    File temp() {
        return new File(dir, "t" + System.nanoTime() + ".part");
    }

    File done(File temp, File name) throws java.io.IOException {
        if (!temp.renameTo(name)) {
            temp.delete();
            throw new java.io.IOException("не удалось сохранить звук");
        }
        return name;
    }

    /**
     * Удаляет давно не нужное, пока всё не уложится в предел. Нужное сейчас (keep) не трогает.
     * Уже открытый файл после удаления дочитывается до конца, поэтому идущий экспорт не страдает.
     */
    void trim(Collection<File> keep, long extra) {
        dir.mkdirs();   // папку могли удалить очисткой кэша
        File[] fs = dir.listFiles();
        if (fs == null) return;
        long total = extra, now = System.currentTimeMillis();
        List<File> old = new ArrayList<>();
        for (File f : fs) {
            if (f.getName().endsWith(".part")) {
                if (now - f.lastModified() > 3600_000L) f.delete();   // остаток прерванной работы
                else total += f.length();
                continue;
            }
            total += f.length();
            if (!keep.contains(f)) old.add(f);
        }
        old.sort((x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        for (File f : old) {
            if (total <= budget) return;
            long n = f.length();
            if (f.delete()) total -= n;
        }
    }
}
