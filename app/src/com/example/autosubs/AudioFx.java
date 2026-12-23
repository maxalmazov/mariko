package com.example.autosubs;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Обработка звука: чистка голоса, выравнивание громкости, тембр. PCM 44.1 кГц стерео s16le. Без зависимостей от Android.
 * Исходный файл обрабатывается целиком (SoundStore), поэтому на разрезах частей фильтры и уровень не начинаются заново.
 * Тем же результатом пользуются просмотр, проверка 480p и экспорт.
 */
public final class AudioFx {
    private AudioFx() {}

    public static final String[] NAMES = {"Без обработки", "Чистый голос", "Выровнять громкость", "Больше баса", "Ярче"};
    private static final double SR = 44100.0;

    /** Биквадный фильтр (формулы Роберта Бристоу-Джонсона). */
    static final class Bi {
        double b0, b1, b2, a1, a2, x1, x2, y1, y2;

        double p(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x; y2 = y1; y1 = y;
            return y;
        }

        static Bi highpass(double f, double q) {
            Bi o = new Bi();
            double w = 2 * Math.PI * f / SR, c = Math.cos(w), al = Math.sin(w) / (2 * q), a0 = 1 + al;
            o.b0 = (1 + c) / 2 / a0; o.b1 = -(1 + c) / a0; o.b2 = (1 + c) / 2 / a0;
            o.a1 = -2 * c / a0; o.a2 = (1 - al) / a0;
            return o;
        }

        static Bi lowshelf(double f, double gDb) {
            return shelf(f, gDb, false);
        }

        static Bi highshelf(double f, double gDb) {
            return shelf(f, gDb, true);
        }

        /** Полоса вокруг частоты f. */
        static Bi peak(double f, double gDb, double q) {
            Bi o = new Bi();
            double A = Math.pow(10, gDb / 40), w = 2 * Math.PI * f / SR, c = Math.cos(w), al = Math.sin(w) / (2 * q), a0 = 1 + al / A;
            o.b0 = (1 + al * A) / a0; o.b1 = -2 * c / a0; o.b2 = (1 - al * A) / a0;
            o.a1 = -2 * c / a0; o.a2 = (1 - al / A) / a0;
            return o;
        }

        private static Bi shelf(double f, double gDb, boolean high) {
            Bi o = new Bi();
            double A = Math.pow(10, gDb / 40), w = 2 * Math.PI * f / SR, c = Math.cos(w), s = Math.sin(w);
            double al = s / 2 * Math.sqrt(2.0), sq = 2 * Math.sqrt(A) * al;
            double a0, b0, b1, b2, a1, a2;
            if (!high) {
                b0 = A * ((A + 1) - (A - 1) * c + sq); b1 = 2 * A * ((A - 1) - (A + 1) * c); b2 = A * ((A + 1) - (A - 1) * c - sq);
                a0 = (A + 1) + (A - 1) * c + sq; a1 = -2 * ((A - 1) + (A + 1) * c); a2 = (A + 1) + (A - 1) * c - sq;
            } else {
                b0 = A * ((A + 1) + (A - 1) * c + sq); b1 = -2 * A * ((A - 1) + (A + 1) * c); b2 = A * ((A + 1) + (A - 1) * c - sq);
                a0 = (A + 1) - (A - 1) * c + sq; a1 = 2 * ((A - 1) - (A + 1) * c); a2 = (A + 1) - (A - 1) * c - sq;
            }
            o.b0 = b0 / a0; o.b1 = b1 / a0; o.b2 = b2 / a0; o.a1 = a1 / a0; o.a2 = a2 / a0;
            return o;
        }
    }

