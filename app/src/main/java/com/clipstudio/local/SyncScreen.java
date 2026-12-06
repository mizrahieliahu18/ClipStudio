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

/** Google Drive sync as the screen shows it: connecting, the result, the Ajustes row, the quiet sync on opening. */
final class SyncScreen {
    final MainActivity act;
    SyncScreen(MainActivity act) { this.act = act; }
    Sheet syncSheet;TextView syncState;
    java.util.Set<String> foldersBefore;
    void syncTapped(){
        if(act.working)return;
        paintSync("Conectando con Google…");
        syncState=new TextView(act);syncState.setTextSize(15);syncState.setTextColor(StudioUi.MUTED);syncState.setLineSpacing(0,1.2f);
        syncState.setText("Conectando con tu cuenta de Google…\nSi aparece una ventana de Google, elige tu cuenta y toca «Permitir».");
        syncSheet=new Sheet(act);syncSheet.setTitle("Google Drive");
        syncSheet.setView(syncState).setPositiveButton("Cerrar",null);
        syncSheet.setOnDismissListener(d->{syncSheet=null;syncState=null;});
        syncSheet.show();
        rememberFolders();
        DriveSync.connect(act,true,act::syncDone);
    }
    void rememberFolders(){foldersBefore=new java.util.HashSet<>();for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts))foldersBefore.add(f.id);}
    void syncDone(boolean ok,String message){
        if(act.isDestroyed())return;
        if(!ok&&syncState==null&&DriveSync.enabled(act))Snack.show(act,"No se pudo sincronizar.","Reintentar",()->DriveSync.connect(act,true,act::syncDone));
        if(syncState!=null){syncState.setTextColor(ok?StudioUi.ACCENT:Sheet.DANGER);
            syncState.setText(ok?"¡Conectado! "+message+"\nDesde ahora se sincroniza solo al abrir y cerrar la app. Los videos de los clips suben y bajan con Wi-Fi.":message);}
        paintSync(ok?null:message);
        if(!ok&&!DriveSync.enabled(act)&&act.driveSwitch!=null){act.paintingSync=true;act.driveSwitch.setChecked(false);act.paintingSync=false;}
        if(ok&&!message.startsWith("Todo")&&syncState==null){
            ProjectFolders.Folder arrived=null;
            for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts))if(foldersBefore!=null&&!foldersBefore.contains(f.id)){arrived=f;break;}
            final ProjectFolders.Folder open=arrived;
            if(open!=null)Snack.show(act,"Proyecto sincronizado: "+open.name,"Abrir",()->act.showFolder(open));
            else Snack.show(act,"Proyectos sincronizados.",null,null);
        }
        if(ok&&!message.startsWith("Todo")){
            if(act.activePage==act.homePage)act.refreshRecent();
            else if(act.activePage==act.foldersPage)act.showFolders();
            else if(act.activePage==act.folderPage&&act.currentFolder!=null)act.showFolder(act.currentFolder);
        }
        if(act.activePage==act.settingsPage)act.note(message);
    }
    void paintSync(String override){
        if(act.syncRow==null)return;
        boolean on=DriveSync.enabled(act);
        long last=DriveSync.prefs(act).getLong("last",0);
        String cloud=CloudMedia.status();
        String detail=override!=null?override:on&&CloudMedia.busy()&&!cloud.isEmpty()?cloud:!on?"Apagado · enciéndelo para usar tus proyectos en otro aparato"
            :last==0?"Encendido · se sincroniza al abrir y cerrar la app":"Encendido · última vez "+ago(last);
        LinearLayout texts=(LinearLayout)act.syncRow.getChildAt(0);
        if(texts.getChildCount()>1)((TextView)texts.getChildAt(1)).setText(detail);
        if(act.driveSwitch!=null&&override==null&&act.driveSwitch.isChecked()!=on){act.paintingSync=true;act.driveSwitch.setChecked(on);act.paintingSync=false;}
    }
    static String ago(long when){
        long m=(System.currentTimeMillis()-when)/60000;
        return m<1?"al día":m<60?"hace "+m+" min":m<1440?"hace "+(m/60)+" h":"hace "+(m/1440)+" d";
    }
    void quietSync(boolean force){
        long now=System.currentTimeMillis();
        if(!force&&now-act.lastQuietSync<120000)return;
        act.lastQuietSync=now;
        rememberFolders();
        DriveSync.quiet(act,act::syncDone);
    }
}
