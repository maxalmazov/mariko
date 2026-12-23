package com.example.autosubs;

/**
 * Фото как часть видео: движение, вписывание в кадр и время. Одни и те же формулы используют предпросмотр,
 * проверка 480p и экспорт. Числа — как в версии для iPhone. Чистая логика, проверяется тестом.
 */
final class PhotoMotion {
    private PhotoMotion() { }

    static final int NONE = 0, ZOOM_IN = 1, ZOOM_OUT = 2, PAN = 3;
    static final String[] NAMES = {"Нет", "Ближе", "Дальше", "Сдвиг"};
    static final float MAX_ZOOM = 1.25f, PAN_ZOOM = 1.15f, PAN_FROM = 0.4f, PAN_TO = 0.6f;

    static final long DEFAULT_US = 4_000_000L, MIN_US = 500_000L, MAX_US = 30_000_000L;
    /** У фото нет своей длины: «файл» — длинный отрезок времени, часть стоит в его середине и тянется в обе стороны. */
    static final long SOURCE_US = 24 * 3600_000_000L, SOURCE_START_US = SOURCE_US / 2;
    private static final long MIN_MOTION_US = 200_000L;

    /** Новая часть-фото; размеры — уже с учётом поворота. */
    static Clip part(android.net.Uri file, String name, int w, int h) {
        Clip c = new Clip();
        c.uri = file;
        c.name = name;
        c.photo = true;
        c.rawW = w;
        c.rawH = h;
        c.srcDurUs = SOURCE_US;
        c.srcStartUs = SOURCE_START_US;
        c.durationUs = DEFAULT_US;
        return c;
    }

    /** Сколько длится движение: 0 в части означает «всю часть». */
    static long lengthUs(Clip c) { return Math.max(MIN_MOTION_US, c.motionUs > 0 ? c.motionUs : c.durationUs); }

    /** Приближение и середина видимой области (доли ширины) в момент localUs части: out = {zoom, cx}. */
    static void state(Clip c, long localUs, float[] out) {
        float p = Trans.ease((c.motionOffUs + localUs) / (float) lengthUs(c));
        out[0] = 1f;
        out[1] = 0.5f;
        switch (c.photoMotion) {
            case ZOOM_IN: out[0] = 1f + (MAX_ZOOM - 1f) * p; break;
            case ZOOM_OUT: out[0] = MAX_ZOOM - (MAX_ZOOM - 1f) * p; break;
            case PAN:
                out[0] = PAN_ZOOM;
                out[1] = PAN_FROM + (PAN_TO - PAN_FROM) * p;
                break;
            default:
        }
    }

    static float topZoom(int motion) { return motion == ZOOM_IN || motion == ZOOM_OUT ? MAX_ZOOM : motion == PAN ? PAN_ZOOM : 1f; }

    /** Разрез: обе половины продолжают одно движение, а не начинают его заново. */
    static void onSplit(Clip head, Clip tail, long localUs, long wasUs) {
        long len = head.motionUs > 0 ? head.motionUs : wasUs;
        head.motionUs = tail.motionUs = len;
        tail.motionOffUs = head.motionOffUs + localUs;
    }

    /** Начало части сдвинулось: движение остаётся на своём месте. «На всю часть» подстраивается само. */
    static void onTrim(Clip c, long shiftUs) { if (c.motionUs > 0) c.motionOffUs += shiftUs; }

    /** Длина движения с начала части; длина во всю часть остаётся «на всю часть» и при растягивании. */
    static void setLength(Clip c, long us) {
        c.motionOffUs = 0;
        c.motionUs = us >= c.durationUs ? 0 : Math.max(MIN_US, us);
    }

    static final int SL = 0, ST = 1, SR = 2, SB = 3, DL = 4, DT = 5, DR = 6, DB = 7;

    /**
     * Что и куда рисовать в кадре W×H в этот момент.
     * out: область фото SL..SB (доли целого фото) и место в кадре DL..DB (пиксели, y вниз), уже обрезанные по кадру.
     */
    static void place(Clip c, long localUs, int W, int H, float[] out) {
        float[] m = new float[2];
        state(c, localUs, m);
        double iw = (c.cropR - c.cropL) * (double) c.dispW(), ih = (c.cropB - c.cropT) * (double) c.dispH();
        iw = Math.max(1, iw);
        ih = Math.max(1, ih);
        double z = Math.max(1f, m[0]), vw = iw / z, vh = ih / z;
        double x = Math.min(Math.max(0, m[1] * iw - vw / 2), iw - vw), y = (ih - vh) / 2;
        double sx = W / vw, sy = H / vh, s = c.photoFill ? Math.max(sx, sy) : Math.min(sx, sy);
        double dw = Math.min(W, vw * s), dh = Math.min(H, vh * s);   // при заполнении лишнее за краем кадра
        x += (vw - dw / s) / 2;
        y += (vh - dh / s) / 2;
        out[SL] = (float) (c.cropL + x / c.dispW());
        out[ST] = (float) (c.cropT + y / c.dispH());
        out[SR] = (float) (c.cropL + (x + dw / s) / c.dispW());
        out[SB] = (float) (c.cropT + (y + dh / s) / c.dispH());
        out[DL] = (float) ((W - dw) / 2);
        out[DT] = (float) ((H - dh) / 2);
        out[DR] = (float) ((W + dw) / 2);
        out[DB] = (float) ((H + dh) / 2);
    }

    /** До какой длинной стороны читать фото, чтобы в кадре W×H оно было чётким и при самом большом приближении. */
    static int decodeSide(Clip c, int W, int H) {
        float iw = Math.max(1f, (c.cropR - c.cropL) * c.dispW()), ih = Math.max(1f, (c.cropB - c.cropT) * c.dispH());
        float k = c.photoFill ? Math.max(W / iw, H / ih) : Math.min(W / iw, H / ih);
        return (int) Math.ceil(Math.max(c.dispW(), c.dispH()) * Math.min(1f, k * topZoom(c.photoMotion)));
    }

    /** Размер точки для стилизаций: одинаковый в просмотре и в готовом видео, хотя копии фото разные. */
    static float[] styleSize(int w, int h) {
        float k = Math.min(1f, 1920f / Math.max(1, Math.max(w, h)));
        return new float[]{Math.max(1f, w * k), Math.max(1f, h * k)};
    }

    /** Время кадра k при fps кадрах в секунду. */
    static long frameUs(long k, int fps) { return k * 1_000_000L / fps; }
}
