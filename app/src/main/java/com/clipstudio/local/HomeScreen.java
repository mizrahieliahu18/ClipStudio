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

/** Inicio and the new-project form: tiles, recent projects, drafts, the plan, and sending the job. */
final class HomeScreen {
    final MainActivity act;
    HomeScreen(MainActivity act) { this.act = act; }
    /** With a YouTube link and no name typed by hand, the project takes the video's exact title. */
    void fetchYoutubeTitle(String url){
        String id=ProjectFolders.youtubeId(url==null?"":url.trim());
        if(id==null||id.equals(act.titleFor))return;
        if(act.projectName.getText().toString().trim().length()>0&&!act.autoNamed)return;
        act.titleFor=id;
        new Thread(()->{
            String title=CreateDrafts.youtubeTitle(url);
            if(title==null)return;
            act.runOnUiThread(()->{
                if(act.isDestroyed()||!id.equals(ProjectFolders.youtubeId(act.youtube.getText().toString().trim())))return;
                if(act.projectName.getText().toString().trim().length()>0&&!act.autoNamed)return;
                act.settingName=true;act.projectName.setText(title);act.projectName.setSelection(title.length());act.settingName=false;act.autoNamed=true;
            });
        },"yt-title").start();
    }
    boolean createDirty(){
        return act.projectName!=null&&(act.projectName.getText().toString().trim().length()>0||act.youtube.getText().toString().trim().length()>0||act.automaticLocal!=null);
    }
    void clearCreateForm(){
        act.settingName=true;act.projectName.setText("");act.settingName=false;act.autoNamed=false;act.titleFor=null;
        act.youtube.setText("");act.automaticLocal=null;act.localName.setText("Ningún video elegido");
        act.semanticFocus.setText("");act.batchTitle.setText("");act.editingDraftId=null;act.saveWizard();
    }
    void saveCreateDraft(){
        try{
            org.json.JSONObject d=new org.json.JSONObject();
            d.put("id",act.editingDraftId!=null?act.editingDraftId:String.valueOf(System.currentTimeMillis()));
            d.put("created",System.currentTimeMillis());
            d.put("name",act.projectName.getText().toString().trim());d.put("youtube",act.youtube.getText().toString().trim());
            d.put("local",act.automaticLocal==null?"":act.automaticLocal.toString());
            d.put("count",act.clipCount.getSelectedItemPosition());d.put("duration",act.clipDuration.getSelectedItemPosition());
            d.put("focus",act.semanticFocus.getText().toString());d.put("plan",planBits());d.put("batch",true);
            CreateDrafts.save(act,d);
        }catch(Exception ignored){}
    }
    void openCreateDraft(org.json.JSONObject d){
        clearCreateForm();
        act.editingDraftId=d.optString("id");
        act.settingName=true;act.projectName.setText(d.optString("name"));act.settingName=false;
        act.youtube.setText(d.optString("youtube"));
        if(!d.optString("local").isEmpty()){act.automaticLocal=Uri.parse(d.optString("local"));act.localName.setText("Video del borrador");}
        act.clipCount.setSelection(d.optInt("count",3));act.clipDuration.setSelection(d.optInt("duration",3));act.syncPills();
        act.semanticFocus.setText(d.optString("focus"));if(d.has("plan"))planFromBits(d.optInt("plan"));
        act.skipDraftAsk=true;act.showPage(act.createPage);act.skipDraftAsk=false;
    }
    /** Leaving "Nuevo proyecto" with something written: keep it as a draft or discard it. */
    void askDraft(Runnable go){
        new Sheet(act).setTitle("¿Guardar como borrador?")
            .setMessage("Lo que escribiste se guarda en Proyectos para terminarlo después.")
            .setNegativeButton("Descartar",(d,w)->{CreateDrafts.delete(act,act.editingDraftId);clearCreateForm();go.run();})
            .setPositiveButton("Guardar borrador",(d,w)->{saveCreateDraft();clearCreateForm();act.note("Borrador guardado en Proyectos.");go.run();})
            .setNeutralButton("Seguir editando",null).show();
    }
    void createLabel(String text){
        TextView t=new TextView(act);t.setText(text);t.setTextSize(13);t.setTextColor(StudioUi.MUTED);
        t.setTypeface(StudioUi.medium());t.setPadding(act.dp(4),act.dp(16),0,act.dp(8));act.createPage.addView(t);
    }
    LinearLayout.LayoutParams tileParams(boolean left){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(left)p.rightMargin=act.dp(6);else p.leftMargin=act.dp(6);return p;}
    TextView homeLabel(String text){
        TextView t=new TextView(act);t.setText(text);t.setTextSize(13);t.setTextColor(StudioUi.MUTED);
        t.setTypeface(StudioUi.medium());t.setLetterSpacing(0.04f);
        t.setPadding(act.dp(4),act.dp(28),0,act.dp(10));return t;}
    LinearLayout homeTile(int icon,String title,String subtitle,Runnable action){
        LinearLayout tile=new LinearLayout(act);tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(act.dp(16),act.dp(16),act.dp(16),act.dp(18));tile.setMinimumHeight(act.dp(140));
        tile.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,20));
        android.widget.ImageView i=new android.widget.ImageView(act);i.setImageResource(icon);
        i.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.ACCENT));
        i.setBackground(StudioUi.shape(act,0x1a5ef0dd,0,16));i.setPadding(act.dp(10),act.dp(10),act.dp(10),act.dp(10));
        tile.addView(i,new LinearLayout.LayoutParams(act.dp(44),act.dp(44)));
        android.view.View gap=new android.view.View(act);tile.addView(gap,new LinearLayout.LayoutParams(1,0,1));
        TextView t=new TextView(act);t.setText(title);t.setTextSize(20);t.setTextColor(StudioUi.TEXT);t.setTypeface(StudioUi.display(act));
        t.setPadding(0,act.dp(22),0,0);tile.addView(t);
        TextView d=new TextView(act);d.setText(subtitle);d.setTextSize(13);d.setTextColor(StudioUi.MUTED);d.setPadding(0,act.dp(2),0,0);tile.addView(d);
        tile.setClickable(true);tile.setFocusable(true);tile.setContentDescription(title+", "+subtitle);
        tile.setOnClickListener(v->{if(!act.working)action.run();});StudioUi.pressable(tile);act.controls.add(tile);
        return tile;
    }
    /** Shows the "Pendiente" group only with what is visible, with dividers between rows. */
    void refreshPending(){
        if(act.pendingCard==null)return;
        boolean any=false;android.view.View previous=null;
        for(int i=0;i<act.pendingCard.getChildCount();i++){android.view.View r=act.pendingCard.getChildAt(i);if(r.getVisibility()==android.view.View.VISIBLE)any=true;}
        act.pendingLabel.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        act.pendingCard.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
    }
    void refreshRecent(){
        if(act.recentStrip==null)return;
        act.recentStrip.removeAllViews();
        List<ProjectFolders.Folder> list=ProjectFolders.all(act,act.drafts);
        boolean any=!list.isEmpty();
        act.recentHeadRow.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        act.statsRow.removeAllViews();
        int clipsTotal=act.drafts.names().length,docs=0;
        for(ProjectFolders.Folder f:list)if(ProjectFolders.hasDocument(act,f,"full"))docs++;
        String[][] stats={{String.valueOf(list.size()),list.size()==1?"proyecto":"proyectos"},{String.valueOf(clipsTotal),clipsTotal==1?"clip":"clips"},{String.valueOf(docs),docs==1?"documento":"documentos"}};
        Runnable[] opens={act::showFolders,()->act.showLibrary("clips"),()->act.showLibrary("docs")};
        for(int i=0;i<3;i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=act.dp(10);
            android.view.View st=act.stat(stats[i][0],stats[i][1]);final Runnable go=opens[i];
            st.setClickable(true);st.setOnClickListener(v->{if(!act.working)go.run();});StudioUi.pressable(st);act.statsRow.addView(st,p);}
        act.statsLabel.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);act.statsRow.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        for(int i=0;i<Math.min(6,list.size());i++){
            ProjectFolders.Folder f=list.get(i);
            LinearLayout card=new LinearLayout(act);card.setOrientation(LinearLayout.VERTICAL);
            card.addView(act.coverView(f,16,9),new LinearLayout.LayoutParams(act.dp(176),-2));
            TextView n=new TextView(act);n.setText(f.name);n.setTextSize(14);n.setTextColor(StudioUi.TEXT);n.setMaxLines(1);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);n.setPadding(0,act.dp(8),0,0);n.setTypeface(StudioUi.medium());
            card.addView(n,new LinearLayout.LayoutParams(act.dp(176),-2));
            TextView meta=new TextView(act);meta.setText(act.folderSummary(f));meta.setTextSize(12);meta.setTextColor(StudioUi.MUTED);
            card.addView(meta,new LinearLayout.LayoutParams(act.dp(176),-2));
            card.setClickable(true);card.setOnClickListener(v->{if(!act.working)act.showFolder(f);});StudioUi.pressable(card);
            ReaderKit.role(card);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);if(i>0)p.leftMargin=act.dp(12);act.recentStrip.addView(card,p);
        }
    }
    void actionCard(LinearLayout parent,String title,String subtitle,boolean primary,Runnable action) {
        LinearLayout card=new LinearLayout(act);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(act.dp(18),act.dp(18),act.dp(18),act.dp(18));
        card.setBackground(StudioUi.shape(act,primary?StudioUi.ACCENT:StudioUi.SURFACE,0,16));
        TextView heading=new TextView(act);heading.setText(StudioUi.withIcon(act,title+" ",R.drawable.ic_chevron,20,StudioUi.MUTED));heading.setTextSize(21);heading.setTypeface(StudioUi.display(act));
        heading.setTextColor(primary?StudioUi.ON_ACCENT:StudioUi.TEXT);card.addView(heading);
        TextView text=new TextView(act);text.setText(subtitle);text.setTextSize(15);text.setTextColor(primary?StudioUi.ON_ACCENT:StudioUi.MUTED);
        text.setPadding(0,act.dp(10),0,act.dp(6));card.addView(text);
        card.setFocusable(true);card.setClickable(true);act.controls.add(card);
        card.setOnClickListener(v->{if(!act.working)action.run();});StudioUi.pressable(card);StudioUi.add(parent,card);
    }
    String chosenDesign(){
        String id=act.getSharedPreferences("wizard",act.MODE_PRIVATE).getString("design","");
        for(String[] x:BookletDesign.list(act))if(x[0].equals(id))return id;
        return BookletDesign.active(act);
    }
    void paintPlanDesign(){
        if(act.geminiHint!=null){String now=act.wantWord!=null&&(act.wantWord.isChecked()||act.wantBrief.isChecked())?WakeUp.geminiNow(act):"";act.geminiHint.setText(now);act.geminiHint.setVisibility(now.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);}
        act.paintGemini();
        if(act.planDesignRow==null||act.wantBrief==null)return;
        act.planDesignRow.setVisibility(act.wantBrief.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
        StudioUi.rowDetailIn(act.planDesignRow,BookletDesign.name(act,chosenDesign()));
    }
    int planBits(){return (act.wantClips.isChecked()?1:0)|(act.wantMp4.isChecked()?2:0)|(act.wantWord.isChecked()?4:0)|(act.wantBrief.isChecked()?8:0);}
    void planFromBits(int b){setPlan((b&1)!=0,(b&2)!=0,(b&4)!=0,(b&8)!=0);}
    void setPlan(boolean clips,boolean mp4,boolean word,boolean brief){
        if(act.wantClips==null)return;act.wantClips.setChecked(clips);act.wantMp4.setChecked(mp4&&clips);act.wantWord.setChecked(word);act.wantBrief.setChecked(brief);}
    String planLabel(){
        java.util.List<String> p=new java.util.ArrayList<>();
        if(act.wantClips.isChecked())p.add(act.wantMp4.isChecked()?"clips en MP4":"clips");
        if(act.wantWord.isChecked())p.add("Word");if(act.wantBrief.isChecked())p.add("folleto");
        if(p.isEmpty())return "Empezar";
        String j=p.size()==1?p.get(0):String.join(", ",p.subList(0,p.size()-1))+" y "+p.get(p.size()-1);
        return "Hacer "+j;
    }
    void openEditorial() {
        act.autosave();
        Intent intent=new Intent(act,EditorialActivity.class);
        intent.putExtra("url",act.youtube.getText().toString());
        intent.putExtra("dictionary",act.getPreferences(act.MODE_PRIVATE).getString("dictionary",""));
        if(act.automaticLocal!=null)intent.putExtra("local",act.automaticLocal);
        act.startActivityForResult(intent,73);
    }
    void chooseAutomaticVideo() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        act.startActivityForResult(intent,11);
    }
    void generateAutomatic() {
        if((act.wantWord.isChecked()||act.wantBrief.isChecked())&&GeminiWriter.key(act).isEmpty()){
            SettingsSheets.gemini(act,()->{act.paintPlanDesign();if(!GeminiWriter.key(act).isEmpty())generateAutomatic();},act::note);return;}
        final Uri uri=act.automaticLocal;
        String entered=act.youtube.getText().toString().trim();
        final String url;
        if(uri==null) {
            try{url=YouTubeEngine.checkUrl(entered);}
            catch(Exception e){act.note("Elige un video o pega un enlace válido.");return;}
        }else url="";
        final String folderName=act.projectName.getText().toString().trim();
        if(folderName.isEmpty()){act.note("Escribe el nombre del proyecto.");act.projectName.requestFocus();return;}
        try{act.currentFolder=ProjectFolders.ensure(act,uri!=null?uri.toString():url,folderName);}catch(Exception e){act.note("No se pudo crear la carpeta del proyecto.");return;}
        final int count=act.clipCount.getSelectedItemPosition()+1;
        final int limit=new int[]{15,30,45,60,90,120,180}[act.clipDuration.getSelectedItemPosition()];
        final String focus=act.semanticFocus.getText().toString();
        final String rules=act.getPreferences(act.MODE_PRIVATE).getString("dictionary","");
        final WhisperEngine.Model selected=WhisperEngine.Model.values()[act.model.getSelectedItemPosition()];
        act.getPreferences(act.MODE_PRIVATE).edit().putInt("model",act.model.getSelectedItemPosition()).apply();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            if(!act.wantClips.isChecked()&&!act.wantWord.isChecked()&&!act.wantBrief.isChecked()){act.note("Marca al menos una opción: clips, Word o folleto.");return;}
            options.put("kind","batch");
            options.put("wantClips",act.wantClips.isChecked());options.put("wantMp4",act.wantMp4.isChecked()&&act.wantClips.isChecked());
            options.put("wantWord",act.wantWord.isChecked());options.put("brief",act.wantBrief.isChecked());options.put("redact",true);
            if(act.wantBrief.isChecked())options.put("design",chosenDesign());
            options.put("language",ClassLanguage.current(act));
            options.put("title",act.batchTitle.getText().toString().trim().isEmpty()?"Conferencia":act.batchTitle.getText().toString().trim());
            options.put("local",uri==null?"":uri.toString());options.put("url",url);
            options.put("count",count);options.put("limit",limit);options.put("focus",focus);
            options.put("dictionary",rules);
            options.put("model",selected.name());
            act.autosave();submit(options);
            CreateDrafts.delete(act,act.editingDraftId);clearCreateForm();act.showPage(act.homePage);
        }catch(Exception e){act.note(e.getMessage());act.jobMenu();}
    }
    /** Starts the job, or puts it in line when another one is running or waiting to be resumed. */
    void submit(org.json.JSONObject options)throws Exception{
        if(ProcessingJob.occupied(act)){
            int place=ProcessingJob.enqueue(act,options);
            Popup.show(act,true,"Quedó en la fila",(place==1?"Empieza sola en cuanto termine la tarea de ahora.":"Va en el lugar "+place+": empieza sola.")+" Puedes cerrar la app.","Entendido",null,null,null);
            act.refreshJob();return;
        }
        ProcessingJob.create(act,options);startProcessing();
    }
    void startProcessing(){
        ProcessingService.start(act);
        if(!askBackgroundData())askBatteryExemption();
        if(android.os.Build.VERSION.SDK_INT>=33&&act.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            act.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},707);
    }
    /** Data Saver / "background data" off freezes downloads the moment you leave the app. */
    boolean askBackgroundData(){
        android.net.ConnectivityManager cm=(android.net.ConnectivityManager)act.getSystemService(act.CONNECTIVITY_SERVICE);
        if(cm==null||!cm.isActiveNetworkMetered())return false;
        if(cm.getRestrictBackgroundStatus()!=android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)return false;
        new Sheet(act).setTitle("Descargar en segundo plano")
            .setMessage("Tu teléfono no deja que Derashtudio use datos móviles cuando sales de la app, así que la descarga se detiene. Permite «datos en segundo plano» o conéctate a Wi-Fi.")
            .setNegativeButton("Ahora no",(d,w)->askBatteryExemption())
            .setPositiveButton("Permitir",(d,w)->{
                try{act.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS,Uri.parse("package:"+act.getPackageName())));}
                catch(Exception e){try{act.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+act.getPackageName())));}catch(Exception ignored){}}
            }).show();
        return true;
    }
    /** Samsung and others pause long tasks of "optimized" apps; ask once to be left alone while processing. */
    void askBatteryExemption(){
        android.os.PowerManager pm=(android.os.PowerManager)act.getSystemService(act.POWER_SERVICE);
        if(pm==null||pm.isIgnoringBatteryOptimizations(act.getPackageName()))return;
        android.content.SharedPreferences prefs=act.getPreferences(act.MODE_PRIVATE);
        if(prefs.getBoolean("batteryAsked",false))return;
        prefs.edit().putBoolean("batteryAsked",true).apply();
        new Sheet(act).setTitle("Trabajar en segundo plano")
            .setMessage("Para que el procesamiento siga con la pantalla apagada o mientras usas otras apps, permite que Derashtudio no tenga restricciones de batería. Solo consume batería mientras procesa.")
            .setNegativeButton("Ahora no",null)
            .setPositiveButton("Permitir",(d,w)->{
                try{act.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:"+act.getPackageName())));}
                catch(Exception e){try{act.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception ignored){}}
            }).show();
    }
}
