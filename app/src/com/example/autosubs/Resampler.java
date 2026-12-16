package com.example.autosubs;

import java.io.IOException;
import java.io.OutputStream;

/** Потоковый ресемплер в 44100 Гц стерео s16le (линейная интерполяция). Без зависимостей от Android. */
public final class Resampler {
    public static final int OUT_RATE = 44100;
    private final OutputStream os;
    private final long max;
    private double step = 1.0, nextOut = 0;
    private long inIdx = 0;
    private float pl, pr;
    private final byte[] buf = new byte[1 << 16];
    private int bp = 0;
    public long written = 0;

    public Resampler(OutputStream os, long maxFrames) {
        this.os = os;
        this.max = maxFrames;
    }

    public void setSourceRate(int rate) {
        step = rate / (double) OUT_RATE;
        inIdx = 0;
        nextOut = 0;
    }

    /** @return false, когда достигнут лимит кадров */
    public boolean push(float l, float r) throws IOException {
        while (nextOut <= inIdx) {
            if (max >= 0 && written >= max) return false;
            float ol, or;
            if (inIdx == 0) {
                ol = l;
                or = r;
            } else {
                double frac = nextOut - (inIdx - 1);
                ol = (float) (pl + (l - pl) * frac);
                or = (float) (pr + (r - pr) * frac);
            }
            put(ol);
            put(or);
            written++;
            nextOut += step;
        }
        pl = l;
        pr = r;
        inIdx++;
        return !(max >= 0 && written >= max);
    }

    private void put(float v) throws IOException {
        int s = Math.round(v);
        if (s > 32767) s = 32767;
        if (s < -32768) s = -32768;
        buf[bp++] = (byte) s;
        buf[bp++] = (byte) (s >> 8);
        if (bp == buf.length) flush();
    }

    public void flush() throws IOException {
        if (bp > 0) {
            os.write(buf, 0, bp);
            bp = 0;
        }
    }
}
