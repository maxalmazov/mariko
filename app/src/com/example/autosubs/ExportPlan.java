package com.example.autosubs;

/** Готовые наборы настроек экспорта, выбор кодека и оценка размера. Чистая логика — проверяется тестом. */
final class ExportPlan {
    static final int[] QUALITY = {720, 1080, 1440, 2160};
    static final String[] QUALITY_NAMES = {"720p", "1080p", "2K", "4K"};
    static final int[] FPS = {24, 30, 60};
    static final String[] LEVEL_NAMES = {"Экономное", "Обычное", "Лучшее"};

    /** Что умеет кодер телефона. */
    interface Support { boolean ok(boolean hevc, int w, int h, int fps); }
    /** Размер кадра при выбранной короткой стороне. */
    interface Sizer { int[] size(int quality); }

    static final class Preset {
        final String name;
        final int quality, fps, level;
        final boolean wantsHevc;
        Preset(String name, int quality, int fps, int level, boolean wantsHevc) {
            this.name = name; this.quality = quality; this.fps = fps; this.level = level; this.wantsHevc = wantsHevc;
        }
    }

    static final Preset[] PRESETS = {
            new Preset("Социальные сети", 1080, 30, 1, false),
            new Preset("Высокое качество", 2160, 30, 2, true),
            new Preset("Малый размер", 720, 30, 0, true),
    };

    /** Настройки, которые сейчас выбраны в окне. */
    int quality, fps, level;
    boolean hevc;
    /** Набор просил больше, чем умеет телефон. */
    boolean lowered;

    ExportPlan(int quality, int fps, int level, boolean hevc) {
        this.quality = quality; this.fps = fps; this.level = level; this.hevc = hevc;
    }

    boolean same(ExportPlan o) { return quality == o.quality && fps == o.fps && level == o.level && hevc == o.hevc; }

    /** Набор для этого телефона: лучшее качество не выше заявленного; HEVC, если он нужен и доступен. */
    static ExportPlan of(Preset p, Sizer sz, Support sup) {
        for (int i = QUALITY.length - 1; i >= 0; i--) {
            int q = QUALITY[i];
            if (q > p.quality) continue;
            int[] s = sz.size(q);
            boolean h = p.wantsHevc && sup.ok(true, s[0], s[1], p.fps);
            if (!h && !sup.ok(false, s[0], s[1], p.fps)) continue;
            ExportPlan r = new ExportPlan(q, p.fps, p.level, h);
            r.lowered = q != p.quality;
            return r;
        }
        return new ExportPlan(p.quality, p.fps, p.level, false);   // телефон ничего не сообщил: пробуем как есть
    }

    /** Номер набора, которому равны настройки, или -1. */
    static int match(ExportPlan cur, Sizer sz, Support sup) {
        for (int i = 0; i < PRESETS.length; i++) if (cur.same(of(PRESETS[i], sz, sup))) return i;
        return -1;
    }

    static int bitrate(int w, int h, int fps, int level, boolean hevc) {
        double bf = level == 0 ? 0.08 : level == 2 ? 0.18 : 0.12;
        int avc = (int) Math.min(60_000_000L, Math.max(1_500_000L, (long) (w * (long) h * fps * bf)));
        return hevc ? (int) (avc * 0.65) : avc;   // та же картинка у HEVC занимает примерно на треть меньше
    }

    /** Примерный размер файла, байт (видео и звук AAC 160 кбит/с). */
    static long bytes(int w, int h, int fps, int level, boolean hevc, long durUs) {
        return (long) ((bitrate(w, h, fps, level, hevc) + 160_000L) * (durUs / 1e6) / 8);
    }
}
