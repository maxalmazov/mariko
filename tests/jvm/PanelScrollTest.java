package com.example.autosubs;

/** Room for the panel: the preview above it must stay usable. */
public class PanelScrollTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        int full = 2280;
        check(PanelScroll.limit(full, 0, 0, 0) == 912, "before the first layout: 40 %");
        check(PanelScroll.limit(full, 2080, 500, 240) == 838, "gives way to the preview");
        check(PanelScroll.limit(full, 2080, 300, 240) == 912, "enough room: 40 % as before");
        for (int used = 300; used < 1000; used += 20) {
            int p = PanelScroll.limit(full, 2080, used, 240);
            check(p >= 501, "the panel is never too small");
            check(2080 - used - 240 - p >= 501 || p == 502, "or the preview has its fifth: " + used);
        }
        System.out.println("PanelScrollTest ok: " + ok);
    }
}
