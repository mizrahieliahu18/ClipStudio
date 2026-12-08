package dera.ai;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Immutable, model-independent evidence and validation. Never modify original transcript. */
public final class Evidence {
    private Evidence() {}
    public record Segment(String id,long startMs,long endMs,String text) {
        public Segment {
            Objects.requireNonNull(id); Objects.requireNonNull(text);
            if(id.isBlank() || startMs<0 || endMs<=startMs || text.isBlank()) throw new IllegalArgumentException("Invalid evidence");
        }
    }
    public record Quote(String segmentId,String literal) {
        public Quote { Objects.requireNonNull(segmentId); Objects.requireNonNull(literal); }
    }
    public record Claim(String id,String text,List<Quote> evidence) {
        public Claim { Objects.requireNonNull(id); Objects.requireNonNull(text); evidence=List.copyOf(evidence);
            if(id.isBlank() || text.isBlank() || evidence.isEmpty()) throw new IllegalArgumentException("Claim without evidence"); }
    }
    public static final class Source {
        private final List<Segment> ordered;
        private final Map<String,Segment> index;
        public Source(List<Segment> segments){
            ordered=List.copyOf(segments);
            if(ordered.isEmpty()) throw new IllegalArgumentException("Empty source");
            Map<String,Segment> map=new LinkedHashMap<>();
            long previous=-1;
            for(Segment s:ordered){
                if(s.startMs()<previous || map.putIfAbsent(s.id(),s)!=null)throw new IllegalArgumentException("Unstable evidence");
                previous=s.startMs();
            }
            index=Map.copyOf(map);
        }
        public List<Segment> segments(){return ordered;}
        public boolean supports(Quote q){
            Segment s=index.get(q.segmentId());
            return s!=null&&!q.literal().isBlank()&&s.text().contains(q.literal())
                &&(q.literal().strip().length()>=12||s.text().equals(q.literal()));
        }
        public String fingerprint(){
            StringBuilder b=new StringBuilder();
            for(Segment s:ordered){field(b,s.id());field(b,Long.toString(s.startMs()));field(b,Long.toString(s.endMs()));field(b,s.text());}
            return digest(b.toString());
        }
    }
    public record Ledger(Set<String> expectedIds,List<Claim> claims) {
        public Ledger { expectedIds=Set.copyOf(expectedIds);claims=List.copyOf(claims); }
        public List<String> validate(Source source){
            List<String> issues=new ArrayList<>();
            Set<String> seen=new HashSet<>(),covered=new HashSet<>();
            for(Claim c:claims){
                if(!seen.add(c.id()))issues.add("duplicate claim: "+c.id());
                if(!expectedIds.contains(c.id()))issues.add("unknown claim: "+c.id());
                boolean all=true;
                for(Quote q:c.evidence())if(!source.supports(q)){issues.add("unanchored claim: "+c.id());all=false;}
                if(all)covered.add(c.id());
            }
            for(String id:new TreeSet<>(expectedIds))if(!covered.contains(id))issues.add("uncovered claim: "+id);
            return List.copyOf(issues);
        }
    }
    static void field(StringBuilder b,String s){b.append(s.length()).append(':').append(s);}
    static String digest(String s){
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
