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
@androidx.media3.common.util.UnstableApi
public final class ProcessingService extends Service {
    static volatile boolean running=false;
    static final String START="start",PAUSE="pause";
    // Working: silent, minimized, no status-bar icon (Android requires it while we work in the background).
    private static final String CHANNEL="derashtudio_working";
    // Done: one normal notification when the result is ready.
    private static final String DONE_CHANNEL="derashtudio_done_v3";
    static final int DONE_NOTIFICATION=2;
    private String lastStage="";
    private JobProgress overall;
    private String lastEta="";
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
        GeminiWriter.key(c);Turns.fresh(); // he asked for it: every Gemini is asked again
        wake(c);
    }
    /** The alarm: it goes on by itself, and the Geminis that were full are left alone until their hour. */
    static void wake(Context c){
        if(running)return;
        Intent i=new Intent(c,ProcessingService.class).setAction(START);
        c.startForegroundService(i);
    }
    /** Set the moment "Pausar" or "Cancelar" is tapped, until the work has really stopped (the screen says "Pausando…"). */
    static volatile boolean stopping=false;
    /** "Cancelar": once stopped, the job is discarded instead of left paused. */
    static volatile boolean cancelAfterStop=false;
    /** The retry waiting its minute (null when none): a pause or cancel then ends it at once. */
    private Runnable retryRun;
    static void pause(Context c){
        if(running){stopping=true;c.startService(new Intent(c,ProcessingService.class).setAction(PAUSE));}
    }
    /** Stops and throws the job away (what was already saved in the project stays). The next one in line starts. */
    static void cancel(Context c)throws Exception{
        if(running){cancelAfterStop=true;pause(c);return;}
        ProcessingJob.discard(c);
        if(ProcessingJob.queue(c).length()>0)start(c);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        Diag.install(this);
        try { SoundAlike.load(getAssets().open("es_words.txt"));SoundAlike.loadNames(BookTranslation.asset(this,"nombres_clases.txt")+"\n"+BookTranslation.asset(this,"terminos_vistos.txt")); } catch (Exception ignored) { }
        super.onCreate();
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.deleteNotificationChannel("derashtudio_processing");
        NotificationChannel working=new NotificationChannel(CHANNEL,"Trabajando en segundo plano",NotificationManager.IMPORTANCE_MIN);
        working.setDescription("Aviso discreto mientras Derashtudio procesa. Puedes ocultarlo.");
        working.setShowBadge(false);
        manager.createNotificationChannel(working);
        // A single short touch. It was long, short, long (over a second) every time something stopped or finished: too much. Android keeps the
        // vibration a channel was born with, so it needs a new one.
        manager.deleteNotificationChannel("derashtudio_done");manager.deleteNotificationChannel("derashtudio_done_v2");
        NotificationChannel done=new NotificationChannel(DONE_CHANNEL,"Listo",NotificationManager.IMPORTANCE_HIGH);
        done.setDescription("Te avisa cuando tus clips o tu Word están listos.");
        done.enableVibration(true);done.setVibrationPattern(new long[]{0,60});
        manager.createNotificationChannel(done);
    }
    private Notification notification(String message,boolean active){return notification("¡Listo!",message,active);}
    private Notification notification(String title,String message,boolean active){
        Intent open=new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,active?CHANNEL:DONE_CHANNEL)
            .setContentTitle(active?"Derashtudio está trabajando":title)
            .setContentText(active?stage(message)+(overall==null?"":" · "+(int)Math.floor(overall.fraction()*100)+"% · "+JobProgress.eta(overall.minutesLeft(SystemClock.elapsedRealtime()),overall.elapsedMinutes(SystemClock.elapsedRealtime()))):message)
            .setSmallIcon(R.drawable.ic_stat_derash).setContentIntent(pi).setOnlyAlertOnce(active).setOngoing(active)
            .setAutoCancel(!active).setShowWhen(!active);
        if(!active)b.setStyle(new Notification.BigTextStyle().bigText(message));
        if(active){
            b.setCategory(Notification.CATEGORY_PROGRESS);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ProcessingService.class).setAction(PAUSE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null,"Pausar",stop).build());
        }
        return b.build();
    }
    /** "Redactando el Word · sección 2 de 6 (35%)" → "Redactando el Word": no numbers to watch. */
    private static String stage(String message){
        String m=message==null?"":message;
        int cut=m.indexOf(" · ");if(cut<0)cut=m.indexOf(" (");if(cut<0)cut=m.indexOf(":");
        String s=(cut>0?m.substring(0,cut):m).trim();
        return s.isEmpty()?"Procesando":s;
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&PAUSE.equals(intent.getAction())){
            pause=true;YouTubeEngine.stopDownloads();
            // Stop right away, not at the end of the block being transcribed (that could take minutes).
            if(running)WhisperEngine.abort();
            // Waiting on the network or on the video encoder used to hold the pause for a long while:
            // waking the work thread makes it stop at once (what was saved stays saved).
            Thread t=workThread;if(running&&t!=null)t.interrupt();
            GeminiWriter.cancelAll();
            // Waiting the minute before a retry: stop now instead of at the end of the minute.
            Runnable waiting=retryRun;if(waiting!=null){main.removeCallbacks(waiting);main.post(waiting);}
            // The notification says it at once: tapping Pausar used to look like nothing happened until the work stopped.
            if(running)try{getSystemService(NotificationManager.class).notify(NOTIFICATION,notification("En pausa","Lo avanzado está guardado. Abre la app y toca Reanudar cuando quieras.",false));}catch(Exception ignored){}
            return START_NOT_STICKY;
        }
        if(running)return START_STICKY;
        job=ProcessingJob.read(this);
        // Nothing left to resume: take the next job waiting in line.
        if(job==null||!job.pending()){try{ProcessingJob next=ProcessingJob.promote(this);if(next!=null)job=next;}catch(Exception ignored){}}
        boolean restarted=intent==null;
        if(job==null||!job.pending()||(restarted&&"paused".equals(job.data.optString("state")))){
            startForeground(NOTIFICATION,notification("No hay tareas pendientes.",true));stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY;
        }
        pause=false;timeout=false;running=true;stopping=false;cancelAfterStop=false;
        try{
            int type=Build.VERSION.SDK_INT>=35?ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING:ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
            startForeground(NOTIFICATION,notification("Preparando conferencia…",true),type);
            if(WhisperEngine.power==null)WhisperEngine.power=(android.os.PowerManager)getSystemService(POWER_SERVICE);
            PowerManager pm=getSystemService(PowerManager.class);
            wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Derashtudio:processing");
            wake.setReferenceCounted(false);wake.acquire(6*60*60*1000L);
            job.data.remove("wakeAt");WakeUp.cancel(this);
            job.update("running","Preparando conferencia…");
            worker.execute(this::execute);
            return START_STICKY;
        }catch(Exception e){
            try{job.update("error","No se pudo iniciar el procesamiento: "+e.getMessage());}catch(Exception ignored){}
            running=false;releaseWake();stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void check(){
        if(pause||timeout||Thread.currentThread().isInterrupted())throw new CancellationException("Procesamiento pausado");
    }
    private void status(String line){
        check();
        final String text=GeminiWriter.whileFull(line);
        long now=SystemClock.elapsedRealtime();
        recordTiming(JobTiming.stage(text),now,false);
        if(now-lastWrite<450&&!text.contains("100%"))return;
        lastWrite=now;
        String eta="";
        if(overall!=null){
            int pct=overall.update(text,now);
            // One-time downloads and first openings have no fair time estimate: say what happens, no "faltan 29 min".
            eta=text.contains("primera vez")?"":JobProgress.eta(overall.minutesLeft(now),overall.elapsedMinutes(now));
            try{job.data.put("overall",overall.fraction());job.data.put("eta",eta);job.data.put("overallPercent",pct);}catch(Exception ignored){}
        }
        String stage=stage(text);
        recordTiming(null,now,true);
        try{job.update("running",text);}catch(Exception e){throw new IllegalStateException("No se pudo guardar el avance.",e);}
        if(!stage.equals(lastStage)||!eta.equals(lastEta)){lastStage=stage;lastEta=eta;getSystemService(NotificationManager.class).notify(NOTIFICATION,notification(text,true));}
    }
    /** The alarm that starts it again, and until when there is no free Gemini. */
    private String waitUntil(WakeUp.Tomorrow e){
        if(!pause&&!timeout)try{job.data.put("wakeAt",e.at);WakeUp.schedule(this,e.at);}catch(Exception x){Diag.log("No se pudo programar la alarma",x);}
        if(String.valueOf(e.getMessage()).startsWith(Situation.SPENT+"Gemini"))WakeUp.spent(this,e.at);
        return e.getMessage();
    }
    private volatile Thread workThread;
    private JobTiming timing;
    private synchronized void beginTiming(){
        Map<String,Long> previous=new LinkedHashMap<>();
        JSONObject saved=job.data.optJSONObject("timesMs");
        if(saved!=null)for(Iterator<String> i=saved.keys();i.hasNext();){String k=i.next();previous.put(k,saved.optLong(k));}
        timing=new JobTiming(previous,SystemClock.elapsedRealtime());
    }
    private synchronized void recordTiming(String stage,long now,boolean persist){
        if(timing==null)return;
        try{
            timing.move(stage,now);
            if(persist)job.data.put("timesMs",new JSONObject(timing.snapshot()));
        }catch(Exception ignored){}
    }
    private void timingStage(String stage){recordTiming(stage,SystemClock.elapsedRealtime(),true);}
    private synchronized String finishTiming(){
        if(timing==null)return "";
        recordTiming(null,SystemClock.elapsedRealtime(),true);
        String summary=JobTiming.summary(timing.snapshot());
        timing=null;
        return summary;
    }
    private void execute(){
        runStartedAt=System.currentTimeMillis();
        // A pause from the last job may have left the thread flagged; this one starts clean.
        Thread.interrupted();workThread=Thread.currentThread();beginTiming();
        String state="done",message="Procesamiento terminado.";
        try{
            JSONObject d=job.data;
            String kind=d.optString("kind","clips");
            GeminiWriter.CLASS.set(kind.equals("word")||kind.equals("batch")||kind.equals("finish")); // only a class may use his credit
            // "Rehacer clip": the subtitles of each clip transcribed again and timed to the voice, in the background
            // (several can wait in line; the app stays free to use).
            if(kind.equals("redo")){
                org.json.JSONArray names=d.optJSONArray("redo");
                DraftStore drafts=new DraftStore(this);
                String dictionary=getSharedPreferences("MainActivity",MODE_PRIVATE).getString("dictionary","");
                ClassLanguage.current(this); // the class language decides the spelling rules (capitals in fonética)
                int n=names==null?0:names.length();
                for(int i=0;i<n;i++){
                    check();
                    String name=names.getString(i);
                    if(d.optJSONObject("redone")!=null&&d.getJSONObject("redone").has(name))continue;
                    Bundle clip=drafts.load(name);
                    if(clip==null)continue;
                    Bundle play=CloudMedia.forPlayback(this,name,clip);
                    Uri source=Uri.parse(play.getString("source",""));
                    double a=Double.parseDouble(play.getString("start","0")),b=Double.parseDouble(play.getString("end","0"));
                    WhisperEngine.Model m=WhisperEngine.Model.values()[Math.max(0,Math.min(WhisperEngine.Model.values().length-1,clip.getInt("model",WhisperEngine.Model.BASE.ordinal())))];
                    final String prefix=n>1?"Clip "+(i+1)+" de "+n+" · ":"";
                    final int at=i,of=n;
                    // One number for the whole job: reading the audio is the first fifth, writing the words the rest.
                    java.util.function.Consumer<String> say=t->{
                        java.util.regex.Matcher pm=java.util.regex.Pattern.compile("(\\d{1,3})\\s*%").matcher(t);int p=-1;while(pm.find())p=Integer.parseInt(pm.group(1));
                        boolean writing=t.toLowerCase(java.util.Locale.ROOT).contains("whisper")||t.toLowerCase(java.util.Locale.ROOT).contains("transcrib");
                        double phase=p<0?(writing?20:0):writing?20+.8*Math.min(100,p):.2*Math.min(100,p);
                        try{d.put("overallPercent",(int)Math.min(99,Math.round((at+phase/100)*100/of)));d.put("eta","");}catch(Exception ignored){}
                        status(prefix+(writing?"Escribiendo los subtítulos":"Leyendo el audio")+(p>=0?" ("+p+"%)":"")+"…");};
                    say.accept("Leyendo el audio");
                    String raw=WhisperEngine.transcribe(this,source,a,b,m,say::accept);
                    String text=Captions.serialize(Captions.readable(Captions.parse(CaptionDictionary.apply(raw,dictionary,b-a),b-a)));
                    if(text.isEmpty())continue;
                    Bundle fresh=drafts.load(name);
                    if(fresh==null)continue;
                    fresh.putString("caption",text);
                    drafts.save(name,fresh);
                    if(d.optJSONObject("redone")==null)d.put("redone",new JSONObject());
                    d.getJSONObject("redone").put(name,text);
                    job.save();
                }
                message=n==1?"Tu clip ya tiene los subtítulos nuevos.":n+" clips ya tienen los subtítulos nuevos.";
                kind="__done";
            }
            // A Word given with sections that Gemini had no room to polish: only those are done now.
            if(kind.equals("finish")){
                java.util.List<EditorialProject> found=EditorialProject.byFolder(this,d.optString("editorialFolder"));
                if(found.isEmpty()||found.get(0).later()==0)state="discarded"; // deleted or written again meanwhile
                else{overall=new JobProgress(false,true,false,false,false);overall.wordPart();message=found.get(0).finish(this::status);for(EditorialProject now:EditorialProject.byFolder(this,d.optString("editorialFolder")))ProcessingJob.finishLater(this,now);}
                kind="__done";
            }
            // A Hebrew book translated page by page (Traducir un libro); each page is saved as soon as it is ready.
            if(kind.equals("translate")){
                BookTranslation book=BookTranslation.open(new java.io.File(d.getString("book")));
                String dictionary=getSharedPreferences("MainActivity",MODE_PRIVATE).getString("dictionary","");
                book.run(this,dictionary,this::status);
                message=book.trialReady()?"Ya están las tres versiones de la página "+book.trialPage()+". Abre el libro y elige la que suena a ti.":book.done()>=book.pages()?"El libro está completo: "+book.pages()+" páginas. Ya lo puedes leer.":"Van "+book.done()+" de "+book.pages()+" páginas. Ya las puedes leer.";
                kind="__done";
            }
            if(kind.equals("word")&&GeminiWriter.key(this).isEmpty())throw new IOException(Situation.NO_KEY);
            // Spotify / Apple Podcasts: find the episode's original audio and keep it as a local file.
            String podcast=d.optString("podcast");
            if(!podcast.isEmpty()&&!new java.io.File(PodcastSource.folderFor(this,podcast),"episode.audio").isFile()){
                status("Buscando el episodio en "+PodcastSource.service(podcast)+"…");
                PodcastSource.Episode ep=PodcastSource.resolve(podcast);
                status("Descargando audio (0%)");
                PodcastSource.download(ep,PodcastSource.folderFor(this,podcast),this::status);
                check();
            }
            String local=d.optString("local");
            Uri uri=local.isEmpty()?null:Uri.parse(local);
            String url=d.optString("url"),rules=d.optString("dictionary");
            boolean online=uri==null;
            WhisperEngine.Model model=WhisperEngine.Model.valueOf(d.optString("model","BASE"));
            if(kind.equals("__done"))return;
            boolean batch=kind.equals("batch");
            // A "batch" is the plan chosen in Nuevo proyecto: any mix of clips, MP4, Word and folleto.
            boolean wantClips=!batch||d.optBoolean("wantClips",true),wantMp4=!batch||d.optBoolean("wantMp4",true),wantWord=!batch||d.optBoolean("wantWord",true);
            boolean wantBrief=d.optBoolean("brief");
            boolean wordStage=kind.equals("word")||(batch&&(wantWord||wantBrief));
            boolean doClips=(kind.equals("clips")||(batch&&wantClips))&&!d.optBoolean("clipsDone"),doWord=wordStage&&!d.optBoolean("wordDone");
            overall=new JobProgress(kind.equals("clips")||(batch&&wantClips),wordStage,wantBrief,(batch&&wantMp4&&wantClips)||kind.equals("export"),online);
            overall.restore(d.optDouble("overall",0));
            if(!doClips)overall.wordPart();
            if(doClips){
                timingStage("Selección de clips");
                // First rule for clips: a picture of the class is readied so you can tap the person who speaks.
                final Uri pu=uri;final String pUrl=url;final String pJob=job.id;
                new Thread(()->PersonPicker.prepare(getApplicationContext(),pJob,pu,pUrl),"person-frame").start();
                Bundle defaults=new Bundle();
                defaults.putInt("style",3);defaults.putInt("font",3);defaults.putInt("model",model.ordinal());
                final JSONObject live=d;final ProcessingJob liveJob=job;
                AutoClipEngine.partial=names->{try{live.put("clips",new JSONArray(names));liveJob.save();}catch(Exception ignored){}};
                AutoClipEngine.Result r;
                try{r=AutoClipEngine.generate(this,uri,url,d.optInt("count",4),d.optInt("limit",60),
                    d.optString("focus"),model,rules,defaults,new DraftStore(this),this::status,job.id);}
                finally{AutoClipEngine.partial=null;}
                check();d.put("clips",new JSONArray(r.names));d.put("clipsSummary",r.summary());
                if(r.names.isEmpty())throw new IOException(r.summary());
                d.put("clipsDone",true);job.save();message=r.summary();
            }
            if(doWord){
                overall.wordPart();
                String method=d.optString("method","whisper");
                if(method.equals("auto")||batch)method="whisper";
                if(method.equals("captions")&&!online)method="whisper";
                WhisperEngine.Model speech=model;
                EditorialProject project=new EditorialProject(this,online?url:local,online,method,speech,rules);
                project.state.put("title",d.optString("title","Conferencia"));
                project.state.put("author",d.optString("author",""));
                project.state.put("date",d.optString("date"));
                if(!d.optString("design").isEmpty())project.state.put("design",d.optString("design"));project.save();d.put("writingFolder",project.folder.getName());
                timingStage("Transcripción");
                project.hear(this::status,d.optBoolean("redact",true));
                check();
                if(d.optBoolean("redact",true)){
                    timingStage("Redacción");
                    if(!batch)project.draft(wantBrief,this::status);
                    else{if(wantWord)project.draft(false,this::status);if(wantBrief){timingStage("Folleto");project.draft(true,this::status);}}
                }
                d.put("editorialFolder",project.folder.getName());
                String hour="";
                if(project.later()>0){ProcessingJob.finishLater(this,project);hour=WakeUp.hour(project.later());}
                String made=JobLabels.onlyBrief(d)?"brief":"full";d.put("ready",Situation.ready(project.toReview(made),project.unchecked(made),project.laterSections(),hour));
                d.put("wordDone",true);job.save();
            }
            if(batch||kind.equals("export")){
                timingStage("Exportación");
                java.util.List<String> formats=new java.util.ArrayList<>();
                if(batch&&wantWord)formats.add("full");
                if(batch&&wantBrief)formats.add("brief");
                org.json.JSONObject published=d.optJSONObject("published");
                if(published==null){published=new org.json.JSONObject();d.put("published",published);}
                if(batch&&!formats.isEmpty()){
                    EditorialProject project=null;
                    for(EditorialProject p:EditorialProject.library(this))if(p.folder.getName().equals(d.optString("editorialFolder"))){project=p;break;}
                    if(project==null)throw new IOException("No se encontró el proyecto Word.");
                    for(String format:formats){
                        check();
                        if(!published.has(format)){
                            status("Guardando "+(format.equals("brief")?"folleto":"documento Word")+"…");
                            Uri file=BatchPublisher.word(this,project,job.id,format);
                            published.put(format,file.toString());job.save();
                        }
                    }
                }
                List<String> names=batch&&!(wantMp4&&wantClips)?new java.util.ArrayList<>():job.clips();
                DraftStore drafts=new DraftStore(this);
                for(int i=0;i<names.size();i++){
                    check();String name=names.get(i);
                    Bundle clip=drafts.load(name);
                    if(clip==null)throw new IOException("Proyecto perdido: "+name);
                    if(!published.has(name)){
                        final String prefix="Exportando clip "+(i+1)+"/"+names.size()+" · ";
                        status(prefix+"Preparando MP4");
                        Uri file=BatchPublisher.video(this,CloudMedia.forPlayback(this,name,clip),job.id,i,t->status(prefix+t),this::check);
                        published.put(name,file.toString());job.save();
                    }
                    clip.putString("exportUri",published.getString(name));drafts.save(name,clip);
                }
                if(batch){
                    StringBuilder m=new StringBuilder();
                    if(!names.isEmpty())m.append(names.size()).append(" MP4 guardados en Galería/Derashtudio");
                    else if(wantClips)m.append("Clips listos para revisar");
                    if(!formats.isEmpty())m.append(m.length()>0?" · ":"").append(formats.size()==2?"Word y folleto":formats.contains("brief")?"Folleto":"Word").append(" en Descargas/Derashtudio");
                    message=m+". "+d.optString("clipsSummary")+(wordStage&&!d.optString("ready").isEmpty()?" "+d.optString("ready"):"");
                }
                else message=names.size()+" MP4 guardados en Galería/Derashtudio.";
            }
            else if(kind.equals("word"))message=d.optString("ready");
        }catch(CancellationException e){state="paused";message="En pausa";}
        // It can't go on now (today's free use, Google's servers, the internet): the job stops (no battery, no 6-hour
        // Android limit) and an alarm starts it again on its own. Reanudar before that works too.
        catch(WakeUp.Tomorrow e){state="paused";message=waitUntil(e);}
        catch(Exception|LinkageError e){
            String kind=job.data.optString("kind"),where=e instanceof Exception?JobLabels.label(job.data):"";
            // Without internet nothing that needs it can work: it is not an error, it waits.
            WakeUp.Tomorrow wait=null;
            if(!pause&&!timeout&&!kind.equals("redo")&&!kind.equals("export")&&!GeminiWriter.online(this)&&!Situation.onlyHim(e.getMessage()))
                try{WakeUp.offline(this,"");}catch(WakeUp.Tomorrow w){wait=w;}
            if(wait!=null){state="paused";message=waitUntil(wait);}
            else{
                if(!pause&&!timeout)Diag.log("Falló la tarea "+kind+" ("+where+")",e);
                state=pause||timeout?"paused":"error";message=state.equals("paused")?"En pausa":"Error: "+e.getMessage();
            }
        }
        finally{
            if(cancelAfterStop&&state.equals("paused")){state="discarded";message="Tarea cancelada. Lo ya guardado en el proyecto se conserva.";ProcessingJob.forgetRedo(job.data);}
            if(timeout){state="paused";message="Android limitó el tiempo";}
            final String elapsed=finishTiming();
            try{job.update(state,message);}catch(Exception ignored){}
            final String result=message,finalState=state;
            releaseWake();
            main.post(()->{
                // An error at night (no internet for a while, Gemini busy...) is retried on its own a few times,
                // a minute apart, so the job is not left stopped until morning. Everything done so far is kept.
                // Only failures in a row count: if this try ran over 5 minutes (it was advancing), the count starts again.
                if(finalState.equals("error")&&System.currentTimeMillis()-runStartedAt>5*60_000L)retries=0;
                if(finalState.equals("error")&&!pause&&!timeout&&retries<3&&!Situation.onlyHim(result)){
                    retries++;
                    try{job.update("running","Algo falló. Lo intento otra vez en un minuto ("+retries+" de 3): no toques nada");}catch(Exception ignored){}
                    NotificationManager nm=getSystemService(NotificationManager.class);
                    nm.notify(NOTIFICATION,notification("Algo falló. Lo intento otra vez en un minuto",true));
                    retryRun=()->{
                        retryRun=null;
                        // Paused or cancelled while waiting to retry: it ends here (before, "Cancelando…" never ended).
                        if(pause||timeout){
                            boolean cancel=cancelAfterStop;
                            running=false; // discard refuses while running
                            try{if(cancel)ProcessingJob.discard(this);else job.update("paused",timeout?"Android limitó el tiempo":"En pausa");}catch(Exception ignored){}
                            stopping=false;cancelAfterStop=false;running=false;
                            stopForeground(STOP_FOREGROUND_REMOVE);
                            try{getSystemService(NotificationManager.class).cancel(NOTIFICATION);}catch(Exception ignored){}
                            MainActivity.bellChanged();
                            if(cancel)try{if(ProcessingJob.queue(this).length()>0){pause=false;start(this);return;}}catch(Exception ignored){}
                            stopSelf();return;
                        }
                        try{PowerManager pm=getSystemService(PowerManager.class);wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Derashtudio:processing");
                            wake.setReferenceCounted(false);wake.acquire(6*60*60*1000L);}catch(Exception ignored){}
                        worker.execute(this::execute);
                    };
                    main.postDelayed(retryRun,60_000);
                    return;
                }
                retries=0;
                boolean cancelled=finalState.equals("discarded");
                // The bell gets it here, where the job ends (the screen may be closed, or the next job may start
                // right away and the screen would only ever see that one).
                try{
                    if((finalState.equals("done")||finalState.equals("error"))&&!elapsed.isEmpty())
                        Notices.rememberTiming(this,job.id,JobLabels.label(job.data),elapsed);
                    if(finalState.equals("done")&&!job.data.optString("kind").equals("redo"))
                        Notices.add(this,"done-"+job.id,JobLabels.label(job.data),result,false,job.data);
                    else if(finalState.equals("error"))
                        Notices.add(this,"err-"+job.id,JobLabels.label(job.data),JobLabels.now(job.data,false).line(),true,job.data);
                    else if(finalState.equals("done")&&job.data.optString("kind").equals("redo"))
                        Notices.add(this,"done-"+job.id,JobLabels.label(job.data),"Subtítulos rehechos.",false,job.data);
                }catch(Exception ignored){}
                MainActivity.bellChanged();
                stopping=false;cancelAfterStop=false;
                // Done (or cancelled): the next job in line starts right away, in the same session.
                if((finalState.equals("done")&&!pause&&!timeout)||cancelled){
                    pause=false;
                    try{ProcessingJob next=ProcessingJob.promote(this);
                        if(next!=null){
                            job=next;overall=null;lastStage="";lastEta="";
                            NotificationManager nm=getSystemService(NotificationManager.class);
                            if(!cancelled)nm.notify(DONE_NOTIFICATION,notification(JobLabels.done(job.data),result,false));
                            nm.notify(NOTIFICATION,notification("Empezando la siguiente tarea de la fila…",true));
                            try{PowerManager pm=getSystemService(PowerManager.class);wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Derashtudio:processing");
                                wake.setReferenceCounted(false);wake.acquire(6*60*60*1000L);}catch(Exception ignored){}
                            job.update("running","Empezando la siguiente tarea de la fila…");
                            worker.execute(this::execute);
                            return;
                        }
                    }catch(Exception ignored){}
                }
                running=false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                NotificationManager nm=getSystemService(NotificationManager.class);
                nm.cancel(NOTIFICATION);
                // A pause you asked for needs no notification; only results and real stops do.
                boolean waits=finalState.equals("paused")&&job.data.optLong("wakeAt")>0;
                if((waits||timeout||!finalState.equals("paused"))&&!cancelled){
                    if(finalState.equals("done"))nm.notify(DONE_NOTIFICATION,notification(JobLabels.done(job.data),result,false));
                    else{Situation at=JobLabels.now(job.data,false);nm.notify(DONE_NOTIFICATION,notification(at.title,at.text,false));}
                }
                stopSelf();
            });
        }
    }
    private int retries;
    /** When the current try began: a try that worked for a while before failing does not use up the 3 retries. */
    private volatile long runStartedAt;
    private synchronized void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();wake=null;}
    @Override public void onTimeout(int startId,int fgsType){
        timeout=true;pause=true;
        try{if(job!=null)job.update("paused","Android limitó el tiempo");}catch(Exception ignored){}
        releaseWake();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){pause=true;YouTubeEngine.stopDownloads();releaseWake();worker.shutdownNow();super.onDestroy();}
}
