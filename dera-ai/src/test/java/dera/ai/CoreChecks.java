package dera.ai;

import java.util.*;

public final class CoreChecks {
    static int count;
    static void check(boolean value,String message){count++;if(!value)throw new AssertionError(message);}
    static void rejects(Runnable action){boolean rejected=false;try{action.run();}catch(IllegalArgumentException|IllegalStateException e){rejected=true;}check(rejected,"Expected rejection");}
    public static void main(String[] args)throws Exception{
        Evidence.Segment a=new Evidence.Segment("a",0,3000,"The first principle is to keep the original recording.");
        Evidence.Segment b=new Evidence.Segment("b",3000,6000,"The second principle is to distinguish dates from times.");
        Evidence.Source source=new Evidence.Source(List.of(a,b));
        check(source.supports(new Evidence.Quote("a","keep the original recording")),"literal anchor");
        check(!source.supports(new Evidence.Quote("b","keep the original recording")),"wrong source id");
        check(!source.supports(new Evidence.Quote("a","keep the modified recording")),"invented quote");
        rejects(()->new Evidence.Source(List.of(b,a)));
        rejects(()->new Evidence.Source(List.of(a,a)));
        Evidence.Claim claim=new Evidence.Claim("c1","Preserve original",List.of(new Evidence.Quote("a","keep the original recording")));
        check(new Evidence.Ledger(Set.of("c1"),List.of(claim)).validate(source).isEmpty(),"coverage");
        check(new Evidence.Ledger(Set.of("c1","c2"),List.of(claim)).validate(source).contains("uncovered claim: c2"),"missing coverage");
        check(!new Evidence.Ledger(Set.of("c1"),List.of(claim,claim)).validate(source).isEmpty(),"duplicate");
        check(!source.fingerprint().equals(new Evidence.Source(List.of(a)).fingerprint()),"source identity");
        Profile.Memory m=new Profile.Memory("m","lecture",Profile.Kind.STYLE,"Natural prose","approved sample",1,true);
        Profile.Memory unapproved=new Profile.Memory("u","lecture",Profile.Kind.STYLE,"unapproved","suggestion",1,false);
        Profile.Policy profile=new Profile.Policy("lecture","en","Write faithful chapters",Set.of(Profile.Task.DOCUMENT),List.of(m,unapproved));
        check(profile.approved().size()==1,"approval");
        rejects(()->profile.revise(m));
        rejects(()->profile.revise(new Profile.Memory("z","other",Profile.Kind.STYLE,"different","sample",1,true)));
        check(!profile.fingerprint().equals(profile.remove("m").fingerprint()),"memory changes invalidate checkpoint");
        var caps=Set.of(Routing.Capability.TEXT,Routing.Capability.STRUCTURED);
        var p=new Routing.Provider("preferred",caps,false,true,true,10000);
        var q=new Routing.Provider("fallback",caps,true,true,true,10000);
        var paid=new Routing.Provider("paid",caps,false,false,true,10000);
        var policy=new Routing.Policy("preferred",Set.of("preferred","paid"),false);
        var request=new Routing.Request(Routing.Capability.TEXT,500);
        var providers=List.of(p,q,paid);
        check(Routing.choose(providers,policy,request,Map.of(),1000).provider().equals("preferred"),"priority");
        var cooldown=Routing.failed(Routing.Health.healthy(),Routing.Failure.QUOTA,1000,795000);
        check(cooldown.availableAtMs()==796000,"long retry-after preserved");
        check(Routing.choose(providers,policy,request,Map.of("preferred",cooldown),1000).provider().equals("fallback"),"immediate fallback");
        var both=Map.of("preferred",cooldown,"fallback",new Routing.Health(15000,false,1));
        check(Routing.choose(providers,policy,request,both,1000).wakeAtMs()==15000,"earliest retry");
        check(Routing.choose(List.of(p,paid),new Routing.Policy("preferred",Set.of(),true),request,Map.of(),1000).state()==Routing.State.BLOCKED,"privacy and cost");
        check(Routing.failed(Routing.Health.healthy(),Routing.Failure.BILLING,1000,0).disabled(),"no billing fallback");
        Job.Key key=new Job.Key(source.fingerprint(),profile.fingerprint(),"document","cfg");
        Job.State start=Job.State.start(key);
        rejects(()->start.commit(Job.Artifact.of(Job.Stage.DRAFT,"wrong order"),false));
        rejects(()->new Job.Artifact(Job.Stage.PLAN,"wrong hash","payload"));
        Job.State paused=start.transition(Job.Status.PAUSED,0,"user");
        check(paused.artifacts().isEmpty()&&paused.next()==Job.Stage.PLAN,"pause preserves stage");
        Map<String,Engine.Adapter> adapters=Map.of("preferred",(stage,state,src,prof)->{throw new Engine.ProviderFailure(Routing.Failure.QUOTA,795000);},
            "fallback",(stage,state,src,prof)->Job.Artifact.of(stage,stage.name()+" result"));
        Engine.Gate gate=(state,verification,src,prof)->verification!=null&&verification.stage()==Job.Stage.VERIFY;
        var failed=Engine.step(start,source,profile,providers,policy,Map.of(),adapters,gate,1000);
        check(failed.job().next()==Job.Stage.PLAN&&failed.job().artifacts().isEmpty(),"failure does not advance");
        var tick=Engine.step(failed.job(),source,profile,providers,policy,failed.health(),adapters,gate,1001);
        check(tick.provider().equals("fallback")&&tick.job().next()==Job.Stage.DRAFT,"automatic provider fallback");
        Job.State current=tick.job();
        for(int i=0;i<3;i++){tick=Engine.step(current,source,profile,providers,policy,tick.health(),adapters,gate,1002+i);current=tick.job();}
        check(current.status()==Job.Status.COMPLETE&&current.artifacts().size()==4,"verified pipeline");
        Job.State repair=start.commit(Job.Artifact.of(Job.Stage.PLAN,"plan"),false)
            .commit(Job.Artifact.of(Job.Stage.DRAFT,"draft"),false)
            .commit(Job.Artifact.of(Job.Stage.VERIFY,"bad"),false)
            .commit(Job.Artifact.of(Job.Stage.REPAIR,"repair"),false);
        check(repair.next()==Job.Stage.VERIFY&&!repair.artifacts().containsKey(Job.Stage.VERIFY),"repair invalidates verification");
        check(repair.commit(Job.Artifact.of(Job.Stage.VERIFY,"still bad"),false).status()==Job.Status.NEEDS_REVIEW,"bounded repair");
        check(current.artifacts().get(Job.Stage.FINALIZE).payload().equals(current.artifacts().get(Job.Stage.DRAFT).payload()),"final output identical to reviewed draft");
        Job.State reviewed=start.commit(Job.Artifact.of(Job.Stage.PLAN,"plan"),false)
            .commit(Job.Artifact.of(Job.Stage.DRAFT,"draft"),false).commit(Job.Artifact.of(Job.Stage.VERIFY,"review"),true);
        rejects(()->reviewed.commit(Job.Artifact.of(Job.Stage.FINALIZE,"changed"),true));
        java.nio.file.Path root=java.nio.file.Files.createTempDirectory("dera-check");
        try{
            DiskStore store=new DiskStore(root);
            check(store.load(key).isEmpty(),"empty checkpoint");
            check(store.save(start,-1),"create checkpoint");
            check(!store.save(paused,-1),"reject stale writer");
            check(store.save(paused,start.revision()),"save checkpoint");
            check(new DiskStore(root).load(key).orElseThrow().equals(paused),"recover after process restart");
            check(store.save(current,paused.revision()),"persist final result");
            check(new DiskStore(root).load(key).orElseThrow().equals(current),"recover all artifacts");
            java.nio.file.Files.write(root.resolve(key.fingerprint()+".checkpoint"),new byte[]{1,2,3});
            boolean corrupt=false;try{store.load(key);}catch(java.io.IOException e){corrupt=true;}
            check(corrupt,"reject corrupt checkpoint");
        }finally{
            try(var paths=java.nio.file.Files.list(root)){for(var pth:paths.toList())java.nio.file.Files.deleteIfExists(pth);}
            java.nio.file.Files.deleteIfExists(root);
        }
        System.out.println("CoreChecks: "+count+" assertions passed");
    }
}
