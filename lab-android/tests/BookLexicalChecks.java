package com.derashtudio.locallab;
import java.util.*;
public final class BookLexicalChecks{
 static int count;
 static void ok(boolean x,String m){if(!x)throw new AssertionError(m);count++;}
 public static void main(String[] a){
  ok(BookLexicalReview.inspect("הָרַב אָמַר","El rabino dijo").text.equals("El Rab dijo"),"Rab");
  ok(BookLexicalReview.inspect("רבי אמר","Rabí dijo").text.equals("Rabí dijo"),"Rabí preserved");
  ok(BookLexicalReview.inspect("הרבנים אמרו","Los rabinos dijeron").text.equals("Los rabinos dijeron"),"plural preserved");
  ok(BookLexicalReview.inspect("הפסוק","El versículo").text.equals("El Pasuk"),"Pasuk");
  ok(BookLexicalReview.inspect("מזיו שכינתו","del resplandor de su Shejiná").text.equals("del resplandor de su Presencia Divina"),"Presencia");
  ok(BookLexicalReview.inspect("שכינה","Shejiná.").text.equals("Presencia Divina."),"accented final word");
  ok(BookLexicalReview.inspect("שכינה","preShejiná").text.equals("preShejiná"),"do not match inside word");
  ok(BookLexicalReview.inspect("גוי אחד","Un gentilicio preguntó").warnings.size()==1,"false friend");
  ok(BookLexicalReview.inspect("גוי אחד","Un gentilhombre preguntó").warnings.size()==1,"gentilhombre false friend");
  ok(BookLexicalReview.inspect("גוי אחד","Un pueblo preguntó").warnings.size()==1,"individual");
  ok(BookLexicalReview.inspect("גוי גדול","Un gran pueblo").warnings.isEmpty(),"nation legitimate");
  ok(BookLexicalReview.inspect("גשמיות ותאוות","humedad y calor").warnings.size()==2,"known errors");
  ok(BookLexicalReview.inspect("גשמיות ותאוות","materialismo y deseos").warnings.isEmpty(),"valid senses");
  ok(BookLexicalReview.inspect("הפסוק","La frase").warnings.size()==1,"potential omission");
  ok(BookLexicalReview.inspect("הספר","El versículo").text.equals("El versículo"),"unanchored substitution prohibited");
  ok(BookLexicalReview.inspect("גוי אחד","Un gentilicio").text.equals("Un gentilicio"),"do not guess semantics");
  ok(BookLexicalReview.inspect("הרב אמר 20","El rabino dijo 20").text.endsWith("20"),"numbers untouched");
  ok(BookLexicalReview.inspect("הרב אמר","El Rab dijo").edits.isEmpty(),"idempotence");
  System.out.println(count+" conservative lexical review checks passed");
 }
}
