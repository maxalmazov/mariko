package com.example.autosubs;

/**
 * Какая часть кадра видна в этом месте файла. Один ответ для просмотра, проверки 480p, экспорта, стоп-кадра и касаний маски.
 * Шаги по порядку: кадрирование → стабилизация → слежение за лицом → приближение. Каждый следующий берёт прямоугольник
 * внутри прежнего. Неизменяемый — можно из любого потока.
 */
final class MovingFrame {
    /** Картинка на выходе в точках исходника и во сколько раз её увеличила стабилизация. Не меняются по ходу части. */
    final double w, h, zoom;

    private final double cl, ct, cw, ch, window, shift;
    private final Shake.Path steady;
    private final Reframe.Path follow;
    /** Точки приближения или null. */
    private final ZoomKey[] near;

    // из чего собран: по этому решается, годится ли готовый
    private final Framing set;
    private final double aspect;
    private final int dispW, dispH;
    private final float[] crop;
    private final ZoomKey[] keys;

    /** old — прежний кадр с теми же измерениями: сменилось только приближение, и путь стабилизации считать незачем. */
    private MovingFrame(Clip c, double aspect, MovingFrame old) {
        set = c.framing.copy();
        this.aspect = aspect;
        dispW = c.dispW();
        dispH = c.dispH();
        keys = c.zoomKeys;
        near = ZoomPoints.on(c) ? keys : null;
        crop = new float[]{c.cropL, c.cropT, c.cropR, c.cropB};
        cl = crop[0]; ct = crop[1];
        cw = Math.max(0.001, crop[2] - cl); ch = Math.max(0.001, crop[3] - ct);
        steady = old != null ? old.steady : set.steadies() ? set.shake.path(cw, ch, set.steadyPct) : null;
        zoom = steady == null ? 1 : steady.zoom;
        double source = cw * dispW / (ch * dispH);
        window = follows(c, aspect) ? Reframe.window(source, aspect) : 1;
        follow = old != null ? old.follow : window < 0.999 ? Reframe.path(set.faces.inside(cl, ct, cl + cw, ct + ch), source, aspect) : null;
        shift = set.shiftPct / 100.0;
        w = cw * dispW * (follow == null ? 1 : window);
        h = ch * dispH;
    }

    private static boolean follows(Clip c, double aspect) {
        return c.framing.follows() && Reframe.vertical(aspect) && c.effW() / (double) c.effH() > aspect / 0.999;
    }

    /** aspect — ширина / высота готового видео. null — кадр неподвижен, часть рисуется как обычно. */
    static MovingFrame of(Clip c, double aspect) {
        if (c.photo || !(c.framing.steadies() || follows(c, aspect) || ZoomPoints.on(c))) return null;
        MovingFrame m = c.moving;
        if (m == null || m.keys != c.zoomKeys || !m.measured(c, aspect)) c.moving = m = new MovingFrame(c, aspect, m != null && m.measured(c, aspect) ? m : null);
        return m;
    }

    private boolean measured(Clip c, double a) {
        Framing f = c.framing;
        return a == aspect && f.shake == set.shake && f.faces == set.faces && f.steady == set.steady && f.steadyPct == set.steadyPct
                && f.follow == set.follow && f.shiftPct == set.shiftPct && c.dispW() == dispW && c.dispH() == dispH
                && c.cropL == crop[0] && c.cropT == crop[1] && c.cropR == crop[2] && c.cropB == crop[3];
    }

    /** Видимый прямоугольник {слева, сверху, справа, снизу}, доли повёрнутого кадра. */
    void at(double srcUs, double[] r) {
        double x = cl, y = ct, rw = cw, rh = ch;
        if (steady != null) {
            steady.at(srcUs, r);
            double room = 1 - 1 / zoom;   // картинка едет против дрожания — окно едет за ним
            x += cw * Math.max(0, Math.min(room, room / 2 - r[0]));
            y += ch * Math.max(0, Math.min(room, room / 2 - r[1]));
            rw /= zoom;
            rh /= zoom;
        }
        if (follow != null) {
            double c = Reframe.center(follow, srcUs, shift, window);
            c = Reframe.clamp(0.5 + (c - 0.5) * zoom, window);   // где это место в увеличенной картинке
            x += rw * (c - window / 2);
            rw *= window;
        }
        if (near != null) {
            ZoomWindow z = ZoomWindow.at(near, srcUs);
            x += rw * z.x;
            y += rh * z.y;
            rw *= z.size;
            rh *= z.size;
        }
        r[0] = x; r[1] = y; r[2] = x + rw; r[3] = y + rh;
    }

    /** Во сколько раз картинка увеличена, когда видно место r. */
    double enlarged(double[] r) { return near == null ? zoom : w / ((r[2] - r[0]) * dispW); }

    double[] at(double srcUs) {
        double[] r = new double[4];
        at(srcUs, r);
        return r;
    }

    /** Матрица (по столбцам): кадр целиком на весь квадрат −1..1 → на весь квадрат только прямоугольник r. */
    static void fill(double[] r, float[] m) {
        java.util.Arrays.fill(m, 0f);
        double sx = 1 / (r[2] - r[0]), sy = 1 / (r[3] - r[1]);
        m[0] = (float) sx;
        m[5] = (float) sy;
        m[10] = m[15] = 1f;
        m[12] = (float) ((1 - r[0] - r[2]) * sx);
        m[13] = (float) ((r[1] + r[3] - 1) * sy);
    }

    /** Картинка части в кадре W×H: {слева, сверху, ширина, высота}. Для подвижной — после всех шагов, она не едет. */
    static float[] picture(Clip c, double aspect, float W, float H) {
        MovingFrame m = of(c, aspect);
        return m == null ? Mask.picture(c, W, H) : Mask.fit((float) m.w, (float) m.h, false, W, H);
    }

    /** Стоп-кадр берёт то место кадра, которое было видно. */
    static void freeze(Clip still, Clip of, double aspect, long srcUs) {
        MovingFrame m = of(of, aspect);
        if (m == null) return;
        double[] r = m.at(srcUs);
        still.setCrop((float) r[0], (float) r[1], (float) r[2], (float) r[3]);
    }
}
