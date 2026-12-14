package com.derashtudio.locallab;
import java.util.*;
public final class LabAlignmentChecks {
 static int n;
 static void ok(boolean b,String m){if(!b)throw new AssertionError(m);n++;}
 public static void main(String[] args){
  String[] valid={
   "Un hombre reservó tiempo para estudiar cada noche. Después de unos días comprendió que debía mantener su decisión.",
   "Llegaron visitas cuando iba a estudiar. Al día siguiente consultó a su Rab.",
   "El Rab respondió: No debes ignorar a los invitados; averigua si puedes estudiar a otra hora.",
   "Hay que distinguir el cambio de hora de la cancelación. No implica que pueda modificar sus compromisos a voluntad.",
   "El alumno recuperó la tranquilidad, agradeció la explicación y no negó que tendría dificultades.",
   "Una semana después estudió 20 minutos."
  };
  List<String> previous=new ArrayList<>();
  for(int i=0;i<valid.length;i++){ok(LabAlignment.issue(i,valid[i],previous).isEmpty(),"valid "+i);previous.add(valid[i]);}
  ok(!LabAlignment.issue(0,valid[1],List.of()).isEmpty(),"shift 1->2");
  ok(!LabAlignment.issue(1,valid[1]+" "+valid[2],List.of()).isEmpty(),"2 includes 3");
  ok(!LabAlignment.issue(2,valid[3],List.of()).isEmpty(),"shift 3->4");
  ok(!LabAlignment.issue(3,valid[3]+" "+valid[4],List.of()).isEmpty(),"4 includes 5");
  ok(!LabAlignment.issue(4,valid[4],List.of(valid[4])).isEmpty(),"duplicate");
  ok(!LabAlignment.issue(5,"Una semana después estudió.",List.of()).isEmpty(),"missing minutes");
  ok(!LabAlignment.issue(0,valid[0]+" שלום",List.of()).isEmpty(),"residual Hebrew");
  ok(!LabAlignment.issue(0,valid[0]+" TARGET:",List.of()).isEmpty(),"prompt echo");
  ok(!LabAlignment.issue(0,valid[0]+"\n\nMás texto.",List.of()).isEmpty(),"extra paragraph");
  ok(LabAlignment.warning("El rabino respondió.").contains("Rab"),"style warning");
  System.out.println(n+" alignment regression checks passed");
 }
}
