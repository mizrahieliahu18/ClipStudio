package dera.ai;

import java.util.*;

/** Pure scheduler: caller persists cooldowns and schedules wakeups, never sleeps in inference. */
public final class Routing {
    private Routing(){}
    public enum Capability { SPEECH, TEXT, STRUCTURED, VISION }
    public enum Failure { QUOTA, UNAVAILABLE, NETWORK, INVALID_KEY, BILLING, INVALID_OUTPUT }
    public record Provider(String id,Set<Capability> capabilities,boolean local,boolean free,boolean enabled,int maxInputChars){
        public Provider { Objects.requireNonNull(id); capabilities=Set.copyOf(capabilities);if(id.isBlank()||maxInputChars<=0)throw new IllegalArgumentException(); }
    }
    public record Policy(String preferred,Set<String> approvedCloud,boolean offlineOnly){
        public Policy {approvedCloud=Set.copyOf(approvedCloud);}
    }
    public record Request(Capability capability,int inputChars){
        public Request {Objects.requireNonNull(capability);if(inputChars<0)throw new IllegalArgumentException();}
    }
    public record Health(long availableAtMs,boolean disabled,int failures){
        public Health{if(availableAtMs<0||failures<0)throw new IllegalArgumentException();}
        public static Health healthy(){return new Health(0,false,0);}
    }
    public enum State { READY, WAITING, BLOCKED }
    public record Decision(State state,String provider,long wakeAtMs,String reason){}
    public static Decision choose(List<Provider> providers,Policy policy,Request request,Map<String,Health> health,long nowMs){
        List<Provider> allowed=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(Provider p:providers){
            if(!ids.add(p.id()))throw new IllegalArgumentException("Duplicate provider");
            if(p.enabled()&&p.free()&&p.capabilities().contains(request.capability())&&p.maxInputChars()>=request.inputChars()
              &&(p.local()||(!policy.offlineOnly()&&policy.approvedCloud().contains(p.id()))))allowed.add(p);
        }
        allowed.sort(Comparator.comparingInt(p->p.id().equals(policy.preferred())?0:p.local()?1:2));
        long earliest=Long.MAX_VALUE;
        for(Provider p:allowed){
            Health h=health.getOrDefault(p.id(),Health.healthy());
            if(h.disabled())continue;
            if(h.availableAtMs()<=nowMs)return new Decision(State.READY,p.id(),nowMs,"eligible");
            earliest=Math.min(earliest,h.availableAtMs());
        }
        if(earliest!=Long.MAX_VALUE)return new Decision(State.WAITING,null,earliest,"All eligible providers temporarily unavailable");
        return new Decision(State.BLOCKED,null,0,"No eligible provider with required capabilities and policy");
    }
    public static Health failed(Health old,Failure failure,long nowMs,long retryAfterMs){
        int n=Math.min(16,old.failures()+1);
        if(failure==Failure.INVALID_KEY||failure==Failure.BILLING)return new Health(0,true,n);
        if(failure==Failure.INVALID_OUTPUT&&n>=3)return new Health(0,true,n);
        long backoff=Math.min(900_000L,5_000L*(1L<<Math.min(n,8)));
        long delay=Math.max(backoff,Math.max(0,retryAfterMs));
        long next=delay>Long.MAX_VALUE-nowMs?Long.MAX_VALUE:nowMs+delay;
        return new Health(Math.max(old.availableAtMs(),next),false,n);
    }
}
