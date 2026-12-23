package com.example.autosubs;

/** Volume of one video part: undo, one step per slider move, split, copy and the preview gain. */
public class ClipVolumeTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] args) {
        Project.clearAll();
        Clip a = new Clip(), b = new Clip();
        a.durationUs = b.durationUs = 4_000_000;
        Project.clips.add(a);
        Project.clips.add(b);
        Project.beginGesture();
        for (int v = 99; v >= 30; v--) { Project.gestureStep(); b.volPct = v; }
        Project.endGesture();
        check(a.volPct == 100 && b.volPct == 30, "only one part changes");
        check(Project.pop() && b.volPct == 100 && !Project.canUndo(), "one move, one step");
        check(Project.redo() && b.volPct == 30, "redo");
        Project.clearUndo();
        Project.beginGesture();
        Project.gestureStep(); b.volPct = 50;
        Project.gestureStep(); b.volPct = 30;
        Project.endGesture();
        check(!Project.canUndo(), "back to the start adds no step");
        check(b.duplicate().volPct == 30 && b.splitAt(2_000_000).volPct == 30 && b.volPct == 30, "copy and split keep it");
        check(PlayerController.videoGain(1f, 0.3f, 1f) == 0.3f && Math.abs(PlayerController.videoGain(0.5f, 0.5f, 0.5f) - 0.125f) < 1e-6, "volumes multiply");
        check(PlayerController.videoGain(2f, 0.5f, 1f) == 1f && PlayerController.videoGain(2f, 1f, 1f) == 1f, "preview cannot exceed 100 %");
        Project.clearAll();
        System.out.println("ClipVolumeTest ok: " + ok);
    }
}
