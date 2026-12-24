package com.example.autosubs;

import android.content.Context;
import android.net.Uri;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Перевод видео, которое телефон не открывает сам (AVI, WMV, FLV, ProRes, редкие MOV), в обычный MP4 через FFmpeg.
 * Сначала пробуем аппаратный кодер телефона (быстро), если не вышло — встроенный MPEG-4 (медленнее, но работает везде).
 */
final class Convert {
    private Convert() {}

    private static Boolean ok;

    /** FFmpeg есть только для 64-битных телефонов: на остальных конвертации нет. */
    static synchronized boolean available() {
        if (ok == null) {
            try {
                FFmpegKitConfig.setLogLevel(com.arthenica.ffmpegkit.Level.AV_LOG_INFO);
                ok = true;
            } catch (Throwable t) {
                ok = false;
            }
        }
        return ok;
    }

    static File outFile(Context c, Uri u) {
        File dir = new File(c.getFilesDir(), "converted");
        dir.mkdirs();
        return new File(dir, "v" + Integer.toHexString(u.toString().hashCode()) + ".mp4");
    }

    /** Почему телефон не откроет готовый файл; null — откроет. */
    private static String unreadable(Context c, File f) {
        if (f.length() == 0) return "пустой файл";
        try {
            Media.probe(c, Uri.fromFile(f));
            return null;
        } catch (Throwable t) {
            return String.valueOf(t.getMessage());
        }
    }

    private static final Pattern DUR = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+(?:\\.\\d+)?)");

    static File convert(Context c, Uri u, Cancel cancel, SpeechEngine.ProgressCb cb) throws Exception {
        if (!available()) throw new Exception("конвертация доступна только на 64-битных телефонах");
        File out = outFile(c, u);
        if (out.isFile() && unreadable(c, out) == null) return out;
        out.delete();
        File tmp = new File(out.getPath() + ".part.mp4");
        // не больше 1920 по длинной стороне, размеры чётные — так любой кодер примет кадр
        String scale = "scale='if(gte(iw,ih),min(1920,iw),-2)':'if(gte(iw,ih),-2,min(1920,ih))',format=yuv420p";
        String last = "";
        String[][] video = {
                {"-c:v", "h264_mediacodec", "-b:v", "8M", "-g", "60"},
                {"-c:v", "mpeg4", "-q:v", "3", "-g", "60"},
        };
        for (String[] v : video) {
            cancel.check();
            // ссылка FFmpegKit на файл одноразовая: каждой попытке нужна своя, иначе запасная всегда падает
            String in = "file".equals(u.getScheme()) ? u.getPath() : FFmpegKitConfig.getSafParameterForRead(c, u);
            List<String> a = new ArrayList<>(Arrays.asList("-y", "-hide_banner", "-i", in, "-map", "0:v:0", "-map", "0:a:0?", "-vf", scale));
            a.addAll(Arrays.asList(v));
            a.addAll(Arrays.asList("-c:a", "aac", "-b:a", "192k", "-ac", "2", "-movflags", "+faststart", tmp.getAbsolutePath()));
            final long[] durMs = {0};
            final CountDownLatch done = new CountDownLatch(1);
            final String enc = v[1];
            FFmpegSession s = FFmpegKit.executeWithArgumentsAsync(a.toArray(new String[0]), session -> done.countDown(),
                    log -> {
                        if (durMs[0] == 0 && log.getMessage() != null) {
                            Matcher m = DUR.matcher(log.getMessage());
                            if (m.find()) {
                                durMs[0] = (long) ((Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60
                                        + Double.parseDouble(m.group(3))) * 1000);
                            }
                        }
                    },
                    st -> {
                        if (durMs[0] > 0) {
                            float f = (float) Math.min(1.0, st.getTime() / durMs[0]);
                            cb.update(String.format(Locale.ROOT, "Конвертирую в MP4 (%s)… %d%%", enc.startsWith("h264") ? "быстро" : "медленно", Math.round(f * 100)), f);
                        } else cb.update("Конвертирую в MP4…", -1f);
                    });
            while (!done.await(300, TimeUnit.MILLISECONDS)) {
                if (cancel.flag) {
                    FFmpegKit.cancel(s.getSessionId());
                    done.await(5, TimeUnit.SECONDS);
                    tmp.delete();
                    cancel.check();
                }
            }
            boolean done0 = ReturnCode.isSuccess(s.getReturnCode());
            // кодер телефона может отчитаться об успехе и записать файл, который телефон не прочитает: тогда берём запасной
            String bad = done0 ? unreadable(c, tmp) : null;
            if (done0 && bad == null) {
                if (!tmp.renameTo(out)) throw new Exception("не удалось сохранить результат");
                return out;
            }
            String logs = s.getAllLogsAsString();
            last = bad != null ? bad : logs == null ? "" : logs.substring(Math.max(0, logs.length() - 300));
            PerfMon.event("FFmpeg, кодер " + enc + ": " + last);
            tmp.delete();
        }
        throw new Exception("FFmpeg не смог перевести файл. " + last.trim());
    }

    /** Выполняет команду FFmpeg с отменой. Возвращает null или конец журнала с ошибкой. */
    static String run(String[] args, Cancel cancel) throws Exception {
        if (!available()) throw new Exception("доступно только на 64-битных телефонах");
        final CountDownLatch done = new CountDownLatch(1);
        FFmpegSession s = FFmpegKit.executeWithArgumentsAsync(args, x -> done.countDown());
        while (!done.await(200, TimeUnit.MILLISECONDS)) {
            if (cancel.flag) {
                FFmpegKit.cancel(s.getSessionId());
                done.await(5, TimeUnit.SECONDS);
            }
            cancel.check();
        }
        if (ReturnCode.isSuccess(s.getReturnCode())) return null;
        String l = s.getAllLogsAsString();
        return l == null ? "" : l.substring(Math.max(0, l.length() - 300)).trim();
    }
}
