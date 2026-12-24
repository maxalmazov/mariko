package com.example.autosubs;

/** While the keyboard is open the field is above it, and the preview gets what is left. */
public class TypingRoomTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** Height above the keyboard minus the top bar (56), "Готово" (48) and the paddings (22), dp. */
    static int left(int screen, int bars, int keyboard) { return screen - bars - keyboard - 56 - 48 - 22; }

    public static void main(String[] a) {
        // an ordinary phone, 411 x 869 dp
        int l = left(869, 72, 290), p = TypingRoom.panel(l, 110, 55);
        check(p == Math.round(l * 0.62f), "62 % for the panel: " + p);
        check(l - p >= 110, "a small preview stays");
        // a small phone, 360 x 640 dp, with a one line field
        l = left(640, 72, 260);
        p = TypingRoom.panel(l, 110, 55);
        check(l == 182 && p == 72, "the preview keeps its 110: " + p);
        // the same with three lines: the field wins
        p = TypingRoom.panel(l, 110, 95);
        check(p == 95 && l - p == 87, "the preview shrinks");
        // the largest font of the system, three lines
        p = TypingRoom.panel(l, 110, 170);
        check(p == 170, "almost everything goes to the field");
        // a tall keyboard with suggestions and a number row
        l = left(640, 72, 340);
        p = TypingRoom.panel(l, 110, 95);
        check(l == 102 && p == 95, "the field is whole: " + p);
        check(TypingRoom.panel(l, 110, 170) == 102, "never more than there is");
        check(TypingRoom.panel(-20, 110, 95) == 0, "no room at all");
        for (int left = 0; left < 900; left += 7) for (int f = 0; f < 300; f += 11) {
            p = TypingRoom.panel(left, 110, f);
            check(p >= Math.min(left, f) && p <= left, "the field always wins: " + left + " " + f);
        }

        // scrolling: view 200, content 600
        check(TypingRoom.scroll(0, 200, 600, 50, 120, 60, 80) == 0, "visible: nothing moves");
        check(TypingRoom.scroll(0, 200, 600, 180, 260, 190, 210) == 60, "down to the bottom of the field");
        check(TypingRoom.scroll(300, 200, 600, 180, 260, 190, 210) == 180, "up to its top");
        check(TypingRoom.scroll(0, 200, 600, 100, 500, 440, 460) == 260, "a field taller than the view: the line with the cursor");
        check(TypingRoom.scroll(500, 200, 600, 580, 640, 590, 600) == 400, "not past the end");

        check(TypingRoom.docked(800, 2280), "an ordinary keyboard");
        check(!TypingRoom.docked(0, 2280), "a floating keyboard takes nothing");
        check(!TypingRoom.docked(130, 2280), "a strip of suggestions is not a keyboard");
        System.out.println("TypingRoomTest ok: " + ok);
    }
}
