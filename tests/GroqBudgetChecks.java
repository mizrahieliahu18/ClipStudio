package com.clipstudio.local;

public final class GroqBudgetChecks {
    static void check(boolean x,String why){if(!x)throw new AssertionError(why);}
    public static void main(String[] args){
        GroqBudget b=new GroqBudget();
        int a=4500;
        check(b.waitMillis(100,a)==0,"primera solicitud");
        GroqBudget.Ticket t=b.reserve(100,a);
        check(b.waitMillis(200,4000)>0,"previene exceso");
        b.actual(t,1800);
        check(b.waitMillis(200,4000)==0,"uso medido libera cuota");
        b.reserve(200,4000);
        check(b.waitMillis(300,3000)>0,"suma solicitudes concurrentes");
        check(b.waitMillis(61201,7200)==0,"ventana móvil vence");
        check(GroqBudget.fits("Texto breve de Torá"),"acepta solicitud breve");
        check(!GroqBudget.fits("a".repeat(30000)),"rechaza clase excesiva antes de enviarla");
        check(JobProgress.phase("Groq · 1 de 3 · Analizando sección 1 de 10 (0%)").equals("write"),"análisis cuenta en redacción");
        check(JobProgress.phase("Groq · 3 de 3 · Auditando sección 2 de 10 (43%)").equals("write"),"auditoría cuenta en redacción");
        check(Math.abs(JobProgress.local("write","Groq · 3 de 3 · Auditando sección 2 de 10 (43%)")-.43)<.001,"porcentaje global de secciones");
        check(JobTiming.stage("Groq · 1 de 3 · Analizando sección 1 de 10 (0%)").equals("Análisis editorial"),"tiempo análisis");
        check(JobTiming.stage("Groq · 3 de 3 · Auditando sección 1 de 10 (43%)").equals("Revisión editorial"),"tiempo revisión");
        System.out.println("GroqBudgetChecks: OK");
    }
}
