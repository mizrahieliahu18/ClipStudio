package com.clipstudio.local;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

/** A user-started foreground job. Checkpoints survive process death; resume is explicit. */
public final class ProcessingService extends Service {
    static volatile boolean running=false;
    static final String START="start",PAUSE="pause";
    private static final String CHANNEL="derashtudio_processing";
    private static final int NOTIFICATION=606;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean pause,timeout;
    private volatile ProcessingJob job;
    private PowerManager.WakeLock wake;
    private long lastWrite;
    private final Pattern percent=Pattern.compile("(?<!\\d)(\\d{1,3})\\s*%");
    static void start(Context c){
        if(running)return;
        Intent i=new Intent(c,ProcessingService.class).setAction(START);
        c.startForegroundService(i);
    }
    static void pause(Context c){
        if(running)c.startService(new Intent(c,ProcessingService.class).setAction(PAUSE));
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Procesamiento de Derashtudio",NotificationManager.IMPORTANCE_LOW));
    }
    private Notification notification(String message,boolean active){
        Intent open=new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setContentTitle("Derashtudio")
            .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
            .setSmallIcon(android.R.drawable.ic_menu_manage).setContentIntent(pi).setOnlyAlertOnce(true).setOngoing(active);
        if(active){
            Matcher m=percent.matcher(message);int value=-1;
            while(m.find()){int v=Integer.parseInt(m.group(1));if(v<=100)value=v;}
            b.setProgress(100,Math.max(0,value),value<0);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ProcessingService.class).setAction(PAUSE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null,"Pausar",stop).build());
        }
        return b.build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&PAUSE.equals(intent.getAction())){pause=true;return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        job=ProcessingJob.read(this);
        if(job==null||!job.pending()){
            startForeground(NOTIFICATION,notification("No hay tareas pendientes.",true));stopSelf();return START_NOT_STICKY;
        }
        pause=false;timeout=false;running=true;
        try{
            int type=Build.VERSION.SDK_INT>=35?ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING:ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
            startForeground(NOTIFICATION,notification("Preparando conferencia…",true),type);
            PowerManager pm=getSystemService(PowerManager.class);
            wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Derashtudio:processing");
            wake.setReferenceCounted(false);wake.acquire(6*60*60*1000L);
            job.update("running","Preparando conferencia…");
            worker.execute(this::execute);
        }catch(Exception e){
            try{job.update("error","No se pudo iniciar el procesamiento: "+e.getMessage());}catch(Exception ignored){}
            running=false;releaseWake();stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void check(){
        if(pause||timeout||Thread.currentThread().isInterrupted())throw new CancellationException("Procesamiento pausado");
    }
    private void status(String text){
        check();
        long now=SystemClock.elapsedRealtime();
        if(now-lastWrite<450&&!text.contains("100%"))return;
        lastWrite=now;
        try{job.update("running",text);}catch(Exception e){throw new IllegalStateException("No se pudo guardar el avance.",e);}
        getSystemService(NotificationManager.class).notify(NOTIFICATION,notification(text,true));
    }
    private void execute(){
        String state="done",message="Procesamiento terminado.";
        try{
            JSONObject d=job.data;
            String kind=d.optString("kind","clips");
            String local=d.optString("local");
            Uri uri=local.isEmpty()?null:Uri.parse(local);
            String url=d.optString("url"),rules=d.optString("dictionary");
            boolean online=uri==null;
            WhisperEngine.Model model=WhisperEngine.Model.valueOf(d.optString("model","BASE"));
            boolean batch=kind.equals("batch");
            if((kind.equals("word")||batch)&&!d.optBoolean("wordDone")){
                String method=d.optString("method","whisper");
                if(method.equals("auto")||batch)method="whisper";
                if(method.equals("captions")&&!online)method="whisper";
                WhisperEngine.Model speech=batch?WhisperEngine.Model.BASE:model;
                EditorialProject project=new EditorialProject(this,online?url:local,online,method,speech,rules);
                project.state.put("title",d.optString("title","Conferencia"));
                project.state.put("author",d.optString("author","Rav Shaul A. Maleh"));
                project.state.put("date",d.optString("date"));project.save();
                project.transcribe(this::status);
                check();
                if(d.optBoolean("redact",true)){
                    project.draft(d.optBoolean("brief")&&!batch,this::status);
                    if(batch&&d.optBoolean("brief"))project.draft(true,this::status);
                }
                d.put("editorialFolder",project.folder.getName());
                d.put("wordDone",true);job.save();
            }
            if((kind.equals("clips")||batch)&&!d.optBoolean("clipsDone")){
                Bundle defaults=new Bundle();
                defaults.putInt("style",3);defaults.putInt("font",3);defaults.putInt("model",model.ordinal());
                AutoClipEngine.Result r=AutoClipEngine.generate(this,uri,url,d.optInt("count",4),d.optInt("limit",60),
                    d.optString("focus"),d.optBoolean("semantic",true),d.optBoolean("deep",true),model,rules,defaults,new DraftStore(this),this::status,job.id);
                check();d.put("clips",new JSONArray(r.names));d.put("clipsSummary",r.summary());
                d.put("clipsDone",true);job.save();message=r.summary();
            }
            if(batch)message="Conferencia procesada: "+d.optString("clipsSummary")+" · Word listo para revisión.";
            else if(kind.equals("word"))message=d.optBoolean("redact",true)?"Borrador editorial listo para revisión.":"Transcripción guardada.";
        }catch(CancellationException e){state="paused";message="Tarea pausada. Reanuda desde Inicio.";}
        catch(Exception|LinkageError e){state=pause||timeout?"paused":"error";message=(state.equals("paused")?"Tarea pausada.":"Error: "+e.getMessage())+" · Puedes reanudar desde Inicio.";}
        finally{
            if(timeout){state="paused";message="Android limitó el tiempo de procesamiento. Abre Derashtudio para reanudar.";}
            try{job.update(state,message);}catch(Exception ignored){}
            final String result=message;
            releaseWake();
            main.post(()->{
                running=false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                getSystemService(NotificationManager.class).notify(NOTIFICATION,notification(result,false));
                stopSelf();
            });
        }
    }
    private synchronized void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();wake=null;}
    @Override public void onTimeout(int startId,int fgsType){
        timeout=true;pause=true;
        try{if(job!=null)job.update("paused","Android limitó el tiempo de procesamiento. Reanuda desde Inicio.");}catch(Exception ignored){}
        releaseWake();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){pause=true;releaseWake();worker.shutdownNow();super.onDestroy();}
}
