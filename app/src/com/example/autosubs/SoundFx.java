package com.example.autosubs;

/** Настройки обработки одного звука: пресет. Неизменяемые; key различает готовые файлы. */
final class SoundFx {
    final int preset;

    SoundFx(int preset) { this.preset = preset; }

    static SoundFx of(Clip c) { return new SoundFx(c.fx); }

    static SoundFx of(AudioItem a) { return new SoundFx(a.fx); }

    /** Звук остаётся как есть. */
    boolean neutral() { return preset <= 0; }

    String key() { return neutral() ? "" : "p" + preset; }
}
