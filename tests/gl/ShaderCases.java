package com.example.autosubs;

import android.opengl.GLES20;

import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes cases for the browser: the app's real shader sources, the uniforms its real code sets, a test picture,
 * and the pixels the CPU code expects. run.sh draws them with WebGL and compares.
 */
public class ShaderCases {
    static final int S = 96;                       // the source picture is 96 x 60, crops fall on whole pixels
    static PrintStream out;
    static boolean first = true;

    static int[] picture(int w, int h) {
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int r = x * 255 / (w - 1), g = y * 255 / (h - 1), b = (x * 3 + y * 5) % 256;
            if ((x / 12 + y / 12) % 3 == 0) { r = g = b = (x + y) * 255 / (w + h - 2); }
            if ((x / 12 + y / 12) % 7 == 1) { r = 10; g = 170 + x % 12; b = 60; }      // green screen
            p[y * w + x] = 0xFF000000 | r << 16 | g << 8 | b;
        }
        return p;
    }

    /** Clockwise, as the player shows a video with this rotation. */
    static int[] turn(int[] p, int w, int h, int rot) {
        for (int k = 0; k < rot / 90; k++) {
            int[] q = new int[p.length];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) q[x * h + (h - 1 - y)] = p[y * w + x];
            p = q;
            int t = w; w = h; h = t;
        }
        return p;
    }

    static int[] crop(int[] p, int w, int x0, int y0, int cw, int ch) {
        int[] q = new int[cw * ch];
        for (int y = 0; y < ch; y++) System.arraycopy(p, (y0 + y) * w + x0, q, y * cw, cw);
        return q;
    }

    static int[] overBlack(int[] p) {
        int[] q = p.clone();
        for (int i = 0; i < q.length; i++) {
            float a = (q[i] >>> 24) / 255f;
            q[i] = 0xFF000000 | Math.round((q[i] >> 16 & 255) * a) << 16 | Math.round((q[i] >> 8 & 255) * a) << 8 | Math.round((q[i] & 255) * a);
        }
        return q;
    }

    static float[] mul(float[] a, float[] b) {     // column-major, a * b
        float[] r = new float[16];
        for (int c = 0; c < 4; c++) for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) r[c * 4 + i] += a[k * 4 + i] * b[c * 4 + k];
        return r;
    }

    static float[] scale(float x, float y) { return new float[]{x, 0, 0, 0, 0, y, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}; }
    static float[] move(float x, float y) { return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, 0, 1}; }
    static float[] rotate(float deg) {             // counter-clockwise, y up, like android.opengl.Matrix
        float c = (float) Math.cos(Math.toRadians(deg)), s = (float) Math.sin(Math.toRadians(deg));
        return new float[]{c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /** VideoExporter.renderClip: the raw frame goes into a W x H picture. */
    static float[] mvp(Clip c, float W, float H, float s) { return mvp(c, c.cropL, c.cropT, c.cropR, c.cropB, W, H, s); }

    /** VideoExporter.place. */
    static float[] mvp(Clip c, float l, float t, float r, float b, float W, float H, float s) {
        float du = ((l + r) / 2 - 0.5f) * c.dispW(), dv = ((t + b) / 2 - 0.5f) * c.dispH();
        return mul(mul(mul(scale(2 / W, 2 / H), move(-du * s, dv * s)), rotate(-c.rot)), scale(s * c.rawW / 2f, s * c.rawH / 2f));
    }

    static String arr(int[] a) { return Arrays.toString(a).replace(" ", ""); }
    static String arr(float[] a) { return Arrays.toString(a).replace(" ", ""); }

    static void emit(String name, String prog, boolean topFirst, int[] tex, int tw, int th, int W, int H, float[] mvp, float[] texM, int[] want) {
        StringBuilder u = new StringBuilder();
        for (Map.Entry<String, float[]> e : GLES20.SET.entrySet()) u.append(u.length() > 0 ? "," : "").append('"').append(e.getKey()).append("\":").append(arr(e.getValue()));
        out.print((first ? "" : ",\n") + "{\"name\":\"" + name + "\",\"prog\":\"" + prog + "\",\"topFirst\":" + topFirst + ",\"tw\":" + tw + ",\"th\":" + th + ",\"w\":" + W + ",\"h\":" + H
                + ",\"mvp\":" + arr(mvp) + ",\"texM\":" + arr(texM) + ",\"u\":{" + u + "},\"tex\":" + arr(tex) + ",\"want\":" + arr(want) + "}");
        first = false;
        GLES20.SET.clear();
    }

    static List<Mask> masks() {
        List<Mask> l = new ArrayList<>();
        l.add(new Mask());
        for (int k = Mask.RECT; k <= Mask.LINEAR; k++) for (float rot : new float[]{0, 35, -120}) for (float f : new float[]{0, 0.05f, 0.4f}) for (int inv = 0; inv < 2; inv++) {
            Mask m = new Mask();
            m.kind = k; m.rot = rot; m.feather = f; m.invert = inv == 1;
            if (rot != 0) { m.cx = 0.35f; m.cy = 0.6f; m.w = 0.8f; m.h = 0.3f; }
            l.add(m);
        }
        return l;
    }

    static final float[] ID = scale(1, 1);

    static void video() {
        LookUniforms u = new LookUniforms(0);
        int[] src = picture(S, 60);
        int[][] adj = {{0, 0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 100, 100}, {0, 0, 0, 0, 0, -100, -100}, {20, 30, -20, 40, -10, 70, -60}, {-30, 0, 50, 0, 0, 0, 0}};
        int n = 0;
        for (int rot : new int[]{0, 90, 180, 270}) for (boolean cropped : new boolean[]{false, true}) for (Mask m : masks()) {
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60; c.rot = rot;
            if (cropped) c.setCrop(0.25f, 1 / 12f, 0.75f, 11 / 12f);
            c.mask = m;
            c.adj = adj[n % adj.length];
            c.filter = n % 4 == 0 ? 0 : n % 19;
            c.filterPct = n % 3 == 0 ? 100 : 60;
            n++;
            int dw = c.dispW(), dh = c.dispH(), x0 = Math.round(c.cropL * dw), y0 = Math.round(c.cropT * dh), W = c.effW(), H = c.effH();
            int[] want = crop(turn(src, S, 60, rot), dw, x0, y0, W, H);
            Tone.apply(want, c.filter, c.filterPct, c.adj);
            m.apply(want, W, H);
            u.set(c.filter, c.filterPct, c.adj, S, 60);
            u.mask(m, Mask.video(c.rawW, c.rawH, c.rot, c.cropL, c.cropT, c.cropR, c.cropB, 1f, false));
            emit("video rot " + rot + (cropped ? " cropped" : "") + " mask " + m.kind + "/" + m.rot + "/" + m.feather + "/" + m.invert + " filter " + c.filter + " adj " + Arrays.toString(c.adj),
                    "video", false, src, S, 60, W, H, mvp(c, W, H, 1f), ID, overBlack(want));
        }
        // the preview window: the whole turned picture, only the crop is shown
        for (Mask m : masks()) {
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60;
            c.setCrop(0.25f, 1 / 12f, 0.75f, 11 / 12f);
            int[] want = crop(src, S, 24, 5, 48, 50);
            m.apply(want, 48, 50);
            int[] whole = new int[S * 60];         // outside the crop nobody looks: 0 means "do not compare"
            int[] w = overBlack(want);
            for (int y = 0; y < 50; y++) System.arraycopy(w, y * 48, whole, (y + 5) * S + 24, 48);
            u.set(0, 100, c.adj, S, 60);
            u.mask(m, Mask.video(S, 60, 0, c.cropL, c.cropT, c.cropR, c.cropB, 1f, false));
            emit("preview window mask " + m.kind + "/" + m.rot + "/" + m.feather + "/" + m.invert, "video", false, src, S, 60, S, 60, ID, ID, whole);
        }
    }

    static final int[][] MOVE_ADJ = {{0, 0, 0, 0, 0, 0, 0}, {20, 30, -20, 40, -10, 70, -60}};

    /** x0, y0, w, h of the turned source, drawn z times larger; export and the preview window must both give this. */
    static int[] seen(Clip c, int[] src, int x0, int y0, int w, int h, int z) {
        int[] p = crop(turn(src, S, 60, c.rot), c.dispW(), x0, y0, w, h), q = new int[w * z * h * z];
        for (int y = 0; y < h * z; y++) for (int x = 0; x < w * z; x++) q[y * w * z + x] = p[y / z * w + x / z];
        Tone.apply(q, c.filter, c.filterPct, c.adj);
        c.mask.apply(q, w * z, h * z);
        return overBlack(q);
    }

    static void both(String name, Clip c, double[] r, int[] want, int W, int H, float s, int[] src) {
        LookUniforms u = new LookUniforms(0);
        float l = (float) r[0], t = (float) r[1], rr = (float) r[2], b = (float) r[3];
        u.set(c.filter, c.filterPct, c.adj, S, 60);
        u.mask(c.mask, Mask.video(c.rawW, c.rawH, c.rot, l, t, rr, b, s, false));
        emit(name + " export", "video", false, src, S, 60, W, H, mvp(c, l, t, rr, b, W, H, s), ID, want);
        // the player gives the preview an already turned picture
        float[] m = new float[16];
        MovingFrame.fill(r, m);
        u.set(c.filter, c.filterPct, c.adj, S, 60);
        u.mask(c.mask, GlPreview.windowPlace(r, W, H));
        emit(name + " preview", "video", false, turn(src, S, 60, c.rot), c.dispW(), c.dispH(), W, H, m, ID, want);
    }

    /** A moving frame: moved and enlarged as stabilization does it, and a real 9:16 window that follows a face. */
    static void moving() {
        int[] src = picture(S, 60);
        int n = 0;
        for (int rot : new int[]{0, 90, 180, 270}) for (Mask mask : masks()) {
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60; c.rot = rot;
            c.mask = mask;
            c.adj = MOVE_ADJ[n % 2];
            c.filter = n % 3 == 0 ? 8 : 0;
            c.filterPct = 70;
            int dw = c.dispW(), dh = c.dispH(), x0 = 3 + n % 7, y0 = 2 + n % 5, w = dw / 2, h = dh / 2;
            n++;
            both("moved x2 rot " + rot + " mask " + mask.kind + "/" + mask.rot + "/" + mask.feather + "/" + mask.invert, c,
                    new double[]{x0 / (double) dw, y0 / (double) dh, (x0 + w) / (double) dw, (y0 + h) / (double) dh}, seen(c, src, x0, y0, w, h, 2), w * 2, h * 2, 2, src);
        }
        for (Mask mask : masks()) for (int face : new int[]{2, 5, 8}) {
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60;
            c.mask = mask;
            c.framing.follow = true;
            int fx = face * 1000 - (face * 1000) % 625;      // on a whole pixel of 96
            c.framing.faces = new FaceTrack(new long[]{0}, new int[][]{{fx - 1000, 3000, 2000, 3000}});
            MovingFrame m = MovingFrame.of(c, 0.5);
            double[] r = m.at(0);
            int x0 = (int) Math.round(r[0] * S);
            if (Math.abs(r[0] * S - x0) > 1e-6 || Math.round(m.w) != 30 || Math.round(m.h) != 60) throw new AssertionError(java.util.Arrays.toString(r) + " " + m.w);
            both("following a face at " + face + " mask " + mask.kind + "/" + mask.rot + "/" + mask.feather + "/" + mask.invert, c, r, seen(c, src, x0, 0, 30, 60, 1), 30, 60, 1, src);
        }
    }

    /** Zoom x2: alone, inside a crop, and inside the 9:16 window that follows a face. */
    static void zoomed() {
        int[] src = picture(S, 60);
        int n = 0;
        for (int rot : new int[]{0, 90, 180, 270}) for (int how = 0; how < 3; how++) for (Mask mask : masks()) {
            if (how == 2 && rot % 180 != 0) continue;
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60; c.rot = rot;
            c.mask = mask;
            c.adj = MOVE_ADJ[n % 2];
            c.filter = n % 3 == 0 ? 8 : 0;
            c.filterPct = 70;
            int dw = c.dispW(), dh = c.dispH(), x0 = 0, y0 = 0, w = dw, h = dh;
            if (how == 1) {
                x0 = dw / 4; y0 = dh / 4; w = dw / 2; h = dh / 2;
                c.setCrop(0.25f, 0.25f, 0.75f, 0.75f);
            } else if (how == 2) {
                c.framing.follow = true;
                c.framing.faces = new FaceTrack(new long[]{0}, new int[][]{{4000, 3000, 2000, 3000}});
                x0 = 33; w = 30;
            }
            int dx = 2 + n % 5, dy = 1 + n % 7;      // the zoom shows a half of it, moved by whole pixels
            n++;
            c.zoomKeys = new ZoomKey[]{new ZoomKey(0, 2, (dx + w / 4.0) / w, (dy + h / 4.0) / h, ZoomKey.WHOLE_WAY, false)};
            MovingFrame m = MovingFrame.of(c, how == 2 ? 0.5 : 1.6);
            double[] r = m.at(0);
            if (Math.abs(r[0] * dw - x0 - dx) > 1e-4 || Math.abs(r[1] * dh - y0 - dy) > 1e-4 || Math.abs(m.enlarged(r) - 2) > 1e-6 || Math.round(m.w) != w || Math.round(m.h) != h)
                throw new AssertionError("zoom " + how + " rot " + rot + " " + Arrays.toString(r) + " " + m.w + "x" + m.h);
            both("zoom " + how + " rot " + rot + " mask " + mask.kind + "/" + mask.rot + "/" + mask.feather + "/" + mask.invert, c, r,
                    seen(c, src, x0 + dx, y0 + dy, w / 2, h / 2, 2), w / 2 * 2, h / 2 * 2, 2, src);
        }
    }

    /** StyleShot: rows come out upside down, because glReadPixels gives the lowest one first. */
    static void windowStyle() {
        LookUniforms u = new LookUniforms(0);
        int[] src = picture(S, 60), p = src.clone(), want = new int[p.length];
        int[] adj = {10, 20, 30, -20, 15, 60, 50};
        Tone.apply(p, 8, 80, adj);
        for (int y = 0; y < 60; y++) System.arraycopy(p, y * S, want, (59 - y) * S, S);
        u.set(8, 80, adj, S, 60);
        u.mask(new Mask(), null);
        emit("window style", "photo", true, src, S, 60, S, 60, StyleShot.corner(1, 1), Filters.stillTex(0, 0, 1, 1), want);
    }

    static void photo() {
        LookUniforms u = new LookUniforms(0);
        int[] src = picture(S, 60);
        for (boolean fill : new boolean[]{false, true}) for (Mask m : masks()) {
            Clip c = PhotoMotion.part(android.net.Uri.parse("file:///a"), "a", S, 60);
            c.photoMotion = PhotoMotion.NONE;
            c.photoFill = fill;
            c.mask = m;
            c.adj = new int[]{0, 0, 0, 0, 0, 50, 80};
            int W = fill ? 60 : S, H = fill ? 60 : 80;
            float[] at = new float[8];
            PhotoMotion.place(c, 0, W, H, at);
            int[] p = src.clone(), want = new int[W * H];
            Tone.apply(p, 0, 100, c.adj);
            m.apply(p, S, 60);                      // the mask belongs to the whole picture, also when it is wider than the frame
            p = overBlack(p);
            float[] r = Mask.picture(c, W, H);
            Arrays.fill(want, 0xFF000000);
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                int sx = x - Math.round(r[0]), sy = y - Math.round(r[1]);
                if (sx >= 0 && sy >= 0 && sx < S && sy < 60) want[y * W + x] = p[sy * S + sx];
            }
            u.set(0, 100, c.adj, S, 60);
            u.mask(m, Mask.photo(c, at, W, H));
            emit("photo fill " + fill + " mask " + m.kind + "/" + m.rot + "/" + m.feather + "/" + m.invert, "photo", true, src, S, 60, W, H,
                    Filters.stillMvp(at[4], at[5], at[6], at[7], W, H), Filters.stillTex(at[0], at[1], at[2], at[3]), want);
        }
    }

    /** VideoExporter.drawOverlay against the window preview (OverlayFrames.shaped). */
    static void window() {
        LookUniforms u = new LookUniforms(0);
        int[] src = picture(S, 60);
        int n = 0;
        for (int rot : new int[]{0, 90}) for (int shape = 0; shape < 3; shape++) for (Mask m : masks()) {
            Clip c = new Clip();
            c.rawW = S; c.rawH = 60; c.rot = rot;
            c.setCrop(0.25f, 1 / 12f, 0.75f, 11 / 12f);
            int dw = c.dispW(), W = c.effW(), H = c.effH();
            int[] p = crop(turn(src, S, 60, rot), dw, Math.round(c.cropL * dw), Math.round(c.cropT * c.dispH()), W, H);
            int side = Math.min(W, H);
            if (shape == 2) p = crop(p, W, (W - side) / 2, (H - side) / 2, side, side);
            int w = shape == 2 ? side : W, h = shape == 2 ? side : H;
            boolean key = n % 2 == 0;
            int feather = n % 3 == 0 ? 0 : 40, filter = n % 5 == 0 ? 8 : 0;
            int[] adj = n % 4 == 0 ? new int[Tone.SIZE] : new int[]{10, 20, 30, -20, 15, 60, 50};
            int spill = new int[]{80, 0, 35, 100}[n / 2 % 4];
            n++;
            int[] orig = p.clone();
            Tone.apply(p, filter, 80, adj);
            Keying.apply(orig, p, w, h, shape, feather, key, 0x0AB03C, 30, 30, spill);
            m.apply(p, w, h);
            u.set(filter, 80, adj, S, 60);
            u.mask(m, Mask.video(S, 60, rot, c.cropL, c.cropT, c.cropR, c.cropB, 1f, shape == 2));
            float cdx = ((c.cropL + c.cropR) / 2 - 0.5f) * dw, cdy = (0.5f - (c.cropT + c.cropB) / 2) * c.dispH();
            double r = Math.toRadians(rot);
            GLES20.SET.put("uAlpha", new float[]{1});
            GLES20.SET.put("uShape", new float[]{shape});
            GLES20.SET.put("uRawHalf", new float[]{S / 2f, 30});
            GLES20.SET.put("uRotCS", new float[]{(float) Math.cos(r), (float) Math.sin(r)});
            GLES20.SET.put("uCenter", new float[]{cdx, cdy});
            GLES20.SET.put("uHalf", new float[]{W / 2f, H / 2f});
            GLES20.SET.put("uS", new float[]{1});
            GLES20.SET.put("uFeather", new float[]{feather / 100f});
            GLES20.SET.put("uKeyOn", new float[]{key ? 1 : 0});
            GLES20.SET.put("uKey", new float[]{Keying.cb(10 / 255f, 176 / 255f, 60 / 255f), Keying.cr(10 / 255f, 176 / 255f, 60 / 255f)});
            GLES20.SET.put("uKeySim", new float[]{Keying.sim(30)});
            GLES20.SET.put("uKeySm", new float[]{Keying.smooth(30)});
            GLES20.SET.put("uSpill", new float[]{Keying.clamp01(spill / 100f)});
            emit("window rot " + rot + " shape " + shape + " key " + key + " spill " + spill + " feather " + feather + " filter " + filter + " mask " + m.kind + "/" + m.rot + "/" + m.feather + "/" + m.invert,
                    "window", false, src, S, 60, w, h, mvp(c, w, h, 1f), ID, overBlack(p));
        }
    }

    static String js(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    public static void main(String[] a) throws Exception {
        Locale.setDefault(Locale.ROOT);
        out = new PrintStream(new FileOutputStream(a[0]), false, "UTF-8");
        out.print("{\"shaders\":{\"video\":[" + js(Filters.VERT) + "," + js(Filters.FRAG) + "],\"photo\":[" + js(Filters.VERT) + "," + js(Filters.stillFrag())
                + "],\"window\":[" + js(VideoExporter.PIP_VERT) + "," + js(VideoExporter.PIP_FRAG) + "]},\n\"cases\":[");
        video();
        moving();
        zoomed();
        windowStyle();
        photo();
        window();
        out.print("]}\n");
        out.close();
    }
}
