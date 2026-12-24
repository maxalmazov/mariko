package com.example.autosubs;

import static com.example.autosubs.Actions.Act;

/**
 * Панель объекта с плитками действий. Действие с ползунками открывается в режиме настройки (docs/design.md, 11.1):
 * панель показывает только его, без плиток и вкладок, а стрелка назад возвращает к плиткам.
 */
abstract class SectionPanel implements ActionBar.Host {
    final EditorActivity e;
    /** Имя панели в редакторе. */
    final String name;
    private Act section;

    SectionPanel(EditorActivity e, String name) {
        this.e = e;
        this.name = name;
    }

    /** Есть что настраивать: объект выбран и у него есть это действие. */
    abstract boolean can(Act a);

    /** Открытое действие или null — видны плитки. */
    final Act section() {
        if (section != null && !can(section)) section = null;
        return section;
    }

    String title() { return section.label; }

    void reset() { section = null; }

    @Override public void adjust(Act a) {
        section = a;
        e.forceTop = true;
        e.showPanel(name);
    }

    /** Куда ведёт стрелка назад из режима настройки. */
    String leave() {
        section = null;
        return name;
    }

    /** Убирает эффект открытого действия и возвращает, как вернуть его обратно; null — показывать без него нечего. */
    Runnable without() { return null; }
}
