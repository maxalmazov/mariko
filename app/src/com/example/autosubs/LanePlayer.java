package com.example.autosubs;

import java.util.Arrays;

/**
 * Играет сведённый звук через свой вывод и держит его вместе с картинкой: сравнивает, что сейчас слышно,
 * с местом на таймлайне и при уходе незаметно перескакивает. Без Android — проверяется тестом.
 */
final class LanePlayer {
    /** Вывод звука. Кадры считаются от последней остановки. */
    interface Sink {
        void play();
        /** Остановить сразу и выбросить всё, что ещё не прозвучало. */
        void stop();
        int free();
        void write(short[] pcm, int frames);
        /** Сколько кадров уже прозвучало. */
        long played();
        void close();
    }

    interface Source { void render(long frame, int n, short[] out) throws Exception; }

    static final int BLOCK = 441;
    /** Допустимый уход от картинки и уход, после которого проще начать заново. */
    static final long DRIFT_US = 20_000, LOST_US = 400_000;
    private static final int CHECKS = 5;
    /** Столько обновлений экрана подряд ничего не прозвучало (около секунды). */
    private static final int STUCK = 30;

    private final Sink sink;
    private Source src;
    private boolean running, fadeIn;
    private long written;
    // с кадра вывода wAt[i] звучит место ролика wPos[i]
    private long[] wAt = new long[8], wPos = new long[8];
    private int marks;
    private final long[] drift = new long[CHECKS];
    private int drifts, lost;
    private final short[] a = new short[BLOCK * 2], b = new short[BLOCK * 2];
    private long jumpTo = -1, lastPlayed;
    private int same;
    /** На сколько звук этого телефона опаздывает при пуске: измеряется один раз и учитывается дальше. */
    private long lead;
    private boolean measured;

    LanePlayer(Sink sink) { this.sink = sink; }

    synchronized boolean running() { return running; }

    /** Новые настройки: звук продолжается с того же места. */
    synchronized void source(Source s) { src = s; }

    private static long frame(long us) { return us * SoundMix.RATE / 1_000_000L; }

    synchronized void start(long us) {
        sink.stop();
        written = 0;
        marks = 0;
        mark(0, frame(us + lead));
        drifts = lost = 0;
        measured = false;
        jumpTo = -1;
        fadeIn = running = true;
        same = 0;
        pump();
        int rest = Math.min(BLOCK, sink.free());   // Android не начинает играть, пока буфер не заполнен до конца
        if (rest > 0) {
            render(writePos(), a);
            sink.write(a, rest);
            written += rest;
        }
        sink.play();
    }

    synchronized void stop() {
        if (!running) return;
        running = false;
        sink.stop();
    }

    synchronized void close() {
        running = false;
        sink.close();
    }

    private void mark(long at, long pos) {
        if (marks == wAt.length) {   // старые отметки давно прозвучали
            System.arraycopy(wAt, 1, wAt, 0, marks - 1);
            System.arraycopy(wPos, 1, wPos, 0, marks - 1);
            marks--;
        }
        wAt[marks] = at;
        wPos[marks++] = pos;
    }

    private long writePos() { return wPos[marks - 1] + written - wAt[marks - 1]; }

    /** Какое место ролика слышно сейчас, мкс. */
    synchronized long heardUs() {
        long p = sink.played();
        int i = marks - 1;
        while (i > 0 && wAt[i] > p) i--;
        return (wPos[i] + p - wAt[i]) * 1_000_000L / SoundMix.RATE;
    }

    /** Дописывает звук, пока есть место. Зовёт фоновый поток каждые несколько миллисекунд. */
    synchronized void pump() {
        if (!running) return;
        for (int guard = 0; guard < 64 && sink.free() >= BLOCK; guard++) {
            long at = writePos();
            render(at, a);
            if (jumpTo >= 0) {   // перескок: старое место затихает, новое нарастает
                render(jumpTo, b);
                for (int k = 0; k < BLOCK; k++) {
                    float g = (k + 1f) / BLOCK;
                    a[k * 2] = (short) Math.round(a[k * 2] * (1 - g) + b[k * 2] * g);
                    a[k * 2 + 1] = (short) Math.round(a[k * 2 + 1] * (1 - g) + b[k * 2 + 1] * g);
                }
                mark(written, jumpTo);
                jumpTo = -1;
            }
            if (fadeIn) {
                for (int k = 0; k < BLOCK; k++) {
                    float g = k / (float) BLOCK;
                    a[k * 2] *= g;
                    a[k * 2 + 1] *= g;
                }
                fadeIn = false;
            }
            sink.write(a, BLOCK);
            written += BLOCK;
        }
    }

    private void render(long at, short[] out) {
        try {
            if (src != null) {
                src.render(at, BLOCK, out);
                return;
            }
        } catch (Exception e) {
            PerfMon.event("Обработанный звук: " + e);
        }
        Arrays.fill(out, (short) 0);
    }

    /** Картинка сейчас в месте us. Одиночные скачки не в счёт: показания плеера дрожат. */
    synchronized void follow(long us) {
        if (!running) return;
        long p = sink.played();
        same = p == lastPlayed ? same + 1 : 0;
        lastPlayed = p;
        if (same > STUCK) {   // вывод замолчал: другое устройство вывода, сбой — начинаем заново
            start(us);
            return;
        }
        if (p <= wAt[marks - 1]) return;   // последний перескок ещё не прозвучал
        long d = heardUs() - us;
        if (Math.abs(d) > LOST_US) {
            if (++lost >= 2) start(us);
            return;
        }
        lost = 0;
        drift[drifts++ % CHECKS] = d;
        if (drifts < CHECKS) return;
        long[] s = drift.clone();
        Arrays.sort(s);
        long mid = s[CHECKS / 2];
        if (!measured) {
            measured = true;
            lead = Math.max(0, Math.min(250_000, lead - mid));
        }
        if (Math.abs(mid) <= DRIFT_US) return;
        jumpTo = Math.max(0, writePos() - mid * SoundMix.RATE / 1_000_000L);
        drifts = 0;
    }
}