    /** Обрабатывает файл целиком: сначала измеряем громкость речи, потом применяем фильтры, шумовые ворота и усиление. */
    static void apply(File in, File out, SoundFx set, Cancel cancel, SoundStore.Part part) throws IOException {
        final int fx = set.preset;
        if (set.neutral()) throw new IllegalArgumentException("fx");
        long frames = in.length() / 4;
        // проход 1: громкость «живых» 20-мс кусочков
        final int win = 882;
        int n = (int) Math.max(1, frames / win);
        float[] db = new float[n];
        byte[] b = new byte[win * 4];
        try (DataInputStream di = new DataInputStream(new BufferedInputStream(new FileInputStream(in), 1 << 16))) {
            for (int i = 0; i < n; i++) {
                if ((i & 511) == 0) cancel.check();
                try { di.readFully(b); } catch (java.io.EOFException e) { n = i; break; }
                double sum = 0;
                for (int k = 0; k < win; k++) {
                    double m = (s16(b, k * 4) + s16(b, k * 4 + 2)) * 0.5 / 32768.0;
                    sum += m * m;
                }
                db[i] = (float) (10 * Math.log10(sum / win + 1e-10));
            }
        }
        float[] s = java.util.Arrays.copyOf(db, Math.max(1, n));
        java.util.Arrays.sort(s);
        float floor = s[(int) (s.length * 0.15)], loud = s[(int) (s.length * 0.90)];
        double gate = Math.min(loud - 25.0, floor + 10.0);   // ниже этого уровня — шум между словами
        // целевая громкость «речи» около −18 дБ (по 90-му процентилю уровня 20-мс окон), ограничение усиления
        double gainDb = (fx == 1 || fx == 2) ? Math.max(-6.0, Math.min(18.0, -17.0 - loud)) : Math.max(-3.0, Math.min(8.0, -17.0 - loud));
        double gain = fx > 0 ? Math.pow(10, gainDb / 20) : 1;

        Bi[] hp = new Bi[2], eq = new Bi[2];
        for (int c = 0; c < 2; c++) {
            if (fx == 1) hp[c] = Bi.highpass(90, 0.707);
            if (fx == 3) eq[c] = Bi.lowshelf(180, 6);
            if (fx == 4) eq[c] = Bi.highshelf(4000, 5);
        }
        boolean useGate = fx == 1;
        Bi[][] tone = {set.eq(), set.eq()};
        final boolean extra = tone[0].length > 0;
        // шумоподавление: ворота, порог которых сам следит за уровнем фона
        final boolean denoise = set.noise > 0;
        final double depth = Math.pow(10, -24.0 * set.noise / 100 / 20);
        final double nAtk = Math.exp(-1 / (0.005 * SR)), nRel = Math.exp(-1 / (0.25 * SR)), nGate = Math.exp(-1 / (0.03 * SR));
        final double up = Math.exp(-1 / (5.0 * SR)), down = Math.exp(-1 / (0.05 * SR));
        double nEnv = 0, nGain = 1, noise = noiseStart(s) * gain;
        double env = 0, g = 1;
        final double atk = Math.exp(-1.0 / (0.005 * SR)), rel = Math.exp(-1.0 / (0.15 * SR));
        double gateLin = Math.pow(10, gate / 20.0) * 1.0;
        try (DataInputStream di = new DataInputStream(new BufferedInputStream(new FileInputStream(in), 1 << 16));
             OutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            byte[] ob = new byte[8192 * 4];
            long done = 0;
            while (true) {
                cancel.check();
                int got = 0;
                while (got < ob.length) {
                    int r = di.read(ob, got, ob.length - got);
                    if (r < 0) break;
                    got += r;
                }
                got -= got % 4;
                if (got <= 0) break;
                for (int f = 0; f < got / 4; f++) {
                    double l = s16(ob, f * 4) / 32768.0, r = s16(ob, f * 4 + 2) / 32768.0;
                    if (hp[0] != null) { l = hp[0].p(l); r = hp[1].p(r); }
                    if (eq[0] != null) { l = eq[0].p(l); r = eq[1].p(r); }
                    if (useGate) {
                        double lvl = Math.max(Math.abs(l), Math.abs(r));
                        env = lvl > env ? atk * env + (1 - atk) * lvl : rel * env + (1 - rel) * lvl;
                        double target = env >= gateLin ? 1.0 : Math.max(0.12, env / gateLin);   // глушим не больше чем на 18 дБ
                        g += (target - g) * (target < g ? 0.002 : 0.0006);
                        l *= g; r *= g;
                    }
                    l *= gain; r *= gain;
                    if (fx > 0) { l = soft(l); r = soft(r); }   // готовый набор звучит ровно как раньше, остальное — после него
                    if (extra) {
                        for (Bi q : tone[0]) l = q.p(l);
                        for (Bi q : tone[1]) r = q.p(r);
                        l = soft(l); r = soft(r);
                    }
                    if (denoise) {
                        double lvl = Math.max(Math.abs(l), Math.abs(r));
                        nEnv = lvl > nEnv ? nAtk * nEnv + (1 - nAtk) * lvl : nRel * nEnv + (1 - nRel) * lvl;
                        // фон быстро опускается к тихому и медленно растёт, только пока звук рядом с ним: громкое шумом не станет
                        if (nEnv < noise) noise = Math.max(1e-5, down * noise + (1 - down) * nEnv);
                        else if (nEnv < noise * 4) noise = up * noise + (1 - up) * nEnv;
                        nGain = nGate * nGain + (1 - nGate) * (nEnv > noise * 3 ? 1 : depth);
                        l *= nGain; r *= nGain;
                    }
                    int il = (int) Math.round(l * 32767), ir = (int) Math.round(r * 32767);
                    ob[f * 4] = (byte) il; ob[f * 4 + 1] = (byte) (il >> 8);
                    ob[f * 4 + 2] = (byte) ir; ob[f * 4 + 3] = (byte) (ir >> 8);
                }
                os.write(ob, 0, got);
                done += got / 4;
                if (part != null) part.on(done / (float) Math.max(1, frames));
            }
        }
    }

    /**
     * С какого уровня начинать следить за фоном. Если в записи есть и тихие, и громкие места, фон — это тихие.
     * Если звук ровный (музыка, гул мотора на всю запись), решить нельзя: берём очень тихий уровень и ничего не глушим.
     */
    static double noiseStart(float[] sorted) {
        float quiet = sorted[(int) (sorted.length * 0.10)], loud = sorted[(int) (sorted.length * 0.90)];
        if (loud - quiet < 12) return 0.001;
        return Math.max(1e-5, Math.min(0.05, Math.pow(10, (quiet + 9) / 20)));   // +9 дБ: пики шума выше среднего уровня
    }

    /** Мягкое ограничение: громкие пики не трещат. */
    static double soft(double x) {
        double a = Math.abs(x);
        if (a < 0.8) return x;
        double y = 0.8 + 0.2 * Math.tanh((a - 0.8) / 0.2);
        return x < 0 ? -y : y;
    }

    private static int s16(byte[] b, int o) {
        return (short) ((b[o] & 0xFF) | (b[o + 1] << 8));
    }
}
