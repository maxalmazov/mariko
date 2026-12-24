package com.example.autosubs;

/** Heights of the main screen (docs/design.md, sections 2 and 4). */
public class PanelRoomTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** dp of a lane layout with only the subtitle lane under the parts, timeline of the given size. */
    static int timeline(int size, int lanes, boolean tight) {
        if (tight) return Math.round(22 + 4 + 52 * 0.72f + 6 + 32 + 3);   // compact, only the lane of the selected window
        float s = new float[]{0.72f, 1, 1.4f}[size];
        return Math.round(22 + 4 + 52 * s + 6 + 28 * Math.max(0.85f, s) + 6 + lanes * 28 + 3);
    }

    public static void main(String[] a) {
        int video = PanelRoom.VIDEO, least = PanelRoom.CONTENT, head = PanelHost.HEAD;
        check(PanelRoom.content(900, 0, 0, head, 1, video, least) == Math.round(900 * 0.38f) - head, "before the first layout: its share");
        for (int full : new int[]{640, 740, 800, 891, 915, 960}) for (int bars : new int[]{40, 72}) for (int size = 0; size < 3; size++) for (int lanes = 0; lanes < 5; lanes++) {
            int room = full - bars, used = TopBar.HEIGHT + ControlsBar.HEIGHT + 20 + timeline(size, lanes, full < PanelRoom.SHORT) + ToolTabs.COMPACT + head + 6;
            int c = PanelRoom.content(full, room, used, head, size, video, least), stage = room - used - c;
            check(c + head <= Math.round(full * PanelRoom.SHARE[size]) || c == least, "never more than its share");
            check(stage >= video || c == least, full + " dp: the video keeps " + stage);
        }
        // the smallest screen with the ordinary timeline and three system buttons: other lanes are folded
        int used = TopBar.HEIGHT + ControlsBar.HEIGHT + 20 + timeline(1, 0, true) + ToolTabs.COMPACT + head + 6;
        int c = PanelRoom.content(640, 640 - 72, used, head, 1, video, least);
        check(568 - used - c >= video, "the smallest screen: the video still keeps its height");
        System.out.println("360 x 640: the content of the panel gets " + c + " dp, the video " + (568 - used - c));
        int all = (1 << LaneLayout.COUNT) - 1;
        check(PanelRoom.folded(5, false, true, 1) == 5 && PanelRoom.folded(5, true, false, 1) == 5, "a large screen or no panel: as the user set it");
        check(PanelRoom.folded(0, true, true, LaneLayout.AUDIO) == (all & ~(1 << LaneLayout.AUDIO)), "only the lane of the selected object is open");
        check(PanelRoom.folded(0, true, true, -1) == all, "nothing selected: all of them step aside");
        System.out.println("PanelRoomTest ok: " + ok);
    }
}
