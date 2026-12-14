package com.clipstudio.local;
import java.util.*;
public final class BookExampleSelectorChecks {
    static void require(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    public static void main(String[] args) {
        String source="הַתּוֹרָה נִתְּנָה בַּמִּדְבָּר. מַהוּ מִדְבָּר? אבל יש כאן שאלה אחרת";
        String question="מדוע הלך האיש לביתו?";
        String contrast="האיש ביקש לנוח אבל היה עליו ללמוד";
        String topical="תורה מדבר תורה מדבר";
        String copied="התורה נתנה במדבר. מהו מדבר? אבל יש כאן שאלה אחרת";
        List<String> he=Arrays.asList(topical,question,contrast,copied,"");
        List<String> es=Arrays.asList("Torá y desierto.","¿Por qué regresó a casa?","Quería descansar, pero debía estudiar.","Respuesta ya conocida.","");
        int[] result=BookExampleSelector.select(source,he,es,2,6000);
        require(result.length==2,"two examples");
        require(Arrays.stream(result).anyMatch(i->i==1),"question selected");
        require(Arrays.stream(result).anyMatch(i->i==2),"contrast selected");
        require(Arrays.stream(result).noneMatch(i->i==3),"exact match excluded");
        require(BookExampleSelector.select(source,he,es,3,10).length==0,"budget rejects oversize");
        require(BookExampleSelector.hebrewSignals("מַדּוּעַ הָלַךְ?")!=0,"vowel points normalized");
        require(BookExampleSelector.hebrewSignals("אבלון")==0,"word boundary");
        require(BookExampleSelector.spanishSignals("Sin embargo, hay una dificultad.")!=0,"case insensitive Spanish");
        require(BookExampleSelector.select(source,Collections.emptyList(),Collections.emptyList(),3,6000).length==0,"empty corpus");
        int[] all=BookExampleSelector.select(source,he,es,10,6000);
        require(Arrays.stream(all).distinct().count()==all.length,"no duplicate indexes");
        require(Arrays.stream(all).noneMatch(i->i==4),"empty record excluded");
        String longSource="הוא אמר לנו את כל הדברים האלה כדי שנוכל להבין את העניין הגדול אשר למדנו יחד";
        String near="הוא אמר לנו את כל הדברים האלה כדי שנוכל להבין את העניין החשוב אשר למדנו יחד";
        require(BookExampleSelector.select(longSource,List.of(near),List.of("texto"),1,6000).length==0,"near duplicate excluded");
        System.out.println("12 editorial example selector checks passed (offline)");
    }
}
