package com.example.autosubs;

import android.content.Context;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.IOException;

/**
 * Проходит кусок видео подряд, без перемоток, и отдаёт несколько уменьшенных кадров в секунду. В памяти держится один кадр.
 * Нужна только яркость, поэтому цвет не считается вовсе.
 */
final class FrameWalk {
    private FrameWalk() { }

    interface Sink { void frame(long us, Gray g) throws Exception; }

    interface Progress { void at(float part); }

    static void run(Context ctx, Uri uri, long fromUs, long toUs, int perSecond, int maxSide, Cancel cancel, Sink sink, Progress progress) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            if ("file".equals(uri.getScheme())) ex.setDataSource(uri.getPath());
            else ex.setDataSource(ctx, uri, null);
            int track = Media.track(ex, "video/");
            if (track < 0) throw new IOException("в файле нет видеодорожки");
            ex.selectTrack(track);
            ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaFormat f = ex.getTrackFormat(track);
            int rot = f.containsKey(MediaFormat.KEY_ROTATION) ? f.getInteger(MediaFormat.KEY_ROTATION) : 0;
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            dec = Media.openDecoder(f, null);
            dec.start();
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            boolean fed = false;
            long step = 1_000_000L / perSecond, next = fromUs, last = System.currentTimeMillis();
            int got = 0;
            while (true) {
                cancel.check();
                if (System.currentTimeMillis() - last > VideoExporter.STALL_MS) throw new IOException("декодер завис");
                if (!fed) {
                    int ii = dec.dequeueInputBuffer(5000);
                    if (ii >= 0) {
                        int n = ex.readSampleData(dec.getInputBuffer(ii), 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            fed = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(bi, 5000);
                if (oi < 0) continue;
                last = System.currentTimeMillis();
                boolean end = (bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                long pts = bi.presentationTimeUs;
                Gray g = null;
                if (bi.size > 0 && pts >= next - 8000 && pts <= toUs) {
                    try (Image img = dec.getOutputImage(oi)) {
                        if (img != null) g = gray(img, maxSide, rot);
                    }
                    next = Math.max(next + step, pts + step / 2);   // у видео с редкими кадрами не догоняем пропущенное
                }
                dec.releaseOutputBuffer(oi, false);
                if (g != null) {
                    got++;
                    sink.frame(pts, g);
                    progress.at(Math.max(0f, Math.min(1f, (pts - fromUs) / (float) Math.max(1, toUs - fromUs))));
                }
                if (end || pts > toUs) break;
            }
            if (got == 0) throw new IOException("телефон не отдал кадры этого видео");
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Throwable ignored) { }
                try { dec.release(); } catch (Throwable ignored) { }
            }
            ex.release();
        }
    }

    private static Gray gray(Image img, int maxSide, int rot) {
        android.graphics.Rect r = img.getCropRect();
        Image.Plane p = img.getPlanes()[0];
        int px = p.getPixelStride(), row = p.getRowStride();
        // 10 бит (HDR): два байта на точку, старший — второй
        boolean ten = img.getFormat() == 0x36 || px == 2;
        return Gray.shrink(p.getBuffer(), r.top * row + r.left * px + (ten ? 1 : 0), row, px, r.width(), r.height(), maxSide, rot);
    }
}
