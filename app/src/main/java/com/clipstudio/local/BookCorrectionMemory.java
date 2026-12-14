package com.clipstudio.local;

import java.util.*;

/** Select relevant Spanish correction examples; no automatic invention of permanent semantic rules. */
final class BookCorrectionMemory {
    private BookCorrectionMemory() {}
    static final int DIRECT_LIMIT=500;
    static int[] select(String source, List<String> before, List<String> after, int limit, int budget, boolean recent) {
        if(before.size()!=after.size()) throw new IllegalArgumentException("Unpaired corrections");
        int mask=BookExampleSelector.hebrewSignals(source), used=0, covered=0;
        Set<String> seen=new HashSet<>();
        boolean[] taken=new boolean[before.size()];
        List<Integer> picks=new ArrayList<>();
        while(picks.size()<limit) {
            int best=-1; double top=-1;
            for(int i=0;i<before.size();i++) {
                String a=before.get(i), b=after.get(i);
                if(taken[i]||a==null||b==null||a.isBlank()||b.isBlank()||a.trim().equals(b.trim())||seen.contains(b.trim())) continue;
                int cost=a.length()+b.length()+120;
                if(used+cost>budget) continue;
                int out=BookExampleSelector.spanishSignals(b), in=BookExampleSelector.spanishSignals(a);
                int relevant=out&mask, changed=(out^in)&mask;
                double score=4*Integer.bitCount(relevant&~covered)+2*Integer.bitCount(changed)+Integer.bitCount(relevant)
                        +(recent?(i+1.0)/(before.size()+1):0)-.00005*cost;
                if(score>top) { top=score;best=i; }
            }
            if(best<0) break;
            picks.add(best); taken[best]=true;
            String b=after.get(best); seen.add(b.trim());
            covered|=BookExampleSelector.spanishSignals(b)&mask;
            used+=before.get(best).length()+b.length()+120;
        }
        return picks.stream().mapToInt(Integer::intValue).toArray();
    }
}
