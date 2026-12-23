package com.example.autosubs;

import java.util.ArrayList;

/** Стикер поверх видео: эмодзи или своя картинка. Положение — доли кадра, время — на общем таймлайне. Может двигаться по ключевым кадрам. */
public class Sticker {
    private static int counter = 0;
    public int id = ++counter;
    public String key;             // "e:🎄" — эмодзи, "f:/путь" — файл
    public long startUs, endUs;
    public float cx = 0.5f, cy = 0.4f;   // центр, доли кадра
    public float scale = 0.25f;          // ширина стикера, доля ширины кадра
    public float rot = 0f;               // градусы
    public float alpha = 1f;             // прозрачность 0..1
    public int anim = 0;                 // см. StickerStore.anim
    /** Надпись: как появляется и исчезает (см. TitleAnimation) и за сколько. У старых надписей — никак. */
    public int appear = TitleAnimation.NONE;
    public long appearUs = TitleAnimation.DEFAULT_US;

    /** Ключевой кадр: состояние стикера в момент t (от начала стикера). Между кадрами значения плавно меняются. */
    public static final class Key {
        public long t;
        public float cx, cy, scale, rot, alpha;

        public Key copy() {
            Key k = new Key();
            k.t = t; k.cx = cx; k.cy = cy; k.scale = scale; k.rot = rot; k.alpha = alpha;
            return k;
        }
    }

    public final ArrayList<Key> keys = new ArrayList<>();

    public Sticker copy() {
        Sticker s = new Sticker();
        s.id = id; s.key = key; s.startUs = startUs; s.endUs = endUs;
        s.cx = cx; s.cy = cy; s.scale = scale; s.rot = rot; s.alpha = alpha; s.anim = anim; s.appear = appear; s.appearUs = appearUs;
        for (Key k : keys) s.keys.add(k.copy());
        return s;
    }

    /** Все изменяемые пользователем поля равны. */
    boolean same(Sticker o) {
        if (!key.equals(o.key) || startUs != o.startUs || endUs != o.endUs || cx != o.cx || cy != o.cy || scale != o.scale
                || rot != o.rot || alpha != o.alpha || anim != o.anim || appear != o.appear || appearUs != o.appearUs || keys.size() != o.keys.size()) return false;
        for (int i = 0; i < keys.size(); i++) {
            Key a = keys.get(i), b = o.keys.get(i);
            if (a.t != b.t || a.cx != b.cx || a.cy != b.cy || a.scale != b.scale || a.rot != b.rot || a.alpha != b.alpha) return false;
        }
        return true;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    /** Значения в момент tl (от начала стикера): {cx, cy, scale, rot, alpha}. Без ключей — обычные поля. */
    public void eval(long tl, float[] o) {
        if (keys.isEmpty()) {
            o[0] = cx; o[1] = cy; o[2] = scale; o[3] = rot; o[4] = alpha;
            return;
        }
        Key a = keys.get(0), b = keys.get(keys.size() - 1);
        if (tl <= a.t) { put(a, o); return; }
        if (tl >= b.t) { put(b, o); return; }
        for (int i = 0; i + 1 < keys.size(); i++) {
            Key p = keys.get(i), q = keys.get(i + 1);
            if (tl >= p.t && tl <= q.t) {
                float f = smooth((tl - p.t) / (float) Math.max(1, q.t - p.t));
                o[0] = p.cx + (q.cx - p.cx) * f;
                o[1] = p.cy + (q.cy - p.cy) * f;
                o[2] = p.scale + (q.scale - p.scale) * f;
                o[3] = p.rot + (q.rot - p.rot) * f;
                o[4] = p.alpha + (q.alpha - p.alpha) * f;
                return;
            }
        }
        put(b, o);
    }

    private static void put(Key k, float[] o) {
        o[0] = k.cx; o[1] = k.cy; o[2] = k.scale; o[3] = k.rot; o[4] = k.alpha;
    }

    /** Поля стикера становятся такими, как показано в момент tl (нужно для жестов на экране). */
    public void applyEval(long tl) {
        if (keys.isEmpty()) return;
        float[] o = new float[5];
        eval(tl, o);
        cx = o[0]; cy = o[1]; scale = o[2]; rot = o[3]; alpha = o[4];
    }

    /** Записывает ключевой кадр в момент tl с текущими полями; рядом лежащий (меньше 0,1 с) обновляется. */
    public void setKey(long tl) {
        tl = Math.max(0, Math.min(Math.max(0, endUs - startUs), tl));
        Key k = null;
        for (Key e : keys) if (Math.abs(e.t - tl) < 100000L) { k = e; break; }
        if (k == null) {
            k = new Key();
            k.t = tl;
            keys.add(k);
            keys.sort((x, y) -> Long.compare(x.t, y.t));
        }
        k.cx = cx; k.cy = cy; k.scale = scale; k.rot = rot; k.alpha = alpha;
    }

    public boolean hasKeyNear(long tl) {
        for (Key e : keys) if (Math.abs(e.t - tl) < 100000L) return true;
        return false;
    }

    public void removeKeyNear(long tl) {
        for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t - tl) < 100000L) { keys.remove(i); return; }
    }
}
