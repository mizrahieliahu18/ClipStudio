package com.clipstudio.local;
import java.nio.file.*;
public class Lab { static String rd(String f) throws Exception { return new String(Files.readAllBytes(Paths.get("lab/" + f)), "UTF-8"); }
  public static void main(String[] a) throws Exception { String[] ideas = {rd("ideas.txt")}; String said = rd("said.txt"), T = "Yo para mi querido"; String out;
    if (a[0].equals("plan")) out = ClassPlan.ask(ideas, T);
    else { ClassPlan p = ClassPlan.read(rd("plan.txt"), ideas, new int[]{ClassWays.words(said)}); if (p == null) { System.out.println("CLASE el plan no sirvió"); System.exit(3); } System.out.println("CLASE plan: " + p.note());
      out = rd("narrador.txt") + "\n\nVOZ DEL AUTOR PARA REDACTAR (solo cómo escribe: los hechos salen únicamente de la transcripción, nunca de estos textos):\n" + rd("estilo_ejemplo.txt") + "\n\nTÍTULO DE LA CLASE: " + T + "\n" + p.forSection(0, said) + p.how(0); }
    Files.write(Paths.get("lab/ask.txt"), out.getBytes("UTF-8")); } }
