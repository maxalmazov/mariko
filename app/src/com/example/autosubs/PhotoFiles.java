package com.example.autosubs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Какие файлы фото больше никому не нужны. Чистая логика — проверяется тестом. */
final class PhotoFiles {
    private PhotoFiles() { }

    /**
     * @param drafts тексты всех черновиков; null внутри — черновик не прочитался, тогда не удаляем ничего
     * @param live   файлы открытого проекта и шагов отмены
     */
    static List<String> unused(Collection<String> files, Collection<String> drafts, Collection<String> live) {
        List<String> out = new ArrayList<>();
        for (String d : drafts) if (d == null) return out;
        for (String f : files) {
            if (live.contains(f)) continue;
            boolean used = false;
            for (String d : drafts) if (d.contains(f)) { used = true; break; }
            if (!used) out.add(f);
        }
        return out;
    }
}
