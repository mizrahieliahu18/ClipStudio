package com.clipstudio.local;

import java.util.*;

/** Contextual hints are hypotheses about usage, never mandatory lexical substitutions. */
final class BookContextGlossary {
    private BookContextGlossary() {}

    private static String normalized(String s) {
        return " " + (s == null ? "" : s.replaceAll("[\\u0591-\\u05C7]", "")
                .replaceAll("[^\\u05D0-\\u05EA]+", " ").trim()) + " ";
    }

    /** A phrase may end in a productive Hebrew prefix (משום ש..., זכה ל...). */
    static boolean matchesForm(String normalizedSource, String key) {
        if(key==null || key.isEmpty()) return false;
        if(normalizedSource.contains(" "+key+" ") || normalizedSource.contains(" ו"+key+" ")) return true;
        if(key.endsWith(" ש") || key.endsWith(" ל")) {
            for(String start:new String[]{" "+key, " ו"+key}) {
                int pos=normalizedSource.indexOf(start);
                while(pos>=0) {
                    int end=pos+start.length();
                    if(end<normalizedSource.length()) {
                        char c=normalizedSource.charAt(end);
                        if(c>='\u05d0' && c<='\u05ea') return true;
                    }
                    pos=normalizedSource.indexOf(start,pos+1);
                }
            }
        }
        return false;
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
                if(matchesForm(h,key)) {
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

    /** Only explicit discourse markers, not religious terms or proper names. Do not modify the stored glossary. */
    private static final Set<String> FLEXIBLE = new HashSet<>(Arrays.asList(
        ("מהו|מהי|מה הכוונה|מה ענין|מה עניין|למה|מדוע|מנין|מניין|כיצד|איך|לכאורה|יש לשאול|יש להקשות|צריך להבין|יש להבין|" +
         "ואם תאמר|ואם תאמרו|אם כן|ואם כן|התשובה היא|אבל|אולם|אך|אלא|לעומת זאת|ואילו|אף על פי|עם זאת|יחד עם זאת|אדרבה|" +
         "לא זו בלבד|לא רק|בנוסף|נוסף על כך|גם כן|כמו כן|יתר על כן|יתרה מזו|מפני ש|משום ש|מכיון ש|מכיוון ש|כיון ש|שהרי|כי|" +
         "לכן|לפיכך|על כן|משום כך|מכאן|מכאן למדנו|נמצא ש|יוצא ש|ממילא|לפי זה|לאור זאת|כדי|על מנת|אם|אילו|לולא|אלמלא|" +
         "כלומר|דהיינו|זאת אומרת|הכוונה|היינו|במילים אחרות|במלים אחרות|וזהו|זהו|לדוגמה|למשל|פעם|פעם אחת|אחר כך|לאחר מכן|" +
         "מכל מקום|בכל אופן|בעצם|בענין|בעניין|ישנה בחינה|יש בחינה|כשם ש|כמו ש|כך גם|כך הוא|דוקא|דווקא|אפילו|רק|בלבד|" +
         "שוב|עדיין|כבר|סתם|מאי טעמא|פשיטא|בשלמא|לא קשיא|שמע מינה|קא משמע לן|קמשמע לן").split("\\|")
    ));

    static boolean flexibleKey(String key) {
        String n=normalized(key).trim();
        return FLEXIBLE.contains(n) || (n.startsWith("ו") && FLEXIBLE.contains(n.substring(1)));
    }

    /** Keep lexical consistency without forcing a discourse marker to use yesterday's syntax. */
    static String withoutFixedDiscourse(String glossary) {
        if(glossary==null || glossary.isEmpty()) return "";
        StringBuilder out=new StringBuilder();
        for(String line:glossary.split("\\R")) {
            int eq=line.indexOf('=');
            if(eq>0 && flexibleKey(line.substring(0,eq))) continue;
            if(!line.isBlank()) out.append(line).append('\n');
        }
        return out.toString();
    }
}
