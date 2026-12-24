# Design notes

Visual problems found while working on functions. They are left as they are until the design of the Android and iOS versions
is unified. Screenshots are from the emulator.

1. **Tab labels.** "Наложение" is cut when a panel is open, and the labels have different sizes. On a 360 x 640 dp screen with a
   larger system font "Субтитры", "Стикеры" and "Фильтры" are cut too.
   ![](design-notes/tab-labels.jpg)
2. **Messages cover the buttons of the open panel.** A toast lies on the tile that was just pressed or on the next one.
   ![](design-notes/message-over-panel.jpg)
3. **"Субтитров пока нет" stays after the first subtitle was added by hand,** until the panel is opened again.
   ![](design-notes/no-subtitles-text.jpg)
4. **Swatches do not show a colour that is not in the palette.** The default colour of key words (light green, `69F0AE`) is not among
   them, so no swatch looks selected, and after a change the default comes back only through "+" or undo.
   ![](design-notes/keyword-colour.jpg)
5. **The field in "Название проекта" touches the edges of the window;** the other windows have margins.
   ![](design-notes/rename-window.jpg)
6. **The card with key words is below the fold** of the panel "Текст и время": it is not seen until the panel is scrolled.
7. **"Поп" without key words** can move the last word of a full line to the next line while it is large. Lines with key words do not do
   that. Changing it for all lines would change how old projects look.
