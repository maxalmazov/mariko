package com.example.autosubs;

/** Heights of the main screen (docs/design.md, sections 2 and 4). */
public class PanelRoomTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** dp of a timeline of the given size with the subtitle lane and some more. */
    static int timeline(int size, int lanes) {
        float s = new float[]{0.72f, 1, 1.4f}[size];
        return Math.round(22 + 4 + 52 * s + 6 + 28 * Math.max(0.85f, s) + 6 + lanes * 28 + 3);
    }

    public static void main(String[] a) {
        int video = PanelRoom.VIDEO, least = PanelRoom.CONTENT, head = PanelHost.HEAD, fixed = TopBar.HEIGHT + ControlsBar.HEIGHT + TimelineOptions.GRIP + ToolTabs.COMPACT + 6;
        check(PanelRoom.content(900, 0, 0, head, PanelRoom.TIMELINE, video, least) == Math.round(900 * 0.38f) - head, "before the first layout: its share");
        check(timeline(1, 1) <= PanelRoom.TIMELINE + 1, "the ordinary timeline: " + timeline(1, 1));
        for (int full : new int[]{640, 740, 800, 832, 891, 915, 960}) for (int bars : new int[]{40, 72}) {
            int room = full - bars, c = PanelRoom.content(full, room, fixed, head, PanelRoom.TIMELINE, video, least), before = 9999;
            check(c + head <= Math.round(full * PanelRoom.SHARE) || c == least, "never more than its share");
            for (int size = 0; size < 3; size++) {   // the panel stays, a larger timeline takes from the video
                int stage = room - fixed - head - c - timeline(size, 1);
                check(stage < before, full + " dp, size " + size + ": the video " + stage + " after " + before);
                before = stage;
                if (size == 1) check(stage >= video - 1 || c == least, full + " dp: the video keeps " + stage);
            }
        }
        int all = (1 << LaneLayout.COUNT) - 1;
        check(PanelRoom.only(LaneLayout.AUDIO) == (all & ~(1 << LaneLayout.AUDIO)) && PanelRoom.only(-1) == all, "only the lane of the edited object");
        System.out.println("PanelRoomTest ok: " + ok);
    }
}
