package com.example.autosubs;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Предел для папки с посчитанным (волны и доли музыки): давнее и лишнее удаляется, нужное открытому проекту — никогда. */
final class DiskTrim {
    private DiskTrim() { }

    /** Час звука занимает примерно 360 КБ, значит, здесь помещается около 50 часов. */
    static final long MAX_BYTES = 20L << 20;
    static final long MAX_AGE_MS = 90L * 24 * 3600 * 1000;
    /** Недописанный файл моложе этого ещё может дописываться. */
    static final long TMP_MS = 24L * 3600 * 1000;

    static final class Item {
        final String name;
        final long bytes, used;

        Item(String name, long bytes, long used) {
            this.name = name;
            this.bytes = bytes;
            this.used = used;
        }
    }

    /** Что удалить. keep — имена файлов открытого проекта; они тоже занимают место, но остаются, даже если его не хватает. */
    static List<String> victims(List<Item> all, Set<String> keep, long now, long maxBytes) {
        List<Item> l = new ArrayList<>(all);
        l.sort((a, b) -> Long.compare(b.used, a.used));   // сначала недавние
        List<String> out = new ArrayList<>();
        long sum = 0;
        for (Item i : l) if (keep.contains(i.name)) sum += i.bytes;
        for (Item i : l) {
            if (keep.contains(i.name)) continue;
            boolean old = i.name.endsWith(".tmp") ? now - i.used > TMP_MS
                    : i.name.startsWith("beats_") || now - i.used > MAX_AGE_MS;   // beats_ — прежний способ, больше не читается
            if (old || sum + i.bytes > maxBytes) out.add(i.name);
            else sum += i.bytes;
        }
        return out;
    }

    static void run(File dir, Set<String> keep) {
        File[] f = dir.listFiles();
        if (f == null) return;
        List<Item> l = new ArrayList<>();
        for (File x : f) if (x.isFile()) l.add(new Item(x.getName(), x.length(), x.lastModified()));
        for (String n : victims(l, keep, System.currentTimeMillis(), MAX_BYTES)) new File(dir, n).delete();
    }
}
