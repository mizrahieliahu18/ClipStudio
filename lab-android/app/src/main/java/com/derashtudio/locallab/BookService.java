package com.derashtudio.locallab;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Explicit user-started local file processing. No automatic restart, no network access. */
public final class BookService extends Service {
 private static final String SHA="bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942";
 private static final String CHANNEL="book-local-v1",START="dera.book.START",PAUSE="dera.book.PAUSE";
 private static final int ID=203;
 private static volatile boolean active=false,stop=false;
 private static volatile String message="";
 private boolean launched=false;
 private long lastNotify=0;
 private PowerManager.WakeLock lock;
 static boolean active(){return active;}
 static String message(){return message;}
 static synchronized boolean launch(Context c){
  if(active||!EngineGate.acquire())return false;
  active=true;stop=false;message="Preparando traducción local…";
  try{c.startForegroundService(new Intent(c,BookService.class).setAction(START));return true;}
  catch(RuntimeException e){message="No se pudo iniciar el servicio: "+e.getMessage();active=false;EngineGate.release();return false;}
 }
 static void pause(){stop=true;message="Pausando; se conserva el último grupo guardado…";}
 @Override public IBinder onBind(Intent i){return null;}
 private Notification notification(String text,boolean ongoing){
  Intent open=new Intent(this,BookPilotActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent tap=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,BookService.class).setAction(PAUSE),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Dera · traducción local").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setContentIntent(tap).setOngoing(ongoing);
  if(ongoing)n.addAction(new Notification.Action.Builder(null,"Pausar",pause).build());
  return n.build();
 }
 @Override public int onStartCommand(Intent i,int flags,int id){
  String action=i==null?"":i.getAction();
  if(PAUSE.equals(action)){pause();if(!launched)stopSelf();return START_NOT_STICKY;}
  if(!START.equals(action)||!active){stopSelf();return START_NOT_STICKY;}
  if(launched)return START_NOT_STICKY;
  launched=true;
  try{
   NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Traducción local",NotificationManager.IMPORTANCE_LOW));
   startForeground(ID,notification(message,true));
   lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Dera:BookTranslation");
   lock.setReferenceCounted(false);lock.acquire(6*60*60*1000L);
   new Thread(this::work,"dera-book-service").start();
  }catch(Throwable e){finish("No se pudo iniciar: "+e.getMessage());}
  return START_NOT_STICKY;
 }
 @Override public void onTimeout(int startId,int fgsType){
  pause();message="Límite de Android alcanzado. Reanuda desde el último grupo guardado.";
  if(lock!=null&&lock.isHeld())lock.release();
  stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
 }
 @Override public void onDestroy(){if(active)stop=true;if(lock!=null&&lock.isHeld())lock.release();super.onDestroy();}
 private boolean allowed(){
  if(stop)return false;
  PowerManager p=getSystemService(PowerManager.class);int b=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
  if(p.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE||(b>=0&&b<15)){stop=true;message="Pausa de seguridad por temperatura o batería";return false;}
  return true;
 }
 private void check()throws IOException{if(!allowed())throw new InterruptedIOException(message);}
 private String hash(ModelVault.Lease f)throws Exception{
  MessageDigest m=MessageDigest.getInstance("SHA-256");
  try(InputStream in=new BufferedInputStream(f.stream())){byte[] a=new byte[262144];int n;while((n=in.read(a))!=-1){check();m.update(a,0,n);}}
  StringBuilder s=new StringBuilder();for(byte v:m.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
 }
 private void say(String s){
  if(stop)return;message=s;long now=SystemClock.elapsedRealtime();
  if(now-lastNotify>=1200){lastNotify=now;getSystemService(NotificationManager.class).notify(ID,notification(s,true));}
 }
 private AtomicFile file(){return new AtomicFile(new File(getFilesDir(),"book-pilot-v1.json"));}
 private void save(JSONObject p)throws Exception{
  AtomicFile state=file();FileOutputStream f=state.startWrite();try{f.write(p.toString().getBytes(StandardCharsets.UTF_8));state.finishWrite(f);}catch(Exception e){state.failWrite(f);throw e;}
 }
 private static List<String> strings(JSONArray a)throws Exception{List<String> x=new ArrayList<>();for(int i=0;i<a.length();i++)x.add(a.getString(i));return x;}
 private void work(){
  String end="Libro procesado; borrador pendiente de revisión";
  long started=SystemClock.elapsedRealtime();
  try{
   JSONObject p=new JSONObject(new String(file().readFully(),StandardCharsets.UTF_8));
   if(!BookPilotCore.POLICY.equals(p.getString("policy")))throw new IOException("Proyecto incompatible");
   String mode=p.optString("inputMode",BookInput.RAW);int modelIndex=BookEngine.validate(p.getString("sha"),mode);
   List<String> source=strings(p.getJSONArray("source"));List<BookPilotCore.Group> groups=BookPilotCore.groups(source);int n=p.getInt("done");
   if(n<0||n>groups.size()||p.getJSONArray("translated").length()!=(n==0?0:groups.get(n-1).last))throw new IOException("Punto de control inválido");
   if(p.has("failure"))throw new IOException("Revisa el grupo detenido antes de continuar");
   try(ModelVault.Lease model=ModelVault.open(this,modelIndex)){
   say("Verificando "+BookEngine.label(modelIndex)+"…");if(!BookEngine.sha(modelIndex).equals(hash(model)))throw new IOException("SHA-256 del modelo no coincide");
   int threads=Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()));
   for(int k=n;k<groups.size();k++){
    check();
    // Stay below Android 15 dataSync quota; preserve state and require user resumption.
    if(SystemClock.elapsedRealtime()-started>=5*60*60*1000L){end="Pausa preventiva de sesión; reanuda desde el último grupo";break;}
    BookPilotCore.Group g=groups.get(k);List<String> src=source.subList(g.first,g.last);String hebrew=String.join("\n\n",src);
    final String prefix="Grupo "+(k+1)+"/"+groups.size();say(prefix+" · preparando contexto…");long t=SystemClock.elapsedRealtime();String raw;
    try{
     byte[] b=LabActivity.infer(model.fd(),(BookPilotCore.RULES+"\n\n"+String.join("\n\n",BookInput.prepareAll(src,mode))).getBytes(StandardCharsets.UTF_8),threads,tokens->{say(prefix+" · "+LabActivity.phase(tokens));return allowed();});
     check();raw=new String(b,StandardCharsets.UTF_8).trim();
    }catch(Exception e){if(stop)throw e;p.put("failure",new JSONObject().put("reason",String.valueOf(e.getMessage())).put("source",hebrew).put("raw",""));save(p);throw e;}
    double elapsed=(SystemClock.elapsedRealtime()-t)/1000.0;List<String> es=BookPilotCore.split(raw);String issue;
    try{issue=BookInput.issue(src,es,mode);}catch(RuntimeException ex){String why="Error técnico de validación: "+ex.getClass().getSimpleName();p.put("failure",new JSONObject().put("reason",why).put("source",hebrew).put("raw",raw));save(p);throw new IOException(why,ex);}
    if(!issue.isEmpty()){p.put("failure",new JSONObject().put("reason",issue).put("source",hebrew).put("raw",raw));save(p);throw new IOException(issue);}
    JSONArray arr=new JSONArray(p.getJSONArray("translated").toString());
    // Only the explicitly selected experimental normalized run applies these spelling rules.
    JSONArray previousAudit=p.optJSONArray("lexicalAudit");JSONArray audit=previousAudit==null?new JSONArray():new JSONArray(previousAudit.toString());
    try{for(int i=0;i<es.size();i++){
     String before=es.get(i).trim(),after=before;
     if(BookInput.NORMAL.equals(mode)){
      BookLexicalReview.Result r=BookLexicalReview.inspect(src.get(i),before);
      after=r.text;
      if(!r.edits.isEmpty()||!r.warnings.isEmpty())audit.put(new JSONObject().put("paragraph",g.first+i+1).put("before",before).put("after",after).put("edits",new JSONArray(r.edits)).put("warnings",new JSONArray(r.warnings)));
     }
     arr.put(after);
    }}catch(RuntimeException ex){String why="Error técnico de auditoría léxica: "+ex.getClass().getSimpleName();p.put("failure",new JSONObject().put("reason",why).put("source",hebrew).put("raw",raw));save(p);throw new IOException(why,ex);}
    p.put("translated",arr);if(audit.length()>0)p.put("lexicalAudit",audit);
    p.put("done",k+1).put("seconds",p.optDouble("seconds",0)+elapsed);p.remove("failure");save(p);
    say("Guardados "+(k+1)+"/"+groups.size()+" grupos · "+arr.length()+"/"+source.size()+" párrafos");
   }
   }
  }catch(Throwable e){end=stop?"Pausado; último grupo completo conservado":"Detenido: "+String.valueOf(e.getMessage());}
  finally{try{LabActivity.release();}finally{final String result=end;new Handler(Looper.getMainLooper()).post(()->finish(result));}}
 }
 private void finish(String result){
  if(lock!=null&&lock.isHeld())lock.release();
  message=result;stopForeground(STOP_FOREGROUND_REMOVE);
  try{getSystemService(NotificationManager.class).notify(ID,notification(result,false));}catch(RuntimeException ignored){}
  active=false;EngineGate.release();stopSelf();
 }
}
