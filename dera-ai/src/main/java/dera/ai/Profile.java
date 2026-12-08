package dera.ai;

import java.util.*;

/** Profile is a policy, not a source of factual evidence. Memories require explicit approval. */
public final class Profile {
    public enum Task { TRANSCRIPT, DOCUMENT, BOOKLET, SUMMARY, CLIPS, SUBTITLES }
    public enum Kind { SPELLING, STYLE, FORMAT, PREFERENCE }
    public record Memory(String id,String profileId,Kind kind,String instruction,String provenance,long revision,boolean approved){
        public Memory {
            Objects.requireNonNull(id);Objects.requireNonNull(profileId);Objects.requireNonNull(kind);
            Objects.requireNonNull(instruction);Objects.requireNonNull(provenance);
            if(id.isBlank()||profileId.isBlank()||instruction.isBlank()||provenance.isBlank()||revision<1)throw new IllegalArgumentException("Invalid memory");
        }
    }
    public record Policy(String id,String language,String goal,Set<Task> tasks,List<Memory> memory){
        public Policy {
            Objects.requireNonNull(id);Objects.requireNonNull(language);Objects.requireNonNull(goal);
            tasks=Set.copyOf(tasks);memory=List.copyOf(memory);
            if(id.isBlank()||language.isBlank()||goal.isBlank()||tasks.isEmpty())throw new IllegalArgumentException("Invalid profile");
            Set<String> seen=new HashSet<>();
            for(Memory m:memory)if(!id.equals(m.profileId())||!seen.add(m.id()))throw new IllegalArgumentException("Cross-profile or duplicate memory");
        }
        public List<Memory> approved(){return memory.stream().filter(Memory::approved).toList();}
        public Policy revise(Memory entry){
            if(!id.equals(entry.profileId()))throw new IllegalArgumentException("Cross-profile memory");
            List<Memory> next=new ArrayList<>(memory);
            for(int i=0;i<next.size();i++)if(next.get(i).id().equals(entry.id())){
                if(entry.revision()<=next.get(i).revision())throw new IllegalArgumentException("Stale memory revision");
                next.set(i,entry);return new Policy(id,language,goal,tasks,next);
            }
            next.add(entry);return new Policy(id,language,goal,tasks,next);
        }
        public Policy remove(String memoryId){return new Policy(id,language,goal,tasks,memory.stream().filter(m->!m.id().equals(memoryId)).toList());}
        public String fingerprint(){
            StringBuilder b=new StringBuilder();
            Evidence.field(b,id);Evidence.field(b,language);Evidence.field(b,goal);
            tasks.stream().sorted().forEach(t->Evidence.field(b,t.name()));
            approved().stream().sorted(Comparator.comparing(Memory::id)).forEach(m->{
                Evidence.field(b,m.id());Evidence.field(b,m.kind().name());Evidence.field(b,m.instruction());
                Evidence.field(b,m.provenance());Evidence.field(b,Long.toString(m.revision()));
            });
            return Evidence.digest(b.toString());
        }
    }
    private Profile(){}
}
