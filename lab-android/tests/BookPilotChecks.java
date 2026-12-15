package com.derashtudio.locallab;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
public class BookPilotChecks{
 static int n;
 static void ok(boolean b,String m){if(!b)throw new AssertionError(m);n++;}
 static ByteArrayInputStream txt(String s){return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));}
 static void reject(Runnable r){try{r.run();throw new AssertionError("expected rejection");}catch(RuntimeException e){ok(true,"rejected");}}
 public static void main(String[] args)throws Exception{
  List<String> p=BookPilotCore.read(txt("שלום עולם\n\nספר שני 20\n"));
  ok(p.size()==2,"TXT paragraphs");ok(BookPilotCore.groups(p).size()==1,"group");
  List<String> longDoc=new ArrayList<>();for(int i=0;i<1000;i++)longDoc.add("אדם אחד למד תורה בכל יום "+i);
  List<BookPilotCore.Group> g=BookPilotCore.groups(longDoc);int next=0;
  for(BookPilotCore.Group x:g){ok(x.first==next&&x.last>x.first&&x.last-x.first<=6,"coverage");next=x.last;}
  ok(next==1000,"no omissions");
  ok(BookPilotCore.issue(p,List.of("Hola mundo","Segundo libro 20")).isEmpty(),"valid");
  ok(!BookPilotCore.issue(p,List.of("Hola")).isEmpty(),"count");
  ok(!BookPilotCore.issue(p,List.of("Hola","Segundo libro 21")).isEmpty(),"numbers");
  ok(!BookPilotCore.issue(p,List.of("Hola","שלום 20")).isEmpty(),"hebrew");
  ok(BookPilotCore.issue(List.of("שלום 20","ספר"),List.of("Hola veinte","ספר")).startsWith("Hebreo residual"),"structural failure takes priority over numeric override");
  ok(!BookPilotCore.issue(List.of("א","ב"),List.of("Este es un texto exactamente igual en ambos párrafos.","Este es un texto exactamente igual en ambos párrafos.")).isEmpty(),"duplicate");
  reject(()->{try{BookPilotCore.groups(List.of("א".repeat(2201)));}catch(IOException e){throw new RuntimeException(e);}});
  ByteArrayOutputStream out=new ByteArrayOutputStream();BookPilotCore.exportDocx(out,List.of("שלום & עולם","ספר 20"),false);
  List<String> back=BookPilotCore.read(new ByteArrayInputStream(out.toByteArray()));
  ok(back.size()==3&&back.get(0).contains("PARCIAL")&&back.get(1).equals("שלום & עולם"),"docx roundtrip and escape");
  ByteArrayOutputStream bad=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(bad)){BookPilotCore.entry(z,"word/document.xml","<w:document xmlns:w=\""+BookPilotCore.W+"\"><w:body><w:tbl/></w:body></w:document>");}
  reject(()->{try{BookPilotCore.read(new ByteArrayInputStream(bad.toByteArray()));}catch(Exception e){throw new RuntimeException(e);}});
  System.out.println(n+" book pilot checks passed");
 }
}
