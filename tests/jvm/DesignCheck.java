package com.example.autosubs;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** docs/design.md: every screen is made of the shared components (Kit, Ui, Message), and text on accent can be read. */
public class DesignCheck {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final File SRC = new File("app/src/com/example/autosubs");
    /** The components themselves. */
    static final List<String> SHARED = Arrays.asList("Ui.java", "Kit.java", "Message.java");

    /** What only the shared components may do. */
    static final String[][] FORBIDDEN = {
            {"system message", "Toast\\."},
            {"button of its own", "new (android\\.widget\\.)?(Button|ImageButton|Switch|SeekBar|ToggleButton|CheckBox|RadioButton)\\("},
            {"text field of its own", "new (android\\.widget\\.)?EditText\\("},
            {"background of its own", "\\.setBackground(Resource|Drawable)?\\((?!Kit\\.|new (android\\.graphics\\.drawable\\.)?ColorDrawable\\(0)|Ui\\.(round|brandGradient)\\(|new (android\\.graphics\\.drawable\\.)?(GradientDrawable|RippleDrawable|StateListDrawable)\\("},
            {"text size of its own", "\\.setTextSize\\((?!Kit\\.)"},
    };

    /** File, kind, how many, why. */
    static final String[][] EXCEPTIONS = {
            {"SubtitleRenderer.java", "text size of its own", "1", "draws subtitles into the video"},
            {"StickerArt.java", "text size of its own", "2", "draws stickers into the video"},
    };

    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** Comments are not code; line breaks stay. */
    static String code(String s) { return s.replaceAll("(?m)^\\s*(//|\\*|/\\*).*$", ""); }

