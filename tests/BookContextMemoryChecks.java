package com.clipstudio.local;
import java.util.*;
public final class BookContextMemoryChecks {
    static void require(boolean ok,String msg) { if(!ok)throw new AssertionError(msg); }
    public static void main(String[] args) throws Exception {
        String data=java.nio.file.Files.readString(java.nio.file.Path.of("app/src/main/assets/contexto_editorial.tsv"));
        long count=data.lines().filter(l->!l.startsWith("#")&&!l.isBlank()).count();
        require(count==184,"all entries present");
        String sample=BookContextGlossary.forPage(data,"וְאִם תֹּאמַר: לכאורה יש להקשות אבל התשובה היא כך",12,2400);
        require(sample.contains("ואם תאמר"),"objection");
        require(sample.contains("לכאורה"),"apparent objection");
        require(sample.contains("התשובה היא"),"response");
        require(sample.length()<=2400,"budget");
        require(BookContextGlossary.forPage(data,"אבלון",12,2400).isEmpty(),"word boundary");
        require(BookContextGlossary.forPage(data,"",12,2400).isEmpty(),"empty page");
        require(BookContextGlossary.forPage(data,"אבל",12,1).isEmpty(),"do not truncate guidance");
        require(BookContextGlossary.forPage(data,"אבל לכן אם",1,2400).lines().count()==1,"entry limit");
        require(BookContextGlossary.forPage("malformed\nאבל\tcontrast\tguide\tbad","אבל",12,2400).isEmpty(),"invalid records");
        List<String> from=List.of("La duda es esta.","Se presentó. Había una dificultad.","Texto idéntico.");
        List<String> to=List.of("¿Cuál es la duda?","Se presentó, pero había una dificultad.","Texto idéntico.");
        int[] chosen=BookCorrectionMemory.select("מדוע הלך? אבל הוא ידע",from,to,3,3000,true);
        require(chosen.length==2,"skip identical corrections");
        require(Arrays.stream(chosen).anyMatch(i->i==0),"retrieve question");
        require(Arrays.stream(chosen).anyMatch(i->i==1),"retrieve contrast");
        require(BookCorrectionMemory.select("אבל",from,to,2,5,true).length==0,"memory budget");
        require(BookCorrectionMemory.DIRECT_LIMIT==500,"increased retention");
        require(BookContextGlossary.flexibleKey("וְאִם תֹּאמַר"),"vowel points and prefixed expression");
        require(BookContextGlossary.flexibleKey("כי"),"ambiguous connector");
        require(!BookContextGlossary.flexibleKey("תשובה"),"technical term retained");
        String fixed=BookContextGlossary.withoutFixedDiscourse("כי = porque\nאלא = sino\nתשובה = Teshubá\nמשה = Moshé\n");
        require(!fixed.contains("porque") && !fixed.contains("sino"),"no fixed discourse");
        require(fixed.contains("תשובה = Teshubá") && fixed.contains("משה = Moshé"),"keep technical terms and names");
        String talmud=BookContextGlossary.forPage(data,"מאי טעמא פשיטא בדיעבד",12,2400);
        require(talmud.contains("מאי טעמא") && talmud.contains("פשיטא") && talmud.contains("בדיעבד"),"rabbinic forms retrieved");
        require(BookContextGlossary.forPage(data,"הוא חזר משום שהיה עייף",12,2400).contains("משום ש"),"bound causal particle");
        require(BookContextGlossary.forPage(data,"הוא זכה ללמוד",12,2400).contains("זכה ל"),"bound infinitive");
        System.out.println("23 context and correction-memory checks passed; 184 entries; no Gemini calls");
    }
}
