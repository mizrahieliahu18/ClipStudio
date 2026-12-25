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
    LinearLayout homePage, createPage, resultsPage, editPage, settingsPage, foldersPage, folderPage, trashPage;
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
    TextView geminiHint;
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
    LinearLayout geminiRow,creditRow;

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
    LinearLayout activePage;
    String openProjectName;
    String activeTitle = "", activeReason = "", activeGroup = "";
    List<String> generatedNames = new ArrayList<>();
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
        Diag.install(this);
        new Thread(() -> { try { SoundAlike.load(getAssets().open("es_words.txt"));SoundAlike.loadNames(BookTranslation.asset(this,"nombres_clases.txt")+"\n"+BookTranslation.asset(this,"terminos_vistos.txt")); } catch (Exception ignored) { } }).start();
        // No Samsung Pass / autofill popups on our text boxes: they are not logins.
        setTheme(R.style.ClipStudioTheme);
        super.onCreate(state);
        StudioUi.applyTheme(this);
        ClassLanguage.current(this);
        if(Onboarding.needed(this))getWindow().getDecorView().post(()->Onboarding.show(this));
        else getWindow().getDecorView().post(()->handleShared(getIntent()));
        getWindow().getDecorView().setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        // The AIs that lived in the phone are gone: their files are erased once, and he is told how much came free.
        new Thread(()->{long freed=ModelStorage.clean(this);if(freed>50_000_000L)runOnUiThread(()->{if(!isDestroyed())
            Popup.show(this,true,"Liberé "+ModelStorage.size(freed),"Borré las IA que vivían en el teléfono: ya no se usan. Tus clases, libros y clips están igual.","Entendido",null,null,null);});},"clean-models").start();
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

    void buildUi(){mainLayout.buildUi();}

    LinearLayout page(LinearLayout parent) {
        LinearLayout child=new LinearLayout(this);child.setOrientation(LinearLayout.VERTICAL);
        parent.addView(child,new LinearLayout.LayoutParams(-1,-2));return child;
    }
    void showPage(LinearLayout target) {
        if(activePage==createPage&&target!=createPage&&!skipDraftAsk&&!working&&createDirty()){
            askDraft(()->{skipDraftAsk=true;showPage(target);skipDraftAsk=false;});return;}
        LinearLayout[] order={homePage,createPage,foldersPage,folderPage,resultsPage,editPage,settingsPage,trashPage};
        int from=Arrays.asList(order).indexOf(activePage),to=Arrays.asList(order).indexOf(target);
        boolean changed=activePage!=target;
        if(changed&&activePage==createPage)StudioUi.cancelAutofill(this);
        activePage=target;
        if(progressPanel!=null)progressPanel.recheck();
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

    android.view.View heroCard(){return mainLayout.heroCard();}
    LinearLayout.LayoutParams quickParams(int i){return mainLayout.quickParams(i);}
    android.view.View quickAction(int icon,String label,Runnable action){return mainLayout.quickAction(icon,label,action);}
    android.view.View stat(String number,String label){return mainLayout.stat(number,label);}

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
    /** Shows the single "Word y folleto" choice from the two switches behind it. */
    Runnable paintWritten;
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

    void applyContentWidth(){mainLayout.applyContentWidth();}
    float contentWidthDp(){return mainLayout.contentWidthDp();}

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

    TextView[] editTabs,styleTopics;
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
    /** The screen showing now (to repaint the bell when a job ends in the background). */
    static java.lang.ref.WeakReference<MainActivity> shown=new java.lang.ref.WeakReference<>(null);
    static void bellChanged(){MainActivity m=shown.get();if(m!=null)m.runOnUiThread(m::paintBell);}
    final MainLayout mainLayout=new MainLayout(this);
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

    boolean begin() { return begin(false); }
    /** alongside: bringing a clip down or saving its MP4 is fine while a class is being processed in the background
     *  (only Whisper and the like need the phone to themselves). */
    boolean begin(boolean alongside) {
        if (working || isDestroyed()) return false;
        if(ProcessingService.running&&!alongside){note("Hay una conferencia procesándose. Pausa o espera a que termine.");return false;}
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
        progressPanel.recheck();
        if (message != null && message.matches("(?is).*(guardado|exportad|preparados|listo).*") && !message.toLowerCase(Locale.ROOT).startsWith("error"))
            StudioUi.success(progressPanel);
        autosave();
    }

    /** "Reanudar" tapped while the pause was still finishing: starts again once it has stopped. */
    boolean resumeWanted;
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
        if(creditRow!=null&&((LinearLayout)creditRow.getChildAt(0)).getChildCount()>1)((TextView)((LinearLayout)creditRow.getChildAt(0)).getChildAt(1)).setText(Credit.line(this));
        LinearLayout texts=(LinearLayout)geminiRow.getChildAt(0);
        if(texts.getChildCount()>1)((TextView)texts.getChildAt(1)).setText(GeminiWriter.keyLocked(this)
            ?"Está guardada, pero el teléfono no la pudo leer. Cierra la app y ábrela otra vez; si sigue así, pégala de nuevo.":GeminiWriter.key(this).isEmpty()
            ?"Falta. Sin ella no se escribe ni se traduce: toca para ponerla.":WakeUp.spentUntil(this)>0?"Puesta. Hoy ya se acabó el uso gratis: vuelve a las "+WakeUp.hour(WakeUp.spentUntil(this))+".":"Puesta y lista para usarse.");
    }
    void editCredit(){SettingsSheets.credit(this,this::paintGemini,this::note);}
    void editGemini(){SettingsSheets.gemini(this,this::paintGemini,this::note);}

    // ---------- sync ----------
    void syncTapped(){sync.syncTapped();}
    void rememberFolders(){sync.rememberFolders();}
    void syncDone(boolean ok,String message){sync.syncDone(ok,message);}
    void paintSync(String override){sync.paintSync(override);}
    String ago(long when){return sync.ago(when);}
    void quietSync(boolean force){sync.quietSync(force);}
    @Override protected void onResume(){
        super.onResume();shown=new java.lang.ref.WeakReference<>(this);paintBell();quietSync(false);paintPlanDesign();Updater.resume(this);Updater.check(this,false);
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

    static final int PICK_WORD_TO_LEARN=95;
    /** Ajustes · "Aprender de un Word tuyo": picks a .docx he polished. */
    void learnFromWord(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        try{startActivityForResult(i,PICK_WORD_TO_LEARN);}catch(Exception e){note("No se pudo abrir el selector de archivos.");}
    }
    private void learnFrom(Uri uri){
        new Thread(()->{
            try{
                SoundAlike.load(getAssets().open("es_words.txt"));SoundAlike.loadNames(BookTranslation.asset(this,"nombres_clases.txt")+"\n"+BookTranslation.asset(this,"terminos_vistos.txt"));
                LearnFromWord.loadCommon(getAssets().open("es_common.txt"));
                String text;try(java.io.InputStream in=getContentResolver().openInputStream(uri)){text=LearnFromWord.text(in);}
                java.util.List<String> terms=LearnFromWord.terms(text);
                runOnUiThread(()->{
                    if(terms.isEmpty()){note("No encontré términos nuevos en ese Word.");return;}
                    StringBuilder list=new StringBuilder();
                    for(int k=0;k<Math.min(40,terms.size());k++)list.append(k==0?"":", ").append(terms.get(k));
                    if(terms.size()>40)list.append("…");
                    new Sheet(this).setTitle("Aprendí "+terms.size()+(terms.size()==1?" término":" términos"))
                        .setMessage(list+"\n\nSe guardan en tu diccionario: cuando se oigan mal, se escribirán así.")
                        .setNegativeButton("Cancelar",null)
                        .setPositiveButton("Guardar",(d,w)->{
                            android.content.SharedPreferences p=getPreferences(MODE_PRIVATE);
                            p.edit().putString("dictionary",LearnFromWord.merge(p.getString("dictionary",""),terms)).apply();
                            note("Diccionario actualizado.");
                        }).show();
                });
            }catch(Exception e){runOnUiThread(()->note("No se pudo leer el Word: "+e.getMessage()));}
        }).start();
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request==TranslateSheet.LEARN){if(result==RESULT_OK&&data!=null&&data.getData()!=null)TranslateSheet.learnPicked(this,data.getData());return;}
        if(request==TranslateSheet.PICK){if(result==RESULT_OK&&data!=null&&data.getData()!=null)TranslateSheet.picked(this,data.getData());return;}
        if(request==TranslateSheet.SAVE){if(result==RESULT_OK&&data!=null&&data.getData()!=null)TranslateSheet.saveTo(this,data.getData());else TranslateSheet.pendingSave=null;return;}
        if(request==PICK_WORD_TO_LEARN){if(result==RESULT_OK&&data!=null&&data.getData()!=null)learnFrom(data.getData());return;}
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
    void editWritingStyle() {SettingsSheets.writingStyle(this,this::note);}
    /** Two clear boxes (how it is heard / how it is written) and the saved list below. */
    void editDictionary() {SettingsSheets.dictionary(this,getPreferences(MODE_PRIVATE),this::applyDictionaryToClips,this::learnFromWord);}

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
            searchResult = new YouTubeEngine.Search(state.getDouble("duration"), suggestions);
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
        if(activePage==trashPage){showPage(settingsPage);return;}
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
