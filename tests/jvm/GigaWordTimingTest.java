package com.example.autosubs;
import java.util.*;
public class GigaWordTimingTest {
  public static void main(String[] a) {
    // 7 с речи (кусок 7.5 с), метки сжаты в 4 раза: все в первых 1.8 с
    String[] tk = {"▁при","вет","▁как","▁дела","▁у","▁меня","▁всё","▁хорошо"};
    float[] ts = {0.25f,0.35f,0.6f,0.8f,1.0f,1.2f,1.5f,1.8f};
    GigaEngine.rescaled = 0;
    List<CueBuilder.Word> w = GigaEngine.wordsFrom(tk, ts, 7.5, 10.0);
    double last = w.get(w.size()-1).s;
    if (GigaEngine.rescaled != 1 || last < 10 + 5.5 || w.get(0).s < 10.2) throw new RuntimeException("bad " + last + " r=" + GigaEngine.rescaled);
    // нормальные метки не трогаем
    float[] ok = {0.25f,0.9f,1.6f,2.8f,3.9f,4.8f,5.6f,6.7f};
    GigaEngine.rescaled = 0;
    w = GigaEngine.wordsFrom(tk, ok, 7.5, 0);
    if (GigaEngine.rescaled != 0 || Math.abs(w.get(1).s - 1.6) > 1e-6) throw new RuntimeException("touched");
    // без меток — равномерно по всей речи
    w = GigaEngine.wordsFrom(tk, null, 7.5, 0);
    if (w.get(w.size()-1).s < 5.0) throw new RuntimeException("fallback " + w.get(w.size()-1).s);
    // посимвольная модель: «▁» отдельным токеном, буквы без приставки
    String[] ch = {"п","р","и","в","е","т","▁","к","а","к","▁","д","е","л","а","."};
    float[] cts = new float[ch.length];
    for (int i = 0; i < ch.length; i++) cts[i] = 0.6f + i * 0.33f;
    w = GigaEngine.wordsFrom(ch, cts, 7.0, 0, 0.6, 6.0);
    if (w.size() != 3 || !w.get(0).w.equals("привет") || !w.get(2).w.equals("дела.")) throw new RuntimeException("chars " + w.size() + w.get(0).w);
    System.out.println("GigaWordTimingTest ok");
  }
}
