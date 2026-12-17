package com.example.autosubs;

/** Undo/redo history: redo restores what undo removed; a new edit clears redo. */
public class UndoRedoTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5_000_000;
        Project.clips.add(c);
        c.cues.add(new Cue(0, 1_000_000, "один"));

        Project.push();                       // before edit 1
        c.speed = 2f;
        Project.push();                       // before edit 2
        c.cues.add(new Cue(1_000_000, 2_000_000, "два"));
        check(!Project.canRedo(), "nothing to redo yet");

        check(Project.pop(), "undo edit 2");
        check(c.cues.size() == 1 && c.speed == 2f, "edit 2 undone");
        check(Project.canRedo(), "redo available");
        check(Project.pop(), "undo edit 1");
        check(c.speed == 1f, "edit 1 undone");

        check(Project.redo(), "redo edit 1");
        check(c.speed == 2f && c.cues.size() == 1, "edit 1 back");
        check(Project.redo(), "redo edit 2");
        check(c.cues.size() == 2 && "два".equals(c.cues.get(1).text), "edit 2 back");
        check(!Project.canRedo() && Project.canUndo(), "redo exhausted");

        Project.pop();                        // undo edit 2 again
        Project.push();                       // a new edit
        c.filter = 3;
        check(!Project.canRedo(), "new edit clears redo");
        Project.clearAll();
        check(!Project.canUndo() && !Project.canRedo(), "clear resets history");
        System.out.println("UndoRedoTest ok: " + ok);
    }
}
