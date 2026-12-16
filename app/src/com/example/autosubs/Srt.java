package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Разбор файла субтитров .srt. Без зависимостей от Android. */
public final class Srt {
    private Srt() {}

    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})");

    private static long us(String h, String m, String s, String ms) {
        long msv = Long.parseLong((ms + "00").substring(0, 3));
        return ((Long.parseLong(h) * 3600 + Long.parseLong(m) * 60 + Long.parseLong(s)) * 1000 + msv) * 1000;
    }

    /** Времена в результате — от начала всего видео. */
    public static List<Cue> parse(String text) {
        List<Cue> out = new ArrayList<>();
        if (text == null) return out;
        text = text.replace("﻿", "").replace("\r\n", "\n").replace('\r', '\n');
        for (String block : text.split("\n\\s*\n")) {
            String[] lines = block.trim().split("\n");
            int ti = -1;
            for (int i = 0; i < lines.length && i < 3; i++) if (TIME.matcher(lines[i]).find()) { ti = i; break; }
            if (ti < 0) continue;
            Matcher m = TIME.matcher(lines[ti]);
            m.find();
            long a = us(m.group(1), m.group(2), m.group(3), m.group(4)), b = us(m.group(5), m.group(6), m.group(7), m.group(8));
            StringBuilder sb = new StringBuilder();
            for (int i = ti + 1; i < lines.length; i++) {
                String l = lines[i].replaceAll("<[^>]+>", "").trim();
                if (l.isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(l);
            }
            if (sb.length() == 0 || b <= a) continue;
            out.add(new Cue(a, b, sb.toString()));
        }
        return out;
    }
}
