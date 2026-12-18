package com.example.autosubs;

/** Multi-resolution waveform peaks: exact at fine zoom, bounded work at coarse zoom. */
public class WaveDataTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        // 10 minutes of quiet audio with one loud 50 ms burst at 123.45 s
        byte[] base = new byte[60_000];
        for (int i = 0; i < base.length; i++) base[i] = (byte) 10;
        for (int i = 12345; i < 12350; i++) base[i] = (byte) 250;
        WaveData w = new WaveData(base);
        check(w.durationUs() == 600_000_000L, "duration");
        check(w.levels.length > 4, "pyramid levels: " + w.levels.length);
        check(w.bytes() < base.length * 2, "bounded memory: " + w.bytes());
        // fine zoom
        check(w.peak(123_450_000, 123_460_000) == 250, "burst at fine zoom");
        check(w.peak(123_400_000, 123_440_000) == 10, "quiet just before");
        // coarse zoom: a 30 s span containing the burst must still show it
        check(w.peak(110_000_000, 140_000_000) == 250, "burst survives zoom-out");
        check(w.peak(0, 100_000_000) == 10, "quiet span");
        // out of range and degenerate spans
        check(w.peak(700_000_000, 800_000_000) == 0, "past the end is silent");
        check(w.peak(123_450_000, 123_450_000) == 250, "zero-length span uses one bucket");
        check(WaveData.level(0) == 0 && (WaveData.level(1) & 0xFF) == 255, "level mapping ends");
        check((WaveData.level(0.1) & 0xFF) > 25, "quiet speech is lifted for visibility");
        System.out.println("WaveDataTest ok: " + ok);
    }
}
