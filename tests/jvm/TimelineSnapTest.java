package com.example.autosubs;

/** Snapping while dragging timeline items. */
public class TimelineSnapTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        long[] tg = {0, 5_000_000, 12_000_000};
        long tol = 200_000;
        check(TimelineSnap.nearest(5_150_000, tg, 3, tol) == 5_000_000, "within tolerance");
        check(TimelineSnap.nearest(5_300_000, tg, 3, tol) == -1, "outside tolerance");
        check(TimelineSnap.nearest(5_150_000, tg, 0, tol) == -1, "no targets");
        long[] out = new long[2];
        TimelineSnap.snapRange(4_900_000, 2_000_000, tg, 3, tol, out);
        check(out[0] == 5_000_000 && out[1] == 5_000_000, "start snaps");
        TimelineSnap.snapRange(9_850_000, 2_000_000, tg, 3, tol, out);
        check(out[0] == 10_000_000 && out[1] == 12_000_000, "end snaps, start shifts by the same amount");
        TimelineSnap.snapRange(7_000_000, 1_000_000, tg, 3, tol, out);
        check(out[0] == 7_000_000 && out[1] == -1, "free position stays");
        TimelineSnap.snapRange(4_950_000, 7_100_000, tg, 3, tol, out);
        check(out[0] == 5_000_000, "closer edge wins (start 50 ms vs end 50 ms tie -> start)");
        System.out.println("TimelineSnapTest ok: " + ok);
    }
}
