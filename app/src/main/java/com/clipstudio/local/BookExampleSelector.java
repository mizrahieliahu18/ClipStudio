package com.clipstudio.local;

import java.util.*;
import java.util.regex.Pattern;

/** Lightweight, offline retrieval of editorial examples. Heuristics, not semantic judgments. */
final class BookExampleSelector {
    private BookExampleSelector() {}
    private static final String[] LABELS = {"pregunta", "contraste", "causa", "condición", "conclusión", "aclaración", "narración"};
    private static final Pattern[] HE = {
        Pattern.compile("\\?|(?:^| )ו?(?:מהו|מהי|מדוע|למה|מנין|מניין|כיצד|איך)(?: |$)"),
        Pattern.compile("(?:^| )ו?(?:אבל|אולם|אך|אלא|לעומת זאת|ואילו)(?: |$)"),
        Pattern.compile("(?:^| )ו?(?:מפני ש|משום ש|מכיון ש|מכיוון ש|כיון ש|שהרי|בגלל)"),
        Pattern.compile("(?:^| )ו?(?:אם|אילו|לולא|אלמלא)(?: |$)"),
        Pattern.compile("(?:^| )ו?(?:לכן|לפיכך|מכאן|על כן|משום כך)(?: |$)"),
        Pattern.compile("(?:^| )ו?(?:כלומר|דהיינו|זאת אומרת|הכוונה)(?: |$)"),
        Pattern.compile("(?:^| )(?:פעם|מעשה|אמר לו|סיפר|שאל אותו)(?: |$)")
    };
    private static final Pattern[] ES = {
        Pattern.compile("[¿?]"),
        Pattern.compile("\\b(?:sin embargo|pero|en cambio|aunque|sino|no obstante|mientras que)\\b"),
        Pattern.compile("\\b(?:porque|puesto que|ya que|debido a|como)\\b"),
        Pattern.compile("\\b(?:si|en caso de|de no ser)\\b"),
        Pattern.compile("\\b(?:por ello|por eso|por tanto|de ahí|por consiguiente|de este modo|así)\\b"),
        Pattern.compile("\\b(?:es decir|se refiere|alude|significa|en otras palabras)\\b"),
        Pattern.compile("\\b(?:en cierta ocasión|una vez|relato|le dijo|le preguntó|contó)\\b")
    };
    static String normalize(String s) {
        return s == null ? "" : s.replaceAll("[\\u0591-\\u05C7]", "")
            .replaceAll("[^\\u05D0-\\u05EA?]+", " ").trim();
    }
    static int hebrewSignals(String s) {
        String h = normalize(s);
        int mask=0;
        for(int i=0;i<HE.length;i++) if(HE[i].matcher(h).find()) mask |= 1<<i;
        return mask;
    }
    static int spanishSignals(String s) {
        String es = s == null ? "" : s.toLowerCase(Locale.ROOT);
        int mask=0;
        for(int i=0;i<ES.length;i++) if(ES[i].matcher(es).find()) mask |= 1<<i;
        return mask;
    }
    static String labels(int mask) {
        StringJoiner j = new StringJoiner(", ");
        for(int i=0;i<LABELS.length;i++) if((mask & (1<<i))!=0) j.add(LABELS[i]);
        return j.toString();
    }
    private static Set<String> words(String h) {
        Set<String> out = new HashSet<>();
        for(String w:h.replace("?", " ").split("\\s+")) if(w.length()>=3) out.add(w);
        return out;
    }
    private static Set<String> shingles(String h) {
        String[] w=h.replace("?", " ").trim().split("\\s+");
        Set<String> out=new HashSet<>();
        for(int i=0;i+4<w.length;i++) out.add(String.join(" ", Arrays.copyOfRange(w,i,i+5)));
        return out;
    }
    private static int intersection(Set<String> a, Set<String> b) {
        int n=0; for(String s:a) if(b.contains(s)) n++; return n;
    }
    private static boolean near(String h, String candidate, Set<String> sh) {
        if(candidate.isEmpty() || h.isEmpty()) return false;
        if(h.contains(candidate) || candidate.contains(h)) return true;
        Set<String> other=shingles(candidate);
        return other.size()>=2 && intersection(other,sh)>=Math.max(2,Math.ceil(other.size()*.65));
    }
    /** Budget in Java characters of paired texts; never split an example or repeat the source itself. */
    static int[] select(String source, List<String> hebrew, List<String> spanish, int limit, int budget) {
        if(hebrew.size()!=spanish.size()) throw new IllegalArgumentException("Unpaired corpus");
        String h=normalize(source);
        int target=hebrewSignals(source), covered=0, usedChars=0;
        Set<String> sourceWords=words(h), sh=shingles(h);
        int size=hebrew.size();
        double[] lexical=new double[size]; int[] signals=new int[size], cost=new int[size];
        boolean[] excluded=new boolean[size];
        for(int i=0;i<size;i++) {
            String raw=hebrew.get(i), es=spanish.get(i);
            if(raw==null||es==null||raw.trim().isEmpty()||es.trim().isEmpty()) { excluded[i]=true; continue; }
            String n=normalize(raw);
            excluded[i]=n.isEmpty()||near(h,n,sh);
            Set<String> w=words(n);
            lexical[i]=intersection(w,sourceWords)/(double)Math.max(1,w.size());
            signals[i]=hebrewSignals(raw)&spanishSignals(es)&target;
            cost[i]=raw.length()+es.length()+100;
        }
        List<Integer> picks=new ArrayList<>();
        while(picks.size()<limit) {
            int best=-1; double top=-1;
            for(int i=0;i<size;i++) {
                if(excluded[i]||usedChars+cost[i]>budget) continue;
                int novel=Integer.bitCount(signals[i]&~covered), shared=Integer.bitCount(signals[i]);
                double score=3*novel+shared+lexical[i]-.00005*cost[i];
                if(score>top) { top=score; best=i; }
            }
            if(best<0) break;
            picks.add(best); excluded[best]=true; usedChars+=cost[best]; covered|=signals[best];
        }
        return picks.stream().mapToInt(Integer::intValue).toArray();
    }
}
