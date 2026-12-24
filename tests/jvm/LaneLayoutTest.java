package com.example.autosubs;

/** Rows of the timeline under the subtitles: heights, folded groups, what is under the finger. */
public class LaneLayoutTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final boolean[] HINTS = {false, true, false, true};

    static LaneLayout lay(int mask, int... used) {
        LaneLayout l = new LaneLayout();
        l.set(100, 1, 40, 22, mask, used, HINTS, false);
        return l;
    }

    public static void main(String[] x) {
        LaneLayout l = lay(0, 2, 1, 1, 3);
        check(l.top[0] == 100 && l.y(0, 1) == 143 && l.top[1] == 189 && l.top[2] == 217 && l.top[3] == 245, "rows one under another");
        check(l.bottom == 245 + 3 * 25 + 3, "height");
        check(l.y(LaneLayout.AUDIO, 9) == l.y(LaneLayout.AUDIO, 2) && lay(0, 9, 9, 9, 9).rows[0] == 2 && lay(0, 9, 9, 9, 9).rows[3] == 4, "too many rows share the last one");
        l = lay(0, 0, 0, 0, 0);
        check(l.rows[0] == 0 && l.rows[1] == 1 && l.rows[2] == 0 && l.rows[3] == 1, "empty groups: hints for stickers and sound only");

        for (int mask = 0; mask < 16; mask++) {
            l = lay(mask, 2, 3, 1, 4);
            float y = 100;
            for (int g = 0; g < LaneLayout.COUNT; g++) {
                boolean f = (mask >> g & 1) != 0;
                check(l.folded(g) == f && l.rows[g] == (f ? 1 : new int[]{2, 3, 1, 4}[g]), "only the chosen groups fold");
                check(l.top[g] >= y, "groups do not overlap");
                check(!f || l.row[g] < 15 && l.y(g, 0) == l.y(g, 3), "a folded group is one thin row");
                for (int k = 0; k < l.rows[g]; k++) check(l.at(l.y(g, k) + l.row[g] / 2) == g, "finger finds group " + g);
                y = l.y(g, l.rows[g] - 1) + l.row[g];
            }
            check(l.bottom > y && l.at(90) == -1 && l.at(l.bottom + 50) == LaneLayout.AUDIO, "ends");
            check(l.bottom <= lay(0, 2, 3, 1, 4).bottom, "folding never makes it taller");
        }
        check(!lay(15, 0, 0, 0, 0).folded(1) && lay(15, 0, 0, 0, 0).rows[1] == 1, "nothing to fold in an empty group");
        check(LaneLayout.toggle(LaneLayout.toggle(5, 1), 1) == 5 && LaneLayout.toggle(0, 3) == 8, "toggle");
        LaneLayout t = new LaneLayout();
        t.set(100, 1, 40, 22, 0b0111, new int[]{1, 2, 1, 1}, HINTS, true);
        check(t.rows[0] == 0 && t.rows[1] == 0 && t.rows[2] == 0 && t.rows[3] == 1 && t.top[3] == 100 && t.at(110) == 3, "no room: folded groups take none");
        System.out.println("LaneLayoutTest ok: " + ok);
    }
}
