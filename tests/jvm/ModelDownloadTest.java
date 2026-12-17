package com.example.autosubs;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Resume decisions for HTTP 200/206/416 and safe extraction of custom Vosk model archives. */
public class ModelDownloadTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static byte[] zip(String... namesAndData) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bo)) {
            for (int i = 0; i < namesAndData.length; i += 2) {
                z.putNextEntry(new ZipEntry(namesAndData[i]));
                z.write(namesAndData[i + 1].getBytes("UTF-8"));
                z.closeEntry();
            }
        }
        return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        // HTTP 200: server ignored Range -> start from zero (never append a full body to the .part).
        check(ModelStore.decide(200, 0, null) == ModelStore.RESTART, "200 fresh");
        check(ModelStore.decide(200, 5000, null) == ModelStore.RESTART, "200 with partial -> restart");
        // HTTP 206: resume only when the server continues from exactly our byte.
        check(ModelStore.decide(206, 5000, "bytes 5000-9999/10000") == ModelStore.RESUME, "206 matching");
        check(ModelStore.decide(206, 5000, "bytes 0-9999/10000") == ModelStore.RESTART, "206 from wrong offset -> no duplicate bytes");
        check(ModelStore.decide(206, 5000, null) == ModelStore.RESTART, "206 without Content-Range");
        check(ModelStore.decide(206, 0, "bytes 0-9/10") == ModelStore.RESTART, "206 with nothing local");
        // HTTP 416: complete only if the server's total equals what we have.
        check(ModelStore.decide(416, 10000, "bytes */10000") == ModelStore.COMPLETE, "416 already complete");
        check(ModelStore.decide(416, 12000, "bytes */10000") == ModelStore.RESTART, "416 with oversized .part -> corrupted, restart");
        check(ModelStore.decide(416, 10000, null) == ModelStore.RESTART, "416 unconfirmed -> restart");
        check(ModelStore.decide(500, 10, null) == ModelStore.FAIL, "server error");
        check(ModelStore.decide(404, 0, null) == ModelStore.FAIL, "not found");
        check(ModelStore.rangeStart("bytes 100-199/1000") == 100 && ModelStore.rangeTotal("bytes 100-199/1000") == 1000, "parse");
        check(ModelStore.rangeTotal("bytes 0-1/*") == -1 && ModelStore.rangeStart("garbage") == -1, "parse unknown");

        // ZIP: normal model extracts.
        File root = Files.createTempDirectory("model").toFile();
        int n = SpeechEngine.unzipSafely(new ByteArrayInputStream(zip("m/am/final.mdl", "x", "m/conf/model.conf", "y")), root, null);
        check(n == 2 && new File(root, "m/am/final.mdl").isFile(), "normal archive");
        // ZIP slip: '../' and absolute paths are rejected, nothing written outside.
        File root2 = Files.createTempDirectory("model").toFile();
        File outside = new File(root2.getParentFile(), "evil-" + System.nanoTime() + ".txt");
        boolean rejected = false;
        try {
            SpeechEngine.unzipSafely(new ByteArrayInputStream(zip("../" + outside.getName(), "pwned")), root2, null);
        } catch (IOException e) { rejected = true; }
        check(rejected && !outside.exists(), "zip slip rejected");
        rejected = false;
        try {
            SpeechEngine.unzipSafely(new ByteArrayInputStream(zip("a/../../x.txt", "pwned")), root2, null);
        } catch (IOException e) { rejected = true; }
        check(rejected, "nested traversal rejected");
        System.out.println("ModelDownloadTest ok: " + ok);
    }
}
