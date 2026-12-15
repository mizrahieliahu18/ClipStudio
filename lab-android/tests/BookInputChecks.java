package com.derashtudio.locallab;
import java.util.*;
public final class BookInputChecks{
 static int count;
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);count++;}
 public static void main(String[] args){
  String marked="בֵּית־מִדְרָשׁ׃";ok(BookInput.strip(marked).equals("בית־מדרש׃"),"punctuation");
  ok(BookInput.prepare(marked,BookInput.RAW).equals(marked),"raw unchanged");
  for(int i=1;i<=176;i++)ok(BookInput.value(BookInput.numeral(i))==i,"roundtrip "+i);
  ok(BookInput.value("ט״ו")==15&&BookInput.value("טז")==16,"15 and 16");
  ok(BookInput.value("יה")==-1&&BookInput.value("כן")==-1,"noncanonical");
  String src="הוּא אָמַר \"מילים\" (כג, י).";
  ok(BookInput.prepare(src,BookInput.NORMAL).equals("הוא אמר \"מילים\" (23, 10)."),"quote reference");
  ok(BookInput.prepare("מקור (יב, ד)",BookInput.NORMAL).equals("מקור (12, 4)"),"explicit reference");
  ok(BookInput.prepare("אמר (כג, י)",BookInput.NORMAL).equals("אמר (כג, י)"),"ambiguous pair untouched");
  ok(BookInput.prepare("אמר (לא, כן)",BookInput.NORMAL).equals("אמר (לא, כן)"),"ordinary words untouched");
  ok(BookInput.issue(List.of(src),List.of("Dijo \"palabras\" (23, 10)."),BookInput.NORMAL).isEmpty(),"correct citation");
  ok(BookInput.issue(List.of(src),List.of("Dijo \"palabras\" (Capítulo 23, versículo 10)."),BookInput.NORMAL).isEmpty(),"expanded citation");
  ok(!BookInput.issue(List.of(src),List.of("Dijo \"palabras\" (10, 23)."),BookInput.NORMAL).isEmpty(),"swapped citation");
  ok(!BookInput.issue(List.of(src),List.of("Dijo \"palabras\" (23, 9)."),BookInput.NORMAL).isEmpty(),"wrong verse");
  ok(!BookInput.issue(List.of(src),List.of("Dijo \"palabras\"."),BookInput.NORMAL).isEmpty(),"missing citation");
  String multi="מקור (יב, ד), מקור (כד, ז)";
  ok(!BookInput.issue(List.of(multi),List.of("Fuentes (24, 7) y (12, 4)."),BookInput.NORMAL).isEmpty(),"reference order");
  ok(BookInput.issue(List.of(multi),List.of("Fuentes (12, 4) y (24, 7)."),BookInput.NORMAL).isEmpty(),"two references");
  ok(src.contains("הוּא"),"original retained");
  System.out.println(count+" normalized input and reference checks passed");
 }
}
