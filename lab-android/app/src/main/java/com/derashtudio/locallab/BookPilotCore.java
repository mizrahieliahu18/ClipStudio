package com.derashtudio.locallab;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Conservative text-only book pilot. No network, no model calls, no layout reconstruction. */
final class BookPilotCore {
 static final String POLICY="whole-baseline-v1";
 static final String RULES="Translate the Hebrew into natural editorial Spanish. Preserve every idea, actor, negation, number, dialogue and paragraph. Use Rab for the rabbinic teacher. Output only the translation.";
 static final int MAX_INPUT=40*1024*1024, MAX_XML=16*1024*1024, MAX_PARAS=20000;
 static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
 static final Pattern NUM=Pattern.compile("(?<![\\p{L}\\d])\\d+(?:[.,:/-]\\d+)*(?![\\p{L}\\d])");
 static final class Group {
  final int first,last;
  Group(int first,int last){this.first=first;this.last=last;}
 }
 static byte[] bounded(InputStream in,int max)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[32768];int n;
  while((n=in.read(buf))!=-1){if((long)out.size()+n>max)throw new IOException("Archivo demasiado grande para el piloto");out.write(buf,0,n);}
  return out.toByteArray();
 }
 static List<String> read(InputStream in)throws Exception{
  if(in==null)throw new IOException("No se pudo abrir el documento");
  byte[] bytes=bounded(in,MAX_INPUT);
  List<String> result=new ArrayList<>();
  if(bytes.length>=4&&bytes[0]=='P'&&bytes[1]=='K'){
   byte[] xml=null;int entries=0,total=0;
   try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(bytes))){
    ZipEntry e;byte[] b=new byte[32768];
    while((e=z.getNextEntry())!=null){
     if(++entries>2000)throw new IOException("Demasiadas partes en el Word");
     boolean doc=e.getName().equals("word/document.xml");ByteArrayOutputStream capture=doc?new ByteArrayOutputStream():null;int n;
     while((n=z.read(b))!=-1){total+=n;if(total>MAX_INPUT)throw new IOException("Word descomprimido demasiado grande");if(doc){if(capture.size()+n>MAX_XML)throw new IOException("Texto de Word demasiado grande");capture.write(b,0,n);}}
     if(doc){if(xml!=null)throw new IOException("Documento principal duplicado");xml=capture.toByteArray();}
    }
   }
   if(xml==null)throw new IOException("No es un DOCX compatible");
   String s=new String(xml,StandardCharsets.UTF_8);
   if(s.indexOf('\u0000')>=0||s.indexOf('\ufffd')>=0||Pattern.compile("<!\\s*(DOCTYPE|ENTITY)",Pattern.CASE_INSENSITIVE).matcher(s).find())throw new IOException("XML no admitido");
   DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
   javax.xml.parsers.DocumentBuilder builder=f.newDocumentBuilder();builder.setEntityResolver((p,q)->{throw new org.xml.sax.SAXException("Entidades externas prohibidas");});
   Document d=builder.parse(new InputSource(new StringReader(s)));
   String[] unsupported={"tbl","drawing","pict","object","footnoteReference","endnoteReference","del","ins","altChunk","sdt","fldSimple","instrText","txbxContent","sym","oMath","oMathPara"};
   for(String tag:unsupported)if(d.getElementsByTagNameNS(W,tag).getLength()>0||d.getElementsByTagNameNS("*",tag).getLength()>0)throw new IOException("El DOCX contiene "+tag+"; este piloto solo admite texto simple. Usa una copia de texto.");
   NodeList bodies=d.getElementsByTagNameNS(W,"body");if(bodies.getLength()!=1)throw new IOException("Cuerpo de Word no válido");
   for(Node child=bodies.item(0).getFirstChild();child!=null;child=child.getNextSibling()){
    if(child.getNodeType()!=Node.ELEMENT_NODE)continue;
    if(W.equals(child.getNamespaceURI())&&"sectPr".equals(child.getLocalName()))continue;
    if(!W.equals(child.getNamespaceURI())||!"p".equals(child.getLocalName()))throw new IOException("Elemento no admitido en el cuerpo del Word");
    StringBuilder t=new StringBuilder();collect(child,t);add(result,t.toString());
   }
  }else{
   String s=new String(bytes,StandardCharsets.UTF_8);
   if(s.startsWith("\ufeff"))s=s.substring(1);
   if(s.indexOf('\u0000')>=0||s.indexOf('\ufffd')>=0)throw new IOException("Usa TXT UTF-8 o DOCX");
   for(String p:s.split("\\R",-1))add(result,p);
  }
  if(result.isEmpty())throw new IOException("No hay párrafos de texto");
  if(!Pattern.compile("[\\u05d0-\\u05ea]").matcher(String.join(" ",result)).find())throw new IOException("No se encontró texto hebreo");
  return result;
 }
 static void collect(Node n,StringBuilder t){
  if(n.getNodeType()==Node.ELEMENT_NODE&&W.equals(n.getNamespaceURI())){
   String tag=n.getLocalName();
   if("t".equals(tag)){t.append(n.getTextContent());return;}
   if("tab".equals(tag)||"br".equals(tag)||"cr".equals(tag)){t.append(' ');return;}
  }
  for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())collect(c,t);
 }
 static void add(List<String> out,String s)throws IOException{
  s=s.trim();if(s.isEmpty())return;if(out.size()>=MAX_PARAS)throw new IOException("Demasiados párrafos");out.add(s);
 }
 static int words(String s){return s.trim().isEmpty()?0:s.trim().split("\\s+").length;}
 static List<Group> groups(List<String> p)throws IOException{
  if(p.isEmpty())throw new IOException("Documento vacío");
  List<Group> g=new ArrayList<>();int first=0,chars=0,words=0;
  for(int i=0;i<p.size();i++){
   String s=p.get(i);int w=words(s);
   if(s.isBlank()||s.length()>2200||w>250)throw new IOException("Párrafo "+(i+1)+" demasiado largo o vacío para este piloto. No se dividirá automáticamente.");
   if(i>first&&(chars+s.length()>1200||words+w>145||i-first>=6)){g.add(new Group(first,i));first=i;chars=words=0;}
   chars+=s.length()+2;words+=w;
  }
  g.add(new Group(first,p.size()));return g;
 }
 static List<String> split(String out){return Arrays.asList(out.trim().split("\\n\\s*\\n",-1));}
 static List<String> numbers(String s){
  List<String> a=new ArrayList<>();Matcher m=NUM.matcher(s);while(m.find())a.add(m.group());Collections.sort(a);return a;
 }
 static String issue(List<String> source,List<String> out){
  if(source.size()!=out.size())return "Cantidad de párrafos distinta: "+out.size()+"/"+source.size();
  for(int i=0;i<source.size();i++){
   String p=out.get(i).trim();
   if(p.isEmpty())return "Párrafo vacío";
   if(Pattern.compile("[\\u0590-\\u05ff]").matcher(p).find())return "Hebreo residual; revisar párrafo "+(i+1);
   if(Pattern.compile("(?i)Translate the Hebrew|Output only the translation|Contextual meaning hints").matcher(p).find())return "Eco de instrucciones";
   for(int j=0;j<i;j++)if(p.length()>35&&p.equals(out.get(j).trim())&&!source.get(i).equals(source.get(j)))return "Traducción repetida de párrafos diferentes";
  }
  for(int i=0;i<source.size();i++)if(!numbers(source.get(i)).equals(numbers(out.get(i))))return "Números escritos con cifras diferentes en párrafo "+(i+1)+"; revisión necesaria";
  return "";
 }
 static String xml(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
 static void entry(ZipOutputStream z,String path,String data)throws IOException{z.putNextEntry(new ZipEntry(path));z.write(data.getBytes(StandardCharsets.UTF_8));z.closeEntry();}
 static void exportDocx(OutputStream out,List<String> paras,boolean complete)throws IOException{
  if(out==null)throw new IOException("No se pudo abrir el destino");
  StringBuilder body=new StringBuilder();
  String note=complete?"BORRADOR EXPERIMENTAL · REQUIERE REVISIÓN EDITORIAL":"BORRADOR PARCIAL · NO ES EL LIBRO COMPLETO";
  for(String s:new AbstractList<String>(){public int size(){return paras.size()+1;}public String get(int i){return i==0?note:paras.get(i-1);}}){
   body.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(xml(s)).append("</w:t></w:r></w:p>");
  }
  try(ZipOutputStream z=new ZipOutputStream(out)){
   entry(z,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
   entry(z,"_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
   entry(z,"word/document.xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\""+W+"\"><w:body>"+body+"<w:sectPr/></w:body></w:document>");
  }
 }
 private BookPilotCore(){}
}
