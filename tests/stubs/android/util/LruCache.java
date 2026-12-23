package android.util;

/** Test stand-in without eviction. */
public class LruCache<K, V> {
    private final java.util.Map<K, V> m = new java.util.LinkedHashMap<>();
    public LruCache(int max) { }
    protected int sizeOf(K k, V v) { return 1; }
    public final V get(K k) { return m.get(k); }
    public final V put(K k, V v) { return m.put(k, v); }
    public final V remove(K k) { return m.remove(k); }
    public final java.util.Map<K, V> snapshot() { return new java.util.LinkedHashMap<>(m); }
    public final void evictAll() { m.clear(); }
    public final int size() { return m.size(); }
    public final int maxSize() { return 0; }
    public void trimToSize(int n) { }
}
