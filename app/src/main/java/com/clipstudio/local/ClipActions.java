package com.clipstudio.local;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Actions on the clip and project: redo, delete, archive, rename, make more clips, results. */
final class ClipActions {
    final MainActivity act;
    ClipActions(MainActivity act) { this.act = act; }
    /**
     * Same moment of the class, made again: you tap the person to frame, then the subtitles are transcribed and
     * timed to the voice once more. Style, colors, title and speed stay.
     */
    void redoClip(){redoClip(true);}
    void redoClip(boolean ask){
        if(act.working||act.redoStarting||act.pickerOpen)return;
        if(act.source==null||(!act.ready&&!act.redoAnyway)){act.redoAfterOpen=true;return;}
        act.redoAnyway=false;
        Runnable go=()->{
                if(act.redoStarting)return;act.redoStarting=true;
                act.progressPanel.show("Abriendo el video…");
                final Uri uri=act.source;final double t=(act.seconds(act.start)+act.seconds(act.end))/2;
                act.frameWorker.execute(()->{
                    android.graphics.Bitmap frame=null;
                    try(android.media.MediaMetadataRetriever m=new android.media.MediaMetadataRetriever()){
                        m.setDataSource(act,uri);frame=m.getScaledFrameAtTime(Math.round(t*1000000),android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,1280);
                    }catch(Exception ignored){}
                    final android.graphics.Bitmap f=frame;
                    act.runOnUiThread(()->{
                        act.redoStarting=false;act.progressPanel.show("");
                        if(uri.equals(act.source)&&!act.player.isPlaying())act.player.reload();
                        if(act.isDestroyed())return;
                        if(f==null||f.getWidth()<=f.getHeight()){redoInBackground();return;}
                        act.showPersonPicker(f,act.look.frameX>=0?act.look.frameX:.5f,"Toca a la persona que habla","El clip se centra en ella. Después se rehacen los subtítulos, en segundo plano.",
                            x->{act.look.frameX=x;act.look.frameY=act.lastPickedY;act.look.zoom=act.lastPickedZoom;act.applyFocus();act.faceTracking.setChecked(true);act.paintPersonRow();act.lookChanged();redoInBackground();},act::redoInBackground);
                    });
                });
            };
        if(!ask){go.run();return;}
        new Sheet(act).setTitle("Rehacer clip")
            .setMessage("Mismo momento de la clase. Primero eliges a la persona que habla; luego se vuelven a hacer los subtítulos, sincronizados con la voz. Tu estilo, colores, título y velocidad se quedan.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Empezar",(d,w)->go.run()).show();
    }
    /** The subtitles are redone by the background worker: you can leave, open another clip and redo it too (they wait in line). */
    void redoInBackground(){
        if(act.openProjectName==null)return;
        act.autosave();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            options.put("kind","redo");options.put("title","Rehacer clip"+(act.activeTitle==null||act.activeTitle.trim().isEmpty()?"":" · "+act.activeTitle.trim()));
            options.put("redo",new org.json.JSONArray().put(act.openProjectName));
            if(ProcessingJob.occupied(act)){int place=ProcessingJob.enqueue(act,options);act.note("Rehacer clip quedó en la fila (lugar "+place+"). Puedes seguir usando la app.");act.refreshJob();}
            else{ProcessingJob.create(act,options);act.startProcessing();act.note("Rehaciendo los subtítulos en segundo plano. Puedes rehacer otro clip.");}
            // Out of the clip editor, back to its project: the clip is being redone, nothing to adjust meanwhile.
            try{act.player.pause();}catch(Exception ignored){}
            if(act.libraryKind!=null||act.currentFolder!=null)act.backFromClip();
            else{ProjectFolders.Folder owner=act.currentFolder;
                if(owner==null)for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts))if(ProjectFolders.clips(act.drafts,f).contains(act.openProjectName)){owner=f;break;}
                if(owner!=null)act.showFolder(owner);else act.showFolders();}
            // The editor lets go of the clip, so a later autosave can't write the old subtitles over the redone ones.
            act.openProjectName=null;
        }catch(Exception e){act.note(e.getMessage());}
    }
    /** The clip on screen: deleted after asking, then back to its project. */
    void deleteOpenClip(){
        if(act.working||act.openProjectName==null)return;
        String clip=act.openProjectName;
        ProjectFolders.Folder owner=act.currentFolder;
        if(owner==null)for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts))if(ProjectFolders.clips(act.drafts,f).contains(clip)){owner=f;break;}
        final ProjectFolders.Folder f=owner;
        new Sheet(act).setTitle("¿Eliminar el clip?")
            .setMessage("Se borra este clip y sus subtítulos. Si ya lo exportaste, el MP4 de la galería se queda.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{try{act.player.stopPlayback();}catch(Exception ignored){}
                act.drafts.delete(clip);ProjectFolders.thumbFile(act,"clip-"+clip).delete();act.openProjectName=null;act.source=null;act.ready=false;
                act.note("Clip eliminado");if(f!=null)act.showFolder(f);else act.showFolders();}).show();
    }
    /** Exact start/end in seconds, for the rare case the waveform is not precise enough. */
    void exactTrim(){
        LinearLayout form=new LinearLayout(act);form.setOrientation(LinearLayout.VERTICAL);
        EditText a=act.dictionaryField(form,"Inicio (segundos)","0");a.setText(act.start.getText());
        a.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText b=act.dictionaryField(form,"Fin (segundos)","60");b.setText(act.end.getText());
        b.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        Sheet sheet=new Sheet(act);sheet.setTitle("Inicio y fin exactos");
        sheet.setMessage("En segundos del video original.").setView(form).setNegativeButton("Cancelar",null)
            .setPositiveManual("Aplicar",()->{
                try{double x=Double.parseDouble(a.getText().toString().trim()),y=Double.parseDouble(b.getText().toString().trim());
                    if(x<0||y<=x)throw new IllegalArgumentException();
                    act.start.setText(a.getText().toString().trim());act.end.setText(b.getText().toString().trim());act.autosave();sheet.dismiss();}
                catch(Exception e){b.setError("El fin debe ser mayor que el inicio");}
            });
        sheet.show();
    }
    /** Frees the space of a finished project; everything made stays, and the videos come back by themselves when opened. */
    void archiveProject(ProjectFolders.Folder f){
        if(act.working)return;
        act.progressPanel.show("Calculando espacio…");
        act.worker.execute(()->{
            long bytes=ProjectFolders.archivableBytes(act,act.drafts,f);
            act.runOnUiThread(()->{act.progressPanel.show("");if(act.isDestroyed())return;
                if(bytes<500_000){Popup.show(act,true,"Ya está archivado","Este proyecto casi no ocupa espacio.","Entendido",null,null,null);return;}
                Runnable ask=()->new Sheet(act).setTitle("¿Archivar «"+f.name+"»?")
                    .setMessage("Libera "+ProjectFolders.megabytes(bytes)+". Clips, subtítulos, Word y folleto se quedan; al abrir un clip, su video se vuelve a bajar solo.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Archivar",(d,w)->act.worker.execute(()->{
                        if(f.source!=null&&act.openProjectName!=null&&ProjectFolders.clips(act.drafts,f).contains(act.openProjectName))act.runOnUiThread(()->{try{act.player.stopPlayback();}catch(Exception ignored){}});
                        long freed=ProjectFolders.archive(act,act.drafts,f);
                        act.runOnUiThread(()->{act.note("Proyecto archivado · "+ProjectFolders.megabytes(freed)+" libres");if(act.currentFolder!=null)act.showFolder(f);else act.showFolders();});
                    })).show();
                // The first time, what it is for, in plain words.
                android.content.SharedPreferences hp=act.getSharedPreferences("home",act.MODE_PRIVATE);
                if(!hp.getBoolean("archiveExplained",false)){hp.edit().putBoolean("archiveExplained",true).apply();
                    Popup.show(act,true,"Archivar proyecto","Sirve para ahorrar espacio cuando ya terminaste: se borran los videos que la app bajó, y se queda todo lo que hiciste. Si después lo necesitas, ábrelo y se vuelve a preparar solo (necesita internet).","Seguir",ask,"Cancelar",null);}
                else ask.run();
            });
        });
    }
    /** From the project: choose what to delete — clips, Word, folleto, or the whole project. */
    void deleteFromProject(ProjectFolders.Folder f){
        java.util.List<String> labels=new java.util.ArrayList<>();java.util.List<Runnable> actions=new java.util.ArrayList<>();
        int clips=ProjectFolders.clips(act.drafts,f).size();
        if(clips>0){labels.add(clips==1?"Solo el clip":"Solo los "+clips+" clips");actions.add(()->confirmPart(f,"clips",clips==1?"el clip":"los "+clips+" clips"));}
        if(ProjectFolders.hasDocument(act,f,"full")){labels.add("Solo el Word");actions.add(()->confirmPart(f,"full","el Word"));}
        if(ProjectFolders.hasDocument(act,f,"brief")){labels.add("Solo el folleto");actions.add(()->confirmPart(f,"brief","el folleto"));}
        labels.add("Todo el proyecto");actions.add(()->confirmDeleteFolder(f));
        new Sheet(act).setTitle("Eliminar de «"+f.name+"»").setItems(labels.toArray(new CharSequence[0]),(d,w)->actions.get(w).run()).show();
    }
    void confirmPart(ProjectFolders.Folder f,String part,String what){
        new Sheet(act).setTitle("¿Eliminar "+what+"?")
            .setMessage(part.equals("clips")?"El Word, el folleto y la transcripción se quedan. Los MP4 de la galería también.":"Lo demás del proyecto se queda, y la clase transcrita también: lo puedes rehacer.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{
                try{if(part.equals("clips")){ProjectFolders.deleteClips(act,act.drafts,f);act.openProjectName=null;}else ProjectFolders.deleteDocument(act,f,part);
                    act.note(Character.toUpperCase(what.charAt(0))+what.substring(1)+(what.startsWith("los")?" eliminados":" eliminado"));
                    if(act.currentFolder!=null)act.showFolder(f);else act.showFolders();}
                catch(Exception e){act.note("No se pudo eliminar.");}
            }).show();
    }
    void confirmDeleteFolder(ProjectFolders.Folder f){
        int clips=ProjectFolders.clips(act.drafts,f).size();
        new Sheet(act).setTitle("¿Eliminar «"+f.name+"»?")
            .setMessage("Se borran "+(clips==1?"1 clip":clips+" clips")+", el Word, el folleto y la transcripción de este video. Los MP4 que ya exportaste a la galería se quedan.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{
                try{ProjectFolders.delete(act,act.drafts,f);if(act.openProjectName!=null&&ProjectFolders.clips(act.drafts,f).isEmpty())act.openProjectName=null;act.note("Proyecto eliminado");act.showFolders();}
                catch(Exception e){act.note("No se pudo eliminar el proyecto.");}
            }).show();
    }
    void confirmDeleteClip(String clip,ProjectFolders.Folder f){
        new Sheet(act).setTitle("¿Eliminar este clip?")
            .setMessage("Se borra el clip y sus subtítulos. Si ya lo exportaste, el MP4 de la galería se queda.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{act.drafts.delete(clip);ProjectFolders.thumbFile(act,"clip-"+clip).delete();
                if(clip.equals(act.openProjectName))act.openProjectName=null;act.note("Clip eliminado");act.showFolder(f);}).show();
    }
    void renameFolder(ProjectFolders.Folder f){
        EditText text=StudioUi.edit(act);text.setSingleLine(true);text.setText(f.name);StudioUi.field(text);
        new Sheet(act).setTitle("Nombre del proyecto").setView(text).setNegativeButton("Cancelar",null)
            .setPositiveButton("Guardar",(d,w)->{String v=text.getText().toString().trim();if(v.isEmpty())return;
                try{ProjectFolders.rename(act,f.id,v);f.name=v;if(act.currentFolder==null)act.showFolders();else act.showFolder(f);}catch(Exception e){act.note("No se pudo cambiar el nombre.");}}).show();
    }
    void startClipsFor(ProjectFolders.Folder f){
        act.projectName.setText(f.name);
        if(ProjectFolders.youtubeId(f.source)!=null){act.youtube.setText(f.source);}
        else{act.automaticLocal=Uri.parse(f.source);act.localName.setText("Video del proyecto");act.youtube.setText("");}
        act.showPage(act.createPage);
    }
    void showResults(List<String> names,String summary) {
        act.resultCards.removeAllViews();act.generatedNames=new ArrayList<>(names);act.resultSummary.setText(cleanSummary(summary));
        paintRetry(summary);
        if(names.isEmpty())act.label(act.resultCards,"Todavía no hay clips disponibles.");
        int i=0;
        act.controls.removeIf(v->v.getParent()==null && v!=act.homePage && v!=act.editPage && v!=act.createPage && v!=act.resultsPage && v!=act.settingsPage);
        for(String name:names) {
            try{
                Bundle state=act.drafts.load(name);if(state==null)continue;
                double a=Double.parseDouble(state.getString("start","0")),b=Double.parseDouble(state.getString("end","0"));
                i++;String title=state.getString("clipTitle","");if(title.trim().isEmpty())title="Clip "+i;
                String subtitle=String.format(Locale.US,"%.1f segundos · %s",b-a,state.getString("clipReason","Proyecto guardado"));
                String capText=state.getString("caption","");
                try{
                    List<Captions.Cue> cs=Captions.parse(capText,b-a);
                    if(!cs.isEmpty())subtitle+="\n\n"+cs.get(0).text;
                }catch(Exception ignored){}
                act.actionCard(act.resultCards,title,subtitle,false,()->{
                    act.openClip(name,state);
                });
            }catch(Exception e){act.label(act.resultCards,"No se pudo abrir "+name);}
        }
        act.showPage(act.resultsPage);
        StudioUi.stagger(act.resultCards);
        boolean generated=!summary.startsWith("Proyectos guardados")&&!names.isEmpty();
        act.captionStudio.setVisibility(generated&&act.captionStudio.bind(names)?android.view.View.VISIBLE:android.view.View.GONE);
    }
    /** "2 de 3 clips listos · 1 no se pudo preparar (se cortó la conexión con YouTube)": never raw technical text. */
    static String cleanSummary(String summary){
        if(summary==null)return "";
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+) de (\\d+) clips preparados").matcher(summary);
        if(!m.find())return summary.length()>160?summary.substring(0,summary.indexOf('·')>0?summary.indexOf('·'):160).trim():summary;
        int done=Integer.parseInt(m.group(1)),asked=Integer.parseInt(m.group(2));
        String head=summary.substring(0,m.start()).trim();
        StringBuilder out=new StringBuilder();
        if(!head.isEmpty())out.append(head.replaceAll("\\.$","")).append(".\n");
        out.append(done).append(" de ").append(asked).append(" clips listos");
        if(done<asked){
            String why=summary.contains("conexión")?" porque se cortó la conexión con YouTube":"";
            out.append(" · ").append(asked-done).append(asked-done==1?" no se pudo preparar":" no se pudieron preparar").append(why);
        }
        return out.toString();
    }
    /** Missing clips can be made again: the ones already made are kept. */
    void paintRetry(String summary){
        if(act.retryButton==null){act.retryButton=new TextView(act);act.retryButton.setText("Reintentar los que faltan");act.retryButton.setTextSize(15);
            act.retryButton.setTextColor(StudioUi.ACCENT);act.retryButton.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            act.retryButton.setMinHeight(act.dp(48));act.retryButton.setGravity(Gravity.CENTER_VERTICAL);
            act.resultsPage.addView(act.retryButton,act.resultsPage.indexOfChild(act.resultSummary)+1);
            act.retryButton.setOnClickListener(v->{
                if(act.working||ProcessingService.running)return;
                try{ProcessingJob j=ProcessingJob.read(act);if(j==null)return;
                    j.data.put("clipsDone",false);j.update("paused","Reintentando los clips que faltan…");
                    act.startProcessing();act.retryButton.setVisibility(android.view.View.GONE);act.showPage(act.homePage);
                }catch(Exception e){act.note("No se pudo reintentar.");}});}
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+) de (\\d+) clips preparados").matcher(summary==null?"":summary);
        boolean missing=m.find()&&Integer.parseInt(m.group(1))<Integer.parseInt(m.group(2));
        act.retryButton.setVisibility(missing?android.view.View.VISIBLE:android.view.View.GONE);
    }
}
