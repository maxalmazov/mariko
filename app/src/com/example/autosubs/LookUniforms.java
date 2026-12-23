package com.example.autosubs;

import android.opengl.GLES20;

/** Цвет кадра в шейдере Filters.FRAG: фильтр, коррекция, светлые и тени. Один и тот же код для просмотра, фото, окошек и экспорта. */
final class LookUniforms {
    private final int cm, off, am, ao, str, style, tone, texel, blur;

    LookUniforms(int prog) {
        cm = GLES20.glGetUniformLocation(prog, "uCM");
        off = GLES20.glGetUniformLocation(prog, "uOff");
        am = GLES20.glGetUniformLocation(prog, "uAM");
        ao = GLES20.glGetUniformLocation(prog, "uAO");
        str = GLES20.glGetUniformLocation(prog, "uStrength");
        style = GLES20.glGetUniformLocation(prog, "uStyle");
        tone = GLES20.glGetUniformLocation(prog, "uTone");
        texel = GLES20.glGetUniformLocation(prog, "uTexel");
        blur = GLES20.glGetUniformLocation(prog, "uBlur");
    }

    /** w, h — размер картинки в точках: от него зависят линии стилизаций. */
    void set(int filter, int filterPct, int[] adj, float w, float h) {
        boolean st = Filters.isStyle(filter);
        matrix(cm, off, Filters.matrix(st ? 0 : filter));
        matrix(am, ao, Filters.adjust(adj[0], adj[1], adj[2], adj[3], adj[4]));
        GLES20.glUniform1f(str, filter == 0 ? 0f : filterPct / 100f);
        int k = Filters.styleIndex(filter);
        GLES20.glUniform1i(style, k);
        GLES20.glUniform2f(tone, Tone.highlights(adj), Tone.shadows(adj));
        w = Math.max(1, w);
        h = Math.max(1, h);
        GLES20.glUniform2f(texel, 1f / w, 1f / h);
        GLES20.glUniform1f(blur, Filters.blurPx(k, Math.round(Math.max(w, h))));
    }

    private static void matrix(int m4, int offset, float[] m) {
        GLES20.glUniformMatrix4fv(m4, 1, false, Filters.glMat4(m), 0);
        GLES20.glUniform4fv(offset, 1, Filters.glOffset(m), 0);
    }
}
