package com.example.autosubs;

/** 44.1 кГц стерео s16le -> 16 кГц моно (усреднение по окну). Без зависимостей от Android. */
public final class Downsampler {
    private final double ratio;
    private double acc = 0, need;

    public Downsampler(int inRate, int outRate) {
        ratio = inRate / (double) outRate;
        need = ratio;
    }

    /** len — число байт (кратно 4). out должен вмещать len/4/ratio + 2 отсчётов. */
    public int process(byte[] in, int len, short[] out) {
        int n = 0;
        int frames = len / 4;
        for (int i = 0; i < frames; i++) {
            int o = i * 4;
            short l = (short) ((in[o] & 0xFF) | (in[o + 1] << 8));
            short r = (short) ((in[o + 2] & 0xFF) | (in[o + 3] << 8));
            double v = (l + r) * 0.5;
            double w = 1.0;
            while (w > 1e-9) {
                double take = Math.min(w, need);
                acc += v * take;
                need -= take;
                w -= take;
                if (need <= 1e-9) {
                    out[n++] = (short) Math.round(acc / ratio);
                    acc = 0;
                    need = ratio;
                }
            }
        }
        return n;
    }
}
