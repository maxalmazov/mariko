package com.example.autosubs;

/** Export presets, codec fallback and the size estimate. */
public class ExportPlanTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final ExportPlan.Sizer WIDE = q -> OutputSpec.size(3840, 2160, 2, q);

    static ExportPlan plan(int i, ExportPlan.Support s) { return ExportPlan.of(ExportPlan.PRESETS[i], WIDE, s); }

    static boolean is(ExportPlan p, int q, int fps, int level, boolean hevc, boolean lowered) {
        return p.quality == q && p.fps == fps && p.level == level && p.hevc == hevc && p.lowered == lowered;
    }

    public static void main(String[] a) {
        ExportPlan.Support all = (h, w, hh, f) -> true, avc = (h, w, hh, f) -> !h, fullHd = (h, w, hh, f) -> !h && w <= 1920,
                hevcHd = (h, w, hh, f) -> w <= (h ? 1920 : 3840), nothing = (h, w, hh, f) -> false;
        check(is(plan(0, all), 1080, 30, 1, false, false), "social is H.264 even when HEVC exists");
        check(is(plan(1, all), 2160, 30, 2, true, false), "high quality");
        check(is(plan(2, all), 720, 30, 0, true, false), "small");
        check(is(plan(1, avc), 2160, 30, 2, false, false) && is(plan(2, avc), 720, 30, 0, false, false), "no HEVC encoder");
        check(is(plan(1, fullHd), 1080, 30, 2, false, true), "no 4K: the best size there is");
        check(is(plan(1, hevcHd), 2160, 30, 2, false, false), "HEVC too small for 4K: the size wins");
        check(is(plan(1, nothing), 2160, 30, 2, false, false), "a silent phone: try as asked");

        for (ExportPlan.Support s : new ExportPlan.Support[]{all, avc, fullHd, hevcHd})
            for (int i = 0; i < 3; i++) check(ExportPlan.match(plan(i, s), WIDE, s) == i, "preset " + i + " highlights itself");
        ExportPlan p = plan(0, all);
        p.fps = 60;
        check(ExportPlan.match(p, WIDE, all) == -1, "changed settings match nothing");
        p.fps = 30;
        check(ExportPlan.match(p, WIDE, all) == 0, "and match again when put back");

        check(ExportPlan.bitrate(1920, 1080, 30, 1, false) == 7_464_960, "H.264 bitrate as before");
        check(ExportPlan.bitrate(1920, 1080, 30, 1, true) == (int) (7_464_960 * 0.65), "HEVC is 0.65 of it");
        check(ExportPlan.bitrate(320, 240, 24, 0, false) == 1_500_000 && ExportPlan.bitrate(3840, 2160, 60, 2, false) == 60_000_000, "limits");
        long b = ExportPlan.bytes(1920, 1080, 30, 1, false, 60_000_000);
        check(b == (7_464_960L + 160_000) * 60 / 8, "one minute");
        check(ExportPlan.bytes(1920, 1080, 30, 1, true, 60_000_000) < b * 0.68, "HEVC estimate is smaller");
        System.out.println("ExportPlanTest ok: " + ok);
    }
}
