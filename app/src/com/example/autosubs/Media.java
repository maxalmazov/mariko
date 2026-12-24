package com.example.autosubs;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Открытие видео любого формата, который умеет телефон: MP4, MOV (iPhone), MKV, WebM, 3GP, TS.
 * Подбирает декодер с запасными вариантами: Dolby Vision → HEVC/AVC, аппаратный → программный,
 * HDR (HLG/HDR10) просит декодер перевести в обычный цвет.
 */
final class Media {
    private Media() {}

    /**
     * Первая дорожка нужного типа. Для видео обычная дорожка (HEVC/AVC) важнее Dolby Vision:
     * в видео с iPhone телефон видит обе, а Dolby Vision декодер есть не у всех.
     */
    static int track(MediaExtractor ex, String prefix) {
        int first = -1;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m == null || !m.startsWith(prefix)) continue;
            if (first < 0) first = i;
            if (!"video/dolby-vision".equals(m)) return i;
        }
        return first;
    }

    /** Список MIME, которыми можно попробовать декодировать трек. */
    private static List<String> mimes(MediaFormat f) {
        List<String> r = new ArrayList<>();
        String m = f.getString(MediaFormat.KEY_MIME);
        r.add(m);
        if ("video/dolby-vision".equals(m)) {
            // у Dolby Vision 8.x внутри обычный HEVC, у 9 — AVC; профиль 5 даст неверные цвета, но хоть откроется
            r.add(MediaFormat.MIMETYPE_VIDEO_HEVC);
            r.add(MediaFormat.MIMETYPE_VIDEO_AVC);
        }
        return r;
    }

    private static List<String> decoderNames(String mime) {
        List<String> hw = new ArrayList<>(), sw = new ArrayList<>();
        for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (ci.isEncoder()) continue;
            for (String t : ci.getSupportedTypes()) {
                if (!t.equalsIgnoreCase(mime)) continue;
                String n = ci.getName().toLowerCase(Locale.ROOT);
                boolean soft = n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.");
                (soft ? sw : hw).add(ci.getName());
            }
        }
        hw.addAll(sw);   // сначала аппаратные (быстрее), потом программные (умеют то, что не тянет железо)
        return hw;
    }

    /** Создаёт и настраивает декодер (без start). Бросает исключение с понятным текстом, если ни один не подошёл. */
    static MediaCodec openDecoder(MediaFormat src, Surface surface) throws Exception {
        boolean video = src.getString(MediaFormat.KEY_MIME).startsWith("video/");
        Throwable last = null;
        for (String mime : mimes(src)) {
            MediaFormat f = copy(src, mime);
            if (video && Build.VERSION.SDK_INT >= 31 && f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                int tr = f.getInteger(MediaFormat.KEY_COLOR_TRANSFER);
                if (tr == MediaFormat.COLOR_TRANSFER_HLG || tr == MediaFormat.COLOR_TRANSFER_ST2084) {
                    f.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
                }
            }
            List<String> names = decoderNames(mime);
            for (String n : names) {
                MediaCodec c = null;
                try {
                    c = MediaCodec.createByCodecName(n);
                    c.configure(f, surface, null, 0);
                    return c;
                } catch (Throwable t) {
                    last = t;
                    if (c != null) try { c.release(); } catch (Throwable ignored) { }
                    // запрос перевода HDR в SDR может не поддерживаться — пробуем этот же декодер без него
                    if (video && Build.VERSION.SDK_INT >= 31 && f.containsKey(MediaFormat.KEY_COLOR_TRANSFER_REQUEST)) {
                        MediaCodec c2 = null;
                        try {
                            MediaFormat g = copy(src, mime);
                            c2 = MediaCodec.createByCodecName(n);
                            c2.configure(g, surface, null, 0);
                            return c2;
                        } catch (Throwable t2) {
                            if (c2 != null) try { c2.release(); } catch (Throwable ignored) { }
                        }
                    }
                }
            }
        }
        throw new Exception("телефон не умеет декодировать " + describe(src)
                + (last != null && last.getMessage() != null ? " (" + last.getMessage() + ")" : ""));
    }

    /** Что важно декодеру; профиль и уровень переносятся, только пока формат остаётся своим. */
    private static final String[] INTS = {MediaFormat.KEY_COLOR_FORMAT, MediaFormat.KEY_MAX_INPUT_SIZE, MediaFormat.KEY_COLOR_STANDARD, MediaFormat.KEY_COLOR_TRANSFER,
            MediaFormat.KEY_COLOR_RANGE, MediaFormat.KEY_ROTATION, MediaFormat.KEY_CHANNEL_MASK, MediaFormat.KEY_IS_ADTS, MediaFormat.KEY_AAC_PROFILE,
            MediaFormat.KEY_PCM_ENCODING, "encoder-delay", "encoder-padding", "sar-width", "sar-height"};

    /** До Android 10 формат нельзя ни скопировать, ни убрать из него ключ: собираем новый. */
    private static MediaFormat rebuild(MediaFormat src, String mime) {
        MediaFormat f = src.containsKey(MediaFormat.KEY_WIDTH)
                ? MediaFormat.createVideoFormat(mime, src.getInteger(MediaFormat.KEY_WIDTH), src.getInteger(MediaFormat.KEY_HEIGHT))
                : MediaFormat.createAudioFormat(mime, src.getInteger(MediaFormat.KEY_SAMPLE_RATE), src.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        java.util.List<String> keys = new ArrayList<>(java.util.Arrays.asList(INTS));
        if (mime.equals(src.getString(MediaFormat.KEY_MIME))) {
            keys.add(MediaFormat.KEY_PROFILE);
            keys.add(MediaFormat.KEY_LEVEL);
        }
        for (String k : keys) if (src.containsKey(k)) try { f.setInteger(k, src.getInteger(k)); } catch (ClassCastException ignored) { }
        if (src.containsKey(MediaFormat.KEY_DURATION)) f.setLong(MediaFormat.KEY_DURATION, src.getLong(MediaFormat.KEY_DURATION));
        for (String k : new String[]{"csd-0", "csd-1", "csd-2", MediaFormat.KEY_HDR_STATIC_INFO}) if (src.containsKey(k)) f.setByteBuffer(k, src.getByteBuffer(k));
        return f;
    }

    private static MediaFormat copy(MediaFormat src, String mime) {
        if (Build.VERSION.SDK_INT < 29) return rebuild(src, mime);
        MediaFormat f = new MediaFormat(src);
        f.setString(MediaFormat.KEY_MIME, mime);
        if (!mime.equals(src.getString(MediaFormat.KEY_MIME))) {
            f.removeKey(MediaFormat.KEY_PROFILE);
            f.removeKey(MediaFormat.KEY_LEVEL);
        }
        return f;
    }

    /**
     * Есть ли в телефоне декодер для дорожки. Только смотрит список кодеков, ничего не создаёт:
     * пробное создание декодера на некоторых телефонах зависало и блокировало открытие любых видео.
     */
    static boolean canDecode(MediaFormat f) {
        for (String m : mimes(f)) if (!decoderNames(m).isEmpty()) return true;
        return false;
    }

    static String describe(MediaFormat f) {
        String m = f.getString(MediaFormat.KEY_MIME);
        String name;
        switch (m) {
            case "video/avc": name = "H.264"; break;
            case "video/hevc": name = "H.265/HEVC"; break;
            case "video/dolby-vision": name = "Dolby Vision"; break;
            case "video/x-vnd.on2.vp8": name = "VP8"; break;
            case "video/x-vnd.on2.vp9": name = "VP9"; break;
            case "video/av01": name = "AV1"; break;
            case "video/mp4v-es": name = "MPEG-4"; break;
            case "video/3gpp": name = "H.263"; break;
            case "video/mpeg2": name = "MPEG-2"; break;
            case "audio/mp4a-latm": name = "AAC"; break;
            case "audio/raw": name = "PCM"; break;
            default: name = m;
        }
        if (f.containsKey(MediaFormat.KEY_WIDTH)) name += " " + f.getInteger(MediaFormat.KEY_WIDTH) + "×" + f.getInteger(MediaFormat.KEY_HEIGHT);
        return name;
    }

    /** Сведения о файле, когда MediaMetadataRetriever не справился. */
    static final class Info {
        long durUs;
        int w, h, rot;
        boolean audio;
    }

    static Info probe(Context c, Uri u) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try {
            try {
                ex.setDataSource(c, u, null);
            } catch (Throwable t) {
                throw new Exception("формат файла не поддерживается телефоном (подходят MP4, MOV, MKV, WebM, 3GP; AVI, WMV и FLV — нет)");
            }
            int vt = track(ex, "video/");
            if (vt < 0) throw new Exception("в файле нет видео, которое может прочитать телефон");
            MediaFormat f = ex.getTrackFormat(vt);
            if (!canDecode(f)) throw new Exception("телефон не умеет декодировать " + describe(f));
            Info i = new Info();
            i.durUs = f.containsKey(MediaFormat.KEY_DURATION) ? f.getLong(MediaFormat.KEY_DURATION) : 0;
            i.w = f.getInteger(MediaFormat.KEY_WIDTH);
            i.h = f.getInteger(MediaFormat.KEY_HEIGHT);
            i.rot = f.containsKey(MediaFormat.KEY_ROTATION) ? f.getInteger(MediaFormat.KEY_ROTATION) : 0;
            int at = track(ex, "audio/");
            if (at >= 0) {
                i.audio = canDecode(ex.getTrackFormat(at));   // звук в редком формате — видео откроем без звука
            }
            return i;
        } finally {
            ex.release();
        }
    }
}
