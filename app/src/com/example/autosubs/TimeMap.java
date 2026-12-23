package com.example.autosubs;

/**
 * Одна карта времени части для всего приложения: место внутри части на таймлайне ↔ место в исходном файле.
 * Скорость постоянная или по кривой. Кривая привязана к месту в файле, а не к части: разрез и обрезка берут от неё
 * кусок и ничего не пересчитывают. За краями кривой держится крайняя скорость. Неизменяемая — можно из любого потока.
 */
final class TimeMap {
    private final long src0;
    private final double speed;
    // кривая: место первой точки, шаг между точками, скорости и время до каждой точки
    private final double at0, step;
    private final float[] v;
    private final double[] t;
    /** Время по кривой в начале части. */
    private final double shift;

    TimeMap(long srcStartUs, double speed) { this(srcStartUs, speed, null, 0, 0); }

    TimeMap(long srcStartUs, double speed, float[] curve, long curveSrcUs, long curveSpanUs) {
        src0 = srcStartUs;
        this.speed = speed;
        if (curve == null || curve.length < 2 || curveSpanUs <= 0) {
            v = null;
            t = null;
            at0 = step = shift = 0;
            return;
        }
        v = curve.clone();
        at0 = curveSrcUs;
        step = curveSpanUs / (double) (v.length - 1);
        t = new double[v.length];
        for (int i = 1; i < v.length; i++) t[i] = t[i - 1] + inside(i - 1, step);
        shift = clock(srcStartUs);
    }

    /** За сколько проходится x мкс файла от точки i: ∫dx/v при прямой между точками. */
    private double inside(int i, double x) {
        double a = v[i], m = (v[i + 1] - a) / step;
        return Math.abs(m * step) < 1e-9 ? x / a : Math.log1p(m * x / a) / m;
    }

    private double clock(double src) {
        double x = src - at0;
        int n = v.length - 1;
        if (x <= 0) return x / v[0];
        if (x >= step * n) return t[n] + (x - step * n) / v[n];
        int i = Math.min(n - 1, (int) (x / step));
        return t[i] + inside(i, x - i * step);
    }

    private double place(double time) {
        int n = v.length - 1;
        if (time <= 0) return at0 + time * v[0];
        if (time >= t[n]) return at0 + step * n + (time - t[n]) * v[n];
        int i = 0;
        while (i < n - 1 && t[i + 1] <= time) i++;
        double a = v[i], m = (v[i + 1] - a) / step, d = time - t[i];
        return at0 + i * step + (Math.abs(m * step) < 1e-9 ? a * d : a / m * Math.expm1(m * d));
    }

    boolean curved() { return v != null; }

    /** Место в файле, которое видно и слышно через local мкс от начала части. За краями части продолжается дальше. */
    double sourceAt(double local) { return v == null ? src0 + local * speed : place(shift + local); }

    long source(long local) { return v == null ? src0 + Math.round(local * speed) : Math.round(place(shift + local)); }

    double localAt(double src) { return v == null ? (src - src0) / speed : clock(src) - shift; }

    long local(long src) { return Math.round(localAt(src)); }

    /** Скорость в этом месте файла. */
    double speed(double src) {
        if (v == null) return speed;
        double x = (src - at0) / step;
        int n = v.length - 1;
        if (x <= 0) return v[0];
        if (x >= n) return v[n];
        int i = (int) x;
        return v[i] + (v[i + 1] - v[i]) * (x - i);
    }

    /** Наименьшая скорость между двумя местами файла. */
    double slowest(double a, double b) {
        double m = Math.min(speed(a), speed(b));
        if (v != null) for (int i = 0; i < v.length; i++) if (at0 + i * step > a && at0 + i * step < b) m = Math.min(m, v[i]);
        return m;
    }
}
