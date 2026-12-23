package com.example.autosubs;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Субтитры отдельной дорожкой в MP4 (mov_text). Без Android — проверяется тестом. */
final class TimedText {
    private TimedText() { }

    /** Режимы субтитров в готовом видео: биты «на видео» и «дорожкой». */
    static final int NONE = 0, BURNED = 1, TRACK = 2, BOTH = 3;
    static final String[] MODE_NAMES = {"Нет", "На видео", "Дорожкой", "Оба"};

    static boolean burns(int mode) { return (mode & BURNED) != 0; }

    static boolean tracks(int mode) { return (mode & TRACK) != 0; }

    /** Коды ISO 639-2, как их хранит MP4. */
    static final String[] LANGS = {"rus", "ukr", "eng", "deu"};
    static final String[] LANG_NAMES = {"Русский", "Украинский", "Английский", "Немецкий"};

    /**
     * Строки дорожки на времени готового видео. Что видно в каждый момент, решают те же функции,
     * что и для субтитров на видео: дорожка со своими субтитрами перекрывает субтитры части.
     */
    static List<Cue> lines(List<Clip> clips, List<AudioItem> audios) {
        TreeSet<Long> cut = new TreeSet<>();
        long total = 0;
        for (Clip c : clips) {
            for (Cue q : c.cues) { cut.add(total + q.startUs); cut.add(total + Math.min(q.endUs, c.durationUs)); }
            cut.add(total);
            total += c.durationUs;
        }
        cut.add(total);
        for (AudioItem a : audios) {
            if (!a.subs) continue;
            cut.add(a.startUs);
            cut.add(a.startUs + a.durUs);
            for (Cue q : a.cues) { cut.add(a.startUs + q.startUs); cut.add(a.startUs + q.endUs); }
        }
        List<Cue> out = new ArrayList<>();
        long from = -1;
        for (long t : cut) {
            if (t < 0 || t > total) continue;
            if (from >= 0 && t - from >= 1000) {   // короче миллисекунды в файл не записать
                String s = textAt(clips, audios, (from + t) / 2);
                if (!s.isEmpty()) {
                    Cue last = out.isEmpty() ? null : out.get(out.size() - 1);
                    if (last != null && last.endUs == from && last.text.equals(s)) last.endUs = t;
                    else out.add(new Cue(from, t, s));
                }
                from = t;
            } else if (from < 0) from = t;
        }
        return out;
    }

    private static String textAt(List<Clip> clips, List<AudioItem> audios, long t) {
        AudioItem ov = Project.subOverride(audios, t);
        Cue q = null;
        if (ov != null) q = Project.findCue(ov.cues, t - ov.startUs);
        else {
            long off = 0;
            for (Clip c : clips) {
                if (t < off + c.durationUs) { q = Project.findCue(c.cues, t - off); break; }
                off += c.durationUs;
            }
        }
        return q == null || q.text == null ? "" : clean(q.text);
    }

    /** Пустая строка внутри субтитра закончила бы его раньше времени. */
    private static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (String l : s.split("[\\r\\n]+")) {
            l = l.trim();
            if (!l.isEmpty()) b.append(b.length() > 0 ? "\n" : "").append(l);
        }
        return b.toString();
    }

    /** WebVTT для FFmpeg. Скобки {} и \ FFmpeg принял бы за команды оформления, поэтому берём похожие знаки. */
    static String vtt(List<Cue> lines) {
        StringBuilder b = new StringBuilder("WEBVTT\n\n");
        for (Cue q : lines) {
            b.append(time(q.startUs)).append(" --> ").append(time(q.endUs)).append('\n')
                    .append(q.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                            .replace('{', '｛').replace('}', '｝').replace('\\', '＼'))
                    .append("\n\n");
        }
        return b.toString();
    }

    private static String time(long us) {
        long ms = us / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
    }

    /** Команда FFmpeg: видео и звук копируются как есть, добавляется только дорожка. */
    static String[] command(String video, String vtt, String lang, String out) {
        return new String[]{"-y", "-hide_banner", "-i", video, "-f", "webvtt", "-i", vtt,
                "-map", "0:v:0", "-map", "0:a:0?", "-map", "1:s:0", "-c:v", "copy", "-c:a", "copy", "-c:s", "mov_text",
                "-metadata:s:s:0", "language=" + lang, out};
    }

    /**
     * Дорожка есть, но выключена, пока её не выберут в плеере: иначе в режиме «Оба» текст был бы виден дважды.
     * FFmpeg всегда включает её, поэтому правим один флаг в готовом файле. Возвращает число дорожек текста.
     */
    static int switchOff(RandomAccessFile f) throws IOException {
        long[] moov = child(f, 0, f.length(), "moov");
        int n = 0;
        if (moov == null) return 0;
        for (long[] trak = child(f, moov[0], moov[1], "trak"); trak != null; trak = child(f, trak[1], moov[1], "trak")) {
            long[] head = child(f, trak[0], trak[1], "tkhd"), mdia = child(f, trak[0], trak[1], "mdia");
            long[] hdlr = mdia == null ? null : child(f, mdia[0], mdia[1], "hdlr");
            if (head == null || hdlr == null) continue;
            f.seek(hdlr[0] + 8);
            int kind = f.readInt();
            if (kind != fourcc("sbtl") && kind != fourcc("text")) continue;
            f.seek(head[0] + 3);   // версия (1 байт) и флаги (3 байта); младший бит — «включена»
            int flags = f.read();
            f.seek(head[0] + 3);
            f.write(flags & ~1);
            n++;
        }
        return n;
    }

    private static int fourcc(String s) { return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3); }

    /** Содержимое первого блока name на отрезке файла: {начало, конец} или null. */
    private static long[] child(RandomAccessFile f, long from, long to, String name) throws IOException {
        int want = fourcc(name);
        for (long p = from; p + 8 <= to; ) {
            f.seek(p);
            long size = f.readInt() & 0xFFFFFFFFL;
            int type = f.readInt();
            int head = 8;
            if (size == 1) { size = f.readLong(); head = 16; }
            else if (size == 0) size = to - p;
            if (size < head || p + size > to) return null;
            if (type == want) return new long[]{p + head, p + size};
            p += size;
        }
        return null;
    }
}
