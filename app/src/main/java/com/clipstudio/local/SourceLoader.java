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

/** Opening a clip's video: from this device, the cloud piece, or finding it again when it moved. */
final class SourceLoader {
    final MainActivity act;
    SourceLoader(MainActivity act) { this.act = act; }
    void recoverSource(Bundle state){
        act.source=null;act.ready=false;act.recovering=true;try{act.player.stopPlayback();}catch(Exception ignored){}
        String clip=act.openProjectName;
        if(clip!=null&&DriveSync.enabled(act)&&!act.cloudTried.contains(clip)){
            // First choice: the clip's own piece in the cloud.
            act.cloudTried.add(clip);
            if(!act.begin(true)){act.note("Espera a que termine lo que se está procesando.");return;}
            act.progressPanel.show("Bajando este clip de la nube…");
            DriveSync.token(act,(token,error)->{
                if(token==null){endRecover();act.cloudTried.remove(clip);recoverOther(state);return;}
                new Thread(()->{
                    CloudMedia.Local got=null;
                    try{got=CloudMedia.fetchNow(act,token,clip,p->act.runOnUiThread(()->act.progressPanel.show("Bajando este clip de la nube… "+p+"%")));}
                    catch(Exception ignored){}
                    final boolean ok=got!=null;
                    act.runOnUiThread(()->{endRecover();
                        if(clip.equals(act.openProjectName)){if(ok){act.recovering=false;act.restore(state);}else recoverOther(state);}
                        act.cloudTried.remove(clip);});
                },"clip-cloud").start();
            });
            return;
        }
        recoverOther(state);
    }
    void recoverOther(Bundle state){
        act.source=null;act.ready=false;act.recovering=true;
        String url=state.getString("youtube","");
        double a=act.parseD(state.getString("segA",""),-1),b=act.parseD(state.getString("segB",""),-1);
        if(!url.isEmpty()&&a>=0&&b>a){
            String name=act.openProjectName;
            if(!act.begin(true)){act.note("Espera a que termine lo que se está procesando.");return;}
            act.progressPanel.show("Bajando el video de este clip (se hizo en otro aparato)…");
            new Thread(()->{
                try{
                    java.io.File f=YouTubeEngine.download(act,url,a,b,t->act.runOnUiThread(()->act.progressPanel.show(t)));
                    state.putString("source",Uri.fromFile(f).toString());
                    if(name!=null)act.drafts.save(name,state);
                    act.runOnUiThread(()->{endRecover();if(name!=null&&name.equals(act.openProjectName)){act.recovering=false;act.restore(state);}});
                }catch(Exception e){act.runOnUiThread(()->{endRecover();
                    act.note("No se pudo bajar el video de este clip. Revisa tu internet y vuelve a abrirlo.");});}
            },"clip-recover").start();
            return;
        }
        boolean sync=DriveSync.enabled(act);
        String wait="Abre Derashtudio en el aparato donde se hizo, con Wi-Fi: el clip se sube solo a la nube. Luego vuelve a abrirlo aquí.";
        if(!url.isEmpty()){
            new Sheet(act).setTitle("Este clip aún no está en la nube").setMessage(sync?wait:"Enciende la sincronización con Google Drive en Ajustes, en los dos aparatos, y los clips pasan solos de uno a otro.")
                .setPositiveButton("Entendido",null).show();
            return;
        }
        act.pendingRecover=state;
        new Sheet(act).setTitle(sync?"Este clip aún no está en la nube":"Elige el video de este clip").setMessage(sync?wait+"\n\nO elige aquí el mismo video y el clip queda igual.":"El clip se hizo con un video que está en el otro aparato. Elige ese mismo video aquí y el clip queda igual.")
            .setNegativeButton("Ahora no",null).setPositiveButton("Elegir video",(d,w)->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/*");
                act.startActivityForResult(i,act.PICK_RECOVER);}).show();
    }
    void endRecover(){
        if(act.isDestroyed())return;act.working=false;act.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for(android.view.View control:act.controls)control.setEnabled(true);act.editor.setBusy(false);act.progressPanel.busy(false);
    }
    /** If the clip's video is not here but its cloud piece is, the editor works on the piece. */
    Bundle fromCloud(Bundle state){
        act.canonicalSource=null;act.sourceOffset=0;act.fragmentUri=null;
        act.carried.clear();for(String k:act.CARRY)if(state.containsKey(k))act.carried.putString(k,state.getString(k));
        String saved=state.getString("source");String clip=act.openProjectName!=null?act.openProjectName:state.getString("openProjectName");
        if(saved==null||clip==null||act.available(Uri.parse(saved)))return state;
        CloudMedia.Local piece=CloudMedia.local(act,clip);
        if(piece==null)return state;
        double off=piece.offset;
        Bundle out=new Bundle(state);
        act.fragmentUri=Uri.fromFile(piece.file);act.canonicalSource=saved;act.sourceOffset=off;
        out.putString("source",act.fragmentUri.toString());
        out.putString("start",act.fmt(Math.max(0,CloudMedia.num(state.getString("start","0"))-off)));
        out.putString("end",act.fmt(Math.max(0,CloudMedia.num(state.getString("end","0"))-off)));
        out.putInt("position",(int)Math.max(0,state.getInt("position",0)-off*1000));
        return out;
    }
    /** Back to the original video's timeline before saving. */
    void toCanonical(Bundle out){
        for(String k:act.CARRY)if(act.carried.containsKey(k)&&!out.containsKey(k))out.putString(k,act.carried.getString(k));
        if(act.canonicalSource==null||act.fragmentUri==null||act.source==null||!act.source.equals(act.fragmentUri))return;
        out.putString("source",act.canonicalSource);
        out.putString("start",act.fmt(CloudMedia.num(out.getString("start","0"))+act.sourceOffset));
        out.putString("end",act.fmt(CloudMedia.num(out.getString("end","0"))+act.sourceOffset));
        out.putInt("position",(int)(out.getInt("position",0)+act.sourceOffset*1000));
    }
    void loadSource(Uri uri, Bundle state) {
        if (state == null) { act.clipYoutube = null; act.clipOrigin = null; act.canonicalSource = null; act.sourceOffset = 0; act.fragmentUri = null; act.carried.clear(); act.look.frameX = -1; act.look.frameY = -1; act.look.zoom = -1; act.player.setFocus(-1, -1); }
        act.waveformVersion++;act.lastExportUri=null;act.trackGeneration++;act.tracking=false;act.trackKey="";
        act.source = uri;
        act.ready = false;
        act.player.stopPlayback();
        act.overlay.setText("");
        act.player.setOnPreparedListener(m -> {
            boolean wasReady=act.ready;
            act.ready = true;
            act.timeline.setMax(Math.max(1, m.getDuration()));
            if (state == null&&!wasReady) {
                act.start.setText("0");
                act.end.setText(String.valueOf(Math.min(60, m.getDuration() / 1000.0)));
                act.caption.setText("");
                act.player.seekTo(1);
            } else if(state!=null&&!wasReady) {
                // A clip opens at its Inicio (it used to open where it last stopped, usually its very end).
                int saved=state.getInt("position", 0),from=(int)(act.seconds(act.start)*1000),to=(int)(act.seconds(act.end)*1000);
                act.player.seekTo(Math.max(0, Math.min(m.getDuration(), saved>=from&&saved<to-150?saved:from)));
            }
            act.refreshCaptions();
            act.loadWaveform();
            act.ensureFrame();
            act.handler.postDelayed(act::ensureTrack,600);
            act.autosave();
            if(act.redoAfterOpen){act.redoAfterOpen=false;act.handler.postDelayed(()->act.redoClip(false),300);}
            if (!act.working) act.progressPanel.show("Video listo · " + (m.getDuration() / 1000) + " s");
        });
        act.player.setOnErrorListener((m, w, e) -> {
            act.ready = false;
            act.progressPanel.show("No se pudo reproducir el video");
            return true;
        });
        act.player.setVideoURI(uri);
    }
}
