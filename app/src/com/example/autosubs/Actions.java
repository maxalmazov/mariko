package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/**
 * Что можно сделать с выбранным объектом: главные действия — на панели, остальные — под тремя точками, группами.
 * Одна таблица на всё приложение; тест следит, чтобы ни одно действие не потерялось и не повторялось.
 */
final class Actions {
    private Actions() { }

    enum Kind { VIDEO, PHOTO, MUSIC, VOICE, WINDOW, STICKER, TITLE, SUBTITLE }

    enum Act {
        SPLIT("Разрезать", R.drawable.ic_cut),
        SPEED("Скорость", R.drawable.ic_speed),
        VOLUME("Громкость", R.drawable.ic_volume),
        FRAME("Кадр", R.drawable.ic_crop),
        FILTERS("Фильтры", R.drawable.ic_filter),
        COPY("Копия", R.drawable.ic_overlay),
        DELETE("Удалить", R.drawable.ic_delete),
        PHOTO("Фото", R.drawable.ic_photo),
        ADJUST("Коррекция", R.drawable.ic_style),
        MASK("Маска", R.drawable.ic_mask),
        STEADY("Стабилизация", R.drawable.ic_steady),
        FACES("Следить за лицом", R.drawable.ic_face),
        ZOOM("Приближение", R.drawable.ic_add),
        PAUSES("Вырезать паузы", R.drawable.ic_cut),
        FILLERS("Слова-паразиты", R.drawable.ic_text),
        TRANSCRIPT("Монтаж по тексту", R.drawable.ic_list),
        CHECK("Проверить звук", R.drawable.ic_check),
        LEFT("Левее", R.drawable.ic_back),
        RIGHT("Правее", R.drawable.ic_forward),
        FREEZE("Стоп-кадр", R.drawable.ic_pause),
        TRANSITION("Переход", R.drawable.ic_video),
        START("Начать здесь", R.drawable.ic_back),
        END("Закончить здесь", R.drawable.ic_forward),
        LOOK("Вид", R.drawable.ic_style),
        TEXT("Текст", R.drawable.ic_title),
        APPEAR("Появление", R.drawable.ic_up),
        MOTION("Движение", R.drawable.ic_sticker),
        CHROMA("Хромакей", R.drawable.ic_filter),
        TRIM("Обрезка", R.drawable.ic_cut),
        FX("Обработка", R.drawable.ic_settings),
        FADES("Появление и затухание", R.drawable.ic_up),
        POINTS("Точки громкости", R.drawable.ic_volume),
        DUCK("Тише под речью", R.drawable.ic_mic),
        PLAYBACK("Повтор и звук", R.drawable.ic_redo),
        SUBS("Субтитры дорожки", R.drawable.ic_text),
        ADD("Добавить", R.drawable.ic_add),
        MERGE("Склеить", R.drawable.ic_text),
        LIST("Все субтитры", R.drawable.ic_list),
        ALL("Весь текст", R.drawable.ic_text),
        SHIFT("Сдвиг подсветки", R.drawable.ic_forward),
        LOAD("Загрузить .srt", R.drawable.ic_download),
        SAVE("Сохранить .srt", R.drawable.ic_save),
        AGAIN("Распознать заново", R.drawable.ic_mic),
        CLEAR("Удалить все", R.drawable.ic_delete),
        /** Плитка без подписи, только три точки. */
        MORE("Другие действия", R.drawable.ic_more);

        final String label;
        final int icon;

