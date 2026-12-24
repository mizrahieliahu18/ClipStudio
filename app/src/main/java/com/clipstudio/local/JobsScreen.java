package com.clipstudio.local;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Background jobs as the screen shows them: the mini bar, the line, results, errors, the bell. */
final class JobsScreen {
    final MainActivity act;
    JobsScreen(MainActivity act) { this.act = act; }
    void refreshJob(){
        if(act.isDestroyed()||act.jobStatus==null)return;
        ProcessingJob j=ProcessingJob.read(act);
        String state=j==null?"":j.data.optString("state"),message=j==null?"":j.data.optString("message");
        Situation at=j==null?null:JobLabels.now(j.data,ProcessingService.running);
        // While it runs, the top bar shows it (tap to pause). The row only appears when it needs a decision.
        paintReady(j);
        boolean needsAction=j!=null&&!ProcessingService.running&&j.pending();
        act.jobRow.setVisibility(needsAction?android.view.View.VISIBLE:android.view.View.GONE);
        String jobName=j==null?"":JobLabels.label(j.data);
        if(needsAction)StudioUi.rowDetail(act.jobRow,jobName);
        ((TextView)((LinearLayout)act.jobRow.getChildAt(0)).getChildAt(0)).setText(at==null?"":at.title);
        int partial=j==null?0:j.clips().size();
        boolean showReady=j!=null&&ProcessingService.running&&partial>0;
        act.readyRow.setVisibility(showReady&&act.activePage==act.homePage?android.view.View.VISIBLE:android.view.View.GONE);
        act.refreshPending();
        if(showReady){
            ((TextView)((LinearLayout)act.readyRow.getChildAt(0)).getChildAt(0)).setText(partial+(partial==1?" clip listo":" clips listos"));
            StudioUi.rowDetail(act.readyRow,"Puedes verlos mientras se preparan los demás");
            if(partial!=act.shownPartial&&act.activePage==act.resultsPage&&!act.working){act.shownPartial=partial;act.resultCards.removeAllViews();act.showResults(j.clips(),"Se siguen preparando los demás. Ya puedes elegir el estilo.");}
        }
        if(j==null)return;
        act.jobStatus.setText(message);
        if(act.resumeWanted&&!ProcessingService.running&&j.pending()){act.resumeWanted=false;try{act.startProcessing();}catch(Exception e){act.note(e.getMessage());}return;}
        if(ProcessingService.running&&!act.working&&ProcessingService.stopping){
            if(act.resumeWanted)act.progressPanel.show("Reanudando…");
            else{act.progressPanel.paused(ProcessingService.cancelAfterStop?"Cancelando…":"En pausa · toca para reanudar",Math.max(0,j.data.optInt("overallPercent",0)));
            act.progressPanel.cancelVisible(!ProcessingService.cancelAfterStop);}}
        else if(ProcessingService.running&&!act.working){act.progressPanel.busy(true);act.progressPanel.cancelVisible(true);act.askPerson(j);
            // One number for the whole project (never goes back) + time left; the stage text loses its own percent.
            if(j.data.has("overallPercent")){int pct=j.data.optInt("overallPercent");
                String stage=message.replaceAll("\\s*\\(\\d{1,3}%[^)]*\\)","").replaceAll("\\s*\\d{1,3}\\s*%","").trim();
                // Which job it is, first: with several in line, "Clip" or "Word" alone said nothing.
                String eta=j.data.optString("eta","calculando tiempo");
                act.progressPanel.show((jobName.isEmpty()?"":jobName+" · ")+pct+"%"+(eta.isEmpty()?"":" · "+eta)+queueNote()+"\n"+stage,pct);}
            else act.progressPanel.show(message);}
        else if(!act.working&&j.pending()){
            // Any unfinished job shows here with its way back, also one cut off when Android closed the app
            // (it stays marked "running" though nothing is running).
            // A job stopped by an error also stays on screen with its way back (it used to vanish after an update).
            int pct=j.data.optInt("overallPercent",-1);
            act.progressPanel.cancelVisible(true);
            String stop=at.title+(pct>=0?" · "+pct+"%":"")+(at.what==Situation.Do.NOTHING?" · sigue sola a las "+WakeUp.hour(j.data.optLong("wakeAt")):at.what==Situation.Do.KEY?" · toca para poner la clave":" · toca para reanudar")+queueNote();
            if(at.what==Situation.Do.NOTHING)act.progressPanel.waiting(stop,Math.max(0,pct));else act.progressPanel.paused(stop,Math.max(0,pct));}
        else if(!act.working){act.progressPanel.busy(false);act.progressPanel.clearStopped();act.progressPanel.cancelVisible(false);}
        if(state.equals("error")&&!act.working&&!("err"+j.id+j.data.optString("message")).equals(act.lastErrorShown)){
            act.lastErrorShown="err"+j.id+j.data.optString("message");
            Notices.add(act,"err-"+j.id,JobLabels.label(j.data),at.line(),true,j.data);paintBell();
            Popup.show(act,false,at.title,at.text,at.button(),()->solve(at),"Después",null);
        }
        // A finished job is shown once, not every time the app opens.
        if(act.lastJobResult==null)act.lastJobResult=act.getSharedPreferences("home",act.MODE_PRIVATE).getString("lastShownJob","");
        if(state.equals("done")&&!j.id.equals(act.lastJobResult)){
            act.lastJobResult=j.id;act.getSharedPreferences("home",act.MODE_PRIVATE).edit().putString("lastShownJob",j.id).apply();act.quietSync(true);
            if(j.data.optString("kind").equals("redo")){
                // Redone clip open on screen: its new subtitles appear right away.
                org.json.JSONObject redone=j.data.optJSONObject("redone");
                if(redone!=null&&act.openProjectName!=null&&redone.has(act.openProjectName)&&act.activePage==act.editPage&&!act.working){
                    act.caption.setText(redone.optString(act.openProjectName));act.refreshCaptions();act.autosave();}
                act.note(act.cleanSummary(message));
                return;
            }
            if(!j.clips().isEmpty()&&!act.working&&act.activePage==act.homePage)act.showResults(j.clips(),message);
            else if(!act.working){
                Popup.show(act,true,JobLabels.done(j.data),said(j),"Abrir",()->openJob(j.data),"Después",null);}
        }
    }
    /** What a finished job made, and what is left for him to look at. */
    private String said(ProcessingJob j){String c=act.cleanSummary(j.data.optString("message")),r=j.data.optString("ready");return r.isEmpty()||c.contains(r)?c:c+"\n"+r;}
    void sharePublished(ProcessingJob job){
        org.json.JSONObject items=job.data.optJSONObject("published");
        if(items==null||items.length()==0){act.note("Aún no hay archivos exportados.");return;}
        List<String> keys=new ArrayList<>();java.util.Iterator<String> iterator=items.keys();while(iterator.hasNext())keys.add(iterator.next());
        String[] labels=new String[keys.size()];
        for(int i=0;i<labels.length;i++){String k=keys.get(i);labels[i]=k.equals("full")?"Documento Word":k.equals("brief")?"Folleto Word":"Video "+(job.clips().indexOf(k)+1);}
        new Sheet(act).setTitle("Compartir archivo").setItems(labels,(d,index)->{
            String k=keys.get(index);Uri uri=Uri.parse(items.optString(k));
            if(k.startsWith("clip_")){ShareTargets.video(act,uri);return;}
            Intent send=new Intent(Intent.ACTION_SEND);send.setType(k.startsWith("clip_")?"video/mp4":"application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            send.putExtra(Intent.EXTRA_STREAM,uri);send.setClipData(android.content.ClipData.newRawUri("Derashtudio",uri));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);act.startActivity(Intent.createChooser(send,"Compartir"));
        }).setNegativeButton("Cerrar",null).show();
    }
    void jobMenu(){
        ProcessingJob j=ProcessingJob.read(act);
        if(j==null){act.note("No hay una tarea pendiente.");return;}
        if(ProcessingService.running||j.pending()||ProcessingJob.queue(act).length()>0){taskPanel();return;}
        String message=j.data.optString("message");
        org.json.JSONArray line=ProcessingJob.queue(act);
        Sheet d=new Sheet(act).setTitle("Procesamiento").setMessage(message+(line.length()>0?"\n\nEn la fila: "+act.queueTitles(line):"")).setNeutralButton("Cerrar",null);
        if(ProcessingService.running)d.setPositiveButton("Pausar",(x,w)->{ProcessingService.pause(act);act.progressPanel.paused("En pausa · toca para reanudar",act.progressPanel.bar.getProgress());act.progressPanel.cancelVisible(true);});
        else if(j.pending())d.setPositiveButton("Reanudar",(x,w)->{try{act.startProcessing();}catch(Exception e){act.note(e.getMessage());}})
                .setNegativeButton("Descartar",(x,w)->{try{ProcessingService.cancel(act);act.progressPanel.clearStopped();refreshJob();}catch(Exception e){act.note(e.getMessage());}});
        if(line.length()>0&&!j.pending()&&!ProcessingService.running)d.setPositiveButton("Empezar la fila",(x,w)->act.startProcessing());
        if(line.length()>0)d.setNeutralButton("Ver la fila",(x,w)->showQueue());
        else if(!j.clips().isEmpty())d.setPositiveButton("Ver clips",(x,w)->act.showResults(j.clips(),message));
        if(!ProcessingService.running&&!j.data.optString("editorialFolder").isEmpty()&&!j.pending())d.setNegativeButton("Abrir Word",(x,w)->{Intent i=new Intent(act,EditorialActivity.class);i.putExtra("completedFolder",j.data.optString("editorialFolder"));
                if(!j.data.optBoolean("wantWord",true)&&j.data.optBoolean("brief"))i.putExtra("completedOutput","brief");act.startActivity(i);});
        if(!ProcessingService.running&&j.data.optJSONObject("published")!=null&&!j.pending())d.setNeutralButton("Compartir archivos",(x,w)->sharePublished(j));
        d.show();
    }
    /** The button of a stopped job: puts the key first when that is what is missing. */
    void solve(Situation at){
        if(at.what==Situation.Do.KEY){SettingsSheets.gemini(act,()->{act.paintGemini();if(!GeminiWriter.key(act).isEmpty())try{act.startProcessing();}catch(Exception e){act.note(e.getMessage());}},act::note);return;}
        if(at.what==Situation.Do.RESUME)try{act.startProcessing();}catch(Exception e){act.note(e.getMessage());}
    }
    void confirmCancel(){
        new Sheet(act).setTitle("¿Cancelar esta tarea?").setMessage("Se detiene y se quita. Lo que ya quedó guardado en el proyecto se conserva."+(ProcessingJob.queue(act).length()>0?" Luego empieza la siguiente de la fila.":""))
            .setNegativeButton("Seguir",null).setPositiveButton("Cancelar tarea",(d,w)->{
                try{ProcessingService.cancel(act);}catch(Exception e){act.note(e.getMessage());}
                if(ProcessingService.running)act.progressPanel.paused("Cancelando…",act.progressPanel.bar.getProgress());else act.progressPanel.clearStopped();
                act.progressPanel.cancelVisible(false);refreshJob();}).show();
    }
    String queueNote(){int n=ProcessingJob.queue(act).length();return n==0?"":" · "+n+" en la fila";}
    void taskPanel(){
        TaskPanel.show(act,new TaskPanel.Host(){
            public void pause(){ProcessingService.pause(act);act.progressPanel.paused("En pausa · toca para reanudar",act.progressPanel.bar.getProgress());act.progressPanel.cancelVisible(true);}
            public void start(){ProcessingJob p=ProcessingJob.read(act);Situation at=p==null||!p.pending()?null:JobLabels.now(p.data,false);if(at!=null&&at.what==Situation.Do.KEY)solve(at);else act.startProcessing();}
            public void cancel(){confirmCancel();}
            public void refresh(){refreshJob();}
            public void again(){act.handler.postDelayed(act::taskPanel,220);}
            public void note(String m){act.note(m);}});
    }
    /** The jobs waiting their turn; tap one to take it out of the line. */
    void showQueue(){
        org.json.JSONArray q=ProcessingJob.queue(act);
        if(q.length()==0){act.note("No hay nada en la fila.");return;}
        CharSequence[] items=new CharSequence[q.length()];
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);
            items[i]=(i+1)+". "+(o==null?"Tarea":JobLabels.label(o));}
        new Sheet(act).setTitle("En la fila").setMessage("Se hacen en este orden, una tras otra. Toca una para quitarla.").setItems(items,(x,w)->
            new Sheet(act).setTitle("¿Quitar de la fila?").setMessage(items[w].toString()).setNegativeButton("Cancelar",null)
                .setPositiveButton("Quitar",(y,z)->{try{ProcessingJob.unqueue(act,w);refreshJob();}catch(Exception e){act.note(e.getMessage());}}).show())
            .setNegativeButton("Cerrar",null).show();
    }
    /** A finished job goes to the bell (once): what it was, in bold, and what happened under it. */
    void paintReady(ProcessingJob j){
        if(act.readyCard!=null)act.readyCard.setVisibility(android.view.View.GONE);
        if(j==null||!"done".equals(j.data.optString("state")))return;
        // It finished after all: its old error notice no longer applies.
        for(int k=0;k<Notices.all(act).length();k++)if(("err-"+j.id).equals(Notices.all(act).optJSONObject(k).optString("id"))){Notices.remove(act,"err-"+j.id);break;}
        if(!j.data.optString("kind").equals("redo")){
            String text=said(j);
            Notices.add(act,"done-"+j.id,JobLabels.label(j.data),text.isEmpty()?"Listo":text,false,j.data);
        }
        paintBell();
    }
    void paintBell(){
        if(act.bellBadge==null)return;int n=Notices.count(act);
        act.bellBadge.setVisibility(n>0?android.view.View.VISIBLE:android.view.View.GONE);act.bellBadge.setText(n>9?"9+":String.valueOf(n));
    }
    void showNotices(){
        Notices.markRead(act);paintBell();
        NoticeSheet.show(act,act::paintBell,act::openJob,()->{ProcessingJob pj=ProcessingJob.read(act);if(pj!=null&&pj.pending())jobMenu();});
    }
    /** Where a finished job's notice leads: its Word or folleto, or its project. */
    void openJob(org.json.JSONObject d){
        String kind=d.optString("kind");
        if(kind.equals("translate")){try{BookReader.open(act,BookTranslation.open(new java.io.File(d.getString("book"))));}catch(Exception e){BooksScreen.open(act);}return;}
        if((kind.equals("word")||kind.equals("finish")||(kind.equals("batch")&&!d.optBoolean("wantClips",true)))&&!d.optString("editorialFolder").isEmpty()){
            Intent i=new Intent(act,EditorialActivity.class);i.putExtra("completedFolder",d.optString("editorialFolder"));
            if(d.optBoolean("brief")&&(!d.optBoolean("wantWord",true)||!d.has("wantWord")&&kind.equals("word")))i.putExtra("completedOutput","brief");
            act.startActivity(i);return;}
        String src=d.optString("url").isEmpty()?d.optString("local"):d.optString("url");
        for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts))if(f.key().equals(ProjectFolders.key(src))){act.showFolder(f);return;}
        act.showFolders();
    }
}
