package com.example.autosubs;

/** Speed ramp presets: piece count, direction, clamping and resulting length. */
public class SpeedRampTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] args) {
        check(SpeedRamp.pieces(1_200_000) == SpeedRamp.MIN_PIECES, "short clip gets the minimum pieces");
        check(SpeedRamp.pieces(60_000_000) == SpeedRamp.MAX_PIECES, "long clip is capped");
        float[] up = SpeedRamp.plan(0, 1f, 4_000_000);
        for (int i = 1; i < up.length; i++) check(up[i] >= up[i - 1], "ramp up never slows");
        check(up[0] < 1.2f && up[up.length - 1] > 2.7f, "ramp up spans 1x..3x");
        float[] down = SpeedRamp.plan(1, 1f, 4_000_000);
        check(down[0] > down[down.length - 1], "ramp down slows");
        float[] slow = SpeedRamp.plan(3, 1f, 4_000_000);
        float mid = slow[slow.length / 2];
        check(mid < 0.5f && slow[0] > 0.7f, "slow middle dips in the centre");
        float[] fast = SpeedRamp.plan(2, 2f, 4_000_000);
        for (float v : fast) check(v >= 0.25f && v <= 4f, "speeds clamped to 0.25..4");
        for (float v : up) check(Math.abs(v * 20 - Math.round(v * 20)) < 1e-4, "speeds rounded to 0.05");
        long len = SpeedRamp.resultUs(1f, 4_000_000, up);
        check(len < 4_000_000 && len > 4_000_000 / 3, "ramp up makes the clip shorter");
        check(SpeedRamp.resultUs(1f, 4_000_000, SpeedRamp.plan(3, 1f, 4_000_000)) > 4_000_000, "slow middle makes it longer");
        System.out.println("SpeedRampTest ok: " + ok);
    }
}
