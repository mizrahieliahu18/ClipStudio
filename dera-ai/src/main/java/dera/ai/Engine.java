package dera.ai;

import java.util.*;

/** One deterministic, testable step. No Android, network, model SDK or blocking waits here. */
public final class Engine {
    private Engine(){}
    public interface Adapter {
        Job.Artifact execute(Job.Stage stage,Job.State checkpoint,Evidence.Source source,Profile.Policy profile)throws Exception;
    }
    public interface Gate {
        /** Independently validate the model's verification artifact and its relationship to the current draft. */
        boolean accept(Job.State checkpoint,Job.Artifact verification,Evidence.Source source,Profile.Policy profile)throws Exception;
    }
    public static final class ProviderFailure extends Exception {
        public final Routing.Failure kind; public final long retryAfterMs;
        public ProviderFailure(Routing.Failure kind,long retryAfterMs){super(kind.name());this.kind=kind;this.retryAfterMs=Math.max(0,retryAfterMs);}
    }
    public record Tick(Job.State job,Map<String,Routing.Health> health,String provider){public Tick{health=Map.copyOf(health);}}
    public static Tick step(Job.State before,Evidence.Source source,Profile.Policy profile,
          List<Routing.Provider> providers,Routing.Policy routing,Map<String,Routing.Health> health,
          Map<String,Adapter> adapters,Gate gate,long nowMs)throws Exception{
        if(!before.key().sourceHash().equals(source.fingerprint())||!before.key().profileHash().equals(profile.fingerprint()))
            throw new IllegalArgumentException("Source/profile changed");
        if(before.status()==Job.Status.COMPLETE||before.status()==Job.Status.FAILED||before.status()==Job.Status.PAUSED||before.status()==Job.Status.NEEDS_REVIEW)
            return new Tick(before,health,null);
        if(before.status()==Job.Status.WAITING&&before.wakeAtMs()>nowMs)return new Tick(before,health,null);
        Job.State active=before.status()==Job.Status.WAITING?before.transition(Job.Status.RUNNING,0,""):before;
        // Finalization is deterministic: no provider may rewrite the reviewed candidate.
        if(active.next()==Job.Stage.FINALIZE){
            Job.Artifact candidate=active.artifacts().getOrDefault(Job.Stage.REPAIR,active.artifacts().get(Job.Stage.DRAFT));
            if(candidate==null||!gate.accept(active,active.artifacts().get(Job.Stage.VERIFY),source,profile))
                return new Tick(active.transition(Job.Status.NEEDS_REVIEW,0,"Final gate rejected reviewed candidate"),health,null);
            return new Tick(active.commit(Job.Artifact.of(Job.Stage.FINALIZE,candidate.payload()),true),health,null);
        }
        // The requested context size must be conservative; adapter may choose a smaller evidence window.
        long chars=source.segments().stream().mapToLong(s->s.text().length()).sum();
        chars+=active.artifacts().values().stream().mapToLong(a->a.payload().length()).sum();
        chars+=profile.approved().stream().mapToLong(m->m.instruction().length()).sum()+profile.goal().length();
        Routing.Capability cap=active.next()==Job.Stage.PLAN||active.next()==Job.Stage.VERIFY
            ?Routing.Capability.STRUCTURED:Routing.Capability.TEXT;
        Routing.Decision pick=Routing.choose(providers,routing,new Routing.Request(cap,(int)Math.min(Integer.MAX_VALUE,chars)),health,nowMs);
        if(pick.state()==Routing.State.WAITING)return new Tick(active.transition(Job.Status.WAITING,pick.wakeAtMs(),pick.reason()),health,null);
        if(pick.state()==Routing.State.BLOCKED)return new Tick(active.transition(Job.Status.NEEDS_REVIEW,0,pick.reason()),health,null);
        Adapter adapter=adapters.get(pick.provider());
        if(adapter==null)throw new IllegalStateException("Missing adapter");
        Map<String,Routing.Health> nextHealth=new HashMap<>(health);
        try{
            Job.Artifact output=adapter.execute(active.next(),active,source,profile);
            boolean verified=active.next()==Job.Stage.VERIFY&&gate.accept(active,output,source,profile);
            Job.State after=active.commit(output,verified);
            nextHealth.put(pick.provider(),Routing.Health.healthy());
            return new Tick(after,nextHealth,pick.provider());
        }catch(ProviderFailure failure){
            nextHealth.put(pick.provider(),Routing.failed(health.getOrDefault(pick.provider(),Routing.Health.healthy()),failure.kind,nowMs,failure.retryAfterMs));
            return new Tick(active.transition(Job.Status.RUNNING,0,"Provider temporarily or permanently unavailable: "+failure.kind),nextHealth,pick.provider());
        }
    }
}
