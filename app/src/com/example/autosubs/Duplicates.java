package com.example.autosubs;

/** Копии выбранных элементов. Время считается как в версии для iPhone. Чистая логика — проверяется тестом. */
final class Duplicates {
    private Duplicates() { }

    /** Копия у самого конца ролика всё равно видна: от конца оставляем столько. */
    static final long TAIL_US = 200_000L;
    static final float SHIFT = 0.05f;

    private static long after(long end, long total) { return Math.min(end, Math.max(0, total - TAIL_US)); }

    /** Дорожка сразу после оригинала (у повторяемой — после первого прохода), без повтора. */
    static AudioItem track(AudioItem a, long total) {
        AudioItem n = a.copy();
        n.id = AudioItem.nextId();
        n.loop = false;
        n.startUs = after(a.startUs + a.durUs, total);
        return n;
    }

    /** Наложение после оригинала, не длиннее остатка ролика. */
    static AudioItem window(AudioItem a, long total) {
        AudioItem n = track(a, total);
        long d = Math.max(TAIL_US, Math.min(a.durUs, total - n.startUs));
        if (d != a.durUs) {
            n.durUs = d;
            n.pcm = null;   // отрезок звука другой
        }
        return n;
    }

    /** Окошко для копии наложения: тот же вид, форма и движение. */
    static Sticker windowSticker(Sticker s, AudioItem copy) {
        Sticker n = own(s);
        n.key = "o:" + copy.id + s.key.substring(s.key.lastIndexOf(':'));
        n.startUs = copy.startUs;
        n.endUs = copy.startUs + copy.durUs;
        return n;
    }

    /** Стикер на то же время, чуть ниже и правее, чтобы копия была видна (движение сдвигается вместе с ним). */
    static Sticker sticker(Sticker s) {
        Sticker n = own(s);
        n.cx = Math.min(0.95f, s.cx + SHIFT);
        n.cy = Math.min(0.95f, s.cy + SHIFT);
        float dx = n.cx - s.cx, dy = n.cy - s.cy;
        for (Sticker.Key k : n.keys) { k.cx += dx; k.cy += dy; }
        return n;
    }

    private static Sticker own(Sticker s) {
        Sticker n = s.copy();
        n.id = new Sticker().id;
        return n;
    }
}
