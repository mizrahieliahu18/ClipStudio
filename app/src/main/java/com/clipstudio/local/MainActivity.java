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
import androidx.media3.common.util.UnstableApi;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

@UnstableApi
public class MainActivity extends Activity {
    Uri source;
    VerticalPreview player;
    WaveformTrim waveform;
    CaptionPresets presets;
    final ExecutorService waveformWorker=Executors.newSingleThreadExecutor();
    int waveformVersion;
    boolean adjustingTrim;
    Uri lastExportUri;
    EditText start, end, caption, youtube;
    Spinner style, color, model, font;
    TextView status, overlay;
    StudioUi.ProgressPanel progressPanel;
    ScrollView scroll;
    String activeUrl;
    YouTubeEngine.Search searchResult;
    List<Captions.Cue> previewCues = Collections.emptyList();
    boolean working;
    boolean ready;
    final List<android.view.View> controls = new ArrayList<>();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Quick picture grabs (Rehacer clip, elegir persona): never wait behind a long face scan of another clip. */
    final ExecutorService frameWorker = Executors.newSingleThreadExecutor();
    /** Bumped when another video opens: the face scan of the old one stops. */
    volatile int trackGeneration;
    final Handler handler = new Handler(Looper.getMainLooper());
    ExportEngine exporter;
    CaptionEditor editor;
    PhraseCard phraseCard;
    CaptionColors.Row colorRow;
    int captionColor = Color.WHITE;
    SeekBar timeline;
    TextView playTime;
    boolean seeking;
    DraftStore drafts;
    boolean restoring;
    boolean advanced;
    boolean boundedPlayback;
    Switch faceTracking;
    LinearLayout homePage, createPage, resultsPage, editPage, settingsPage, foldersPage, folderPage;
    ProjectFolders.Folder currentFolder;
    EditText projectName;
    LinearLayout resultCards;
    TextView localName, resultSummary;
    Spinner clipCount, clipDuration;
    static final String[] COUNT_LABELS={"2","3","4","6","8","10"};
    static final int[] COUNT_POS={1,2,3,5,7,9};
    static final String[] DURATION_LABELS={"30 s","45 s","1 min","90 s","2 min"};
    static final int[] DURATION_POS={1,2,3,4,5};
    java.util.function.IntConsumer countPills, durationPills;
    static final String[] PICKER_LABELS={"Gemini","IA del teléfono","Rápido"},PICKER_KEYS={"gemini","ia","rapido"};
    String pickerChoice="rapido";
    static int pillFor(int[] positions,int position){int best=0;for(int i=0;i<positions.length;i++)if(Math.abs(positions[i]-position)<Math.abs(positions[best]-position))best=i;return best;}
    void syncPills(){
        if(countPills!=null){clipCount.setSelection(COUNT_POS[pillFor(COUNT_POS,clipCount.getSelectedItemPosition())]);countPills.accept(pillFor(COUNT_POS,clipCount.getSelectedItemPosition()));}
        if(durationPills!=null){clipDuration.setSelection(DURATION_POS[pillFor(DURATION_POS,clipDuration.getSelectedItemPosition())]);durationPills.accept(pillFor(DURATION_POS,clipDuration.getSelectedItemPosition()));}
    }
    Uri automaticLocal;
    TextView jobStatus;
    StudioUi.TabBar tabBar;
    LinearLayout continueRow,jobRow,readyRow,pendingCard,recentStrip,recentHeadRow,syncRow;
    Switch driveSwitch;boolean paintingSync;
    static int restoreSettingsScroll=-1;
    long lastQuietSync;
    LinearLayout geminiRow;

    TextView pendingLabel,recentLabel,playButton,statsLabel,exportButton,shareButton,playIcon,hookOverlay;android.view.View undoButton,redoButton;
    LinearLayout shellRoot,editStage,readyCard;ClipLook look=new ClipLook();EditText hookField;
    java.util.function.IntConsumer capSizePills,titleModePills,titlePosPills,capPosPills,capBgPills;Switch dimSwitch;LinearLayout titleExtras;android.view.View dimView;
    EditText startBox,endBox;
    FrameLayout previewFrame;LinearLayout previewPane;boolean previewFloating;
    LinearLayout statsRow;
    String folderQuery="";
    CaptionStudio captionStudio;
    int shownPartial;
    String lastJobResult=null;
    boolean planBuilt;CheckBox wantClips,wantMp4,wantWord,wantBrief;TextView planAll;Button createButton;
    EditText batchTitle;
    final Runnable jobPoll=new Runnable(){public void run(){refreshJob();handler.postDelayed(this,1000);}};
    Switch editorialRanking;
    LinearLayout activePage;
    String openProjectName;
    String activeTitle = "", activeReason = "", activeGroup = "";
    List<String> generatedNames = new ArrayList<>();
    Switch semanticSearch;
    EditText semanticFocus;
    static final int AUDIO_DELAY_MS = 120;
    long playGuard;
    boolean trimDragging;
    final Runnable stopAtEnd = () -> { if (player != null && ready && boundedPlayback && player.isPlaying()) player.pause(); };
    final Runnable previewLoop = new Runnable() {
        @Override public void run() {
            if (player != null && ready) {
                int position = player.getCurrentPosition();
                int stop = (int)(seconds(end) * 1000);
                // Just pressed play from the end: the player still reports the old spot for a moment (it is jumping
                // back to Inicio); stopping on that stale spot was why play needed a second tap.
                if (boundedPlayback && player.isPlaying() && stop > 0 && android.os.SystemClock.uptimeMillis() > playGuard) {
                    // This loop runs every 100 ms (125 ms of video at 1.25×): the stop is timed to the exact Fin.
                    float speed = look != null && look.speed > 0 ? look.speed : 1f;
                    int left = stop - position;
                    handler.removeCallbacks(stopAtEnd);
                    if (left <= 10) player.pause();
                    else if (left < 100 * speed + 120) handler.postDelayed(stopAtEnd, Math.max(0, (long) ((left - 10) / speed)));
                }
                if (boundedPlayback && !player.isPlaying() && stop > 0 && position > stop) position = stop;
                if (!seeking) timeline.setProgress(position);
                if (previewTrack != null && faceTracking.isChecked())
                {long at = Math.max(0, (long) (position - seconds(start) * 1000)) * 1000L;
                    player.setFocus(previewTrack.xAt(at), previewTrack.yAt(at), look.zoom > 0 ? look.zoom : previewTrack.zoom());}
                if(waveform!=null)waveform.position(position/1000.0);
                // Running clock with tenths, in the same time as the Inicio / Fin boxes: pause and read the exact second.
                playTime.setText(clockFine(position / 1000.0));
                if(playButton!=null)playButton.setText(player.isPlaying()?"❚❚":"▶");
                if(playIcon!=null)playIcon.setVisibility(player.isPlaying()?android.view.View.GONE:android.view.View.VISIBLE);
                if(trimDragging&&(waveform==null||!waveform.dragging()))trimDragging=false;
                if(startBox!=null&&!startBox.hasFocus()&&!trimDragging)startBox.setText(clockFine(seconds(start)));
                if(endBox!=null&&!endBox.hasFocus()&&!trimDragging)endBox.setText(clockFine(seconds(end)));
                // The screen shows the words a little before the speaker is heard (sound comes out later than
                // the player reports); the subtitles wait that moment so they match the voice.
                updateOverlay(player.isPlaying() ? Math.max(0, position - (int) (AUDIO_DELAY_MS * (look != null && look.speed > 0 ? look.speed : 1f))) : position);
                if (phraseCard != null) phraseCard.follow(position / 1000.0 - seconds(start));
                if (captionTimeline != null && activePage == editPage) captionTimeline.follow(position / 1000.0 - seconds(start));
            }
            handler.postDelayed(this, player != null && player.isPlaying() ? 40 : 100);
        }
    };

    @Override public void onCreate(Bundle state) {
        // No Samsung Pass / autofill popups on our text boxes: they are not logins.
        setTheme(R.style.ClipStudioTheme);
        super.onCreate(state);
        StudioUi.applyTheme(this);
        ClassLanguage.current(this);
        if(Onboarding.needed(this))getWindow().getDecorView().post(()->Onboarding.show(this));
        else getWindow().getDecorView().post(()->handleShared(getIntent()));
        getWindow().getDecorView().setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        exporter = new ExportEngine(this);
        drafts = new DraftStore(this);
        buildUi();
        CloudMedia.listen(()->{if(!isDestroyed()){refreshCloudIcons();paintSync(null);}});
        boolean fresh = state == null;
        if (state == null) {
            try { state = drafts.load("autosave"); }
            catch (Exception ignored) {}
        }
        if (state != null) {
            openProjectName=state.getString("openProjectName");
            restore(state);
            // Only on rotation / recreate; opening the app again starts "Nuevo proyecto" empty.
            if(!fresh){automaticLocal=state.getParcelable("wizardLocal");
                if(automaticLocal!=null)localName.setText("Video local seleccionado");}
            clipCount.setSelection(state.getInt("wizardCount",3));clipDuration.setSelection(state.getInt("wizardDuration",3));syncPills();
            int screen=state.getInt("activePage",0);
            if(screen==1)showPage(createPage);else if(screen==2)showPage(editPage);else if(screen==3)showLibrary();else if(screen==4)showPage(settingsPage);
        }
        if (fresh) restoreWizard();
        // Keyboard open on a clip: the video shrinks and the text you are typing stays just above the keyboard.
        shellRoot.getViewTreeObserver().addOnGlobalLayoutListener(()->{
            android.view.WindowInsets in=shellRoot.getRootWindowInsets();if(in==null)return;
            boolean ime=android.os.Build.VERSION.SDK_INT>=30?in.isVisible(android.view.WindowInsets.Type.ime()):in.getSystemWindowInsetBottom()>dp(150);
            if(ime!=keyboardShown){keyboardShown=ime;keyboardChanged(ime);}
        });
        if(restoreSettingsScroll>=0){int y=restoreSettingsScroll;restoreSettingsScroll=-1;showPage(settingsPage);scroll.postDelayed(()->scroll.scrollTo(0,y),80);}
        handler.post(previewLoop);
        handler.post(jobPoll);
        new Thread(() -> YouTubeEngine.updateDaily(getApplicationContext()), "yt-dlp-update").start();
    }

