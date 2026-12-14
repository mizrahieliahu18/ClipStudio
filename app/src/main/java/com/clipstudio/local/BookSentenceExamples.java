package com.clipstudio.local;

import java.util.*;

/** Small, contextual synthetic lessons: never substitute their text into the translation. */
final class BookSentenceExamples {
    private BookSentenceExamples() {}
    private static String normalize(String s) {
        return " " + (s == null ? "" : s.replaceAll("[\\u0591-\\u05C7]", "")
                .replaceAll("[^\\u05D0-\\u05EA]+", " ").trim()) + " ";
    }

    private static final class Lesson {
        String category, text;
        int score;
        Lesson(String category, String text, int score) {
            this.category=category; this.text=text; this.score=score;
        }
    }

    static String forPage(String data, String source, int maxExamples, int maxChars) {
        if(data==null || source==null || source.trim().isEmpty() || maxExamples<=0 || maxChars<=0) return "";
        String h=normalize(source);
        List<Lesson> matches=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(String line:data.split("\\R")) {
            if(line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] p=line.split("\\t",-1);
            if(p.length!=7 || Arrays.stream(p).anyMatch(x->x.trim().isEmpty()) || !ids.add(p[0])) continue;
            int score=0;
            for(String key:p[2].split("\\|")) {
                String n=normalize(key).trim();
                if(n.isEmpty()) continue;
                if(h.contains(" "+n+" ") || h.contains(" ו"+n+" ")) score=Math.max(score,n.split(" ").length*10+n.length());
            }
            if(score<=0) continue;
            String demo="Hebreo ilustrativo: "+p[3]+"\nCalco ilustrativo: "+p[4]+
                "\nRedacción propuesta: "+p[5]+"\nOperación: "+p[6]+"\n\n";
            matches.add(new Lesson(p[1],demo,score));
        }
        matches.sort(Comparator.comparingInt((Lesson l)->l.score).reversed());
        Set<String> covered=new HashSet<>();
        StringBuilder out=new StringBuilder();
        int n=0;
        for(int pass=0;pass<2 && n<maxExamples;pass++) {
            for(Iterator<Lesson> it=matches.iterator();it.hasNext() && n<maxExamples;) {
                Lesson l=it.next();
                if(pass==0 && covered.contains(l.category)) continue;
                if(out.length()+l.text.length()>maxChars) continue;
                out.append(l.text); covered.add(l.category); n++; it.remove();
            }
        }
        return out.toString();
    }
}
