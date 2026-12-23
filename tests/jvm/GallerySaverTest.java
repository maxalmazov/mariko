package com.example.autosubs;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** Gallery saving: where it is offered and the copy step (MediaStore itself needs a device). */
public class GallerySaverTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    interface Run { void go() throws Exception; }

    static boolean fails(Run r) {
        try { r.go(); return false; } catch (Exception e) { return true; }
    }

    public static void main(String[] args) throws Exception {
        check(!GallerySaver.available(24) && !GallerySaver.available(28), "Android 7-9 keep the file picker");
        check(GallerySaver.available(29) && GallerySaver.available(35), "Android 10+ saves to the gallery");
        byte[] data = new byte[200_000];
        new java.util.Random(1).nextBytes(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        float[] last = {-1};
        GallerySaver.copy(new ByteArrayInputStream(data), out, data.length, new Cancel(), f -> {
            check(f > last[0] && f <= 1f, "progress grows");
            last[0] = f;
        });
        check(java.util.Arrays.equals(out.toByteArray(), data) && last[0] == 1f, "same bytes, progress ends at 1");
        check(fails(() -> GallerySaver.copy(new ByteArrayInputStream(data), new ByteArrayOutputStream(), data.length + 1, new Cancel(), null)), "a short copy is an error");
        check(fails(() -> GallerySaver.copy(new ByteArrayInputStream(data), null, data.length, new Cancel(), null)), "no access is an error");
        Cancel c = new Cancel();
        c.flag = true;
        ByteArrayOutputStream none = new ByteArrayOutputStream();
        check(fails(() -> GallerySaver.copy(new ByteArrayInputStream(data), none, data.length, c, null)) && none.size() == 0, "cancel stops the copy");
        System.out.println("GallerySaverTest ok: " + ok);
    }
}
