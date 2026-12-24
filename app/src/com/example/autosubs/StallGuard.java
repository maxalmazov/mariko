package com.example.autosubs;

import java.io.Closeable;
import java.io.IOException;

/**
 * Сторож для вызова, который ждёт без срока: eglSwapBuffers стоит, пока кодер не освободит место под кадр.
 * Пока вызов стоит, сторож забирает у кодера готовое (иначе тот может ждать нас, а мы — его), а если за срок ничего
 * не сдвинулось или экспорт отменили, ломает ожидание: иначе экспорт висел бы вечно и не слушал «Отмену».
 */
final class StallGuard implements Closeable {
    /** Кодер встал. Запись можно начать заново. */
    static final class Stalled extends IOException {
        Stalled(String m) { super(m); }
    }

    interface Relief {
        /** Забрать готовое; true — что-то нашлось, значит, дело движется. */
        boolean run() throws Exception;
    }

    private final long limitMs, stepMs;
    private final Cancel cancel;
    private final Relief relief;
    private final Runnable breakOut;
    private final Object lock = new Object();
    private boolean waiting, closed;
    private long sinceNs;
    private Throwable error;
    private volatile boolean broken;
    int relieved;

    StallGuard(long limitMs, long stepMs, Cancel cancel, Relief relief, Runnable breakOut) {
        this.limitMs = limitMs;
        this.stepMs = stepMs;
        this.cancel = cancel;
        this.relief = relief;
        this.breakOut = breakOut;
        Thread t = new Thread(this::watch, "export-guard");
        t.setDaemon(true);
        t.start();
    }

    /** Выполняет вызов под присмотром. Пока он не вернулся, помогает только сторож; после — снова только вызвавший поток. */
    void call(Runnable blocking) throws Exception {
        synchronized (lock) {
            waiting = true;
            sinceNs = System.nanoTime();
        }
        try {
            blocking.run();
        } finally {
            synchronized (lock) { waiting = false; }   // ждёт и конца помощи, если она идёт
        }
        cancel.check();
        if (broken) throw new Stalled("Кодер видео завис");
        Throwable e = error;
        if (e instanceof Exception) throw (Exception) e;
        if (e != null) throw new IOException(e);
    }

    private void watch() {
        while (true) {
            boolean stop = false;
            synchronized (lock) {
                if (closed) return;
                long ms = (System.nanoTime() - sinceNs) / 1_000_000;
                if (waiting && !broken && ms >= stepMs) {
                    if (error == null) {
                        try {
                            if (relief.run()) {
                                relieved++;
                                sinceNs = System.nanoTime();
                                ms = 0;
                            }
                        } catch (Throwable t) {
                            error = t;
                        }
                    }
                    stop = cancel.flag || error != null || ms >= limitMs;
                    if (stop) broken = error == null && !cancel.flag;
                }
            }
            if (stop) {   // без замка: ожидание вернётся раньше, чем кодер закроется до конца
                try { breakOut.run(); } catch (Throwable ignored) { }
                return;
            }
            try { Thread.sleep(stepMs); } catch (InterruptedException e) { return; }
        }
    }

    @Override public void close() {
        synchronized (lock) { closed = true; }
    }
}
