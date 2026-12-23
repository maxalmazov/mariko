package com.example.autosubs;

import java.util.List;

/** Ищет лица на одном кадре. Всё остальное о способе поиска не знает: детектор меняется заменой одного класса. */
interface FaceFinder {
    /** Кадр в правильном положении, сторона до 480. Прямоугольники лиц {слева, сверху, ширина, высота}, доли кадра. */
    List<double[]> find(Gray g) throws Exception;

    /**
     * Лицо по точке между глаз и расстоянию между ними, точки кадра. Пропорции — как у рамки Vision: от бровей до подбородка.
     * null — неправдоподобно: слишком мелкое, крупнее кадра или детектор сам не уверен.
     */
    static double[] byEyes(double x, double y, double eyes, double confidence, int w, int h) {
        if (!(confidence >= 0.4) || !(eyes >= 7) || eyes > w * 0.45 || eyes > h * 0.45) return null;
        double side = eyes * 2.3, cy = y + eyes * 0.35;
        if (x < 0 || x > w || cy < 0 || cy > h) return null;
        return new double[]{(x - side / 2) / w, (cy - side / 2) / h, side / w, side / h};
    }
}
