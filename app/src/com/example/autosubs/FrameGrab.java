package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;

/**
 * Кадры из видео своим декодером, вместо системного MediaMetadataRetriever.
 * Системный на видео с iPhone (Dolby Vision + служебные дорожки) зависал намертво. Здесь мы сами выбираем
 * дорожку (обычный HEVC вместо Dolby Vision), декодируем и ограничиваем время ожидания.
 * Один объект можно использовать для многих кадров подряд (раскадровка, окошко «Поверх»).
 */
final class FrameGrab implements AutoCloseable {
    private final MediaExtractor ex = new MediaExtractor();
    private MediaCodec dec;
    private final int rot;
    private boolean eos;
    /** Декодеру уже что-то давали; отдал ли он хоть что-нибудь. */
    private boolean fed, answered;
    private MediaFormat format;
    private long lastPts = Long.MIN_VALUE;
    /** Настоящий размер последнего кадра, уже повёрнутого. */
    int srcW, srcH;

    FrameGrab(Context c, Uri u) throws Exception {
        try {
            if ("file".equals(u.getScheme())) ex.setDataSource(u.getPath());
            else ex.setDataSource(c, u, null);
            int t = Media.track(ex, "video/");
            if (t < 0) throw new Exception("нет видеодорожки");
            ex.selectTrack(t);
            MediaFormat f = ex.getTrackFormat(t);
            rot = f.containsKey(MediaFormat.KEY_ROTATION) ? f.getInteger(MediaFormat.KEY_ROTATION) : 0;
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            dec = Media.openDecoder(f, null);
            dec.start();
            format = f;
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    /** Кадр в момент tUs (или ближайший после), не больше maxSide по длинной стороне. null — не успели за timeoutMs. */
    Bitmap grab(long tUs, int maxSide, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        // вперёд недалеко — декодируем подряд; назад или далеко — перескок к ключевому кадру
        if (lastPts == Long.MIN_VALUE || tUs < lastPts || tUs - lastPts > 3_000_000L || eos) {
            ex.seekTo(tUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            if (fed) {
                dec.flush();
                // сброс до первого ответа стирает настройки кодека (csd), и кадров потом не будет вовсе: даём их снова
                if (!answered) for (int i = 0; format.containsKey("csd-" + i); i++) config(format.getByteBuffer("csd-" + i));
            }
            eos = false;
        }
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        boolean inEos = false;
        while (System.currentTimeMillis() < deadline) {
            if (!inEos) {
                int ii = dec.dequeueInputBuffer(5000);
                if (ii >= 0) {
                    fed = true;
                    ByteBuffer b = dec.getInputBuffer(ii);
                    int n = ex.readSampleData(b, 0);
                    if (n < 0) {
                        dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inEos = true;
                    } else {
                        dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                        ex.advance();
                    }
                }
            }
            int oi = dec.dequeueOutputBuffer(bi, 5000);
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || oi >= 0) answered = true;
            if (oi < 0) continue;
            boolean last = (bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (bi.size > 0 && (bi.presentationTimeUs >= tUs - 20000 || last)) {
                Bitmap bm = null;
                try {
                    Image img = dec.getOutputImage(oi);
                    if (img != null) {
                        bm = toBitmap(img, maxSide);
                        img.close();
                    }
                } catch (Throwable ignored) {
                }
                dec.releaseOutputBuffer(oi, false);
                lastPts = bi.presentationTimeUs;
                if (last) eos = true;
                return bm;
            }
            lastPts = bi.presentationTimeUs;
            dec.releaseOutputBuffer(oi, false);
            if (last) {
                eos = true;
                return null;
            }
        }
        lastPts = Long.MIN_VALUE;   // не успели: в следующий раз начнём с ключевого кадра
        return null;
    }

    private void config(ByteBuffer csd) {
        int i = dec.dequeueInputBuffer(100_000);
        if (i < 0) return;
        ByteBuffer b = dec.getInputBuffer(i), s = csd.duplicate();
        s.rewind();
        int n = s.remaining();
        b.put(s);
        dec.queueInputBuffer(i, 0, n, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
    }

    /** YUV → цветная картинка, сразу с уменьшением: считаем только нужные точки. 10-битные кадры (HDR) тоже. */
    private Bitmap toBitmap(Image img, int maxSide) {
        int W = img.getCropRect().width(), H = img.getCropRect().height();
        srcW = rot % 180 == 0 ? W : H;
        srcH = rot % 180 == 0 ? H : W;
        int ox = img.getCropRect().left, oy = img.getCropRect().top;
        float k = Math.min(1f, maxSide / (float) Math.max(W, H));
        int w = Math.max(2, Math.round(W * k)), h = Math.max(2, Math.round(H * k));
        Image.Plane[] p = img.getPlanes();
        ByteBuffer yb = p[0].getBuffer(), ub = p[1].getBuffer(), vb = p[2].getBuffer();
        int ys = p[0].getRowStride(), yp = p[0].getPixelStride();
        int us = p[1].getRowStride(), up = p[1].getPixelStride();
        int vs = p[2].getRowStride(), vp = p[2].getPixelStride();
        // 10 бит (HDR): по 2 байта на значение, старший байт второй (P010 или YUV_420_888 с шагом 2 по яркости)
        boolean ten = img.getFormat() == 0x36 || yp == 2;
        int hi = ten ? 1 : 0;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            int sy = oy + Math.min(H - 1, (int) (y / k));
            for (int x = 0; x < w; x++) {
                int sx = ox + Math.min(W - 1, (int) (x / k));
                int Y = yb.get(sy * ys + sx * yp + hi) & 0xFF;
                int cu = (sy / 2) * us + (sx / 2) * up + hi, cv = (sy / 2) * vs + (sx / 2) * vp + hi;
                int U = (ub.get(cu) & 0xFF) - 128, V = (vb.get(cv) & 0xFF) - 128;
                float yy = 1.164f * (Y - 16);
                int r = clamp(yy + 1.596f * V), g = clamp(yy - 0.392f * U - 0.813f * V), b = clamp(yy + 2.017f * U);
                px[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        Bitmap bm = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        if (rot % 360 != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(bm, 0, 0, w, h, m, true);
            if (r != bm) bm.recycle();
            bm = r;
        }
        return bm;
    }

    private static int clamp(float v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int) v;
    }

    @Override public void close() {
        try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
        dec = null;
        try { ex.release(); } catch (Throwable ignored) { }
    }

    /** Один кадр: открыть, взять, закрыть. */
    static Bitmap one(Context c, Uri u, long tUs, int maxSide) {
        try (FrameGrab g = new FrameGrab(c, u)) {
            return g.grab(tUs, maxSide, 4000);
        } catch (Throwable t) {
            return null;
        }
    }
}
