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

/** Builds every page of the main screen once (Inicio, crear proyecto, proyectos, editor, ajustes) and the width rules. */
final class MainLayout {
    final MainActivity act;
    MainLayout(MainActivity act) { this.act = act; }
    void buildUi() {
        act.scroll = new ScrollView(act);
        act.scroll.setOnScrollChangeListener((v,x,y,ox,oy)->act.floatPreview());
        LinearLayout layout = new LinearLayout(act);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(act.dp(16), act.dp(12), act.dp(16), act.dp(20));
        layout.setBackgroundColor(StudioUi.BG);
        act.scroll.addView(layout);
        // On tablets the content keeps a comfortable reading width, centered, instead of stretching.
        act.scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol)applyContentWidth();});
        StudioUi.black(act);
        act.progressPanel = new StudioUi.ProgressPanel(act);
        act.status = act.progressPanel.message;
        act.tabBar = new StudioUi.TabBar(act);
        act.shellRoot = StudioUi.shell(act, act.scroll, act.progressPanel, act.tabBar);
        act.progressPanel.onCancel(act::confirmCancel);
        act.progressPanel.hideWhen(()->act.activePage!=null&&act.activePage==act.editPage&&!act.working&&!act.progressPanel.noting());
        // The mini bar's own button: pause what runs, or pick a stopped job back up.
        act.progressPanel.onAction(()->{
            // Play shows right after pausing; tapped while it is still stopping, it starts again as soon as it stops.
            if(ProcessingService.running&&ProcessingService.stopping){if(!ProcessingService.cancelAfterStop){act.resumeWanted=true;act.progressPanel.show("Reanudando…");}}
            else if(ProcessingService.running){ProcessingService.pause(act);act.progressPanel.paused("En pausa · toca ▶ para reanudar",act.progressPanel.bar.getProgress());act.progressPanel.cancelVisible(true);}
            else{ProcessingJob pj=ProcessingJob.read(act);if(pj!=null&&pj.pending())try{act.startProcessing();}catch(Exception e){act.note(e.getMessage());}}});
        act.progressPanel.setOnClickListener(v -> {
            if (act.working) { new Sheet(act).setTitle("¿Cancelar?").setMessage("Se detiene lo que se está haciendo en esta pantalla. Lo guardado no se pierde.")
                    .setNegativeButton("Seguir esperando", null).setPositiveButton("Cancelar", (d, w) -> act.cancelTask()).show(); return; }
            ProcessingJob pj = ProcessingJob.read(act); if (ProcessingService.running || (pj != null && pj.pending())) act.jobMenu(); });
        act.brandMark=StudioUi.wordmark(act, 34);
        // The name, and at its right the bell with how many notices are waiting.
        act.brandHeader=new LinearLayout(act);act.brandHeader.setGravity(Gravity.CENTER_VERTICAL);
        act.brandHeader.addView(act.brandMark,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout bell=new FrameLayout(act);bell.setContentDescription("Avisos");
        ImageView bellIcon=new ImageView(act);bellIcon.setImageResource(R.drawable.ic_bell);bellIcon.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT));
        bellIcon.setPadding(act.dp(10),act.dp(10),act.dp(10),act.dp(10));bell.addView(bellIcon,new FrameLayout.LayoutParams(act.dp(48),act.dp(48)));
        act.bellBadge=new TextView(act);act.bellBadge.setTextSize(11);act.bellBadge.setTextColor(0xffffffff);act.bellBadge.setGravity(Gravity.CENTER);
        act.bellBadge.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));act.bellBadge.setBackground(StudioUi.shape(act,StudioUi.ALERT,0,10));
        act.bellBadge.setPadding(act.dp(5),0,act.dp(5),0);act.bellBadge.setMinWidth(act.dp(20));
        bell.addView(act.bellBadge,new FrameLayout.LayoutParams(-2,act.dp(20),Gravity.TOP|Gravity.END));
        bell.setOnClickListener(v->act.showNotices());StudioUi.pressable(bell);
        act.brandHeader.addView(bell,new LinearLayout.LayoutParams(act.dp(52),act.dp(52)));
        layout.addView(act.brandHeader);act.bellView=bell;act.paintBell();
        String[] sections={"Inicio","Proyectos","Ajustes"};
        int[] icons={R.drawable.ic_tab_home,R.drawable.ic_tab_projects,R.drawable.ic_tab_settings};
        for(int n=0;n<sections.length;n++){
            String item=sections[n];
            android.view.View tab=act.tabBar.addTab(item,icons[n],()->{if(act.working)return;act.autosave();if(item.equals("Inicio"))act.showPage(act.homePage);else if(item.equals("Proyectos"))act.showLibrary();else act.showPage(act.settingsPage);});
            act.controls.add(tab);
        }
        act.homePage=act.page(layout);act.createPage=act.page(layout);act.resultsPage=act.page(layout);act.editPage=act.page(layout);act.settingsPage=act.page(layout);act.foldersPage=act.page(layout);act.folderPage=act.page(layout);act.trashPage=act.page(layout);
        int hour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        TextView greet=new TextView(act);greet.setText(hour<12?"Buenos días":hour<19?"Buenas tardes":"Buenas noches");
        greet.setTextSize(15);greet.setTextColor(StudioUi.MUTED);greet.setPadding(act.dp(2),act.dp(8),0,0);act.homePage.addView(greet);
        TextView homeTitle=new TextView(act);homeTitle.setText("¿Qué preparamos hoy?");homeTitle.setTextSize(30);
        homeTitle.setTextColor(StudioUi.TEXT);homeTitle.setTypeface(StudioUi.display(act));homeTitle.setPadding(0,act.dp(2),0,act.dp(20));
        act.homePage.addView(homeTitle);
        act.readyCard=new LinearLayout(act);act.readyCard.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams rcp=new LinearLayout.LayoutParams(-1,-2);rcp.bottomMargin=act.dp(14);act.homePage.addView(act.readyCard,rcp);
        act.homePage.addView(heroCard(),new LinearLayout.LayoutParams(-1,-2));
        // Quick actions: small, equal, quiet.
        LinearLayout quick=new LinearLayout(act);quick.setPadding(0,act.dp(12),0,0);quick.setBaselineAligned(false);
        quick.addView(quickAction(R.drawable.ic_clip,"Clips",()->{act.setPlan(true,false,false,false);act.showPage(act.createPage);}),quickParams(0));
        quick.addView(quickAction(R.drawable.ic_doc,"Word y folleto",act::openEditorial),quickParams(1));
        quick.addView(quickAction(R.drawable.ic_translate,"Traducir",()->{if(!act.working)TranslateSheet.show(act);}),quickParams(2));
        quick.addView(quickAction(R.drawable.ic_tab_projects,"Proyectos",act::showFolders),quickParams(3));
        act.homePage.addView(quick,new LinearLayout.LayoutParams(-1,-2));
        // "Pendiente": one quiet group that only appears when something waits for you.
        act.pendingLabel=act.homeLabel("Pendiente");act.homePage.addView(act.pendingLabel);
        act.pendingCard=new LinearLayout(act);act.pendingCard.setOrientation(LinearLayout.VERTICAL);
        act.pendingCard.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,18));act.pendingCard.setClipToOutline(true);
        act.homePage.addView(act.pendingCard,new LinearLayout.LayoutParams(-1,-2));
        act.jobRow=StudioUi.row(act,"En pausa",null,act::jobMenu);
        act.readyRow=StudioUi.row(act,"Clips listos",null,()->{ProcessingJob j=ProcessingJob.read(act);if(j!=null&&!j.clips().isEmpty())act.showResults(j.clips(),"Se siguen preparando los demás. Ya puedes elegir el estilo.");});
        act.continueRow=StudioUi.row(act,"Seguir editando",null,()->{if(!act.working&&act.source!=null)act.showPage(act.editPage);});
        for(LinearLayout r:new LinearLayout[]{act.jobRow,act.readyRow,act.continueRow}){r.setBackground(null);r.setVisibility(android.view.View.GONE);act.pendingCard.addView(r);}
        act.controls.add(act.continueRow);
        act.statsLabel=act.homeLabel("Tu biblioteca");act.homePage.addView(act.statsLabel);
        act.statsRow=new LinearLayout(act);act.homePage.addView(act.statsRow,new LinearLayout.LayoutParams(-1,-2));
        // Recent projects with their covers.
        LinearLayout recentHead=new LinearLayout(act);recentHead.setGravity(Gravity.BOTTOM);
        act.recentLabel=act.homeLabel("Recientes");recentHead.addView(act.recentLabel,new LinearLayout.LayoutParams(0,-2,1));
        TextView all=new TextView(act);all.setText("Ver todos");all.setTextSize(14);all.setTextColor(StudioUi.ACCENT);
        all.setPadding(act.dp(8),act.dp(28),act.dp(4),act.dp(10));all.setOnClickListener(v->{if(!act.working)act.showFolders();});recentHead.addView(all);
        act.recentHeadRow=recentHead;act.homePage.addView(recentHead,new LinearLayout.LayoutParams(-1,-2));
        act.recentStrip=new LinearLayout(act);act.recentStrip.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView recentScroll=new android.widget.HorizontalScrollView(act);
        recentScroll.setHorizontalScrollBarEnabled(false);recentScroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        recentScroll.addView(act.recentStrip);act.homePage.addView(recentScroll,new LinearLayout.LayoutParams(-1,-2));
        act.jobStatus=new TextView(act);

        StudioUi.heading(act.createPage,"Nuevo proyecto");
        act.createLabel("Nombre del proyecto");
        act.projectName=StudioUi.edit(act);act.projectName.setSingleLine(true);act.projectName.setHint("");
        act.projectName.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);act.addControl(act.createPage,act.projectName);
        act.createLabel("Video de la clase");
        // One card, two ways in: paste a YouTube link, or pick a video from the phone.
        LinearLayout videoCard=new LinearLayout(act);videoCard.setOrientation(LinearLayout.VERTICAL);
        videoCard.setBackground(StudioUi.shape(act,StudioUi.SURFACE,StudioUi.BORDER,StudioUi.RADIUS));
        act.youtube=StudioUi.edit(act);act.youtube.setSingleLine(true);act.youtube.setHint("Pega el enlace de YouTube");
        act.youtube.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        act.youtube.setTextSize(16);act.youtube.setTextColor(StudioUi.TEXT);act.youtube.setHintTextColor(StudioUi.MUTED);act.youtube.setBackground(null);
        act.youtube.setPadding(act.dp(16),0,act.dp(16),0);
        android.graphics.drawable.Drawable link=act.getDrawable(R.drawable.ic_link).mutate();link.setTint(StudioUi.ACCENT);link.setBounds(0,0,act.dp(20),act.dp(20));
        act.youtube.setCompoundDrawablesRelative(link,null,null,null);act.youtube.setCompoundDrawablePadding(act.dp(12));
        videoCard.addView(act.youtube,new LinearLayout.LayoutParams(-1,act.dp(58)));act.controls.add(act.youtube);
        LinearLayout orRow=new LinearLayout(act);orRow.setGravity(Gravity.CENTER_VERTICAL);orRow.setPadding(act.dp(16),0,act.dp(16),0);
        android.view.View l1=new android.view.View(act);l1.setBackgroundColor(StudioUi.BORDER);orRow.addView(l1,new LinearLayout.LayoutParams(0,1,1));
        TextView o=new TextView(act);o.setText("o");o.setTextSize(12);o.setTextColor(StudioUi.MUTED);o.setPadding(act.dp(10),0,act.dp(10),0);orRow.addView(o);
        android.view.View l2=new android.view.View(act);l2.setBackgroundColor(StudioUi.BORDER);orRow.addView(l2,new LinearLayout.LayoutParams(0,1,1));
        videoCard.addView(orRow,new LinearLayout.LayoutParams(-1,act.dp(20)));
        LinearLayout phone=new LinearLayout(act);phone.setGravity(Gravity.CENTER_VERTICAL);phone.setPadding(act.dp(16),act.dp(12),act.dp(14),act.dp(14));phone.setMinimumHeight(act.dp(64));
        android.widget.ImageView pi=new android.widget.ImageView(act);pi.setImageResource(R.drawable.ic_clip);
        pi.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.ACCENT));
        phone.addView(pi,new LinearLayout.LayoutParams(act.dp(20),act.dp(20)));
        LinearLayout pt=new LinearLayout(act);pt.setOrientation(LinearLayout.VERTICAL);pt.setPadding(act.dp(12),0,0,0);
        TextView ptTitle=new TextView(act);ptTitle.setText("Elegir del teléfono");ptTitle.setTextSize(16);ptTitle.setTextColor(StudioUi.TEXT);pt.addView(ptTitle);
        act.localName=new TextView(act);act.localName.setTextSize(13);act.localName.setTextColor(StudioUi.MUTED);act.localName.setText("Ningún video elegido");pt.addView(act.localName);
        act.localName.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){String v=e.toString();act.localName.setTextColor(v.startsWith("Ningún")||v.startsWith("Origen")?StudioUi.MUTED:StudioUi.ACCENT);}
        });
        phone.addView(pt,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.ImageView chev=new android.widget.ImageView(act);chev.setImageResource(R.drawable.ic_chevron);
        chev.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.MUTED));phone.addView(chev,new LinearLayout.LayoutParams(act.dp(20),act.dp(20)));
        phone.setClickable(true);phone.setOnClickListener(v->{if(!act.working)act.chooseAutomaticVideo();});StudioUi.pressable(phone);act.controls.add(phone);
        videoCard.addView(phone,new LinearLayout.LayoutParams(-1,-2));
        android.view.View langLine=new android.view.View(act);langLine.setBackgroundColor(StudioUi.BORDER);videoCard.addView(langLine,new LinearLayout.LayoutParams(-1,1));
        android.view.View langRow=ClassLanguage.row(act);videoCard.addView(langRow);act.controls.add(langRow);
        LinearLayout.LayoutParams vcp=new LinearLayout.LayoutParams(-1,-2);vcp.bottomMargin=act.dp(8);act.createPage.addView(videoCard,vcp);
        act.youtube.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){if(e.toString().trim().length()>0&&act.automaticLocal!=null){act.automaticLocal=null;act.localName.setText("Ningún video elegido");}
                act.fetchYoutubeTitle(e.toString());}
        });
        act.projectName.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){if(!act.settingName)act.autoNamed=false;}
        });
        // Hidden spinners keep the saved positions; the visible control is a row of pills.
        act.clipCount=act.spinner(act.createPage,new String[]{"1","2","3","4","5","6","7","8","9","10"});
        act.clipCount.setSelection(3);act.clipCount.setVisibility(android.view.View.GONE);
        act.clipDuration=act.spinner(act.createPage,new String[]{"15 segundos","30 segundos","45 segundos","60 segundos","90 segundos","120 segundos","180 segundos"});
        act.clipDuration.setSelection(3);act.clipDuration.setVisibility(android.view.View.GONE);
        // What to make with this class: tick any mix; the app does it all in order without asking again.
        LinearLayout plan=StudioUi.section(act.createPage,"¿Qué quieres hacer con esta clase?",null);
        act.wantClips=new CheckBox(act);act.wantMp4=new CheckBox(act);act.wantWord=new CheckBox(act);act.wantBrief=new CheckBox(act);
        StudioUi.check(plan,"Clips","Los mejores momentos, en vertical y con subtítulos.",act.wantClips,false);
        StudioUi.check(plan,"Guardar los clips en MP4","Listos en tu Galería para compartir.",act.wantMp4,true);
        // Word and folleto are one choice: tick it, then pick Word, Folleto or Ambos. (wantWord and wantBrief stay as
        // the two switches the rest of the app reads; they are just not shown on their own.)
        CheckBox written=new CheckBox(act);
        StudioUi.check(plan,"Word y folleto","La clase escrita: el Word completo, el folleto para imprimir, o ambos.",written,false);
        final String[] kinds={"Word","Folleto","Ambos"};
        StudioUi.item(plan,"Qué escribir","",()->{
            int now=act.wantWord.isChecked()&&act.wantBrief.isChecked()?2:act.wantBrief.isChecked()?1:0;
            new Sheet(act).setTitle("Qué escribir").setChoices(3,now).setItems(kinds,(d,w)->{
                act.getSharedPreferences("wizard",act.MODE_PRIVATE).edit().putInt("writtenKind",w).apply();
                act.wantWord.setChecked(w!=1);act.wantBrief.setChecked(w!=0);}).show();});
        final LinearLayout writtenRow=(LinearLayout)plan.getChildAt(plan.getChildCount()-1);
        final boolean[] syncing={false};
        Runnable paintWritten=()->{
            boolean any=act.wantWord.isChecked()||act.wantBrief.isChecked();
            syncing[0]=true;written.setChecked(any);syncing[0]=false;
            writtenRow.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
            StudioUi.rowDetailIn(writtenRow,act.wantWord.isChecked()&&act.wantBrief.isChecked()?"Ambos":act.wantBrief.isChecked()?"Folleto":"Word");};
        written.setOnCheckedChangeListener((v,on)->{
            if(syncing[0])return;
            if(!on){act.wantWord.setChecked(false);act.wantBrief.setChecked(false);return;}
            int w=act.getSharedPreferences("wizard",act.MODE_PRIVATE).getInt("writtenKind",2);
            act.wantWord.setChecked(w!=1);act.wantBrief.setChecked(w!=0);});
        act.paintWritten=paintWritten;
        // Which saved folleto design this class uses.
        StudioUi.item(plan,"Diseño del folleto","",()->{
            java.util.List<String[]> designs=BookletDesign.list(act);CharSequence[] items=new CharSequence[designs.size()+1];
            int chosen=0;for(int k=0;k<designs.size();k++){items[k]=designs.get(k)[1];if(designs.get(k)[0].equals(act.chosenDesign()))chosen=k;}
            items[designs.size()]="Editar diseños…";
            new Sheet(act).setTitle("Diseño del folleto").setChoices(designs.size(),chosen).setItems(items,(d,w)->{
                if(w==designs.size()){BookletEditor.open(act);return;}
                act.getSharedPreferences("wizard",act.MODE_PRIVATE).edit().putString("design",designs.get(w)[0]).apply();act.paintPlanDesign();}).show();});
        act.planDesignRow=(LinearLayout)plan.getChildAt(plan.getChildCount()-1);
        TextView markAll=new TextView(act);markAll.setText("Marcar todo");markAll.setTextSize(15);markAll.setTextColor(StudioUi.ACCENT);
        markAll.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));markAll.setGravity(Gravity.CENTER_VERTICAL);
        markAll.setPadding(act.dp(16),0,act.dp(16),0);markAll.setMinHeight(act.dp(52));
        markAll.setOnClickListener(v->{boolean every=act.wantClips.isChecked()&&act.wantMp4.isChecked()&&act.wantWord.isChecked()&&act.wantBrief.isChecked();
            for(CheckBox b:new CheckBox[]{act.wantClips,act.wantMp4,act.wantWord,act.wantBrief})b.setChecked(!every);});
        StudioUi.divider(plan);plan.addView(markAll,new LinearLayout.LayoutParams(-1,-2));act.planAll=markAll;
        LinearLayout clipsWrap=act.page(act.createPage);
        LinearLayout clipsCard=StudioUi.section(clipsWrap,"Clips",null);
        act.countPills=StudioUi.choice(clipsCard,"Cantidad","Cuántos momentos buscar en la clase.",act.COUNT_LABELS,act.pillFor(act.COUNT_POS,3),
                i->{act.clipCount.setSelection(act.COUNT_POS[i]);act.saveWizard();});
        act.durationPills=StudioUi.choice(clipsCard,"Duración máxima","Cada clip dura como mucho esto.",act.DURATION_LABELS,act.pillFor(act.DURATION_POS,3),
                i->{act.clipDuration.setSelection(act.DURATION_POS[i]);act.saveWizard();});
        // Who finds the moments. Gemini is the best when there is a key and internet.
        String savedPicker=act.getSharedPreferences("wizard",act.MODE_PRIVATE).getString("picker",GeminiWriter.key(act).isEmpty()?"rapido":"gemini");
        act.pickerChoice=savedPicker;
        StudioUi.choice(clipsCard,"Quién elige los momentos","Gemini: el mejor, con internet. IA del teléfono: sin internet, más lenta. Rápido: por pausas y temas, al instante.",
                act.PICKER_LABELS,Math.max(0,java.util.Arrays.asList(act.PICKER_KEYS).indexOf(savedPicker)),
                i->{act.pickerChoice=act.PICKER_KEYS[i];act.getSharedPreferences("wizard",act.MODE_PRIVATE).edit().putString("picker",act.pickerChoice).apply();
                    if(i==0&&GeminiWriter.key(act).isEmpty()){act.note("Para usar Gemini, pon tu clave en Ajustes → Redacción con Gemini.");act.editGemini();}});
        // Optional extras, in one card like the rest of the screen.
        LinearLayout moreWrap=act.page(act.createPage);
        LinearLayout more=StudioUi.section(moreWrap,"Opcional",null);
        act.semanticFocus=StudioUi.edit(act);act.semanticFocus.setSingleLine(true);
        StudioUi.fieldRow(more,"Tema de interés","Para que los clips se enfoquen en ese tema.",act.semanticFocus);
        act.batchTitle=StudioUi.edit(act);act.batchTitle.setSingleLine(true);act.batchTitle.setHint("Si lo dejas vacío: «Conferencia»");
        StudioUi.fieldRow(more,"Título del Word","Aparece arriba del documento y del folleto.",act.batchTitle);
        StudioUi.item(more,"Edición manual","Elige tú el momento exacto, sin IA.",()->{if(act.working)return;act.openProjectName=null;act.activeTitle="";act.activeReason="";act.activeGroup="";if(act.automaticLocal!=null){act.loadSource(act.automaticLocal,null);act.showPage(act.editPage);}else act.chooseVideo();});
        act.controls.add(act.semanticFocus);act.controls.add(act.batchTitle);
        android.widget.CompoundButton.OnCheckedChangeListener planChanged=(v,checked)->{
            if(v==act.wantClips&&!checked&&act.wantMp4.isChecked())act.wantMp4.setChecked(false);
            if(v==act.wantMp4&&checked&&!act.wantClips.isChecked())act.wantClips.setChecked(true);
            ((android.view.View)act.wantMp4.getParent()).setAlpha(act.wantClips.isChecked()?1f:0.45f);
            clipsWrap.setVisibility(act.wantClips.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
            act.batchTitle.setVisibility(act.wantWord.isChecked()||act.wantBrief.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
            ((android.view.View)act.batchTitle.getParent()).setVisibility(act.batchTitle.getVisibility());
            boolean every=act.wantClips.isChecked()&&act.wantMp4.isChecked()&&act.wantWord.isChecked()&&act.wantBrief.isChecked();
            act.planAll.setText(every?"Desmarcar todo":"Marcar todo");
            if(act.createButton!=null)act.createButton.setText(act.planLabel());
            act.paintPlanDesign();
            if(act.paintWritten!=null)act.paintWritten.run();
            if(act.planBuilt)act.saveWizard();};
        for(CheckBox b:new CheckBox[]{act.wantClips,act.wantMp4,act.wantWord,act.wantBrief})b.setOnCheckedChangeListener(planChanged);
        act.paintWritten.run();
        Button go=new Button(act);go.setText("Empezar");StudioUi.button(go,true);go.setOnClickListener(v->{if(!act.working)act.generateAutomatic();});
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,act.dp(56));gp.topMargin=act.dp(20);act.createPage.addView(go,gp);act.controls.add(go);act.createButton=go;
        act.planFromBits(act.getSharedPreferences("wizard",act.MODE_PRIVATE).getInt("plan",15));
        planChanged.onCheckedChanged(act.wantClips,act.wantClips.isChecked());act.planBuilt=true;

        StudioUi.heading(act.resultsPage,"Tus clips");
        act.resultSummary=new TextView(act);act.resultSummary.setTextColor(StudioUi.MUTED);StudioUi.add(act.resultsPage,act.resultSummary);
        act.captionStudio=new CaptionStudio(act,new CaptionStudio.Store(){
            public Bundle load(String name)throws Exception{return act.drafts.load(name);}
            public void save(String name,Bundle state)throws Exception{act.drafts.save(name,state);}
        });
        StudioUi.add(act.resultsPage,act.captionStudio);act.captionStudio.setVisibility(android.view.View.GONE);
        act.button(act.resultsPage,"Exportar todos los clips · Full HD",act::exportAll);
        act.resultCards=act.page(act.resultsPage);
        act.button(act.resultsPage,"Crear otro proyecto",()->act.showPage(act.createPage));

        StudioUi.heading(act.settingsPage,"Ajustes");
        android.content.SharedPreferences writing=act.getSharedPreferences("writing",act.MODE_PRIVATE);
        // Hidden: the model spinner keeps the index other code reads; the pills drive it.
        act.model=act.spinner(act.settingsPage,new String[]{"Tiny","Base","Small","Turbo"});act.model.setVisibility(android.view.View.GONE);
        if(!act.getPreferences(act.MODE_PRIVATE).getBoolean("smallDefault",false))act.getPreferences(act.MODE_PRIVATE).edit().putInt("model",2).putBoolean("smallDefault",true).apply();
        // Phones with plenty of memory listen with the big model (Máxima): far better for Spanish with Hebrew words.
        if(!act.getPreferences(act.MODE_PRIVATE).getBoolean("turboDefault",false)){
            android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();
            ((android.app.ActivityManager)act.getSystemService(act.ACTIVITY_SERVICE)).getMemoryInfo(mem);
            android.content.SharedPreferences.Editor e=act.getPreferences(act.MODE_PRIVATE).edit().putBoolean("turboDefault",true);
            if(mem.totalMem>=7_500_000_000L&&act.getPreferences(act.MODE_PRIVATE).getInt("model",2)==2)e.putInt("model",3);
            e.apply();
        }
        act.model.setSelection(3); // a single Whisper: the large one

        // Order: what people change most first, related things together.
        LinearLayout lookCard=StudioUi.section(act.settingsPage,"Apariencia",null);
        StudioUi.choice(lookCard,"Tema","Automático sigue a tu teléfono.",new String[]{"Automático","Oscuro","Claro"},StudioUi.appearance(act),
            i->{if(i==StudioUi.appearance(act))return;StudioUi.setAppearance(act,i);
                // Same place in Ajustes after the colors change: remember where we were.
                act.restoreSettingsScroll=act.scroll.getScrollY();act.getWindow().getDecorView().postDelayed(act::recreate,180);});
        Switch haptics=new Switch(act);haptics.setChecked(StudioUi.hapticsOn(act));
        haptics.setOnCheckedChangeListener((v,checked)->{StudioUi.setHaptics(act,checked);if(checked)StudioUi.haptic(v,true);});
        StudioUi.toggle(lookCard,"Vibración al tocar",null,haptics);

        LinearLayout subs=StudioUi.section(act.settingsPage,"Subtítulos","Cómo se escucha la clase.");
        StudioUi.item(subs,"Diccionario de palabras","Enséñale cómo se escriben tus palabras.",act::editDictionary);
        StudioUi.item(subs,"Aprender de un Word tuyo","Elige un Word que ya corregiste: la app toma de ahí cómo escribes tus términos.",act::learnFromWord);

        LinearLayout clipsGroup=StudioUi.section(act.settingsPage,"Clips","Cómo se eligen los momentos.");
        act.semanticSearch=new Switch(act);act.semanticSearch.setChecked(act.getPreferences(act.MODE_PRIVATE).getBoolean("semantic",true));
        act.semanticSearch.setOnCheckedChangeListener((v,checked)->act.getPreferences(act.MODE_PRIVATE).edit().putBoolean("semantic",checked).apply());
        StudioUi.toggle(clipsGroup,"Buscar por tema","Descarga 135 MB una vez.",act.semanticSearch);
        act.editorialRanking=new Switch(act);act.editorialRanking.setChecked(act.getPreferences(act.MODE_PRIVATE).getBoolean("editorialRanking",false));
        act.editorialRanking.setOnCheckedChangeListener((v,checked)->act.getPreferences(act.MODE_PRIVATE).edit().putBoolean("editorialRanking",checked).apply());

        LinearLayout word=StudioUi.section(act.settingsPage,"Word y folleto","Cómo se escribe la clase.");
        StudioUi.choice(word,"IA del teléfono","Gemma 4 si tu teléfono lo aguanta.",
            new String[]{"Automática","Gemma 4","Ligera"},GemmaWriter.choice(act),i->GemmaWriter.setChoice(act,i));
        StudioUi.item(word,"Redacción con Gemini","…",act::editGemini);
        act.geminiRow=(LinearLayout)word.getChildAt(word.getChildCount()-1);act.paintGemini();
        StudioUi.item(word,"Estilo editorial","…",act::editWritingStyle);
        act.styleRow=(LinearLayout)word.getChildAt(word.getChildCount()-1);act.paintStyleRow();
        StudioUi.item(word,"Diseño del folleto","Logo, fondo, márgenes, hoja y letra.",()->BookletEditor.open(act));

        LinearLayout downloads=StudioUi.section(act.settingsPage,"Descargas",null);
        Switch mobile=new Switch(act);mobile.setChecked(NetworkGate.mobileAllowed(act));
        mobile.setOnCheckedChangeListener((v,checked)->NetworkGate.setMobileAllowed(act,checked));
        StudioUi.toggle(downloads,"Descargar IA con datos móviles","Apagado: las descargas grandes (más de 150 MB) esperan a que tengas Wi-Fi.",mobile);
        StudioUi.item(downloads,"IA descargadas",null,act::manageModels);

        LinearLayout sync=StudioUi.section(act.settingsPage,"Sincronización y respaldo","Tus proyectos en el teléfono y la tablet.");
        // One switch: on = connect (asks for the Google account the first time); off = stop syncing here.
        act.driveSwitch=new Switch(act);act.driveSwitch.setChecked(DriveSync.enabled(act));
        act.driveSwitch.setOnCheckedChangeListener((v,checked)->{
            if(act.paintingSync)return;
            if(checked){act.syncTapped();return;}
            Sheet off=new Sheet(act);off.setTitle("¿Dejar de sincronizar?").setMessage("Tus proyectos se quedan en este aparato y en Drive. Solo dejan de sincronizarse aquí.")
                .setNegativeButton("Cancelar",(d,w)->act.paintSync(null)).setPositiveButton("Dejar de sincronizar",(d,w)->{DriveSync.disable(act);act.paintSync(null);});
            off.setOnCancelListener(d->act.paintSync(null));off.show();});
        StudioUi.toggle(sync,"Sincronizar con Google Drive","…",act.driveSwitch);
        act.syncRow=(LinearLayout)sync.getChildAt(sync.getChildCount()-1);
        act.paintSync(null);
        StudioUi.item(sync,"Respaldar o transferir","Guarda tus proyectos en un archivo o pásalos a otro teléfono.",act::backupMenu);
        // Nothing is lost for good: what sync replaced or deleted, and what you deleted, can be brought back.
        LinearLayout trash=StudioUi.section(act.settingsPage,"Papelera","Lo que borras se guarda aquí 60 días.");
        StudioUi.item(trash,"Abrir la papelera","Recupera un clip, Word o folleto borrado",act::showHistory);
        LinearLayout about=StudioUi.section(act.settingsPage,"Versión","Derashtudio se actualiza solo.");
        StudioUi.item(about,"Buscar actualización","Tienes la versión "+Updater.installedName(act)+".",()->Updater.check(act,true));

        LinearLayout back=StudioUi.back(act,"Proyecto",()->{if(act.working)return;act.autosave();act.backFromClip();});
        act.editPage.addView(back,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout editHead=new LinearLayout(act);editHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView editTitle=new TextView(act);editTitle.setText("Editar clip");editTitle.setTextSize(28);editTitle.setTextColor(StudioUi.TEXT);editTitle.setTypeface(StudioUi.display(act));
        editHead.addView(editTitle,new LinearLayout.LayoutParams(0,-2,1));
        act.undoButton=act.historyButton(R.drawable.ic_undo,"Deshacer",act::undo);act.redoButton=act.historyButton(R.drawable.ic_redo,"Rehacer",act::redo);
        editHead.addView(act.undoButton);editHead.addView(act.redoButton);
        editHead.addView(act.dots(act::editMenu));
        LinearLayout.LayoutParams ehp=new LinearLayout.LayoutParams(-1,-2);ehp.bottomMargin=act.dp(14);act.editPage.addView(editHead,ehp);
        StudioUi.Workspace workspace=new StudioUi.Workspace(act);
        act.editPage.addView(workspace,new LinearLayout.LayoutParams(-1,-2));
        layout=workspace.first;
        FrameLayout frame = new FrameLayout(act);
        int previewHeight=Math.max(act.dp(300),Math.min(act.dp(520),(int)(act.getResources().getDisplayMetrics().heightPixels*.52f)));
        LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(previewHeight*9/16,previewHeight);previewParams.gravity=Gravity.CENTER_HORIZONTAL;
        layout.addView(frame,previewParams);act.previewFrame=frame;
        frame.setBackground(StudioUi.shape(act,Color.BLACK,0,14));frame.setClipToOutline(true);
        // The video takes its share of the space really left (the progress bar or keyboard take some), so the
        // controls under it stay in sight instead of being pushed off the screen.
        final int[] tall={previewHeight};final LinearLayout stageCol=layout;
        Runnable fit=()->{int room=act.scroll.getHeight();int h=room>0?Math.max(act.dp(240),Math.min(previewHeight,(int)(room*(stageCol.getParent() instanceof LinearLayout&&((LinearLayout)stageCol.getParent()).getOrientation()==LinearLayout.HORIZONTAL?.9f:.58f)))):previewHeight;
            int width=Math.min(stageCol.getWidth()>0?stageCol.getWidth():Integer.MAX_VALUE,h*9/16);tall[0]=h;
            if(width>0&&width<Integer.MAX_VALUE&&frame.getLayoutParams().width!=width){frame.getLayoutParams().width=width;frame.getLayoutParams().height=width*16/9;frame.requestLayout();}};
        layout.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fit.run());
        act.scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot)v.post(fit);});
        act.player = new VerticalPreview(act);
        frame.addView(act.player, new FrameLayout.LayoutParams(-1, -1));
        act.overlay = new TextView(act);
        act.overlay.setTextSize(19);
        act.overlay.setGravity(Gravity.CENTER);
        act.overlay.setShadowLayer(3, 1, 1, Color.BLACK);
        // Centered, then moved by its position (−1 bottom … +1 top), exactly like the export.
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        frame.addView(act.overlay, p);
        act.dragVertically(act.overlay,false);
        act.overlay.setElevation(act.dp(4));act.overlay.setPadding(0,0,0,0);
        act.timeline = new SeekBar(act);
        act.timeline.setMax(1);
        act.addControl(layout, act.timeline);act.timeline.setVisibility(android.view.View.GONE);
        act.waveform=new WaveformTrim(act,new WaveformTrim.Listener(){public void seek(double t){if(act.ready&&!act.working){act.player.seekTo((int)(t*1000));act.updateOverlay((int)(t*1000));}}public void trim(double a,double b){act.trimDragging=false;act.applyTrim(a,b);
            act.note("Recorte: "+act.clockFine(a)+" a "+act.clockFine(b)+" · "+String.format(java.util.Locale.US,"%.1f s",b-a));}
            // The Inicio / Fin boxes follow the edge as it moves, and the video shows that exact frame.
            public void moving(double a,double b){act.trimDragging=true;
                boolean startMoved=Math.abs(a-act.seconds(act.start))>0.001;
                if(act.startBox!=null)act.startBox.setText(act.clockFine(a));if(act.endBox!=null)act.endBox.setText(act.clockFine(b));
                if(act.ready&&!act.working){if(act.player.isPlaying())act.player.pause();int at=(int)((startMoved?a:b)*1000);act.player.seekTo(at);act.updateOverlay(at);}}});
        layout.addView(act.waveform,new LinearLayout.LayoutParams(-1,act.dp(96)));act.controls.add(act.waveform);
        act.timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { act.seeking = true; }
            public void onStopTrackingTouch(SeekBar bar) {
                act.seeking = false;
                if (act.ready) act.player.seekTo(bar.getProgress());
            }
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && act.ready) {
                    act.playTime.setText(act.time(value / 1000.0) + " / " + act.time(act.player.getDuration() / 1000.0));
                    act.updateOverlay(value);
                }
            }
        });
        // Transport: clip time on the left, one round play button in the middle.
        LinearLayout transport=new LinearLayout(act);transport.setGravity(Gravity.CENTER_VERTICAL);
        transport.setPadding(0,act.dp(12),0,act.dp(4));
        act.playTime = new TextView(act);act.playTime.setTextSize(13);act.playTime.setTextColor(StudioUi.MUTED);
        act.playTime.setFontFeatureSettings("tnum");
        transport.addView(act.playTime,new LinearLayout.LayoutParams(0,-2,1));
        act.playButton=new TextView(act);act.playButton.setText("▶");act.playButton.setTextSize(20);act.playButton.setGravity(Gravity.CENTER);
        act.playButton.setTextColor(StudioUi.ON_ACCENT);act.playButton.setBackground(StudioUi.shape(act,StudioUi.ACCENT,0,28));
        act.playButton.setContentDescription("Reproducir o pausar");
        act.playButton.setOnClickListener(v->{
            if (!act.ready||act.working) return;
            act.boundedPlayback = true;
            if (act.player.isPlaying()) act.player.pause(); else {if(act.player.getCurrentPosition()<act.seconds(act.start)*1000||act.player.getCurrentPosition()>=act.seconds(act.end)*1000-150){act.player.seekTo((int)(act.seconds(act.start)*1000));act.playGuard=android.os.SystemClock.uptimeMillis()+600;}act.player.start();}
            act.playButton.setText(act.player.isPlaying()?"❚❚":"▶");
            if(act.playIcon!=null)act.playIcon.setVisibility(act.player.isPlaying()?android.view.View.GONE:android.view.View.VISIBLE);
        });
        // Play/pause = tap the video itself. The button stays only as the action behind the tap.
        act.playButton.setVisibility(android.view.View.GONE);act.controls.add(act.playButton);
        transport.removeView(act.playTime);
        act.startBox=act.trimBox("Inicio");act.endBox=act.trimBox("Fin");
        transport.addView((android.view.View)act.startBox.getParent(),new LinearLayout.LayoutParams(0,-2,1));
        act.playTime.setGravity(Gravity.CENTER);transport.addView(act.playTime,new LinearLayout.LayoutParams(0,-2,1));
        transport.addView((android.view.View)act.endBox.getParent(),new LinearLayout.LayoutParams(0,-2,1));
        act.playTime.setTextSize(20);act.playTime.setTextColor(StudioUi.TEXT);act.playTime.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        layout.addView(transport,new LinearLayout.LayoutParams(-1,-2));
        // Fine trim: nudge by a tenth, or set the start/end right where the video is paused.
        LinearLayout nudge=new LinearLayout(act);nudge.setGravity(Gravity.CENTER);nudge.setPadding(0,act.dp(6),0,0);
        nudge.addView(act.nudgeGroup(true),new LinearLayout.LayoutParams(0,-2,1));
        android.view.View gap=new android.view.View(act);nudge.addView(gap,new LinearLayout.LayoutParams(act.dp(12),1));
        nudge.addView(act.nudgeGroup(false),new LinearLayout.LayoutParams(0,-2,1));
        layout.addView(nudge,new LinearLayout.LayoutParams(-1,-2));
        // Speed lives in one place only: the panel that opens under the video from the speed button.
        act.playIcon=new TextView(act);act.playIcon.setText("▶");act.playIcon.setTextSize(26);act.playIcon.setGravity(Gravity.CENTER);act.playIcon.setTextColor(Color.WHITE);
        act.playIcon.setBackground(StudioUi.shape(act,0x88000000,0,36));act.playIcon.setPadding(act.dp(4),0,0,0);
        frame.addView(act.playIcon,new FrameLayout.LayoutParams(act.dp(72),act.dp(72),Gravity.CENTER));
        frame.setOnClickListener(v->act.playButton.performClick());
        // Speed, right on the video: tap it and a glass bar opens under the video to slide 1× – 2×.
        act.speedChip=new TextView(act);act.speedChip.setTextSize(14);act.speedChip.setTextColor(Color.WHITE);act.speedChip.setGravity(Gravity.CENTER);act.speedChip.setSingleLine(true);act.speedChip.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        act.speedChip.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));act.speedChip.setBackground(StudioUi.shape(act,0x99000000,0x66ffffff,16));
        act.speedChip.setPadding(act.dp(12),0,act.dp(12),0);act.speedChip.setContentDescription("Velocidad del video");
        FrameLayout.LayoutParams scp0=new FrameLayout.LayoutParams(-2,act.dp(34),Gravity.TOP|Gravity.END);scp0.topMargin=act.dp(10);scp0.rightMargin=act.dp(10);
        frame.addView(act.speedChip,scp0);
        act.speedChip.setOnClickListener(v->{if(act.working)return;act.toggleSpeedGlass(frame);StudioUi.haptic(v,false);});
        // When the video gets small (keyboard open, small window) the title sat under the speed button:
        // then the button steps aside and comes back when there is room again.
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            boolean small=(b-t)<act.dp(330);
            int want=small?android.view.View.GONE:android.view.View.VISIBLE;
            if(act.speedChip.getVisibility()!=want)act.speedChip.post(()->act.speedChip.setVisibility(want));});
        TextView hint=new TextView(act);hint.setText("Toca el video para reproducir o pausar · arrastra los extremos de la onda para recortar");
        hint.setTextSize(12);hint.setTextColor(StudioUi.MUTED);hint.setGravity(Gravity.CENTER);hint.setPadding(0,act.dp(6),0,act.dp(18));
        hint.setVisibility(android.view.View.GONE);layout.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        TextView export=new TextView(act);export.setText("Exportar MP4");export.setTextSize(17);export.setGravity(Gravity.CENTER);
        export.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        export.setTextColor(StudioUi.ON_ACCENT);export.setBackground(StudioUi.shape(act,StudioUi.ACCENT,0,28));
        export.setOnClickListener(v->{if(!act.working)act.render(false);});StudioUi.pressable(export,true);act.controls.add(export);act.exportButton=export;
        layout.addView(export,new LinearLayout.LayoutParams(-1,act.dp(56)));
        TextView share=new TextView(act);share.setText("Compartir el último MP4");share.setTextSize(15);share.setGravity(Gravity.CENTER);
        share.setTextColor(StudioUi.TEXT);share.setMinHeight(act.dp(48));share.setOnClickListener(v->{if(!act.working)act.shareLastExport();});act.shareButton=share;
        LinearLayout.LayoutParams shp=new LinearLayout.LayoutParams(-1,-2);shp.topMargin=act.dp(4);layout.addView(share,shp);
        LinearLayout trimOptions=act.page(layout);trimOptions.setVisibility(android.view.View.GONE);
        act.label(trimOptions,"Inicio (segundos)");act.start=act.number(trimOptions,"0",true);
        act.label(trimOptions,"Fin (segundos)");act.end=act.number(trimOptions,"60",true);
        layout = workspace.second;
        StudioUi.heading(layout, "Subtítulos");
        final int phraseAt = layout.getChildCount();
        act.caption = StudioUi.edit(act);
        act.caption.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        act.caption.setMinLines(3);
        act.caption.setHint("0 | 3 | Primera frase\n3 | 6 | Segunda frase");
        act.addControl(layout, act.caption);
        act.caption.setVisibility(android.view.View.GONE);
        CaptionEditor.Host captionHost = new CaptionEditor.Host() {
            public List<Captions.Cue> read() { return act.cues(); }
            public void write(List<Captions.Cue> values) {
                act.caption.setText(Captions.serialize(values));
                act.refreshCaptions();
                act.autosave();
            }
            public void seek(double value) {
                if (!act.ready || act.working) return;
                act.boundedPlayback = true;
                act.player.seekTo((int)Math.round((act.seconds(act.start) + value) * 1000));
                act.player.start();
            }
            public double position() {
                return act.ready ? Math.max(0, act.player.getCurrentPosition() / 1000.0 - act.seconds(act.start)) : 0;
            }
            public double duration() { return Math.max(0, act.seconds(act.end) - act.seconds(act.start)); }
            public void error(String message) { act.note(message); }
            public void pause() { if (act.player != null && act.player.isPlaying()) act.player.pause(); }
            public void peek(double value) {
                if (!act.ready || act.working) return;
                if (act.player.isPlaying()) act.player.pause();
                act.player.seekTo((int)Math.round((act.seconds(act.start) + value) * 1000));
                act.updateOverlay((int)Math.round((act.seconds(act.start) + value) * 1000));
            }
        };
        act.editor = new CaptionEditor(act, captionHost);
        act.phraseCard = new PhraseCard(act, captionHost);
        LinearLayout.LayoutParams phraseParams = new LinearLayout.LayoutParams(-1, -2);
        phraseParams.bottomMargin = StudioUi.dp(act, 12);
        layout.addView(act.phraseCard, phraseAt, phraseParams);
        // The strip of phrases over a ruler of seconds: see every phrase and move where each starts and ends.
        act.captionTimeline = new CaptionTimeline(act, captionHost, i -> act.editor.edit(i));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, act.dp(112)); tlp.bottomMargin = act.dp(6);
        layout.addView(act.captionTimeline, phraseAt, tlp);
        TextView tlHint = new TextView(act); tlHint.setText("Toca una frase para verla y corregirla abajo · desliza para ver más");
        tlHint.setTextSize(12); tlHint.setTextColor(StudioUi.MUTED); tlHint.setPadding(act.dp(2), 0, act.dp(2), act.dp(12));
        layout.addView(tlHint, phraseAt + 1);
        LinearLayout captionTools=act.page(layout);
        act.button(captionTools,"Ver la lista de frases",()->act.editor.setVisibility(act.editor.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));
        captionTools.addView(act.editor);act.editor.setVisibility(android.view.View.GONE);
        act.caption.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int before, int count) {
                if (!act.adjustingTrim) { act.trimBase = null; act.trimAsked = false; } // a real edit: trimming starts from here
                if (!act.advanced && act.editor != null) act.refreshCaptions();
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        android.text.TextWatcher intervalWatcher = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (act.editor != null&&!act.adjustingTrim) act.refreshCaptions();
                if(act.waveform!=null&&!act.adjustingTrim)act.waveform.interval(act.seconds(act.start),act.seconds(act.end));
            }
            public void afterTextChanged(android.text.Editable e) {}
        };
        act.start.addTextChangedListener(intervalWatcher);
        act.end.addTextChangedListener(intervalWatcher);
        final int styleAt=layout.getChildCount();
        StudioUi.heading(layout,"Estilo de subtítulos");
        act.presets=new CaptionPresets(act,(mode,tint,family)->{if(act.working)return;act.style.setSelection(mode);act.color.setSelection(tint);act.font.setSelection(family);act.paintFont();act.paintBack();act.updateOverlay(act.player.getCurrentPosition());act.autosave();});
        layout.addView(act.presets);act.controls.add(act.presets);
        act.label(layout,"Color del texto");
        act.colorRow=new CaptionColors.Row(act,v->{if(act.working)return;act.captionColor=v;if(act.player!=null)act.updateOverlay(act.player.getCurrentPosition());act.autosave();});
        layout.addView(act.colorRow);
        // Background of the subtitles, right under the letter color: "Sin fondo" or any color.
        act.label(layout,"Color del fondo");
        LinearLayout backLine=new LinearLayout(act);backLine.setGravity(Gravity.CENTER_VERTICAL);act.backLineView=backLine;
        act.noBackChip=new TextView(act);act.noBackChip.setText("Sin fondo");act.noBackChip.setTextSize(13);act.noBackChip.setGravity(Gravity.CENTER);
        act.noBackChip.setPadding(act.dp(12),0,act.dp(12),0);StudioUi.pressable(act.noBackChip);
        act.noBackChip.setOnClickListener(v->{if(act.working)return;act.look.captionBackground=ClipLook.NO_BACKGROUND;act.paintBack();act.lookChanged();});
        backLine.addView(act.noBackChip,new LinearLayout.LayoutParams(-2,act.dp(36)));
        act.backRow=new CaptionColors.Row(act,v->{if(act.working)return;act.look.captionBackground=0xff000000|(v&0xffffff);act.paintBack();act.lookChanged();});
        LinearLayout.LayoutParams brp=new LinearLayout.LayoutParams(0,-2,1);brp.leftMargin=act.dp(6);backLine.addView(act.backRow,brp);
        layout.addView(backLine,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout advancedStyle=act.page(layout);advancedStyle.setVisibility(android.view.View.GONE);
        LinearLayout styleCard=new LinearLayout(act);styleCard.setOrientation(LinearLayout.VERTICAL);act.styleCardView=styleCard;
        styleCard.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,18));
        LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,-2);scp.topMargin=act.dp(16);
        layout.addView(styleCard,scp);
        StudioUi.item(styleCard,"Ver muestra real",null,()->{if(!act.working)act.render(true);});
        if(styleCard.getChildCount()>0&&!(styleCard.getChildAt(0)instanceof LinearLayout))styleCard.getChildAt(0).setVisibility(android.view.View.GONE);
        layout.removeView(advancedStyle);layout.addView(advancedStyle);
        act.color=act.spinner(advancedStyle,new String[]{"Blanco","Amarillo","Verde","Dorado","Celeste","Rosa"});act.color.setVisibility(android.view.View.GONE);
        act.label(advancedStyle,"Tipografía");act.font=act.spinner(advancedStyle,new String[]{"Sans serif","Condensada","Serif","Extra gruesa"});
        int styleLabel=advancedStyle.getChildCount();
        act.label(advancedStyle,"Estilo");advancedStyle.getChildAt(styleLabel).setVisibility(android.view.View.GONE); // the presets above already choose the style
        act.style=act.spinner(advancedStyle,new String[]{"Clásico","Negrita","Bloque oscuro","Karaoke · palabra destacada","Pop · palabra en bloque"});
        act.style.setSelection(3);act.font.setSelection(3);act.style.setVisibility(android.view.View.GONE);
        act.style.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View v,int index,long id){act.presets.highlight(index);act.paintBack();if(act.ready)act.updateOverlay(act.player.getCurrentPosition());}public void onNothingSelected(android.widget.AdapterView<?> parent){}});
        act.faceTracking=new Switch(act);act.controls.add(act.faceTracking);
        act.faceTracking.setOnCheckedChangeListener((v,on)->{if(!act.restoring)act.handler.post(act::ensureTrack);});
        // Export goes last, after all the editing, full width.
        for(android.view.View v:new android.view.View[]{act.exportButton,act.shareButton}){((android.view.ViewGroup)v.getParent()).removeView(v);}
        TextView ready=new TextView(act);ready.setText("¿Todo listo?");ready.setTextSize(13);ready.setTextColor(StudioUi.MUTED);
        ready.setGravity(Gravity.CENTER);ready.setPadding(0,act.dp(32),0,act.dp(10));act.editPage.addView(ready);
        act.editPage.addView(act.exportButton,new LinearLayout.LayoutParams(-1,act.dp(56)));
        LinearLayout.LayoutParams shp2=new LinearLayout.LayoutParams(-1,-2);shp2.topMargin=act.dp(4);shp2.bottomMargin=act.dp(16);act.editPage.addView(act.shareButton,shp2);
        act.buildEditStage(workspace,back,editHead,styleAt);
        act.refreshCaptions();
        act.showPage(act.homePage);
    }
    /** The one big invitation: soft teal glow, three clip frames, one clear button. */
    android.view.View heroCard(){
        FrameLayout hero=new FrameLayout(act);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{StudioUi.LIGHT?0xffd6f5f1:0xff113a36,StudioUi.SURFACE,StudioUi.SURFACE});
        bg.setCornerRadius(act.dp(24));hero.setBackground(bg);hero.setClipToOutline(true);
        // What the app does: the class (sound) becomes a clip and a written page.
        HeroArt art=new HeroArt(act);
        // Narrow phones or big system text: smaller drawing so it never covers the title.
        float widthDp=act.getResources().getConfiguration().screenWidthDp,font=act.getResources().getConfiguration().fontScale;
        boolean compact=widthDp<380||font>1.15f;
        FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(act.dp(150),act.dp(130),Gravity.END|Gravity.TOP);
        art.setScaleX(compact?0.75f:1f);art.setScaleY(compact?0.75f:1f);art.setPivotX(act.dp(150));art.setPivotY(0);
        ap.topMargin=act.dp(20);ap.rightMargin=act.dp(6);hero.addView(art,ap);
        LinearLayout content=new LinearLayout(act);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(act.dp(20),act.dp(22),act.dp(20),act.dp(20));
        TextView kicker=new TextView(act);kicker.setText("NUEVO PROYECTO");kicker.setTextSize(11);kicker.setLetterSpacing(0.12f);
        kicker.setTextColor(StudioUi.ACCENT);kicker.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));content.addView(kicker);
        TextView t=new TextView(act);t.setText("De una clase\na clips y Word");t.setTextSize(24);t.setTextColor(StudioUi.TEXT);
        t.setTypeface(StudioUi.display(act));t.setPadding(0,act.dp(8),act.dp(compact?100:130),0);t.setLineSpacing(0,1.05f);content.addView(t);
        TextView d=new TextView(act);d.setVisibility(android.view.View.GONE);
        d.setTextSize(14);d.setTextColor(StudioUi.MUTED);d.setPadding(0,act.dp(8),act.dp(120),act.dp(18));content.addView(d);
        TextView go=new TextView(act);go.setText("Empezar  →");go.setTextSize(16);go.setGravity(Gravity.CENTER);
        go.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        go.setTextColor(StudioUi.ON_ACCENT);go.setBackground(StudioUi.shape(act,StudioUi.ACCENT,0,24));go.setPadding(act.dp(22),0,act.dp(22),0);
        LinearLayout.LayoutParams gop=new LinearLayout.LayoutParams(-2,act.dp(48));gop.topMargin=act.dp(18);content.addView(go,gop);
        hero.addView(content,new FrameLayout.LayoutParams(-1,-2));
        hero.setClickable(true);hero.setOnClickListener(v->{if(!act.working)act.showPage(act.createPage);});
        StudioUi.pressable(hero,true);act.controls.add(hero);
        return hero;
    }
    LinearLayout.LayoutParams quickParams(int i){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=act.dp(10);return p;}
    android.view.View quickAction(int icon,String label,Runnable action){
        LinearLayout b=new LinearLayout(act);b.setOrientation(LinearLayout.VERTICAL);b.setGravity(Gravity.CENTER);
        b.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,18));
        android.widget.ImageView i=new android.widget.ImageView(act);i.setImageResource(icon);
        i.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT));b.addView(i,new LinearLayout.LayoutParams(act.dp(22),act.dp(22)));
        TextView t=new TextView(act);t.setText(label);t.setTextSize(13);t.setTextColor(StudioUi.TEXT);t.setPadding(act.dp(4),act.dp(6),act.dp(4),0);
        t.setGravity(Gravity.CENTER);t.setMaxLines(2);b.addView(t,new LinearLayout.LayoutParams(-1,-2));
        b.setPadding(0,act.dp(12),0,act.dp(12));b.setMinimumHeight(act.dp(84));
        b.setClickable(true);b.setContentDescription(label);b.setOnClickListener(v->{if(!act.working)action.run();});
        StudioUi.pressable(b);act.controls.add(b);return b;
    }
    android.view.View stat(String number,String label){
        LinearLayout s=new LinearLayout(act);s.setOrientation(LinearLayout.VERTICAL);s.setPadding(act.dp(16),act.dp(14),act.dp(12),act.dp(14));
        s.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,18));
        TextView n=new TextView(act);n.setText(number);n.setTextSize(24);n.setTextColor(StudioUi.TEXT);n.setTypeface(StudioUi.display(act));s.addView(n);
        TextView l=new TextView(act);l.setText(label);l.setTextSize(12);l.setTextColor(StudioUi.MUTED);s.addView(l);
        return s;
    }
    void applyContentWidth(){
        if(act.scroll==null||act.scroll.getWidth()==0)return;
        android.view.View content=act.scroll.getChildAt(0);
        int max=act.dp(act.activePage==act.editPage?1100:760);
        int side=Math.max(act.dp(16),(act.scroll.getWidth()-max)/2);
        if(content.getPaddingLeft()!=side)content.setPadding(side,content.getPaddingTop(),side,content.getPaddingBottom());
    }
    float contentWidthDp(){
        int w=act.scroll==null||act.scroll.getWidth()==0?act.getResources().getDisplayMetrics().widthPixels:act.scroll.getWidth();
        int side=Math.max(act.dp(16),(w-act.dp(760))/2);
        return (w-2*side)/act.getResources().getDisplayMetrics().density;
    }
}
