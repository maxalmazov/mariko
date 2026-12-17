package com.example.autosubs;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * LRU-кэш с двумя пределами: числом записей и суммарным объёмом в байтах.
 * Чистая Java без Android, чтобы проверять на компьютере. Потокобезопасный (все методы synchronized).
 * Вытесненные значения возвращаются вызывающему, кэш их сам не освобождает: картинка может ещё рисоваться.
 */
final class BudgetCache<K, V> {
    interface Sizer<V> { long bytes(V v); }

    private final LinkedHashMap<K, V> map = new LinkedHashMap<>(16, 0.75f, true);
    private final Sizer<V> sizer;
    private final int maxEntries;
    private long maxBytes;
    private long bytes;

    BudgetCache(int maxEntries, long maxBytes, Sizer<V> sizer) {
        this.maxEntries = Math.max(1, maxEntries);
        this.maxBytes = Math.max(1, maxBytes);
        this.sizer = sizer;
    }

    synchronized V get(K k) { return map.get(k); }

    synchronized boolean contains(K k) { return map.containsKey(k); }

    /** Кладёт значение и возвращает то, что пришлось вытеснить (кроме только что положенного). */
    synchronized List<V> put(K k, V v) {
        V old = map.remove(k);
        if (old != null) bytes -= sizer.bytes(old);
        map.put(k, v);
        bytes += sizer.bytes(v);
        List<V> out = new ArrayList<>();
        if (old != null && old != v) out.add(old);
        trimTo(maxBytes, maxEntries, k, out);
        return out;
    }

    synchronized V remove(K k) {
        V v = map.remove(k);
        if (v != null) bytes -= sizer.bytes(v);
        return v;
    }

    /** Ужать до доли бюджета (0 — очистить всё). */
    synchronized List<V> trimToFraction(float f) {
        List<V> out = new ArrayList<>();
        trimTo((long) (maxBytes * Math.max(0f, f)), f <= 0 ? 0 : maxEntries, null, out);
        return out;
    }

    private void trimTo(long limitBytes, int limitEntries, K keep, List<V> out) {
        Iterator<Map.Entry<K, V>> it = map.entrySet().iterator();
        while ((bytes > limitBytes || map.size() > limitEntries) && it.hasNext()) {
            Map.Entry<K, V> e = it.next();
            if (keep != null && e.getKey().equals(keep) && map.size() == 1) break;
            if (keep != null && e.getKey().equals(keep)) continue;
            bytes -= sizer.bytes(e.getValue());
            out.add(e.getValue());
            it.remove();
        }
    }

    synchronized long bytes() { return bytes; }

    synchronized int size() { return map.size(); }

    synchronized long maxBytes() { return maxBytes; }
}