    // Keep the Activity and worker alive on rotation / size changes.
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        scroll.getRootView().requestApplyInsets();
        layoutEditRow();
    }

    void buildUi() {
        scroll = new ScrollView(this);
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->floatPreview());
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(12), dp(16), dp(20));
        layout.setBackgroundColor(StudioUi.BG);
        scroll.addView(layout);
        // On tablets the content keeps a comfortable reading width, centered, instead of stretching.
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol)applyContentWidth();});
        StudioUi.black(this);
        progressPanel = new StudioUi.ProgressPanel(this);
        status = progressPanel.message;
        tabBar = new StudioUi.TabBar(this);
        shellRoot = StudioUi.shell(this, scroll, progressPanel, tabBar);
        progressPanel.onCancel(this::confirmCancel);
        // The mini bar's own button: pause what runs, or pick a stopped job back up.
        progressPanel.onAction(()->{
            if(ProcessingService.running){ProcessingService.pause(this);progressPanel.paused("Pausando… lo avanzado queda guardado",progressPanel.bar.getProgress());progressPanel.cancelVisible(false);}
            else{ProcessingJob pj=ProcessingJob.read(this);if(pj!=null&&pj.pending())try{startProcessing();}catch(Exception e){note(e.getMessage());}}});
        progressPanel.setOnClickListener(v -> {
            if (working) { new Sheet(this).setTitle("¿Cancelar?").setMessage("Se detiene lo que se está haciendo en esta pantalla. Lo guardado no se pierde.")
                    .setNegativeButton("Seguir esperando", null).setPositiveButton("Cancelar", (d, w) -> cancelTask()).show(); return; }
            ProcessingJob pj = ProcessingJob.read(this); if (ProcessingService.running || (pj != null && pj.pending())) jobMenu(); });
        brandMark=StudioUi.wordmark(this, 34);
        // The name, and at its right the bell with how many notices are waiting.
        brandHeader=new LinearLayout(this);brandHeader.setGravity(Gravity.CENTER_VERTICAL);
        brandHeader.addView(brandMark,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout bell=new FrameLayout(this);bell.setContentDescription("Avisos");
        ImageView bellIcon=new ImageView(this);bellIcon.setImageResource(R.drawable.ic_bell);bellIcon.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT));
        bellIcon.setPadding(dp(10),dp(10),dp(10),dp(10));bell.addView(bellIcon,new FrameLayout.LayoutParams(dp(48),dp(48)));
        bellBadge=new TextView(this);bellBadge.setTextSize(11);bellBadge.setTextColor(0xffffffff);bellBadge.setGravity(Gravity.CENTER);
        bellBadge.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));bellBadge.setBackground(StudioUi.shape(this,StudioUi.ALERT,0,10));
        bellBadge.setPadding(dp(5),0,dp(5),0);bellBadge.setMinWidth(dp(20));
        bell.addView(bellBadge,new FrameLayout.LayoutParams(-2,dp(20),Gravity.TOP|Gravity.END));
        bell.setOnClickListener(v->showNotices());StudioUi.pressable(bell);
        brandHeader.addView(bell,new LinearLayout.LayoutParams(dp(52),dp(52)));
        layout.addView(brandHeader);bellView=bell;paintBell();
        String[] sections={"Inicio","Proyectos","Ajustes"};
        int[] icons={R.drawable.ic_tab_home,R.drawable.ic_tab_projects,R.drawable.ic_tab_settings};
        for(int n=0;n<sections.length;n++){
            String item=sections[n];
            android.view.View tab=tabBar.addTab(item,icons[n],()->{if(working)return;autosave();if(item.equals("Inicio"))showPage(homePage);else if(item.equals("Proyectos"))showLibrary();else showPage(settingsPage);});
            controls.add(tab);
        }
        homePage=page(layout);createPage=page(layout);resultsPage=page(layout);editPage=page(layout);settingsPage=page(layout);foldersPage=page(layout);folderPage=page(layout);
        int hour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        TextView greet=new TextView(this);greet.setText(hour<12?"Buenos días":hour<19?"Buenas tardes":"Buenas noches");
        greet.setTextSize(15);greet.setTextColor(StudioUi.MUTED);greet.setPadding(dp(2),dp(8),0,0);homePage.addView(greet);
        TextView homeTitle=new TextView(this);homeTitle.setText("¿Qué preparamos hoy?");homeTitle.setTextSize(30);
        homeTitle.setTextColor(StudioUi.TEXT);homeTitle.setTypeface(StudioUi.display(this));homeTitle.setPadding(0,dp(2),0,dp(20));
        homePage.addView(homeTitle);
        readyCard=new LinearLayout(this);readyCard.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams rcp=new LinearLayout.LayoutParams(-1,-2);rcp.bottomMargin=dp(14);homePage.addView(readyCard,rcp);
        homePage.addView(heroCard(),new LinearLayout.LayoutParams(-1,-2));
        // Quick actions: small, equal, quiet.
        LinearLayout quick=new LinearLayout(this);quick.setPadding(0,dp(12),0,0);quick.setBaselineAligned(false);
        quick.addView(quickAction(R.drawable.ic_clip,"Solo clips",()->{setPlan(true,false,false,false);showPage(createPage);}),quickParams(0));
        quick.addView(quickAction(R.drawable.ic_doc,"Solo Word",this::openEditorial),quickParams(1));
        quick.addView(quickAction(R.drawable.ic_tab_projects,"Proyectos",this::showFolders),quickParams(2));
        homePage.addView(quick,new LinearLayout.LayoutParams(-1,-2));
        // "Pendiente": one quiet group that only appears when something waits for you.
        pendingLabel=homeLabel("Pendiente");homePage.addView(pendingLabel);
        pendingCard=new LinearLayout(this);pendingCard.setOrientation(LinearLayout.VERTICAL);
        pendingCard.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,18));pendingCard.setClipToOutline(true);
        homePage.addView(pendingCard,new LinearLayout.LayoutParams(-1,-2));
        jobRow=StudioUi.row(this,"En pausa",null,this::jobMenu);
        readyRow=StudioUi.row(this,"Clips listos",null,()->{ProcessingJob j=ProcessingJob.read(this);if(j!=null&&!j.clips().isEmpty())showResults(j.clips(),"Se siguen preparando los demás. Ya puedes elegir el estilo.");});
        continueRow=StudioUi.row(this,"Seguir editando",null,()->{if(!working&&source!=null)showPage(editPage);});
        for(LinearLayout r:new LinearLayout[]{jobRow,readyRow,continueRow}){r.setBackground(null);r.setVisibility(android.view.View.GONE);pendingCard.addView(r);}
        controls.add(continueRow);
        statsLabel=homeLabel("Tu biblioteca");homePage.addView(statsLabel);
        statsRow=new LinearLayout(this);homePage.addView(statsRow,new LinearLayout.LayoutParams(-1,-2));
        // Recent projects with their covers.
        LinearLayout recentHead=new LinearLayout(this);recentHead.setGravity(Gravity.BOTTOM);
        recentLabel=homeLabel("Recientes");recentHead.addView(recentLabel,new LinearLayout.LayoutParams(0,-2,1));
        TextView all=new TextView(this);all.setText("Ver todos");all.setTextSize(14);all.setTextColor(StudioUi.ACCENT);
        all.setPadding(dp(8),dp(28),dp(4),dp(10));all.setOnClickListener(v->{if(!working)showFolders();});recentHead.addView(all);
        recentHeadRow=recentHead;homePage.addView(recentHead,new LinearLayout.LayoutParams(-1,-2));
        recentStrip=new LinearLayout(this);recentStrip.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView recentScroll=new android.widget.HorizontalScrollView(this);
        recentScroll.setHorizontalScrollBarEnabled(false);recentScroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        recentScroll.addView(recentStrip);homePage.addView(recentScroll,new LinearLayout.LayoutParams(-1,-2));
        jobStatus=new TextView(this);

        StudioUi.heading(createPage,"Nuevo proyecto");
        createLabel("Nombre del proyecto");
        projectName=StudioUi.edit(this);projectName.setSingleLine(true);projectName.setHint("");
        projectName.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);addControl(createPage,projectName);
        createLabel("Video de la clase");
        // One card, two ways in: paste a YouTube link, or pick a video from the phone.
        LinearLayout videoCard=new LinearLayout(this);videoCard.setOrientation(LinearLayout.VERTICAL);
        videoCard.setBackground(StudioUi.shape(this,StudioUi.SURFACE,StudioUi.BORDER,StudioUi.RADIUS));
        youtube=StudioUi.edit(this);youtube.setSingleLine(true);youtube.setHint("Pega el enlace de YouTube");
        youtube.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        youtube.setTextSize(16);youtube.setTextColor(StudioUi.TEXT);youtube.setHintTextColor(StudioUi.MUTED);youtube.setBackground(null);
        youtube.setPadding(dp(16),0,dp(16),0);
        android.graphics.drawable.Drawable link=getDrawable(R.drawable.ic_link).mutate();link.setTint(StudioUi.ACCENT);link.setBounds(0,0,dp(20),dp(20));
        youtube.setCompoundDrawablesRelative(link,null,null,null);youtube.setCompoundDrawablePadding(dp(12));
        videoCard.addView(youtube,new LinearLayout.LayoutParams(-1,dp(58)));controls.add(youtube);
        LinearLayout orRow=new LinearLayout(this);orRow.setGravity(Gravity.CENTER_VERTICAL);orRow.setPadding(dp(16),0,dp(16),0);
        android.view.View l1=new android.view.View(this);l1.setBackgroundColor(StudioUi.BORDER);orRow.addView(l1,new LinearLayout.LayoutParams(0,1,1));
        TextView o=new TextView(this);o.setText("o");o.setTextSize(12);o.setTextColor(StudioUi.MUTED);o.setPadding(dp(10),0,dp(10),0);orRow.addView(o);
        android.view.View l2=new android.view.View(this);l2.setBackgroundColor(StudioUi.BORDER);orRow.addView(l2,new LinearLayout.LayoutParams(0,1,1));
        videoCard.addView(orRow,new LinearLayout.LayoutParams(-1,dp(20)));
        LinearLayout phone=new LinearLayout(this);phone.setGravity(Gravity.CENTER_VERTICAL);phone.setPadding(dp(16),dp(12),dp(14),dp(14));phone.setMinimumHeight(dp(64));
        android.widget.ImageView pi=new android.widget.ImageView(this);pi.setImageResource(R.drawable.ic_clip);
        pi.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.ACCENT));
        phone.addView(pi,new LinearLayout.LayoutParams(dp(20),dp(20)));
        LinearLayout pt=new LinearLayout(this);pt.setOrientation(LinearLayout.VERTICAL);pt.setPadding(dp(12),0,0,0);
        TextView ptTitle=new TextView(this);ptTitle.setText("Elegir del teléfono");ptTitle.setTextSize(16);ptTitle.setTextColor(StudioUi.TEXT);pt.addView(ptTitle);
        localName=new TextView(this);localName.setTextSize(13);localName.setTextColor(StudioUi.MUTED);localName.setText("Ningún video elegido");pt.addView(localName);
        localName.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){String v=e.toString();localName.setTextColor(v.startsWith("Ningún")||v.startsWith("Origen")?StudioUi.MUTED:StudioUi.ACCENT);}
        });
        phone.addView(pt,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.ImageView chev=new android.widget.ImageView(this);chev.setImageResource(R.drawable.ic_chevron);
        chev.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.MUTED));phone.addView(chev,new LinearLayout.LayoutParams(dp(20),dp(20)));
        phone.setClickable(true);phone.setOnClickListener(v->{if(!working)chooseAutomaticVideo();});StudioUi.pressable(phone);controls.add(phone);
        videoCard.addView(phone,new LinearLayout.LayoutParams(-1,-2));
        android.view.View langLine=new android.view.View(this);langLine.setBackgroundColor(StudioUi.BORDER);videoCard.addView(langLine,new LinearLayout.LayoutParams(-1,1));
        android.view.View langRow=ClassLanguage.row(this);videoCard.addView(langRow);controls.add(langRow);
        LinearLayout.LayoutParams vcp=new LinearLayout.LayoutParams(-1,-2);vcp.bottomMargin=dp(8);createPage.addView(videoCard,vcp);
        youtube.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){if(e.toString().trim().length()>0&&automaticLocal!=null){automaticLocal=null;localName.setText("Ningún video elegido");}
                fetchYoutubeTitle(e.toString());}
        });
        projectName.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){if(!settingName)autoNamed=false;}
        });
        // Hidden spinners keep the saved positions; the visible control is a row of pills.
        clipCount=spinner(createPage,new String[]{"1","2","3","4","5","6","7","8","9","10"});
        clipCount.setSelection(3);clipCount.setVisibility(android.view.View.GONE);
        clipDuration=spinner(createPage,new String[]{"15 segundos","30 segundos","45 segundos","60 segundos","90 segundos","120 segundos","180 segundos"});
        clipDuration.setSelection(3);clipDuration.setVisibility(android.view.View.GONE);
        // What to make with this class: tick any mix; the app does it all in order without asking again.
        LinearLayout plan=StudioUi.section(createPage,"¿Qué quieres hacer con esta clase?",null);
        wantClips=new CheckBox(this);wantMp4=new CheckBox(this);wantWord=new CheckBox(this);wantBrief=new CheckBox(this);
        StudioUi.check(plan,"Clips","Los mejores momentos, en vertical y con subtítulos.",wantClips,false);
        StudioUi.check(plan,"Guardar los clips en MP4","Listos en tu Galería para compartir.",wantMp4,true);
        StudioUi.check(plan,"Word de la clase","La clase completa, escrita y ordenada.",wantWord,false);
        StudioUi.check(plan,"Folleto semanal","Versión para imprimir, con tu diseño.",wantBrief,false);
        // Which saved folleto design this class uses.
        StudioUi.item(plan,"Diseño del folleto","",()->{
            java.util.List<String[]> designs=BookletDesign.list(this);CharSequence[] items=new CharSequence[designs.size()+1];
            int chosen=0;for(int k=0;k<designs.size();k++){items[k]=designs.get(k)[1];if(designs.get(k)[0].equals(chosenDesign()))chosen=k;}
            items[designs.size()]="Editar diseños…";
            new Sheet(this).setTitle("Diseño del folleto").setChoices(designs.size(),chosen).setItems(items,(d,w)->{
                if(w==designs.size()){BookletEditor.open(this);return;}
                getSharedPreferences("wizard",MODE_PRIVATE).edit().putString("design",designs.get(w)[0]).apply();paintPlanDesign();}).show();});
        planDesignRow=(LinearLayout)plan.getChildAt(plan.getChildCount()-1);
        TextView markAll=new TextView(this);markAll.setText("Marcar todo");markAll.setTextSize(15);markAll.setTextColor(StudioUi.ACCENT);
        markAll.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));markAll.setGravity(Gravity.CENTER_VERTICAL);
        markAll.setPadding(dp(16),0,dp(16),0);markAll.setMinHeight(dp(52));
        markAll.setOnClickListener(v->{boolean every=wantClips.isChecked()&&wantMp4.isChecked()&&wantWord.isChecked()&&wantBrief.isChecked();
            for(CheckBox b:new CheckBox[]{wantClips,wantMp4,wantWord,wantBrief})b.setChecked(!every);});
        StudioUi.divider(plan);plan.addView(markAll,new LinearLayout.LayoutParams(-1,-2));planAll=markAll;
        LinearLayout clipsWrap=page(createPage);
        LinearLayout clipsCard=StudioUi.section(clipsWrap,"Clips",null);
        countPills=StudioUi.choice(clipsCard,"Cantidad","Cuántos momentos buscar en la clase.",COUNT_LABELS,pillFor(COUNT_POS,3),
                i->{clipCount.setSelection(COUNT_POS[i]);saveWizard();});
        durationPills=StudioUi.choice(clipsCard,"Duración máxima","Cada clip dura como mucho esto.",DURATION_LABELS,pillFor(DURATION_POS,3),
                i->{clipDuration.setSelection(DURATION_POS[i]);saveWizard();});
        // Who finds the moments. Gemini is the best when there is a key and internet.
        String savedPicker=getSharedPreferences("wizard",MODE_PRIVATE).getString("picker",GeminiWriter.key(this).isEmpty()?"rapido":"gemini");
        pickerChoice=savedPicker;
        StudioUi.choice(clipsCard,"Quién elige los momentos","Gemini: el mejor, con internet. IA del teléfono: sin internet, más lenta. Rápido: por pausas y temas, al instante.",
                PICKER_LABELS,Math.max(0,java.util.Arrays.asList(PICKER_KEYS).indexOf(savedPicker)),
                i->{pickerChoice=PICKER_KEYS[i];getSharedPreferences("wizard",MODE_PRIVATE).edit().putString("picker",pickerChoice).apply();
                    if(i==0&&GeminiWriter.key(this).isEmpty()){note("Para usar Gemini, pon tu clave en Ajustes → Redacción con Gemini.");editGemini();}});
        // Optional extras, in one card like the rest of the screen.
        LinearLayout moreWrap=page(createPage);
        LinearLayout more=StudioUi.section(moreWrap,"Opcional",null);
        semanticFocus=StudioUi.edit(this);semanticFocus.setSingleLine(true);
        StudioUi.fieldRow(more,"Tema de interés","Para que los clips se enfoquen en ese tema.",semanticFocus);
        batchTitle=StudioUi.edit(this);batchTitle.setSingleLine(true);batchTitle.setHint("Si lo dejas vacío: «Conferencia»");
        StudioUi.fieldRow(more,"Título del Word","Aparece arriba del documento y del folleto.",batchTitle);
        StudioUi.item(more,"Edición manual","Elige tú el momento exacto, sin IA.",()->{if(working)return;openProjectName=null;activeTitle="";activeReason="";activeGroup="";if(automaticLocal!=null){loadSource(automaticLocal,null);showPage(editPage);}else chooseVideo();});
        controls.add(semanticFocus);controls.add(batchTitle);
        android.widget.CompoundButton.OnCheckedChangeListener planChanged=(v,checked)->{
            if(v==wantClips&&!checked&&wantMp4.isChecked())wantMp4.setChecked(false);
            if(v==wantMp4&&checked&&!wantClips.isChecked())wantClips.setChecked(true);
            ((android.view.View)wantMp4.getParent()).setAlpha(wantClips.isChecked()?1f:0.45f);
            clipsWrap.setVisibility(wantClips.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
            batchTitle.setVisibility(wantWord.isChecked()||wantBrief.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
            ((android.view.View)batchTitle.getParent()).setVisibility(batchTitle.getVisibility());
            boolean every=wantClips.isChecked()&&wantMp4.isChecked()&&wantWord.isChecked()&&wantBrief.isChecked();
            planAll.setText(every?"Desmarcar todo":"Marcar todo");
            if(createButton!=null)createButton.setText(planLabel());
            paintPlanDesign();
            if(planBuilt)saveWizard();};
        for(CheckBox b:new CheckBox[]{wantClips,wantMp4,wantWord,wantBrief})b.setOnCheckedChangeListener(planChanged);
        Button go=new Button(this);go.setText("Empezar");StudioUi.button(go,true);go.setOnClickListener(v->{if(!working)generateAutomatic();});
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,dp(56));gp.topMargin=dp(20);createPage.addView(go,gp);controls.add(go);createButton=go;
        planFromBits(getSharedPreferences("wizard",MODE_PRIVATE).getInt("plan",15));
        planChanged.onCheckedChanged(wantClips,wantClips.isChecked());planBuilt=true;

        StudioUi.heading(resultsPage,"Tus clips");
        resultSummary=new TextView(this);resultSummary.setTextColor(StudioUi.MUTED);StudioUi.add(resultsPage,resultSummary);
        captionStudio=new CaptionStudio(this,new CaptionStudio.Store(){
            public Bundle load(String name)throws Exception{return drafts.load(name);}
            public void save(String name,Bundle state)throws Exception{drafts.save(name,state);}
        });
        StudioUi.add(resultsPage,captionStudio);captionStudio.setVisibility(android.view.View.GONE);
        button(resultsPage,"Exportar todos los clips · Full HD",this::exportAll);
        resultCards=page(resultsPage);
        button(resultsPage,"Crear otro proyecto",()->showPage(createPage));

        StudioUi.heading(settingsPage,"Ajustes");
        android.content.SharedPreferences writing=getSharedPreferences("writing",MODE_PRIVATE);
        // Hidden: the model spinner keeps the index other code reads; the pills drive it.
        model=spinner(settingsPage,new String[]{"Tiny","Base","Small","Turbo"});model.setVisibility(android.view.View.GONE);
        if(!getPreferences(MODE_PRIVATE).getBoolean("smallDefault",false))getPreferences(MODE_PRIVATE).edit().putInt("model",2).putBoolean("smallDefault",true).apply();
        // Phones with plenty of memory listen with the big model (Máxima): far better for Spanish with Hebrew words.
        if(!getPreferences(MODE_PRIVATE).getBoolean("turboDefault",false)){
            android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();
            ((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
            android.content.SharedPreferences.Editor e=getPreferences(MODE_PRIVATE).edit().putBoolean("turboDefault",true);
            if(mem.totalMem>=7_500_000_000L&&getPreferences(MODE_PRIVATE).getInt("model",2)==2)e.putInt("model",3);
            e.apply();
        }
        model.setSelection(getPreferences(MODE_PRIVATE).getInt("model",2));

        // Order: what people change most first, related things together.
        LinearLayout lookCard=StudioUi.section(settingsPage,"Apariencia",null);
        StudioUi.choice(lookCard,"Tema","Automático sigue a tu teléfono.",new String[]{"Automático","Oscuro","Claro"},StudioUi.appearance(this),
            i->{if(i==StudioUi.appearance(this))return;StudioUi.setAppearance(this,i);
                // Same place in Ajustes after the colors change: remember where we were.
                restoreSettingsScroll=scroll.getScrollY();getWindow().getDecorView().postDelayed(this::recreate,180);});
        Switch haptics=new Switch(this);haptics.setChecked(StudioUi.hapticsOn(this));
        haptics.setOnCheckedChangeListener((v,checked)->{StudioUi.setHaptics(this,checked);if(checked)StudioUi.haptic(v,true);});
        StudioUi.toggle(lookCard,"Vibración al tocar",null,haptics);

        LinearLayout subs=StudioUi.section(settingsPage,"Subtítulos","Cómo se escucha la clase.");
        StudioUi.choice(subs,"Calidad de la transcripción","Máxima: mejor, pero más lenta.",
            new String[]{"Rápida","Normal","Precisa","Máxima"},model.getSelectedItemPosition(),i->{model.setSelection(i);getPreferences(MODE_PRIVATE).edit().putInt("model",i).apply();});
        StudioUi.item(subs,"Diccionario de palabras","Enséñale cómo se escriben tus palabras.",this::editDictionary);

        LinearLayout clipsGroup=StudioUi.section(settingsPage,"Clips","Cómo se eligen los momentos.");
        semanticSearch=new Switch(this);semanticSearch.setChecked(getPreferences(MODE_PRIVATE).getBoolean("semantic",true));
        semanticSearch.setOnCheckedChangeListener((v,checked)->getPreferences(MODE_PRIVATE).edit().putBoolean("semantic",checked).apply());
        StudioUi.toggle(clipsGroup,"Buscar por tema","Descarga 135 MB una vez.",semanticSearch);
        editorialRanking=new Switch(this);editorialRanking.setChecked(getPreferences(MODE_PRIVATE).getBoolean("editorialRanking",false));
        editorialRanking.setOnCheckedChangeListener((v,checked)->getPreferences(MODE_PRIVATE).edit().putBoolean("editorialRanking",checked).apply());

        LinearLayout word=StudioUi.section(settingsPage,"Word y folleto","Cómo se escribe la clase.");
        StudioUi.choice(word,"IA del teléfono","Gemma 4 si tu teléfono lo aguanta.",
            new String[]{"Automática","Gemma 4","Ligera"},GemmaWriter.choice(this),i->GemmaWriter.setChoice(this,i));
        StudioUi.item(word,"Redacción con Gemini","…",this::editGemini);
        geminiRow=(LinearLayout)word.getChildAt(word.getChildCount()-1);paintGemini();
        StudioUi.item(word,"Estilo de redacción","…",this::editWritingStyle);
        styleRow=(LinearLayout)word.getChildAt(word.getChildCount()-1);paintStyleRow();
        StudioUi.item(word,"Diseño del folleto","Logo, fondo, márgenes, hoja y letra.",()->BookletEditor.open(this));

        LinearLayout downloads=StudioUi.section(settingsPage,"Descargas",null);
        Switch mobile=new Switch(this);mobile.setChecked(NetworkGate.mobileAllowed(this));
        mobile.setOnCheckedChangeListener((v,checked)->NetworkGate.setMobileAllowed(this,checked));
        StudioUi.toggle(downloads,"Descargar IA con datos móviles","Apagado: las descargas grandes (más de 150 MB) esperan a que tengas Wi-Fi.",mobile);
        StudioUi.item(downloads,"IA descargadas",null,this::manageModels);

        LinearLayout sync=StudioUi.section(settingsPage,"Sincronización y respaldo","Tus proyectos en el teléfono y la tablet.");
        // One switch: on = connect (asks for the Google account the first time); off = stop syncing here.
        driveSwitch=new Switch(this);driveSwitch.setChecked(DriveSync.enabled(this));
        driveSwitch.setOnCheckedChangeListener((v,checked)->{
            if(paintingSync)return;
            if(checked){syncTapped();return;}
            Sheet off=new Sheet(this);off.setTitle("¿Dejar de sincronizar?").setMessage("Tus proyectos se quedan en este aparato y en Drive. Solo dejan de sincronizarse aquí.")
                .setNegativeButton("Cancelar",(d,w)->paintSync(null)).setPositiveButton("Dejar de sincronizar",(d,w)->{DriveSync.disable(this);paintSync(null);});
            off.setOnCancelListener(d->paintSync(null));off.show();});
        StudioUi.toggle(sync,"Sincronizar con Google Drive","…",driveSwitch);
        syncRow=(LinearLayout)sync.getChildAt(sync.getChildCount()-1);
        paintSync(null);
        StudioUi.item(sync,"Respaldar o transferir","Guarda tus proyectos en un archivo o pásalos a otro teléfono.",this::backupMenu);
        // Nothing is lost for good: what sync replaced or deleted, and what you deleted, can be brought back.
        LinearLayout trash=StudioUi.section(settingsPage,"Papelera y versiones","Clips, Word, folletos y proyectos borrados o reemplazados por la sincronización (60 días).");
        StudioUi.item(trash,"Ver y recuperar","Toca uno para volverlo a poner",this::showHistory);
        LinearLayout about=StudioUi.section(settingsPage,"Versión","Derashtudio se actualiza solo.");
        StudioUi.item(about,"Buscar actualización","Tienes la versión "+Updater.installedName(this)+".",()->Updater.check(this,true));

        LinearLayout back=StudioUi.back(this,"Proyecto",()->{if(working)return;autosave();backFromClip();});
        editPage.addView(back,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout editHead=new LinearLayout(this);editHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView editTitle=new TextView(this);editTitle.setText("Editar clip");editTitle.setTextSize(28);editTitle.setTextColor(StudioUi.TEXT);editTitle.setTypeface(StudioUi.display(this));
        editHead.addView(editTitle,new LinearLayout.LayoutParams(0,-2,1));
        undoButton=historyButton(R.drawable.ic_undo,"Deshacer",this::undo);redoButton=historyButton(R.drawable.ic_redo,"Rehacer",this::redo);
        editHead.addView(undoButton);editHead.addView(redoButton);
        editHead.addView(dots(this::editMenu));
        LinearLayout.LayoutParams ehp=new LinearLayout.LayoutParams(-1,-2);ehp.bottomMargin=dp(14);editPage.addView(editHead,ehp);
        StudioUi.Workspace workspace=new StudioUi.Workspace(this);
        editPage.addView(workspace,new LinearLayout.LayoutParams(-1,-2));
        layout=workspace.first;
        FrameLayout frame = new FrameLayout(this);
        int previewHeight=Math.max(dp(300),Math.min(dp(520),(int)(getResources().getDisplayMetrics().heightPixels*.52f)));
        LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(previewHeight*9/16,previewHeight);previewParams.gravity=Gravity.CENTER_HORIZONTAL;
        layout.addView(frame,previewParams);previewFrame=frame;
        frame.setBackground(StudioUi.shape(this,Color.BLACK,0,14));frame.setClipToOutline(true);
        layout.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{int width=Math.min(r-l,previewHeight*9/16);if(width>0&&frame.getLayoutParams().width!=width){frame.getLayoutParams().width=width;frame.getLayoutParams().height=width*16/9;frame.requestLayout();}});
        player = new VerticalPreview(this);
        frame.addView(player, new FrameLayout.LayoutParams(-1, -1));
        overlay = new TextView(this);
        overlay.setTextSize(19);
        overlay.setGravity(Gravity.CENTER);
        overlay.setShadowLayer(3, 1, 1, Color.BLACK);
        // Centered, then moved by its position (−1 bottom … +1 top), exactly like the export.
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        frame.addView(overlay, p);
        dragVertically(overlay,false);
        overlay.setElevation(dp(4));overlay.setPadding(0,0,0,0);
        timeline = new SeekBar(this);
        timeline.setMax(1);
        addControl(layout, timeline);timeline.setVisibility(android.view.View.GONE);
        waveform=new WaveformTrim(this,new WaveformTrim.Listener(){public void seek(double t){if(ready&&!working){player.seekTo((int)(t*1000));updateOverlay((int)(t*1000));}}public void trim(double a,double b){trimDragging=false;applyTrim(a,b);
            note("Recorte: "+clockFine(a)+" a "+clockFine(b)+" · "+String.format(java.util.Locale.US,"%.1f s",b-a));}
            // The Inicio / Fin boxes follow the edge as it moves, and the video shows that exact frame.
            public void moving(double a,double b){trimDragging=true;
                boolean startMoved=Math.abs(a-seconds(start))>0.001;
                if(startBox!=null)startBox.setText(clockFine(a));if(endBox!=null)endBox.setText(clockFine(b));
                if(ready&&!working){if(player.isPlaying())player.pause();int at=(int)((startMoved?a:b)*1000);player.seekTo(at);updateOverlay(at);}}});
        layout.addView(waveform,new LinearLayout.LayoutParams(-1,dp(96)));controls.add(waveform);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { seeking = true; }
            public void onStopTrackingTouch(SeekBar bar) {
                seeking = false;
                if (ready) player.seekTo(bar.getProgress());
            }
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && ready) {
                    playTime.setText(time(value / 1000.0) + " / " + time(player.getDuration() / 1000.0));
                    updateOverlay(value);
                }
            }
        });
        // Transport: clip time on the left, one round play button in the middle.
        LinearLayout transport=new LinearLayout(this);transport.setGravity(Gravity.CENTER_VERTICAL);
        transport.setPadding(0,dp(12),0,dp(4));
        playTime = new TextView(this);playTime.setTextSize(13);playTime.setTextColor(StudioUi.MUTED);
        playTime.setFontFeatureSettings("tnum");
        transport.addView(playTime,new LinearLayout.LayoutParams(0,-2,1));
        playButton=new TextView(this);playButton.setText("▶");playButton.setTextSize(20);playButton.setGravity(Gravity.CENTER);
        playButton.setTextColor(StudioUi.ON_ACCENT);playButton.setBackground(StudioUi.shape(this,StudioUi.ACCENT,0,28));
        playButton.setContentDescription("Reproducir o pausar");
        playButton.setOnClickListener(v->{
            if (!ready||working) return;
            boundedPlayback = true;
            if (player.isPlaying()) player.pause(); else {if(player.getCurrentPosition()<seconds(start)*1000||player.getCurrentPosition()>=seconds(end)*1000-150){player.seekTo((int)(seconds(start)*1000));playGuard=android.os.SystemClock.uptimeMillis()+600;}player.start();}
            playButton.setText(player.isPlaying()?"❚❚":"▶");
            if(playIcon!=null)playIcon.setVisibility(player.isPlaying()?android.view.View.GONE:android.view.View.VISIBLE);
        });
        // Play/pause = tap the video itself. The button stays only as the action behind the tap.
        playButton.setVisibility(android.view.View.GONE);controls.add(playButton);
        transport.removeView(playTime);
        startBox=trimBox("Inicio");endBox=trimBox("Fin");
        transport.addView((android.view.View)startBox.getParent(),new LinearLayout.LayoutParams(0,-2,1));
        playTime.setGravity(Gravity.CENTER);transport.addView(playTime,new LinearLayout.LayoutParams(0,-2,1));
        transport.addView((android.view.View)endBox.getParent(),new LinearLayout.LayoutParams(0,-2,1));
        playTime.setTextSize(20);playTime.setTextColor(StudioUi.TEXT);playTime.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        layout.addView(transport,new LinearLayout.LayoutParams(-1,-2));
        // Fine trim: nudge by a tenth, or set the start/end right where the video is paused.
        LinearLayout nudge=new LinearLayout(this);nudge.setGravity(Gravity.CENTER);nudge.setPadding(0,dp(6),0,0);
        nudge.addView(nudgeGroup(true),new LinearLayout.LayoutParams(0,-2,1));
        android.view.View gap=new android.view.View(this);nudge.addView(gap,new LinearLayout.LayoutParams(dp(12),1));
        nudge.addView(nudgeGroup(false),new LinearLayout.LayoutParams(0,-2,1));
        layout.addView(nudge,new LinearLayout.LayoutParams(-1,-2));
        // Speed lives in one place only: the panel that opens under the video from the speed button.
        playIcon=new TextView(this);playIcon.setText("▶");playIcon.setTextSize(26);playIcon.setGravity(Gravity.CENTER);playIcon.setTextColor(Color.WHITE);
        playIcon.setBackground(StudioUi.shape(this,0x88000000,0,36));playIcon.setPadding(dp(4),0,0,0);
        frame.addView(playIcon,new FrameLayout.LayoutParams(dp(72),dp(72),Gravity.CENTER));
        frame.setOnClickListener(v->playButton.performClick());
        // Speed, right on the video: tap it and a glass bar opens under the video to slide 1× – 2×.
        speedChip=new TextView(this);speedChip.setTextSize(14);speedChip.setTextColor(Color.WHITE);speedChip.setGravity(Gravity.CENTER);speedChip.setSingleLine(true);speedChip.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        speedChip.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));speedChip.setBackground(StudioUi.shape(this,0x99000000,0x66ffffff,16));
        speedChip.setPadding(dp(12),0,dp(12),0);speedChip.setContentDescription("Velocidad del video");
        FrameLayout.LayoutParams scp0=new FrameLayout.LayoutParams(-2,dp(34),Gravity.TOP|Gravity.END);scp0.topMargin=dp(10);scp0.rightMargin=dp(10);
        frame.addView(speedChip,scp0);
        speedChip.setOnClickListener(v->{if(working)return;toggleSpeedGlass(frame);StudioUi.haptic(v,false);});
        TextView hint=new TextView(this);hint.setText("Toca el video para reproducir o pausar · arrastra los extremos de la onda para recortar");
        hint.setTextSize(12);hint.setTextColor(StudioUi.MUTED);hint.setGravity(Gravity.CENTER);hint.setPadding(0,dp(6),0,dp(18));
        hint.setVisibility(android.view.View.GONE);layout.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        TextView export=new TextView(this);export.setText("Exportar MP4");export.setTextSize(17);export.setGravity(Gravity.CENTER);
        export.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        export.setTextColor(StudioUi.ON_ACCENT);export.setBackground(StudioUi.shape(this,StudioUi.ACCENT,0,28));
        export.setOnClickListener(v->{if(!working)render(false);});StudioUi.pressable(export,true);controls.add(export);exportButton=export;
        layout.addView(export,new LinearLayout.LayoutParams(-1,dp(56)));
        TextView share=new TextView(this);share.setText("Compartir el último MP4");share.setTextSize(15);share.setGravity(Gravity.CENTER);
        share.setTextColor(StudioUi.TEXT);share.setMinHeight(dp(48));share.setOnClickListener(v->{if(!working)shareLastExport();});shareButton=share;
        LinearLayout.LayoutParams shp=new LinearLayout.LayoutParams(-1,-2);shp.topMargin=dp(4);layout.addView(share,shp);
        LinearLayout trimOptions=page(layout);trimOptions.setVisibility(android.view.View.GONE);
        label(trimOptions,"Inicio (segundos)");start=number(trimOptions,"0",true);
        label(trimOptions,"Fin (segundos)");end=number(trimOptions,"60",true);
        layout = workspace.second;
        StudioUi.heading(layout, "Subtítulos");
        final int phraseAt = layout.getChildCount();
        caption = StudioUi.edit(this);
        caption.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        caption.setMinLines(3);
        caption.setHint("0 | 3 | Primera frase\n3 | 6 | Segunda frase");
        addControl(layout, caption);
        caption.setVisibility(android.view.View.GONE);
        CaptionEditor.Host captionHost = new CaptionEditor.Host() {
            public List<Captions.Cue> read() { return cues(); }
            public void write(List<Captions.Cue> values) {
                caption.setText(Captions.serialize(values));
                refreshCaptions();
                autosave();
            }
            public void seek(double value) {
                if (!ready || working) return;
                boundedPlayback = true;
                player.seekTo((int)Math.round((seconds(start) + value) * 1000));
                player.start();
            }
            public double position() {
                return ready ? Math.max(0, player.getCurrentPosition() / 1000.0 - seconds(start)) : 0;
            }
            public double duration() { return Math.max(0, seconds(end) - seconds(start)); }
            public void error(String message) { note(message); }
            public void pause() { if (player != null && player.isPlaying()) player.pause(); }
            public void peek(double value) {
                if (!ready || working) return;
                if (player.isPlaying()) player.pause();
                player.seekTo((int)Math.round((seconds(start) + value) * 1000));
                updateOverlay((int)Math.round((seconds(start) + value) * 1000));
            }
        };
        editor = new CaptionEditor(this, captionHost);
        phraseCard = new PhraseCard(this, captionHost);
        LinearLayout.LayoutParams phraseParams = new LinearLayout.LayoutParams(-1, -2);
        phraseParams.bottomMargin = StudioUi.dp(this, 12);
        layout.addView(phraseCard, phraseAt, phraseParams);
        // The strip of phrases over a ruler of seconds: see every phrase and move where each starts and ends.
        captionTimeline = new CaptionTimeline(this, captionHost, i -> editor.edit(i));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(112)); tlp.bottomMargin = dp(6);
        layout.addView(captionTimeline, phraseAt, tlp);
        TextView tlHint = new TextView(this); tlHint.setText("Toca una frase para verla y corregirla abajo · desliza para ver más");
        tlHint.setTextSize(12); tlHint.setTextColor(StudioUi.MUTED); tlHint.setPadding(dp(2), 0, dp(2), dp(12));
        layout.addView(tlHint, phraseAt + 1);
        LinearLayout captionTools=page(layout);
        button(captionTools,"Ver la lista de frases",()->editor.setVisibility(editor.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));
        captionTools.addView(editor);editor.setVisibility(android.view.View.GONE);
        caption.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int before, int count) {
                if (!adjustingTrim) { trimBase = null; trimAsked = false; } // a real edit: trimming starts from here
                if (!advanced && editor != null) refreshCaptions();
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        android.text.TextWatcher intervalWatcher = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (editor != null&&!adjustingTrim) refreshCaptions();
                if(waveform!=null&&!adjustingTrim)waveform.interval(seconds(start),seconds(end));
            }
            public void afterTextChanged(android.text.Editable e) {}
        };
        start.addTextChangedListener(intervalWatcher);
        end.addTextChangedListener(intervalWatcher);
        final int styleAt=layout.getChildCount();
        StudioUi.heading(layout,"Estilo de subtítulos");
        presets=new CaptionPresets(this,(mode,tint,family)->{if(working)return;style.setSelection(mode);color.setSelection(tint);font.setSelection(family);paintFont();paintBack();updateOverlay(player.getCurrentPosition());autosave();});
        layout.addView(presets);controls.add(presets);
        label(layout,"Color del texto");
        colorRow=new CaptionColors.Row(this,v->{if(working)return;captionColor=v;if(player!=null)updateOverlay(player.getCurrentPosition());autosave();});
        layout.addView(colorRow);
        // Background of the subtitles, right under the letter color: "Sin fondo" or any color.
        label(layout,"Color del fondo");
        LinearLayout backLine=new LinearLayout(this);backLine.setGravity(Gravity.CENTER_VERTICAL);backLineView=backLine;
        noBackChip=new TextView(this);noBackChip.setText("Sin fondo");noBackChip.setTextSize(13);noBackChip.setGravity(Gravity.CENTER);
        noBackChip.setPadding(dp(12),0,dp(12),0);StudioUi.pressable(noBackChip);
        noBackChip.setOnClickListener(v->{if(working)return;look.captionBackground=ClipLook.NO_BACKGROUND;paintBack();lookChanged();});
        backLine.addView(noBackChip,new LinearLayout.LayoutParams(-2,dp(36)));
        backRow=new CaptionColors.Row(this,v->{if(working)return;look.captionBackground=0xff000000|(v&0xffffff);paintBack();lookChanged();});
        LinearLayout.LayoutParams brp=new LinearLayout.LayoutParams(0,-2,1);brp.leftMargin=dp(6);backLine.addView(backRow,brp);
        layout.addView(backLine,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout advancedStyle=page(layout);advancedStyle.setVisibility(android.view.View.GONE);
        LinearLayout styleCard=new LinearLayout(this);styleCard.setOrientation(LinearLayout.VERTICAL);styleCardView=styleCard;
        styleCard.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,18));
        LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,-2);scp.topMargin=dp(16);
        layout.addView(styleCard,scp);
        StudioUi.item(styleCard,"Ver muestra real",null,()->{if(!working)render(true);});
        if(styleCard.getChildCount()>0&&!(styleCard.getChildAt(0)instanceof LinearLayout))styleCard.getChildAt(0).setVisibility(android.view.View.GONE);
        layout.removeView(advancedStyle);layout.addView(advancedStyle);
        color=spinner(advancedStyle,new String[]{"Blanco","Amarillo","Verde","Dorado","Celeste","Rosa"});color.setVisibility(android.view.View.GONE);
        label(advancedStyle,"Tipografía");font=spinner(advancedStyle,new String[]{"Sans serif","Condensada","Serif","Extra gruesa"});
        int styleLabel=advancedStyle.getChildCount();
        label(advancedStyle,"Estilo");advancedStyle.getChildAt(styleLabel).setVisibility(android.view.View.GONE); // the presets above already choose the style
        style=spinner(advancedStyle,new String[]{"Clásico","Negrita","Bloque oscuro","Karaoke · palabra destacada","Pop · palabra en bloque"});
        style.setSelection(3);font.setSelection(3);style.setVisibility(android.view.View.GONE);
        style.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View v,int index,long id){presets.highlight(index);paintBack();if(ready)updateOverlay(player.getCurrentPosition());}public void onNothingSelected(android.widget.AdapterView<?> parent){}});
        faceTracking=new Switch(this);controls.add(faceTracking);
        faceTracking.setOnCheckedChangeListener((v,on)->{if(!restoring)handler.post(this::ensureTrack);});
        // Export goes last, after all the editing, full width.
        for(android.view.View v:new android.view.View[]{exportButton,shareButton}){((android.view.ViewGroup)v.getParent()).removeView(v);}
        TextView ready=new TextView(this);ready.setText("¿Todo listo?");ready.setTextSize(13);ready.setTextColor(StudioUi.MUTED);
        ready.setGravity(Gravity.CENTER);ready.setPadding(0,dp(32),0,dp(10));editPage.addView(ready);
        editPage.addView(exportButton,new LinearLayout.LayoutParams(-1,dp(56)));
        LinearLayout.LayoutParams shp2=new LinearLayout.LayoutParams(-1,-2);shp2.topMargin=dp(4);shp2.bottomMargin=dp(16);editPage.addView(shareButton,shp2);
        buildEditStage(workspace,back,editHead,styleAt);
        refreshCaptions();
        showPage(homePage);
    }

    LinearLayout page(LinearLayout parent) {
        LinearLayout child=new LinearLayout(this);child.setOrientation(LinearLayout.VERTICAL);
        parent.addView(child,new LinearLayout.LayoutParams(-1,-2));return child;
    }
    void showPage(LinearLayout target) {
        if(activePage==createPage&&target!=createPage&&!skipDraftAsk&&!working&&createDirty()){
            askDraft(()->{skipDraftAsk=true;showPage(target);skipDraftAsk=false;});return;}
        LinearLayout[] order={homePage,createPage,foldersPage,folderPage,resultsPage,editPage,settingsPage};
        int from=Arrays.asList(order).indexOf(activePage),to=Arrays.asList(order).indexOf(target);
        boolean changed=activePage!=target;
        activePage=target;
        for(LinearLayout p:order)
            if(p!=null)p.setVisibility(p==target?android.view.View.VISIBLE:android.view.View.GONE);
        if(changed&&target!=null)StudioUi.enter(target,from<0||to>=from);
        if(tabBar!=null)tabBar.select(target==homePage||target==createPage?0:target==resultsPage||target==foldersPage||target==folderPage||target==editPage?1:target==settingsPage?2:-1);
        if(continueRow!=null){continueRow.setVisibility(source!=null&&target==homePage?android.view.View.VISIBLE:android.view.View.GONE);
            StudioUi.rowDetail(continueRow,activeTitle==null||activeTitle.isEmpty()?"Último clip abierto":activeTitle);refreshPending();}
        if(target==homePage)refreshRecent();
        if(editStage!=null)editStage.setVisibility(target==editPage?android.view.View.VISIBLE:android.view.View.GONE);
        if(brandHeader!=null)brandHeader.setVisibility(target==editPage?android.view.View.GONE:android.view.View.VISIBLE);
        if(bellView!=null){bellView.setVisibility(target==homePage?android.view.View.VISIBLE:android.view.View.INVISIBLE);paintBell();}
        if(target!=editPage&&player!=null)player.pause();
        if(target!=resultsPage&&captionStudio!=null)captionStudio.stop();
        if(target==editPage&&ready)loadWaveform();
        scroll.post(()->scroll.scrollTo(0,0));
        applyContentWidth();
        floatPreview();
    }
    void paintReady(ProcessingJob j){jobs.paintReady(j);}
    void paintBell(){jobs.paintBell();}
    void showNotices(){jobs.showNotices();}
    void showHistory(){TrashSheet.show(this,()->{quietSync(true);showFolders();});}

    void openJob(org.json.JSONObject d){jobs.openJob(d);}

    /** The one big invitation: soft teal glow, three clip frames, one clear button. */
    android.view.View heroCard(){
        FrameLayout hero=new FrameLayout(this);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{StudioUi.LIGHT?0xffd6f5f1:0xff113a36,StudioUi.SURFACE,StudioUi.SURFACE});
        bg.setCornerRadius(dp(24));hero.setBackground(bg);hero.setClipToOutline(true);
        // What the app does: the class (sound) becomes a clip and a written page.
        HeroArt art=new HeroArt(this);
        // Narrow phones or big system text: smaller drawing so it never covers the title.
        float widthDp=getResources().getConfiguration().screenWidthDp,font=getResources().getConfiguration().fontScale;
        boolean compact=widthDp<380||font>1.15f;
        FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(dp(150),dp(130),Gravity.END|Gravity.TOP);
        art.setScaleX(compact?0.75f:1f);art.setScaleY(compact?0.75f:1f);art.setPivotX(dp(150));art.setPivotY(0);
        ap.topMargin=dp(20);ap.rightMargin=dp(6);hero.addView(art,ap);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(22),dp(20),dp(20));
        TextView kicker=new TextView(this);kicker.setText("NUEVO PROYECTO");kicker.setTextSize(11);kicker.setLetterSpacing(0.12f);
        kicker.setTextColor(StudioUi.ACCENT);kicker.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));content.addView(kicker);
        TextView t=new TextView(this);t.setText("De una clase\na clips y Word");t.setTextSize(24);t.setTextColor(StudioUi.TEXT);
        t.setTypeface(StudioUi.display(this));t.setPadding(0,dp(8),dp(compact?100:130),0);t.setLineSpacing(0,1.05f);content.addView(t);
        TextView d=new TextView(this);d.setVisibility(android.view.View.GONE);
        d.setTextSize(14);d.setTextColor(StudioUi.MUTED);d.setPadding(0,dp(8),dp(120),dp(18));content.addView(d);
        TextView go=new TextView(this);go.setText("Empezar  →");go.setTextSize(16);go.setGravity(Gravity.CENTER);
        go.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        go.setTextColor(StudioUi.ON_ACCENT);go.setBackground(StudioUi.shape(this,StudioUi.ACCENT,0,24));go.setPadding(dp(22),0,dp(22),0);
        LinearLayout.LayoutParams gop=new LinearLayout.LayoutParams(-2,dp(48));gop.topMargin=dp(18);content.addView(go,gop);
        hero.addView(content,new FrameLayout.LayoutParams(-1,-2));
        hero.setClickable(true);hero.setOnClickListener(v->{if(!working)showPage(createPage);});
        StudioUi.pressable(hero,true);controls.add(hero);
        return hero;
    }
    LinearLayout.LayoutParams quickParams(int i){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(10);return p;}
    android.view.View quickAction(int icon,String label,Runnable action){
        LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.VERTICAL);b.setGravity(Gravity.CENTER);
        b.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,18));
        android.widget.ImageView i=new android.widget.ImageView(this);i.setImageResource(icon);
        i.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT));b.addView(i,new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView t=new TextView(this);t.setText(label);t.setTextSize(13);t.setTextColor(StudioUi.TEXT);t.setPadding(dp(4),dp(6),dp(4),0);
        t.setGravity(Gravity.CENTER);t.setMaxLines(2);b.addView(t,new LinearLayout.LayoutParams(-1,-2));
        b.setPadding(0,dp(12),0,dp(12));b.setMinimumHeight(dp(84));
        b.setClickable(true);b.setContentDescription(label);b.setOnClickListener(v->{if(!working)action.run();});
        StudioUi.pressable(b);controls.add(b);return b;
    }
    android.view.View stat(String number,String label){
        LinearLayout s=new LinearLayout(this);s.setOrientation(LinearLayout.VERTICAL);s.setPadding(dp(16),dp(14),dp(12),dp(14));
        s.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,18));
        TextView n=new TextView(this);n.setText(number);n.setTextSize(24);n.setTextColor(StudioUi.TEXT);n.setTypeface(StudioUi.display(this));s.addView(n);
        TextView l=new TextView(this);l.setText(label);l.setTextSize(12);l.setTextColor(StudioUi.MUTED);s.addView(l);
        return s;
    }

    // ---------- Nuevo proyecto: name from YouTube, drafts ----------
    boolean settingName,autoNamed,skipDraftAsk;String editingDraftId,titleFor;
    void fetchYoutubeTitle(String url){home.fetchYoutubeTitle(url);}
    boolean createDirty(){return home.createDirty();}
    void clearCreateForm(){home.clearCreateForm();}
    void saveCreateDraft(){home.saveCreateDraft();}
    void openCreateDraft(org.json.JSONObject d){home.openCreateDraft(d);}
    void askDraft(Runnable go){home.askDraft(go);}

    void createLabel(String text){home.createLabel(text);}

    LinearLayout.LayoutParams tileParams(boolean left){return home.tileParams(left);}
    TextView homeLabel(String text){return home.homeLabel(text);}
    LinearLayout homeTile(int icon,String title,String subtitle,Runnable action){return home.homeTile(icon,title,subtitle,action);}
    void refreshPending(){home.refreshPending();}
    void refreshRecent(){home.refreshRecent();}

    void actionCard(LinearLayout parent,String title,String subtitle,boolean primary,Runnable action){home.actionCard(parent,title,subtitle,primary,action);}
    LinearLayout planDesignRow;
    String chosenDesign(){return home.chosenDesign();}
    void paintPlanDesign(){home.paintPlanDesign();}
    int planBits(){return home.planBits();}
    void planFromBits(int b){home.planFromBits(b);}
    void setPlan(boolean clips,boolean mp4,boolean word,boolean brief){home.setPlan(clips,mp4,word,brief);}
    String planLabel(){return home.planLabel();}
    void openEditorial(){home.openEditorial();}
    void chooseAutomaticVideo(){home.chooseAutomaticVideo();}
    void generateAutomatic(){home.generateAutomatic();}
    void submit(org.json.JSONObject options) throws Exception{home.submit(options);}
    void startProcessing(){home.startProcessing();}
    boolean askBackgroundData(){return home.askBackgroundData();}
    void askBatteryExemption(){home.askBatteryExemption();}
    void refreshJob(){jobs.refreshJob();}
    String lastErrorShown="";
    void manageModels(){jobs.manageModels();}
    void sharePublished(ProcessingJob job){jobs.sharePublished(job);}
    void jobMenu(){jobs.jobMenu();}
    void showLibrary(){ showFolders(); }
    void confirmCancel(){jobs.confirmCancel();}
    String queueNote(){return jobs.queueNote();}
    static String queueTitles(org.json.JSONArray q){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);if(o==null)continue;if(b.length()>0)b.append(", ");
            b.append(o.optString("title",o.optString("kind").equals("export")?"Exportar clips":"Tarea"));}
        return b.toString();
    }
    void taskPanel(){jobs.taskPanel();}
    void showQueue(){jobs.showQueue();}

    /** Projects tab: one card per video, with its cover, name and what it contains. */
    LinearLayout folderGrid;
    void showFolders(){projects.showFolders();}

    void fillFolders(List<ProjectFolders.Folder> all){projects.fillFolders(all);}

    android.view.View draftCard(org.json.JSONObject d){return projects.draftCard(d);}

    android.widget.ImageView coverView(ProjectFolders.Folder f,int w,int h){return projects.coverView(f,w,h);}

    /** Cloud icon: ✓ everything is in the cloud, ↑ still uploading, ↓ in the cloud but not on this device yet. */
    final List<Object[]> cloudIcons=new ArrayList<>();
    android.widget.ImageView cloudIcon(java.util.function.Supplier<CloudMedia.State> state){return projects.cloudIcon(state);}
    void paintCloud(android.widget.ImageView v,CloudMedia.State s){projects.paintCloud(v,s);}
    @SuppressWarnings("unchecked")
    void refreshCloudIcons(){projects.refreshCloudIcons();}
    CloudMedia.State folderCloud(ProjectFolders.Folder f){return projects.folderCloud(f);}

    String folderSummary(ProjectFolders.Folder f){return projects.folderSummary(f);}

    void showFolder(ProjectFolders.Folder f){projects.showFolder(f);}

    /** From "Tu biblioteca": only clips, or only documents, grouped by project. */
    String libraryKind;
    void showLibrary(String kind){projects.showLibrary(kind);}

    void paintCover(String clip){projects.paintCover(clip);}
    void clipItem(LinearLayout list,String clip,boolean follow){projects.clipItem(list,clip,follow);}

    void documentRow(ProjectFolders.Folder f,String output,String title,String what){projects.documentRow(f,output,title,what);}

    int makingNow(ProjectFolders.Folder f,String output){return projects.makingNow(f,output);}

    TextView dots(Runnable action){return projects.dots(action);}

    android.view.View menuAnchor;
    void menu(android.view.View anchor,String[] labels,Runnable[] actions){projects.menu(anchor,labels,actions);}

    ProjectFolders.Folder coverFolder;boolean coverFromList;
    void setCover(Uri uri){projects.setCover(uri);}
    void folderMenu(ProjectFolders.Folder f,boolean fromList){projects.folderMenu(f,fromList);}

    void applyContentWidth(){
        if(scroll==null||scroll.getWidth()==0)return;
        android.view.View content=scroll.getChildAt(0);
        int max=dp(activePage==editPage?1100:760);
        int side=Math.max(dp(16),(scroll.getWidth()-max)/2);
        if(content.getPaddingLeft()!=side)content.setPadding(side,content.getPaddingTop(),side,content.getPaddingBottom());
    }
    float contentWidthDp(){
        int w=scroll==null||scroll.getWidth()==0?getResources().getDisplayMetrics().widthPixels:scroll.getWidth();
        int side=Math.max(dp(16),(w-dp(760))/2);
        return (w-2*side)/getResources().getDisplayMetrics().density;
    }

    // ---------- Editar clip: fixed video on top, three tabs below ----------
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);
        // "Hacer clips de esta clase" from a Word opened in a project.
        if(intent!=null&&(intent.hasExtra("clipUrl")||intent.hasExtra("clipLocal"))){onActivityResult(73,RESULT_OK,intent);return;}
        handleShared(intent);}

    /** Links shared from YouTube, Spotify or Apple Podcasts ("Compartir → Derashtudio"). Only http(s) links are used. */
    void handleShared(Intent intent){
        if(intent==null||!Intent.ACTION_SEND.equals(intent.getAction()))return;
        String url=SharedLink.from(intent.getStringExtra(Intent.EXTRA_TEXT));
        intent.setAction(Intent.ACTION_MAIN);
        if(url==null){Snack.show(this,"Ese contenido no trae un enlace. Comparte el enlace del video o del podcast.",null,null);return;}
        if(working){Snack.show(this,"Espera a que termine lo que está en curso.",null,null);return;}
        Runnable word=()->startActivity(new Intent(this,EditorialActivity.class).putExtra("url",url));
        if(PodcastSource.isPodcast(url)){word.run();return;}
        new Sheet(this).setTitle("¿Qué hago con este enlace?").setMessage(url)
            .setItems(new CharSequence[]{"Hacer clips","Hacer el Word"},(d,w)->{
                if(w==1){word.run();return;}
                showPage(createPage);youtube.setText(url);youtube.setSelection(url.length());
            }).show();
    }

    TextView[] editTabs;
    TextView brandMark,bellBadge;LinearLayout brandHeader;android.view.View bellView;
    LinearLayout editRow;
    void layoutEditRow(){editorScreen.layoutEditRow();}
    void shrinkStage(){editorScreen.shrinkStage();}
    void editTab(int k){editorScreen.editTab(k);}
    void buildEditStage(StudioUi.Workspace workspace,android.view.View back,android.view.View head,int styleAt){editorScreen.buildEditStage(workspace,back,head,styleAt);}

    static final float[] POSITIONS={ClipLook.TOP,ClipLook.MIDDLE,ClipLook.BOTTOM};
    static final String[] POSITION_NAMES={"Arriba","En medio","Abajo"};
    static final int[] CAPTION_BACKS={0,0xcc000000,0xccffffff,0xcc0b9e8f,0xcc7a1f2b,0xcc10253b};
    static final String[] CAPTION_BACK_NAMES={"Del estilo","Negro","Blanco","Turquesa","Vino","Azul"};
    int nearest(float pos){return editorScreen.nearest(pos);}
    TextView speedChip;SpeedBar speedRecorte;LinearLayout speedGlass;TextView glassValue;
    float snapSpeed(int v){return editorScreen.snapSpeed(v);}
    SpeedBar speedSlider;
    final Runnable hideGlass=()->{if(speedGlass!=null&&speedGlass.getVisibility()==android.view.View.VISIBLE)collapse(speedGlass);};
    void toggleSpeedGlass(FrameLayout frame){editorScreen.toggleSpeedGlass(frame);}
    /** Opens by growing from 0 to its height (what is below slides down), no fly-in. */
    void expand(android.view.View v){StudioUi.expand(v);}
    void collapse(android.view.View v){StudioUi.collapse(v);}
    void setSpeed(float value){look.speed=value;paintSpeed();if(player!=null)player.setSpeed(value);if(!restoring&&!history.applying)autosave();}
    void paintSpeed(){editorScreen.paintSpeed();}
    TextView noBackChip;CaptionColors.Row backRow;LinearLayout backLineView,styleCardView,backSection;
    SeekBar sizeBar,alphaBar;java.util.function.IntConsumer fontPills;
    void paintBack(){editorScreen.paintBack();}
    boolean keyboardShown;
    android.view.View editTabsView,tapHintView;
    void keyboardChanged(boolean open){editorScreen.keyboardChanged(open);}
    boolean draggingText;CaptionTimeline captionTimeline;
    /** Drag the title or the subtitles up and down on the video (never sideways, never past the safe margin). A tap still plays/pauses. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    void dragVertically(android.view.View v,boolean isTitle){editorScreen.dragVertically(v,isTitle);}
    void lookChanged(){if(player!=null)updateOverlay(player.getCurrentPosition());if(!restoring&&!history.applying)autosave();}

    void buildHookControls(LinearLayout looks){editorScreen.buildHookControls(looks);}
    SeekBar slider(LinearLayout card,String title,int min,int max,int value,java.util.function.IntConsumer changed,java.util.function.IntFunction<String> label){return editorScreen.slider(card,title,min,max,value,changed,label);}
    void paintFont(){editorScreen.paintFont();}

    void paintHook(){editorScreen.paintHook();}

    // ---------- Undo / redo ----------
    final EditHistory history=new EditHistory();
    final ExportFlow exports=new ExportFlow(this);
    final YouTubeFlow youtubeFlow=new YouTubeFlow(this);
    final SourceLoader sources=new SourceLoader(this);
    final EditorScreen editorScreen=new EditorScreen(this);
    final ClipActions clipActions=new ClipActions(this);
    final SyncScreen sync=new SyncScreen(this);
    final JobsScreen jobs=new JobsScreen(this);
    final HomeScreen home=new HomeScreen(this);
    final ProjectsScreen projects=new ProjectsScreen(this);
    void recordHistory(Bundle now){if(history.record(now))paintHistory();}
    void resetHistory(){history.reset();paintHistory();}
    void paintHistory(){
        if(undoButton!=null){undoButton.setAlpha(history.canUndo()?1f:0.3f);undoButton.setEnabled(history.canUndo());}
        if(redoButton!=null){redoButton.setAlpha(history.canRedo()?1f:0.3f);redoButton.setEnabled(history.canRedo());}
    }
    void undo(){if(working)return;Bundle b=history.undo();if(b!=null)applyHistory(b);}
    void redo(){if(working)return;Bundle b=history.redo();if(b!=null)applyHistory(b);}
    void applyHistory(Bundle b){
        history.applying=true;
        try{
            start.setText(b.getString("start"));end.setText(b.getString("end"));caption.setText(b.getString("caption"));
            captionColor=b.getInt("colorValue",captionColor);if(colorRow!=null)colorRow.select(captionColor);
            style.setSelection(b.getInt("style"));font.setSelection(b.getInt("font"));
            look=ClipLook.read(b);paintHook();
            refreshCaptions();if(player!=null)updateOverlay(player.getCurrentPosition());
            history.applied(b);autosave();
        }finally{history.applying=false;paintHistory();}
    }
    android.view.View historyButton(int icon,String label,Runnable action){
        android.widget.ImageView t=StudioUi.iconButton(this,icon,label,action);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.leftMargin=dp(8);t.setLayoutParams(lp);t.setAlpha(0.3f);
        return t;
    }

    /** The floating mini video sits outside its parent's bounds, so its taps are caught here: tap = play/pause. */
    boolean miniTouch;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){
        if(previewFloating&&previewFrame!=null){
            int[] at=new int[2];previewFrame.getLocationOnScreen(at);
            float w=previewFrame.getWidth()*previewFrame.getScaleX(),h=previewFrame.getHeight()*previewFrame.getScaleY();
            boolean inside=e.getRawX()>=at[0]&&e.getRawX()<=at[0]+w&&e.getRawY()>=at[1]&&e.getRawY()<=at[1]+h;
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN)miniTouch=inside;
            if(miniTouch){
                if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP&&inside&&playButton!=null)playButton.performClick();
                if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP||e.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL)miniTouch=false;
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    void floatPreview(){editorScreen.floatPreview();}

    EditText trimBox(String label){return editorScreen.trimBox(label);}
    LinearLayout nudgeGroup(boolean isStart){return editorScreen.nudgeGroup(isStart);}
    TextView nudgeButton(String text){return editorScreen.nudgeButton(text);}
    void nudgeTrim(boolean isStart,double by){editorScreen.nudgeTrim(isStart,by);}
    static String clockFine(double s){
        if(s<0)s=0;int m=(int)(s/60);double r=s-m*60;
        return String.format(java.util.Locale.US,"%d:%04.1f",m,r);
    }
    double parseClock(String t){return editorScreen.parseClock(t);}

    void editMenu(){editorScreen.editMenu();}
    /** "Rehacer clip" from the project list: done once the clip is open and its video ready. */
    boolean redoAfterOpen;
    void redoClip(){clipActions.redoClip();}
    /** @param ask from the editor's menu it asks first; from the project's ⋮ it starts at once (you already chose it). */
    boolean redoStarting,redoAnyway;
    void redoClip(boolean ask){clipActions.redoClip(ask);}

    void redoInBackground(){clipActions.redoInBackground();}

    void deleteOpenClip(){clipActions.deleteOpenClip();}
    void exactTrim(){clipActions.exactTrim();}

    void archiveProject(ProjectFolders.Folder f){clipActions.archiveProject(f);}

    void deleteFromProject(ProjectFolders.Folder f){clipActions.deleteFromProject(f);}
    void confirmPart(ProjectFolders.Folder f,String part,String what){clipActions.confirmPart(f,part,what);}
    void confirmDeleteFolder(ProjectFolders.Folder f){clipActions.confirmDeleteFolder(f);}

    void confirmDeleteClip(String clip,ProjectFolders.Folder f){clipActions.confirmDeleteClip(clip,f);}

    void renameFolder(ProjectFolders.Folder f){clipActions.renameFolder(f);}

    void startClipsFor(ProjectFolders.Folder f){clipActions.startClipsFor(f);}
    void showResults(List<String> names,String summary){clipActions.showResults(names,summary);}
    String cleanSummary(String summary){return clipActions.cleanSummary(summary);}
    TextView retryButton;
    void paintRetry(String summary){clipActions.paintRetry(summary);}
    /**
     * Opens a clip with its latest saved edits (never the copy from when the list was drawn).
     * The clip already open comes back exactly as it was, undo history included.
     */
    /** Where you were when you opened a clip: how far down, and whether the clip list was open. */
    int returnScroll=-1;boolean returnClipsOpen,returning;LinearLayout folderClipList;
    /** Back from a clip (arrow or gesture): the same screen, list open or not, at the same height, without redrawing in steps. */
    void backFromClip(){
        returning=true;
        try{if(libraryKind!=null)showLibrary(libraryKind);else if(currentFolder!=null)showFolder(currentFolder);else showFolders();}
        finally{returning=false;}
        final int y=returnScroll;
        if(y>0){scroll.post(()->scroll.post(()->scroll.scrollTo(0,y)));}
    }
    void openClip(String name,Bundle listed){
        if(activePage==folderPage){returnScroll=scroll.getScrollY();returnClipsOpen=folderClipList!=null&&folderClipList.getVisibility()==android.view.View.VISIBLE;}
        CloudMedia.archived(this,name,false);
        if(name.equals(openProjectName)&&source!=null){showPage(editPage);return;}
        autosave();
        Bundle fresh=null;try{fresh=drafts.load(name);}catch(Exception ignored){}
        openProjectName=name;restore(fresh!=null?fresh:listed);showPage(editPage);
    }
    void exportAll(){exports.exportAll();}
    int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    void label(LinearLayout layout, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(16);
        view.setTextColor(StudioUi.TEXT);
        view.setPadding(dp(2), dp(14), 0, dp(2));
        StudioUi.add(layout, view);
    }

    void addControl(LinearLayout layout, android.view.View view) {
        StudioUi.decorate(view);
        StudioUi.add(layout, view);
        controls.add(view);
    }

    void button(LinearLayout layout, String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        addControl(layout, button);
        StudioUi.button(button, value.startsWith("Exportar") || value.startsWith("Buscar fragmentos")
                || value.startsWith("Transcribir") || value.startsWith("Generar") || value.equals("Crear clips"));
        button.setOnClickListener(v -> {
            if (!working) action.run();
        });
    }

    EditText number(LinearLayout layout, String value, boolean control) {
        EditText e = StudioUi.edit(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(value);
        if (control) addControl(layout, e);
        else layout.addView(e);
        return e;
    }

    Spinner spinner(LinearLayout layout, String[] options) {
        StudioUi.Picker s = new StudioUi.Picker(this, null, options);
        addControl(layout, s.selector);
        layout.addView(s);
        controls.add(s);
        return s;
    }

    double seconds(EditText e) {
        try {
            return Double.parseDouble(e.getText().toString().trim());
        } catch (Exception ex) {
            return -1;
        }
    }

    void note(String message) {
        runOnUiThread(() -> {
            if (!isDestroyed()) progressPanel.show(message);
        });
    }

    boolean begin() {
        if (working || isDestroyed()) return false;
        if(ProcessingService.running){note("Hay una conferencia procesándose. Pausa o espera a que termine.");return false;}
        working = true;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progressPanel.busy(true);
        for (android.view.View control : controls) control.setEnabled(false);
        editor.setBusy(true);
        player.pause();
        return true;
    }

    void finish(String message) {
        if (isDestroyed()) return;
        working = false;
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for (android.view.View control : controls) control.setEnabled(true);
        editor.setBusy(false);
        progressPanel.busy(false);
        if (message != null) progressPanel.show(message);
        if (message != null && message.matches("(?is).*(guardado|exportad|preparados|listo).*") && !message.toLowerCase(Locale.ROOT).startsWith("error"))
            StudioUi.success(progressPanel);
        autosave();
    }

    int taskGen;volatile boolean taskCancelled;
    void task(Runnable work) {
        if (!begin()) return;
        final int gen=++taskGen;taskCancelled=false;
        worker.execute(() -> {
            try {
                work.run();
            } finally {
                runOnUiThread(() -> {if(gen==taskGen&&!taskCancelled)finish(null);});
            }
        });
    }
    /** Lets the user leave a long local task (e.g. regenerating subtitles): its result is dropped. */
    void cancelTask(){
        if(!working)return;
        taskCancelled=true;taskGen++;
        finish("Cancelado. Puedes seguir usando la app.");
    }

    void backupMenu() {
        new Sheet(this).setTitle("Copia de seguridad de Derashtudio")
                .setItems(new String[]{"Crear copia ZIP", "Importar copia ZIP"}, (d,i) -> {
                    if (i == 0) {
                        autosave();
                        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.setType("application/zip");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.putExtra(Intent.EXTRA_TITLE, "Derashtudio-copia-" + System.currentTimeMillis() + ".zip");
                        startActivityForResult(intent, 81);
                    } else {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.setType("application/zip");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(intent, 82);
                    }
                }).setNegativeButton("Cancelar", null).show();
    }

    void chooseVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, 10);
    }

    void loadWaveform(){editorScreen.loadWaveform();}
    void applyTrim(double a,double b){editorScreen.applyTrim(a,b);}
    void shareLastExport(){exports.shareLastExport();}
    /** Is this video on this device? (a clip made on the phone points to the phone's files) */
    boolean available(Uri u){
        try{
            if("file".equals(u.getScheme()))return u.getPath()!=null&&new java.io.File(u.getPath()).isFile();
            try(android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(u,"r")){return fd!=null;}
        }catch(Exception e){return false;}
    }
    /**
     * The clip came from another device (Drive sync syncs edits, never videos): a YouTube clip downloads its
     * piece of the class again here; a clip from a phone video asks for the same video on this device.
     */
    boolean recovering;
    void recoverSource(Bundle state){sources.recoverSource(state);}
    final java.util.Set<String> cloudTried=new java.util.HashSet<>();
    void recoverOther(Bundle state){sources.recoverOther(state);}
    void endRecover(){sources.endRecover();}
    Bundle fromCloud(Bundle state){return sources.fromCloud(state);}
    void toCanonical(Bundle out){sources.toCanonical(out);}
    static String fmt(double v){
        String t=String.format(java.util.Locale.US,"%.3f",v);
        t=t.replaceAll("0+$","");if(t.endsWith("."))t=t.substring(0,t.length()-1);return t;
    }
    Bundle pendingRecover;static final int PICK_RECOVER=94;
    static double parseD(String v,double d){try{return Double.parseDouble(v);}catch(Exception e){return d;}}
    String trimBase;double trimBaseA,trimBaseB;boolean trimAsked;
    String clipYoutube, clipOrigin;
    /**
     * A clip opened from its cloud piece: the player shows the piece, but the clip is saved with the original
     * video and its times in that video (the piece starts {@code sourceOffset} seconds into it).
     */
    String canonicalSource;double sourceOffset;Uri fragmentUri;
    /** Clip data the editor does not show but must keep (where the clip is in the class). */
    final Bundle carried=new Bundle();
    static final String[] CARRY={"segA","segB"};
    void loadSource(Uri uri, Bundle state){sources.loadSource(uri,state);}

    LinearLayout personRow;
    void paintPersonRow(){editorScreen.paintPersonRow();}

    void pickPerson(){editorScreen.pickPerson();}
    void showPersonPicker(android.graphics.Bitmap frame){
        showPersonPicker(frame,look.frameX>=0?look.frameX:.5f,"Toca a la persona que habla",
            "El clip vertical se centra en ella. Con «Seguir a la persona» encendido, el cuadro la sigue a ella y no a otras caras.",
            x->{look.frameX=x;look.frameY=lastPickedY;look.zoom=lastPickedZoom;applyFocus();faceTracking.setChecked(true);paintPersonRow();lookChanged();},null);
    }
    void showPersonPicker(android.graphics.Bitmap one,float start,String title,String message,java.util.function.Consumer<Float> done,Runnable skip){
        showPersonPicker(java.util.Collections.singletonList(one),start,title,message,done,skip);
    }
    /** Several pictures: "Otra imagen" moves to the next moment of the class (for intros where the person is not seen yet). */
    /** Only one "choose the person" screen at a time (two requests close together used to open it twice). */
    boolean pickerOpen;
    void showPersonPicker(java.util.List<android.graphics.Bitmap> frames,float start,String title,String message,java.util.function.Consumer<Float> done,Runnable skip){
        if(pickerOpen)return;
        final Runnable refill=morePictures;morePictures=null;
        pickerOpen=true;
        PersonPickerSheet.show(this,frames,start,look.zoom,refill,title,message,
            (x,y,z)->{lastPickedZoom=z;lastPickedY=y;done.accept(x);},skip,()->pickerOpen=false);
    }
    float lastPickedZoom=-1;

    /** While clips are being made: asked once, as soon as a picture of the class is ready. */
    final java.util.Set<String> personAsked=new java.util.HashSet<>();
    /** How high the face is where you tapped (found in that picture), -1 if none there. */
    float lastPickedY=-1;
    Runnable morePictures;
    void askPerson(ProcessingJob j){editorScreen.askPerson(j);}

    void applyFocus(){editorScreen.applyFocus();}

    /** The followed face over the clip, so the preview moves like the MP4 ("Seguir a la persona"). */
    FaceCrop previewTrack;String trackKey="";boolean tracking;
    final java.util.LinkedHashMap<String,FaceCrop> trackCache=new java.util.LinkedHashMap<>();
    String waitClip;
    final Runnable trackWaiter=()->{
        if(waitClip==null||!waitClip.equals(openProjectName)){waitClip=null;return;}
        if(Tracks.busy(waitClip)){if(tapHintView instanceof TextView)((TextView)tapHintView).setText("Siguiendo a la persona · "+Math.max(0,Tracks.progress(waitClip))+"%");}
        else{waitClip=null;ensureTrack();}};
    void ensureTrack(){editorScreen.ensureTrack();}

    void ensureFrame(){editorScreen.ensureFrame();}

    // ---------- Gemini (optional) ----------
    void paintGemini(){
        if(geminiRow==null)return;
        LinearLayout texts=(LinearLayout)geminiRow.getChildAt(0);
        if(texts.getChildCount()>1)((TextView)texts.getChildAt(1)).setText(GeminiWriter.key(this).isEmpty()
            ?"Opcional · calidad tipo NotebookLM con internet":"Activada · con internet el Word lo escribe Gemini");
    }
    void editGemini(){SettingsSheets.gemini(this,this::paintGemini,this::note);}

    // ---------- sync ----------
    void syncTapped(){sync.syncTapped();}
    void rememberFolders(){sync.rememberFolders();}
    void syncDone(boolean ok,String message){sync.syncDone(ok,message);}
    void paintSync(String override){sync.paintSync(override);}
    String ago(long when){return sync.ago(when);}
    void quietSync(boolean force){sync.quietSync(force);}
    @Override protected void onResume(){
        super.onResume();quietSync(false);paintPlanDesign();Updater.resume(this);Updater.check(this,false);
        // If Android (e.g. Samsung's battery saver) killed the work mid-way, continue where it stopped.
        try{ProcessingJob j=ProcessingJob.read(this);
            if(j!=null&&!ProcessingService.running&&("running".equals(j.data.optString("state"))||"queued".equals(j.data.optString("state")))){
                startProcessing();Snack.show(this,"Se retomó tu proyecto donde se quedó.",null,null);}
        }catch(Exception e){android.util.Log.w("ClipStudio","Reanudar",e);}
    }
    @Override protected void onPause(){
        super.onPause();
        StudioUi.cancelAutofill(this);
        // Leaving the app (or turning off the screen) stops the sound.
        try{if(player!=null)player.pause();}catch(Exception ignored){}
        try{if(captionStudio!=null)captionStudio.stop();}catch(Exception ignored){}
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request==92){if(result==RESULT_OK&&data!=null)setCover(data.getData());return;}
        if(request==PICK_RECOVER){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&pendingRecover!=null){
            try{getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            pendingRecover.putString("source",data.getData().toString());
            try{if(openProjectName!=null)drafts.save(openProjectName,pendingRecover);}catch(Exception ignored){}
            Bundle s2=pendingRecover;pendingRecover=null;recovering=false;restore(s2);}return;}
        if(request==BookletEditor.PICK_LOGO){if(result==RESULT_OK&&data!=null)BookletEditor.picked(this,data.getData());return;}
        if(request==DriveSync.REQUEST){if(result==RESULT_OK)DriveSync.onResult(this,data,this::syncDone);else syncDone(false,"No se dio el permiso de Google. Vuelve a intentarlo y toca «Permitir».");return;}
        if ((request == 81 || request == 82) && result == RESULT_OK && data != null && data.getData() != null) {
            final Uri destination = data.getData();
            task(() -> {
                try {
                    ProjectBackup.Summary summary;
                    if (request == 81) {
                        try (java.io.OutputStream out = getContentResolver().openOutputStream(destination)) {
                            if (out == null) throw new java.io.IOException("No se pudo abrir destino.");
                            summary = ProjectBackup.exportAll(this, out,
                                    getPreferences(MODE_PRIVATE).getString("dictionary", ""), this::note);
                        }
                    } else {
                        try (java.io.InputStream in = getContentResolver().openInputStream(destination)) {
                            if (in == null) throw new java.io.IOException("No se pudo leer copia.");
                            summary = ProjectBackup.importAll(this, in, this::note, getPreferences(MODE_PRIVATE));
                        }
                    }
                    note((request == 81 ? "Copia guardada: " : "Copia incorporada: ") + summary.message());
                } catch (Exception e) { note("Copia de seguridad: " + e.getMessage()); }
            });
            return;
        }
        if(request==11&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            automaticLocal=data.getData();
            try{getContentResolver().takePersistableUriPermission(automaticLocal,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
            String name=automaticLocal.getLastPathSegment();
            try(android.database.Cursor cursor=getContentResolver().query(automaticLocal,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
            }catch(Exception ignored){}
            localName.setText("Video seleccionado: "+name);youtube.setText("");showPage(createPage);return;
        }
        if (request == 73 && result == RESULT_OK && data != null) {
            Uri transferred=data.getParcelableExtra("clipLocal");
            if(transferred!=null){automaticLocal=transferred;youtube.setText("");localName.setText("Conferencia local seleccionada");showPage(createPage);return;}
            String url = data.getStringExtra("clipUrl");
            if (url != null && !url.isEmpty()) {
                youtube.setText(url);
                automaticLocal=null;localName.setText("Origen: YouTube");showPage(createPage);
            }
            return;
        }
        if (request == 10 && result == RESULT_OK && data != null && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(),
                        data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {}
            autosave();
            openProjectName=null;activeTitle="";activeReason="";activeGroup="";loadSource(data.getData(), null);showPage(editPage);
        }
    }

    boolean valid() {
        double a = seconds(start);
        double b = seconds(end);
        if (source == null || !ready || !Double.isFinite(a) || !Double.isFinite(b)
                || a < 0 || b <= a || b * 1000 > player.getDuration() + 100) {
            note("Selecciona un video y un intervalo válido.");
            return false;
        }
        return true;
    }

    void findYouTube(){youtubeFlow.findYouTube();}

    String time(double x) {
        long s = (long)x;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    void showSuggestions(){youtubeFlow.showSuggestions();}

    void manualYouTube(){youtubeFlow.manualYouTube();}

    void downloadClip(double a, double b){youtubeFlow.downloadClip(a,b);}

    void prepareAll(){youtubeFlow.prepareAll();}

    void draftsSaveQuietly(Bundle state) {
        try { drafts.save("autosave", state); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e);
            long now=System.currentTimeMillis();if(now-lastSaveWarn>60000){lastSaveWarn=now;Snack.show(this,"No se pudo guardar el último cambio.","Reintentar",this::autosave);} }
    }

    void transcribe(){youtubeFlow.transcribe();}

    int chosenColor() {
        return captionColor;
    }

    List<Captions.Cue> cues() {
        return Captions.parse(caption.getText().toString(), seconds(end) - seconds(start));
    }

    void preview() {
        if (!valid()) return;
        try {
            previewCues = cues();
        } catch (Exception e) {
            note("Subtítulos: " + e.getMessage());
            return;
        }
        boundedPlayback = true;
        updateOverlay((int)(seconds(start) * 1000));
        player.seekTo((int)(seconds(start) * 1000));
        player.start();
    }

    void refreshCaptions() {
        if (editor == null) return;
        try { previewCues = cues(); }
        catch (Exception e) { previewCues = Collections.emptyList(); }
        editor.refresh();
        if (captionTimeline != null) captionTimeline.refresh();
    }

    void updateOverlay(int position) {
        if (style == null || color == null) return;
        int mode = style.getSelectedItemPosition();
        double t=position/1000.0-seconds(start),duration=seconds(end)-seconds(start);
        overlay.setText(CaptionStyle.render(previewCues, t,
                chosenColor(), mode, Math.round(CaptionStyle.previewPx(overlay)*look.captionScale), font.getSelectedItemPosition(), look.captionBackground, look.captionAlpha));
        overlay.setBackgroundColor(Color.TRANSPARENT);
        int frameH=previewFrame==null?0:previewFrame.getHeight();
        if(frameH>0&&!draggingText)overlay.setTranslationY(-ClipLook.safe(look.captionPos)*frameH/2f);
        if(hookOverlay!=null){
            boolean show=look.titleVisible(t,duration),alone=look.titleAlone(t,duration);
            hookOverlay.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);
            overlay.setVisibility(alone?android.view.View.INVISIBLE:android.view.View.VISIBLE);
            if(dimView!=null)dimView.setVisibility(alone&&look.dim?android.view.View.VISIBLE:android.view.View.GONE);
            if(show){hookOverlay.setText(look.title.trim());
                hookOverlay.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.max(1,previewFrame.getWidth()*HOOK_PX/1080f));
                if(frameH>0&&!draggingText)hookOverlay.setTranslationY(-ClipLook.safe(look.titlePos)*frameH/2f);}
        }
    }
    static final double HOOK_SECONDS=2.0;static final int HOOK_PX=92;

    void saveProject() {
        if (!ready || source == null) { note("Primero abre un video."); return; }
        try {
            cues();
            String name = openProjectName != null ? openProjectName : "clip_" + System.currentTimeMillis();
            drafts.save(name, snapshot());
            openProjectName=name;
            note("Proyecto guardado.");
        } catch (Exception e) { note("No se pudo guardar: " + e.getMessage()); }
    }

    void openProjects() {
        String[] names = drafts.names();
        if (names.length == 0) { note("No hay proyectos guardados."); return; }
        String[] labels = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            long timestamp = Long.parseLong(names[i].substring(5));
            labels[i] = java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(timestamp));
        }
        new Sheet(this).setTitle("Proyectos guardados").setItems(labels, (d, i) -> {
            try {
                Bundle state = drafts.load(names[i]);
                if (state != null) {
                    autosave();
                    restore(state);
                }
            } catch (Exception e) { note("No se pudo abrir: " + e.getMessage()); }
        }).show();
    }

    long lastSaveWarn;
    void autosave() {
        if (restoring || drafts == null || caption == null || (source != null && !ready)) return;
        // A clip whose video is not on this device yet is never saved over (it would lose its video).
        if (source == null && openProjectName != null && recovering) return;
        try { Bundle saved=snapshot();drafts.save("autosave",saved);if(openProjectName!=null)drafts.save(openProjectName,saved);recordHistory(saved); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e); }
    }

    /** The "Crear" form survives leaving the app, not only rotation. */
    void saveWizard() {
        if (clipCount == null) return;
        getSharedPreferences("wizard", MODE_PRIVATE).edit()
            .putString("youtube", youtube.getText().toString())
            .putString("name", projectName.getText().toString())
            .putString("local", automaticLocal == null ? "" : automaticLocal.toString())
            .putInt("count", clipCount.getSelectedItemPosition())
            .putInt("duration", clipDuration.getSelectedItemPosition())
            .putString("focus", semanticFocus.getText().toString())
            .putInt("plan", planBits())
            .putString("title", batchTitle.getText().toString())
            .apply();
    }
    void restoreWizard() {
        android.content.SharedPreferences w = getSharedPreferences("wizard", MODE_PRIVATE);
        if (!w.contains("count")) return;
        // Only the options are remembered, never the previous class's link, name or video.
        clipCount.setSelection(w.getInt("count", 3));
        clipDuration.setSelection(w.getInt("duration", 3));
        syncPills();
        semanticFocus.setText(w.getString("focus", ""));
        planFromBits(w.getInt("plan", 15));
        batchTitle.setText(w.getString("title", ""));
    }

    @Override protected void onStop() {
        saveWizard();
        autosave();
        quietSync(true);
        super.onStop();
    }

    /** By default the app's base style is used (hidden). A switch lets each person write in their own style. */
    void editWritingStyle() {SettingsSheets.writingStyle(this,m->{paintStyleRow();note(m);});}
    LinearLayout styleRow;
    void paintStyleRow(){
        if(styleRow==null)return;LinearLayout t=(LinearLayout)styleRow.getChildAt(0);
        if(t.getChildCount()>1)((TextView)t.getChildAt(1)).setText(WritingStyle.usesOwn(this)?"Tu propio estilo":"Estilo de la app · toca para usar el tuyo");
    }

    /** Two clear boxes (how it is heard / how it is written) and the saved list below. */
    void editDictionary() {SettingsSheets.dictionary(this,getPreferences(MODE_PRIVATE),this::applyDictionaryToClips);}

    EditText dictionaryField(LinearLayout form,String label,String hint){return SettingsSheets.field(this,form,label,hint);}

    /** Fixes words in the clips that already exist, not only in future transcriptions. */
    void applyDictionaryToClips(){
        String rules=getPreferences(MODE_PRIVATE).getString("dictionary","");
        int fixed=0;
        for(String name:drafts.names()){
            try{Bundle st=drafts.load(name);if(st==null)continue;String cap=st.getString("caption","");if(cap.trim().isEmpty())continue;
                double len=Double.parseDouble(st.getString("end","0"))-Double.parseDouble(st.getString("start","0"));
                String out=CaptionDictionary.apply(cap,rules,Math.max(0.1,len));
                if(!out.equals(cap)){st.putString("caption",out);drafts.save(name,st);fixed++;}
            }catch(Exception ignored){}
        }
        try{String cap=caption.getText().toString();
            if(!cap.trim().isEmpty()){double len=seconds(end)-seconds(start);String out=CaptionDictionary.apply(cap,rules,Math.max(0.1,len));
                if(!out.equals(cap)){caption.setText(out);fixed++;}}
        }catch(Exception ignored){}
        note(fixed==0?"Diccionario guardado.":"Diccionario guardado · se corrigieron "+(fixed==1?"1 clip":fixed+" clips")+".");
    }

    boolean proxyAccepted;
    void render(boolean sample){exports.render(sample);}

    void startExport(Uri uri, double a, double b, List<Captions.Cue> parsed,
                             int tint, int mode, int fontIndex, FaceCrop crop, boolean sample) {
        try {
            exporter.look(look).start(uri, a, b, parsed, tint, mode, fontIndex, crop, sample, new ExportEngine.Listener() {
                @Override public void progress(String message, int percent) {
                    if (isDestroyed()) return;
                    progressPanel.show(message, percent);
                }
                @Override public void finished(String message) {
                    finish(message);
                }
                @Override public void saved(Uri uri) {lastExportUri=uri;autosave();}
                @Override public void previewReady(File file) {
                    if (isDestroyed()) { file.delete(); return; }
                    VideoView video = new VideoView(MainActivity.this);
                    video.setVideoURI(Uri.fromFile(file));
                    video.setOnPreparedListener(p -> { p.setLooping(true); video.start(); });
                    LinearLayout box = new LinearLayout(MainActivity.this);
                    box.setGravity(Gravity.CENTER);
                    box.addView(video, new LinearLayout.LayoutParams(dp(240), dp(420)));
                    Sheet dialog = new Sheet(MainActivity.this);
                    dialog.setTitle("Muestra real · 1080 × 1920")
                            .setView(box).setPositiveButton("Cerrar", null);
                    dialog.setOnDismissListener(d -> { video.stopPlayback(); file.delete(); });
                    dialog.show();
                }
            });
        } catch (Exception e) {
            finish("Error: " + e.getMessage());
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putAll(snapshot());
        out.putString("openProjectName",openProjectName);
        out.putParcelable("wizardLocal",automaticLocal);
        out.putInt("wizardCount",clipCount.getSelectedItemPosition());
        out.putInt("wizardDuration",clipDuration.getSelectedItemPosition());
        out.putInt("activePage",activePage==createPage?1:activePage==editPage?2:activePage==resultsPage?3:activePage==settingsPage?4:0);
    }

    Bundle snapshot() {
        Bundle out = new Bundle();
        if (source != null) out.putString("source", source.toString());
        out.putString("start", start.getText().toString());
        out.putString("end", end.getText().toString());
        out.putString("caption", caption.getText().toString());
        if(lastExportUri!=null)out.putString("exportUri",lastExportUri.toString());
        if(openProjectName!=null)out.putString("openProjectName",openProjectName);
        out.putString("clipTitle",activeTitle);out.putString("clipReason",activeReason);out.putString("clipGroup",activeGroup);
        look.write(out);
        // The clip keeps the class it came from, whatever is typed in "Nuevo proyecto" meanwhile.
        out.putString("youtube", clipYoutube != null ? clipYoutube : youtube.getText().toString());
        if (clipOrigin != null && !clipOrigin.isEmpty()) out.putString("origin", clipOrigin);
        out.putInt("color", color.getSelectedItemPosition());
        out.putInt("colorValue", captionColor);
        out.putInt("style", style.getSelectedItemPosition());
        out.putInt("font", font.getSelectedItemPosition());
        out.putInt("model", model.getSelectedItemPosition());
        out.putInt("faceTracking", faceTracking.isChecked() ? 1 : 0);
        out.putInt("position", ready ? player.getCurrentPosition() : 0);
        out.putBoolean("interrupted", working);
        if (searchResult != null) {
            out.putString("activeUrl", activeUrl);
            out.putDouble("duration", searchResult.duration);
            out.putBoolean("semanticResult", searchResult.semantic);
            ArrayList<Bundle> list = new ArrayList<>();
            for (YouTubeEngine.Suggestion x : searchResult.suggestions) {
                Bundle b = new Bundle();
                b.putDouble("a", x.a);
                b.putDouble("b", x.b);
                b.putString("text", x.text);
                b.putDouble("score", x.score);
                list.add(b);
            }
            out.putParcelableArrayList("suggestions", list);
        }
        toCanonical(out);
        return out;
    }

    void restore(Bundle original) {
        Bundle state = fromCloud(original);
        restoring = true;
        activeTitle=state.getString("clipTitle","");activeReason=state.getString("clipReason","");activeGroup=state.getString("clipGroup","");
        look=ClipLook.read(state);paintHook();resetHistory();applyFocus();paintPersonRow();
        searchResult = null;
        start.setText(state.getString("start", "0"));
        end.setText(state.getString("end", "60"));
        caption.setText(state.getString("caption", ""));
        // The clip's class link stays with the clip; "Nuevo proyecto" starts empty.
        clipYoutube = state.getString("youtube", "");clipOrigin = state.getString("origin", "");
        color.setSelection(state.getInt("color", 0));
        captionColor = CaptionColors.resolve(state);
        if (colorRow != null) colorRow.select(captionColor);
        style.setSelection(state.getInt("style", 0));
        font.setSelection(state.getInt("font", 0));
        faceTracking.setChecked(state.getInt("faceTracking", 0) != 0);
        activeUrl = state.getString("activeUrl");
        ArrayList<Bundle> bundles = state.getParcelableArrayList("suggestions");
        if (bundles != null) {
            List<YouTubeEngine.Suggestion> suggestions = new ArrayList<>();
            for (Bundle b : bundles) {
                suggestions.add(new YouTubeEngine.Suggestion(b.getDouble("a"), b.getDouble("b"),
                        b.getString("text", ""), b.getDouble("score")));
            }
            searchResult = new YouTubeEngine.Search(state.getDouble("duration"), suggestions, state.getBoolean("semanticResult"));
        }
        String saved = state.getString("source");
        if (saved != null && !available(Uri.parse(saved))) { recoverSource(state); restoring = false; return; }
        recovering = false;
        if (saved != null) {loadSource(Uri.parse(saved), state);String exported=state.getString("exportUri","");if(!exported.isEmpty())lastExportUri=Uri.parse(exported);}
        else { source = null; ready = false; player.stopPlayback(); }
        refreshCaptions();
        restoring = false;
        if (state.getBoolean("interrupted")) note("La tarea anterior se interrumpió; vuelve a iniciarla.");
    }

    @Override public void onBackPressed() {
        if(working){note("Hay una operación en curso.");return;}
        autosave();
        if(activePage==editPage&&(libraryKind!=null||currentFolder!=null)){backFromClip();return;}
        if(activePage==folderPage&&libraryKind!=null){libraryKind=null;showPage(homePage);return;}
        if(activePage==editPage||activePage==folderPage){showFolders();return;}
        if(activePage!=homePage){showPage(homePage);return;}super.onBackPressed();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(previewLoop);
        handler.removeCallbacks(jobPoll);
        exporter.cancel();
        waveformVersion++;waveformWorker.shutdownNow();
        worker.shutdown();
        if (player != null) player.stopPlayback();
        super.onDestroy();
    }
}
