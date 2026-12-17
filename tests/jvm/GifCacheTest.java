package com.example.autosubs;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/** GIF decoding (streaming, limits, failures) and the byte-budget cache used for GIFs. */
public class GifCacheTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Writes an animated GIF with the JDK encoder. */
    static File gif(int w, int h, int frames, int delayCs) throws IOException {
        File f = File.createTempFile("gif", ".gif");
        f.deleteOnExit();
        ImageWriter wr = ImageIO.getImageWritersByFormatName("gif").next();
        try (ImageOutputStream os = ImageIO.createImageOutputStream(f)) {
            wr.setOutput(os);
            wr.prepareWriteSequence(null);
            for (int i = 0; i < frames; i++) {
                BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) im.setRGB(x, y, (i * 40 % 256) << 16 | (x % 256) << 8);
                IIOMetadata md = wr.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(im), null);
                String fmt = md.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) md.getAsTree(fmt);
                IIOMetadataNode gce = new IIOMetadataNode("GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", String.valueOf(delayCs));
                gce.setAttribute("transparentColorIndex", "0");
                root.appendChild(gce);
                md.setFromTree(fmt, root);
                wr.writeToSequence(new IIOImage(im, null, md), null);
            }
            wr.endWriteSequence();
        }
        return f;
    }

    public static void main(String[] a) throws Exception {
        // 1. Streaming decode delivers every frame with its delay and keeps no frame list.
        File g = gif(64, 48, 12, 5);
        final int[] n = {0};
        final long[] total = {0};
        GifDecoder d = GifDecoder.decode(g, 90, (argb, w, h, delay) -> {
            check(w == 64 && h == 48, "frame size");
            check(argb.length == w * h, "buffer size");
            n[0]++;
            total[0] += delay;
        });
        check(n[0] == 12 && d.count == 12, "frame count " + n[0]);
        check(d.frames.isEmpty(), "streaming mode must not keep frames");
        check(total[0] == 12 * 50, "delays " + total[0]);

        // 2. Frame limit is respected.
        GifDecoder lim = GifDecoder.decode(gif(16, 16, 30, 3), 10, (argb, w, h, delay) -> { });
        check(lim.count == 10, "max frames " + lim.count);

        // 3. Large GIF decodes without holding all frames (peak = canvas).
        GifDecoder big = GifDecoder.decode(gif(1200, 900, 20, 4), 90, (argb, w, h, delay) -> { });
        check(big.count == 20, "large gif frames");

        // 4. Corrupt and oversized input fail with an exception, not a crash or hang.
        File bad = File.createTempFile("badgif", ".gif");
        bad.deleteOnExit();
        java.nio.file.Files.write(bad.toPath(), "GIF89a\u0001".getBytes("ISO-8859-1"));
        boolean failed = false;
        try { GifDecoder.decode(bad, 90, (x, w, h, dl) -> { }); } catch (IOException e) { failed = true; }
        check(failed, "truncated gif must fail");
        byte[] hdr = {'G', 'I', 'F', '8', '9', 'a', (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0};
        java.nio.file.Files.write(bad.toPath(), hdr);
        failed = false;
        try { GifDecoder.decode(bad, 90, (x, w, h, dl) -> { }); } catch (IOException e) { failed = e.getMessage().contains("большой"); }
        check(failed, "65535x65535 gif must be rejected before allocating");

        // 5. Budget cache: byte limit and entry limit, LRU order, evicted values returned.
        BudgetCache<String, long[]> c = new BudgetCache<>(3, 100, v -> v[0]);
        check(c.put("a", new long[]{40}).isEmpty(), "a fits");
        check(c.put("b", new long[]{40}).isEmpty(), "b fits");
        c.get("a");                                   // a is now most recent
        List<long[]> ev = c.put("c", new long[]{40}); // 120 > 100 -> evict LRU (b)
        check(ev.size() == 1 && !c.contains("b") && c.contains("a") && c.contains("c"), "byte budget LRU eviction");
        check(c.bytes() == 80, "bytes " + c.bytes());
        c.put("d", new long[]{1});
        c.put("e", new long[]{1});
        check(c.size() <= 3, "entry limit " + c.size());
        BudgetCache<String, long[]> one = new BudgetCache<>(5, 10, v -> v[0]);
        one.put("huge", new long[]{50});
        check(one.contains("huge"), "single oversized entry is kept (it is in use)");
        check(c.trimToFraction(0f).size() > 0 && c.size() == 0 && c.bytes() == 0, "trim to zero clears");

        // 6. Concurrent access keeps the accounting consistent.
        BudgetCache<Integer, long[]> cc = new BudgetCache<>(50, 1000, v -> v[0]);
        ExecutorService ex = Executors.newFixedThreadPool(8);
        List<Future<?>> fs = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            final int base = t;
            fs.add(ex.submit(() -> { for (int i = 0; i < 2000; i++) { cc.put((base * 7 + i) % 120, new long[]{10 + i % 30}); cc.get(i % 120); } }));
        }
        for (Future<?> f : fs) f.get();
        ex.shutdown();
        check(cc.bytes() <= 1000 && cc.size() <= 50, "budget holds under concurrency: " + cc.bytes() + "/" + cc.size());
        System.out.println("GifCacheTest ok: " + ok);
    }
}