        Act(String label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    /** Как открывается действие: сразу делает, настраивается на низкой панели, на крупном видео, в маленьком окне или в своём окне. */
    enum Mode { NOW, ADJUST, FOCUS, SMALL, WINDOW }

    static Mode mode(Kind k, Act a) {
        switch (a) {
            case VOLUME: case PHOTO: case ADJUST: case STEADY: case FACES: case LOOK: case TEXT: case APPEAR: case MOTION: case CHROMA:
            case TRIM: case FX: case FADES: case POINTS: case DUCK: case PLAYBACK: case SUBS: return Mode.ADJUST;
            case SPEED: return k == Kind.WINDOW ? Mode.SMALL : Mode.ADJUST;
            case FILTERS: return k == Kind.WINDOW ? Mode.ADJUST : Mode.NOW;   // у части — это вкладка «Фильтры»
            case MASK: case ZOOM: case FRAME: return Mode.FOCUS;
            case TRANSITION: return Mode.SMALL;
            case PAUSES: case FILLERS: case TRANSCRIPT: case CHECK: case MORE:
            case LIST: case ALL: case SHIFT: case LOAD: case SAVE: case AGAIN: case CLEAR: return Mode.WINDOW;
            default: return Mode.NOW;
        }
    }

    static final class Group {
        final String title;
        final Act[] acts;

        Group(String title, Act... acts) {
            this.title = title;
            this.acts = acts;
        }
    }

    /** Панель объекта: ровно один ряд или два по четыре, последней всегда идут три точки. */
    static Act[] bar(Kind k) {
        switch (k) {
            case VIDEO: return new Act[]{Act.SPLIT, Act.SPEED, Act.VOLUME, Act.FRAME, Act.FILTERS, Act.COPY, Act.DELETE, Act.MORE};
            case PHOTO: return new Act[]{Act.SPLIT, Act.PHOTO, Act.FRAME, Act.FILTERS, Act.ADJUST, Act.COPY, Act.DELETE, Act.MORE};
            case MUSIC:
            case VOICE: return new Act[]{Act.SPLIT, Act.START, Act.COPY, Act.VOLUME, Act.FX, Act.POINTS, Act.DELETE, Act.MORE};
            case WINDOW: return new Act[]{Act.SPLIT, Act.START, Act.COPY, Act.LOOK, Act.CHROMA, Act.MOTION, Act.DELETE, Act.MORE};
            case STICKER: return new Act[]{Act.COPY, Act.LOOK, Act.DELETE, Act.MORE};
            case SUBTITLE: return new Act[]{Act.ADD, Act.SPLIT, Act.MERGE, Act.LIST, Act.ALL, Act.TRANSCRIPT, Act.DELETE, Act.MORE};
            default: return new Act[]{Act.TEXT, Act.COPY, Act.DELETE, Act.MORE};
        }
    }

    static List<Group> more(Kind k) {
        List<Group> g = new ArrayList<>();
        switch (k) {
            case VIDEO:
                g.add(new Group("Картинка", Act.ZOOM, Act.ADJUST, Act.MASK, Act.STEADY, Act.FACES));
                g.add(new Group("Речь", Act.PAUSES, Act.FILLERS, Act.TRANSCRIPT, Act.CHECK));
                g.add(new Group("Порядок", Act.LEFT, Act.RIGHT, Act.FREEZE, Act.TRANSITION));
                break;
            case PHOTO:
                g.add(new Group("Картинка", Act.MASK));
                g.add(new Group("Порядок", Act.LEFT, Act.RIGHT, Act.TRANSITION));
                break;
            case MUSIC:
                g.add(new Group("Звук", Act.FADES, Act.DUCK));
                g.add(new Group("Видео и речь", Act.PLAYBACK, Act.SUBS));
                break;
            case VOICE:
                g.add(new Group("Звук", Act.FADES));
                g.add(new Group("Видео и речь", Act.PLAYBACK, Act.SUBS));
                break;
            case WINDOW:
                g.add(new Group("Картинка", Act.FILTERS, Act.ADJUST, Act.MASK, Act.FRAME));
                g.add(new Group("Время", Act.SPEED, Act.TRIM));
                g.add(new Group("Звук", Act.VOLUME));
                break;
            case STICKER:
                g.add(new Group("Время", Act.START, Act.END, Act.MOTION));
                break;
            case SUBTITLE:
                g.add(new Group("Текст", Act.SHIFT));
                g.add(new Group("Файл", Act.LOAD, Act.SAVE));
                g.add(new Group("Речь", Act.AGAIN, Act.CLEAR));
                break;
            default:
                g.add(new Group("Вид", Act.LOOK, Act.APPEAR));
                g.add(new Group("Время", Act.START, Act.END, Act.MOTION));
        }
        return g;
    }
}
