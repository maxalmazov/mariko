# Design notes

Visual problems found while working on functions. They are left as they are until the design of the Android and iOS versions
is unified. Screenshots are from the emulator. The common design is described in `docs/design.md`; what it has solved is marked.

1. **Solved in 4.9.27** (five tabs of one size). **Tab labels.** "Наложение" is cut when a panel is open, and the labels have different sizes. On a 360 x 640 dp screen with a
   larger system font "Субтитры", "Стикеры" and "Фильтры" are cut too.
   ![](design-notes/tab-labels.jpg)
2. **Solved in 4.9.27** (messages lie at the top of the video). **Messages cover the buttons of the open panel.** A toast lies on the tile that was just pressed or on the next one.
   ![](design-notes/message-over-panel.jpg)
3. **"Субтитров пока нет" stays after the first subtitle was added by hand,** until the panel is opened again.
   ![](design-notes/no-subtitles-text.jpg)
4. **Swatches do not show a colour that is not in the palette.** The default colour of key words (light green, `69F0AE`) is not among
   them, so no swatch looks selected, and after a change the default comes back only through "+" or undo.
   ![](design-notes/keyword-colour.jpg)
5. **Solved in 4.9.27.** **The field in "Название проекта" touches the edges of the window;** the other windows have margins.
   ![](design-notes/rename-window.jpg)
6. **The card with key words is below the fold** of the panel "Текст и время": it is not seen until the panel is scrolled.
7. **"Поп" without key words** can move the last word of a full line to the next line while it is large. Lines with key words do not do
   that. Changing it for all lines would change how old projects look.
8. **Open questions of the spec** (`docs/design.md`), decided on Android for now:
   - On a 360 x 640 dp screen the panel cannot take 38 % while the video keeps 150 dp. The video wins and the panel is lower. Folded lanes
     and the subtitle lane are not shown there at all while a panel is open, and the timeline is compact for that time.
   - With a large system font the longest labels do not fit into three columns of tiles. Such a group gets two, because words are never broken.
   - The row of controls is 46 high and the header of the panel 44, so what is pressed in them is not 48 high.
   - "Речь" in "Вид таймлайна" is missing: Android has no such mark on the timeline.