    /** The third argument of the call whose bracket is at i. */
    static String third(String s, int i) {
        int depth = 0, arg = 0, from = i;
        boolean quoted = false;
        for (; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '\\') i++;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '(' || c == '{') depth++;
            else if (c == ')' || c == '}') {
                if (--depth == 0) return "";
            } else if (c == ',' && depth == 1) {
                if (++arg == 2) from = i + 1;
                else if (arg == 3) return s.substring(from, i).trim();
            }
        }
        return "";
    }

    static void components() throws Exception {
        List<String> bad = new ArrayList<>();
        File[] all = SRC.listFiles((d, n) -> n.endsWith(".java"));
        Arrays.sort(all);
        for (File f : all) {
            if (SHARED.contains(f.getName())) continue;
            String s = code(read(f));
            for (String[] r : FORBIDDEN) {
                int may = 0, n = 0;
                for (String[] x : EXCEPTIONS) if (x[0].equals(f.getName()) && x[1].equals(r[0])) may = Integer.parseInt(x[2]);
                StringBuilder where = new StringBuilder();
                Matcher m = Pattern.compile(r[1]).matcher(s);
                while (m.find()) {
                    n++;
                    int line = 1;
                    for (int i = 0; i < m.start(); i++) if (s.charAt(i) == '\n') line++;
                    where.append(' ').append(line);
                }
                if (r[0].startsWith("text size")) for (int i = s.indexOf("Ui.text("); i >= 0; i = s.indexOf("Ui.text(", i + 1)) if (third(s, i + 7).matches("\\d+")) {
                    n++;
                    where.append(" Ui.text ").append(s, i, Math.min(s.length(), i + 50));
                }
                if (n > may) bad.add(f.getName() + ": " + r[0] + ", line" + where);
            }
        }
        check(bad.isEmpty(), "outside the shared components:\n" + String.join("\n", bad));
    }

    /** Section 7: words that are not used any more, as a whole label or inside «» in a text. */
    static final String[] OLD_NAMES = {"Разбить", "Слить", "Влево", "Вправо", "Расшифровка", "Авто-кадр", "Авто-кадр 9:16", "Наложение", "Наложения", "Примагничивание", "Магнит", "Ещё", "Добавить наложение", "Добавить текст", "Сдвиг подсветки слов"};

    static void names() throws Exception {
        List<String> bad = new ArrayList<>();
        for (File f : SRC.listFiles((d, n) -> n.endsWith(".java"))) {
            String s = code(read(f));
            for (String w : OLD_NAMES) if (s.contains("\"" + w + "\"") || s.contains("«" + w + "»")) bad.add(f.getName() + ": " + w);
        }
        check(bad.isEmpty(), "old names: " + bad);
        String guide = read(new File(SRC, "SettingsActivity.java"));
        for (Actions.Kind k : Actions.Kind.values()) {
            List<Actions.Act> all = new ArrayList<>(Arrays.asList(Actions.bar(k)));
            for (Actions.Group g : Actions.more(k)) all.addAll(Arrays.asList(g.acts));
            for (Actions.Act a : all) check(a == Actions.Act.MORE || guide.contains("«" + a.label + "»"), "the guide does not name " + k + " «" + a.label + "»");
        }
    }

    /** Nothing in the interface is smaller than 11. */
    static void sizes() {
        for (int s : new int[]{Kit.TITLE, Kit.PANEL, Kit.BODY, Kit.CHIP, Kit.SMALL, Kit.LABEL, Kit.CAPTION}) check(s >= 11, "text " + s);
        check(Kit.TITLE == 20 && Kit.PANEL == 16 && Kit.BODY == 15 && Kit.SMALL == 13 && Kit.CAPTION == 11 && Kit.LABEL == 12 && Kit.CHIP == 14, "sizes of the spec");
        check(Kit.CARD == 16 && Kit.WINDOW == 24 && Kit.TILE == 14 && Kit.SIDE == 14 && Kit.GAP == 8 && Kit.TOUCH == 48, "radii and gaps of the spec");
        check(TopBar.HEIGHT == 56 && ControlsBar.HEIGHT == 46 && PanelHost.HEAD == 44, "rows of the main screen");
    }

    static void contrast() {
        check(Math.abs(Ui.contrast(0xFFFFFFFF, 0xFF000000) - 21) < 0.01, "white on black");
        int white = 0;
        for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
            double c = Ui.contrast(Ui.onAccent(i), Ui.accent(i));
            check(c >= 3, Ui.THEME_NAMES[i] + ": text on accent " + c);
            if (Ui.onAccent(i) == 0xFFFFFFFF) white++;
            else check(Ui.contrast(0xFFFFFFFF, Ui.accent(i)) < 3, Ui.THEME_NAMES[i] + ": white is kept where it can be read");
        }
        System.out.println("white text on accent in " + white + " of " + Ui.THEME_NAMES.length + " themes");
    }

    static void tabs() {
        check(Arrays.equals(ToolTabs.NAMES, new String[]{"Видео", "Субтитры", "Звук", "Слои", "Фильтры"}), "five tabs in this order");
        check(TimelineView.CUE == 0xFF3C4A7A && TimelineView.WINDOW == 0xFF7B4DFF && TimelineView.STICKER == 0xFFFF8A1F && TimelineView.TITLE == 0xFF3A7BD5 && TimelineView.MUSIC == 0xFF1F7A6B
                && TimelineView.VOICE == 0xFFE5484D && TimelineView.PAUSE == 0xFFFFA23A && TimelineView.FILLER == 0xFFFFE600, "colours of the lanes");
        check(Arrays.equals(LaneLayout.NAMES, new String[]{"Видео поверх", "Стикеры", "Текст", "Музыка и голос"}), "names of the lanes");
    }

    /** Messages known beforehand fit into two lines. */
    static void messages() throws Exception {
        for (File f : SRC.listFiles((d, n) -> n.endsWith(".java"))) {
            Matcher m = Pattern.compile("(?:Message\\.show|toast)\\([^;]*;").matcher(code(read(f)));
            while (m.find()) {
                Matcher q = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(m.group());
                while (q.find()) check(q.group(1).length() <= Message.FITS, f.getName() + ": too long for two lines: " + q.group(1));
            }
        }
    }

    public static void main(String[] a) throws Exception {
        components();
        names();
        sizes();
        contrast();
        tabs();
        messages();
        System.out.println("DesignCheck ok: " + ok);
    }
}
