package com.arthenica.smartexception.java;

/**
 * Замена библиотеки smart-exception, которую FFmpegKit вызывает только для текста ошибок.
 * Оригинал тянет ещё одну библиотеку (smart-exception-common); здесь хватает стандартного вывода стека.
 */
public final class Exceptions {
    private Exceptions() {}

    public static String getStackTraceString(Throwable t) {
        return android.util.Log.getStackTraceString(t);
    }
}
