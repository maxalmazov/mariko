package com.example.autosubs;

import com.example.autosubs.Actions.Act;
import com.example.autosubs.Actions.Kind;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every action of every kind of object can be reached, once, and its panel knows what to do with it. */
public class ActionsTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final String SRC = "app/src/com/example/autosubs/";

    static String read(String f) throws Exception { return new String(Files.readAllBytes(Paths.get(SRC + f)), StandardCharsets.UTF_8); }

    /** Labels handled by "case X:" inside run(Act). */
    static Set<Act> handled(String file) throws Exception {
        String s = read(file);
        int i = s.indexOf("public void run(Act "), j = s.indexOf("default: throw", i);
        check(i > 0 && j > i, file + " has a handler that rejects unknown actions");
        Set<Act> r = EnumSet.noneOf(Act.class);
        Matcher m = Pattern.compile("case ([A-Z]+):").matcher(s.substring(i, j));
        while (m.find()) r.add(Act.valueOf(m.group(1)));
        return r;
    }

    /** What the user must be able to do. Written down separately from Actions on purpose. */
    static Map<Kind, Set<Act>> required() {
        Map<Kind, Set<Act>> r = new EnumMap<>(Kind.class);
        r.put(Kind.VIDEO, EnumSet.of(Act.SPLIT, Act.SPEED, Act.VOLUME, Act.FRAME, Act.FILTERS, Act.COPY, Act.DELETE, Act.ADJUST, Act.MASK, Act.STEADY, Act.FACES, Act.ZOOM,
                Act.PAUSES, Act.FILLERS, Act.TRANSCRIPT, Act.CHECK, Act.LEFT, Act.RIGHT, Act.FREEZE, Act.TRANSITION));
        r.put(Kind.PHOTO, EnumSet.of(Act.SPLIT, Act.PHOTO, Act.FRAME, Act.FILTERS, Act.COPY, Act.DELETE, Act.ADJUST, Act.MASK, Act.LEFT, Act.RIGHT, Act.TRANSITION));
        Set<Act> voice = EnumSet.of(Act.SPLIT, Act.START, Act.COPY, Act.VOLUME, Act.DELETE, Act.FX, Act.FADES, Act.POINTS, Act.PLAYBACK, Act.SUBS), music = EnumSet.copyOf(voice);
        music.add(Act.DUCK);
        r.put(Kind.VOICE, voice);
        r.put(Kind.MUSIC, music);
        r.put(Kind.WINDOW, EnumSet.of(Act.SPLIT, Act.START, Act.COPY, Act.LOOK, Act.DELETE, Act.FILTERS, Act.ADJUST, Act.MASK, Act.CHROMA, Act.FRAME, Act.SPEED, Act.TRIM, Act.MOTION, Act.VOLUME));
        r.put(Kind.STICKER, EnumSet.of(Act.START, Act.END, Act.COPY, Act.LOOK, Act.DELETE, Act.MOTION));
        r.put(Kind.TITLE, EnumSet.of(Act.START, Act.END, Act.COPY, Act.TEXT, Act.LOOK, Act.APPEAR, Act.DELETE, Act.MOTION));
        r.put(Kind.SUBTITLE, EnumSet.of(Act.ADD, Act.SPLIT, Act.MERGE, Act.DELETE, Act.LIST, Act.ALL, Act.TRANSCRIPT, Act.SHIFT, Act.LOAD, Act.SAVE, Act.AGAIN, Act.CLEAR));
        return r;
    }

    /** Section 6 with the bars the owner decided on in December 2026 (docs/design-notes.md, 12): four or eight tiles, dots last. */
    static String spec(Kind k) {
        switch (k) {
            case VIDEO: return "Разрезать, Скорость, Громкость, Кадр, Фильтры, Копия, Удалить | Картинка: Приближение, Коррекция, Маска, Стабилизация, Следить за лицом | Речь: Вырезать паузы, Слова-паразиты, Монтаж по тексту, Проверить звук | Порядок: Левее, Правее, Стоп-кадр, Переход";
            case PHOTO: return "Разрезать, Фото, Кадр, Фильтры, Коррекция, Копия, Удалить | Картинка: Маска | Порядок: Левее, Правее, Переход";
            case MUSIC: return "Разрезать, Начать здесь, Копия, Громкость, Обработка, Точки громкости, Удалить | Звук: Появление и затухание, Тише под речью | Видео и речь: Повтор и звук, Субтитры дорожки";
            case VOICE: return "Разрезать, Начать здесь, Копия, Громкость, Обработка, Точки громкости, Удалить | Звук: Появление и затухание | Видео и речь: Повтор и звук, Субтитры дорожки";
            case WINDOW: return "Разрезать, Начать здесь, Копия, Вид, Хромакей, Движение, Удалить | Картинка: Фильтры, Коррекция, Маска, Кадр | Время: Скорость, Обрезка | Звук: Громкость";
            case STICKER: return "Копия, Вид, Удалить | Время: Начать здесь, Закончить здесь, Движение";
            case TITLE: return "Текст, Копия, Удалить | Вид: Вид, Появление | Время: Начать здесь, Закончить здесь, Движение";
            default: return "Добавить, Разрезать, Склеить, Все субтитры, Весь текст, Монтаж по тексту, Удалить | Текст: Сдвиг подсветки | Файл: Загрузить .srt, Сохранить .srt | Речь: Распознать заново, Удалить все";
        }
    }

    static String table(Kind k) {
        StringBuilder s = new StringBuilder();
        for (Act a : Actions.bar(k)) if (a != Act.MORE) s.append(s.length() == 0 ? "" : ", ").append(a.label);
        for (Actions.Group g : Actions.more(k)) {
            s.append(" | ").append(g.title).append(": ");
            for (int i = 0; i < g.acts.length; i++) s.append(i == 0 ? "" : ", ").append(g.acts[i].label);
        }
        return s.toString();
    }

    /** docs/design.md, section 11: which tool needs the picture, which one sliders, which one a small window. Written down separately on purpose. */
    static Actions.Mode mode(Kind k, Act a) {
        if (EnumSet.of(Act.MASK, Act.ZOOM, Act.FRAME).contains(a)) return Actions.Mode.FOCUS;
        if (a == Act.TRANSITION || a == Act.SPEED && k == Kind.WINDOW) return Actions.Mode.SMALL;
        if (EnumSet.of(Act.PAUSES, Act.FILLERS, Act.TRANSCRIPT, Act.CHECK, Act.LIST, Act.ALL, Act.SHIFT, Act.LOAD, Act.SAVE, Act.AGAIN, Act.CLEAR).contains(a)) return Actions.Mode.WINDOW;
        if (EnumSet.of(Act.SPLIT, Act.START, Act.END, Act.COPY, Act.DELETE, Act.LEFT, Act.RIGHT, Act.FREEZE, Act.ADD, Act.MERGE).contains(a) || a == Act.FILTERS && k != Kind.WINDOW) return Actions.Mode.NOW;
        return Actions.Mode.ADJUST;
    }

    public static void main(String[] x) throws Exception {
        Map<Kind, String> panels = new EnumMap<>(Kind.class);
        panels.put(Kind.VIDEO, "VideoPanel.java");
        panels.put(Kind.PHOTO, "VideoPanel.java");
        panels.put(Kind.MUSIC, "SoundPanel.java");
        panels.put(Kind.VOICE, "SoundPanel.java");
        panels.put(Kind.WINDOW, "OverlayPanel.java");
        panels.put(Kind.STICKER, "StickerPanel.java");
        panels.put(Kind.TITLE, "TitlePanel.java");
        panels.put(Kind.SUBTITLE, "CaptionPanel.java");
        Set<Act> seen = EnumSet.of(Act.MORE);
        for (Kind k : Kind.values()) {
            List<Act> all = new ArrayList<>(Arrays.asList(Actions.bar(k)));
            check(all.size() == 4 || all.size() == 8, k + ": one or two full rows, not " + all.size());
            check(all.get(all.size() - 1) == Act.MORE && all.remove(Act.MORE) && !all.contains(Act.MORE), k + ": one overflow tile, at the end");
            check(all.contains(Act.DELETE) && all.contains(k == Kind.SUBTITLE ? Act.ADD : Act.COPY), k + ": copy and delete are always at hand");
            for (Actions.Group g : Actions.more(k)) {
                check(g.acts.length > 0 && !g.title.isEmpty(), k + ": no empty groups");
                all.addAll(Arrays.asList(g.acts));
            }
            Set<Act> set = EnumSet.copyOf(all);
            check(table(k).equals(spec(k)), k + ": the order of the spec, not " + table(k));
            check(set.size() == all.size(), k + ": nothing twice");
            check(set.equals(required().get(k)), k + " offers " + set + ", needed " + required().get(k));
            Set<Act> can = handled(panels.get(k));
            for (Act a : set) {
                Actions.Mode mode = Actions.mode(k, a);
                check(mode == mode(k, a), k + ", " + a + " opens as " + mode);
                if (mode != Actions.Mode.ADJUST) check(can.contains(a), k + ": " + panels.get(k) + " does not handle " + a);
                else check(!can.contains(a) && read(panels.get(k)).matches("(?s).*(Act\\.|case )" + a + "\\b.*"), k + ": " + panels.get(k) + " has no settings for " + a);
            }
            check(read(panels.get(k)).contains("ActionBar.build(e,") && read(panels.get(k)).contains("Actions.Kind." + k), k + ": the bar is shown");
            seen.addAll(set);
        }
        check(seen.size() == Act.values().length, "no action without an object");
        for (Act a : Act.values()) check(!a.label.isEmpty() && a.icon != 0, a + " has a name and an icon");
        check(read("ActionBar.java").contains("Kit.tiles(") && read("ActionBar.java").contains("Kit.dangerTile("), "the shared tiles");
        // reached from inside another action or tab
        check(read("VideoPanel.java").contains("\"speed\"") && read("OverlayPanel.java").contains("showSpeedSheet(o)") && read("VideoPanel.java").contains("e.pickVideo()"), "speed panel and adding a part");
        String ed = read("EditorActivity.java");
        for (String p : new String[]{"videoPanel", "soundPanel", "layersPanel", "lookPanel", "speedPanel"}) check(ed.contains(p + ".build()"), p + " is opened");
        for (String p : new String[]{"video.build()", "text.build()", "sticker.build()", "sticker.library()"}) check(read("LayersPanel.java").contains(p), "a page of the layers: " + p);
        for (String p : new String[]{"overlay", "text", "stickers"}) for (java.io.File f : new java.io.File(SRC).listFiles())
            check(!read(f.getName()).contains("showPanel(\"" + p + "\")") && !read(f.getName()).contains("\"" + p + "\".equals("), f.getName() + ": the old page " + p);
        for (String p : new String[]{"steady", "faces"}) check(ed.contains("case \"" + p + "\": ") && ed.contains("motionPanel." + p + "()") && read("VideoPanel.java").contains("\"" + p + "\""), p + " is opened");
        check(Act.ZOOM.icon == R.drawable.ic_add, "the icon of zoom");
        for (String p : new String[]{"VideoPanel", "SoundPanel", "OverlayPanel"}) check(!read(p + ".java").contains("volPct == 100") && !read(p + ".java").contains("volPct != 100"), p + ": the volume always shows its value");
        for (int cols = 2; cols <= 4; cols++) for (int n = 1; n <= 12; n++) {
            int[] r = Kit.TileGrid.rows(n, cols, true);
            int sum = 0, lo = 9, hi = 0;
            for (int q : r) { sum += q; lo = Math.min(lo, q); hi = Math.max(hi, q); }
            check(sum == n && hi <= cols && hi - lo <= 1 && r.length == (n + cols - 1) / cols, n + " tiles in rows of " + cols + ": " + Arrays.toString(r));
        }
        // the word "Ещё" is not used on buttons
        for (Act a : Act.values()) check(!a.label.contains("Ещё"), a + ": label");
        System.out.println("ActionsTest ok: " + ok);
    }
}
