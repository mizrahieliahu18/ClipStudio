package com.derashtudio.locallab;
import java.util.*;
import java.util.regex.*;

/** Narrow source-conditioned spelling rules and known failure indicators.
 * No general semantic rewrite. Warnings are not proof that the remaining translation is faithful.
 */
final class BookLexicalReview {
 static final class Result {
  final String text;
  final List<String> edits,warnings;
  Result(String t,List<String> e,List<String> w){text=t;edits=e;warnings=w;}
 }
 private static boolean match(String s,String p){return Pattern.compile(p,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.UNICODE_CHARACTER_CLASS).matcher(s).find();}
 private static boolean heb(String s,String p){return match(s,"(?<![א-ת])(?:"+p+")(?![א-ת])");}
 private static String replace(String s,String pattern,String to,String label,List<String> edits){
  Matcher m=Pattern.compile(pattern,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.UNICODE_CHARACTER_CLASS).matcher(s);
  if(!m.find())return s;
  String next=m.replaceAll(Matcher.quoteReplacement(to));if(!next.equals(s))edits.add(label);return next;
 }
 static Result inspect(String original,String raw){
  String h=BookInput.strip(original),s=raw;List<String> e=new ArrayList<>(),w=new ArrayList<>();
  // Exact singular generic term only, not Rabí titles or plural categories.
  if(heb(h,"[ולבכמש]?(?:הרב|רבו|רבם|רבנו|רבי)")&&!heb(h,"[ולבכמש]?רבי"))
   s=replace(s,"\\b(?:rabino|rav)\\b","Rab","Grafía de Rab",e);
  if(heb(h,"[ולבכמש]?(?:ה?פסוק)"))
   s=replace(s,"\\b(?:versículo|versiculo|pasuk)\\b","Pasuk","Grafía de Pasuk",e);
  if(heb(h,"[ולבכמש]?(?:ה?שכינה|שכינתו|שכינתה)"))
   s=replace(s,"\\b(?:she[jc]in[aá]|shechin[aá]|shekin[aá]|shekhin[aá]|presencia divina)\\b","Presencia Divina","Terminología de Presencia Divina",e);
  // Flag rather than substitute a word with a different sense.
  if(heb(h,"[ולבכמש]?(?:ה?גוי|גויים|הגויים)")&&match(s,"\\b(?:gentilici[oa]s?|gentilhombres?)\\b"))
   w.add("Posible confusión de גוי con gentilicio o gentilhombre; comprobar si se refiere a una persona o nación");
  if(heb(h,"[ולבכמש]?ה?גוי")&&match(s,"\\b(?:un|el) pueblo\\b")&&match(h,"גוי\\s+אחד|כמו\\s+גוי"))
   w.add("Revisar si גוי designa a un gentil individual, no a un pueblo");
  if(heb(h,"[ולבכמש]?ה?גשמיות")&&match(s,"\\bhumedad\\b"))
   w.add("Posible error: גשמיות no equivale aquí necesariamente a humedad");
  if(heb(h,"[ולבכמש]?ה?תאוות")&&match(s,"\\bcalor\\b"))
   w.add("Posible error: revisar תאוות frente a calor");
  if(heb(h,"[ולבכמש]?(?:ה?שכינה|שכינתו|שכינתה)")&&!match(s,"\\bPresencia Divina\\b"))
   w.add("Revisar si se conservó la referencia a la Presencia Divina");
  if(heb(h,"[ולבכמש]?ה?פסוק")&&!match(s,"\\bPasuk\\b"))
   w.add("Revisar si se conservó la referencia al Pasuk");
  return new Result(s,e,w);
 }
 private BookLexicalReview(){}
}
