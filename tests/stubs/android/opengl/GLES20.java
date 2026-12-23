package android.opengl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Records uniforms instead of drawing, so a test can read them or replay them in a real shader (tests/gl). */
public final class GLES20 {
    public static final List<String> NAMES = new ArrayList<>();
    public static final Map<String, float[]> SET = new LinkedHashMap<>();

    public static int glGetUniformLocation(int prog, String name) {
        if (!NAMES.contains(name)) NAMES.add(name);
        return NAMES.indexOf(name);
    }

    private static void put(int l, float... v) { SET.put(NAMES.get(l), v); }

    public static void glUniform1f(int l, float a) { put(l, a); }
    public static void glUniform1i(int l, int a) { put(l, a); }
    public static void glUniform2f(int l, float a, float b) { put(l, a, b); }
    public static void glUniform3f(int l, float a, float b, float c) { put(l, a, b, c); }
    public static void glUniform4f(int l, float a, float b, float c, float d) { put(l, a, b, c, d); }
    public static void glUniform4fv(int l, int n, float[] v, int off) { put(l, v.clone()); }
    public static void glUniformMatrix4fv(int l, int n, boolean t, float[] v, int off) { put(l, v.clone()); }
}
