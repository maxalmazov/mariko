package com.example.autosubs;

/** Volume keyframes shared by preview and export. */
public class VolumeKeysTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] args) {
        AudioItem a = new AudioItem();
        check(!a.hasKeys() && near(AudioItem.keyGain(a.kfT, a.kfV, 5_000_000), 1f), "no keys is full volume");
        a.setKey(2_000_000, 100, 150_000);
        a.setKey(4_000_000, 20, 150_000);
        a.setKey(1_000_000, 50, 150_000);   // inserted out of order
        check(a.kfT.length == 3 && a.kfT[0] == 1_000_000 && a.kfT[2] == 4_000_000, "keys kept sorted");
        check(near(AudioItem.keyGain(a.kfT, a.kfV, 0), 0.5f), "before first key holds first value");
        check(near(AudioItem.keyGain(a.kfT, a.kfV, 1_500_000), 0.75f), "linear between keys");
        check(near(AudioItem.keyGain(a.kfT, a.kfV, 3_000_000), 0.6f), "linear on falling segment");
        check(near(AudioItem.keyGain(a.kfT, a.kfV, 9_000_000), 0.2f), "after last key holds last value");
        a.setKey(2_100_000, 80, 150_000);   // within tolerance: edits existing
        check(a.kfT.length == 3 && a.kfV[1] == 80, "nearby key is edited, not duplicated");
        a.setKey(3_000_000, 250, 150_000);
        check(a.kfV[2] == 100, "value clamped to 100");
        check(a.keyNear(3_050_000, 150_000) == 2 && a.keyNear(3_500_000, 150_000) == -1, "keyNear honours tolerance");
        a.removeKey(0);
        check(a.kfT.length == 3 && a.kfT[0] == 2_000_000, "remove first key");
        AudioItem c = a.copy();
        a.setKey(0, 0, 150_000);
        check(c.kfT.length == 3, "copy is independent (undo snapshot)");
        AudioItem r = new AudioItem();
        r.restore(c);
        check(r.kfT.length == 3 && r.kfV[0] == 80, "restore brings keys back");
        // video sound keys live on Project and follow undo/redo
        Project.clearAll();
        Project.videoSound.setKey(1_000_000, 40, 150_000);
        Project.push();
        Project.videoSound.setKey(3_000_000, 10, 150_000);
        check(Project.videoSound.kfT.length == 2, "video key added");
        check(Project.pop() && Project.videoSound.kfT.length == 1 && Project.videoSound.kfV[0] == 40, "undo restores video keys");
        check(Project.redo() && Project.videoSound.kfT.length == 2, "redo brings video key back");
        check(Project.videoSound.endUs(5_000_000) == 5_000_000, "video sound spans the whole timeline");
        Project.clearAll();
        check(!Project.videoSound.hasKeys(), "clearAll drops video keys");
        System.out.println("VolumeKeysTest ok: " + ok);
    }
}
