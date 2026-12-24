package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Точки приближения одной части: найти, поставить, подвинуть, убрать. Чистая логика — проверяется тестом. */
final class ZoomPoints {
    private ZoomPoints() { }

    /** Новая точка ближе этого к другой меняет её; время таймлайна. */
    static final long NEAR_US = 100_000;

    /** Точка внутри части: номер в zoomKeys и время от начала части. */
    static final class Shown {
        final int index;
        final long local;
        final ZoomKey key;

        Shown(int index, long local, ZoomKey key) {
            this.index = index;
            this.local = local;
            this.key = key;
        }
    }

    /** Приближение есть: хоть одна точка ближе обычного. У фото своё движение. */
    static boolean on(Clip c) {
        if (!c.photo) for (ZoomKey k : c.zoomKeys) if (k.zoom > 1) return true;
        return false;
    }

    static ZoomWindow at(Clip c, long local) { return c.photo ? ZoomWindow.ALL : ZoomWindow.at(c.zoomKeys, c.map().sourceAt(local)); }

    static List<Shown> shown(Clip c) {
        List<Shown> l = new ArrayList<>();
        long from = c.srcStartUs - 1000, to = c.srcStartUs + c.srcSpanUs() + 1000;
        for (int i = 0; i < c.zoomKeys.length; i++) {
            long us = c.zoomKeys[i].us;
            if (us >= from && us <= to) l.add(new Shown(i, Math.max(0, Math.min(c.durationUs, c.map().local(us))), c.zoomKeys[i]));
        }
        return l;
    }

    /** Ближайшая видимая точка не дальше NEAR_US или null. */
    static Shown near(Clip c, long local) {
        Shown r = null;
        for (Shown s : shown(c)) if (Math.abs(s.local - local) <= NEAR_US && (r == null || Math.abs(s.local - local) < Math.abs(r.local - local))) r = s;
        return r;
    }

    private static void put(Clip c, int i, ZoomKey k) {
        ZoomKey[] a = c.zoomKeys.clone();
        a[i] = k;
        c.zoomKeys = a;
    }

    /** Ставит приближение у линии. Точка, которая уже здесь, сохраняет время и движение, но становится точкой пользователя. */
    static void set(Clip c, ZoomWindow w, long local) {
        Shown s = near(c, local);
        if (s != null) {
            if (!s.key.window().matches(w)) put(c, s.index, new ZoomKey(s.key.us, w.zoom(), w.cx(), w.cy(), s.key.travelUs, false));
            return;
        }
        if (c.zoomKeys.length == 0 && w.matches(ZoomWindow.ALL)) return;   // приближать нечего
        ZoomKey[] a = Arrays.copyOf(c.zoomKeys, c.zoomKeys.length + 1);
        a[a.length - 1] = new ZoomKey(c.map().source(local), w.zoom(), w.cx(), w.cy(), ZoomKey.WHOLE_WAY, false);
        Arrays.sort(a, (p, q) -> Long.compare(p.us, q.us));
        c.zoomKeys = a;
    }

    /** Убирает точку. Не осталось видимых — уходят и спрятанные, иначе они приближали бы дальше, а убрать их было бы нечем. */
    static void remove(Clip c, int i) {
        if (i < 0 || i >= c.zoomKeys.length) return;
        List<ZoomKey> l = new ArrayList<>(Arrays.asList(c.zoomKeys));
        l.remove(i);
        c.zoomKeys = l.toArray(ZoomKey.NONE);
        if (shown(c).isEmpty()) c.zoomKeys = ZoomKey.NONE;
    }

    /** Двигает точку, не дальше соседних и краёв части. */
    static void move(Clip c, int i, long local) {
        List<Shown> l = shown(c);
        int n = -1;
        for (int k = 0; k < l.size(); k++) if (l.get(k).index == i) n = k;
        if (n < 0) return;
        long lo = n > 0 ? l.get(n - 1).local + NEAR_US : 0, hi = n + 1 < l.size() ? l.get(n + 1).local - NEAR_US : c.durationUs;
        if (lo > hi) return;
        ZoomKey k = c.zoomKeys[i];
        long us = c.map().source(Math.max(lo, Math.min(hi, local)));
        if (us != k.us) put(c, i, new ZoomKey(us, k.zoom, k.cx, k.cy, k.travelUs, false));
    }

    /** Картинка меняется сразу, без движения от прошлой точки. */
    static void instant(Clip c, int i, boolean on) {
        ZoomKey k = c.zoomKeys[i];
        if ((k.travelUs == 0) != on) put(c, i, new ZoomKey(k.us, k.zoom, k.cx, k.cy, on ? 0 : ZoomKey.WHOLE_WAY, false));
    }
}
