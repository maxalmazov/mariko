package com.example.autosubs;

import java.io.File;
import java.nio.file.Files;

/** Draft files are replaced atomically: a crash mid-write never leaves a truncated draft. */
public class DraftWriteTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("drafts").toFile();
        File dst = new File(dir, "p1.json");

        // 1. First save creates the file.
        Drafts.writeAtomically(dst, "{\"v\":1,\"n\":1}".getBytes("UTF-8"));
        check(new String(Files.readAllBytes(dst.toPath()), "UTF-8").equals("{\"v\":1,\"n\":1}"), "first write");

        // 2. Repeated autosave replaces the content and leaves no temp files.
        StringBuilder big = new StringBuilder("{\"cues\":[");
        for (int i = 0; i < 20000; i++) big.append(i == 0 ? "" : ",").append("{\"t\":\"слово ").append(i).append("\"}");
        big.append("]}");
        for (int i = 0; i < 20; i++) Drafts.writeAtomically(dst, (i == 19 ? big.toString() : "{\"n\":" + i + "}").getBytes("UTF-8"));
        check(new String(Files.readAllBytes(dst.toPath()), "UTF-8").equals(big.toString()), "large project saved intact");
        check(dir.listFiles().length == 1, "no leftover temp files: " + dir.list().length);

        // 3. Simulated process death during a write: a half-written temp file exists,
        //    the real draft is still the previous complete version, and the next save cleans up.
        File tmp = new File(dir, "p1.json.tmp");
        Files.write(tmp.toPath(), "{\"trunc".getBytes("UTF-8"));
        check(new String(Files.readAllBytes(dst.toPath()), "UTF-8").equals(big.toString()), "draft not corrupted by a crash");
        Drafts.writeAtomically(dst, "{\"n\":99}".getBytes("UTF-8"));
        check(!tmp.exists() && new String(Files.readAllBytes(dst.toPath()), "UTF-8").equals("{\"n\":99}"), "next save recovers");

        // 4. Write failure (read-only folder) throws and keeps the old draft.
        File ro = Files.createTempDirectory("ro").toFile();
        File d2 = new File(ro, "p2.json");
        Drafts.writeAtomically(d2, "{\"old\":1}".getBytes("UTF-8"));
        ro.setWritable(false);
        boolean failed = false;
        try { Drafts.writeAtomically(d2, "{\"new\":1}".getBytes("UTF-8")); } catch (java.io.IOException e) { failed = true; }
        ro.setWritable(true);
        // root ignores permissions; only assert when the failure was actually provoked
        if (failed) check(new String(Files.readAllBytes(d2.toPath()), "UTF-8").equals("{\"old\":1}"), "old draft kept on failure");
        System.out.println("DraftWriteTest ok: " + ok);
    }
}
