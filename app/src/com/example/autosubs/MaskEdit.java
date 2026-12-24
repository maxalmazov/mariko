package com.example.autosubs;

/**
 * Маска под пальцами. Картинка может стоять в кадре где угодно и под любым углом (окошко), маска — повёрнута внутри неё.
 * Здесь пересчёт координат и жесты; рисует MaskView. Чистая логика — проверяется тестом.
 */
final class MaskEdit {
    /** За что взялись. */
    static final int NOTHING = 0, MOVE = 1, WIDTH = 2, HEIGHT = 3;
    private static final float SNAP = 0.02f, SNAP_DEG = 4f;

    /** Место картинки: центр, размеры и поворот в точках окна просмотра. */
    float px, py, pw = 1, ph = 1, pr;

    void place(float cx, float cy, float w, float h, float rot) {
        px = cx; py = cy; pw = Math.max(1, w); ph = Math.max(1, h); pr = rot;
    }

    /** Точка маски (в точках от её центра, без поворота) → экран. */
    void toScreen(Mask m, float x, float y, float[] out) {
        double r = Math.toRadians(m.rot);
        float u = (float) (x * Math.cos(r) - y * Math.sin(r)) + (m.cx - 0.5f) * pw;
        float v = (float) (x * Math.sin(r) + y * Math.cos(r)) + (m.cy - 0.5f) * ph;
        r = Math.toRadians(pr);
        out[0] = px + (float) (u * Math.cos(r) - v * Math.sin(r));
        out[1] = py + (float) (u * Math.sin(r) + v * Math.cos(r));
    }

    /** Сдвиг на экране → сдвиг вдоль сторон картинки. */
    private void turn(float dx, float dy, float deg, float[] out) {
        double r = Math.toRadians(-deg);
        out[0] = (float) (dx * Math.cos(r) - dy * Math.sin(r));
        out[1] = (float) (dx * Math.sin(r) + dy * Math.cos(r));
    }

    /** Экран → точка относительно центра маски, без поворотов. */
    void toMask(Mask m, float x, float y, float[] out) {
        turn(x - px, y - py, pr, out);
        turn(out[0] - (m.cx - 0.5f) * pw, out[1] - (m.cy - 0.5f) * ph, m.rot, out);
    }

    float halfW(Mask m) { return m.w * pw / 2; }

    float halfH(Mask m) { return m.h * ph / 2; }

    /** Ручки ширины и высоты — в серединах правой и нижней стороны. У границы их нет. */
    void handle(Mask m, int which, float[] out) { toScreen(m, which == WIDTH ? out(halfW(m)) : 0, which == HEIGHT ? out(halfH(m)) : 0, out); }

    /** Ближе этого к середине маски ручка не стоит: у маленькой маски она снаружи. */
    float least;

    private float out(float half) { return Math.max(half, least); }

    private final float[] a = new float[2];
    private final Mask from = new Mask();
    private int mode = NOTHING;
    private float x0, y0, dist, angle;

    /** Касание одним пальцем. Ручка ловится в пределах reach, любое другое место двигает маску. */
    int down(Mask m, float x, float y, float reach) {
        from.set(m);
        x0 = x;
        y0 = y;
        mode = MOVE;
        float best = reach;
        if (m.kind == Mask.RECT || m.kind == Mask.ELLIPSE) for (int k = WIDTH; k <= HEIGHT; k++) {
            handle(m, k, a);
            float d = (float) Math.hypot(a[0] - x, a[1] - y);
            if (d < best) {
                best = d;
                mode = k;
            }
        }
        return mode;
    }

    int mode() { return mode; }

    void drag(Mask m, float x, float y) {
        if (mode == MOVE) {
            turn(x - x0, y - y0, pr, a);
            m.cx = snap(from.cx + a[0] / pw);
            m.cy = snap(from.cy + a[1] / ph);
        } else if (mode == WIDTH || mode == HEIGHT) {   // край идёт за пальцем, центр стоит
            turn(x - x0, y - y0, pr + from.rot, a);
            if (mode == WIDTH) m.w = from.w + 2 * a[0] / pw;
            else m.h = from.h + 2 * a[1] / ph;
        }
        m.clamp();
    }

    private static float snap(float v) { return Math.abs(v - 0.5f) < SNAP ? 0.5f : v; }

    /** Два пальца: размер и поворот вместе, центр двигается за серединой между пальцами. */
    void pinchStart(Mask m, float ax, float ay, float bx, float by) {
        from.set(m);
        mode = MOVE;
        x0 = (ax + bx) / 2;
        y0 = (ay + by) / 2;
        dist = Math.max(1f, (float) Math.hypot(bx - ax, by - ay));
        angle = (float) Math.toDegrees(Math.atan2(by - ay, bx - ax));
    }

    void pinch(Mask m, float ax, float ay, float bx, float by) {
        drag(m, (ax + bx) / 2, (ay + by) / 2);
        if (m.kind != Mask.LINEAR) {
            // пропорции сохраняются и на границе допустимого размера
            float k = (float) Math.hypot(bx - ax, by - ay) / dist;
            k = Math.max(k, Math.max(Mask.MIN / from.w, Mask.MIN / from.h));
            k = Math.min(k, Math.min(Mask.MAX / from.w, Mask.MAX / from.h));
            m.w = from.w * k;
            m.h = from.h * k;
        }
        float r = Mask.angle(from.rot + (float) Math.toDegrees(Math.atan2(by - ay, bx - ax)) - angle);
        for (int q = -180; q <= 180; q += 90) if (Math.abs(r - q) < SNAP_DEG) r = q;
        m.rot = r;
        m.clamp();
    }

    /** Один из двух пальцев убрали: дальше маска двигается за оставшимся. */
    void lift(Mask m, float x, float y) {
        from.set(m);
        mode = MOVE;
        x0 = x;
        y0 = y;
    }
}
