package com.clipstudio.local;
import java.util.*;

public final class JobTimingChecks {
    public static void main(String[] args) {
        JobTiming t=new JobTiming(Collections.emptyMap(),0);
        t.move("Transcripción",100);
        for(int i=1;i<=25;i++)t.move("Transcripción",100+i*400);
        t.move("Análisis editorial",10500);
        t.move("Redacción",12500);
        t.move("Revisión editorial",15500);
        t.move("Exportación",16500);
        t.move(null,17000);
        Map<String,Long> m=t.snapshot();
        if(m.get("Transcripción")!=10400L || m.get("Revisión editorial")!=1000L || m.get("Exportación")!=500L)
            throw new AssertionError("Lost subsecond samples or stage");
        if(m.values().stream().mapToLong(Long::longValue).sum()!=17000L)
            throw new AssertionError("Elapsed time lost");
        JobTiming resumed=new JobTiming(m,100000);
        resumed.move("Redacción",100500);
        resumed.move(null,102000);
        if(resumed.snapshot().get("Redacción")!=4500L)
            throw new AssertionError("Resume lost time or counted pause");
        if(!JobTiming.summary(m).contains("Tiempo activo total: 17 s"))
            throw new AssertionError("Short runs hidden");
        if(!"Análisis editorial".equals(JobTiming.stage("1 de 3 · Analizando todas las enseñanzas…"))
            || !"Redacción".equals(JobTiming.stage("2 de 3 · Redactando el capítulo (13%)"))
            || !"Revisión editorial".equals(JobTiming.stage("3 de 3 · Comprobando la fidelidad editorial…"))
            || !"Exportación".equals(JobTiming.stage("Exportando clip 1/3 · 50%")))
            throw new AssertionError("Stage classification failed");
        System.out.println("Processing timing: milliseconds, resume, short runs and editorial stages verified.");
    }
}
