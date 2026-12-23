package com.example.autosubs;

/** Поворот снимка по метке EXIF (1..8). Чистая логика — проверяется тестом. */
final class ExifTurn {
    private ExifTurn() { }

    /** Ширина и высота меняются местами. */
    static boolean swaps(int o) { return o >= 5 && o <= 8; }

    /** Точка снимка w×h → точка повёрнутого: x' = m[0]x + m[1]y + m[2], y' = m[3]x + m[4]y + m[5]. */
    static float[] matrix(int o, int w, int h) {
        switch (o) {
            case 2: return new float[]{-1, 0, w, 0, 1, 0};
            case 3: return new float[]{-1, 0, w, 0, -1, h};
            case 4: return new float[]{1, 0, 0, 0, -1, h};
            case 5: return new float[]{0, 1, 0, 1, 0, 0};
            case 6: return new float[]{0, -1, h, 1, 0, 0};
            case 7: return new float[]{0, -1, h, -1, 0, w};
            case 8: return new float[]{0, 1, 0, -1, 0, w};
            default: return new float[]{1, 0, 0, 0, 1, 0};
        }
    }
}
