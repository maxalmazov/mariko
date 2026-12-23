package com.example.autosubs;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** The limit of the waveform folder. */
public class DiskTrimTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final long NOW = 1_800_000_000_000L, DAY = 86_400_000L;

    static List<String> run(long max, String... f) {
        List<DiskTrim.Item> l = new ArrayList<>();
        for (String s : f) { String[] p = s.split(" "); l.add(new DiskTrim.Item(p[0], Long.parseLong(p[1]), NOW - Long.parseLong(p[2]) * DAY)); }
        List<String> v = DiskTrim.victims(l, new HashSet<>(Arrays.asList("open1", "open2")), NOW, max);
        Collections.sort(v);
        return v;
    }

    public static void main(String[] a) throws Exception {
        check(run(100, "a 50 1", "b 50 2").isEmpty(), "everything fits");
        check(run(100, "a 50 1", "b 40 5", "c 30 9").equals(Arrays.asList("c")), "the one used longest ago goes");
        check(run(100, "open1 90 300", "open2 90 200", "a 5 0").equals(Arrays.asList("a")), "the open project stays, however old and large");
        check(run(100, "open1 60 0", "a 30 1", "b 30 2").equals(Arrays.asList("b")), "and its size counts");
        check(run(1000, "a 1 89", "b 1 91").equals(Arrays.asList("b")), "unused for three months");
        check(run(1000, "x.tmp 5 0", "y.tmp 5 2", "beats_1_2.bin 5 0", "beats2_1_2.bin 5 0").equals(Arrays.asList("beats_1_2.bin", "y.tmp")), "leftovers, and the old format");
        File d = Files.createTempDirectory("wave").toFile();
        File old = new File(d, "w1_1.bin"), open = new File(d, "w2_2.bin"), fresh = new File(d, "w3_3.bin");
        for (File f : new File[]{old, open, fresh}) Files.write(f.toPath(), new byte[10]);
        old.setLastModified(System.currentTimeMillis() - 100 * DAY);
        open.setLastModified(System.currentTimeMillis() - 100 * DAY);
        DiskTrim.run(d, new HashSet<>(Arrays.asList("w2_2.bin")));
        check(!old.exists() && open.exists() && fresh.exists(), "on a real folder");
        check(!Waveform.fileName("content://a").equals(BeatStore.fileName("content://a")), "two files for one track");
        System.out.println("DiskTrimTest ok: " + ok);
    }
}
