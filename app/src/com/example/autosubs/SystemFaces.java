package com.example.autosubs;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.media.FaceDetector;

import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/** Встроенный в Android детектор: без интернета и библиотек, но видит только прямые лица анфас. */
final class SystemFaces implements FaceFinder {
    private static final int MAX = 8;
    private FaceDetector det;
    private Bitmap bmp;
    private short[] px;
    private final FaceDetector.Face[] found = new FaceDetector.Face[MAX];

    @Override public List<double[]> find(Gray g) {
        if (det == null || bmp.getWidth() != g.w || bmp.getHeight() != g.h) {
            det = new FaceDetector(g.w, g.h, MAX);
            bmp = Bitmap.createBitmap(g.w, g.h, Bitmap.Config.RGB_565);
            px = new short[g.w * g.h];
        }
        for (int i = 0; i < px.length; i++) {
            int v = g.p[i] & 0xFF;
            px[i] = (short) (v >> 3 << 11 | v >> 2 << 5 | v >> 3);
        }
        bmp.copyPixelsFromBuffer(ShortBuffer.wrap(px));   // ширина чётная, поэтому строки идут без промежутков
        int n = det.findFaces(bmp, found);
        List<double[]> out = new ArrayList<>();
        PointF m = new PointF();
        for (int i = 0; i < n; i++) {
            found[i].getMidPoint(m);
            double[] f = FaceFinder.byEyes(m.x, m.y, found[i].eyesDistance(), found[i].confidence(), g.w, g.h);
            if (f != null) out.add(f);
        }
        return out;
    }
}
