package com.example.autosubs;

import android.content.Context;
import android.content.SharedPreferences;

public class StyleSettings {
    public String family = "sans-serif";   // имя семейства или "file:/путь/к/шрифту"
    public boolean bold = true;
    public boolean italic = false;
    public float sizePct = 6f;              // высота текста в % от высоты кадра
    public int posPct = 80;                // центр блока по вертикали, % от верха
    public int posXPct = 50;               // центр блока по горизонтали, % от левого края
    public int rotDeg = 0;                 // поворот, градусы (-180..180)
    public int maxWidthPct = 90;
    public int textColor = 0xFFFFFFFF;
    public int boxColor = 0xFF000000;
    public int boxOpacity = 0;             // 0..100, 0 = без фона
    public int hlMode = 1;                 // подсветка звучащего слова: 0 нет … 7 (см. Highlight)
    public int hlColor = 0xFFFFE600;
    public boolean outline = true;
    public int outlineColor = 0xFF000000;
    public int keywordColor = 0xFF69F0AE;
    public int keywordPct = 100;           // размер ключевых слов, 100..160 % от остальных

    public StyleSettings copy() {
        StyleSettings s = new StyleSettings();
        s.set(this);
        return s;
    }

    /** Берёт все значения из o. Объект остаётся тем же: на него ссылаются редактор, сцена и Project. */
    public void set(StyleSettings o) {
        family = o.family; bold = o.bold; italic = o.italic; sizePct = o.sizePct; posPct = o.posPct;
        posXPct = o.posXPct; rotDeg = o.rotDeg; maxWidthPct = o.maxWidthPct; textColor = o.textColor;
        boxColor = o.boxColor; boxOpacity = o.boxOpacity; hlMode = o.hlMode; hlColor = o.hlColor;
        outline = o.outline; outlineColor = o.outlineColor; keywordColor = o.keywordColor; keywordPct = o.keywordPct;
    }

    public boolean same(StyleSettings o) {
        return java.util.Objects.equals(family, o.family) && bold == o.bold && italic == o.italic && sizePct == o.sizePct
                && posPct == o.posPct && posXPct == o.posXPct && rotDeg == o.rotDeg && maxWidthPct == o.maxWidthPct
                && textColor == o.textColor && boxColor == o.boxColor && boxOpacity == o.boxOpacity
                && hlMode == o.hlMode && hlColor == o.hlColor && outline == o.outline && outlineColor == o.outlineColor
                && keywordColor == o.keywordColor && keywordPct == o.keywordPct;
    }

    public org.json.JSONObject toJson() {
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            o.put("family", family).put("bold", bold).put("italic", italic).put("sizePct", sizePct).put("posPct", posPct)
                    .put("posXPct", posXPct).put("rotDeg", rotDeg).put("maxWidthPct", maxWidthPct).put("textColor", textColor)
                    .put("boxColor", boxColor).put("boxOpacity", boxOpacity).put("hlMode", hlMode).put("hlColor", hlColor)
                    .put("outline", outline).put("outlineColor", outlineColor)
                    .put("keywordColor", keywordColor).put("keywordPct", keywordPct);
        } catch (Exception ignored) { }
        return o;
    }

    public static StyleSettings fromJson(org.json.JSONObject o) {
        StyleSettings s = new StyleSettings();
        s.family = o.optString("family", s.family);
        s.bold = o.optBoolean("bold", s.bold);
        s.italic = o.optBoolean("italic", s.italic);
        s.sizePct = (float) o.optDouble("sizePct", s.sizePct);
        s.posPct = o.optInt("posPct", s.posPct);
        s.posXPct = o.optInt("posXPct", s.posXPct);
        s.rotDeg = o.optInt("rotDeg", s.rotDeg);
        s.maxWidthPct = o.optInt("maxWidthPct", s.maxWidthPct);
        s.textColor = o.optInt("textColor", s.textColor);
        s.boxColor = o.optInt("boxColor", s.boxColor);
        s.boxOpacity = o.optInt("boxOpacity", s.boxOpacity);
        s.hlMode = o.optInt("hlMode", s.hlMode);
        s.hlColor = o.optInt("hlColor", s.hlColor);
        s.outline = o.optBoolean("outline", s.outline);
        s.outlineColor = o.optInt("outlineColor", s.outlineColor);
        s.keywordColor = o.optInt("keywordColor", s.keywordColor);
        s.keywordPct = o.optInt("keywordPct", s.keywordPct);
        return s;
    }

    /** Мои сохранённые стили: название → оформление. */
    public static java.util.LinkedHashMap<String, StyleSettings> mine(Context c) {
        java.util.LinkedHashMap<String, StyleSettings> m = new java.util.LinkedHashMap<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("style", Context.MODE_PRIVATE).getString("mine", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                m.put(o.getString("name"), fromJson(o.getJSONObject("style")));
            }
        } catch (Exception ignored) { }
        return m;
    }

    public static void saveMine(Context c, java.util.Map<String, StyleSettings> m) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (java.util.Map.Entry<String, StyleSettings> e : m.entrySet())
                a.put(new org.json.JSONObject().put("name", e.getKey()).put("style", e.getValue().toJson()));
        } catch (Exception ignored) { }
        c.getSharedPreferences("style", Context.MODE_PRIVATE).edit().putString("mine", a.toString()).apply();
    }

    public static StyleSettings load(Context c) {
        SharedPreferences p = c.getSharedPreferences("style", Context.MODE_PRIVATE);
        StyleSettings s = new StyleSettings();
        if (!p.getBoolean("v3", false)) {   // версия 2.2: по умолчанию без фона
            p.edit().putBoolean("v3", true).remove("boxOpacity").remove("sizePct").remove("posPct").apply();
        }
        s.family = p.getString("family", s.family);
        s.bold = p.getBoolean("bold", s.bold);
        s.italic = p.getBoolean("italic", s.italic);
        s.sizePct = p.getFloat("sizeF", s.sizePct);
        s.posPct = p.getInt("posPct", s.posPct);
        s.posXPct = p.getInt("posXPct", s.posXPct);
        s.rotDeg = p.getInt("rotDeg", s.rotDeg);
        s.maxWidthPct = p.getInt("maxWidthPct", s.maxWidthPct);
        s.textColor = p.getInt("textColor", s.textColor);
        s.boxColor = p.getInt("boxColor", s.boxColor);
        s.boxOpacity = p.getInt("boxOpacity", s.boxOpacity);
        s.hlMode = p.getInt("hlMode", s.hlMode);
        s.hlColor = p.getInt("hlColor", s.hlColor);
        s.outline = p.getBoolean("outline", s.outline);
        s.outlineColor = p.getInt("outlineColor", s.outlineColor);
        s.keywordColor = p.getInt("keywordColor", s.keywordColor);
        s.keywordPct = p.getInt("keywordPct", s.keywordPct);
        return s;
    }

    public void save(Context c) {
        c.getSharedPreferences("style", Context.MODE_PRIVATE).edit()
                .putString("family", family).putBoolean("bold", bold).putBoolean("italic", italic)
                .putFloat("sizeF", sizePct).putInt("posPct", posPct).putInt("posXPct", posXPct).putInt("rotDeg", rotDeg)
                .putInt("maxWidthPct", maxWidthPct)
                .putInt("textColor", textColor).putInt("boxColor", boxColor).putInt("boxOpacity", boxOpacity)
                .putInt("hlMode", hlMode).putInt("hlColor", hlColor).putBoolean("outline", outline).putInt("outlineColor", outlineColor)
                .putInt("keywordColor", keywordColor).putInt("keywordPct", keywordPct).apply();
    }
}
