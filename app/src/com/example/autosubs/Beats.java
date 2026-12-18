package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/**
 * Поиск долей (битов) в музыке по огибающей WaveData: рост громкости (onset), адаптивный порог,
 * минимальный интервал между долями. Чистая Java — проверяется тестом; на телефоне работает в фоне.
 */
final class Beats {
    private Beats() {}

    /** Моменты долей в исходном файле, мкс. */
    static long[] detect(WaveData w) {
        byte[] e = w.levels[0];
        int n = e.length;
        if (n < 20) return new long[0];
        // рост громкости между соседними корзинами 10 мс (только вверх)
        float[] flux = new float[n];
        for (int i = 1; i < n; i++) flux[i] = Math.max(0, (e[i] & 0xFF) - (e[i - 1] & 0xFF));
        // адаптивный порог: среднее за ±0,5 с, умноженное на коэффициент, плюс минимум
        final int win = 50;
        double sum = 0;
        int cnt = 0;
        float[] thr = new float[n];
        for (int i = 0; i < Math.min(n, win); i++) { sum += flux[i]; cnt++; }
        for (int i = 0; i < n; i++) {
            int add = i + win, rem = i - win - 1;
            if (add < n) { sum += flux[add]; cnt++; }
            if (rem >= 0) { sum -= flux[rem]; cnt--; }
            thr[i] = (float) (sum / Math.max(1, cnt)) * 2.2f + 6f;
        }
        List<Long> out = new ArrayList<>();
        final int minGap = 25;   // не чаще 4 долей в секунду (240 BPM)
        int last = -minGap;
        for (int i = 1; i < n - 1; i++) {
            if (flux[i] > thr[i] && flux[i] >= flux[i - 1] && flux[i] >= flux[i + 1] && i - last >= minGap) {
                out.add(i * WaveData.BUCKET_US);
                last = i;
            }
        }
        long[] r = new long[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    /** Темп по медианному интервалу между долями (ударов в минуту), 0 — не определить. */
    static int bpm(long[] beats) {
        if (beats.length < 4) return 0;
        long[] d = new long[beats.length - 1];
        for (int i = 1; i < beats.length; i++) d[i - 1] = beats[i] - beats[i - 1];
        java.util.Arrays.sort(d);
        long med = d[d.length / 2];
        return med <= 0 ? 0 : (int) Math.round(60_000_000.0 / med);
    }
}
