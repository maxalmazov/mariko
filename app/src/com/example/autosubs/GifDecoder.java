package com.example.autosubs;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Небольшой декодер GIF (без Android-классов, чтобы проверять на компьютере). Кадры — ARGB, уже склеенные. */
public final class GifDecoder {
    public int width, height;
    public final List<int[]> frames = new ArrayList<>();
    public final List<Integer> delaysMs = new ArrayList<>();

    private byte[] d;
    private int pos;

    /** Получатель кадров по одному: кадр передаётся сразу после склейки, без накопления всех кадров в памяти. */
    public interface Sink {
        /** argb — общий буфер холста width×height; его нельзя хранить после возврата. */
        void frame(int[] argb, int width, int height, int delayMs) throws IOException;
    }

    /** Самая большая картинка, которую мы готовы раскладывать (16 Мп): защита от «GIF-бомб». */
    public static final int MAX_PIXELS = 4096 * 4096;

    /** Потоковое декодирование: в памяти одновременно только холст (и копия для disposal=3). */
    public static GifDecoder decode(File f, int maxFrames, Sink sink) throws IOException {
        byte[] b = readAll(f);
        GifDecoder g = new GifDecoder();
        g.sink = sink;
        g.run(b, maxFrames);
        return g;
    }

    private static byte[] readAll(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private Sink sink;
    /** Число кадров (при потоковом режиме frames остаётся пустым). */
    public int count;

    public static GifDecoder decode(File f, int maxFrames) throws IOException {
        byte[] b;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            b = bo.toByteArray();
        }
        GifDecoder g = new GifDecoder();
        g.run(b, maxFrames);
        return g;
    }

    private int u8() { return d[pos++] & 0xFF; }
    private int u16() { int v = (d[pos] & 0xFF) | ((d[pos + 1] & 0xFF) << 8); pos += 2; return v; }

    private void run(byte[] data, int maxFrames) throws IOException {
        d = data;
        if (d.length < 13 || d[0] != 'G' || d[1] != 'I' || d[2] != 'F') throw new IOException("не GIF");
        pos = 6;
        width = u16();
        height = u16();
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) throw new IOException("слишком большой GIF: " + width + "×" + height);
        int flags = u8();
        u8();   // фон
        u8();   // aspect
        int[] gct = null;
        if ((flags & 0x80) != 0) gct = palette(2 << (flags & 7));
        int[] canvas = new int[width * height];
        int[] prev = null;
        int delay = 100, transp = -1, disposal = 0;
        while (pos < d.length) {
            int blk = u8();
            if (blk == 0x3B) break;
            if (blk == 0x21) {
                int label = u8();
                if (label == 0xF9) {
                    u8();
                    int pf = u8();
                    delay = u16() * 10;
                    int ti = u8();
                    u8();
                    disposal = (pf >> 2) & 7;
                    transp = (pf & 1) != 0 ? ti : -1;
                } else {
                    skipBlocks();
                }
            } else if (blk == 0x2C) {
                int ix = u16(), iy = u16(), iw = u16(), ih = u16();
                int lf = u8();
                int[] pal = gct;
                if ((lf & 0x80) != 0) pal = palette(2 << (lf & 7));
                boolean interlace = (lf & 0x40) != 0;
                int minCode = u8();
                byte[] comp = readBlocks();
                byte[] px = lzw(comp, minCode, iw * ih);
                if (disposal == 3) prev = canvas.clone();
                int[] rowMap = rows(ih, interlace);
                for (int y = 0; y < ih; y++) {
                    int dy = iy + rowMap[y];
                    if (dy >= height) continue;
                    for (int x = 0; x < iw; x++) {
                        int dx = ix + x;
                        if (dx >= width) continue;
                        int ci = px[y * iw + x] & 0xFF;
                        if (ci == transp || pal == null || ci >= pal.length) continue;
                        canvas[dy * width + dx] = pal[ci];
                    }
                }
                int dl = Math.max(20, delay <= 10 ? 100 : delay);
                if (sink != null) {
                    sink.frame(canvas, width, height, dl);
                } else {
                    frames.add(canvas.clone());
                }
                delaysMs.add(dl);
                count++;
                if (count >= maxFrames) break;
                // подготовка к следующему кадру
                if (disposal == 2) {
                    for (int y = 0; y < ih; y++) {
                        int dy = iy + y;
                        if (dy >= height) continue;
                        for (int x = 0; x < iw; x++) if (ix + x < width) canvas[dy * width + ix + x] = 0;
                    }
                } else if (disposal == 3 && prev != null) {
                    canvas = prev;
                }
                disposal = 0;
                transp = -1;
            } else {
                break;
            }
        }
        if (count == 0) throw new IOException("в GIF нет кадров");
    }

    private int[] palette(int n) {
        int[] p = new int[n];
        for (int i = 0; i < n; i++) {
            p[i] = 0xFF000000 | (u8() << 16) | (u8() << 8) | u8();
        }
        return p;
    }

    private void skipBlocks() {
        int n;
        while (pos < d.length && (n = u8()) != 0) pos += n;
    }

    private byte[] readBlocks() {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int n;
        while (pos < d.length && (n = u8()) != 0) {
            bo.write(d, pos, Math.min(n, d.length - pos));
            pos += n;
        }
        return bo.toByteArray();
    }

    private static int[] rows(int h, boolean interlace) {
        int[] r = new int[h];
        if (!interlace) {
            for (int i = 0; i < h; i++) r[i] = i;
            return r;
        }
        int k = 0;
        int[][] pass = {{0, 8}, {4, 8}, {2, 4}, {1, 2}};
        for (int[] p : pass) for (int y = p[0]; y < h; y += p[1]) if (k < h) r[k++] = y;
        return r;
    }

    private static byte[] lzw(byte[] data, int minCode, int count) {
        byte[] out = new byte[count];
        int clear = 1 << minCode, eoi = clear + 1;
        int codeSize = minCode + 1, next = eoi + 1;
        short[] prefix = new short[4096];
        byte[] suffix = new byte[4096];
        byte[] stack = new byte[4097];
        int prevCode = -1, bits = 0, acc = 0, di = 0, o = 0;
        byte first = 0;
        for (int i = 0; i < clear; i++) suffix[i] = (byte) i;
        while (o < count) {
            while (bits < codeSize) {
                if (di >= data.length) return out;
                acc |= (data[di++] & 0xFF) << bits;
                bits += 8;
            }
            int code = acc & ((1 << codeSize) - 1);
            acc >>= codeSize;
            bits -= codeSize;
            if (code == clear) {
                codeSize = minCode + 1;
                next = eoi + 1;
                prevCode = -1;
                continue;
            }
            if (code == eoi) break;
            if (prevCode == -1) {
                if (code < clear) out[o++] = (byte) code;
                first = (byte) code;
                prevCode = code;
                continue;
            }
            int cur = code, sp = 0;
            if (code >= next) {
                stack[sp++] = first;
                cur = prevCode;
            }
            while (cur >= clear && sp < 4096) {
                stack[sp++] = suffix[cur];
                cur = prefix[cur];
            }
            first = (byte) cur;
            stack[sp++] = first;
            while (sp > 0 && o < count) out[o++] = stack[--sp];
            if (next < 4096) {
                prefix[next] = (short) prevCode;
                suffix[next] = first;
                next++;
                if (next == (1 << codeSize) && codeSize < 12) codeSize++;
            }
            prevCode = code;
        }
        return out;
    }
}
