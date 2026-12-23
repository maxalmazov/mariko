package com.example.autosubs;
import java.io.*;
import java.util.*;
public class SmartCutTest {
  static void w(OutputStream o, short l) throws IOException { o.write(l & 255); o.write((l >> 8) & 255); o.write(l & 255); o.write((l >> 8) & 255); }
  public static void main(String[] a) throws Exception {
    File f = File.createTempFile("ppp", ".pcm");
    // 2 c речь (синус+шум), 1.5 c тишина, 2 c речь
    try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) {
      Random r = new Random(1);
      for (int s = 0; s < 44100*5.5; s++) {
        double t = s/44100.0; boolean speech = t < 2 || t >= 3.5;
        double v = speech ? 0.3*Math.sin(2*Math.PI*220*t)*(0.6+0.4*Math.sin(2*Math.PI*3*t)) : 0.0;
        v += (r.nextDouble()-0.5)*0.004;
        w(o, (short)(v*32767));
      }
    }
    long frames = f.length()/4;
    List<SmartCut.Range> p = SmartCut.findPauses(f, frames, 700000, 150000);
    if (p.size()!=1) throw new RuntimeException("pauses "+p);
    SmartCut.Range x = p.get(0);
    if (Math.abs(x.a-2150000)>60000 || Math.abs(x.b-3350000)>60000) throw new RuntimeException("range "+x);
    if (!SmartCut.findPauses(f, frames, 2000000, 150000).isEmpty()) throw new RuntimeException("long min");
    // филлеры
    Cue c = new Cue(0, 3000000, "Ну э привет как бы мир");
    c.wordStartUs = new long[]{0,300000,700000,1200000,1500000,2000000};
    Set<String> en = new HashSet<>(Arrays.asList(SmartCut.FILLERS));
    List<SmartCut.Hit> h = SmartCut.findFillers(Arrays.asList(c), en);
    if (h.size()!=2 || !h.get(0).word.equals(SmartCut.HESITATION) || !h.get(1).word.equals("как бы")) throw new RuntimeException("fill "+h.size());
    // удаляем с конца
    SmartCut.removeWord(c, 3, 2); SmartCut.removeWord(c, 1, 1);
    if (!c.text.equals("Ну привет мир") || c.wordStartUs.length!=3 || c.wordStartUs[1]!=700000) throw new RuntimeException("rm "+c.text);
    List<SmartCut.Range> rr = SmartCut.normalize(Arrays.asList(new SmartCut.Range(5,9), new SmartCut.Range(1,3), new SmartCut.Range(2,4)), 2);
    if (rr.size()!=2 || rr.get(0).b!=4 || rr.get(1).a!=5) throw new RuntimeException("norm "+rr);
    // AudioFx
    File o = File.createTempFile("qqq", ".pcm");
    for (int fx=1; fx<=4; fx++) {
      AudioFx.apply(f, o, new SoundFx(fx, 0, 0, 0, 0), new Cancel(), null);
      if (o.length()!=f.length()) throw new RuntimeException("len");
      byte[] bb = java.nio.file.Files.readAllBytes(o.toPath());
      int peak=0; for (int i=0;i<bb.length;i+=2){ int v=(short)((bb[i]&255)|(bb[i+1]<<8)); peak=Math.max(peak,Math.abs(v)); }
      if (peak>32767 || peak<3000) throw new RuntimeException("peak "+fx+" "+peak);
      System.out.println("fx"+fx+" peak="+peak);
    }
    // gate: тишина должна стать тише при fx=1
    AudioFx.apply(f, o, new SoundFx(1, 0, 0, 0, 0), new Cancel(), null);
    byte[] bb = java.nio.file.Files.readAllBytes(o.toPath()), ob = java.nio.file.Files.readAllBytes(f.toPath());
    int from = (int)(2.5*44100)*4, to=(int)(3.2*44100)*4; double sa=0, sb=0;
    for (int i=from;i<to;i+=4){ double u=(short)((bb[i]&255)|(bb[i+1]<<8)), v=(short)((ob[i]&255)|(ob[i+1]<<8)); sa+=u*u; sb+=v*v; }
    System.out.println("noise before/after rms: "+Math.sqrt(sb/((to-from)/4))+" / "+Math.sqrt(sa/((to-from)/4)));
    System.out.println("SmartCutTest ok");
  }
}
