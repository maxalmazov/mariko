package com.example.autosubs;

/**
 * Подвижный кадр части видео: стабилизация и слежение за лицом. Измеренное (дрожание, лица) хранится отдельно от настроек,
 * поэтому силу, сдвиг и кадрирование можно менять без нового анализа. Измерения неизменяемые и общие у копий части.
 */
final class Framing {
    static final int PCT = 80, MIN_PCT = 10, MAX_SHIFT = 50;

    Shake shake;
    boolean steady;
    /** Сила стабилизации, 10..100 %. */
    int steadyPct = PCT;

    FaceTrack faces;
    boolean follow;
    /** Ручной сдвиг кадра, −50..50 % ширины картинки. */
    int shiftPct;

    boolean steadies() { return steady && shake != null; }

    boolean follows() { return follow && faces != null; }

    boolean blank() { return shake == null && faces == null && !steady && !follow && steadyPct == PCT && shiftPct == 0; }

    Framing copy() {
        Framing n = new Framing();
        n.shake = shake; n.steady = steady; n.steadyPct = steadyPct;
        n.faces = faces; n.follow = follow; n.shiftPct = shiftPct;
        return n;
    }

    /** Всё то же самое; повторный анализ с тем же результатом — тоже «то же самое». */
    boolean same(Framing o) {
        return steady == o.steady && steadyPct == o.steadyPct && follow == o.follow && shiftPct == o.shiftPct
                && Shake.same(shake, o.shake) && FaceTrack.same(faces, o.faces);
    }

    void clamp() {
        steadyPct = Math.max(MIN_PCT, Math.min(100, steadyPct));
        shiftPct = Math.max(-MAX_SHIFT, Math.min(MAX_SHIFT, shiftPct));
        if (shake == null) steady = false;
        if (faces == null) follow = false;
    }
}
