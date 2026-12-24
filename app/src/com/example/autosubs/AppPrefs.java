package com.example.autosubs;

import android.content.Context;
import android.content.SharedPreferences;

/** Настройки приложения (экран «Настройки»). */
public final class AppPrefs {
    public boolean autoRecognize = true;   // после добавления видео сразу распознавать речь
    public int maxChars = 40;              // длина строки субтитра
    public int quality = 1080;             // качество экспорта по умолчанию
    public int fps = 30;                   // кадров в секунду по умолчанию
    public int aspectIdx = 0;              // формат кадра по умолчанию
    public int bitrateLevel = 1;           // 0 — экономный, 1 — обычный, 2 — высокий
    public boolean hevc = false;           // кодек экспорта: HEVC вместо H.264
    public boolean hints = true;           // подсказки
    public boolean autoEmoji = false;      // поиск ключевых слов сразу подбирает эмодзи

    private AppPrefs() {}

    public static AppPrefs load(Context c) {
        SharedPreferences p = c.getSharedPreferences("app", Context.MODE_PRIVATE);
        AppPrefs a = new AppPrefs();
        a.autoRecognize = p.getBoolean("autoRecognize", a.autoRecognize);
        a.maxChars = p.getInt("maxChars", a.maxChars);
        a.quality = p.getInt("quality", a.quality);
        a.aspectIdx = p.getInt("aspectIdx", a.aspectIdx);
        a.fps = p.getInt("fps", a.fps);
        a.bitrateLevel = p.getInt("bitrateLevel", a.bitrateLevel);
        a.hevc = p.getBoolean("hevc", a.hevc);
        a.hints = p.getBoolean("hints", a.hints);
        a.autoEmoji = p.getBoolean("autoEmoji", a.autoEmoji);
        return a;
    }

    public void save(Context c) {
        c.getSharedPreferences("app", Context.MODE_PRIVATE).edit()
                .putBoolean("autoRecognize", autoRecognize).putInt("maxChars", maxChars)
                .putInt("quality", quality).putInt("fps", fps).putInt("aspectIdx", aspectIdx)
                .putInt("bitrateLevel", bitrateLevel).putBoolean("hevc", hevc).putBoolean("hints", hints)
                .putBoolean("autoEmoji", autoEmoji).apply();
    }
}
