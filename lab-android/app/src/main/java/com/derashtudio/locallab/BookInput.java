package com.derashtudio.locallab;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Experimental source view. Original paragraphs and grouping are never modified. */
final class BookInput {
 static final String RAW="raw-v1",NORMAL="unvocalized-citations-v1";
 private static final Pattern PAIR=Pattern.compile("\\(([א-ת׳״'\"]{1,5})\\s*,\\s*([א-ת׳״'\"]{1,5})\\)");
 private static final Pattern CONTEXT=Pattern.compile("(?:[\"”»]|(?:הפסוק|פסוק|המקור|מקור)\\s*)\\s*$");
 private static final String LETTERS="אבגדהוזחטיכלמנסעפצקרשת";
 private static final int[] VAL={1,2,3,4,5,6,7,8,9,10,20,30,40,50,60,70,80,90,100,200,300,400};
 static String strip(String s){
  StringBuilder b=new StringBuilder();
  Normalizer.normalize(s,Normalizer.Form.NFD).codePoints().forEach(c->{
   int t=Character.getType(c);
   if(!(c>=0x0591&&c<=0x05c7&&(t==Character.NON_SPACING_MARK||t==Character.COMBINING_SPACING_MARK||t==Character.ENCLOSING_MARK)))b.appendCodePoint(c);
  });return Normalizer.normalize(b,Normalizer.Form.NFC);
 }
 static String numeral(int n){
  if(n<1||n>176)return "";
  StringBuilder b=new StringBuilder();
  for(int i=18;i>=0;i--){
   if(n==15){b.append("טו");return b.toString();}
   if(n==16){b.append("טז");return b.toString();}
   while(n>=VAL[i]){b.append(LETTERS.charAt(i));n-=VAL[i];}
  }return b.toString();
 }
 static int value(String s){
  String t=s.replaceAll("[׳״'\"]","");int n=0;
  for(int i=0;i<t.length();i++){int p=LETTERS.indexOf(t.charAt(i));if(p<0)return -1;n+=VAL[p];}
  return numeral(n).equals(t)&&n>0?n:-1;
 }
 static final class Ref{
  final int first,last,chapter,verse;
  Ref(int f,int l,int a,int b){first=f;last=l;chapter=a;verse=b;}
  String display(){return chapter+", "+verse;}
 }
 static List<Ref> refs(String s){
  List<Ref> found=new ArrayList<>();Matcher m=PAIR.matcher(s);
  while(m.find()){
   int a=value(m.group(1)),b=value(m.group(2));
   // Only conventional pairs after a closing quotation or explicit Pasuk/source term.
   // Do not infer a book or convert arbitrary Hebrew words.
   if(a<1||a>150||b<1||!CONTEXT.matcher(s.substring(Math.max(0,m.start()-50),m.start())).find())continue;
   found.add(new Ref(m.start(),m.end(),a,b));
  }return found;
 }
 static String prepare(String original,String mode){
  if(RAW.equals(mode))return original;
  if(!NORMAL.equals(mode))throw new IllegalArgumentException("Modo no admitido");
  String s=strip(original);List<Ref> r=refs(s);StringBuilder b=new StringBuilder(s);
  for(int i=r.size()-1;i>=0;i--){Ref x=r.get(i);b.replace(x.first,x.last,"("+x.display()+")");}
  return b.toString();
 }
 static List<String> prepareAll(List<String> src,String mode){
  List<String> a=new ArrayList<>();for(String s:src)a.add(prepare(s,mode));return a;
 }
 static String issue(List<String> original,List<String> translated,String mode){
  String basic=BookPilotCore.issue(prepareAll(original,mode),translated);
  if(!basic.isEmpty())return basic;
  if(!NORMAL.equals(mode))return "";
  for(int i=0;i<original.size();i++){
   int position=0;String target=translated.get(i);
   for(Ref r:refs(strip(original.get(i)))){
    String pattern="(?<!\\d)"+r.chapter+"\\s*(?:[,.:]|\\s+)[\\s]*(?:(?:vers[ií]culo|verso|pasuk)\\s+)?"+r.verse+"(?!\\d)";
    Matcher m=Pattern.compile(pattern,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(target);
    if(!m.find(position))return "Referencia no conservada en orden: ("+r.display()+"), párrafo "+(i+1);
    position=m.end();
   }
  }return "";
 }
 private BookInput(){}
}
