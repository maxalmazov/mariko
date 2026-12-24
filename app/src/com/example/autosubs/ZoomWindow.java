package com.example.autosubs;

/** Место, которое видно при приближении, в долях картинки: левый и верхний край и размер. За картинку не выходит. Формулы общие с iOS. */
final class ZoomWindow {
    static final ZoomWindow ALL = new ZoomWindow(1, 0.5, 0.5);

    final double x, y, size;

    ZoomWindow(double zoom, double cx, double cy) {
        size = 1 / clamp(zoom);
        x = inside(cx - size / 2, size);
        y = inside(cy - size / 2, size);
    }

    private ZoomWindow(double x, double y, double size, int raw) {
        this.size = size;
        this.x = inside(x, size);
        this.y = inside(y, size);
    }

    private static double clamp(double z) { return Math.max(1, Math.min(ZoomKey.MAX, z)); }

    private static double inside(double v, double size) { return Math.min(Math.max(0, v), 1 - size); }

    double zoom() { return 1 / size; }

    double cx() { return x + size / 2; }

    double cy() { return y + size / 2; }

    /** Для глаза то же самое место. */
    boolean matches(ZoomWindow o) { return Math.abs(x - o.x) < 1e-6 && Math.abs(y - o.y) < 1e-6 && Math.abs(size - o.size) < 1e-6; }

    /** Между двумя местами: движутся края, поэтому и всё промежуточное внутри картинки. */
    ZoomWindow to(ZoomWindow o, double share) { return new ZoomWindow(x + (o.x - x) * share, y + (o.y - y) * share, size + (o.size - size) * share, 0); }

    /** Картинка едет за пальцем; dx, dy — доли видимой картинки. */
    ZoomWindow dragged(double dx, double dy) { return new ZoomWindow(x - dx * size, y - dy * size, size, 0); }

    /** Щипок: то, что под пальцами (ax, ay — доли видимой картинки), под ними и остаётся. Почти вся картинка становится всей. */
    ZoomWindow pinched(double by, double ax, double ay) {
        double z = clamp(zoom() * Math.max(0.01, by));
        if (z < 1.03) z = 1;
        double n = 1 / z;
        return new ZoomWindow(x + ax * (size - n), y + ay * (size - n), n, 0);
    }

    /** Место в момент us файла: до первой точки и после последней держится, между точками плавно. */
    static ZoomWindow at(ZoomKey[] k, double us) {
        if (k.length == 0) return ALL;
        if (us <= k[0].us) return k[0].window();
        if (us >= k[k.length - 1].us) return k[k.length - 1].window();
        int lo = 0, hi = k.length - 1;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (k[m].us <= us) lo = m; else hi = m;
        }
        ZoomKey a = k[lo], b = k[hi];
        double start = b.travelUs < 0 ? a.us : Math.max(a.us, b.us - b.travelUs);
        if (us <= start || b.us <= start) return a.window();
        double f = (us - start) / (b.us - start);
        return a.window().to(b.window(), f * f * (3 - 2 * f));
    }
}
