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
    private Uri source;
    private VerticalPreview player;
    private WaveformTrim waveform;
    private CaptionPresets presets;
    private final ExecutorService waveformWorker=Executors.newSingleThreadExecutor();
    private int waveformVersion;
    private boolean adjustingTrim;
    private Uri lastExportUri;
    private EditText start, end, caption, youtube;
    private Spinner style, color, model, font;
    private TextView status, overlay;
    private StudioUi.ProgressPanel progressPanel;
    private ScrollView scroll;
    private String activeUrl;
    private YouTubeEngine.Search searchResult;
    private List<Captions.Cue> previewCues = Collections.emptyList();
    private boolean working;
    private boolean ready;
    private final List<android.view.View> controls = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Quick picture grabs (Rehacer clip, elegir persona): never wait behind a long face scan of another clip. */
    private final ExecutorService frameWorker = Executors.newSingleThreadExecutor();
    /** Bumped when another video opens: the face scan of the old one stops. */
    private volatile int trackGeneration;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExportEngine exporter;
    private CaptionEditor editor;
    private PhraseCard phraseCard;
    private CaptionColors.Row colorRow;
    private int captionColor = Color.WHITE;
    private SeekBar timeline;
    private TextView playTime;
    private boolean seeking;
    private DraftStore drafts;
    private boolean restoring;
    private boolean advanced;
    private boolean boundedPlayback;
    private Switch faceTracking;
    private LinearLayout homePage, createPage, resultsPage, editPage, settingsPage, foldersPage, folderPage;
    private ProjectFolders.Folder currentFolder;
    private EditText projectName;
    private LinearLayout resultCards;
    private TextView localName, resultSummary;
    private Spinner clipCount, clipDuration;
    private static final String[] COUNT_LABELS={"2","3","4","6","8","10"};
    private static final int[] COUNT_POS={1,2,3,5,7,9};
    private static final String[] DURATION_LABELS={"30 s","45 s","1 min","90 s","2 min"};
    private static final int[] DURATION_POS={1,2,3,4,5};
    private java.util.function.IntConsumer countPills, durationPills;
    private static final String[] PICKER_LABELS={"Gemini","IA del teléfono","Rápido"},PICKER_KEYS={"gemini","ia","rapido"};
    private String pickerChoice="rapido";
    private static int pillFor(int[] positions,int position){int best=0;for(int i=0;i<positions.length;i++)if(Math.abs(positions[i]-position)<Math.abs(positions[best]-position))best=i;return best;}
    private void syncPills(){
        if(countPills!=null){clipCount.setSelection(COUNT_POS[pillFor(COUNT_POS,clipCount.getSelectedItemPosition())]);countPills.accept(pillFor(COUNT_POS,clipCount.getSelectedItemPosition()));}
        if(durationPills!=null){clipDuration.setSelection(DURATION_POS[pillFor(DURATION_POS,clipDuration.getSelectedItemPosition())]);durationPills.accept(pillFor(DURATION_POS,clipDuration.getSelectedItemPosition()));}
    }
    private Uri automaticLocal;
    private TextView jobStatus;
    private StudioUi.TabBar tabBar;
    private LinearLayout continueRow,jobRow,readyRow,pendingCard,recentStrip,recentHeadRow,syncRow;
    private Switch driveSwitch;private boolean paintingSync;
    private static int restoreSettingsScroll=-1;
    private long lastQuietSync;
    private LinearLayout geminiRow;
    private boolean testingKey;
    private TextView pendingLabel,recentLabel,playButton,statsLabel,exportButton,shareButton,playIcon,hookOverlay;private android.view.View undoButton,redoButton;
    private LinearLayout shellRoot,editStage,readyCard;private ClipLook look=new ClipLook();private EditText hookField;
    private java.util.function.IntConsumer capSizePills,titleModePills,titlePosPills,capPosPills,capBgPills;private Switch dimSwitch;private LinearLayout titleExtras;private android.view.View dimView;
    private EditText startBox,endBox;
    private FrameLayout previewFrame;private LinearLayout previewPane;private boolean previewFloating;
    private LinearLayout statsRow;
    private String folderQuery="";
    private CaptionStudio captionStudio;
    private int shownPartial;
    private String lastJobResult=null;
    private boolean planBuilt;private CheckBox wantClips,wantMp4,wantWord,wantBrief;private TextView planAll;private Button createButton;
    private EditText batchTitle;
    private final Runnable jobPoll=new Runnable(){public void run(){refreshJob();handler.postDelayed(this,1000);}};
    private Switch editorialRanking;
    private LinearLayout activePage;
    private String openProjectName;
    private String activeTitle = "", activeReason = "", activeGroup = "";
    private List<String> generatedNames = new ArrayList<>();
    private Switch semanticSearch;
    private EditText semanticFocus;
    private static final int AUDIO_DELAY_MS = 120;
    private long playGuard;
    private boolean trimDragging;
    private final Runnable stopAtEnd = () -> { if (player != null && ready && boundedPlayback && player.isPlaying()) player.pause(); };
    private final Runnable previewLoop = new Runnable() {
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

    private void buildUi() {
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

    private LinearLayout page(LinearLayout parent) {
        LinearLayout child=new LinearLayout(this);child.setOrientation(LinearLayout.VERTICAL);
        parent.addView(child,new LinearLayout.LayoutParams(-1,-2));return child;
    }
    private void showPage(LinearLayout target) {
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
    /** A finished job goes to the bell (once): what it was, in bold, and what happened under it. */
    private void paintReady(ProcessingJob j){
        if(readyCard!=null)readyCard.setVisibility(android.view.View.GONE);
        if(j==null||!"done".equals(j.data.optString("state")))return;
        // It finished after all: its old error notice no longer applies.
        for(int k=0;k<Notices.all(this).length();k++)if(("err-"+j.id).equals(Notices.all(this).optJSONObject(k).optString("id"))){Notices.remove(this,"err-"+j.id);break;}
        if(!j.data.optString("kind").equals("redo")){
            String text=cleanSummary(j.data.optString("message"));
            Notices.add(this,"done-"+j.id,jobLabel(j.data),(text.isEmpty()?"Listo":text)+" · toca para abrir",false,j.data);
        }
        paintBell();
    }
    private void paintBell(){
        if(bellBadge==null)return;int n=Notices.count(this);
        bellBadge.setVisibility(n>0?android.view.View.VISIBLE:android.view.View.GONE);bellBadge.setText(n>9?"9+":String.valueOf(n));
    }
    /** The notices: newest first; opening one takes you there and clears it; "Borrar todos" clears the list. */
    private void showNotices(){
        org.json.JSONArray list=Notices.all(this);
        // Seen here = read: the "listo / error" notification in the phone's top bar goes away (the one of a job that is
        // still running stays).
        try{getSystemService(android.app.NotificationManager.class).cancel(ProcessingService.DONE_NOTIFICATION);}catch(Exception ignored){}
        if(list.length()==0){Snack.show(this,"No tienes avisos.",null,null);return;}
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        for(int i=0;i<list.length();i++){
            org.json.JSONObject n=list.optJSONObject(i);if(n==null)continue;
            boolean error=n.optBoolean("error");
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(dp(14),dp(12),dp(14),dp(12));
            row.setBackground(StudioUi.shape(this,error?(StudioUi.LIGHT?0xffffecec:0xff3a1416):StudioUi.SURFACE_HI,error?StudioUi.ALERT:0,12));
            TextView t=new TextView(this);t.setText(n.optString("title"));t.setTextSize(15);t.setTextColor(error?StudioUi.ALERT:StudioUi.TEXT);
            t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            TextView d=new TextView(this);d.setText(n.optString("text"));d.setTextSize(13);d.setTextColor(error?StudioUi.ALERT:StudioUi.MUTED);d.setPadding(0,dp(3),0,0);row.addView(d);
            final String id=n.optString("id");final org.json.JSONObject job=n.optJSONObject("job");
            row.setOnClickListener(v->{Notices.remove(this,id);paintBell();if(sheet[0]!=null)sheet[0].dismiss();
                if(error){ProcessingJob pj=ProcessingJob.read(this);if(pj!=null&&pj.pending())jobMenu();}else if(job!=null)openJob(job);});
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);box.addView(row,rp);
        }
        ScrollView sc=new ScrollView(this);sc.addView(box);
        sheet[0]=new Sheet(this).setTitle("Avisos").setView(sc)
            .setNegativeButton("Borrar todos",(x,w)->{Notices.clear(this);paintBell();}).setPositiveButton("Cerrar",null);
        sheet[0].show();
    }
    /** "Papelera y versiones": newest first; one tap (and a yes) puts that copy back. */
    private void showHistory(){
        java.util.List<History.Entry> all=History.all(this);
        if(all.isEmpty()){Snack.show(this,"No hay nada en la papelera.",null,null);return;}
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        java.text.DateFormat when=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        for(History.Entry e:all){
            String why=e.why.equals("eliminado")?"Borrado":e.why.equals("conflicto")?"Otra versión (cambiado en dos aparatos)":e.why.equals("antes")?"Antes de recuperar":"Reemplazado al sincronizar";
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(dp(14),dp(12),dp(14),dp(12));
            row.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,0,12));
            TextView t=new TextView(this);t.setText(e.name);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            TextView d=new TextView(this);d.setText(why+" · "+when.format(new java.util.Date(e.when)));d.setTextSize(13);d.setTextColor(StudioUi.MUTED);row.addView(d);
            row.setOnClickListener(v->new Sheet(this).setTitle("¿Recuperar?").setMessage(e.name+"\n\nVuelve a quedar como estaba entonces. Lo que hay ahora se guarda aquí mismo, por si acaso.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(x,y)->{
                    try{History.restore(this,e);if(sheet[0]!=null)sheet[0].dismiss();Snack.show(this,"Recuperado.",null,null);quietSync(true);showFolders();}
                    catch(Exception ex){note("No se pudo recuperar: "+ex.getMessage());}}).show());
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);box.addView(row,rp);
        }
        ScrollView sc=new ScrollView(this);sc.addView(box);
        sheet[0]=new Sheet(this).setTitle("Papelera y versiones").setView(sc).setPositiveButton("Cerrar",null);sheet[0].show();
    }

    /** Where a finished job's notice leads: its Word or folleto, or its project. */
    private void openJob(org.json.JSONObject d){
        String kind=d.optString("kind");
        if((kind.equals("word")||(kind.equals("batch")&&!d.optBoolean("wantClips",true)))&&!d.optString("editorialFolder").isEmpty()){
            Intent i=new Intent(this,EditorialActivity.class);i.putExtra("completedFolder",d.optString("editorialFolder"));
            if(d.optBoolean("brief")&&(!d.optBoolean("wantWord",true)||!d.has("wantWord")&&kind.equals("word")))i.putExtra("completedOutput","brief");
            startActivity(i);return;}
        String src=d.optString("url").isEmpty()?d.optString("local"):d.optString("url");
        for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts))if(f.key().equals(ProjectFolders.key(src))){showFolder(f);return;}
        showFolders();
    }

    /** The one big invitation: soft teal glow, three clip frames, one clear button. */
    private android.view.View heroCard(){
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
    private LinearLayout.LayoutParams quickParams(int i){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(10);return p;}
    private android.view.View quickAction(int icon,String label,Runnable action){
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
    private android.view.View stat(String number,String label){
        LinearLayout s=new LinearLayout(this);s.setOrientation(LinearLayout.VERTICAL);s.setPadding(dp(16),dp(14),dp(12),dp(14));
        s.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,18));
        TextView n=new TextView(this);n.setText(number);n.setTextSize(24);n.setTextColor(StudioUi.TEXT);n.setTypeface(StudioUi.display(this));s.addView(n);
        TextView l=new TextView(this);l.setText(label);l.setTextSize(12);l.setTextColor(StudioUi.MUTED);s.addView(l);
        return s;
    }

    // ---------- Nuevo proyecto: name from YouTube, drafts ----------
    private boolean settingName,autoNamed,skipDraftAsk;private String editingDraftId,titleFor;
    /** With a YouTube link and no name typed by hand, the project takes the video's exact title. */
    private void fetchYoutubeTitle(String url){
        String id=ProjectFolders.youtubeId(url==null?"":url.trim());
        if(id==null||id.equals(titleFor))return;
        if(projectName.getText().toString().trim().length()>0&&!autoNamed)return;
        titleFor=id;
        new Thread(()->{
            String title=CreateDrafts.youtubeTitle(url);
            if(title==null)return;
            runOnUiThread(()->{
                if(isDestroyed()||!id.equals(ProjectFolders.youtubeId(youtube.getText().toString().trim())))return;
                if(projectName.getText().toString().trim().length()>0&&!autoNamed)return;
                settingName=true;projectName.setText(title);projectName.setSelection(title.length());settingName=false;autoNamed=true;
            });
        },"yt-title").start();
    }
    private boolean createDirty(){
        return projectName!=null&&(projectName.getText().toString().trim().length()>0||youtube.getText().toString().trim().length()>0||automaticLocal!=null);
    }
    private void clearCreateForm(){
        settingName=true;projectName.setText("");settingName=false;autoNamed=false;titleFor=null;
        youtube.setText("");automaticLocal=null;localName.setText("Ningún video elegido");
        semanticFocus.setText("");batchTitle.setText("");editingDraftId=null;saveWizard();
    }
    private void saveCreateDraft(){
        try{
            org.json.JSONObject d=new org.json.JSONObject();
            d.put("id",editingDraftId!=null?editingDraftId:String.valueOf(System.currentTimeMillis()));
            d.put("created",System.currentTimeMillis());
            d.put("name",projectName.getText().toString().trim());d.put("youtube",youtube.getText().toString().trim());
            d.put("local",automaticLocal==null?"":automaticLocal.toString());
            d.put("count",clipCount.getSelectedItemPosition());d.put("duration",clipDuration.getSelectedItemPosition());
            d.put("focus",semanticFocus.getText().toString());d.put("plan",planBits());d.put("batch",true);
            CreateDrafts.save(this,d);
        }catch(Exception ignored){}
    }
    private void openCreateDraft(org.json.JSONObject d){
        clearCreateForm();
        editingDraftId=d.optString("id");
        settingName=true;projectName.setText(d.optString("name"));settingName=false;
        youtube.setText(d.optString("youtube"));
        if(!d.optString("local").isEmpty()){automaticLocal=Uri.parse(d.optString("local"));localName.setText("Video del borrador");}
        clipCount.setSelection(d.optInt("count",3));clipDuration.setSelection(d.optInt("duration",3));syncPills();
        semanticFocus.setText(d.optString("focus"));if(d.has("plan"))planFromBits(d.optInt("plan"));
        skipDraftAsk=true;showPage(createPage);skipDraftAsk=false;
    }
    /** Leaving "Nuevo proyecto" with something written: keep it as a draft or discard it. */
    private void askDraft(Runnable go){
        new Sheet(this).setTitle("¿Guardar como borrador?")
            .setMessage("Lo que escribiste se guarda en Proyectos para terminarlo después.")
            .setNegativeButton("Descartar",(d,w)->{CreateDrafts.delete(this,editingDraftId);clearCreateForm();go.run();})
            .setPositiveButton("Guardar borrador",(d,w)->{saveCreateDraft();clearCreateForm();note("Borrador guardado en Proyectos.");go.run();})
            .setNeutralButton("Seguir editando",null).show();
    }

    private void createLabel(String text){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(13);t.setTextColor(StudioUi.MUTED);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setPadding(dp(4),dp(16),0,dp(8));createPage.addView(t);
    }

    private LinearLayout.LayoutParams tileParams(boolean left){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(left)p.rightMargin=dp(6);else p.leftMargin=dp(6);return p;}
    private TextView homeLabel(String text){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(13);t.setTextColor(StudioUi.MUTED);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setLetterSpacing(0.04f);
        t.setPadding(dp(4),dp(28),0,dp(10));return t;}
    private LinearLayout homeTile(int icon,String title,String subtitle,Runnable action){
        LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(16),dp(16),dp(16),dp(18));tile.setMinimumHeight(dp(140));
        tile.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,20));
        android.widget.ImageView i=new android.widget.ImageView(this);i.setImageResource(icon);
        i.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.ACCENT));
        i.setBackground(StudioUi.shape(this,0x1a5ef0dd,0,14));i.setPadding(dp(10),dp(10),dp(10),dp(10));
        tile.addView(i,new LinearLayout.LayoutParams(dp(44),dp(44)));
        android.view.View gap=new android.view.View(this);tile.addView(gap,new LinearLayout.LayoutParams(1,0,1));
        TextView t=new TextView(this);t.setText(title);t.setTextSize(20);t.setTextColor(StudioUi.TEXT);t.setTypeface(StudioUi.display(this));
        t.setPadding(0,dp(22),0,0);tile.addView(t);
        TextView d=new TextView(this);d.setText(subtitle);d.setTextSize(13);d.setTextColor(StudioUi.MUTED);d.setPadding(0,dp(2),0,0);tile.addView(d);
        tile.setClickable(true);tile.setFocusable(true);tile.setContentDescription(title+", "+subtitle);
        tile.setOnClickListener(v->{if(!working)action.run();});StudioUi.pressable(tile);controls.add(tile);
        return tile;
    }
    /** Shows the "Pendiente" group only with what is visible, with dividers between rows. */
    private void refreshPending(){
        if(pendingCard==null)return;
        boolean any=false;android.view.View previous=null;
        for(int i=0;i<pendingCard.getChildCount();i++){android.view.View r=pendingCard.getChildAt(i);if(r.getVisibility()==android.view.View.VISIBLE)any=true;}
        pendingLabel.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        pendingCard.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
    }
    private void refreshRecent(){
        if(recentStrip==null)return;
        recentStrip.removeAllViews();
        List<ProjectFolders.Folder> list=ProjectFolders.all(this,drafts);
        boolean any=!list.isEmpty();
        recentHeadRow.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        statsRow.removeAllViews();
        int clipsTotal=drafts.names().length,docs=0;
        for(ProjectFolders.Folder f:list)if(ProjectFolders.hasDocument(this,f,"full"))docs++;
        String[][] stats={{String.valueOf(list.size()),list.size()==1?"proyecto":"proyectos"},{String.valueOf(clipsTotal),clipsTotal==1?"clip":"clips"},{String.valueOf(docs),docs==1?"documento":"documentos"}};
        Runnable[] opens={this::showFolders,()->showLibrary("clips"),()->showLibrary("docs")};
        for(int i=0;i<3;i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(10);
            android.view.View st=stat(stats[i][0],stats[i][1]);final Runnable go=opens[i];
            st.setClickable(true);st.setOnClickListener(v->{if(!working)go.run();});StudioUi.pressable(st);statsRow.addView(st,p);}
        statsLabel.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);statsRow.setVisibility(any?android.view.View.VISIBLE:android.view.View.GONE);
        for(int i=0;i<Math.min(6,list.size());i++){
            ProjectFolders.Folder f=list.get(i);
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
            card.addView(coverView(f,16,9),new LinearLayout.LayoutParams(dp(176),-2));
            TextView n=new TextView(this);n.setText(f.name);n.setTextSize(14);n.setTextColor(StudioUi.TEXT);n.setMaxLines(1);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);n.setPadding(0,dp(8),0,0);n.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            card.addView(n,new LinearLayout.LayoutParams(dp(176),-2));
            TextView meta=new TextView(this);meta.setText(folderSummary(f));meta.setTextSize(12);meta.setTextColor(StudioUi.MUTED);
            card.addView(meta,new LinearLayout.LayoutParams(dp(176),-2));
            card.setClickable(true);card.setOnClickListener(v->{if(!working)showFolder(f);});StudioUi.pressable(card);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);if(i>0)p.leftMargin=dp(12);recentStrip.addView(card,p);
        }
    }

    private void actionCard(LinearLayout parent,String title,String subtitle,boolean primary,Runnable action) {
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18),dp(18),dp(18),dp(18));
        card.setBackground(StudioUi.shape(this,primary?StudioUi.ACCENT:StudioUi.SURFACE,0,16));
        TextView heading=new TextView(this);heading.setText(title+"  ›");heading.setTextSize(21);heading.setTypeface(StudioUi.display(this));
        heading.setTextColor(primary?StudioUi.ON_ACCENT:StudioUi.TEXT);card.addView(heading);
        TextView text=new TextView(this);text.setText(subtitle);text.setTextSize(15);text.setTextColor(primary?StudioUi.ON_ACCENT:StudioUi.MUTED);
        text.setPadding(0,dp(10),0,dp(6));card.addView(text);
        card.setFocusable(true);card.setClickable(true);controls.add(card);
        card.setOnClickListener(v->{if(!working)action.run();});StudioUi.pressable(card);StudioUi.add(parent,card);
    }
    private LinearLayout planDesignRow;
    private String chosenDesign(){
        String id=getSharedPreferences("wizard",MODE_PRIVATE).getString("design","");
        for(String[] x:BookletDesign.list(this))if(x[0].equals(id))return id;
        return BookletDesign.active(this);
    }
    private void paintPlanDesign(){
        if(planDesignRow==null||wantBrief==null)return;
        planDesignRow.setVisibility(wantBrief.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);
        StudioUi.rowDetailIn(planDesignRow,BookletDesign.name(this,chosenDesign()));
    }
    private int planBits(){return (wantClips.isChecked()?1:0)|(wantMp4.isChecked()?2:0)|(wantWord.isChecked()?4:0)|(wantBrief.isChecked()?8:0);}
    private void planFromBits(int b){setPlan((b&1)!=0,(b&2)!=0,(b&4)!=0,(b&8)!=0);}
    private void setPlan(boolean clips,boolean mp4,boolean word,boolean brief){
        if(wantClips==null)return;wantClips.setChecked(clips);wantMp4.setChecked(mp4&&clips);wantWord.setChecked(word);wantBrief.setChecked(brief);}
    private String planLabel(){
        java.util.List<String> p=new java.util.ArrayList<>();
        if(wantClips.isChecked())p.add(wantMp4.isChecked()?"clips en MP4":"clips");
        if(wantWord.isChecked())p.add("Word");if(wantBrief.isChecked())p.add("folleto");
        if(p.isEmpty())return "Empezar";
        String j=p.size()==1?p.get(0):String.join(", ",p.subList(0,p.size()-1))+" y "+p.get(p.size()-1);
        return "Hacer "+j;
    }
    private void openEditorial() {
        autosave();
        Intent intent=new Intent(this,EditorialActivity.class);
        intent.putExtra("url",youtube.getText().toString());
        intent.putExtra("dictionary",getPreferences(MODE_PRIVATE).getString("dictionary",""));
        if(automaticLocal!=null)intent.putExtra("local",automaticLocal);
        startActivityForResult(intent,73);
    }
    private void chooseAutomaticVideo() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent,11);
    }
    private void generateAutomatic() {
        final Uri uri=automaticLocal;
        String entered=youtube.getText().toString().trim();
        final String url;
        if(uri==null) {
            try{url=YouTubeEngine.checkUrl(entered);}
            catch(Exception e){note("Elige un video o pega un enlace válido.");return;}
        }else url="";
        final String folderName=projectName.getText().toString().trim();
        if(folderName.isEmpty()){note("Escribe el nombre del proyecto.");projectName.requestFocus();return;}
        try{currentFolder=ProjectFolders.ensure(this,uri!=null?uri.toString():url,folderName);}catch(Exception e){note("No se pudo crear la carpeta del proyecto.");return;}
        final int count=clipCount.getSelectedItemPosition()+1;
        final int limit=new int[]{15,30,45,60,90,120,180}[clipDuration.getSelectedItemPosition()];
        final String focus=semanticFocus.getText().toString();
        final String rules=getPreferences(MODE_PRIVATE).getString("dictionary","");
        final boolean ai=semanticSearch.isChecked();
        final boolean deep="ia".equals(pickerChoice);
        final WhisperEngine.Model selected=WhisperEngine.Model.values()[model.getSelectedItemPosition()];
        getPreferences(MODE_PRIVATE).edit().putInt("model",model.getSelectedItemPosition()).putBoolean("semantic",ai).apply();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            if(!wantClips.isChecked()&&!wantWord.isChecked()&&!wantBrief.isChecked()){note("Marca al menos una opción: clips, Word o folleto.");return;}
            options.put("kind","batch");
            options.put("wantClips",wantClips.isChecked());options.put("wantMp4",wantMp4.isChecked()&&wantClips.isChecked());
            options.put("wantWord",wantWord.isChecked());options.put("brief",wantBrief.isChecked());options.put("redact",true);
            if(wantBrief.isChecked())options.put("design",chosenDesign());
            options.put("language",ClassLanguage.current(this));
            options.put("title",batchTitle.getText().toString().trim().isEmpty()?"Conferencia":batchTitle.getText().toString().trim());
            options.put("local",uri==null?"":uri.toString());options.put("url",url);
            options.put("count",count);options.put("limit",limit);options.put("focus",focus);
            options.put("dictionary",rules);options.put("semantic",ai);options.put("deep",deep);options.put("picker",pickerChoice);
            options.put("model",selected.name());
            autosave();submit(options);
            CreateDrafts.delete(this,editingDraftId);clearCreateForm();showPage(homePage);
        }catch(Exception e){note(e.getMessage());jobMenu();}
    }
    /** Starts the job, or puts it in line when another one is running or waiting to be resumed. */
    private void submit(org.json.JSONObject options)throws Exception{
        if(ProcessingJob.occupied(this)){
            int place=ProcessingJob.enqueue(this,options);
            Popup.show(this,true,"Quedó en la fila",place==1?"Empieza en cuanto termine la tarea de ahora.":"Va en el lugar "+place+". Empieza cuando terminen las de antes.","Entendido",null,null,null);
            refreshJob();return;
        }
        ProcessingJob.create(this,options);startProcessing();
    }
    private void startProcessing(){
        ProcessingService.start(this);
        if(!askBackgroundData())askBatteryExemption();
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},707);
    }
    /** Data Saver / "background data" off freezes downloads the moment you leave the app. */
    private boolean askBackgroundData(){
        android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        if(cm==null||!cm.isActiveNetworkMetered())return false;
        if(cm.getRestrictBackgroundStatus()!=android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)return false;
        new Sheet(this).setTitle("Descargar en segundo plano")
            .setMessage("Tu teléfono no deja que Derashtudio use datos móviles cuando sales de la app, así que la descarga se detiene. Permite «datos en segundo plano» o conéctate a Wi-Fi.")
            .setNegativeButton("Ahora no",(d,w)->askBatteryExemption())
            .setPositiveButton("Permitir",(d,w)->{
                try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS,Uri.parse("package:"+getPackageName())));}
                catch(Exception e){try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}}
            }).show();
        return true;
    }
    /** Samsung and others pause long tasks of "optimized" apps; ask once to be left alone while processing. */
    private void askBatteryExemption(){
        android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
        if(pm==null||pm.isIgnoringBatteryOptimizations(getPackageName()))return;
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        if(prefs.getBoolean("batteryAsked",false))return;
        prefs.edit().putBoolean("batteryAsked",true).apply();
        new Sheet(this).setTitle("Trabajar en segundo plano")
            .setMessage("Para que el procesamiento siga con la pantalla apagada o mientras usas otras apps, permite que Derashtudio no tenga restricciones de batería. Solo consume batería mientras procesa.")
            .setNegativeButton("Ahora no",null)
            .setPositiveButton("Permitir",(d,w)->{
                try{startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:"+getPackageName())));}
                catch(Exception e){try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception ignored){}}
            }).show();
    }
    private void refreshJob(){
        if(isDestroyed()||jobStatus==null)return;
        ProcessingJob j=ProcessingJob.read(this);
        String state=j==null?"":j.data.optString("state"),message=j==null?"":j.data.optString("message");
        // While it runs, the top bar shows it (tap to pause). The row only appears when it needs a decision.
        paintReady(j);
        boolean needsAction=j!=null&&!ProcessingService.running&&j.pending();
        jobRow.setVisibility(needsAction?android.view.View.VISIBLE:android.view.View.GONE);
        String jobName=j==null?"":jobLabel(j.data);
        if(needsAction)StudioUi.rowDetail(jobRow,(jobName.isEmpty()?"":jobName+" · ")+(state.equals("error")?"Toca para ver qué pasó":"Toca para reanudar"));
        ((TextView)((LinearLayout)jobRow.getChildAt(0)).getChildAt(0)).setText(state.equals("error")?"Se detuvo una tarea":"Tarea en pausa");
        int partial=j==null?0:j.clips().size();
        boolean showReady=j!=null&&ProcessingService.running&&partial>0;
        readyRow.setVisibility(showReady&&activePage==homePage?android.view.View.VISIBLE:android.view.View.GONE);
        refreshPending();
        if(showReady){
            ((TextView)((LinearLayout)readyRow.getChildAt(0)).getChildAt(0)).setText(partial+(partial==1?" clip listo":" clips listos"));
            StudioUi.rowDetail(readyRow,"Puedes verlos mientras se preparan los demás");
            if(partial!=shownPartial&&activePage==resultsPage&&!working){shownPartial=partial;resultCards.removeAllViews();showResults(j.clips(),"Se siguen preparando los demás. Ya puedes elegir el estilo.");}
        }
        if(j==null)return;
        jobStatus.setText(message);
        if(ProcessingService.running&&!working&&ProcessingService.stopping){
            progressPanel.paused(ProcessingService.cancelAfterStop?"Cancelando…":"Pausando… lo avanzado queda guardado",Math.max(0,j.data.optInt("overallPercent",0)));
            progressPanel.cancelVisible(false);}
        else if(ProcessingService.running&&!working){progressPanel.busy(true);progressPanel.cancelVisible(true);askPerson(j);
            // One number for the whole project (never goes back) + time left; the stage text loses its own percent.
            if(j.data.has("overallPercent")){int pct=j.data.optInt("overallPercent");
                String stage=message.replaceAll("\\s*\\(\\d{1,3}%[^)]*\\)","").replaceAll("\\s*\\d{1,3}\\s*%","").trim();
                // Which job it is, first: with several in line, "Clip" or "Word" alone said nothing.
                String eta=j.data.optString("eta","calculando tiempo");
                progressPanel.show((jobName.isEmpty()?"":jobName+" · ")+pct+"%"+(eta.isEmpty()?"":" · "+eta)+queueNote()+"\n"+stage,pct);}
            else progressPanel.show(message);}
        else if(!working&&j.pending()){
            // Any unfinished job shows here with its way back, also one cut off when Android closed the app
            // (it stays marked "running" though nothing is running).
            // A job stopped by an error also stays on screen with its way back (it used to vanish after an update).
            int pct=j.data.optInt("overallPercent",-1);
            progressPanel.cancelVisible(true);
            progressPanel.paused((state.equals("error")?"Se detuvo por un error":state.equals("paused")?"En pausa":"Se interrumpió")+(pct>=0?" · "+pct+"%":"")+" · toca para reanudar"+queueNote(),Math.max(0,pct));}
        else if(!working){progressPanel.busy(false);progressPanel.clearStopped();progressPanel.cancelVisible(false);}
        if(state.equals("error")&&!working&&!("err"+j.id+j.data.optString("message")).equals(lastErrorShown)){
            lastErrorShown="err"+j.id+j.data.optString("message");
            Notices.add(this,"err-"+j.id,jobLabel(j.data),"Se detuvo por un error: "+message.replace(" · Puedes reanudar desde Inicio.","")+" · toca para reanudar",true,j.data);paintBell();
            Popup.show(this,false,"Se detuvo por un error",message.replace(" · Puedes reanudar desde Inicio.",""),"Reanudar",
                    ()->{try{startProcessing();}catch(Exception e){note(e.getMessage());}},"Después",null);
        }
        // A finished job is shown once, not every time the app opens.
        if(lastJobResult==null)lastJobResult=getSharedPreferences("home",MODE_PRIVATE).getString("lastShownJob","");
        if(state.equals("done")&&!j.id.equals(lastJobResult)){
            lastJobResult=j.id;getSharedPreferences("home",MODE_PRIVATE).edit().putString("lastShownJob",j.id).apply();quietSync(true);
            if(j.data.optString("kind").equals("redo")){
                // Redone clip open on screen: its new subtitles appear right away.
                org.json.JSONObject redone=j.data.optJSONObject("redone");
                if(redone!=null&&openProjectName!=null&&redone.has(openProjectName)&&activePage==editPage&&!working){
                    caption.setText(redone.optString(openProjectName));refreshCaptions();autosave();}
                note(cleanSummary(message));
                return;
            }
            if(!j.clips().isEmpty()&&!working&&activePage==homePage)showResults(j.clips(),message);
            else if(!working){String kind=j.data.optString("kind");
                String what=kind.equals("word")?(j.data.optBoolean("brief")&&!j.data.optBoolean("wantWord",true)?"Tu folleto está listo":"Tu Word está listo"):"Listo";
                Popup.show(this,true,what,cleanSummary(message),"Ver",()->{if(j.data.optString("editorialFolder").isEmpty())return;
                    Intent i=new Intent(this,EditorialActivity.class);i.putExtra("completedFolder",j.data.optString("editorialFolder"));startActivity(i);},"Cerrar",null);}
        }
    }
    private String lastErrorShown="";
    private void manageModels(){
        if(working||ProcessingService.running){note("Pausa el procesamiento antes de administrar los modelos.");return;}
        File[] candidates=ModelStorage.files(this);
        if(candidates.length==0){note("Todavía no hay modelos descargados.");return;}
        String[] names=new String[candidates.length];boolean[] checked=new boolean[names.length];
        int quality=getPreferences(MODE_PRIVATE).getInt("model",2);
        for(int i=0;i<names.length;i++){
            String n=candidates[i].getName(),size=android.text.format.Formatter.formatFileSize(this,candidates[i].length()),label,note;boolean obsolete=false;
            if(n.contains("tiny")){label="Transcripción · Español e inglés · Rápida";note=quality==0?"La que usas ahora":"No la usas · puedes borrarla";obsolete=quality!=0;}
            else if(n.contains("base")){label="Transcripción · Español e inglés · Normal";note=quality==1?"La que usas ahora":"No la usas · puedes borrarla";obsolete=quality!=1;}
            else if(n.contains("ivrit")){label="Transcripción · Hebreo";note="Solo para clases en hebreo · si no las haces, puedes borrarla";}
            else if(n.contains("turbo")){label="Transcripción · Español e inglés · Máxima";note=quality==3?"La que usas ahora":"No la usas · puedes borrarla";obsolete=quality!=3;}
            else if(n.contains("small")){label="Transcripción · Español e inglés · Precisa";note=quality==2?"La que usas ahora · recomendada":"Recomendada para nombres hebreos";}
            else if(n.startsWith("gemma-4")){label="Redacción del Word · todos los idiomas";note="Escribe el Word y el folleto sin internet";}
            else if(n.startsWith("Qwen3-")){label="Redacción anterior";note="Ya no se usa · bórrala";obsolete=true;}
            else if(n.contains("2B")){label="Redacción en el teléfono";note="Escribe el Word sin internet y revisa clips";}
            else if(n.contains("4B")){label="Redacción fina";note="Solo si activas «Redacción fina»";}
            else if(n.endsWith(".onnx")||n.startsWith("tokenizer")){label="Buscar por tema"+(n.endsWith(".onnx")?"":" (diccionario)");note="Ayuda a elegir clips sin internet";}
            else{label=n;note="";}
            names[i]=label+" · "+size+(note.isEmpty()?"":"\n"+note);
            checked[i]=obsolete;
        }
        new Sheet(this).setTitle("IA descargadas").setMessage("Marca las que quieras borrar. Si después la necesitas, se descarga otra vez sola.")
            .setMultiChoiceItems(names,checked,(d,i,value)->checked[i]=value)
            .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{
                if(ProcessingService.running||working){note("Hay procesamiento activo.");return;}
                new Sheet(this).setTitle("Liberar almacenamiento").setMessage("Se eliminarán únicamente los modelos seleccionados. Tus videos, Word y proyectos se conservarán. Se descargarán otra vez si los necesitas.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(x,y)->{
                        if(ProcessingService.running||working)return;
                        try{long freed=ModelStorage.remove(this,candidates,checked);note("Espacio liberado: "+android.text.format.Formatter.formatFileSize(this,freed));}
                        catch(Exception|LinkageError e){note("Almacenamiento: "+e.getMessage());}
                    }).show();
            }).show();
    }
    private void sharePublished(ProcessingJob job){
        org.json.JSONObject items=job.data.optJSONObject("published");
        if(items==null||items.length()==0){note("Aún no hay archivos exportados.");return;}
        List<String> keys=new ArrayList<>();java.util.Iterator<String> iterator=items.keys();while(iterator.hasNext())keys.add(iterator.next());
        String[] labels=new String[keys.size()];
        for(int i=0;i<labels.length;i++){String k=keys.get(i);labels[i]=k.equals("full")?"Documento Word":k.equals("brief")?"Folleto Word":"Video "+(job.clips().indexOf(k)+1);}
        new Sheet(this).setTitle("Compartir archivo").setItems(labels,(d,index)->{
            String k=keys.get(index);Uri uri=Uri.parse(items.optString(k));
            if(k.startsWith("clip_")){ShareTargets.video(this,uri);return;}
            Intent send=new Intent(Intent.ACTION_SEND);send.setType(k.startsWith("clip_")?"video/mp4":"application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            send.putExtra(Intent.EXTRA_STREAM,uri);send.setClipData(android.content.ClipData.newRawUri("Derashtudio",uri));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(send,"Compartir"));
        }).setNegativeButton("Cerrar",null).show();
    }
    private void jobMenu(){
        ProcessingJob j=ProcessingJob.read(this);
        if(j==null){note("No hay una tarea pendiente.");return;}
        if(ProcessingService.running||j.pending()||ProcessingJob.queue(this).length()>0){taskPanel();return;}
        String message=j.data.optString("message");
        org.json.JSONArray line=ProcessingJob.queue(this);
        Sheet d=new Sheet(this).setTitle("Procesamiento").setMessage(message+(line.length()>0?"\n\nEn la fila: "+queueTitles(line):"")).setNeutralButton("Cerrar",null);
        if(ProcessingService.running)d.setPositiveButton("Pausar",(x,w)->{ProcessingService.pause(this);progressPanel.paused("Pausando… lo avanzado queda guardado",progressPanel.bar.getProgress());progressPanel.cancelVisible(false);});
        else if(j.pending())d.setPositiveButton("Reanudar",(x,w)->{try{startProcessing();}catch(Exception e){note(e.getMessage());}})
                .setNegativeButton("Descartar",(x,w)->{try{ProcessingService.cancel(this);progressPanel.clearStopped();refreshJob();}catch(Exception e){note(e.getMessage());}});
        if(line.length()>0&&!j.pending()&&!ProcessingService.running)d.setPositiveButton("Empezar la fila",(x,w)->startProcessing());
        if(line.length()>0)d.setNeutralButton("Ver la fila",(x,w)->showQueue());
        else if(!j.clips().isEmpty())d.setPositiveButton("Ver clips",(x,w)->showResults(j.clips(),message));
        if(!ProcessingService.running&&!j.data.optString("editorialFolder").isEmpty()&&!j.pending())d.setNegativeButton("Abrir Word",(x,w)->{Intent i=new Intent(this,EditorialActivity.class);i.putExtra("completedFolder",j.data.optString("editorialFolder"));
                if(!j.data.optBoolean("wantWord",true)&&j.data.optBoolean("brief"))i.putExtra("completedOutput","brief");startActivity(i);});
        if(!ProcessingService.running&&j.data.optJSONObject("published")!=null&&!j.pending())d.setNeutralButton("Compartir archivos",(x,w)->sharePublished(j));
        d.show();
    }
    private void showLibrary(){ showFolders(); }
    private void confirmCancel(){
        new Sheet(this).setTitle("¿Cancelar esta tarea?").setMessage("Se detiene y se quita. Lo que ya quedó guardado en el proyecto se conserva."+(ProcessingJob.queue(this).length()>0?" Luego empieza la siguiente de la fila.":""))
            .setNegativeButton("Seguir",null).setPositiveButton("Cancelar tarea",(d,w)->{
                try{ProcessingService.cancel(this);}catch(Exception e){note(e.getMessage());}
                if(ProcessingService.running)progressPanel.paused("Cancelando…",progressPanel.bar.getProgress());else progressPanel.clearStopped();
                progressPanel.cancelVisible(false);refreshJob();}).show();
    }
    /** What kind of job it is, in words: "Word y folleto", "Folleto", "Clips", "Rehacer clip"… */
    private static String jobKind(org.json.JSONObject d){
        String k=d.optString("kind","clips");
        switch(k){
            case "word":return d.optBoolean("brief")?(d.has("wantWord")&&d.optBoolean("wantWord")?"Word y folleto":"Folleto"):"Word";
            case "redo":return "Rehacer clip";
            case "export":return "Exportar clips";
            case "batch":return "Proyecto nuevo";
            default:return "Clips";
        }
    }
    /** Kind and name together, so a job always says what it is: "Word y folleto · La ultima guerra". */
    private static String jobLabel(org.json.JSONObject d){
        String kind=jobKind(d),title=d.optString("title",d.optString("projectName","")).trim();
        if(title.isEmpty())return kind;
        return title.startsWith(kind)?title:kind+" · "+title;
    }
    private String queueNote(){int n=ProcessingJob.queue(this).length();return n==0?"":" · "+n+" en la fila";}
    private static String queueTitles(org.json.JSONArray q){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);if(o==null)continue;if(b.length()>0)b.append(", ");
            b.append(o.optString("title",o.optString("kind").equals("export")?"Exportar clips":"Tarea"));}
        return b.toString();
    }
    /**
     * Tapping the mini bar: what is being done now (pause or resume, cancel) and the line after it, which you can
     * reorder or trim.
     */
    private void taskPanel(){
        ProcessingJob j=ProcessingJob.read(this);
        org.json.JSONArray q=ProcessingJob.queue(this);
        boolean running=ProcessingService.running,pending=j!=null&&j.pending();
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        Runnable again=()->{if(sheet[0]!=null)sheet[0].dismiss();handler.postDelayed(this::taskPanel,220);};
        if(j!=null&&(running||pending)){
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(14),dp(12),dp(14),dp(10));
            boolean stopped=!running||ProcessingService.stopping;
            card.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,stopped?StudioUi.ALERT:0,14));
            LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=new TextView(this);name.setText(jobLabel(j.data));name.setTextSize(15);name.setTextColor(StudioUi.TEXT);
            name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            int pct=Math.max(0,j.data.optInt("overallPercent",0));
            TextView pv=new TextView(this);pv.setText(pct+"%");pv.setTextSize(14);pv.setTextColor(stopped?StudioUi.ALERT:StudioUi.ACCENT);top.addView(pv);
            card.addView(top);
            ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(pct);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(stopped?StudioUi.ALERT:StudioUi.ACCENT));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(StudioUi.TRACK));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(4));bp.topMargin=dp(8);bp.bottomMargin=dp(8);card.addView(bar,bp);
            TextView detail=new TextView(this);
            String msg=j.data.optString("message").replaceAll("\\s*\\(\\d{1,3}%[^)]*\\)","");
            detail.setText(running?(j.data.optString("eta","").isEmpty()?msg:j.data.optString("eta")+" · "+msg):(j.data.optString("state").equals("error")?"Se detuvo por un error":"En pausa"));
            detail.setTextSize(13);detail.setTextColor(StudioUi.MUTED);detail.setMaxLines(2);card.addView(detail);
            LinearLayout buttons=new LinearLayout(this);buttons.setGravity(Gravity.END);buttons.setPadding(0,dp(6),0,0);
            TextView pause=new TextView(this);pause.setText(running?"Pausar":"Reanudar");pause.setTextSize(14);pause.setTextColor(StudioUi.TEXT);pause.setPadding(dp(12),dp(10),dp(12),dp(10));
            pause.setOnClickListener(v->{if(ProcessingService.running){ProcessingService.pause(this);progressPanel.paused("Pausando… lo avanzado queda guardado",progressPanel.bar.getProgress());progressPanel.cancelVisible(false);}
                else try{startProcessing();}catch(Exception e){note(e.getMessage());}
                if(sheet[0]!=null)sheet[0].dismiss();});
            TextView cancel=new TextView(this);cancel.setText("Cancelar");cancel.setTextSize(14);cancel.setTextColor(StudioUi.ALERT);cancel.setPadding(dp(12),dp(10),dp(4),dp(10));
            cancel.setOnClickListener(v->{if(sheet[0]!=null)sheet[0].dismiss();confirmCancel();});
            if(!ProcessingService.stopping)buttons.addView(pause);buttons.addView(cancel);
            card.addView(buttons);
            box.addView(card);
        }
        if(q.length()>0){
            TextView head=new TextView(this);head.setText("En fila");head.setTextSize(13);head.setTextColor(StudioUi.MUTED);head.setPadding(dp(2),dp(18),0,dp(4));box.addView(head);
            for(int i=0;i<q.length();i++){
                org.json.JSONObject o=q.optJSONObject(i);String k=o==null?"":o.optString("kind");
                String what=o==null?"Tarea":jobKind(o);
                String title=o==null?"Tarea":jobLabel(o);
                // Each waiting job: its place and name, and under it three clear buttons with words (Antes, Después,
                // Quitar); the arrows alone were hard to notice.
                LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(dp(12),dp(10),dp(12),dp(10));
                row.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,0,12));
                TextView t=new TextView(this);t.setText((i+1)+"  "+(title.startsWith(what)?title:what+" · "+title));t.setTextSize(14);t.setTextColor(StudioUi.TEXT);
                t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(t);
                LinearLayout buttons=new LinearLayout(this);buttons.setPadding(0,dp(8),0,0);
                final int at=i;
                String[] names={"↑  Antes","↓  Después","✕  Quitar"};
                for(int b=0;b<3;b++){
                    boolean off=(b==0&&i==0)||(b==1&&i==q.length()-1);
                    TextView bt=new TextView(this);bt.setText(names[b]);bt.setTextSize(13);bt.setGravity(Gravity.CENTER);
                    int color=b==2?StudioUi.ALERT:StudioUi.TEXT;
                    bt.setTextColor(off?StudioUi.TRACK:color);
                    bt.setBackground(StudioUi.shape(this,0,b==2?StudioUi.ALERT:StudioUi.TRACK,18));
                    bt.setEnabled(!off);
                    LinearLayout.LayoutParams bp2=new LinearLayout.LayoutParams(0,dp(36),1);if(b>0)bp2.leftMargin=dp(6);
                    final int which=b;
                    final String label=t.getText().toString();
                    bt.setOnClickListener(v->{StudioUi.haptic(v,false);
                        // Taking a job out of the line asks first (it is easy to tap by mistake).
                        if(which==2){new Sheet(this).setTitle("¿Quitar de la fila?").setMessage(label+"\n\nNo se hará.").setNegativeButton("Dejarla",null)
                            .setPositiveButton("Quitar",(x,y)->{try{ProcessingJob.unqueue(this,at);}catch(Exception e){note(e.getMessage());}refreshJob();again.run();}).show();return;}
                        try{ProcessingJob.move(this,at,which==0?-1:1);}catch(Exception e){note(e.getMessage());}
                        refreshJob();again.run();});
                    buttons.addView(bt,bp2);
                }
                row.addView(buttons);
                LinearLayout.LayoutParams rp2=new LinearLayout.LayoutParams(-1,-2);rp2.bottomMargin=dp(8);
                box.addView(row,rp2);
            }
            if(!running&&!pending){TextView start=new TextView(this);start.setText("Empezar la fila");start.setTextSize(14);start.setTextColor(StudioUi.ACCENT);start.setPadding(dp(2),dp(14),0,dp(4));
                start.setOnClickListener(v->{if(sheet[0]!=null)sheet[0].dismiss();startProcessing();});box.addView(start);}
        }
        sheet[0]=new Sheet(this).setTitle(running?"Trabajando ahora":pending?"Tarea detenida":"En la fila").setView(box).setNegativeButton("Cerrar",null);
        sheet[0].show();
    }
    /** The jobs waiting their turn; tap one to take it out of the line. */
    private void showQueue(){
        org.json.JSONArray q=ProcessingJob.queue(this);
        if(q.length()==0){note("No hay nada en la fila.");return;}
        CharSequence[] items=new CharSequence[q.length()];
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);String k=o==null?"":o.optString("kind");
            String what=k.equals("export")?"Exportar clips":k.equals("word")?"Word":"Clase";
            items[i]=(i+1)+". "+(o==null?"Tarea":o.optString("title",what))+" · "+what;}
        new Sheet(this).setTitle("En la fila").setMessage("Se hacen en este orden, una tras otra. Toca una para quitarla.").setItems(items,(x,w)->
            new Sheet(this).setTitle("¿Quitar de la fila?").setMessage(items[w].toString()).setNegativeButton("Cancelar",null)
                .setPositiveButton("Quitar",(y,z)->{try{ProcessingJob.unqueue(this,w);refreshJob();}catch(Exception e){note(e.getMessage());}}).show())
            .setNegativeButton("Cerrar",null).show();
    }

    /** Projects tab: one card per video, with its cover, name and what it contains. */
    private LinearLayout folderGrid;
    private void showFolders(){
        foldersPage.removeAllViews();currentFolder=null;folderGrid=null;cloudIcons.clear();libraryKind=null;
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ht=new TextView(this);ht.setText("Proyectos");ht.setTextSize(24);ht.setTextColor(StudioUi.TEXT);ht.setTypeface(StudioUi.display(this));
        head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));
        TextView plus=new TextView(this);plus.setText("+");plus.setTextSize(24);plus.setGravity(Gravity.CENTER);plus.setTextColor(StudioUi.ON_ACCENT);
        plus.setBackground(StudioUi.shape(this,StudioUi.ACCENT,0,22));plus.setContentDescription("Nuevo proyecto");plus.setIncludeFontPadding(false);
        plus.setOnClickListener(v->{if(!working)showPage(createPage);});StudioUi.pressable(plus);
        head.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(8);hp.bottomMargin=dp(14);foldersPage.addView(head,hp);
        List<org.json.JSONObject> drafts2=CreateDrafts.all(this);
        List<ProjectFolders.Folder> list=ProjectFolders.all(this,drafts);
        if(list.isEmpty()&&drafts2.isEmpty()){label(foldersPage,"Todavía no hay proyectos. Toca + para crear uno.");showPage(foldersPage);return;}
        if(!drafts2.isEmpty()){
            TextView dl=homeLabel("Borradores");dl.setPadding(dp(4),0,0,dp(10));foldersPage.addView(dl);
            android.widget.HorizontalScrollView hs=new android.widget.HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
            LinearLayout strip=new LinearLayout(this);hs.addView(strip);
            for(int i=0;i<drafts2.size();i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);if(i>0)p.leftMargin=dp(12);strip.addView(draftCard(drafts2.get(i)),p);}
            LinearLayout.LayoutParams hsp=new LinearLayout.LayoutParams(-1,-2);hsp.bottomMargin=dp(22);foldersPage.addView(hs,hsp);
            if(!list.isEmpty()){TextView pl=homeLabel("Proyectos");pl.setPadding(dp(4),0,0,dp(10));foldersPage.addView(pl);}
        }
        if(list.isEmpty()){showPage(foldersPage);return;}
        if(list.size()>2){
            EditText search=StudioUi.search(this,"Buscar proyecto",q->{folderQuery=q;fillFolders(list);});
            search.setText(folderQuery);
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.bottomMargin=dp(16);foldersPage.addView(search,sp);
        }
        folderGrid=new LinearLayout(this);folderGrid.setOrientation(LinearLayout.VERTICAL);foldersPage.addView(folderGrid);
        fillFolders(list);
        showPage(foldersPage);StudioUi.stagger(folderGrid);
    }

    private void fillFolders(List<ProjectFolders.Folder> all){
        LinearLayout grid=folderGrid;if(grid==null)return;grid.removeAllViews();
        String q=StudioUi.fold(folderQuery).trim();
        List<ProjectFolders.Folder> list=new ArrayList<>();
        for(ProjectFolders.Folder f:all)if(q.isEmpty()||StudioUi.fold(f.name).contains(q))list.add(f);
        if(list.isEmpty()){TextView none=new TextView(this);none.setText("Ningún proyecto se llama así.");none.setTextColor(StudioUi.MUTED);
            none.setTextSize(15);none.setPadding(dp(4),dp(12),0,0);grid.addView(none);return;}
        LinearLayout row=null;
        // Columns follow the real width: 2 on phones, 3-4 on tablets.
        int cols=Math.max(2,Math.min(4,(int)(contentWidthDp()/230)));
        for(int i=0;i<list.size();i++){
            if(i%cols==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(this,16);grid.addView(row,rp);}
            ProjectFolders.Folder f=list.get(i);
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
            android.widget.ImageView cover=coverView(f,16,9);card.addView(cover);
            LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout texts=new LinearLayout(this);texts.setOrientation(LinearLayout.VERTICAL);
            TextView name=new TextView(this);name.setText(f.name);name.setTextSize(15);name.setTextColor(StudioUi.TEXT);name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));name.setPadding(0,StudioUi.dp(this,8),0,0);texts.addView(name);
            TextView meta=new TextView(this);meta.setTextSize(12);meta.setTextColor(StudioUi.MUTED);meta.setText(folderSummary(f));texts.addView(meta);
            info.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(22),dp(22));ip.topMargin=dp(10);
            info.addView(cloudIcon(()->folderCloud(f)),ip);
            info.addView(dots(()->folderMenu(f,true)));
            card.addView(info);
            card.setClickable(true);card.setOnClickListener(v->{if(!working)showFolder(f);});StudioUi.pressable(card);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);
            if(i%cols>0)cp.leftMargin=StudioUi.dp(this,16);
            row.addView(card,cp);
        }
        while(row!=null&&row.getChildCount()<cols){android.view.View spacer=new android.view.View(this);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,1,1);sp.leftMargin=StudioUi.dp(this,16);row.addView(spacer,sp);}
    }

    /** Grey cover with "Borrador" written on it; the video's thumbnail, if any, shows through in grey. */
    private android.view.View draftCard(org.json.JSONObject d){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        FrameLayout cover=new FrameLayout(this);cover.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,0,14));cover.setClipToOutline(true);
        String yt=d.optString("youtube");
        if(ProjectFolders.youtubeId(yt)!=null){
            android.widget.ImageView img=new android.widget.ImageView(this);img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            android.graphics.ColorMatrix gray=new android.graphics.ColorMatrix();gray.setSaturation(0);
            img.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));img.setAlpha(0.35f);
            ProjectFolders.Folder tmp=new ProjectFolders.Folder();tmp.source=yt;tmp.name="";tmp.id="";
            Thumbs.into(img,()->ProjectFolders.cover(getApplicationContext(),tmp));
            cover.addView(img,new FrameLayout.LayoutParams(-1,-1));
        }
        TextView tag=new TextView(this);tag.setText("BORRADOR");tag.setTextSize(13);tag.setLetterSpacing(0.15f);tag.setTextColor(0xffd0d0d0);
        tag.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        cover.addView(tag,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        card.addView(cover,new LinearLayout.LayoutParams(dp(176),dp(99)));
        LinearLayout info=new LinearLayout(this);
        TextView n=new TextView(this);String name=d.optString("name");n.setText(name.isEmpty()?"Sin nombre":name);n.setTextSize(14);
        n.setTextColor(StudioUi.TEXT);n.setMaxLines(1);n.setEllipsize(android.text.TextUtils.TruncateAt.END);n.setPadding(0,dp(8),0,0);
        info.addView(n,new LinearLayout.LayoutParams(0,-2,1));
        info.addView(dots(()->menu(menuAnchor,new String[]{"Continuar","Eliminar borrador"},new Runnable[]{()->openCreateDraft(d),()->{CreateDrafts.delete(this,d.optString("id"));showFolders();}})));
        card.addView(info,new LinearLayout.LayoutParams(dp(176),-2));
        card.setClickable(true);card.setOnClickListener(v->{if(!working)openCreateDraft(d);});StudioUi.pressable(card);
        return card;
    }

    private android.widget.ImageView coverView(ProjectFolders.Folder f,int w,int h){
        android.widget.ImageView cover=new android.widget.ImageView(this){
            @Override protected void onMeasure(int ws,int hs){int width=MeasureSpec.getSize(ws);int height=width*h/w;int max=getResources().getDisplayMetrics().heightPixels*2/5;setMeasuredDimension(width,Math.min(height,max));}
        };
        cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,14));cover.setClipToOutline(true);
        DraftStore store=drafts;android.content.Context app=getApplicationContext();
        Thumbs.into(cover,"folder-"+f.key(),()->{
            android.graphics.Bitmap b=ProjectFolders.cover(app,f);
            // The class is on the other device: the first clip's picture (from its cloud piece) stands in.
            if(b==null)for(String clip:ProjectFolders.clips(store,f)){try{b=ProjectFolders.clipCover(app,clip,store.load(clip));}catch(Exception ignored){}if(b!=null)break;}
            return b;});
        return cover;
    }

    /** Cloud icon: ✓ everything is in the cloud, ↑ still uploading, ↓ in the cloud but not on this device yet. */
    private final List<Object[]> cloudIcons=new ArrayList<>();
    private android.widget.ImageView cloudIcon(java.util.function.Supplier<CloudMedia.State> state){
        android.widget.ImageView v=new android.widget.ImageView(this);v.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        cloudIcons.add(new Object[]{v,state});paintCloud(v,state.get());return v;
    }
    private void paintCloud(android.widget.ImageView v,CloudMedia.State s){
        if(s==CloudMedia.State.OFF||s==CloudMedia.State.MISSING){v.setVisibility(android.view.View.GONE);return;}
        v.setVisibility(android.view.View.VISIBLE);
        v.setImageResource(s==CloudMedia.State.DONE?R.drawable.ic_cloud_done:s==CloudMedia.State.UPLOADING?R.drawable.ic_cloud_up:R.drawable.ic_cloud_down);
        v.setColorFilter(s==CloudMedia.State.DONE?StudioUi.MUTED:StudioUi.ACCENT);
        v.setContentDescription(s==CloudMedia.State.DONE?"Guardado en la nube":s==CloudMedia.State.UPLOADING?"Falta subir a la nube":"En la nube, sin bajar a este aparato");
    }
    @SuppressWarnings("unchecked")
    private void refreshCloudIcons(){
        for(Object[] o:cloudIcons)paintCloud((android.widget.ImageView)o[0],((java.util.function.Supplier<CloudMedia.State>)o[1]).get());
    }
    /** A project's icon sums up its clips. */
    private CloudMedia.State folderCloud(ProjectFolders.Folder f){
        boolean any=false,up=false,down=false;
        for(String clip:ProjectFolders.clips(drafts,f)){
            CloudMedia.State s;try{s=CloudMedia.state(this,clip,drafts.load(clip));}catch(Exception e){continue;}
            if(s==CloudMedia.State.OFF)return s;
            if(s==CloudMedia.State.UPLOADING)up=true;else if(s==CloudMedia.State.IN_CLOUD)down=true;else if(s==CloudMedia.State.DONE)any=true;
        }
        return up?CloudMedia.State.UPLOADING:down?CloudMedia.State.IN_CLOUD:any?CloudMedia.State.DONE:CloudMedia.State.OFF;
    }

    private String folderSummary(ProjectFolders.Folder f){
        int clips=ProjectFolders.clips(drafts,f).size();
        EditorialProject full=ProjectFolders.document(this,f,"full"),brief=ProjectFolders.document(this,f,"brief");
        List<String> parts=new ArrayList<>();
        parts.add(clips==1?"1 clip":clips+" clips");
        if(full!=null&&!full.text("full").trim().isEmpty())parts.add("Word");
        if(brief!=null&&!brief.text("brief").trim().isEmpty())parts.add("Folleto");
        return String.join(" · ",parts);
    }

    /** Inside a project: cover, name and the three sections. */
    private void showFolder(ProjectFolders.Folder f){
        currentFolder=f;folderPage.removeAllViews();cloudIcons.clear();libraryKind=null;
        folderPage.addView(coverView(f,16,9));
        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(0,StudioUi.dp(this,14),0,StudioUi.dp(this,16));
        TextView name=new TextView(this);name.setText(f.name);name.setTextSize(24);name.setTextColor(StudioUi.TEXT);name.setTypeface(StudioUi.display(this));
        header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(dots(()->folderMenu(f,false)));
        folderPage.addView(header);

        List<String> clips=ProjectFolders.clips(drafts,f);
        LinearLayout clipList=new LinearLayout(this);clipList.setOrientation(LinearLayout.VERTICAL);
        clipList.setVisibility(returning&&returnClipsOpen?android.view.View.VISIBLE:android.view.View.GONE);folderClipList=clipList;
        LinearLayout clipsRow=StudioUi.row(this,"Clips",clips.isEmpty()?"Aún no hay clips · toca para crear":(clips.size()==1?"1 clip":clips.size()+" clips")+" · toca para verlos",()->{
            if(clips.isEmpty()){startClipsFor(f);return;}
            boolean show=clipList.getVisibility()!=android.view.View.VISIBLE;
            clipList.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);if(show)StudioUi.stagger(clipList);
        });
        StudioUi.add(folderPage,clipsRow);folderPage.addView(clipList);
        for(String clip:clips)clipItem(clipList,clip,true);
        if(!clips.isEmpty()){TextView more=new TextView(this);more.setText("Crear más clips de este video");more.setTextSize(14);more.setTextColor(StudioUi.ACCENT);
            more.setMinHeight(StudioUi.dp(this,44));more.setGravity(android.view.Gravity.CENTER_VERTICAL);more.setOnClickListener(v->startClipsFor(f));clipList.addView(more);}

        documentRow(f,"full","Word","Documento completo de la clase");
        documentRow(f,"brief","Folleto","Versión corta para imprimir");
        showPage(folderPage);
    }

    /** From "Tu biblioteca": only clips, or only documents, grouped by project. */
    private String libraryKind;
    private void showLibrary(String kind){
        boolean clipsOnly=kind.equals("clips");
        folderPage.removeAllViews();cloudIcons.clear();
        folderPage.addView(StudioUi.back(this,"Inicio",()->{libraryKind=null;showPage(homePage);}),new LinearLayout.LayoutParams(-2,-2));
        TextView title=new TextView(this);title.setText(clipsOnly?"Clips":"Documentos");title.setTextSize(28);title.setTextColor(StudioUi.TEXT);
        title.setTypeface(StudioUi.display(this));title.setPadding(0,dp(10),0,dp(6));folderPage.addView(title);
        boolean any=false;
        for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts)){
            List<String> clips=clipsOnly?ProjectFolders.clips(drafts,f):new ArrayList<>();
            boolean full=!clipsOnly&&ProjectFolders.hasDocument(this,f,"full"),brief=!clipsOnly&&ProjectFolders.hasDocument(this,f,"brief");
            if(clipsOnly?clips.isEmpty():!full&&!brief)continue;
            any=true;
            TextView head=new TextView(this);head.setText(f.name+"  ›");head.setTextSize(18);head.setTextColor(StudioUi.TEXT);
            head.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));head.setPadding(dp(4),dp(18),0,dp(10));
            head.setOnClickListener(v->{if(!working)showFolder(f);});folderPage.addView(head);
            currentFolder=f;
            if(clipsOnly){LinearLayout group=new LinearLayout(this);group.setOrientation(LinearLayout.VERTICAL);folderPage.addView(group);for(String clip:clips)clipItem(group,clip,false);}
            else{if(full)documentRow(f,"full","Word","Documento completo de la clase");if(brief)documentRow(f,"brief","Folleto","Versión corta para imprimir");}
        }
        currentFolder=null;libraryKind=kind;
        if(!any)label(folderPage,clipsOnly?"Todavía no hay clips.":"Todavía no hay documentos.");
        showPage(folderPage);if(!returning)StudioUi.stagger(folderPage);
    }

    /** Covers on screen, to show how far the following of each clip is. */
    private final java.util.Map<String,android.view.View[]> coverViews=new java.util.HashMap<>();
    private boolean coversListening;
    private void paintCover(String clip){
        android.view.View[] v=coverViews.get(clip);if(v==null)return;
        android.widget.ImageView thumb=(android.widget.ImageView)v[0];TextView pct=(TextView)v[1];
        int p=Tracks.progress(clip);
        if(p<0){
            boolean wasBusy=thumb.getColorFilter()!=null;
            thumb.setColorFilter(null);pct.setText("");
            // Just finished: the cover is made again, framed on the person.
            if(wasBusy){Bundle st=null;try{st=drafts.load(clip);}catch(Exception ignored){}final Bundle fs=st;
                if(fs!=null){Thumbs.forget("clip-"+clip);Thumbs.into(thumb,"clip-"+clip,()->ProjectFolders.clipCover(getApplicationContext(),clip,fs));}}
        }else{
            android.graphics.ColorMatrix m=new android.graphics.ColorMatrix();m.setSaturation(p/100f);
            thumb.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));pct.setText(p+"%");
        }
        if(!coversListening){coversListening=true;Tracks.listen(()->{for(String k:new java.util.ArrayList<>(coverViews.keySet()))paintCover(k);});}
    }
    /** @param follow the clips of the open project are followed in the background; the list of all clips is not. */
    private void clipItem(LinearLayout list,String clip,boolean follow){
        try{
            Bundle state=drafts.load(clip);if(state==null)return;
            LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.HORIZONTAL);item.setGravity(android.view.Gravity.CENTER_VERTICAL);
            item.setPadding(StudioUi.dp(this,10),StudioUi.dp(this,10),StudioUi.dp(this,12),StudioUi.dp(this,10));
            item.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,14));
            android.widget.ImageView thumb=new android.widget.ImageView(this);thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(StudioUi.shape(this,StudioUi.BORDER,0,10));thumb.setClipToOutline(true);
            // While the person is still being followed, the cover is grey, fills with color as it goes and shows the
            // percent; the clip opens at 100 %.
            android.widget.FrameLayout cover=new android.widget.FrameLayout(this);
            cover.addView(thumb,new android.widget.FrameLayout.LayoutParams(-1,-1));
            TextView pctView=new TextView(this);pctView.setTextColor(0xffffffff);pctView.setTextSize(15);pctView.setGravity(Gravity.CENTER);
            pctView.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));pctView.setShadowLayer(dp(3),0,0,0xcc000000);
            cover.addView(pctView,new android.widget.FrameLayout.LayoutParams(-1,-1));
            item.addView(cover,new LinearLayout.LayoutParams(StudioUi.dp(this,54),StudioUi.dp(this,96)));
            Thumbs.into(thumb,"clip-"+clip,()->ProjectFolders.clipCover(getApplicationContext(),clip,state));
            if(follow)Tracks.want(this,clip,state);
            coverViews.put(clip,new android.view.View[]{thumb,pctView});
            paintCover(clip);
            LinearLayout texts=new LinearLayout(this);texts.setOrientation(LinearLayout.VERTICAL);texts.setPadding(StudioUi.dp(this,12),0,0,0);
            String title=state.getString("clipTitle","");if(title.trim().isEmpty())title="Clip";
            TextView t=new TextView(this);t.setText(title);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setMaxLines(2);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));texts.addView(t);
            double a=Double.parseDouble(state.getString("start","0")),b=Double.parseDouble(state.getString("end","0"));
            String first="";try{List<Captions.Cue> cs=Captions.parse(state.getString("caption",""),b-a);if(!cs.isEmpty())first=cs.get(0).text;}catch(Exception ignored){}
            CloudMedia.State cloudState=CloudMedia.state(this,clip,state);
            String where=cloudState==CloudMedia.State.IN_CLOUD?"En la nube · se baja al abrirlo":cloudState==CloudMedia.State.MISSING?"El video está en el otro aparato":"";
            TextView d=new TextView(this);d.setText(where.isEmpty()?Math.round(b-a)+" s"+(first.isEmpty()?"":" · "+first):where);d.setTextSize(13);d.setTextColor(StudioUi.MUTED);d.setMaxLines(2);d.setEllipsize(android.text.TextUtils.TruncateAt.END);texts.addView(d);
            item.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
            item.addView(cloudIcon(()->{try{return CloudMedia.state(this,clip,drafts.load(clip));}catch(Exception e){return CloudMedia.State.OFF;}}),new LinearLayout.LayoutParams(dp(22),dp(22)));
            Runnable open=()->{if(working)return;
                int p=Tracks.progress(clip);
                if(p>=0){Snack.show(this,"Preparando el clip para seguir a la persona · "+p+"%",null,null);return;}
                openClip(clip,state);};
            final ProjectFolders.Folder owner=currentFolder;
            TextView up=new TextView(this),down=new TextView(this);
            Runnable paintVote=()->{int v=ClipFeedback.vote(this,clip);up.setAlpha(v>0?1f:0.35f);down.setAlpha(v<0?1f:0.35f);};
            for(TextView vt:new TextView[]{up,down}){vt.setText(vt==up?"👍":"👎");vt.setTextSize(18);vt.setGravity(Gravity.CENTER);
                vt.setContentDescription(vt==up?"Me gusta":"No me gusta");
                vt.setOnClickListener(v->{int want=vt==up?1:-1;int now=ClipFeedback.vote(this,clip);ClipFeedback.rate(this,clip,state,now==want?0:want);paintVote.run();
                    if(now!=want)Snack.show(this,want>0?"Anotado: buscaré más momentos así.":"Anotado: evitaré momentos así.",null,null);});
                item.addView(vt,new LinearLayout.LayoutParams(dp(48),dp(48)));}
            paintVote.run();
            item.addView(dots(null));
            android.view.View clipDots=item.getChildAt(item.getChildCount()-1);
            clipDots.setOnClickListener(v->menu(v,new String[]{"Editar","Rehacer clip","Eliminar"},new Runnable[]{open,()->{if(working)return;redoAfterOpen=true;open.run();
                // Already open and ready (no new loading): start right away.
                if(redoAfterOpen&&ready&&source!=null&&clip.equals(openProjectName)){redoAfterOpen=false;handler.postDelayed(()->redoClip(false),300);}
                // The video player can be slow to open while another clip is being redone: the picture for the person
                // is read straight from the file, so it does not have to wait for the player.
                handler.postDelayed(()->{if(redoAfterOpen&&source!=null&&clip.equals(openProjectName)){redoAfterOpen=false;redoAnyway=true;redoClip(false);}},2500);},()->{if(!working&&owner!=null)confirmDeleteClip(clip,owner);}}));
            item.setClickable(true);item.setOnClickListener(v->open.run());StudioUi.pressable(item);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=StudioUi.dp(this,8);list.addView(item,p);
        }catch(Exception ignored){}
    }

    private void documentRow(ProjectFolders.Folder f,String output,String title,String what){
        EditorialProject doc=ProjectFolders.document(this,f,output);
        boolean ready=doc!=null&&!doc.text(output).trim().isEmpty();
        // Being made (or redone) right now, or waiting in line: say so, and opening it shows the progress.
        int making=makingNow(f,output);
        String detail=making==1?"Se está haciendo · toca para ver el avance":making==2?"En la fila · se hace después":ready?"Listo · toca para abrir":what+" · toca para crearlo";
        StudioUi.add(folderPage,StudioUi.row(this,title,detail,()->{
            if(working)return;
            if(making==1){startActivity(new Intent(this,EditorialActivity.class));return;}
            if(making==2){jobMenu();return;}
            Intent intent=new Intent(this,EditorialActivity.class);
            intent.putExtra("dictionary",getPreferences(MODE_PRIVATE).getString("dictionary",""));
            if(ready){intent.putExtra("completedFolder",doc.folder.getName());intent.putExtra("completedOutput",output);}
            else{if(ProjectFolders.youtubeId(f.source)!=null)intent.putExtra("url",f.source);intent.putExtra("title",f.name);intent.putExtra("output",output);}
            startActivity(intent);
        }));
    }

    /** 1 = this class's Word/folleto is being made now, 2 = it waits in line, 0 = neither. */
    private int makingNow(ProjectFolders.Folder f,String output){
        ProcessingJob j=ProcessingJob.read(this);
        if(j!=null&&(ProcessingService.running||j.pending())&&makes(j.data,f,output))return 1;
        org.json.JSONArray q=ProcessingJob.queue(this);
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);if(o!=null&&makes(o,f,output))return 2;}
        return 0;
    }
    private static boolean makes(org.json.JSONObject d,ProjectFolders.Folder f,String output){
        String kind=d.optString("kind");
        if(!kind.equals("word")&&!kind.equals("batch"))return false;
        String src=d.optString("url").isEmpty()?d.optString("local"):d.optString("url");
        if(src.isEmpty()||!ProjectFolders.key(src).equals(f.key()))return false;
        boolean brief=d.optBoolean("brief");
        if(output.equals("brief"))return brief;
        // The Word: every Word job, except a folleto alone.
        return kind.equals("batch")?d.optBoolean("wantWord",true):!(brief&&!d.has("wantWord"));
    }

    /** Three-dot button: 44dp tap target, quiet until pressed. */
    private TextView dots(Runnable action){
        TextView d=new TextView(this);d.setText("⋮");d.setTextSize(22);d.setTextColor(StudioUi.MUTED);
        d.setGravity(android.view.Gravity.CENTER);d.setContentDescription("Más opciones");
        d.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(this,48),StudioUi.dp(this,48)));
        d.setBackground(StudioUi.shape(this,0x00000000,0,22));d.setClickable(true);
        if(action!=null)d.setOnClickListener(v->{if(!working){menuAnchor=v;action.run();}});
        StudioUi.pressable(d);
        return d;
    }

    private android.view.View menuAnchor;
    /** Dark popup anchored to the dots; the last destructive item is painted red. */
    private void menu(android.view.View anchor,String[] labels,Runnable[] actions){
        android.widget.PopupMenu m=new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this,android.R.style.Theme_DeviceDefault),anchor,android.view.Gravity.END);
        for(int i=0;i<labels.length;i++){
            CharSequence label=labels[i];
            if(labels[i].startsWith("Eliminar")){android.text.SpannableString red=new android.text.SpannableString(labels[i]);
                red.setSpan(new android.text.style.ForegroundColorSpan(0xffff6b6b),0,red.length(),0);label=red;}
            m.getMenu().add(0,i,i,label);
        }
        m.setOnMenuItemClickListener(item->{actions[item.getItemId()].run();return true;});
        m.show();
    }

    private ProjectFolders.Folder coverFolder;private boolean coverFromList;
    /** Saves the chosen picture as the project's cover, cropped to 16:9. */
    private void setCover(Uri uri){
        final ProjectFolders.Folder f=coverFolder;if(f==null||uri==null)return;
        new Thread(()->{
            boolean ok=false;
            try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
                android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeStream(in);
                if(b!=null){
                    int w=b.getWidth(),h=b.getHeight(),cw=w,ch=w*9/16;if(ch>h){ch=h;cw=h*16/9;}
                    android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(b,(w-cw)/2,(h-ch)/2,cw,ch);
                    android.graphics.Bitmap out=android.graphics.Bitmap.createScaledBitmap(crop,Math.min(960,cw),Math.min(960,cw)*9/16,true);
                    try(java.io.FileOutputStream o=new java.io.FileOutputStream(ProjectFolders.thumbFile(this,"folder-"+f.key()))){out.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,o);}Thumbs.forget("folder-"+f.key());
                    getSharedPreferences("covers",MODE_PRIVATE).edit().putBoolean(f.key(),true).apply();ok=true;
                }
            }catch(Exception ignored){}
            final boolean done=ok;
            runOnUiThread(()->{if(!done){Snack.show(this,"No se pudo usar esa imagen.",null,null);return;}
                Snack.show(this,"Portada cambiada.",null,null);if(coverFromList)showFolders();else showFolder(f);});
        },"cover").start();
    }
    private void folderMenu(ProjectFolders.Folder f,boolean fromList){
        java.util.List<String> labels=new java.util.ArrayList<>();java.util.List<Runnable> actions=new java.util.ArrayList<>();
        if(fromList){labels.add("Abrir");actions.add(()->showFolder(f));}
        labels.add("Cambiar nombre");actions.add(()->renameFolder(f));
        labels.add("Crear más clips");actions.add(()->startClipsFor(f));
        labels.add("Cambiar portada");actions.add(()->{
            java.io.File cover=ProjectFolders.thumbFile(this,"folder-"+f.key());
            Runnable pick=()->{coverFolder=f;coverFromList=fromList;Intent i=new Intent(Intent.ACTION_GET_CONTENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i,"Elige la portada"),92);};
            if(getSharedPreferences("covers",MODE_PRIVATE).getBoolean(f.key(),false))
                new Sheet(this).setTitle("Portada").setItems(new CharSequence[]{"Elegir otra imagen","Volver a la original"},(d,w)->{
                    if(w==0)pick.run();else{cover.delete();Thumbs.forget("folder-"+f.key());getSharedPreferences("covers",MODE_PRIVATE).edit().remove(f.key()).apply();if(fromList)showFolders();else showFolder(f);}}).show();
            else pick.run();
        });
        labels.add("Archivar proyecto");actions.add(()->archiveProject(f));
        labels.add("Eliminar…");actions.add(()->deleteFromProject(f));
        menu(menuAnchor,labels.toArray(new String[0]),actions.toArray(new Runnable[0]));
    }

    private void applyContentWidth(){
        if(scroll==null||scroll.getWidth()==0)return;
        android.view.View content=scroll.getChildAt(0);
        int max=dp(activePage==editPage?1100:760);
        int side=Math.max(dp(16),(scroll.getWidth()-max)/2);
        if(content.getPaddingLeft()!=side)content.setPadding(side,content.getPaddingTop(),side,content.getPaddingBottom());
    }
    private float contentWidthDp(){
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
    private void handleShared(Intent intent){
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

    private TextView[] editTabs;
    private TextView brandMark,bellBadge;private LinearLayout brandHeader;private android.view.View bellView;
    private LinearLayout editRow;
    private void layoutEditRow(){
        if(editRow==null)return;
        android.util.DisplayMetrics m=getResources().getDisplayMetrics();
        boolean wide=m.widthPixels>m.heightPixels&&m.widthPixels/m.density>=600;
        editRow.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        int h=(int)(m.heightPixels*(wide?0.62f:0.40f));
        if(previewFrame.getLayoutParams()!=null){previewFrame.getLayoutParams().width=h*9/16;previewFrame.getLayoutParams().height=h;previewFrame.requestLayout();}
        editStage.setLayoutParams(wide?new LinearLayout.LayoutParams((int)(m.widthPixels*0.40f),-1):new LinearLayout.LayoutParams(-1,-2));
        editStage.setGravity(wide?Gravity.CENTER_VERTICAL:Gravity.NO_GRAVITY);
        scroll.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
    }
    /** On phones the video gets smaller as you scroll down, so the controls have room; it grows back at the top. */
    private void shrinkStage(){
        if(editStage==null||previewFrame==null||activePage!=editPage||keyboardShown||editRow==null||editRow.getOrientation()!=LinearLayout.VERTICAL)return;
        android.util.DisplayMetrics m=getResources().getDisplayMetrics();
        float k=Math.min(1f,scroll.getScrollY()/(float)dp(260));
        int h=(int)(m.heightPixels*(0.40f-0.20f*k));
        android.view.ViewGroup.LayoutParams lp=previewFrame.getLayoutParams();
        if(lp!=null&&Math.abs(lp.height-h)>2){lp.height=h;lp.width=h*9/16;previewFrame.requestLayout();}
    }
    private void editTab(int k){if(editTabs!=null)editTabs[k].performClick();}
    private void buildEditStage(StudioUi.Workspace workspace,android.view.View back,android.view.View head,int styleAt){
        // Swiping up/down on the video scrolls the page below (a tap still plays; dragging the subtitles still moves them).
        editStage=new LinearLayout(this){
            float downY,lastY;boolean dragging;android.view.VelocityTracker vt;
            final int slop=android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e){
                if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){downY=lastY=e.getRawY();dragging=false;}
                else if(e.getActionMasked()==android.view.MotionEvent.ACTION_MOVE&&!dragging&&Math.abs(e.getRawY()-downY)>slop*1.5f&&getOrientation()==VERTICAL&&editRow!=null&&editRow.getOrientation()==VERTICAL){dragging=true;lastY=e.getRawY();}
                return dragging;
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e){
                if(vt==null)vt=android.view.VelocityTracker.obtain();vt.addMovement(e);
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_MOVE:scroll.scrollBy(0,(int)(lastY-e.getRawY()));lastY=e.getRawY();return true;
                    case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
                        vt.computeCurrentVelocity(1000);if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP)scroll.fling((int)-vt.getYVelocity());
                        vt.recycle();vt=null;dragging=false;return true;
                    default:return true;
                }
            }
        };
        editStage.setOrientation(LinearLayout.VERTICAL);editStage.setBackgroundColor(StudioUi.BG);
        editStage.setPadding(dp(16),0,dp(16),dp(8));
        ((android.view.ViewGroup)back.getParent()).removeView(back);((android.view.ViewGroup)head.getParent()).removeView(head);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(back,new LinearLayout.LayoutParams(-2,-2));
        // The title row keeps undo/redo and ⋮; the big "Editar clip" text goes, the video speaks for itself.
        if(((LinearLayout)head).getChildAt(0) instanceof TextView)((LinearLayout)head).getChildAt(0).setVisibility(android.view.View.INVISIBLE);
        top.addView(head,new LinearLayout.LayoutParams(0,-2,1));
        editStage.addView(top);
        ((android.view.ViewGroup)previewFrame.getParent()).removeView(previewFrame);
        int h=(int)(getResources().getDisplayMetrics().heightPixels*0.40f);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(h*9/16,h);fp.gravity=Gravity.CENTER_HORIZONTAL;
        editStage.addView(previewFrame,fp);
        TextView tapHint=new TextView(this);tapHintView=tapHint;tapHint.setText("Toca el video para reproducir o pausar");tapHint.setTextSize(12);
        tapHint.setTextColor(StudioUi.MUTED);tapHint.setGravity(Gravity.CENTER);tapHint.setPadding(0,dp(6),0,0);
        editStage.addView(tapHint,new LinearLayout.LayoutParams(-1,-2));
        hookOverlay=new TextView(this);hookOverlay.setGravity(Gravity.CENTER);hookOverlay.setTextColor(Color.WHITE);
        hookOverlay.setTypeface(StudioUi.black(this));hookOverlay.setShadowLayer(dp(3),0,dp(1),0xcc000000);hookOverlay.setPadding(dp(10),0,dp(10),0);
        hookOverlay.setVisibility(android.view.View.GONE);
        dimView=new android.view.View(this);dimView.setBackgroundColor(0x8c000000);dimView.setVisibility(android.view.View.GONE);
        previewFrame.addView(dimView,new FrameLayout.LayoutParams(-1,-1));
        previewFrame.addView(hookOverlay,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        dragVertically(hookOverlay,true);
        // Tabs
        LinearLayout tabs=new LinearLayout(this);editTabsView=tabs;tabs.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,22));tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,dp(48));tp.topMargin=dp(12);editStage.addView(tabs,tp);
        int at=editPage.indexOfChild(workspace);editPage.removeView(workspace);
        LinearLayout trim=new LinearLayout(this),subs=new LinearLayout(this),looks=new LinearLayout(this);
        for(LinearLayout t:new LinearLayout[]{trim,subs,looks})t.setOrientation(LinearLayout.VERTICAL);
        while(workspace.first.getChildCount()>0){android.view.View v=workspace.first.getChildAt(0);workspace.first.removeViewAt(0);trim.addView(v);}
        int i=0;
        while(workspace.second.getChildCount()>0){android.view.View v=workspace.second.getChildAt(0);workspace.second.removeViewAt(0);(i<styleAt?subs:looks).addView(v);i++;}
        if(subs.getChildCount()>0)subs.getChildAt(0).setVisibility(android.view.View.GONE);   // "Subtítulos" heading: the tab says it
        if(looks.getChildCount()>0)looks.getChildAt(0).setVisibility(android.view.View.GONE);  // "Estilo de subtítulos" heading
        buildHookControls(looks);
        LinearLayout[] panes={trim,subs,looks};String[] names={"Recorte","Subtítulos","Estilo"};TextView[] labels=new TextView[3];editTabs=labels;
        for(int k=0;k<3;k++){
            final int index=k;TextView t=new TextView(this);t.setText(names[k]);t.setTextSize(14);t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            t.setOnClickListener(v->{int from=0;for(int j=0;j<3;j++)if(panes[j].getVisibility()==android.view.View.VISIBLE)from=j;
                if(from!=index)v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                for(int j=0;j<3;j++){panes[j].setVisibility(j==index?android.view.View.VISIBLE:android.view.View.GONE);
                labels[j].setBackground(j==index?StudioUi.shape(this,StudioUi.SURFACE_HI,0,18):null);labels[j].setTextColor(j==index?StudioUi.TEXT:StudioUi.MUTED);}
                // The new tab slides in from the side it is on (left tab from the left, right tab from the right).
                if(StudioUi.motion()&&from!=index)StudioUi.enter(panes[index],index>from);scroll.scrollTo(0,0);});
            labels[k]=t;tabs.addView(t,new LinearLayout.LayoutParams(0,-1,1));
            LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(14);editPage.addView(panes[k],at+k,pp);
        }
        labels[0].performClick();
        // Stage and page share a row: stacked on phones, side by side when the screen is wide.
        editRow=new LinearLayout(this);
        int at2=shellRoot.indexOfChild(scroll);android.view.ViewGroup.LayoutParams slp=scroll.getLayoutParams();
        shellRoot.removeView(scroll);shellRoot.addView(editRow,at2,slp);
        editRow.addView(editStage);editRow.addView(scroll);editStage.setVisibility(android.view.View.GONE);
        layoutEditRow();
    }

    private static final float[] POSITIONS={ClipLook.TOP,ClipLook.MIDDLE,ClipLook.BOTTOM};
    private static final String[] POSITION_NAMES={"Arriba","En medio","Abajo"};
    private static final int[] CAPTION_BACKS={0,0xcc000000,0xccffffff,0xcc0b9e8f,0xcc7a1f2b,0xcc10253b};
    private static final String[] CAPTION_BACK_NAMES={"Del estilo","Negro","Blanco","Turquesa","Vino","Azul"};
    private static int nearest(float pos){int best=0;for(int i=1;i<POSITIONS.length;i++)if(Math.abs(POSITIONS[i]-pos)<Math.abs(POSITIONS[best]-pos))best=i;return Math.abs(POSITIONS[best]-pos)<0.08f?best:-1;}
    private TextView speedChip;private SpeedBar speedRecorte;private LinearLayout speedGlass;private TextView glassValue;
    /** Slider value (100 = 1×) to a speed in 0.05 steps; it settles on 1.25 / 1.5 / 1.75 when you pass close by. */
    private static float snapSpeed(int v){
        float x=Math.round(v/5f)*0.05f;
        for(float p:ClipLook.SPEEDS)if(Math.abs(x-p)<0.021f)return p;
        return Math.max(1f,Math.min(2f,Math.round(x*100)/100f));
    }
    private SpeedBar speedSlider;
    private final Runnable hideGlass=()->{if(speedGlass!=null&&speedGlass.getVisibility()==android.view.View.VISIBLE)collapse(speedGlass);};
    /**
     * Tapping the speed opens a panel right under the video (the controls below move down a little): a wide bar with
     * the usual speeds marked and tappable, and the exact value while sliding.
     */
    private void toggleSpeedGlass(FrameLayout frame){
        if(speedGlass==null){
            speedGlass=new LinearLayout(this);speedGlass.setOrientation(LinearLayout.VERTICAL);speedGlass.setPadding(dp(14),dp(10),dp(14),dp(4));
            speedGlass.setBackground(StudioUi.shape(this,StudioUi.SURFACE,StudioUi.BORDER,18));
            LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=new TextView(this);name.setText("Velocidad");name.setTextSize(15);name.setTextColor(StudioUi.TEXT);
            name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            glassValue=new TextView(this);glassValue.setTextSize(17);glassValue.setTextColor(StudioUi.ACCENT);glassValue.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
            top.addView(glassValue);
            speedGlass.addView(top);
            speedSlider=new SpeedBar(this);
            speedSlider.listen((sp,done)->{glassValue.setText(ClipLook.speedLabel(sp));setSpeed(sp);
                handler.removeCallbacks(hideGlass);handler.postDelayed(hideGlass,5000);});
            speedGlass.addView(speedSlider,new LinearLayout.LayoutParams(-1,-2));
            speedGlass.setClickable(true);
            // Under the video, inside the editor column.
            android.view.ViewGroup parent=(android.view.ViewGroup)frame.getParent();
            LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,-2);gp.topMargin=dp(10);gp.bottomMargin=dp(2);
            parent.addView(speedGlass,parent.indexOfChild(frame)+1,gp);
            speedGlass.setVisibility(android.view.View.GONE);
        }
        handler.removeCallbacks(hideGlass);
        if(speedGlass.getVisibility()==android.view.View.VISIBLE){collapse(speedGlass);return;}
        speedSlider.set(look.speed);glassValue.setText(ClipLook.speedLabel(look.speed));
        expand(speedGlass);
        handler.postDelayed(hideGlass,5000);
    }
    /** Opens by growing from 0 to its height (what is below slides down), no fly-in. */
    private void expand(android.view.View v){
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(((android.view.View)v.getParent()).getWidth()-dp(32),android.view.View.MeasureSpec.AT_MOST),android.view.View.MeasureSpec.UNSPECIFIED);
        int target=v.getMeasuredHeight();
        v.getLayoutParams().height=0;v.setAlpha(0f);v.setVisibility(android.view.View.VISIBLE);v.requestLayout();
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofInt(0,target);a.setDuration(220);a.setInterpolator(StudioUi.EASE_OUT);
        a.addUpdateListener(x->{v.getLayoutParams().height=(int)x.getAnimatedValue();v.setAlpha(x.getAnimatedFraction());v.requestLayout();});
        a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator an){v.getLayoutParams().height=-2;v.requestLayout();}});
        a.start();
    }
    private void collapse(android.view.View v){
        int from=v.getHeight();
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofInt(from,0);a.setDuration(180);a.setInterpolator(StudioUi.EASE_OUT);
        a.addUpdateListener(x->{v.getLayoutParams().height=(int)x.getAnimatedValue();v.setAlpha(1f-x.getAnimatedFraction());v.requestLayout();});
        a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator an){v.setVisibility(android.view.View.GONE);v.getLayoutParams().height=-2;}});
        a.start();
    }
    private void setSpeed(float value){look.speed=value;paintSpeed();if(player!=null)player.setSpeed(value);if(!restoring&&!applyingHistory)autosave();}
    private void paintSpeed(){
        if(speedChip!=null)speedChip.setText(ClipLook.speedLabel(look.speed));
        if(speedRecorte!=null)speedRecorte.set(look.speed);
        if(speedSlider!=null)speedSlider.set(look.speed);
        if(glassValue!=null)glassValue.setText(ClipLook.speedLabel(look.speed));
    }
    private TextView noBackChip;private CaptionColors.Row backRow;private LinearLayout backLineView,styleCardView,backSection;
    private SeekBar sizeBar,alphaBar;private java.util.function.IntConsumer fontPills;
    private void paintBack(){
        if(backSection!=null&&style!=null){int m=style.getSelectedItemPosition();backSection.setVisibility(m==2||m==CaptionStyle.POP?android.view.View.VISIBLE:android.view.View.GONE);}
        if(noBackChip==null)return;boolean none=look.captionBackground==ClipLook.NO_BACKGROUND;
        if(alphaBar!=null){alphaBar.setEnabled(!none);((android.view.View)alphaBar.getParent()).setAlpha(none?0.4f:1f);}
        noBackChip.setBackground(StudioUi.shape(this,none?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,18));noBackChip.setTextColor(none?StudioUi.ON_ACCENT:StudioUi.TEXT);
        if(none||look.captionBackground==0)backRow.selectNone();else backRow.select(0xff000000|(look.captionBackground&0xffffff));
    }
    private boolean keyboardShown;
    private android.view.View editTabsView,tapHintView;
    /**
     * Keyboard open: the bottom tabs hide, and on a clip the video becomes a small strip with the tabs and hint hidden,
     * so what you are typing stays in view right above the keyboard.
     */
    private void keyboardChanged(boolean open){
        if(tabBar!=null)tabBar.setVisibility(open?android.view.View.GONE:android.view.View.VISIBLE);
        if(previewFrame==null||editStage==null||activePage!=editPage)return;
        int vis=open?android.view.View.GONE:android.view.View.VISIBLE;
        if(editTabsView!=null)editTabsView.setVisibility(vis);
        if(tapHintView!=null)tapHintView.setVisibility(vis);
        int h=(int)(getResources().getDisplayMetrics().heightPixels*(open?0.13f:0.40f));
        android.view.ViewGroup.LayoutParams lp=previewFrame.getLayoutParams();lp.height=h;lp.width=h*9/16;previewFrame.requestLayout();
        if(!open){shrinkStage();return;}
        scroll.postDelayed(()->{android.view.View f=getCurrentFocus();if(f==null)return;
            android.graphics.Rect r=new android.graphics.Rect();f.getDrawingRect(r);
            try{scroll.offsetDescendantRectToMyCoords(f,r);}catch(Exception e){return;}
            int target=r.top-dp(24);
            if(r.bottom-target>scroll.getHeight())target=r.bottom-scroll.getHeight()+dp(16);
            scroll.smoothScrollTo(0,Math.max(0,target));},180);
    }
    private boolean draggingText;private CaptionTimeline captionTimeline;
    /** Drag the title or the subtitles up and down on the video (never sideways, never past the safe margin). A tap still plays/pauses. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void dragVertically(android.view.View v,boolean isTitle){
        final float[] down=new float[2];final boolean[] moved=new boolean[1];
        v.setOnTouchListener((view,e)->{
            int h=previewFrame==null?0:previewFrame.getHeight();if(h==0||working)return false;
            switch(e.getActionMasked()){
                case android.view.MotionEvent.ACTION_DOWN:down[0]=e.getRawY();down[1]=view.getTranslationY();moved[0]=false;
                    view.getParent().requestDisallowInterceptTouchEvent(true);return true;
                case android.view.MotionEvent.ACTION_MOVE:{float dy=e.getRawY()-down[0];
                    if(!moved[0]&&Math.abs(dy)<dp(6))return true;
                    if(!moved[0]){moved[0]=true;draggingText=true;StudioUi.haptic(view,false);}
                    float pos=ClipLook.safe(-(down[1]+dy)*2f/h);view.setTranslationY(-pos*h/2f);
                    if(isTitle)look.titlePos=pos;else look.captionPos=pos;return true;}
                case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                    if(moved[0]){draggingText=false;
                        // Snap to Arriba / En medio / Abajo when close.
                        for(float snap:POSITIONS)if(Math.abs((isTitle?look.titlePos:look.captionPos)-snap)<0.06f){if(isTitle)look.titlePos=snap;else look.captionPos=snap;}
                        paintHook();lookChanged();}
                    else if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP)previewFrame.performClick();
                    return true;
                default:return true;
            }
        });
    }
    private void lookChanged(){if(player!=null)updateOverlay(player.getCurrentPosition());if(!restoring&&!applyingHistory)autosave();}

    /**
     * The Estilo tab, top to bottom: style, letter color, letter (typeface and size), position,
     * background (only for the styles that have one), title, real sample, follow the face.
     */
    private void buildHookControls(LinearLayout looks){
        android.view.View head=looks.getChildCount()>0?looks.getChildAt(0):null;
        java.util.List<android.view.View> keep=new java.util.ArrayList<>();
        for(int i=0;i<looks.getChildCount();i++)keep.add(looks.getChildAt(i));
        looks.removeAllViews();
        if(head!=null)looks.addView(head);
        // 1. Style.
        looks.addView(presets);
        // 2. Letter color.
        TextView colorTitle=new TextView(this);colorTitle.setText("Color de la letra");colorTitle.setTextSize(16);colorTitle.setTextColor(StudioUi.TEXT);
        colorTitle.setPadding(dp(2),dp(18),0,dp(4));looks.addView(colorTitle);
        looks.addView(colorRow);
        // 2b. Background color, the line right under the letter color (only Clásico and Pop have a background).
        backSection=new LinearLayout(this);backSection.setOrientation(LinearLayout.VERTICAL);looks.addView(backSection);
        TextView backTitle=new TextView(this);backTitle.setText("Color del fondo");backTitle.setTextSize(16);backTitle.setTextColor(StudioUi.TEXT);
        backTitle.setPadding(dp(2),dp(14),0,dp(4));backSection.addView(backTitle);
        if(backLineView.getParent()!=null)((android.view.ViewGroup)backLineView.getParent()).removeView(backLineView);
        backSection.addView(backLineView);
        LinearLayout back=new LinearLayout(this);back.setOrientation(LinearLayout.VERTICAL);back.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,16));
        LinearLayout.LayoutParams bkp=new LinearLayout.LayoutParams(-1,-2);bkp.topMargin=dp(10);backSection.addView(back,bkp);
        alphaBar=slider(back,"Transparencia del fondo",10,100,100,v->{look.captionAlpha=Math.round(v*2.55f);lookChanged();},v->v==100?"Sólido":(100-v)+"% transparente");
        // 3. Letter: typeface and size.
        LinearLayout letter=StudioUi.section(looks,"Letra",null);
        fontPills=StudioUi.choice(letter,"Tipografía",null,new String[]{"Normal","Condensada","Serif","Gruesa"},font.getSelectedItemPosition(),i->{font.setSelection(i);lookChanged();});
        sizeBar=slider(letter,"Tamaño",60,180,Math.round(look.captionScale*100),v->{look.captionScale=v/100f;lookChanged();},v->v+"%");
        // 4. Position.
        LinearLayout where=StudioUi.section(looks,"Posición",null);
        capPosPills=StudioUi.choice(where,"Subtítulos",null,POSITION_NAMES,nearest(look.captionPos),i->{look.captionPos=POSITIONS[i];lookChanged();});
        // 6. Title.
        LinearLayout card=StudioUi.section(looks,"Título",null);
        titleModePills=StudioUi.choice(card,"Mostrar el título",null,new String[]{"No","Al inicio","Al final","Todo el tiempo"},look.titleMode,i->{
            look.titleMode=i;paintHook();lookChanged();
            if(i!=ClipLook.TITLE_OFF&&player!=null&&ready&&!restoring){double d=seconds(end)-seconds(start);
                player.seekTo((int)((seconds(start)+(i==ClipLook.TITLE_END?Math.max(0,d-ClipLook.TITLE_SECONDS):0))*1000));player.start();}});
        titleExtras=new LinearLayout(this);titleExtras.setOrientation(LinearLayout.VERTICAL);card.addView(titleExtras);
        hookField=StudioUi.edit(this);hookField.setSingleLine(false);hookField.setMaxLines(3);hookField.setHint("Escribe el título");
        hookField.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        StudioUi.fieldRow(titleExtras,"Texto del título",null,hookField);
        hookField.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){look.title=e.toString();lookChanged();}
        });
        titlePosPills=StudioUi.choice(titleExtras,"Posición del título",null,POSITION_NAMES,nearest(look.titlePos),i->{look.titlePos=POSITIONS[i];lookChanged();});
        dimSwitch=new Switch(this);
        StudioUi.toggle(titleExtras,"Oscurecer el video detrás",null,dimSwitch);
        dimSwitch.setOnCheckedChangeListener((b,c)->{look.dim=c;lookChanged();});
        // 7. Real sample.  8. Follow the face.
        if(styleCardView.getParent()!=null)((android.view.ViewGroup)styleCardView.getParent()).removeView(styleCardView);
        LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,-2);scp.topMargin=dp(24);looks.addView(styleCardView,scp);
        LinearLayout face=StudioUi.section(looks,"Encuadre",null);
        StudioUi.item(face,"Persona en el centro","",this::pickPerson);
        personRow=(LinearLayout)face.getChildAt(face.getChildCount()-1);
        paintPersonRow();
        StudioUi.toggle(face,"Seguir a la persona","Para videos horizontales: el cuadro se mueve con ella. Revisa con «Ver muestra real».",faceTracking);
        // Hidden pieces that other code still reads (spinners).
        for(android.view.View v:keep)if(v!=head&&v!=presets&&v!=colorRow&&v!=backLineView&&v!=styleCardView&&v.getParent()==null){v.setVisibility(android.view.View.GONE);looks.addView(v);}
        paintHook();
    }
    /** A labelled slider that applies live while you move it. */
    private SeekBar slider(LinearLayout card,String title,int min,int max,int value,java.util.function.IntConsumer changed,java.util.function.IntFunction<String> label){
        StudioUi.divider(card);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(16),dp(12),dp(16),dp(10));
        LinearLayout top=new LinearLayout(this);
        TextView t=new TextView(this);t.setText(title);t.setTextSize(16);t.setTextColor(StudioUi.TEXT);top.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        TextView v=new TextView(this);v.setTextSize(14);v.setTextColor(StudioUi.MUTED);top.addView(v);box.addView(top);
        SeekBar bar=new SeekBar(this);bar.setMax(max-min);bar.setProgress(Math.max(0,Math.min(max-min,value-min)));StudioUi.decorate(bar);
        v.setText(label.apply(value));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){v.setText(label.apply(p+min));if(user&&!restoring)changed.accept(p+min);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){StudioUi.haptic(s,false);}
        });
        bar.setTag(min);
        box.addView(bar,new LinearLayout.LayoutParams(-1,dp(40)));card.addView(box);
        return bar;
    }
    private void paintFont(){if(fontPills!=null&&font!=null)fontPills.accept(font.getSelectedItemPosition());}

    private void paintHook(){
        paintSpeed();if(player!=null)player.setSpeed(look.speed);
        if(hookField==null)return;
        boolean was=restoring;restoring=true;
        if(titleModePills!=null)titleModePills.accept(look.titleMode);
        if(!hookField.getText().toString().equals(look.title))hookField.setText(look.title);
        titleExtras.setVisibility(look.titleMode==ClipLook.TITLE_OFF?android.view.View.GONE:android.view.View.VISIBLE);
        if(titlePosPills!=null)titlePosPills.accept(nearest(look.titlePos));
        if(capPosPills!=null)capPosPills.accept(nearest(look.captionPos));
        if(sizeBar!=null)sizeBar.setProgress(Math.round(look.captionScale*100)-60);
        if(alphaBar!=null)alphaBar.setProgress((look.captionAlpha<0?100:Math.round(look.captionAlpha/2.55f))-10);
        paintFont();
        paintBack();
        dimSwitch.setChecked(look.dim);
        ((android.view.View)dimSwitch.getParent()).setVisibility(look.titleMode==ClipLook.TITLE_ALWAYS?android.view.View.GONE:android.view.View.VISIBLE);
        restoring=was;
    }

    // ---------- Undo / redo ----------
    private final java.util.ArrayDeque<Bundle> undoStack=new java.util.ArrayDeque<>(),redoStack=new java.util.ArrayDeque<>();
    private Bundle historyNow;private boolean applyingHistory;
    private static String historyKey(Bundle b){
        return b.getString("start")+"|"+b.getString("end")+"|"+b.getString("caption")+"|"+b.getInt("colorValue")+"|"+b.getInt("style")+"|"+b.getInt("font")+"|"+ClipLook.read(b).key();
    }
    private void recordHistory(Bundle now){
        if(applyingHistory)return;
        if(historyNow!=null&&historyKey(historyNow).equals(historyKey(now)))return;
        if(historyNow!=null){undoStack.push(historyNow);while(undoStack.size()>60)undoStack.removeLast();redoStack.clear();}
        historyNow=now;paintHistory();
    }
    private void resetHistory(){undoStack.clear();redoStack.clear();historyNow=null;paintHistory();}
    private void paintHistory(){
        if(undoButton!=null){undoButton.setAlpha(undoStack.isEmpty()?0.3f:1f);undoButton.setEnabled(!undoStack.isEmpty());}
        if(redoButton!=null){redoButton.setAlpha(redoStack.isEmpty()?0.3f:1f);redoButton.setEnabled(!redoStack.isEmpty());}
    }
    private void undo(){if(undoStack.isEmpty()||working)return;redoStack.push(historyNow);applyHistory(undoStack.pop());}
    private void redo(){if(redoStack.isEmpty()||working)return;undoStack.push(historyNow);applyHistory(redoStack.pop());}
    private void applyHistory(Bundle b){
        applyingHistory=true;
        try{
            start.setText(b.getString("start"));end.setText(b.getString("end"));caption.setText(b.getString("caption"));
            captionColor=b.getInt("colorValue",captionColor);if(colorRow!=null)colorRow.select(captionColor);
            style.setSelection(b.getInt("style"));font.setSelection(b.getInt("font"));
            look=ClipLook.read(b);paintHook();
            refreshCaptions();if(player!=null)updateOverlay(player.getCurrentPosition());
            historyNow=b;autosave();
        }finally{applyingHistory=false;paintHistory();}
    }
    private android.view.View historyButton(int icon,String label,Runnable action){
        android.widget.ImageView t=StudioUi.iconButton(this,icon,label,action);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.leftMargin=dp(8);t.setLayoutParams(lp);t.setAlpha(0.3f);
        return t;
    }

    /** The floating mini video sits outside its parent's bounds, so its taps are caught here: tap = play/pause. */
    private boolean miniTouch;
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

    /** While you scroll down to edit phrases and style, the video stays visible as a small floating preview. */
    private void floatPreview(){
        shrinkStage();
        if(previewFrame==null||previewPane==null)return;
        if(editStage!=null)return; // the video is always visible in the stage now
        boolean want=false;int top=0;android.view.View content=scroll.getChildAt(0);
        if(activePage==editPage&&previewFrame.getHeight()>0){
            for(android.view.View v=previewFrame;v!=null&&v!=content;v=(android.view.View)v.getParent())top+=v.getTop();
            want=scroll.getScrollY()>top+previewFrame.getHeight()*0.55f;
        }
        if(!want){
            if(previewFloating){previewFloating=false;
                previewFrame.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0).setDuration(160).setInterpolator(StudioUi.EASE_OUT).start();
                previewFrame.setElevation(0);previewPane.setTranslationZ(0);}
            return;
        }
        if(!previewFloating){previewFloating=true;
            for(android.view.View v=previewFrame;v!=null&&v!=scroll;v=(android.view.View)v.getParent())if(v instanceof android.view.ViewGroup&&v!=previewFrame){((android.view.ViewGroup)v).setClipChildren(false);((android.view.ViewGroup)v).setClipToPadding(false);}
            previewFrame.setElevation(dp(12));previewPane.setTranslationZ(dp(12));
            previewFrame.setPivotX(previewFrame.getWidth());previewFrame.setPivotY(0);
            previewFrame.animate().cancel();previewFrame.setScaleX(0.38f);previewFrame.setScaleY(0.38f);}
        int left=0;for(android.view.View v=previewFrame;v!=null&&v!=content;v=(android.view.View)v.getParent())left+=v.getLeft();
        previewFrame.setTranslationX(content.getWidth()-dp(14)-(left+previewFrame.getWidth()));
        previewFrame.setTranslationY(scroll.getScrollY()-top+dp(10));
    }

    /** Small editable box under the wave: "Inicio 22:28.4". Accepts m:ss, m:ss.s or seconds. */
    private EditText trimBox(String label){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView l=new TextView(this);l.setText(label);l.setTextSize(11);l.setTextColor(StudioUi.MUTED);l.setGravity(Gravity.CENTER);box.addView(l);
        EditText e=StudioUi.edit(this);e.setSingleLine(true);e.setTextSize(15);e.setTextColor(StudioUi.TEXT);e.setGravity(Gravity.CENTER);
        e.setFontFeatureSettings("tnum");e.setBackground(StudioUi.shape(this,StudioUi.SURFACE,StudioUi.BORDER,12));
        e.setPadding(dp(6),dp(8),dp(6),dp(8));
        // Number keyboard: type seconds ("5.3") or minutes:seconds ("1:05.3").
        e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.:,"));
        e.setRawInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setSelectAllOnFocus(true);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        Runnable apply=()->{
            double v=parseClock(e.getText().toString());
            if(v<0){e.setText(clockFine(label.equals("Inicio")?seconds(start):seconds(end)));return;}
            double a=seconds(start),b=seconds(end);
            // Same path as dragging the wave: the subtitles are cut to the new interval, never lost.
            if(label.equals("Inicio")){if(v>=b){note("El inicio debe ser antes del fin.");return;}if(Math.abs(v-a)>0.001)applyTrim(v,b);}
            else{if(v<=a){note("El fin debe ser después del inicio.");return;}if(Math.abs(v-b)>0.001)applyTrim(a,v);}
        };
        e.setOnEditorActionListener((v,id,ev)->{apply.run();e.clearFocus();
            ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(),0);return true;});
        // Tap = the whole time is selected, ready to type over. The keyboard opening shrinks the video and moves the
        // box, which used to drop the selection: it is selected again once the layout settles.
        // First tap: everything selected (type over it). Any tap after that puts the cursor where you touch, to fix
        // one digit; it used to select everything again on every tap, so you could never place the cursor.
        Runnable reselect=()->{if(e.hasFocus())e.selectAll();};
        e.setOnFocusChangeListener((v,f)->{if(!f){e.removeCallbacks(reselect);apply.run();}else{e.postDelayed(reselect,120);e.postDelayed(reselect,400);}});
        final boolean[] wasFocused={false};
        e.setOnTouchListener((v,ev)->{
            if(ev.getAction()==android.view.MotionEvent.ACTION_DOWN)wasFocused[0]=e.hasFocus();
            if(ev.getAction()==android.view.MotionEvent.ACTION_UP&&wasFocused[0])e.removeCallbacks(reselect);
            return false;});
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(4);p.leftMargin=dp(4);p.rightMargin=dp(4);box.addView(e,p);
        controls.add(e);
        return e;
    }
    private LinearLayout nudgeGroup(boolean isStart){
        LinearLayout g=new LinearLayout(this);g.setGravity(Gravity.CENTER);
        g.setBackground(StudioUi.shape(this,StudioUi.SURFACE,StudioUi.BORDER,14));
        TextView minus=nudgeButton("−0.1"),here=nudgeButton(isStart?"Inicio aquí":"Fin aquí"),plus=nudgeButton("+0.1");
        here.setTextColor(StudioUi.ACCENT);
        minus.setOnClickListener(v->nudgeTrim(isStart,-0.1));plus.setOnClickListener(v->nudgeTrim(isStart,0.1));
        here.setOnClickListener(v->{if(!ready||working)return;double now=player.getCurrentPosition()/1000.0;
            if(isStart)applyTrim(Math.min(now,seconds(end)-0.3),seconds(end));else applyTrim(seconds(start),Math.max(now,seconds(start)+0.3));
            StudioUi.haptic(v,false);});
        g.addView(minus,new LinearLayout.LayoutParams(dp(48),dp(44)));g.addView(here,new LinearLayout.LayoutParams(0,dp(44),1));g.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(44)));
        return g;
    }
    private TextView nudgeButton(String text){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(13);t.setGravity(Gravity.CENTER);t.setTextColor(StudioUi.TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setSingleLine(true);StudioUi.pressable(t);controls.add(t);return t;
    }
    private void nudgeTrim(boolean isStart,double by){
        if(!ready||working)return;double a=seconds(start),b=seconds(end);
        if(isStart){a=Math.max(0,Math.min(b-0.3,a+by));applyTrim(a,b);player.seekTo((int)(a*1000));}
        else{b=Math.max(a+0.3,b+by);applyTrim(a,b);player.seekTo((int)(Math.max(a,b-1.5)*1000));}
    }
    private static String clockFine(double s){
        if(s<0)s=0;int m=(int)(s/60);double r=s-m*60;
        return String.format(java.util.Locale.US,"%d:%04.1f",m,r);
    }
    private static double parseClock(String t){
        try{t=t.trim().replace(',','.');if(t.isEmpty())return -1;
            if(t.contains(":")){String[] p=t.split(":");double v=0;for(String x:p)v=v*60+Double.parseDouble(x.trim());return v;}
            return Double.parseDouble(t);}catch(Exception e){return -1;}
    }

    private void editMenu(){
        menu(menuAnchor,new String[]{"Guardar ahora","Inicio y fin exactos","Rehacer clip","Actualizar onda","Compartir el último MP4","Eliminar el clip"},
            new Runnable[]{this::saveProject,this::exactTrim,this::redoClip,this::loadWaveform,this::shareLastExport,this::deleteOpenClip});
    }
    /** "Rehacer clip" from the project list: done once the clip is open and its video ready. */
    private boolean redoAfterOpen;
    /**
     * Same moment of the class, made again: you tap the person to frame, then the subtitles are transcribed and
     * timed to the voice once more. Style, colors, title and speed stay.
     */
    private void redoClip(){redoClip(true);}
    /** @param ask from the editor's menu it asks first; from the project's ⋮ it starts at once (you already chose it). */
    private boolean redoStarting,redoAnyway;
    private void redoClip(boolean ask){
        if(working||redoStarting||pickerOpen)return;
        if(source==null||(!ready&&!redoAnyway)){redoAfterOpen=true;return;}
        redoAnyway=false;
        Runnable go=()->{
                if(redoStarting)return;redoStarting=true;
                progressPanel.show("Abriendo el video…");
                final Uri uri=source;final double t=(seconds(start)+seconds(end))/2;
                frameWorker.execute(()->{
                    android.graphics.Bitmap frame=null;
                    try(android.media.MediaMetadataRetriever m=new android.media.MediaMetadataRetriever()){
                        m.setDataSource(this,uri);frame=m.getScaledFrameAtTime(Math.round(t*1000000),android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,1280);
                    }catch(Exception ignored){}
                    final android.graphics.Bitmap f=frame;
                    runOnUiThread(()->{
                        redoStarting=false;progressPanel.show("");
                        if(uri.equals(source)&&!player.isPlaying())player.reload();
                        if(isDestroyed())return;
                        if(f==null||f.getWidth()<=f.getHeight()){redoInBackground();return;}
                        showPersonPicker(f,look.frameX>=0?look.frameX:.5f,"Toca a la persona que habla","El clip se centra en ella. Después se rehacen los subtítulos, en segundo plano.",
                            x->{look.frameX=x;look.frameY=lastPickedY;look.zoom=lastPickedZoom;applyFocus();faceTracking.setChecked(true);paintPersonRow();lookChanged();redoInBackground();},this::redoInBackground);
                    });
                });
            };
        if(!ask){go.run();return;}
        new Sheet(this).setTitle("Rehacer clip")
            .setMessage("Mismo momento de la clase. Primero eliges a la persona que habla; luego se vuelven a hacer los subtítulos, sincronizados con la voz. Tu estilo, colores, título y velocidad se quedan.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Empezar",(d,w)->go.run()).show();
    }

    /** The subtitles are redone by the background worker: you can leave, open another clip and redo it too (they wait in line). */
    private void redoInBackground(){
        if(openProjectName==null)return;
        autosave();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            options.put("kind","redo");options.put("title","Rehacer clip"+(activeTitle==null||activeTitle.trim().isEmpty()?"":" · "+activeTitle.trim()));
            options.put("redo",new org.json.JSONArray().put(openProjectName));
            if(ProcessingJob.occupied(this)){int place=ProcessingJob.enqueue(this,options);note("Rehacer clip quedó en la fila (lugar "+place+"). Puedes seguir usando la app.");refreshJob();}
            else{ProcessingJob.create(this,options);startProcessing();note("Rehaciendo los subtítulos en segundo plano. Puedes rehacer otro clip.");}
            // Out of the clip editor, back to its project: the clip is being redone, nothing to adjust meanwhile.
            try{player.pause();}catch(Exception ignored){}
            if(libraryKind!=null||currentFolder!=null)backFromClip();
            else{ProjectFolders.Folder owner=currentFolder;
                if(owner==null)for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts))if(ProjectFolders.clips(drafts,f).contains(openProjectName)){owner=f;break;}
                if(owner!=null)showFolder(owner);else showFolders();}
            // The editor lets go of the clip, so a later autosave can't write the old subtitles over the redone ones.
            openProjectName=null;
        }catch(Exception e){note(e.getMessage());}
    }

    /** The clip on screen: deleted after asking, then back to its project. */
    private void deleteOpenClip(){
        if(working||openProjectName==null)return;
        String clip=openProjectName;
        ProjectFolders.Folder owner=currentFolder;
        if(owner==null)for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts))if(ProjectFolders.clips(drafts,f).contains(clip)){owner=f;break;}
        final ProjectFolders.Folder f=owner;
        new Sheet(this).setTitle("¿Eliminar el clip?")
            .setMessage("Se borra este clip y sus subtítulos. Si ya lo exportaste, el MP4 de la galería se queda.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{try{player.stopPlayback();}catch(Exception ignored){}
                drafts.delete(clip);ProjectFolders.thumbFile(this,"clip-"+clip).delete();openProjectName=null;source=null;ready=false;
                note("Clip eliminado");if(f!=null)showFolder(f);else showFolders();}).show();
    }
    /** Exact start/end in seconds, for the rare case the waveform is not precise enough. */
    private void exactTrim(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText a=dictionaryField(form,"Inicio (segundos)","0");a.setText(start.getText());
        a.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText b=dictionaryField(form,"Fin (segundos)","60");b.setText(end.getText());
        b.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        Sheet sheet=new Sheet(this);sheet.setTitle("Inicio y fin exactos");
        sheet.setMessage("En segundos del video original.").setView(form).setNegativeButton("Cancelar",null)
            .setPositiveManual("Aplicar",()->{
                try{double x=Double.parseDouble(a.getText().toString().trim()),y=Double.parseDouble(b.getText().toString().trim());
                    if(x<0||y<=x)throw new IllegalArgumentException();
                    start.setText(a.getText().toString().trim());end.setText(b.getText().toString().trim());autosave();sheet.dismiss();}
                catch(Exception e){b.setError("El fin debe ser mayor que el inicio");}
            });
        sheet.show();
    }

    /** Frees the space of a finished project; everything made stays, and the videos come back by themselves when opened. */
    private void archiveProject(ProjectFolders.Folder f){
        if(working)return;
        progressPanel.show("Calculando espacio…");
        worker.execute(()->{
            long bytes=ProjectFolders.archivableBytes(this,drafts,f);
            runOnUiThread(()->{progressPanel.show("");if(isDestroyed())return;
                if(bytes<500_000){Popup.show(this,true,"Ya está archivado","Este proyecto casi no ocupa espacio.","Entendido",null,null,null);return;}
                Runnable ask=()->new Sheet(this).setTitle("¿Archivar «"+f.name+"»?")
                    .setMessage("Libera "+ProjectFolders.megabytes(bytes)+". Clips, subtítulos, Word y folleto se quedan; al abrir un clip, su video se vuelve a bajar solo.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Archivar",(d,w)->worker.execute(()->{
                        if(f.source!=null&&openProjectName!=null&&ProjectFolders.clips(drafts,f).contains(openProjectName))runOnUiThread(()->{try{player.stopPlayback();}catch(Exception ignored){}});
                        long freed=ProjectFolders.archive(this,drafts,f);
                        runOnUiThread(()->{note("Proyecto archivado · "+ProjectFolders.megabytes(freed)+" libres");if(currentFolder!=null)showFolder(f);else showFolders();});
                    })).show();
                // The first time, what it is for, in plain words.
                android.content.SharedPreferences hp=getSharedPreferences("home",MODE_PRIVATE);
                if(!hp.getBoolean("archiveExplained",false)){hp.edit().putBoolean("archiveExplained",true).apply();
                    Popup.show(this,true,"Archivar proyecto","Sirve para ahorrar espacio cuando ya terminaste: se borran los videos que la app bajó, y se queda todo lo que hiciste. Si después lo necesitas, ábrelo y se vuelve a preparar solo (necesita internet).","Seguir",ask,"Cancelar",null);}
                else ask.run();
            });
        });
    }

    /** From the project: choose what to delete — clips, Word, folleto, or the whole project. */
    private void deleteFromProject(ProjectFolders.Folder f){
        java.util.List<String> labels=new java.util.ArrayList<>();java.util.List<Runnable> actions=new java.util.ArrayList<>();
        int clips=ProjectFolders.clips(drafts,f).size();
        if(clips>0){labels.add(clips==1?"Solo el clip":"Solo los "+clips+" clips");actions.add(()->confirmPart(f,"clips",clips==1?"el clip":"los "+clips+" clips"));}
        if(ProjectFolders.hasDocument(this,f,"full")){labels.add("Solo el Word");actions.add(()->confirmPart(f,"full","el Word"));}
        if(ProjectFolders.hasDocument(this,f,"brief")){labels.add("Solo el folleto");actions.add(()->confirmPart(f,"brief","el folleto"));}
        labels.add("Todo el proyecto");actions.add(()->confirmDeleteFolder(f));
        new Sheet(this).setTitle("Eliminar de «"+f.name+"»").setItems(labels.toArray(new CharSequence[0]),(d,w)->actions.get(w).run()).show();
    }
    private void confirmPart(ProjectFolders.Folder f,String part,String what){
        new Sheet(this).setTitle("¿Eliminar "+what+"?")
            .setMessage(part.equals("clips")?"El Word, el folleto y la transcripción se quedan. Los MP4 de la galería también.":"Lo demás del proyecto se queda, y la clase transcrita también: lo puedes rehacer.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{
                try{if(part.equals("clips")){ProjectFolders.deleteClips(this,drafts,f);openProjectName=null;}else ProjectFolders.deleteDocument(this,f,part);
                    note(Character.toUpperCase(what.charAt(0))+what.substring(1)+(what.startsWith("los")?" eliminados":" eliminado"));
                    if(currentFolder!=null)showFolder(f);else showFolders();}
                catch(Exception e){note("No se pudo eliminar.");}
            }).show();
    }
    private void confirmDeleteFolder(ProjectFolders.Folder f){
        int clips=ProjectFolders.clips(drafts,f).size();
        new Sheet(this).setTitle("¿Eliminar «"+f.name+"»?")
            .setMessage("Se borran "+(clips==1?"1 clip":clips+" clips")+", el Word, el folleto y la transcripción de este video. Los MP4 que ya exportaste a la galería se quedan.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{
                try{ProjectFolders.delete(this,drafts,f);if(openProjectName!=null&&ProjectFolders.clips(drafts,f).isEmpty())openProjectName=null;note("Proyecto eliminado");showFolders();}
                catch(Exception e){note("No se pudo eliminar el proyecto.");}
            }).show();
    }

    private void confirmDeleteClip(String clip,ProjectFolders.Folder f){
        new Sheet(this).setTitle("¿Eliminar este clip?")
            .setMessage("Se borra el clip y sus subtítulos. Si ya lo exportaste, el MP4 de la galería se queda.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->{drafts.delete(clip);ProjectFolders.thumbFile(this,"clip-"+clip).delete();
                if(clip.equals(openProjectName))openProjectName=null;note("Clip eliminado");showFolder(f);}).show();
    }

    private void renameFolder(ProjectFolders.Folder f){
        EditText text=StudioUi.edit(this);text.setSingleLine(true);text.setText(f.name);StudioUi.field(text);
        new Sheet(this).setTitle("Nombre del proyecto").setView(text).setNegativeButton("Cancelar",null)
            .setPositiveButton("Guardar",(d,w)->{String v=text.getText().toString().trim();if(v.isEmpty())return;
                try{ProjectFolders.rename(this,f.id,v);f.name=v;if(currentFolder==null)showFolders();else showFolder(f);}catch(Exception e){note("No se pudo cambiar el nombre.");}}).show();
    }

    private void startClipsFor(ProjectFolders.Folder f){
        projectName.setText(f.name);
        if(ProjectFolders.youtubeId(f.source)!=null){youtube.setText(f.source);}
        else{automaticLocal=Uri.parse(f.source);localName.setText("Video del proyecto");youtube.setText("");}
        showPage(createPage);
    }
    private void showResults(List<String> names,String summary) {
        resultCards.removeAllViews();generatedNames=new ArrayList<>(names);resultSummary.setText(cleanSummary(summary));
        paintRetry(summary);
        if(names.isEmpty())label(resultCards,"Todavía no hay clips disponibles.");
        int i=0;
        controls.removeIf(v->v.getParent()==null && v!=homePage && v!=editPage && v!=createPage && v!=resultsPage && v!=settingsPage);
        for(String name:names) {
            try{
                Bundle state=drafts.load(name);if(state==null)continue;
                double a=Double.parseDouble(state.getString("start","0")),b=Double.parseDouble(state.getString("end","0"));
                i++;String title=state.getString("clipTitle","");if(title.trim().isEmpty())title="Clip "+i;
                String subtitle=String.format(Locale.US,"%.1f segundos · %s",b-a,state.getString("clipReason","Proyecto guardado"));
                String capText=state.getString("caption","");
                try{
                    List<Captions.Cue> cs=Captions.parse(capText,b-a);
                    if(!cs.isEmpty())subtitle+="\n\n"+cs.get(0).text;
                }catch(Exception ignored){}
                actionCard(resultCards,title,subtitle,false,()->{
                    openClip(name,state);
                });
            }catch(Exception e){label(resultCards,"No se pudo abrir "+name);}
        }
        showPage(resultsPage);
        StudioUi.stagger(resultCards);
        boolean generated=!summary.startsWith("Proyectos guardados")&&!names.isEmpty();
        captionStudio.setVisibility(generated&&captionStudio.bind(names)?android.view.View.VISIBLE:android.view.View.GONE);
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
    private TextView retryButton;
    /** Missing clips can be made again: the ones already made are kept. */
    private void paintRetry(String summary){
        if(retryButton==null){retryButton=new TextView(this);retryButton.setText("Reintentar los que faltan");retryButton.setTextSize(15);
            retryButton.setTextColor(StudioUi.ACCENT);retryButton.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            retryButton.setMinHeight(dp(48));retryButton.setGravity(Gravity.CENTER_VERTICAL);
            resultsPage.addView(retryButton,resultsPage.indexOfChild(resultSummary)+1);
            retryButton.setOnClickListener(v->{
                if(working||ProcessingService.running)return;
                try{ProcessingJob j=ProcessingJob.read(this);if(j==null)return;
                    j.data.put("clipsDone",false);j.update("paused","Reintentando los clips que faltan…");
                    startProcessing();retryButton.setVisibility(android.view.View.GONE);showPage(homePage);
                }catch(Exception e){note("No se pudo reintentar.");}});}
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+) de (\\d+) clips preparados").matcher(summary==null?"":summary);
        boolean missing=m.find()&&Integer.parseInt(m.group(1))<Integer.parseInt(m.group(2));
        retryButton.setVisibility(missing?android.view.View.VISIBLE:android.view.View.GONE);
    }
    /**
     * Opens a clip with its latest saved edits (never the copy from when the list was drawn).
     * The clip already open comes back exactly as it was, undo history included.
     */
    /** Where you were when you opened a clip: how far down, and whether the clip list was open. */
    private int returnScroll=-1;private boolean returnClipsOpen,returning;private LinearLayout folderClipList;
    /** Back from a clip (arrow or gesture): the same screen, list open or not, at the same height, without redrawing in steps. */
    private void backFromClip(){
        returning=true;
        try{if(libraryKind!=null)showLibrary(libraryKind);else if(currentFolder!=null)showFolder(currentFolder);else showFolders();}
        finally{returning=false;}
        final int y=returnScroll;
        if(y>0){scroll.post(()->scroll.post(()->scroll.scrollTo(0,y)));}
    }
    private void openClip(String name,Bundle listed){
        if(activePage==folderPage){returnScroll=scroll.getScrollY();returnClipsOpen=folderClipList!=null&&folderClipList.getVisibility()==android.view.View.VISIBLE;}
        CloudMedia.archived(this,name,false);
        if(name.equals(openProjectName)&&source!=null){showPage(editPage);return;}
        autosave();
        Bundle fresh=null;try{fresh=drafts.load(name);}catch(Exception ignored){}
        openProjectName=name;restore(fresh!=null?fresh:listed);showPage(editPage);
    }
    private void exportAll() {
        if(generatedNames.isEmpty()){note("No hay clips para exportar.");return;}
        if(working)return;
        autosave();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            options.put("kind","export");options.put("clips",new org.json.JSONArray(generatedNames));
            submit(options);showPage(homePage);
        }catch(Exception e){note(e.getMessage());jobMenu();}
    }
    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void label(LinearLayout layout, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(16);
        view.setTextColor(StudioUi.TEXT);
        view.setPadding(dp(2), dp(14), 0, dp(2));
        StudioUi.add(layout, view);
    }

    private void addControl(LinearLayout layout, android.view.View view) {
        StudioUi.decorate(view);
        StudioUi.add(layout, view);
        controls.add(view);
    }

    private void button(LinearLayout layout, String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        addControl(layout, button);
        StudioUi.button(button, value.startsWith("Exportar") || value.startsWith("Buscar fragmentos")
                || value.startsWith("Transcribir") || value.startsWith("Generar") || value.equals("Crear clips"));
        button.setOnClickListener(v -> {
            if (!working) action.run();
        });
    }

    private EditText number(LinearLayout layout, String value, boolean control) {
        EditText e = StudioUi.edit(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(value);
        if (control) addControl(layout, e);
        else layout.addView(e);
        return e;
    }

    private Spinner spinner(LinearLayout layout, String[] options) {
        StudioUi.Picker s = new StudioUi.Picker(this, null, options);
        addControl(layout, s.selector);
        layout.addView(s);
        controls.add(s);
        return s;
    }

    private double seconds(EditText e) {
        try {
            return Double.parseDouble(e.getText().toString().trim());
        } catch (Exception ex) {
            return -1;
        }
    }

    private void note(String message) {
        runOnUiThread(() -> {
            if (!isDestroyed()) progressPanel.show(message);
        });
    }

    private boolean begin() {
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

    private void finish(String message) {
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

    private int taskGen;private volatile boolean taskCancelled;
    private void task(Runnable work) {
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
    private void cancelTask(){
        if(!working)return;
        taskCancelled=true;taskGen++;
        finish("Cancelado. Puedes seguir usando la app.");
    }

    private void backupMenu() {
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

    private void chooseVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, 10);
    }

    private void loadWaveform(){
        // Also while a class is being processed (it used to stay empty then): it only reads a few minutes of audio.
        if(!ready||source==null||waveform==null||activePage!=editPage)return;
        final Uri uri=source;final int version=++waveformVersion;
        double a=seconds(start),b=seconds(end),duration=player.getDuration()/1000.0;
        if(a<0||b<=a||duration<=0)return;
        final double l=Math.max(0,a-8),r=Math.min(duration,Math.min(b+8,l+196));
        if(r<=l)return;
        waveform.loading(l,r,a,b);
        waveformWorker.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try{float[] peaks=WaveformTrim.peaks(AudioDecoder.read(this,uri,l,r,text->{if(version!=waveformVersion)throw new java.util.concurrent.CancellationException();}),120);
                runOnUiThread(()->{if(!isDestroyed()&&version==waveformVersion)waveform.setPeaks(peaks);});
            }catch(Exception|LinkageError e){runOnUiThread(()->{if(!isDestroyed()&&version==waveformVersion)waveform.unavailable();});}
        });
    }
    private void applyTrim(double a,double b){
        if(!ready||working||b<=a)return;
        lastExportUri=null;
        double oldA=seconds(start),oldB=seconds(end);
        // Cut from the subtitles as they were before trimming started: moving a handle in and back out
        // brings them all back, and widening the clip keeps the ones it had.
        if(trimBase==null){trimBase=caption.getText().toString();trimBaseA=oldA;trimBaseB=oldB;}
        List<Captions.Cue> adjusted=Collections.emptyList();
        boolean extendsRange=a<trimBaseA-.6||b>trimBaseB+.6;
        try{adjusted=Captions.slice(Captions.parse(trimBase,trimBaseB-trimBaseA),a-trimBaseA,b-trimBaseA);}
        catch(Exception e){adjusted=null;}
        if(adjusted==null){note("No se pudieron ajustar los subtítulos; se dejaron como estaban.");adjusted=Collections.emptyList();
            try{adjusted=Captions.slice(Captions.parse(caption.getText().toString(),1e6),a-oldA,b-oldA);}catch(Exception ignored){}}
        adjustingTrim=true;
        start.setText(String.format(Locale.US,"%.3f",a));end.setText(String.format(Locale.US,"%.3f",b));
        caption.setText(Captions.serialize(adjusted));adjustingTrim=false;
        refreshCaptions();waveform.interval(a,b);player.seekTo((int)(a*1000));autosave();
        if(extendsRange&&!trimAsked){trimAsked=true;new Sheet(this).setTitle("Actualizar subtítulos").setMessage("La parte nueva del clip todavía no tiene subtítulos. Los que ya tenías se quedan. ¿Hacer los de la parte nueva?").setPositiveButton("Hacer subtítulos",(d,w)->transcribe()).setNegativeButton("Después",null).show();}
    }
    private void shareLastExport(){
        if(lastExportUri==null&&openProjectName!=null){try{Bundle state=drafts.load(openProjectName);String uri=state==null?"":state.getString("exportUri","");if(!uri.isEmpty())lastExportUri=Uri.parse(uri);}catch(Exception ignored){}}
        if(lastExportUri==null){note("Exporta el clip primero.");return;}
        ShareTargets.video(this,lastExportUri);
    }
    /** Is this video on this device? (a clip made on the phone points to the phone's files) */
    private boolean available(Uri u){
        try{
            if("file".equals(u.getScheme()))return u.getPath()!=null&&new java.io.File(u.getPath()).isFile();
            try(android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(u,"r")){return fd!=null;}
        }catch(Exception e){return false;}
    }
    /**
     * The clip came from another device (Drive sync syncs edits, never videos): a YouTube clip downloads its
     * piece of the class again here; a clip from a phone video asks for the same video on this device.
     */
    private boolean recovering;
    private void recoverSource(Bundle state){
        source=null;ready=false;recovering=true;try{player.stopPlayback();}catch(Exception ignored){}
        String clip=openProjectName;
        if(clip!=null&&DriveSync.enabled(this)&&!cloudTried.contains(clip)){
            // First choice: the clip's own piece in the cloud.
            cloudTried.add(clip);
            if(!begin()){note("Espera a que termine lo que se está procesando.");return;}
            progressPanel.show("Bajando este clip de la nube…");
            DriveSync.token(this,(token,error)->{
                if(token==null){endRecover();cloudTried.remove(clip);recoverOther(state);return;}
                new Thread(()->{
                    CloudMedia.Local got=null;
                    try{got=CloudMedia.fetchNow(this,token,clip,p->runOnUiThread(()->progressPanel.show("Bajando este clip de la nube… "+p+"%")));}
                    catch(Exception ignored){}
                    final boolean ok=got!=null;
                    runOnUiThread(()->{endRecover();
                        if(clip.equals(openProjectName)){if(ok){recovering=false;restore(state);}else recoverOther(state);}
                        cloudTried.remove(clip);});
                },"clip-cloud").start();
            });
            return;
        }
        recoverOther(state);
    }
    private final java.util.Set<String> cloudTried=new java.util.HashSet<>();
    private void recoverOther(Bundle state){
        source=null;ready=false;recovering=true;
        String url=state.getString("youtube","");
        double a=parseD(state.getString("segA",""),-1),b=parseD(state.getString("segB",""),-1);
        if(!url.isEmpty()&&a>=0&&b>a){
            String name=openProjectName;
            if(!begin()){note("Espera a que termine lo que se está procesando.");return;}
            progressPanel.show("Bajando el video de este clip (se hizo en otro aparato)…");
            new Thread(()->{
                try{
                    java.io.File f=YouTubeEngine.download(this,url,a,b,t->runOnUiThread(()->progressPanel.show(t)));
                    state.putString("source",Uri.fromFile(f).toString());
                    if(name!=null)drafts.save(name,state);
                    runOnUiThread(()->{endRecover();if(name!=null&&name.equals(openProjectName)){recovering=false;restore(state);}});
                }catch(Exception e){runOnUiThread(()->{endRecover();
                    note("No se pudo bajar el video de este clip. Revisa tu internet y vuelve a abrirlo.");});}
            },"clip-recover").start();
            return;
        }
        boolean sync=DriveSync.enabled(this);
        String wait="Abre Derashtudio en el aparato donde se hizo, con Wi-Fi: el clip se sube solo a la nube. Luego vuelve a abrirlo aquí.";
        if(!url.isEmpty()){
            new Sheet(this).setTitle("Este clip aún no está en la nube").setMessage(sync?wait:"Enciende la sincronización con Google Drive en Ajustes, en los dos aparatos, y los clips pasan solos de uno a otro.")
                .setPositiveButton("Entendido",null).show();
            return;
        }
        pendingRecover=state;
        new Sheet(this).setTitle(sync?"Este clip aún no está en la nube":"Elige el video de este clip").setMessage(sync?wait+"\n\nO elige aquí el mismo video y el clip queda igual.":"El clip se hizo con un video que está en el otro aparato. Elige ese mismo video aquí y el clip queda igual.")
            .setNegativeButton("Ahora no",null).setPositiveButton("Elegir video",(d,w)->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/*");
                startActivityForResult(i,PICK_RECOVER);}).show();
    }
    private void endRecover(){
        if(isDestroyed())return;working=false;getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for(android.view.View control:controls)control.setEnabled(true);editor.setBusy(false);progressPanel.busy(false);
    }
    /** If the clip's video is not here but its cloud piece is, the editor works on the piece. */
    private Bundle fromCloud(Bundle state){
        canonicalSource=null;sourceOffset=0;fragmentUri=null;
        carried.clear();for(String k:CARRY)if(state.containsKey(k))carried.putString(k,state.getString(k));
        String saved=state.getString("source");String clip=openProjectName!=null?openProjectName:state.getString("openProjectName");
        if(saved==null||clip==null||available(Uri.parse(saved)))return state;
        CloudMedia.Local piece=CloudMedia.local(this,clip);
        if(piece==null)return state;
        double off=piece.offset;
        Bundle out=new Bundle(state);
        fragmentUri=Uri.fromFile(piece.file);canonicalSource=saved;sourceOffset=off;
        out.putString("source",fragmentUri.toString());
        out.putString("start",fmt(Math.max(0,CloudMedia.num(state.getString("start","0"))-off)));
        out.putString("end",fmt(Math.max(0,CloudMedia.num(state.getString("end","0"))-off)));
        out.putInt("position",(int)Math.max(0,state.getInt("position",0)-off*1000));
        return out;
    }
    /** Back to the original video's timeline before saving. */
    private void toCanonical(Bundle out){
        for(String k:CARRY)if(carried.containsKey(k)&&!out.containsKey(k))out.putString(k,carried.getString(k));
        if(canonicalSource==null||fragmentUri==null||source==null||!source.equals(fragmentUri))return;
        out.putString("source",canonicalSource);
        out.putString("start",fmt(CloudMedia.num(out.getString("start","0"))+sourceOffset));
        out.putString("end",fmt(CloudMedia.num(out.getString("end","0"))+sourceOffset));
        out.putInt("position",(int)(out.getInt("position",0)+sourceOffset*1000));
    }
    private static String fmt(double v){
        String t=String.format(java.util.Locale.US,"%.3f",v);
        t=t.replaceAll("0+$","");if(t.endsWith("."))t=t.substring(0,t.length()-1);return t;
    }
    private Bundle pendingRecover;private static final int PICK_RECOVER=94;
    private static double parseD(String v,double d){try{return Double.parseDouble(v);}catch(Exception e){return d;}}
    private String trimBase;private double trimBaseA,trimBaseB;private boolean trimAsked;
    private String clipYoutube, clipOrigin;
    /**
     * A clip opened from its cloud piece: the player shows the piece, but the clip is saved with the original
     * video and its times in that video (the piece starts {@code sourceOffset} seconds into it).
     */
    private String canonicalSource;private double sourceOffset;private Uri fragmentUri;
    /** Clip data the editor does not show but must keep (where the clip is in the class). */
    private final Bundle carried=new Bundle();
    private static final String[] CARRY={"segA","segB"};
    private void loadSource(Uri uri, Bundle state) {
        if (state == null) { clipYoutube = null; clipOrigin = null; canonicalSource = null; sourceOffset = 0; fragmentUri = null; carried.clear(); look.frameX = -1; look.frameY = -1; look.zoom = -1; player.setFocus(-1, -1); }
        waveformVersion++;lastExportUri=null;trackGeneration++;tracking=false;trackKey="";
        source = uri;
        ready = false;
        player.stopPlayback();
        overlay.setText("");
        player.setOnPreparedListener(m -> {
            boolean wasReady=ready;
            ready = true;
            timeline.setMax(Math.max(1, m.getDuration()));
            if (state == null&&!wasReady) {
                start.setText("0");
                end.setText(String.valueOf(Math.min(60, m.getDuration() / 1000.0)));
                caption.setText("");
                player.seekTo(1);
            } else if(state!=null&&!wasReady) {
                // A clip opens at its Inicio (it used to open where it last stopped, usually its very end).
                int saved=state.getInt("position", 0),from=(int)(seconds(start)*1000),to=(int)(seconds(end)*1000);
                player.seekTo(Math.max(0, Math.min(m.getDuration(), saved>=from&&saved<to-150?saved:from)));
            }
            refreshCaptions();
            loadWaveform();
            ensureFrame();
            handler.postDelayed(this::ensureTrack,600);
            autosave();
            if(redoAfterOpen){redoAfterOpen=false;handler.postDelayed(()->redoClip(false),300);}
            if (!working) progressPanel.show("Video listo · " + (m.getDuration() / 1000) + " s");
        });
        player.setOnErrorListener((m, w, e) -> {
            ready = false;
            progressPanel.show("No se pudo reproducir el video");
            return true;
        });
        player.setVideoURI(uri);
    }

    private LinearLayout personRow;
    private void paintPersonRow(){if(personRow!=null)StudioUi.rowDetailIn(personRow,look.frameX>=0?"Elegida · toca para cambiar":"Toca para elegir a quien habla");}

    /** "Toca a la persona que habla": a frame of the class with the vertical box over the chosen person. */
    private void pickPerson(){
        if(source==null||!ready||working)return;
        final Uri uri=source;final double t=(seconds(start)+seconds(end))/2;
        progressPanel.show("Abriendo el video…");
        frameWorker.execute(()->{
            android.graphics.Bitmap frame=null;
            try(android.media.MediaMetadataRetriever m=new android.media.MediaMetadataRetriever()){
                m.setDataSource(this,uri);frame=m.getScaledFrameAtTime(Math.round(t*1000000),android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,1280);
            }catch(Exception ignored){}
            final android.graphics.Bitmap f=frame;
            runOnUiThread(()->{progressPanel.show("");if(isDestroyed())return;if(f==null){note("No se pudo leer el video.");return;}showPersonPicker(f);});
        });
    }
    private void showPersonPicker(android.graphics.Bitmap frame){
        showPersonPicker(frame,look.frameX>=0?look.frameX:.5f,"Toca a la persona que habla",
            "El clip vertical se centra en ella. Con «Seguir a la persona» encendido, el cuadro la sigue a ella y no a otras caras.",
            x->{look.frameX=x;look.frameY=lastPickedY;look.zoom=lastPickedZoom;applyFocus();faceTracking.setChecked(true);paintPersonRow();lookChanged();},null);
    }
    private void showPersonPicker(android.graphics.Bitmap one,float start,String title,String message,java.util.function.Consumer<Float> done,Runnable skip){
        showPersonPicker(java.util.Collections.singletonList(one),start,title,message,done,skip);
    }
    /** Several pictures: "Otra imagen" moves to the next moment of the class (for intros where the person is not seen yet). */
    /** Only one "choose the person" screen at a time (two requests close together used to open it twice). */
    private boolean pickerOpen;
    private void showPersonPicker(java.util.List<android.graphics.Bitmap> frames,float start,String title,String message,java.util.function.Consumer<Float> done,Runnable skip){
        if(pickerOpen)return;
        // The box: drag it to the person; pull a corner (like the logo) to choose how close. It starts where the app suggests.
        final float[] sel={start};final int[] at={0};
        float faceY=FaceCrop.faceYNear(frames.get(0),start);
        final float[] zoom={look.zoom>0?look.zoom:FaceCrop.zoomFor(faceY)};
        final float[] cy={faceY>=0?faceY+FaceCrop.HEADROOM/zoom[0]:.5f};
        final Runnable refill=morePictures;morePictures=null;
        final TextView closeness=new TextView(this);
        android.view.View pick=new android.view.View(this){
            final android.graphics.Paint shade=new android.graphics.Paint(),line=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                    knob=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            {shade.setColor(0x99000000);line.setStyle(android.graphics.Paint.Style.STROKE);line.setStrokeWidth(dp(3));line.setColor(StudioUi.ACCENT);knob.setColor(StudioUi.ACCENT);}
            float lastX,lastY,anchorX,anchorY;int corner=-1;boolean moving;
            /** The box now: left, top, width, height (pixels). */
            float[] boxRect(){int w=getWidth(),h=getHeight();float bh=h/zoom[0],bw=Math.min(w,bh*9f/16f);
                return new float[]{Math.max(0,Math.min(w-bw,sel[0]*w-bw/2)),Math.max(0,Math.min(h-bh,cy[0]*h-bh/2)),bw,bh};}
            @Override protected void onMeasure(int w,int h){android.graphics.Bitmap frame=frames.get(at[0]);int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.round(width*frame.getHeight()/(float)frame.getWidth()));}
            @Override protected void onDraw(android.graphics.Canvas c){
                android.graphics.Bitmap frame=frames.get(at[0]);
                int w=getWidth(),h=getHeight();
                c.drawBitmap(frame,null,new android.graphics.Rect(0,0,w,h),null);
                float[] b=boxRect();float x0=b[0],y0=b[1],bw=b[2],bh=b[3];
                c.drawRect(0,0,w,y0,shade);c.drawRect(0,y0+bh,w,h,shade);c.drawRect(0,y0,x0,y0+bh,shade);c.drawRect(x0+bw,y0,w,y0+bh,shade);
                c.drawRoundRect(x0+dp(2),y0+dp(2),x0+bw-dp(2),y0+bh-dp(2),dp(8),dp(8),line);
                // Corner handles, like the logo's.
                float r=dp(7);
                c.drawCircle(x0+dp(2),y0+dp(2),r,knob);c.drawCircle(x0+bw-dp(2),y0+dp(2),r,knob);
                c.drawCircle(x0+dp(2),y0+bh-dp(2),r,knob);c.drawCircle(x0+bw-dp(2),y0+bh-dp(2),r,knob);
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e){
                getParent().requestDisallowInterceptTouchEvent(true);
                if(e.getPointerCount()>1)return true;
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_DOWN:{
                        // On a corner: resize with the opposite corner held still (like the logo).
                        float[] b=boxRect();float[][] cs={{b[0],b[1]},{b[0]+b[2],b[1]},{b[0],b[1]+b[3]},{b[0]+b[2],b[1]+b[3]}};
                        corner=-1;
                        for(int i=0;i<4;i++)if(Math.hypot(e.getX()-cs[i][0],e.getY()-cs[i][1])<dp(30)){corner=i;anchorX=cs[3-i][0];anchorY=cs[3-i][1];break;}
                        // Only dragging moves it: a touch inside the box picks it up; a touch elsewhere does nothing.
                        moving=corner<0&&e.getX()>=b[0]-dp(8)&&e.getX()<=b[0]+b[2]+dp(8)&&e.getY()>=b[1]-dp(8)&&e.getY()<=b[1]+b[3]+dp(8);
                        lastX=e.getX();lastY=e.getY();return true;}
                    case android.view.MotionEvent.ACTION_MOVE:
                        if(corner>=0){
                            int w=getWidth(),h=getHeight();
                            // Size from the farthest of the two directions, always 9:16; no larger than the picture.
                            float bh=Math.max(Math.abs(e.getY()-anchorY),Math.abs(e.getX()-anchorX)*16f/9f);
                            bh=Math.max(h/1.8f,Math.min(h,Math.min(bh,w*16f/9f)));
                            float bw=bh*9f/16f;
                            float left=corner==0||corner==2?anchorX-bw:anchorX,top=corner==0||corner==1?anchorY-bh:anchorY;
                            zoom[0]=h/bh;
                            sel[0]=Math.max(0,Math.min(1,(left+bw/2)/w));cy[0]=Math.max(0,Math.min(1,(top+bh/2)/h));
                            closeness.setText(zoomText(zoom[0]));invalidate();return true;
                        }
                        if(!moving)return true;
                        sel[0]=Math.max(0,Math.min(1,sel[0]+(e.getX()-lastX)/getWidth()));
                        cy[0]=Math.max(0,Math.min(1,cy[0]+(e.getY()-lastY)/getHeight()));
                        lastX=e.getX();lastY=e.getY();invalidate();return true;
                    case android.view.MotionEvent.ACTION_UP:if(corner>=0||moving)StudioUi.haptic(this,false);corner=-1;moving=false;return true;
                    default:return true;
                }
            }
        };
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.addView(pick);
        // Two quick choices under the picture: the whole height, or closer (the corners fine-tune either).
        LinearLayout zoomRow=new LinearLayout(this);zoomRow.setPadding(0,dp(12),0,0);
        TextView full=new TextView(this),near=new TextView(this);
        full.setText("Toda la altura");near.setText("Acercamiento");
        final float suggested=Math.max(1.2f,FaceCrop.zoomFor(faceY));
        Runnable paintChoice=()->{boolean isFull=zoom[0]<1.02f;
            full.setBackground(StudioUi.shape(this,isFull?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));full.setTextColor(isFull?StudioUi.ON_ACCENT:StudioUi.TEXT);
            near.setBackground(StudioUi.shape(this,!isFull?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));near.setTextColor(!isFull?StudioUi.ON_ACCENT:StudioUi.TEXT);};
        for(TextView b:new TextView[]{full,near}){b.setTextSize(15);b.setGravity(Gravity.CENTER);StudioUi.pressable(b);}
        LinearLayout.LayoutParams h1=new LinearLayout.LayoutParams(0,dp(42),1),h2=new LinearLayout.LayoutParams(0,dp(42),1);h2.leftMargin=dp(8);
        zoomRow.addView(full,h1);zoomRow.addView(near,h2);
        full.setOnClickListener(v->{zoom[0]=1f;cy[0]=.5f;paintChoice.run();pick.invalidate();});
        near.setOnClickListener(v->{if(zoom[0]<1.02f){zoom[0]=suggested;if(faceY>=0)cy[0]=faceY+FaceCrop.HEADROOM/zoom[0];}paintChoice.run();pick.invalidate();});
        closeness.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence a,int b,int c,int d){}public void onTextChanged(CharSequence a,int b,int c,int d){}
            public void afterTextChanged(android.text.Editable e){paintChoice.run();}});
        paintChoice.run();
        box.addView(zoomRow);
        TextView tip=new TextView(this);tip.setTextSize(13);tip.setTextColor(StudioUi.MUTED);tip.setGravity(Gravity.CENTER);tip.setPadding(0,dp(8),0,0);
        tip.setText("Arrastra el recuadro a la persona y jala sus esquinas para acercar o alejar. Revisa que no se corten manos ni hombros.");
        box.addView(tip);
        if(frames.size()>1||refill!=null){
            TextView other=new TextView(this);other.setGravity(Gravity.CENTER);other.setTextSize(16);other.setTextColor(StudioUi.ACCENT);
            other.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));other.setPadding(0,dp(14),0,dp(4));
            other.setText("Otra imagen  ›");
            other.setOnClickListener(v->{if(refill!=null)refill.run();at[0]=(at[0]+1)%frames.size();other.setText("Otra imagen  ›   ("+(at[0]+1)+" de "+frames.size()+")");pick.requestLayout();pick.invalidate();StudioUi.haptic(v,false);});
            box.addView(other);
        }
        Sheet sheet=new Sheet(this).setTitle(title).setMessage(message).setView(box)
            .setNegativeButton(skip==null?"Cancelar":"Que la app la busque",skip==null?null:(d,w)->skip.run())
            .setPositiveButton("Listo",(d,w)->{
                // The pipeline puts the face a third from the top: the face height that gives exactly this box.
                lastPickedZoom=zoom[0];lastPickedY=zoom[0]>1.01f?cy[0]-FaceCrop.HEADROOM/zoom[0]:FaceCrop.faceYNear(frames.get(at[0]),sel[0]);
                done.accept(sel[0]);});
        // Closing it (back, tapping outside, dragging the bar down) also works: then the app looks for the face itself.
        if(skip!=null)sheet.setOnCancelListener(x->skip.run());
        sheet.setOnDismissListener(x->pickerOpen=false);
        pickerOpen=true;
        sheet.show();
    }
    private static String zoomText(float z){return z<1.02f?"Toda la altura":"Acercamiento "+String.format(java.util.Locale.US,"%.1f",z).replace(".0","")+"×";}
    private float lastPickedZoom=-1;

    /** While clips are being made: asked once, as soon as a picture of the class is ready. */
    private final java.util.Set<String> personAsked=new java.util.HashSet<>();
    /** How high the face is where you tapped (found in that picture), -1 if none there. */
    private float lastPickedY=-1;
    private Runnable morePictures;
    private void askPerson(ProcessingJob j){
        if(working||j==null||personAsked.contains(j.id)||PersonPicker.answered(this,j.id))return;
        java.util.List<java.io.File> files=PersonPicker.frames(this,j.id);
        if(files.isEmpty())return;
        java.util.List<android.graphics.Bitmap> frames=new java.util.ArrayList<>();
        java.util.Set<String> shown=new java.util.HashSet<>();
        for(java.io.File f:files){android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeFile(f.getPath());if(b!=null){frames.add(b);shown.add(f.getName());}}
        if(frames.isEmpty())return;
        personAsked.add(j.id);
        final String id=j.id;
        // More pictures keep arriving while the question is open: «Otra imagen» picks them up.
        morePictures=()->{for(java.io.File f:PersonPicker.frames(this,id))if(shown.add(f.getName())){android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeFile(f.getPath());if(b!=null)frames.add(b);}};
        showPersonPicker(frames,.5f,"Selecciona a la persona que habla",
            "Si no sale (una intro, un título), toca «Otra imagen». Tócala en la imagen: todos los clips de esta clase se centran en ella. La clase se sigue procesando.",
            x->{PersonPicker.choose(this,id,x,lastPickedY,lastPickedZoom);note("Listo: los clips se centran en ella.");},
            ()->PersonPicker.choose(this,id,-2f,-1f));
    }

    /** The preview framed like the export: the box you chose, or the automatic one. */
    private void applyFocus(){if(player==null||look==null)return;if(look.zoom>0)player.setFocus(look.frameX,look.frameY,look.zoom);else player.setFocus(look.frameX,look.frameY);}

    /** The followed face over the clip, so the preview moves like the MP4 ("Seguir a la persona"). */
    private FaceCrop previewTrack;private String trackKey="";private boolean tracking;
    private final java.util.LinkedHashMap<String,FaceCrop> trackCache=new java.util.LinkedHashMap<>();
    private String waitClip;
    private final Runnable trackWaiter=()->{
        if(waitClip==null||!waitClip.equals(openProjectName)){waitClip=null;return;}
        if(Tracks.busy(waitClip)){if(tapHintView instanceof TextView)((TextView)tapHintView).setText("Siguiendo a la persona · "+Math.max(0,Tracks.progress(waitClip))+"%");}
        else{waitClip=null;ensureTrack();}};
    private void ensureTrack(){
        if(faceTracking==null||!faceTracking.isChecked()||source==null||!ready){previewTrack=null;trackKey="";if(player!=null&&look!=null)applyFocus();return;}
        final Uri uri=source;final double a=seconds(start),b=seconds(end);final float person=look.frameX;
        String key=uri+"|"+Math.round(a*10)+"|"+Math.round(b*10)+"|"+Math.round(person*100);
        if(key.equals(trackKey)||tracking)return;
        // Already followed in this session (same clip, trim and person): no need to look again.
        FaceCrop known=trackCache.get(key);
        if(known==null)known=Tracks.stored(this,openProjectName,Tracks.key(uri.toString(),a,b,person));
        if(known!=null){previewTrack=known;trackKey=key;trackCache.put(key,known);return;}
        // The background follow is on this clip right now: wait for it instead of looking twice.
        if(openProjectName!=null&&Tracks.busy(openProjectName)){
            waitClip=openProjectName;
            if(tapHintView instanceof TextView)((TextView)tapHintView).setText("Siguiendo a la persona · "+Math.max(0,Tracks.progress(waitClip))+"%");
            Tracks.listen(trackWaiter);
            return;
        }
        tracking=true;
        if(tapHintView instanceof TextView)((TextView)tapHintView).setText("Siguiendo a la persona…");
        final int gen=trackGeneration;
        worker.execute(()->{
            FaceCrop t=null;
            // Another clip opened meanwhile: stop looking at this one (it held up the next clip for a minute).
            try{t=FaceCrop.scan(this,uri,a,b,person,x->{if(gen!=trackGeneration)throw new java.util.concurrent.CancellationException();
                    // The percentage, so you can see it is working.
                    java.util.regex.Matcher pm=java.util.regex.Pattern.compile("(\\d+)%").matcher(x);
                    if(pm.find()){String pct=pm.group(1);runOnUiThread(()->{if(gen==trackGeneration&&tapHintView instanceof TextView)((TextView)tapHintView).setText("Siguiendo a la persona · "+pct+"%");});}},
                // What is known so far: the preview already follows the first part of the clip.
                part->runOnUiThread(()->{if(gen==trackGeneration&&uri.equals(source)&&part.foundFace())previewTrack=part;}));}catch(Exception ignored){}
            final FaceCrop track=t;
            runOnUiThread(()->{if(gen!=trackGeneration)return;tracking=false;
                if(tapHintView instanceof TextView)((TextView)tapHintView).setText(track==null||!track.foundFace()
                    ?"No se encontró a la persona"+(BodyTrack.lastError.isEmpty()?"":" ("+BodyTrack.lastError+")")
                    :"cara".equals(track.how)?"Siguiendo su cara"+(BodyTrack.lastError.isEmpty()?"":" (cuerpo: "+BodyTrack.lastError+")")
                    :"Siguiendo a la persona ✓");
                handler.postDelayed(()->{if(!tracking&&tapHintView instanceof TextView)((TextView)tapHintView).setText("Toca el video para reproducir o pausar");},6000);
                if(uri.equals(source)&&!player.isPlaying())player.reload();
                if(isDestroyed()||!uri.equals(source))return;
                previewTrack=track!=null&&track.foundFace()?track:null;trackKey=key;
                if(previewTrack!=null){trackCache.put(key,previewTrack);Tracks.store(this,openProjectName,Tracks.key(uri.toString(),a,b,person),previewTrack);if(trackCache.size()>8)trackCache.remove(trackCache.keySet().iterator().next());}
                // The trim or the person may have changed while it looked: look again.
                handler.post(this::ensureTrack);});
        });
    }

    /** Clips made before framing existed: find the speaker once, then the preview and the export center on them. */
    private void ensureFrame(){
        // -1: never looked. -2: an older search found nobody (it looked at small pictures): try once more. -3: nobody.
        // Also clips that know where the person is left-right but not how high (from before the closer framing).
        boolean needY=look.frameX>=0&&look.frameY<0;
        if(((look.frameX!=-1f&&look.frameX!=-2f)&&!needY)||source==null)return;
        final Uri uri=source;final double a=seconds(start),b=seconds(end);
        worker.execute(()->{
            float[] face=FaceCrop.findFace(this,uri,a,b);
            runOnUiThread(()->{if(isDestroyed()||!uri.equals(source))return;
                if(!needY)look.frameX=face[0]<0?-3f:face[0];
                look.frameY=face[0]<0?-2f:face[1];
                applyFocus();paintPersonRow();autosave();});
        });
    }

    // ---------- Gemini (optional) ----------
    private void paintGemini(){
        if(geminiRow==null)return;
        LinearLayout texts=(LinearLayout)geminiRow.getChildAt(0);
        if(texts.getChildCount()>1)((TextView)texts.getChildAt(1)).setText(GeminiWriter.key(this).isEmpty()
            ?"Opcional · calidad tipo NotebookLM con internet":"Activada · con internet el Word lo escribe Gemini");
    }
    private void editGemini(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText key=dictionaryField(form,"Tu clave de Gemini","Pega aquí la clave");
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setTypeface(Typeface.DEFAULT);
        key.setText(GeminiWriter.key(this));
        TextView how=new TextView(this);how.setTextSize(13);how.setTextColor(StudioUi.MUTED);how.setPadding(dp(4),dp(14),0,0);how.setLineSpacing(0,1.2f);
        how.setText("Cómo obtenerla (gratis, 2 min): entra a aistudio.google.com con tu cuenta de Google → «Get API key» → «Create API key» → cópiala y pégala aquí.\n\n"
            +"Sin internet, o si se acaba el uso gratuito, la app usa sola la IA del teléfono. La clave se guarda solo en este aparato. "
            +"El texto de la clase pasa por Google para redactarlo.");
        form.addView(how);
        TextView state=new TextView(this);state.setTextSize(14);state.setPadding(dp(4),dp(14),0,0);state.setVisibility(android.view.View.GONE);
        form.addView(state,1+form.indexOfChild(key));
        Sheet sheet=new Sheet(this);sheet.setTitle("Redacción con Gemini");
        sheet.setMessage("El Word sale como en NotebookLM: completo, ordenado y con estructura de libro.").setView(form)
            .setNegativeButton(GeminiWriter.key(this).isEmpty()?"Cancelar":"Quitar clave",(d,w)->{if(!GeminiWriter.key(this).isEmpty()){GeminiWriter.setKey(this,"");paintGemini();note("Gemini desactivado.");}})
            .setPositiveManual("Guardar",()->{
                String k=key.getText().toString().trim().replaceAll("\\s+","");
                state.setVisibility(android.view.View.VISIBLE);
                if(k.length()<20){state.setTextColor(Sheet.DANGER);state.setText("Esa clave está incompleta. Cópiala completa desde AI Studio.");return;}
                if(testingKey)return;testingKey=true;
                state.setTextColor(StudioUi.MUTED);state.setText("Probando la clave con Google…");
                new Thread(()->{
                    String error=null;
                    try{GeminiWriter.check(k);}catch(Exception e){error=e.getMessage()==null?"No hubo respuesta de Google.":e.getMessage();}
                    final String err=error;
                    runOnUiThread(()->{
                        testingKey=false;
                        if(err!=null&&!err.contains("gratuito")){state.setTextColor(Sheet.DANGER);state.setText(err+(err.contains("respuesta")||err.contains("timeout")?" Revisa tu internet.":""));return;}
                        GeminiWriter.setKey(this,k);paintGemini();
                        state.setTextColor(StudioUi.ACCENT);state.setText(err==null?"¡Listo! Gemini quedó activado.":"Clave guardada. "+err);
                        state.postDelayed(sheet::dismiss,1400);
                    });
                },"gemini-check").start();
            });
        sheet.show();
    }

    // ---------- sync ----------
    private Sheet syncSheet;private TextView syncState;
    private void syncTapped(){
        if(working)return;
        paintSync("Conectando con Google…");
        syncState=new TextView(this);syncState.setTextSize(15);syncState.setTextColor(StudioUi.MUTED);syncState.setLineSpacing(0,1.2f);
        syncState.setText("Conectando con tu cuenta de Google…\nSi aparece una ventana de Google, elige tu cuenta y toca «Permitir».");
        syncSheet=new Sheet(this);syncSheet.setTitle("Google Drive");
        syncSheet.setView(syncState).setPositiveButton("Cerrar",null);
        syncSheet.setOnDismissListener(d->{syncSheet=null;syncState=null;});
        syncSheet.show();
        rememberFolders();
        DriveSync.connect(this,true,this::syncDone);
    }
    private java.util.Set<String> foldersBefore;
    private void rememberFolders(){foldersBefore=new java.util.HashSet<>();for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts))foldersBefore.add(f.id);}
    private void syncDone(boolean ok,String message){
        if(isDestroyed())return;
        if(!ok&&syncState==null&&DriveSync.enabled(this))Snack.show(this,"No se pudo sincronizar.","Reintentar",()->DriveSync.connect(this,true,this::syncDone));
        if(syncState!=null){syncState.setTextColor(ok?StudioUi.ACCENT:Sheet.DANGER);
            syncState.setText(ok?"¡Conectado! "+message+"\nDesde ahora se sincroniza solo al abrir y cerrar la app. Los videos de los clips suben y bajan con Wi-Fi.":message);}
        paintSync(ok?null:message);
        if(!ok&&!DriveSync.enabled(this)&&driveSwitch!=null){paintingSync=true;driveSwitch.setChecked(false);paintingSync=false;}
        if(ok&&!message.startsWith("Todo")&&syncState==null){
            ProjectFolders.Folder arrived=null;
            for(ProjectFolders.Folder f:ProjectFolders.all(this,drafts))if(foldersBefore!=null&&!foldersBefore.contains(f.id)){arrived=f;break;}
            final ProjectFolders.Folder open=arrived;
            if(open!=null)Snack.show(this,"Proyecto sincronizado: "+open.name,"Abrir",()->showFolder(open));
            else Snack.show(this,"Proyectos sincronizados.",null,null);
        }
        if(ok&&!message.startsWith("Todo")){
            if(activePage==homePage)refreshRecent();
            else if(activePage==foldersPage)showFolders();
            else if(activePage==folderPage&&currentFolder!=null)showFolder(currentFolder);
        }
        if(activePage==settingsPage)note(message);
    }
    private void paintSync(String override){
        if(syncRow==null)return;
        boolean on=DriveSync.enabled(this);
        long last=DriveSync.prefs(this).getLong("last",0);
        String cloud=CloudMedia.status();
        String detail=override!=null?override:on&&CloudMedia.busy()&&!cloud.isEmpty()?cloud:!on?"Apagado · enciéndelo para usar tus proyectos en otro aparato"
            :last==0?"Encendido · se sincroniza al abrir y cerrar la app":"Encendido · última vez "+ago(last);
        LinearLayout texts=(LinearLayout)syncRow.getChildAt(0);
        if(texts.getChildCount()>1)((TextView)texts.getChildAt(1)).setText(detail);
        if(driveSwitch!=null&&override==null&&driveSwitch.isChecked()!=on){paintingSync=true;driveSwitch.setChecked(on);paintingSync=false;}
    }
    private static String ago(long when){
        long m=(System.currentTimeMillis()-when)/60000;
        return m<1?"al día":m<60?"hace "+m+" min":m<1440?"hace "+(m/60)+" h":"hace "+(m/1440)+" d";
    }
    private void quietSync(boolean force){
        long now=System.currentTimeMillis();
        if(!force&&now-lastQuietSync<120000)return;
        lastQuietSync=now;
        rememberFolders();
        DriveSync.quiet(this,this::syncDone);
    }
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

    private boolean valid() {
        double a = seconds(start);
        double b = seconds(end);
        if (source == null || !ready || !Double.isFinite(a) || !Double.isFinite(b)
                || a < 0 || b <= a || b * 1000 > player.getDuration() + 100) {
            note("Selecciona un video y un intervalo válido.");
            return false;
        }
        return true;
    }

    private void findYouTube() {
        final String url;
        try {
            url = YouTubeEngine.checkUrl(youtube.getText().toString());
        } catch (Exception e) {
            note(e.getMessage());
            return;
        }
        final boolean useAi = semanticSearch.isChecked();
        final String focus = semanticFocus.getText().toString();
        getPreferences(MODE_PRIVATE).edit().putBoolean("semantic", useAi)
                .putString("semanticFocus", focus).apply();
        task(() -> {
            try {
                YouTubeEngine.Search result = YouTubeEngine.search(this, url, useAi, focus, this::note);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    activeUrl = url;
                    searchResult = result;
                    progressPanel.show(result.semantic ? "Búsqueda semántica terminada." : "Búsqueda por reglas/capítulos terminada.");
                    showSuggestions();
                });
            } catch (Exception e) {
                note("YouTube: " + e.getMessage() + ". Puedes importar un video local.");
            }
        });
    }

    private String time(double x) {
        long s = (long)x;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void showSuggestions() {
        if (searchResult == null) {
            note("Primero busca un video de YouTube.");
            return;
        }
        List<YouTubeEngine.Suggestion> list = searchResult.suggestions;
        String[] items = new String[list.size() + (list.isEmpty() ? 1 : 2)];
        for (int i = 0; i < list.size(); i++) {
            YouTubeEngine.Suggestion x = list.get(i);
            items[i] = time(x.a) + " – " + time(x.b) + "\n"
                    + x.text.substring(0, Math.min(110, x.text.length()));
        }
        items[list.size()] = "Elegir intervalo manual";
        if (!list.isEmpty()) items[list.size() + 1] = "Preparar todos los clips y transcribir";
        new Sheet(this)
                .setTitle(list.isEmpty() ? "No hay subtítulos/capítulos utilizables" : searchResult.semantic ? "Fragmentos sugeridos por IA local" : "Fragmentos sugeridos por reglas de texto")
                .setItems(items, (d, i) -> {
                    if (working) return;
                    if (i == list.size()) manualYouTube();
                    else if (i == list.size() + 1) prepareAll();
                    else downloadClip(list.get(i).a, list.get(i).b);
                }).show();
    }

    private void manualYouTube() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        label(layout, "Inicio en segundos (video completo)");
        EditText a = number(layout, "0", false);
        label(layout, "Fin en segundos");
        EditText b = number(layout, String.valueOf(Math.min(60, searchResult.duration)), false);
        new Sheet(this).setTitle("Duración: " + time(searchResult.duration))
                .setView(layout).setNegativeButton("Cancelar", null)
                .setPositiveButton("Descargar", (d, w) -> {
                    double aa = seconds(a);
                    double bb = seconds(b);
                    if (aa >= 0 && bb > aa && bb <= searchResult.duration) downloadClip(aa, bb);
                    else note("Intervalo inválido.");
                }).show();
    }

    private void downloadClip(double a, double b) {
        final String url = activeUrl;
        task(() -> {
            try {
                File file = YouTubeEngine.download(this, url, a, b, this::note);
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        autosave();
                        loadSource(Uri.fromFile(file), null);
                    }
                });
            } catch (Exception e) {
                note("Descarga: " + e.getMessage());
            }
        });
    }

    private void prepareAll() {
        if (searchResult == null || searchResult.suggestions.isEmpty() || working) return;
        final String url = activeUrl;
        final List<YouTubeEngine.Suggestion> clips = new ArrayList<>(searchResult.suggestions);
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[model.getSelectedItemPosition()];
        final String rules = getPreferences(MODE_PRIVATE).getString("dictionary", "");
        final Bundle template = snapshot();
        template.putBoolean("interrupted", false);
        task(() -> {
            int completed = 0;
            Bundle first = null;
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < clips.size(); i++) {
                final String prefix = "Clip " + (i + 1) + "/" + clips.size() + " · ";
                YouTubeEngine.Suggestion s = clips.get(i);
                try {
                    File file = YouTubeEngine.download(this, url, s.a, s.b, text -> note(prefix + text));
                    Uri uri = Uri.fromFile(file);
                    double duration;
                    try (android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever()) {
                        retriever.setDataSource(this, uri);
                        duration = Long.parseLong(retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
                    }
                    double endTime = Math.min(duration, s.b - s.a);
                    if (!Double.isFinite(endTime) || endTime <= 0) throw new IllegalStateException("Duración inválida.");
                    String raw = WhisperEngine.transcribe(this, uri, 0, endTime, selected,
                            text -> note(prefix + text));
                    String corrected = CaptionDictionary.apply(raw, rules, endTime);
                    Bundle state = new Bundle(template);
                    state.putString("source", uri.toString());
                    state.putString("start", "0");
                    state.putString("end", Double.toString(endTime));
                    state.putString("caption", corrected);
                    state.putInt("position", 0);
                    drafts.save("clip_" + System.currentTimeMillis(), state);
                    if (first == null) first = state;
                    completed++;
                } catch (Exception | LinkageError e) {
                    errors.add("Clip " + (i + 1) + ": " + e.getMessage());
                }
            }
            final Bundle initial = first;
            final String summary = completed + "/" + clips.size() + " clips preparados y guardados."
                    + (errors.isEmpty() ? "" : "\n" + String.join("\n", errors));
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (initial != null) {
                    restore(initial);
                    draftsSaveQuietly(initial);
                }
                note(summary);
                new Sheet(this).setTitle("Preparación de clips").setMessage(summary)
                        .setPositiveButton("Aceptar", null).show();
            });
        });
    }

    private void draftsSaveQuietly(Bundle state) {
        try { drafts.save("autosave", state); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e);
            long now=System.currentTimeMillis();if(now-lastSaveWarn>60000){lastSaveWarn=now;Snack.show(this,"No se pudo guardar el último cambio.","Reintentar",this::autosave);} }
    }

    private void transcribe() {
        if (working || !valid()) return;
        final Uri uri = source;
        final double a = seconds(start);
        final double b = seconds(end);
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[model.getSelectedItemPosition()];
        final String rules = getPreferences(MODE_PRIVATE).getString("dictionary", "");
        getPreferences(MODE_PRIVATE).edit().putInt("model", model.getSelectedItemPosition()).apply();
        player.pause();
        task(() -> {
            try {
                String raw = WhisperEngine.transcribe(this, uri, a, b, selected, this::note);
                String text = Captions.serialize(Captions.readable(Captions.parse(CaptionDictionary.apply(raw, rules, b - a),b-a)));
                if(text.isEmpty())throw new IllegalStateException("No se detectaron palabras.");
                runOnUiThread(() -> {
                    if (isDestroyed()||taskCancelled) return;
                    caption.setText(text);
                    refreshCaptions();
                    autosave();
                    progressPanel.show(text.isEmpty() ? "No se detectaron palabras" : "Transcripción lista. Corrige el texto si es necesario.");
                });
            } catch (Throwable e) {
                note("Whisper: " + e.getMessage());
            }
        });
    }

    private int chosenColor() {
        return captionColor;
    }

    private List<Captions.Cue> cues() {
        return Captions.parse(caption.getText().toString(), seconds(end) - seconds(start));
    }

    private void preview() {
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

    private void refreshCaptions() {
        if (editor == null) return;
        try { previewCues = cues(); }
        catch (Exception e) { previewCues = Collections.emptyList(); }
        editor.refresh();
        if (captionTimeline != null) captionTimeline.refresh();
    }

    private void updateOverlay(int position) {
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

    private void saveProject() {
        if (!ready || source == null) { note("Primero abre un video."); return; }
        try {
            cues();
            String name = openProjectName != null ? openProjectName : "clip_" + System.currentTimeMillis();
            drafts.save(name, snapshot());
            openProjectName=name;
            note("Proyecto guardado.");
        } catch (Exception e) { note("No se pudo guardar: " + e.getMessage()); }
    }

    private void openProjects() {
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

    private long lastSaveWarn;
    private void autosave() {
        if (restoring || drafts == null || caption == null || (source != null && !ready)) return;
        // A clip whose video is not on this device yet is never saved over (it would lose its video).
        if (source == null && openProjectName != null && recovering) return;
        try { Bundle saved=snapshot();drafts.save("autosave",saved);if(openProjectName!=null)drafts.save(openProjectName,saved);recordHistory(saved); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e); }
    }

    /** The "Crear" form survives leaving the app, not only rotation. */
    private void saveWizard() {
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
    private void restoreWizard() {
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
    private void editWritingStyle() {
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,0,18));
        Switch own=new Switch(this);own.setChecked(WritingStyle.usesOwn(this));
        StudioUi.toggle(card,"Redactar con mi propio estilo","Apagado: se usa el estilo de la app, claro, ordenado y fiel a la clase.",own);
        if(card.getChildCount()>0&&!(card.getChildAt(0)instanceof LinearLayout))card.getChildAt(0).setVisibility(android.view.View.GONE);
        form.addView(card,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout mine=new LinearLayout(this);mine.setOrientation(LinearLayout.VERTICAL);
        TextView l=new TextView(this);l.setText("Mi estilo");l.setTextSize(13);l.setTextColor(StudioUi.MUTED);l.setPadding(dp(4),dp(18),0,dp(8));mine.addView(l);
        EditText text=StudioUi.edit(this);text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(6);text.setGravity(Gravity.TOP);text.setText(WritingStyle.own(this));
        text.setHint("Cómo quieres que escriba: tono, si habla de «nosotros» o «yo», cómo citar, largo de los párrafos…");
        StudioUi.field(text);mine.addView(text);
        TextView help=new TextView(this);help.setTextSize(13);help.setTextColor(StudioUi.MUTED);help.setPadding(dp(4),dp(10),0,0);help.setLineSpacing(0,1.2f);
        help.setText("¿No sabes cómo describirlo? Escribe unas ideas sueltas y toca «Mejorar con IA»: Gemini las convierte en instrucciones claras.");
        mine.addView(help);
        TextView improve=new TextView(this);improve.setText("✦  Mejorar con IA");improve.setTextSize(15);improve.setGravity(Gravity.CENTER);
        improve.setTextColor(StudioUi.ACCENT);improve.setBackground(StudioUi.shape(this,0x00000000,StudioUi.ACCENT,24));
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,dp(48));ip.topMargin=dp(12);mine.addView(improve,ip);StudioUi.pressable(improve);
        improve.setOnClickListener(v->{
            String notes=text.getText().toString().trim();
            if(notes.length()<5){help.setTextColor(Sheet.DANGER);help.setText("Escribe primero algunas ideas de cómo quieres que escriba.");return;}
            String key=GeminiWriter.key(this);
            if(key.isEmpty()){help.setTextColor(Sheet.DANGER);help.setText("Para esto necesitas tu clave de Gemini (Ajustes → Redacción con Gemini).");return;}
            help.setTextColor(StudioUi.MUTED);help.setText("Mejorando con Gemini…");improve.setEnabled(false);
            new Thread(()->{String out=null,err=null;try{out=GeminiWriter.improveStyle(key,notes);}catch(Exception e){err=e.getMessage();}
                final String o=out,er=err;runOnUiThread(()->{improve.setEnabled(true);
                    if(o!=null){text.setText(o);help.setTextColor(StudioUi.ACCENT);help.setText("Listo. Revísalo y ajústalo si quieres.");}
                    else{help.setTextColor(Sheet.DANGER);help.setText(er==null?"No se pudo mejorar.":er);}});},"style").start();
        });
        form.addView(mine);
        Runnable paint=()->{boolean on=own.isChecked();mine.setAlpha(on?1f:0.35f);text.setEnabled(on);improve.setEnabled(on);
            mine.setVisibility(on?android.view.View.VISIBLE:android.view.View.GONE);};
        own.setOnCheckedChangeListener((b,c)->{paint.run();if(c)text.requestFocus();});
        paint.run();
        Sheet sheet=new Sheet(this);sheet.setTitle("Estilo de redacción");
        sheet.setView(form).setNegativeButton("Cancelar",null).setPositiveManual("Guardar",()->{
            String t=text.getText().toString().trim();
            if(own.isChecked()&&t.isEmpty()){help.setTextColor(Sheet.DANGER);help.setText("Escribe tu estilo o apaga el switch para usar el de la app.");return;}
            WritingStyle.setOwn(this,own.isChecked(),t);paintStyleRow();sheet.dismiss();
            note(own.isChecked()?"Tu estilo quedó guardado.":"Se usará el estilo de la app.");
        });
        sheet.show();
    }
    private LinearLayout styleRow;
    private void paintStyleRow(){
        if(styleRow==null)return;LinearLayout t=(LinearLayout)styleRow.getChildAt(0);
        if(t.getChildCount()>1)((TextView)t.getChildAt(1)).setText(WritingStyle.usesOwn(this)?"Tu propio estilo":"Estilo de la app · toca para usar el tuyo");
    }

    /** Two clear boxes (how it is heard / how it is written) and the saved list below. */
    private void editDictionary() {
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        List<String[]> rules=new ArrayList<>();
        for(String line:prefs.getString("dictionary","").split("\\r?\\n")){int i=line.indexOf('=');
            if(i>0&&!line.substring(i+1).trim().isEmpty())rules.add(new String[]{line.substring(0,i).trim(),line.substring(i+1).trim()});}
        final String before=prefs.getString("dictionary","");
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        EditText heard=dictionaryField(form,"Se escucha así","");
        EditText written=dictionaryField(form,"Se escribe así","");
        TextView add=new TextView(this);add.setText("Agregar corrección");add.setTextSize(16);add.setGravity(Gravity.CENTER);
        add.setTextColor(StudioUi.ON_ACCENT);add.setBackground(StudioUi.shape(this,StudioUi.ACCENT,0,26));
        add.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));StudioUi.pressable(add);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,dp(52));ap.topMargin=dp(14);form.addView(add,ap);
        TextView count=new TextView(this);count.setTextSize(13);count.setTextColor(StudioUi.ACCENT);count.setPadding(0,dp(24),0,dp(8));form.addView(count);
        String[] query={""};
        Runnable[] refresh=new Runnable[1];
        EditText find=StudioUi.search(this,"Buscar en tu diccionario",q->{query[0]=q;if(refresh[0]!=null)refresh[0].run();});
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.bottomMargin=dp(10);form.addView(find,fp);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);form.addView(list);
        TextView foot=new TextView(this);foot.setTextSize(13);foot.setTextColor(StudioUi.MUTED);foot.setPadding(0,dp(14),0,0);
        foot.setText("Tus correcciones se aplican también a los clips que ya tienes.");form.addView(foot);
        Runnable persist=()->{List<String> lines=new ArrayList<>();for(String[] r:rules)lines.add(r[0]+" = "+r[1]);prefs.edit().putString("dictionary",String.join("\n",lines)).apply();};
        refresh[0]=()->{
            list.removeAllViews();
            count.setText(rules.isEmpty()?"Todavía no agregas correcciones":"Tus correcciones · "+rules.size());
            find.setVisibility(rules.size()>3?android.view.View.VISIBLE:android.view.View.GONE);
            String q=StudioUi.fold(query[0]).trim();int shown=0;
            for(int i=rules.size()-1;i>=0;i--){
                String[] r=rules.get(i);
                if(!q.isEmpty()&&!StudioUi.fold(r[0]).contains(q)&&!StudioUi.fold(r[1]).contains(q))continue;
                shown++;
                LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(StudioUi.shape(this,StudioUi.SURFACE_HI,0,16));row.setPadding(dp(16),dp(10),dp(6),dp(10));
                LinearLayout texts=new LinearLayout(this);texts.setOrientation(LinearLayout.VERTICAL);
                TextView from=new TextView(this);from.setText(r[0]);from.setTextSize(13);from.setTextColor(StudioUi.MUTED);
                from.setPaintFlags(from.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);texts.addView(from);
                TextView to=new TextView(this);to.setText(r[1]);to.setTextSize(17);to.setTextColor(StudioUi.TEXT);
                to.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));texts.addView(to);
                row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
                TextView remove=new TextView(this);remove.setText("✕");remove.setTextSize(16);remove.setTextColor(StudioUi.MUTED);
                remove.setGravity(Gravity.CENTER);remove.setContentDescription("Quitar "+r[1]);StudioUi.pressable(remove);
                remove.setOnClickListener(v->{rules.remove(r);persist.run();refresh[0].run();});
                row.addView(remove,new LinearLayout.LayoutParams(dp(48),dp(48)));
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);list.addView(row,rp);
            }
            if(shown==0&&!q.isEmpty()){TextView none=new TextView(this);none.setText("No hay ninguna corrección con «"+query[0].trim()+"».");
                none.setTextColor(StudioUi.MUTED);none.setTextSize(14);none.setPadding(dp(4),dp(6),0,0);list.addView(none);}
        };
        add.setOnClickListener(v->{
            String f=heard.getText().toString().trim().replace("=",""),t=written.getText().toString().trim().replace("=","");
            if(f.isEmpty()){heard.setError("Escribe cómo se escucha");return;}
            if(t.isEmpty()){written.setError("Escribe cómo se escribe");return;}
            rules.removeIf(r->r[0].equalsIgnoreCase(f));rules.add(new String[]{f,t});persist.run();
            heard.setText("");written.setText("");heard.requestFocus();refresh[0].run();StudioUi.success(list);
        });
        refresh[0].run();
        Sheet sheet=new Sheet(this);
        sheet.setTitle("Diccionario");
        sheet.setMessage("Si los subtítulos escriben mal una palabra, enséñale cómo va.")
            .setView(form).setPositiveButton("Listo",null);
        sheet.setOnDismissListener(d->{if(!prefs.getString("dictionary","").equals(before))applyDictionaryToClips();});
        sheet.show();
    }

    private EditText dictionaryField(LinearLayout form,String label,String hint){
        TextView l=new TextView(this);l.setText(label);l.setTextSize(13);l.setTextColor(StudioUi.MUTED);
        l.setPadding(dp(4),form.getChildCount()==0?0:dp(12),0,dp(6));form.addView(l);
        EditText e=StudioUi.edit(this);e.setSingleLine(true);e.setHint(hint);StudioUi.field(e);e.setTextSize(17);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(e,new LinearLayout.LayoutParams(-1,dp(54)));
        return e;
    }

    /** Fixes words in the clips that already exist, not only in future transcriptions. */
    private void applyDictionaryToClips(){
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

    private boolean proxyAccepted;
    private void render(boolean sample) {
        if (working || !valid()) return;
        // The original video is on the other device: only the light cloud copy (720p) is here. Said before exporting,
        // so a lower-quality MP4 is never a surprise.
        if (!sample && fragmentUri != null && fragmentUri.equals(source) && !proxyAccepted) {
            Popup.show(this, false, "El video original no está en este aparato",
                    "Aquí solo está la copia ligera de la nube (720p). El MP4 saldrá con menos calidad. Para la calidad completa, exporta desde el aparato que tiene el video original.",
                    "Exportar así", () -> { proxyAccepted = true; try { render(false); } finally { proxyAccepted = false; } }, "Cancelar", null);
            return;
        }
        final List<Captions.Cue> parsed;
        try {
            parsed = cues();
        } catch (Exception e) {
            note("Subtítulos: " + e.getMessage());
            return;
        }
        if (parsed.isEmpty()) {
            new Sheet(this).setTitle("Faltan subtítulos").setMessage("Genera los subtítulos antes de previsualizar o exportar.").setPositiveButton("Generar", (d,w)->transcribe()).setNegativeButton("Cancelar",null).show();return;
        }
        if (!begin()) return;
        player.pause();
        progressPanel.busy(true);
        progressPanel.show("Preparando exportación…");
        final Uri uri = source;
        final double a = seconds(start);
        final double b = sample ? Math.min(seconds(end), a + 12) : seconds(end);
        final int tint = chosenColor();
        final int mode = style.getSelectedItemPosition();
        final int fontIndex = font.getSelectedItemPosition();
        final boolean follow = faceTracking.isChecked();
        if (!follow) {
            startExport(uri, a, b, parsed, tint, mode, fontIndex, null, sample);
            return;
        }
        // The preview already followed the person through this clip: the same path, no second look (it took a while).
        FaceCrop known = trackCache.get(uri+"|"+Math.round(a*10)+"|"+Math.round(seconds(end)*10)+"|"+Math.round(look.frameX*100));
        if (known == null) known = Tracks.stored(this, openProjectName, Tracks.key(uri.toString(), a, seconds(end), look.frameX));
        final FaceCrop ready = known;
        final float wantZoom = look.zoom;
        (ready != null ? frameWorker : worker).execute(() -> {
            FaceCrop crop = null;
            try {
                crop = ready != null ? ready.copyWithZoom(wantZoom) : FaceCrop.scan(this, uri, a, b, look.frameX, this::note).zoom(look.zoom);
            } catch (Exception e) {
                android.util.Log.w("ClipStudio", "Face tracking; centered fallback", e);
            }
            final FaceCrop result = crop;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (result == null || !result.foundFace()) {
                    android.widget.Toast.makeText(this, "No se detectó rostro; recorte centrado.",
                            android.widget.Toast.LENGTH_LONG).show();
                }
                startExport(uri, a, b, parsed, tint, mode, fontIndex, result, sample);
            });
        });
    }

    private void startExport(Uri uri, double a, double b, List<Captions.Cue> parsed,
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

    private Bundle snapshot() {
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

    private void restore(Bundle original) {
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
