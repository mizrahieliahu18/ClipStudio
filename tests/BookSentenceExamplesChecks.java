package com.clipstudio.local;
import java.util.*;
import java.nio.file.*;
public final class BookSentenceExamplesChecks {
    static void require(boolean ok,String msg) { if(!ok)throw new AssertionError(msg); }
    public static void main(String[] args) throws Exception {
        String data=Files.readString(Path.of("app/src/main/assets/transformaciones_editoriales.tsv"));
        Set<String> ids=new HashSet<>(), groups=new HashSet<>();
        int records=0;
        for(String line:data.split("\\R")) {
            if(line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] p=line.split("\\t",-1);
            require(p.length==7 && Arrays.stream(p).noneMatch(x->x.trim().isEmpty()),"complete record");
            require(ids.add(p[0]),"unique id");
            require(!p[4].equals(p[5]),"contrast example differs");
            groups.add(p[1]); records++;
        }
        require(records==68 && groups.size()==9,"68 lessons in nine groups");
        String q=BookSentenceExamples.forPage(data,"מהו הדבר? משום שידע אותו. אמר לו הרב",4,2200);
        require(q.contains("qué significa realmente") && q.contains("El Rab le dijo"),"question and dialogue");
        require(q.contains("porque estaba enfermo"),"cause");
        require(q.length()<=2200,"budget");
        require(q.split("Hebreo ilustrativo:",-1).length-1<=4,"limit");
        require(BookSentenceExamples.forPage(data,"",4,2200).isEmpty(),"empty");
        require(BookSentenceExamples.forPage(data,"אבלון",4,2200).isEmpty(),"no substring match");
        require(BookSentenceExamples.forPage(data,"מַהוּ",4,2200).contains("Hebreo ilustrativo:"),"vocalized match");
        require(BookSentenceExamples.forPage(data,"מַהוּ",4,5).isEmpty(),"never truncate");
        require(BookSentenceExamples.forPage("malformed\nx\tz","מהו",4,2200).isEmpty(),"invalid row");
        require(BookSentenceExamples.forPage(data,"בדיעבד פשיטא",4,2200).contains("cumplió con su obligación"),"talmudic usage");
        require(BookSentenceExamples.forPage(data,"עלה בדעתו",4,2200).contains("Se le ocurrió consultar al Rab"),"idiom");
        require(BookSentenceExamples.forPage(data,"מהו אבל אמר לו",1,2200).split("Hebreo ilustrativo:",-1).length==2,"one-example cap");
        System.out.println("68 sentence lessons, nine categories; structure and 13 selector assertions passed offline");
    }
}
