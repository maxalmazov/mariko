package com.example.autosubs;
import java.util.*;
public class SrtTest {
  public static void main(String[] a) {
    String t = "﻿1\r\n00:00:01,200 --> 00:00:03,450\r\nПривет, <i>мир</i>\r\nвторая\r\n\r\n2\n00:01:00.5 --> 00:01:02.000\nДа.\n\n3\nнет времени\n";
    List<Cue> c = Srt.parse(t);
    if (c.size()!=2 || c.get(0).startUs!=1200000 || c.get(0).endUs!=3450000 || !c.get(0).text.equals("Привет, мир вторая") || c.get(1).startUs!=60500000L) throw new RuntimeException("srt "+c.size()+ (c.size()>0?c.get(0).text:""));
    String back = CueBuilder.toSrt(c);
    if (Srt.parse(back).size()!=2) throw new RuntimeException("roundtrip");
    System.out.println("SrtTest ok");
  }
}
