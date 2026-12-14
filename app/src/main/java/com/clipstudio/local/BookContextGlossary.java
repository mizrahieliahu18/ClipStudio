package com.clipstudio.local;

import java.util.*;

/** Contextual hints are hypotheses about usage, never mandatory lexical substitutions. */
final class BookContextGlossary {
    private BookContextGlossary() {}

    private static String normalized(String s) {
        return " " + (s == null ? "" : s.replaceAll("[\\u0591-\\u05C7]", "")
                .replaceAll("[^\\u05D0-\\u05EA]+", " ").trim()) + " ";
    }

    private static final class Entry {
        String expression, function, guidance;
        int specificity, attested;
        Entry(String e, String f, String g, int s, int a) {
            expression=e; function=f; guidance=g; specificity=s; attested=a;
        }
        String render() { return expression+" | "+function+": "+guidance+"\n"; }
    }

    /** Complete entries only; longer matched expressions precede ambiguous single words. */
    static String forPage(String data, String source, int maxEntries, int maxChars) {
        if(data==null || source==null || source.trim().isEmpty() || maxEntries<=0 || maxChars<=0) return "";
        String h=normalized(source);
        List<Entry> matches=new ArrayList<>();
        for(String line:data.split("\\R")) {
            if(line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] p=line.split("\\t",-1);
            if(p.length!=4 || p[0].isBlank() || p[1].isBlank() || p[2].isBlank()) continue;
            int attested;
            try { attested=Integer.parseInt(p[3]); } catch(NumberFormatException e) { continue; }
            if(attested<0) continue;
            int specificity=0;
            List<String> found=new ArrayList<>();
            for(String form:p[0].split("\\|")) {
                String key=normalized(form).trim();
                if(key.isEmpty()) continue;
                if(h.contains(" "+key+" ") || h.contains(" ו"+key+" ")) {
                    found.add(form);
                    specificity=Math.max(specificity, key.split(" ").length);
                }
            }
            if(!found.isEmpty()) matches.add(new Entry(String.join(" / ",found),p[1],p[2],specificity,attested));
        }
        matches.sort(Comparator.comparingInt((Entry e)->e.specificity).reversed()
                .thenComparing(Comparator.comparingInt((Entry e)->e.attested>0?1:0).reversed())
                .thenComparingInt(e->e.expression.length()*-1));
        StringBuilder out=new StringBuilder();
        Set<String> used=new HashSet<>();
        int count=0;
        for(Entry e:matches) {
            if(count>=maxEntries) break;
            String text=e.render();
            if(out.length()+text.length()>maxChars || !used.add(e.expression)) continue;
            out.append(text); count++;
        }
        return out.toString();
    }
}
