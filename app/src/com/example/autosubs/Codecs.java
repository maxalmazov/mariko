package com.example.autosubs;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;

/** Какие размеры и частоту кадров телефон умеет кодировать. */
final class Codecs {
    private Codecs() { }

    private static volatile MediaCodecInfo[] all;

    /** Список кодеков система собирает заметное время: первый раз лучше вызвать в фоне. */
    static MediaCodecInfo[] list() {
        MediaCodecInfo[] r = all;
        if (r == null) all = r = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        return r;
    }

    /** Имя кодера для такого видео (сначала аппаратные) или null. */
    static String encoder(boolean hevc, int w, int h, int fps) {
        String mime = hevc ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC, soft = null;
        try {
            for (MediaCodecInfo i : list()) {
                if (!i.isEncoder()) continue;
                for (String t : i.getSupportedTypes()) {
                    if (!t.equalsIgnoreCase(mime)) continue;
                    MediaCodecInfo.CodecCapabilities c = i.getCapabilitiesForType(t);
                    boolean surface = false;
                    for (int f : c.colorFormats) surface |= f == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface;
                    if (!surface || !c.getVideoCapabilities().areSizeAndRateSupported(w, h, fps)) continue;
                    String n = i.getName().toLowerCase(java.util.Locale.ROOT);
                    if (!n.startsWith("omx.google.") && !n.startsWith("c2.android.")) return i.getName();
                    if (soft == null) soft = i.getName();
                }
            }
        } catch (Throwable e) {
            PerfMon.event("Список кодеров: " + e);
        }
        return soft;
    }

    static boolean ok(boolean hevc, int w, int h, int fps) { return encoder(hevc, w, h, fps) != null; }
}
