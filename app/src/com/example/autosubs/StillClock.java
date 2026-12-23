package com.example.autosubs;

/** Часы для частей без видео (фото). Время передаётся снаружи, чтобы проверять тестом. */
final class StillClock {
    private long baseUs, startedNs;
    private boolean running;

    void set(long us, long nowNs) { baseUs = us; startedNs = nowNs; }

    void run(long nowNs) {
        if (running) return;
        running = true;
        startedNs = nowNs;
    }

    void stop(long nowNs) {
        baseUs = at(nowNs);
        running = false;
    }

    boolean running() { return running; }

    long at(long nowNs) { return running ? baseUs + Math.max(0, nowNs - startedNs) / 1000 : baseUs; }
}
