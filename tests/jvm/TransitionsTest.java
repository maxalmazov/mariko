package com.example.autosubs;
import java.util.*;
public class TransitionsTest {
  public static void main(String[] a) {
    List<Clip> l = new ArrayList<>();
    Clip c1 = new Clip(); c1.durationUs = 4000000; Clip c2 = new Clip(); c2.durationUs = 3000000; c2.trans = 1; c2.transUs = 800000;
    l.add(c1); l.add(c2);
    float[] r = Trans.at(l, 0, 1000000); if (r[1] != 0) throw new RuntimeException("mid");
    r = Trans.at(l, 0, 3800000); if (r[0] != 1 || r[2] != 1 || Math.abs(r[1]-0.5f)>1e-3) throw new RuntimeException("out "+Arrays.toString(r));
    r = Trans.at(l, 1, 100000); if (r[0] != 1 || r[2] != 0 || Math.abs(r[1]-0.75f)>1e-3) throw new RuntimeException("in "+Arrays.toString(r));
    r = Trans.at(l, 1, 600000); if (r[1] != 0) throw new RuntimeException("after");
    Clip t = c2.splitAt(1000000); if (t.trans != 0) throw new RuntimeException("split trans on tail");
    // prepareCues
    List<Cue> cs = new ArrayList<>();
    Cue q = new Cue(0, 5000000, "Раз два три четыре"); q.wordStartUs = new long[]{0, 1000000, 3000000, 4000000};
    cs.add(q);
    SmartCut.prepareCues(cs, Arrays.asList(new SmartCut.Range(1800000, 2800000)));
    if (cs.size()!=2 || !cs.get(0).text.equals("Раз два") || !cs.get(1).text.equals("три четыре") || cs.get(0).endUs!=1800000 || cs.get(1).startUs!=2800000) throw new RuntimeException("prep "+cs.size()+cs.get(0).text);
    System.out.println("TransitionsTest ok");
  }
}
