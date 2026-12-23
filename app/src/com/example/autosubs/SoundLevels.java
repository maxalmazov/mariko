package com.example.autosubs;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Громкость звука окнами по 20 мс и доля звука на пределе. PCM 44.1 кГц стерео. Чистая Java. */
final class SoundLevels {
    static final int WIN = 882;
    static final long WIN_US = 20_000;
    /** Пик у самого предела: такой же порог, как у огибающей в версии для iPhone. */
    private static final int TOP = 32_550;

    /** Уровень каждого окна, дБ от предела. */
    final float[] db;
    /** Доля 10-мс кусочков, в которых звук упирается в предел. */
    final double clipped;

    private SoundLevels(float[] db, double clipped) { this.db = db; this.clipped = clipped; }

    static SoundLevels read(File f, long off, long frames, Cancel cancel) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            frames = Math.min(frames, r.length() / 4 - off);
            int n = (int) Math.max(0, Math.min(frames / WIN, 2_000_000));
            float[] db = new float[n];
            byte[] b = new byte[WIN * 4 * 50];
            int hot = 0;
            r.seek(off * 4);
            for (int i = 0; i < n; ) {
                cancel.check();
                int k = Math.min(50, n - i);
                r.readFully(b, 0, k * WIN * 4);
                for (int w = 0; w < k; w++) {
                    double sum = 0;
                    int peak = 0;
                    for (int q = 0; q < WIN; q++) {
                        if (q == WIN / 2) { if (peak >= TOP) hot++; peak = 0; }
                        int o = (w * WIN + q) * 4;
                        int l = (short) ((b[o] & 0xFF) | (b[o + 1] << 8)), x = (short) ((b[o + 2] & 0xFF) | (b[o + 3] << 8));
                        peak = Math.max(peak, Math.max(Math.abs(l), Math.abs(x)));
                        double m = (l + x) * 0.5 / 32768.0;
                        sum += m * m;
                    }
                    if (peak >= TOP) hot++;
                    db[i + w] = (float) (10 * Math.log10(sum / WIN + 1e-10));
                }
                i += k;
            }
            return new SoundLevels(db, n == 0 ? 0 : hot / (2.0 * n));
        }
    }
}
