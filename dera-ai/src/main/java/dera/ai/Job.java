package dera.ai;

import java.util.*;

/** Checkpoint contract: storage adapter must atomically persist state before acknowledging progress. */
public final class Job {
    private Job(){}
    public enum Stage { PLAN, DRAFT, VERIFY, REPAIR, FINALIZE }
    public enum Status { RUNNING, WAITING, PAUSED, NEEDS_REVIEW, COMPLETE, FAILED }
    public record Key(String sourceHash,String profileHash,String task,String configurationHash){
        public Key { for(String s:List.of(sourceHash,profileHash,task,configurationHash))if(s.isBlank())throw new IllegalArgumentException("Missing identity"); }
        public String fingerprint(){StringBuilder b=new StringBuilder();for(String s:List.of(sourceHash,profileHash,task,configurationHash))Evidence.field(b,s);return Evidence.digest(b.toString());}
    }
    public record Artifact(Stage stage,String digest,String payload){
        public Artifact{
            Objects.requireNonNull(stage);Objects.requireNonNull(digest);Objects.requireNonNull(payload);
            if(payload.isBlank()||!Evidence.digest(payload).equals(digest))throw new IllegalArgumentException("Corrupt artifact");
        }
        public static Artifact of(Stage stage,String payload){return new Artifact(stage,Evidence.digest(payload),payload);}
    }
    public record State(Key key,long revision,Stage next,Status status,Map<Stage,Artifact> artifacts,long wakeAtMs,String reason){
        public State{
            Objects.requireNonNull(key);Objects.requireNonNull(next);Objects.requireNonNull(status);Objects.requireNonNull(reason);
            artifacts=Map.copyOf(artifacts);
            if(revision<0||wakeAtMs<0||(status==Status.WAITING&&wakeAtMs==0))throw new IllegalArgumentException("Invalid checkpoint");
            for(var e:artifacts.entrySet())if(e.getKey()!=e.getValue().stage())throw new IllegalArgumentException("Wrong artifact stage");
            if(status==Status.COMPLETE&&!artifacts.containsKey(Stage.FINALIZE))throw new IllegalArgumentException("Missing final artifact");
        }
        public static State start(Key key){return new State(key,0,Stage.PLAN,Status.RUNNING,Map.of(),0,"");}
        public State transition(Status target,long wake,String reason){
            if(status==Status.COMPLETE||status==Status.FAILED)throw new IllegalStateException("Terminal job");
            if(target==Status.COMPLETE)throw new IllegalArgumentException("Finalize through commit");
            return new State(key,revision+1,next,target,artifacts,target==Status.WAITING?wake:0,reason);
        }
        public State commit(Artifact artifact,boolean verified){
            if(status!=Status.RUNNING||artifact.stage()!=next)throw new IllegalStateException("Unexpected stage");
            Map<Stage,Artifact> out=new EnumMap<>(Stage.class);out.putAll(artifacts);out.put(next,artifact);
            Stage after=switch(next){case PLAN->Stage.DRAFT;case DRAFT->Stage.VERIFY;case VERIFY->verified?Stage.FINALIZE:Stage.REPAIR;case REPAIR->Stage.VERIFY;case FINALIZE->Stage.FINALIZE;};
            if(next==Stage.FINALIZE){
                Artifact candidate=artifacts.getOrDefault(Stage.REPAIR,artifacts.get(Stage.DRAFT));
                if(!verified||!artifacts.containsKey(Stage.VERIFY)||candidate==null||!candidate.payload().equals(artifact.payload()))
                    throw new IllegalStateException("Final output differs from reviewed candidate");
            }
            if(next==Stage.REPAIR)out.remove(Stage.VERIFY);
            Status target=next==Stage.FINALIZE?Status.COMPLETE:Status.RUNNING;
            if(next==Stage.VERIFY&&!verified&&artifacts.containsKey(Stage.REPAIR))target=Status.NEEDS_REVIEW;
            return new State(key,revision+1,after,target,out,0,target==Status.NEEDS_REVIEW?"Repair did not pass independent review":"");
        }
        public boolean matches(Key expected){return key.fingerprint().equals(expected.fingerprint());}
    }
    public interface Store {
        Optional<State> load(Key key)throws Exception;
        /** Compare-and-swap by revision; expectedRevision=-1 creates an absent job. */
        boolean save(State next,long expectedRevision)throws Exception;
    }
}
