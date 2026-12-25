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
   - On a 360 x 640 dp screen the panel cannot take 38 % while the video keeps 150 dp. The video wins and the panel is lower. Lanes without
     the selected object are not shown while there is no room for them.
   - With a large system font the longest labels do not fit into three columns of tiles. Such a group gets two, because words are never broken.
   - The row of controls is 46 high and the header of the panel 44, so what is pressed in them is not 48 high.
   - "Речь" in "Вид таймлайна" is missing: Android has no such mark on the timeline.
9. **Decided by the owner in December 2026, different from `docs/design.md`.** The iOS version should follow:
   - Section 4: the panel has the same height with every size of the timeline (not 46 % and 28 %). A larger timeline takes its place from the
     video, never from the panel.
   - Section 5: the tile and the page of "Слои" are called "Видео", not "Видео поверх". The lane keeps its name.
10. **Section 11 on Android** (4.9.28):
   - A mask of a small window, and the result of the chroma key, are shown with the view enlarged to the window, up to 8 times.
   - "Результат" of the chroma key is three pages ("Порог", "Мягкость края", "Убрать оттенок") next to "Цвет".
   - "Приближение" has four pages, the points are dragged on the strip of time, because the timeline is not there.
   - With a large system font on the smallest screen the bottom bar of the focus mode scrolls; it never takes more than 25 %.
   - Sound effects cannot be compared by holding the video: only filters, colour correction and the chroma key can.
11. **Sections 5 to 10 on Android** (4.9.30):
   - The window of export is called "Экспорт видео"; its button is "Сохранить видео". "Язык дорожки" and "Куда сохранить" follow "Субтитры".
   - Questions with two answers ("Удалить проект?", "Заменить субтитры?") and errors stay dialogs; the row with the cross is for windows with content.
   - "Кривая скорости" replaces "Скорость 1×" on the tile of a part with a curve, because such a part has no single speed.
   - Models, the address of the download and the diagnostics of recognition are inside "Распознавание речи"; hints and the diagnostics of
     performance are inside "О приложении".
   - The lane and the group for folding keep the name "Видео поверх", so it is not taken for the main video.
   - Words in "Монтаж по тексту" are as high as a line of text, not 48: they are a text that is read.
   - A selected window has a lower lane on a screen under 700 dp while a panel is open, so the video keeps 150 dp.
12. **Decided by the owner after trying part C, different from sections 5 and 6 of `docs/design.md`.** The iOS version should follow:
   - A bar of actions has four or eight tiles, the three dots last, and no empty places:
     - Photo: Разрезать, Фото, Кадр, Фильтры, Коррекция, Копия, Удалить.
     - Music and voice: Разрезать, Начать здесь, Копия, Громкость, Обработка, Точки громкости, Удалить.
     - Video on top: Разрезать, Начать здесь, Копия, Вид, Хромакей, Движение, Удалить.
     - Sticker and photo on top: Копия, Вид, Удалить. Text: Текст, Копия, Удалить.
     - Subtitle: Добавить, Разрезать, Склеить, Все субтитры, Весь текст, Монтаж по тексту, Удалить.
     - What moved out of a bar is in the groups under the three dots; nothing is lost.
   - Other groups of tiles are divided evenly, and every row takes the whole width (5 tiles are 3 and 2).
   - "Слои" has a fourth tile, "Фото".
