package com.clipstudio.local;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.OutputStream;
import java.util.concurrent.*;

public final class EditorialActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private EditText link, title, author, date, body;
    private Spinner model, method, output;
    private TextView status, sourceLabel;
    private StudioUi.ProgressPanel progressPanel;
    private LinearLayout layout, setupPage, documentPage, advancedPage;
    ScrollView editorialScroll;
    private Uri local;
    private EditorialProject project;
    private boolean working, loading;
    private String observedJob="";
    private final Handler jobHandler=new Handler(Looper.getMainLooper());
    private final Runnable poll=new Runnable(){public void run(){refreshBackground();if(reader!=null)reader.chrome();jobHandler.postDelayed(this,1000);}};
    private final java.util.concurrent.atomic.AtomicBoolean pauseRequested = new java.util.concurrent.atomic.AtomicBoolean();
    private Button pauseButton;
    private final java.util.List<View> controls = new java.util.ArrayList<>();
    private String dictionary = "";
    String selectedOutput = "full";
    /** The reader over the finished document: its top bar, its big buttons and the flowing text. */
    WordReader reader; LinearLayout shell; int brand;
    private String currentKey = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        StudioUi.applyTheme(this);
        getWindow().getDecorView().setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        dictionary = getIntent().getStringExtra("dictionary");
        if (dictionary == null) dictionary = "";
        ScrollView scroll = new ScrollView(this);
        editorialScroll=scroll;
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(StudioUi.dp(this, 16), StudioUi.dp(this, 12),
                StudioUi.dp(this, 16), StudioUi.dp(this, 20));
        layout.setBackgroundColor(StudioUi.BG);
        scroll.addView(layout);
        progressPanel = new StudioUi.ProgressPanel(this);
        status = progressPanel.message;
        shell = StudioUi.shell(this, scroll, progressPanel);
        layout.addView(StudioUi.wordmark(this, 30));
        label("Clase escrita", StudioUi.PAGE);
        brand = layout.getChildCount();
        LinearLayout root=layout;
        setupPage=new LinearLayout(this);setupPage.setOrientation(LinearLayout.VERTICAL);root.addView(setupPage);
        documentPage=new LinearLayout(this);documentPage.setOrientation(LinearLayout.VERTICAL);root.addView(documentPage);
        buildProgressCard(root);
        layout=setupPage;
        small("Nombre del proyecto");
        title = field("", getIntent().getStringExtra("title") == null ? "" : getIntent().getStringExtra("title"), false);
        small("Video o audio de la clase");
        // Same card as "Nuevo proyecto": paste a YouTube link, or pick a file from the phone.
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(StudioUi.shape(this, StudioUi.SURFACE, StudioUi.BORDER, StudioUi.RADIUS));
        link = StudioUi.edit(this); link.setSingleLine(true); link.setHint("YouTube, Spotify o Apple Podcasts");
        link.setText(getIntent().getStringExtra("url") == null ? "" : getIntent().getStringExtra("url"));
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        link.setTextSize(16); link.setTextColor(StudioUi.TEXT); link.setHintTextColor(StudioUi.MUTED); link.setBackground(null);
        link.setPadding(StudioUi.dp(this, 16), 0, StudioUi.dp(this, 16), 0);
        card.addView(link, new LinearLayout.LayoutParams(-1, StudioUi.dp(this, 58))); controls.add(link);
        link.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {}
            public void onTextChanged(CharSequence t, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { autoTitle(e.toString()); }
        });
        View line = new View(this); line.setBackgroundColor(StudioUi.BORDER); card.addView(line, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout pick = new LinearLayout(this); pick.setOrientation(LinearLayout.VERTICAL);
        pick.setPadding(StudioUi.dp(this, 16), StudioUi.dp(this, 12), StudioUi.dp(this, 16), StudioUi.dp(this, 14));
        TextView pickTitle = new TextView(this); pickTitle.setText(StudioUi.withIcon(this, "Elegir del teléfono ", R.drawable.ic_chevron, 18, StudioUi.MUTED)); pickTitle.setTextSize(16); pickTitle.setTextColor(StudioUi.TEXT); pick.addView(pickTitle);
        local = getIntent().getParcelableExtra("local");
        sourceLabel = new TextView(this); sourceLabel.setTextSize(13); sourceLabel.setTextColor(local == null ? StudioUi.MUTED : StudioUi.ACCENT);
        sourceLabel.setText(local == null ? "Ningún archivo elegido" : "Archivo local seleccionado"); pick.addView(sourceLabel);
        pick.setClickable(true); pick.setOnClickListener(v -> { if (!working) chooseLocal(); }); StudioUi.pressable(pick); controls.add(pick);
        card.addView(pick);
        View line2 = new View(this); line2.setBackgroundColor(StudioUi.BORDER); card.addView(line2, new LinearLayout.LayoutParams(-1, 1));
        View lang = ClassLanguage.row(this); card.addView(lang); controls.add(lang);
        StudioUi.add(layout, card);
        TextView library = new TextView(this); library.setText("Ver clases ya transcritas"); library.setTextSize(14); library.setTextColor(StudioUi.ACCENT);
        library.setPadding(StudioUi.dp(this, 4), StudioUi.dp(this, 10), 0, 0); library.setMinHeight(StudioUi.dp(this, 48)); library.setGravity(android.view.Gravity.CENTER_VERTICAL); StudioUi.pressable(library); library.setOnClickListener(v -> { if (!working) openLibrary(); });
        layout.addView(library);

        LinearLayout choices = new LinearLayout(this); choices.setOrientation(LinearLayout.VERTICAL);
        choices.setBackground(StudioUi.shape(this, StudioUi.SURFACE, 0, 20)); choices.setClipToOutline(true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.topMargin = StudioUi.dp(this, 22); layout.addView(choices, cp);
        output = new StudioUi.Picker(this, null, new String[]{"Documento completo", "Folleto semanal", "Ambos"}); layout.addView(output); controls.add(output);
        if ("brief".equals(getIntent().getStringExtra("output"))) output.setSelection(1);
        // Opened to create a Word or folleto (not to watch a job): the form shows even while another job runs; what you
        // start then waits in line. It used to show the other job's loading screen instead.
        if (getIntent().hasExtra("output") && getIntent().getStringExtra("completedFolder") == null) newWhileBusy = true;
        java.util.function.IntConsumer outputPills = StudioUi.choice(choices, "Qué quieres", "El Word completo de la clase, el folleto corto, o ambos.",
                new String[]{"Word", "Folleto", "Ambos"}, output.getSelectedItemPosition(), i -> {
                    output.setSelection(i);
                    AdapterView.OnItemSelectedListener l = output.getOnItemSelectedListener(); if (l != null) l.onItemSelected(output, null, i, i);
                });
        // Who writes it: required before generating.
        StudioUi.choice(choices, "Quién redacta", "Gemini: como NotebookLM, con internet. IA del teléfono: sin internet, más sencilla.",
                new String[]{"Gemini", "IA del teléfono"}, -1, i -> {
                    writerChoice = i == 0 ? "gemini" : "phone";
                    if (i == 0 && GeminiWriter.key(this).isEmpty()) note("Para usar Gemini, pon tu clave en Ajustes → Redacción con Gemini. Sin clave se usará la IA del teléfono.");
                    paintGenerate();
                });
        if (choices.getChildCount() > 0 && !(choices.getChildAt(0) instanceof LinearLayout)) choices.getChildAt(0).setVisibility(View.GONE);

        small("Más datos (opcional)");
        author = field("Conferencista", getSharedPreferences("writing", MODE_PRIVATE).getString("lastAuthor", ""), false);
        date = field("Fecha", "", false);
        output.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
                if (loading || working || body == null) return;
                // Whoever already moved to this one loads its text itself. Saving here wrote the Word over the folleto (and back).
                if (selectedOutput.equals(i == 1 ? "brief" : "full")) { paintDesignRow(); return; }
                saveEdit();
                selectedOutput = i == 1 ? "brief" : "full";
                if (project != null) body.setText(editedText(project, selectedOutput));
                paintDesignRow();
            }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        TextView adv = new TextView(this); adv.setText(StudioUi.withIcon(this, "Ajustes de transcripción ", R.drawable.ic_chevron, 16, StudioUi.MUTED)); adv.setTextSize(14); adv.setTextColor(StudioUi.MUTED);
        adv.setPadding(StudioUi.dp(this, 4), StudioUi.dp(this, 18), 0, StudioUi.dp(this, 6)); layout.addView(adv);
        advancedPage=new LinearLayout(this);advancedPage.setOrientation(LinearLayout.VERTICAL);layout.addView(advancedPage);
        adv.setOnClickListener(v -> advancedPage.setVisibility(advancedPage.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        LinearLayout setup=layout;layout=advancedPage;
        method=spinner(new String[]{"Whisper","Usar subtítulos de YouTube","Automático: reutilizar transcripción o procesar audio"});method.setSelection(2);
        model=spinner(new String[]{"Tiny · rápido","Base · equilibrado","Small · precisión (recomendado)","Turbo · máxima precisión"});model.setSelection(3);
        // A single Whisper (the large one): there is nothing to choose.
        model.setVisibility(View.GONE); ((StudioUi.Picker) model).selector.setVisibility(View.GONE);
        button("Solo transcribir (sin redacción)",()->process(false));advancedPage.setVisibility(View.GONE);
        layout=setup;
        // Generate is always last.
        generate = new TextView(this); generate.setText("Generar documento"); generate.setTextSize(17); generate.setGravity(android.view.Gravity.CENTER);
        generate.setTypeface(StudioUi.medium());
        generate.setTextColor(StudioUi.ON_ACCENT); generate.setBackground(StudioUi.shape(this, StudioUi.ACCENT, 0, 28));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, StudioUi.dp(this, 56)); gp.topMargin = StudioUi.dp(this, 24);
        layout.addView(generate, gp); StudioUi.pressable(generate);
        generate.setOnClickListener(v -> {
            if (working) return;
            if (writerChoice == null) { note("Elige quién redacta: Gemini o la IA del teléfono."); return; }
            process(true);
        });
        paintGenerate();
        layout=documentPage;
        // Document: shown as a printed page; "Editar" swaps it for the editable text.
        LinearLayout top = new LinearLayout(this); top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        // Opened from a project: the arrow goes back to that project, not to the "new class" form.
        boolean fromProject = getIntent().getStringExtra("completedFolder") != null;
        LinearLayout backDoc = StudioUi.back(this, fromProject ? "Proyecto" : "Datos de la clase", () -> {
            if (working) return;
            saveEdit();
            if (fromProject) finish(); else showDocument(false);
        });
        top.addView(backDoc, new LinearLayout.LayoutParams(0, -2, 1));
        editToggle = new TextView(this); editToggle.setText("Editar"); editToggle.setTextSize(15); editToggle.setGravity(android.view.Gravity.CENTER);
        editToggle.setTypeface(StudioUi.medium());
        editToggle.setTextColor(StudioUi.TEXT); editToggle.setBackground(StudioUi.shape(this, StudioUi.SURFACE_HI, 0, 20));
        editToggle.setPadding(StudioUi.dp(this, 18), 0, StudioUi.dp(this, 18), 0); StudioUi.pressable(editToggle);
        // Like Google Docs: the pages are a preview; "Editar" shows the editing bars and any paragraph opens on a tap.
        editToggle.setOnClickListener(v -> {
            if (working) { Snack.show(this, "Espera a que termine lo que se está haciendo para editar.", null, null); return; }
            if (editing) setEditing(false);
            bar().start();
        });
        top.addView(editToggle, new LinearLayout.LayoutParams(-2, StudioUi.dp(this, 40)));
        // The reader has its own arrow and "Editar" now.
        layout.addView(top); top.setVisibility(View.GONE);
        reader = new WordReader(this);
        paper = new TextView(this); paper.setTextIsSelectable(true);
        paper.setBackground(StudioUi.shape(this, 0xfffdfcf9, 0xffe6e2d8, 6));
        int pad = StudioUi.dp(this, 26); paper.setPadding(pad, StudioUi.dp(this, 32), pad, StudioUi.dp(this, 36));
        paper.setTextColor(0xff262626); paper.setTextSize(16); paper.setLineSpacing(0, 1.3f);
        paper.setTypeface(android.graphics.Typeface.SERIF); paper.setElevation(StudioUi.dp(this, 2));
        // A page keeps book proportions: on tablets it does not stretch to the full width.
        int maxPage = StudioUi.dp(this, 640), screen = getResources().getDisplayMetrics().widthPixels - StudioUi.dp(this, 48);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(Math.min(maxPage, screen), -2); pp.topMargin = StudioUi.dp(this, 12); pp.bottomMargin = StudioUi.dp(this, 6);
        pp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        layout.addView(paper, pp);
        // The real pages (what the Word will look like); the old continuous text stays hidden.
        paper.setVisibility(View.GONE);
        redCard = new LinearLayout(this); redCard.setOrientation(LinearLayout.VERTICAL);
        int redPad = StudioUi.dp(this, 16); redCard.setPadding(redPad, redPad, redPad, StudioUi.dp(this, 10));
        redCard.setBackground(StudioUi.shape(this, StudioUi.LIGHT ? 0xffffecec : 0xff3a1416, StudioUi.ALERT, 16));
        ((android.graphics.drawable.GradientDrawable) redCard.getBackground()).setStroke(StudioUi.dp(this, 2), StudioUi.ALERT);
        redText = new TextView(this); redText.setTextSize(15); redText.setTextColor(StudioUi.TEXT); redText.setLineSpacing(0, 1.15f);
        redCard.addView(redText);
        LinearLayout redButtons = new LinearLayout(this); redButtons.setPadding(0, StudioUi.dp(this, 10), 0, 0);
        redCard.addView(redButtons);
        String[] rl = {"Revisar una por una", "Dejar todas", "Quitar todas"};
        for (int i = 0; i < rl.length; i++) {
            TextView b = new TextView(this); b.setText(rl[i]); b.setTextSize(13); b.setGravity(android.view.Gravity.CENTER);
            b.setTextColor(i == 0 ? StudioUi.ON_ACCENT : StudioUi.TEXT);
            b.setBackground(StudioUi.shape(this, i == 0 ? StudioUi.ALERT : StudioUi.SURFACE_HI, 0, 16));
            b.setPadding(StudioUi.dp(this, 8), 0, StudioUi.dp(this, 8), 0); StudioUi.pressable(b);
            final int k = i;
            b.setOnClickListener(v -> { if (working) return; if (k == 0) reviewReds(); else allReds(k == 1); });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, StudioUi.dp(this, 40), k == 0 ? 1.4f : 1f);
            if (i > 0) bp.leftMargin = StudioUi.dp(this, 6);
            redButtons.addView(b, bp);
        }
        LinearLayout.LayoutParams rcp = new LinearLayout.LayoutParams(-1, -2); rcp.topMargin = StudioUi.dp(this, 12);
        layout.addView(redCard, rcp);
        redCard.setVisibility(View.GONE);
        pagesBox = new LinearLayout(this); pagesBox.setOrientation(LinearLayout.VERTICAL);
        // Word's grey desk behind the white pages (the black behind them was too much contrast).
        pagesBox.setPadding(StudioUi.dp(this, 8), StudioUi.dp(this, 12), StudioUi.dp(this, 8), StudioUi.dp(this, 12));
        pagesBox.setBackground(StudioUi.shape(this, 0xffe8eaed, 0, 12));
        reader.edges((android.view.ViewGroup) layout); layout.addView(reader.text, reader.wide());
        layout.addView(pagesBox, new LinearLayout.LayoutParams(-1, -2));
        pageWidth = Math.min(maxPage, screen);
        editHint = label("## al inicio = subtítulo · !! al inicio = parte en rojo (no cabe en el máximo de páginas).", 13);
        body = field("Aquí aparecerá el documento redactado", "", true);
        wordEditor = WordEditor.attach(this, layout, body);
        body.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) { if (!editing) renderPaper(); }
        });
        // Which saved folleto design this class uses (only when the folleto is shown).
        LinearLayout dr = new LinearLayout(this); dr.setGravity(android.view.Gravity.CENTER_VERTICAL);
        dr.setBackground(StudioUi.shape(this, StudioUi.SURFACE, StudioUi.BORDER, 20));
        dr.setPadding(StudioUi.dp(this, 16), StudioUi.dp(this, 12), StudioUi.dp(this, 12), StudioUi.dp(this, 12));
        TextView dl = new TextView(this); dl.setText("Diseño del folleto"); dl.setTextSize(15); dl.setTextColor(StudioUi.TEXT);
        dr.addView(dl, new LinearLayout.LayoutParams(0, -2, 1));
        designRowText = new TextView(this); designRowText.setTextSize(15); designRowText.setTextColor(StudioUi.ACCENT);
        designRowText.setTypeface(StudioUi.medium());
        dr.addView(designRowText);
        dr.setClickable(true); dr.setOnClickListener(v -> { reader.closeMore(); chooseDesign(); }); StudioUi.pressable(dr);
        LinearLayout.LayoutParams drp = new LinearLayout.LayoutParams(-1, -2); drp.topMargin = StudioUi.dp(this, 8);
        reader.more.addView(dr, drp);
        // Bien / Mal: what this person thinks of the Word; a "Mal" note becomes an instruction for the next one.
        LinearLayout rate = new LinearLayout(this); rate.setGravity(android.view.Gravity.CENTER_VERTICAL);
        rate.setBackground(StudioUi.shape(this, StudioUi.SURFACE, StudioUi.BORDER, 20));
        rate.setPadding(StudioUi.dp(this, 16), StudioUi.dp(this, 6), StudioUi.dp(this, 8), StudioUi.dp(this, 6));
        TextView rq = new TextView(this); rq.setText("¿Cómo quedó este Word?"); rq.setTextSize(15); rq.setTextColor(StudioUi.TEXT);
        rate.addView(rq, new LinearLayout.LayoutParams(0, -2, 1));
        thumbUp = thumb("Bien"); thumbDown = thumb("Mal");
        rate.addView(thumbUp, new LinearLayout.LayoutParams(StudioUi.dp(this, 60), StudioUi.dp(this, 48)));
        rate.addView(thumbDown, new LinearLayout.LayoutParams(StudioUi.dp(this, 60), StudioUi.dp(this, 48)));
        thumbUp.setOnClickListener(v -> { if (project == null) return; StudioUi.haptic(v, false);
            WordFeedback.rate(this, project.folder.getName(), 1, ""); paintThumbs(); Snack.show(this, "Gracias. Se tomará en cuenta.", null, null); });
        thumbDown.setOnClickListener(v -> { if (project == null) return; StudioUi.haptic(v, false);
            EditText why = StudioUi.edit(this); StudioUi.field(why);
            why.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); why.setMinLines(2);
            new Sheet(this).setTitle("¿Qué estuvo mal?").setMessage("Opcional. Se usa como instrucción en los próximos Word, con Gemini y con la IA del teléfono.")
                .setView(why).setNegativeButton("Omitir", (d, w) -> { WordFeedback.rate(this, project.folder.getName(), -1, ""); paintThumbs(); })
                .setPositiveButton("Guardar", (d, w) -> { WordFeedback.rate(this, project.folder.getName(), -1, why.getText().toString()); paintThumbs(); }).show(); });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = StudioUi.dp(this, 8); rp.bottomMargin = StudioUi.dp(this, 12);
        reader.more.addView(rate, rp);
        // Three clear actions: save or open it, make it again, delete it.
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        Button saveOpen = new Button(this); saveOpen.setText("Guardar o abrir"); StudioUi.button(saveOpen, true); StudioUi.pressable(saveOpen, true);
        saveOpen.setOnClickListener(v -> { reader.closeMore(); if (!working) saveOrOpen(); });
        LinearLayout pair = new LinearLayout(this);
        Button remove = new Button(this); remove.setText("Eliminar"); StudioUi.button(remove, false); StudioUi.pressable(remove);
        remove.setTextColor(StudioUi.ALERT);
        remove.setOnClickListener(v -> { reader.closeMore(); if (!working) deleteMenu(); });
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, StudioUi.dp(this, 52), 1); pair.addView(remove, half2); // "Rehacer" is "Mejorar" in the bar
        actions.addView(saveOpen, new LinearLayout.LayoutParams(-1, StudioUi.dp(this, 54)));
        LinearLayout.LayoutParams pairP = new LinearLayout.LayoutParams(-1, -2); pairP.topMargin = StudioUi.dp(this, 10);
        actions.addView(pair, pairP);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2); ap.topMargin = StudioUi.dp(this, 4);
        reader.more.addView(actions, ap);
        controls.add(saveOpen); controls.add(remove);
        // Other tools, each with a line that says what it does.
        LinearLayout tools = StudioUi.section(reader.more, "Más herramientas", null);
        StudioUi.item(tools, "Ver lo que se dijo", "La transcripción tal cual, sin redactar.", () -> { reader.closeMore(); if (!working) showTranscript(); });
        StudioUi.item(tools, "Revisar dudas", "Solo los momentos donde los dos oídos escucharon distinto: los oyes y los corriges con un toque.", () -> { reader.closeMore(); if (!working) ReviewSheet.show(this, project, () ->
                Popup.show(this, true, "¿Rehago el " + what() + "?", "Con tus correcciones ya puestas en la transcripción.", "Rehacer", () -> redo(null, null, -1), "Después", () -> { })); });
        StudioUi.item(tools, "Comprobar fidelidad", "Cada parte de la clase: si quedó en el documento y cómo se redactó frente a lo que se dijo.", () -> { reader.closeMore(); if (!working) reviewSections(); });
        StudioUi.item(tools, "Probar el oído de Google", "Prueba: el reconocedor de voz de Android escucha 5 minutos y lo ves junto a Whisper.", () -> { if (!working && project != null) GoogleEar.test(this, project); });
        StudioUi.item(tools, "Versiones anteriores", "Lo que había antes de cada cambio (las últimas cinco): léelas y vuelve a una con un toque.", () -> { reader.closeMore(); if (!working) showVersions(); });
        StudioUi.item(tools, "Guardar la transcripción en Word", "Lo que se dijo, sin redactar, en un archivo .docx.", () -> { reader.closeMore(); if (!working) exportSource(); });
        StudioUi.item(tools, "Hacer clips de esta clase", "Busca los mejores momentos para Shorts y Reels.", () -> { reader.closeMore(); if (!working) sendToClips(); });
        setEditing(false);
        showDocument(false);
        jobHandler.post(poll);
        String completed=getIntent().getStringExtra("completedFolder");
        if(completed!=null)for(EditorialProject p:EditorialProject.byFolder(this,completed)){
            project=p;currentKey=p.key;selectedOutput="brief".equals(getIntent().getStringExtra("completedOutput"))&&!p.text("brief").trim().isEmpty()?"brief":"full";title.setText(p.text("title"));author.setText(p.text("author"));date.setText(p.text("date"));body.setText(editedText(p,selectedOutput));showDocument(true);break;
        }
        pauseButton = new Button(this);
        pauseButton.setText("Pausar y conservar avance");
        pauseButton.setVisibility(View.GONE);
        StudioUi.button(pauseButton, false);
        progressPanel.addView(pauseButton);
        pauseButton.setOnClickListener(v -> requestPause());
        if (state != null) {
            loading = true;
            link.setText(state.getString("link", ""));
            local = state.getParcelable("local");
            title.setText(state.getString("title", ""));
            author.setText(state.getString("author", ""));
            date.setText(state.getString("date", ""));
            String folder = state.getString("projectFolder", "");
            if (!folder.isEmpty()) {
                for (EditorialProject p : EditorialProject.byFolder(this, folder)) {
                    project = p; currentKey = p.key; break;
                }
            }
            model.setSelection(state.getInt("model", 1));
            method.setSelection(state.getInt("method", 2));
            selectedOutput = state.getString("output", "full");
            output.setSelection(selectedOutput.equals("brief") ? 1 : 0);
            if (project != null) body.setText(editedText(project, selectedOutput));
            else body.setText(state.getString("body", ""));
            exportBody = state.getString("exportBody", "");
            exportBooklet = state.getBoolean("exportBooklet");
            exportEditorial = state.getBoolean("exportEditorial");
            exportTitle = state.getString("exportTitle");
            loading = false;
            if(project!=null&&project.state.optBoolean("transcribed"))showDocument(true);
        }
    }

    private TextView paper, editToggle, editHint, thumbUp, thumbDown;
    private TextView thumb(String face) {
        TextView t = new TextView(this); t.setText(face); t.setTextSize(14); t.setTextColor(StudioUi.TEXT); t.setTypeface(StudioUi.weight(this, 600)); t.setGravity(android.view.Gravity.CENTER);
        StudioUi.pressable(t); return t;
    }
    private void paintThumbs() {
        if (thumbUp == null) return;
        int v = project == null ? 0 : WordFeedback.vote(this, project.folder.getName());
        thumbUp.setBackground(v > 0 ? StudioUi.shape(this, StudioUi.SURFACE_HI, StudioUi.ACCENT, 24) : null);
        thumbDown.setBackground(v < 0 ? StudioUi.shape(this, StudioUi.SURFACE_HI, StudioUi.ACCENT, 24) : null);
        thumbUp.setAlpha(v < 0 ? 0.45f : 1f); thumbDown.setAlpha(v > 0 ? 0.45f : 1f);
    }
    private boolean editing;
    private void setEditing(boolean on) {
        if (!on && editing) saveEdit();
        editing = on;
        body.setVisibility(on ? View.VISIBLE : View.GONE); editHint.setVisibility(View.GONE);
        if (wordEditor != null) wordEditor.show(on);
        if (reader != null) reader.show(!on); else pagesBox.setVisibility(on ? View.GONE : View.VISIBLE);
        if (on) redCard.setVisibility(View.GONE);
        editToggle.setText(on ? "Listo" : "Editar");
        editToggle.setTextColor(on ? StudioUi.ON_ACCENT : StudioUi.TEXT);
        editToggle.setBackground(StudioUi.shape(this, on ? StudioUi.ACCENT : StudioUi.SURFACE_HI, 0, 20));
        if (!on) renderPaper();
    }
    private WordEditor wordEditor;
    private InlineBar inlineBar;

    /**
     * A paragraph tapped on the page: it becomes editable right there (same letter and place, a thin blue line around)
     * with the floating bar below. "Listo" (or another paragraph) puts it back in the Word, learns the change and
     * lays the pages out again (text that no longer fits moves to the next page, like in Word).
     */
    private void editInPlace(int line, android.widget.FrameLayout holder, android.graphics.RectF where, float textPx,
                             android.graphics.Typeface face, int gravity, boolean justify, boolean rtl, float lineH, float tapX, float tapY) {
        if (editing) return;
        if (working) { Snack.show(this, "Espera a que termine lo que se está haciendo para editar.", null, null); return; }
        if (!bar().on()) return; // preview: "Editar" starts editing, like Google Docs
        // Another paragraph open: it is saved (the pages are laid out again) and the tapped one opens right after.
        if (inlineBar.editing()) {
            inlineBar.finish();
            for (int p = 0; p < pagesBox.getChildCount(); p++) if (DocPages.open(pagesBox.getChildAt(p).getTag(), line, tapX, tapY)) return;
            return;
        }
        String[] lines = body.getText().toString().split("\\r?\\n", -1);
        if (line < 0 || line >= lines.length) return;
        String raw = lines[line].trim();
        EditText e = new EditText(this);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textPx); e.setTypeface(face); e.setTextColor(0xff262626);
        e.setGravity(gravity | android.view.Gravity.TOP); e.setPadding(0, 0, 0, 0);
        e.setLineSpacing(Math.max(0, lineH - textPx * 1.17f), 1f);
        if (justify) e.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
        if (rtl) e.setTextDirection(View.TEXT_DIRECTION_RTL);
        e.setBackground(StudioUi.shape(this, 0xffffffff, 0xff8ab4f8, 4));
        // Above the page: the page has a shadow (elevation), and without this the paragraph being typed stayed hidden under it.
        e.setElevation(StudioUi.dp(this, 6));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(Math.round(where.width()), -2);
        lp.leftMargin = Math.round(where.left); lp.topMargin = Math.round(where.top);
        holder.addView(e, lp);
        char shown = justify ? 'j' : (gravity & android.view.Gravity.HORIZONTAL_GRAVITY_MASK) == android.view.Gravity.CENTER_HORIZONTAL ? 'c'
                : (gravity & android.view.Gravity.END) == android.view.Gravity.END ? 'd' : 'i';
        inlineBar.edit(e, raw, shown, now -> {
            holder.removeView(e);
            String[] ls = body.getText().toString().split("\\r?\\n", -1);
            if (line < ls.length && !now.equals(raw)) {
                ls[line] = now;
                BookTranslation.learnCorrection(this, ParaFormat.of(raw).text, ParaFormat.of(now).text);
                body.setText(String.join("\n", ls));
                saveEdit();
                Snack.show(this, "Guardado · la app aprende de tu corrección.", null, null);
            } else renderPaper();
        });
        // The cursor goes where the finger touched, like in Word (the bar keeps that line above the keyboard).
        e.setSelection(e.length());
        e.post(() -> { if (e.getLayout() != null) e.setSelection(Math.max(0, Math.min(e.length(), e.getOffsetForPosition(tapX - where.left, tapY - where.top)))); });
    }
    private int scrollBase = -1;

    /** The Google-Docs-like editing bars of this Word (made once). */
    InlineBar bar() {
        if (inlineBar != null) return inlineBar;
        inlineBar = new InlineBar(this, findViewById(android.R.id.content), new InlineBar.Finder() {
            public int count(String q) { String t = body.getText().toString().toLowerCase(), k = q.toLowerCase(); int n = 0; for (int f = t.indexOf(k); f >= 0; f = t.indexOf(k, f + k.length())) n++; return n; }
            public int go(String q, int dir) { return findInWord(q, dir); }
            public void clear() { if (DocPages.findQ != null) { DocPages.findQ = null; findAt = -1; renderPaper(); } }
            public Object snapshot() { return body.getText().toString(); }
            public void restore(Object copy) { DocPages.findQ = null; body.setText((String) copy); saveEdit(); }
            public int replaceAll(String q, String with) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(q), java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(body.getText().toString());
                int n = 0; StringBuffer sb = new StringBuffer();
                while (m.find()) { m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(with)); n++; }
                m.appendTail(sb);
                if (n > 0) { DocPages.findQ = null; body.setText(sb.toString()); saveEdit(); }
                return n;
            }
        }, false);
        scrollBase = editorialScroll.getPaddingBottom();
        editorialScroll.setClipToPadding(false);
        inlineBar.onHeight(h -> editorialScroll.setPadding(editorialScroll.getPaddingLeft(), editorialScroll.getPaddingTop(), editorialScroll.getPaddingRight(), scrollBase + h));
        inlineBar.scrollBy(dy -> editorialScroll.smoothScrollBy(0, dy));
        // While editing the "Editar" button says so; ✓ on the top bar ends it.
        inlineBar.onMode(() -> reader.typing(true), () -> reader.typing(false));
        return inlineBar;
    }

    /** Search in the whole Word: every place is marked yellow, the current one orange, and the page scrolls right to it. */
    private int findInWord(String q, int dir) {
        String[] lines = body.getText().toString().split("\\r?\\n", -1);
        String k = q.toLowerCase();
        java.util.List<int[]> hits = new java.util.ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].toLowerCase(); int nth = 0;
            for (int f = l.indexOf(k); f >= 0; f = l.indexOf(k, f + k.length())) hits.add(new int[]{i, nth++});
        }
        if (hits.isEmpty()) { DocPages.findQ = null; renderPaper(); return 0; }
        if (!q.equals(DocPages.findQ)) findAt = dir > 0 ? -1 : 0;
        findAt = ((findAt + dir) % hits.size() + hits.size()) % hits.size();
        DocPages.findQ = q; DocPages.findLine = hits.get(findAt)[0]; DocPages.findNth = hits.get(findAt)[1];
        renderPaper();
        if (reader.find()) return findAt + 1;
        for (int p = 0; p < pagesBox.getChildCount(); p++) {
            View holder = pagesBox.getChildAt(p);
            Object v = holder.getTag();
            float y = v instanceof View ? DocPages.hitY((View) v) : -1;
            if (y >= 0) {
                editorialScroll.post(() -> editorialScroll.smoothScrollTo(0, Math.max(0, layoutTop(holder) + Math.round(y) - StudioUi.dp(this, 160))));
                break;
            }
        }
        return findAt + 1;
    }
    /** A view's top inside the scrolling content. */
    private int layoutTop(View v) {
        int y = 0;
        for (View x = v; x != null && x != editorialScroll; x = x.getParent() instanceof View ? (View) x.getParent() : null) y += x.getTop();
        return y;
    }
    private int findAt = -1;
    LinearLayout pagesBox, redCard; private TextView redText; private int pageWidth; int pageCount;

    /** The pages exactly as the Word: drawn again after every change. Red parts can be tapped. */
    private void renderPages() {
        if (pagesBox == null) return;
        boolean brief = briefShown();
        String t = title.getText().toString().trim();
        String text = body.getText().toString();
        if (text.trim().isEmpty()) { pagesBox.removeAllViews(); redCard.setVisibility(View.GONE); pageCount = 0; if (reader != null) reader.render(); return; }
        BookletDesign.Design d = brief ? design() : null;
        if (inlineBar != null && inlineBar.editing()) return; // editing a paragraph in place: the page stays as it is
        DocPages.onPara = this::editInPlace; // always on: "working" is checked at the tap (pages drawn while working stayed dead)
        pageCount = DocPages.render(this, pagesBox, pageWidth, t, author.getText().toString(), date.getText().toString(), text, d, brief,
                line -> { if (!working) redMenu(line, false); });
        DocPages.onPara = null;
        reader.render();
        // Red parts: explained first, before the document, with what you can do.
        int reds = redLines().size();
        if (reds > 0 && !editing) {
            int limit = d != null ? d.maxPages : 0;
            redCard.getChildAt(1).setVisibility(brief ? View.VISIBLE : View.GONE);
            if (!brief) {
                redText.setText("Hay " + reds + (reds == 1 ? " fragmento" : " fragmentos") + " en rojo para revisión editorial. Tócalos o abre Comprobar fidelidad.");
                redCard.setVisibility(View.VISIBLE);
                return;
            }
            redText.setText((reds == 1 ? "Hay 1 parte en rojo" : "Hay " + reds + " partes en rojo") + ": no cupieron en el límite"
                    + (limit > 0 ? " de " + limit + (limit == 1 ? " hoja" : " hojas") : "") + ". Tócalas para dejarlas, quitarlas o acortarlas."
                    + "\nAhora: " + pageCount + (pageCount == 1 ? " hoja" : " hojas") + (limit > 0 ? " · límite: " + limit : ""));
            redCard.setVisibility(View.VISIBLE);
        } else if (!brief && project != null && project.state.optJSONObject("reviewWord") != null
                && project.state.optJSONObject("reviewWord").has("verified")
                && (!project.state.optJSONObject("reviewWord").optBoolean("verified") || project.state.optJSONObject("reviewWord").optInt("unpolished") > 0
                || project.state.optJSONObject("reviewWord").optJSONArray("quotes") != null && project.state.optJSONObject("reviewWord").optJSONArray("quotes").length() > 0)) {
            redCard.getChildAt(1).setVisibility(View.GONE);
            redText.setText(pending(project.state.optJSONObject("reviewWord")));
            redCard.setVisibility(View.VISIBLE);
        } else redCard.setVisibility(View.GONE);
    }

    /** Why a Word is not ready yet, in words: what may be missing, what nobody could check, what was left without polishing. */
    static String pending(org.json.JSONObject rv) {
        org.json.JSONArray m = rv.optJSONArray("missing"); int lost = m == null ? 0 : m.length(), unread = rv.optInt("unread"), rough = rv.optInt("unpolished"); StringBuilder b = new StringBuilder();
        org.json.JSONArray dark = rv.optJSONArray("unheard"); StringBuilder when = new StringBuilder();
        for (int i = 0; dark != null && i < dark.length(); i++) when.append(i == 0 ? "" : i == dark.length() - 1 ? " y " : ", ").append(GeminiWriter.clock(dark.optJSONArray(i).optDouble(0)));
        if (when.length() > 0) b.append("En el minuto ").append(when).append(" se oye algo que no se pudo escribir: escúchalo. ");
        if (lost > 0) b.append(lost == 1 ? "Puede faltar 1 idea que se dijo en la clase. " : "Pueden faltar " + lost + " ideas que se dijeron en la clase. ");
        if (unread > 0) b.append(unread == 1 ? "1 sección no se pudo revisar. " : unread + " secciones no se pudieron revisar. ");
        org.json.JSONArray quotes = rv.optJSONArray("quotes"); int off = quotes == null ? 0 : quotes.length();
        if (off > 0) b.append(off == 1 ? "1 cita no parece decir lo que dice el Pasuk. " : off + " citas no parecen decir lo que dice el Pasuk. ");
        org.json.JSONArray places = rv.optJSONArray("wrongSources"); int no = places == null ? 0 : places.length();
        if (no > 0) b.append(no == 1 ? "1 lugar citado no existe. " : no + " lugares citados no existen. ");
        org.json.JSONArray took = rv.optJSONArray("unsaid"); int gone = took == null ? 0 : took.length();
        if (gone > 0) b.append(gone == 1 ? "Quité 1 lugar citado que el Rab no dijo. " : "Quité " + gone + " lugares citados que el Rab no dijo. ");
        if (lost + unread + off + no + gone > 0) b.append("Míralo en Comprobar fidelidad. ");
        if (rough > 0 && rv.optBoolean("alone")) b.append(rough == 1 ? "1 sección quedó sin pulir: toca Mejorar, Suena mal." : rough + " secciones quedaron sin pulir: toca Mejorar, Suena mal.");
        else if (rough > 0) b.append(rough == 1 ? "1 sección quedó sin pulir porque Gemini estaba lleno: se termina sola." : rough + " secciones quedaron sin pulir porque Gemini estaba lleno: se terminan solas.").append(" Si editas el Word antes, se queda como lo dejes.");
        return b.length() == 0 ? "Word pendiente de revisión. Consulta las posibles omisiones en Comprobar fidelidad." : b.toString().trim();
    }
    private java.util.List<Integer> redLines() {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        String[] lines = body.getText().toString().split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) if (lines[i].trim().startsWith("!! ")) out.add(i);
        return out;
    }

    /** Dejar (black), Quitar, or Acortar (Gemini says it in one or two sentences) one red part. */
    void redMenu(int line, boolean oneByOne) {
        String[] lines = body.getText().toString().split("\\r?\\n", -1);
        if (line < 0 || line >= lines.length || !lines[line].trim().startsWith("!! ")) { if (oneByOne) reviewReds(); return; }
        String text = lines[line].trim().substring(3);
        if (!briefShown()) {
            new Sheet(this).setTitle("Duda editorial").setMessage(text)
                    .setPositiveButton("Comprobar fidelidad", (d, w) -> reviewSections())
                    .setNegativeButton("Cerrar", null).show();
            return;
        }
        int left = redLines().size();
        new Sheet(this).setTitle(oneByOne && left > 1 ? "Parte en rojo · faltan " + left : "Parte en rojo")
                .setMessage(text.length() > 400 ? text.substring(0, 400) + "…" : text)
                .setItems(new CharSequence[]{"Dejar (pasa a negro)", "Quitar", "Acortar"}, (d, w) -> {
                    if (w == 2) { shortenRed(line, text, oneByOne); return; }
                    String[] now = body.getText().toString().split("\\r?\\n", -1);
                    if (line < now.length) now[line] = w == 0 ? now[line].trim().substring(3) : "";
                    setBodyLines(now);
                    if (oneByOne && !redLines().isEmpty()) editorialScroll.postDelayed(this::reviewReds, 250);
                }).setNegativeButton(oneByOne ? "Terminar" : "Cerrar", null).show();
    }

    private void shortenRed(int line, String text, boolean oneByOne) {
        String key = GeminiWriter.key(this);
        if (key.isEmpty()) {
            // Without Gemini: the first sentences of the part.
            String[] parts = text.split("(?<=[.!?])\\s+");
            String brief = parts[0] + (parts.length > 1 && parts[0].length() < 120 ? " " + parts[1] : "");
            replaceLine(line, brief, oneByOne);
            return;
        }
        working = true; progressPanel.busy(true); note("Acortando…");
        new Thread(() -> {
            String out;
            try { out = GeminiWriter.shorten(key, text); } catch (Exception e) { out = null; }
            final String result = out;
            runOnUiThread(() -> { working = false; progressPanel.busy(false); if (result == null || result.isEmpty()) { note("No se pudo acortar. Revisa tu internet."); return; } replaceLine(line, result, oneByOne); });
        }, "shorten").start();
    }

    private void replaceLine(int line, String text, boolean oneByOne) {
        String[] now = body.getText().toString().split("\\r?\\n", -1);
        if (line < now.length) now[line] = text;
        setBodyLines(now);
        if (oneByOne && !redLines().isEmpty()) editorialScroll.postDelayed(this::reviewReds, 250);
    }

    private void setBodyLines(String[] lines) {
        StringBuilder b = new StringBuilder();
        for (String l : lines) { if (b.length() > 0) b.append('\n'); b.append(l); }
        body.setText(b.toString().replaceAll("\n{3,}", "\n\n"));
        saveEdit();
        renderPages();
    }

    /** Goes to the first red part and asks; after each answer, the next one. */
    private void reviewReds() {
        java.util.List<Integer> reds = redLines();
        if (reds.isEmpty()) { Snack.show(this, "Ya no hay partes en rojo", null, null); return; }
        redMenu(reds.get(0), true);
    }

    private void allReds(boolean keep) {
        new Sheet(this).setTitle(keep ? "¿Dejar todas las partes en rojo?" : "¿Quitar todas las partes en rojo?")
                .setMessage(keep ? "Pasan a negro y se quedan en el documento (puede ocupar más hojas)." : "Se borran del documento.")
                .setNegativeButton("Cancelar", null).setPositiveButton(keep ? "Dejar todas" : "Quitar todas", (d, w) -> {
                    String[] now = body.getText().toString().split("\\r?\\n", -1);
                    for (int i = 0; i < now.length; i++) if (now[i].trim().startsWith("!! ")) now[i] = keep ? now[i].trim().substring(3) : "";
                    setBodyLines(now);
                }).show();
    }

    /** Title, author and the text, laid out like the printed Word. */
    void renderPaper() {
        renderPages();
        if (paper == null) return;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        int ink = 0xff10253b;
        String t = title.getText().toString().trim(); if (t.isEmpty()) t = "Conferencia";
        int a0 = b.length(); b.append(t).append("\n");
        b.setSpan(new android.text.style.RelativeSizeSpan(1.55f), a0, b.length(), 0);
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), a0, b.length(), 0);
        b.setSpan(new android.text.style.ForegroundColorSpan(ink), a0, b.length(), 0);
        b.setSpan(new android.text.style.AlignmentSpan.Standard(android.text.Layout.Alignment.ALIGN_CENTER), a0, b.length(), 0);
        String sub = (author.getText().toString().trim() + "   " + date.getText().toString().trim()).trim();
        if (!sub.isEmpty()) {
            int s0 = b.length(); b.append(sub).append("\n");
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), s0, b.length(), 0);
            b.setSpan(new android.text.style.ForegroundColorSpan(0xff777777), s0, b.length(), 0);
            b.setSpan(new android.text.style.RelativeSizeSpan(0.85f), s0, b.length(), 0);
            b.setSpan(new android.text.style.AlignmentSpan.Standard(android.text.Layout.Alignment.ALIGN_CENTER), s0, b.length(), 0);
        }
        b.append("\n");
        String text = body.getText().toString();
        if (text.trim().isEmpty()) b.append("Aquí aparecerá el documento redactado.");
        for (String line : text.split("\\r?\\n")) {
            String l = line.trim();
            if (l.isEmpty()) continue;
            boolean head = l.startsWith("#"), red = l.startsWith("!! ");
            if (head) l = l.replaceFirst("^#+\\s*", "");
            if (red) l = l.substring(3);
            int p0 = b.length(); b.append(l).append("\n");
            if (red) b.setSpan(new android.text.style.ForegroundColorSpan(0xffc00000), p0, b.length(), 0);
            if (head) {
                b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), p0, b.length(), 0);
                b.setSpan(new android.text.style.ForegroundColorSpan(ink), p0, b.length(), 0);
                b.setSpan(new android.text.style.RelativeSizeSpan(1.15f), p0, b.length(), 0);
            }
            b.append("\n");
        }
        paper.setText(b);
    }
    void showDocument(boolean visible){
        if (visible && paper != null) setEditing(false);
        if (visible) { paintThumbs(); paintDesignRow(); }
        setupPage.setVisibility(visible?View.GONE:View.VISIBLE);documentPage.setVisibility(visible?View.VISIBLE:View.GONE);
        editorialScroll.post(()->{if(visible&&reader!=null)reader.restore();else editorialScroll.scrollTo(0,0);});
        if(reader!=null)reader.chrome();
    }
    private String titleFor;
    /** The project takes the exact title of the YouTube video or podcast episode, unless a name was typed. */
    private void autoTitle(String url) {
        String u = url.trim();
        if (u.isEmpty() || u.equals(titleFor) || !title.getText().toString().trim().isEmpty()) return;
        boolean pod = PodcastSource.isPodcast(u), yt = ProjectFolders.youtubeId(u) != null;
        if (!pod && !yt) return;
        titleFor = u;
        if (pod) { local = null; sourceLabel.setText(PodcastSource.service(u) + " · se transcribe con tu sistema"); sourceLabel.setTextColor(StudioUi.ACCENT); }
        new Thread(() -> {
            String t = null;
            try { t = pod ? PodcastSource.resolve(u).title : CreateDrafts.youtubeTitle(u); }
            catch (Exception e) { final String m = e.getMessage(); runOnUiThread(() -> { if (!isDestroyed() && pod) { sourceLabel.setText(m); sourceLabel.setTextColor(Sheet.DANGER); } }); }
            final String found = t;
            runOnUiThread(() -> { if (!isDestroyed() && found != null && title.getText().toString().trim().isEmpty() && u.equals(link.getText().toString().trim())) title.setText(found); });
        }, "title").start();
    }
    private String writerChoice;
    private TextView generate;
    private void paintGenerate() { if (generate != null) generate.setAlpha(writerChoice == null ? 0.4f : 1f); }
    private void small(String text) {
        TextView t = new TextView(this); t.setText(text); t.setTextSize(13); t.setTextColor(StudioUi.MUTED);
        t.setTypeface(StudioUi.medium());
        t.setPadding(StudioUi.dp(this, 4), StudioUi.dp(this, 18), 0, StudioUi.dp(this, 8)); layout.addView(t);
    }
    private TextView label(String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(size >= 24 ? StudioUi.TEXT : StudioUi.MUTED);
        if (size >= 24) t.setTypeface(StudioUi.display(this));
        StudioUi.add(layout, t);
        return t;
    }
    private EditText field(String hint, String initial, boolean multi) {
        EditText e = StudioUi.edit(this);
        e.setHint(hint);
        e.setText(initial == null ? "" : initial);
        e.setInputType(InputType.TYPE_CLASS_TEXT | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multi) { e.setMinLines(12); e.setGravity(android.view.Gravity.TOP); }
        else e.setSingleLine(true);
        StudioUi.field(e);
        StudioUi.add(layout, e);
        controls.add(e);
        return e;
    }
    private Spinner spinner(String[] options) {
        StudioUi.Picker s = new StudioUi.Picker(this, null, options);
        StudioUi.add(layout, s.selector);
        layout.addView(s);
        controls.add(s);
        return s;
    }
    private void button(String title, Runnable action) {
        Button b = new Button(this);
        b.setText(title);
        StudioUi.button(b, title.startsWith("Generar documento") || title.startsWith("Guardar en Word"));
        StudioUi.add(layout, b);
        controls.add(b);
        b.setOnClickListener(v -> { if (!working) action.run(); });
    }
    void note(String message) {
        runOnUiThread(() -> { if (!isDestroyed()) progressPanel.show(message); });
    }
    void busy(boolean value) {
        working = value;
        for (View v : controls) v.setEnabled(!value);
        progressPanel.busy(value);
        pauseButton.setVisibility(value ? View.VISIBLE : View.GONE);
        pauseButton.setEnabled(value);
        if (value) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void requestPause() {
        if (!working) return;
        if(ProcessingService.running){ProcessingService.pause(this);pauseButton.setEnabled(false);note("Pausa solicitada; se guardará el avance.");return;}
        pauseRequested.set(true);
        pauseButton.setEnabled(false);
        note("Pausa solicitada: se conserva el avance al terminar la operación actual.");
    }

    private void guardedStatus(String message) {
        if (pauseRequested.get() && !message.contains("de audio procesado")) {
            throw new java.util.concurrent.CancellationException("Pausa solicitada");
        }
        if (!pauseRequested.get()) note(message);
    }

    private void chooseLocal() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, 50);
    }
    private void process(boolean redact) {
        if (working) return;
        String url = link.getText().toString().trim();
        final boolean podcast = PodcastSource.isPodcast(url);
        final boolean youtube = !url.isEmpty() && !podcast;
        final String source;
        try {
            source = podcast ? PodcastSource.localUri(this, url) : youtube ? YouTubeEngine.checkUrl(url) : local == null ? "" : local.toString();
            if (source.isEmpty()) throw new IllegalArgumentException("Selecciona una conferencia.");
        } catch (Exception e) { note(e.getMessage()); return; }
        final int chosenMethod=method.getSelectedItemPosition();
        final String mode = podcast ? "whisper" : chosenMethod == 1 ? "captions" : chosenMethod==2&&youtube?"auto":"whisper";
        if (!youtube && mode.equals("captions")) { note("Para archivo local utiliza Whisper."); return; }
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[model.getSelectedItemPosition()];
        final String kind = output.getSelectedItemPosition() == 1 ? "brief" : output.getSelectedItemPosition() == 2 ? "both" : "full";
        if (title.getText().toString().trim().isEmpty()) { note("Escribe el nombre del proyecto."); title.requestFocus(); return; }
        final String heading = title.getText().toString().trim(), speaker = author.getText().toString(), when = date.getText().toString();
        try{
            saveEdit();
            org.json.JSONObject options=new org.json.JSONObject();
            options.put("kind","word");options.put("url",youtube?source:"");options.put("local",youtube?"":source);
            if(podcast)options.put("podcast",url);
            options.put("method",mode);options.put("model",selected.name());options.put("brief",!kind.equals("full"));if(kind.equals("both"))options.put("wantWord",true);
            options.put("redact",redact);options.put("dictionary",dictionary);options.put("title",heading);
            getSharedPreferences("writing", MODE_PRIVATE).edit().putString("lastAuthor", speaker.trim()).apply();
            options.put("author",speaker);options.put("date",when);options.put("writer",writerChoice==null?"gemini":writerChoice);
            ProjectFolders.ensure(this,source,heading);
            if(ProcessingJob.occupied(this)){
                // Another job is running or waiting: this one goes in line and starts by itself after.
                int place=ProcessingJob.enqueue(this,options);
                Popup.show(this,true,"Quedó en la fila",place==1?"Empieza en cuanto termine la tarea de ahora.":"Va en el lugar "+place+". Empieza cuando terminen las de antes.",
                        "Ir al inicio",this::finish,null,null);
                return;
            }
            ProcessingJob j=ProcessingJob.create(this,options);observedJob=j.id;
            ProcessingService.start(this);
            j.data.put("message","Preparando…");showCard(j,true);
            if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},708);
        }catch(Exception e){note(e.getMessage());}
    }
    // ---------- one clear card while the class is processed in the background ----------
    /** "Hacer otra": the form stays open to put another class in line while one is running. */
    private boolean newWhileBusy;
    private LinearLayout progressCard,cardButtons;private TextView cardTitle,cardStage,cardPercent,cardEta;private ProgressBar cardBar;
    private void buildProgressCard(LinearLayout root){
        progressCard=new LinearLayout(this);progressCard.setOrientation(LinearLayout.VERTICAL);
        progressCard.setBackground(StudioUi.shape(this,StudioUi.SURFACE,0,22));
        int p=StudioUi.dp(this,20);progressCard.setPadding(p,p,p,p);
        cardTitle=new TextView(this);cardTitle.setTextSize(20);cardTitle.setTextColor(StudioUi.TEXT);cardTitle.setTypeface(StudioUi.display(this));progressCard.addView(cardTitle);
        cardStage=new TextView(this);cardStage.setTextSize(14);cardStage.setTextColor(StudioUi.MUTED);cardStage.setPadding(0,StudioUi.dp(this,6),0,0);progressCard.addView(cardStage);
        LinearLayout nums=new LinearLayout(this);nums.setGravity(android.view.Gravity.BOTTOM);nums.setPadding(0,StudioUi.dp(this,22),0,StudioUi.dp(this,10));
        cardPercent=new TextView(this);cardPercent.setTextSize(40);cardPercent.setTextColor(StudioUi.TEXT);cardPercent.setTypeface(StudioUi.display(this));
        nums.addView(cardPercent,new LinearLayout.LayoutParams(0,-2,1));
        cardEta=new TextView(this);cardEta.setTextSize(14);cardEta.setTextColor(StudioUi.MUTED);cardEta.setPadding(0,0,0,StudioUi.dp(this,8));nums.addView(cardEta);
        progressCard.addView(nums);
        cardBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);cardBar.setMax(100);
        cardBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(StudioUi.TRACK));
        progressCard.addView(cardBar,new LinearLayout.LayoutParams(-1,StudioUi.dp(this,6)));
        cardButtons=new LinearLayout(this);cardButtons.setPadding(0,StudioUi.dp(this,22),0,0);progressCard.addView(cardButtons);
        TextView hint=new TextView(this);hint.setTextSize(13);hint.setTextColor(StudioUi.MUTED);hint.setPadding(0,StudioUi.dp(this,14),0,0);
        hint.setText("Puedes salir de la app. Seguirá trabajando en segundo plano.");progressCard.addView(hint);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=StudioUi.dp(this,16);
        root.addView(progressCard,lp);progressCard.setVisibility(View.GONE);
    }
    private TextView cardButton(String text,boolean primary,Runnable action){
        TextView b=new TextView(this);b.setText(text);b.setTextSize(16);b.setGravity(android.view.Gravity.CENTER);
        b.setTypeface(StudioUi.medium());
        b.setTextColor(primary?StudioUi.ON_ACCENT:StudioUi.TEXT);b.setBackground(StudioUi.shape(this,primary?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,26));
        b.setOnClickListener(v->action.run());StudioUi.pressable(b);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,StudioUi.dp(this,52),1);if(cardButtons.getChildCount()>0)lp.leftMargin=StudioUi.dp(this,10);
        cardButtons.addView(b,lp);return b;
    }
    private String cardMode="";private String inlineJob;
    private void showCard(ProcessingJob j,boolean running){
        setupPage.setVisibility(View.GONE);documentPage.setVisibility(View.GONE);progressCard.setVisibility(View.VISIBLE);
        progressPanel.setVisibility(View.GONE);
        String msg=j.data.optString("message"),low=msg.toLowerCase(java.util.Locale.ROOT);
        int pct=j.data.optInt("overallPercent",-1);
        String title=!running?"En pausa":low.contains("bajando")?"Bajando la IA · solo la primera vez":low.contains("abriendo la ia")?"Abriendo la IA del teléfono":low.contains("folleto")?"Preparando el folleto":low.contains("redact")?"Redactando el Word"
            :low.contains("escuchando")||low.contains("transcrib")?"Escuchando la clase":low.contains("descarg")?"Descargando el audio":"Preparando…";
        // You opened the folleto while both are being made: the Word comes first, the folleto is made from it.
        if(running&&j.data.optBoolean("brief")&&!low.contains("folleto")&&briefShown())title="Primero el Word, luego el folleto";
        // Stopped to wait for Gemini, not by him: it says until when.
        boolean waits=!running&&j.data.optLong("wakeAt")>System.currentTimeMillis();if(waits)title="Esperando a Gemini";
        cardTitle.setText(title);
        cardStage.setText(waits?msg+". Puedes cerrar la app.":running?msg.replaceAll("\\s*\\(\\d{1,3}%[^)]*\\)","").replaceAll("\\s*\\d{1,3}\\s*%","").trim():"Lo avanzado está guardado. Reanuda cuando quieras.");
        cardPercent.setText(pct>=0?pct+"%":"…");
        cardEta.setText(running?j.data.optString("eta",""):"");
        cardBar.setIndeterminate(pct<0&&running);
        if(pct>=0)cardBar.setProgress(pct);
        cardBar.setProgressTintList(android.content.res.ColorStateList.valueOf(running?StudioUi.ACCENT:StudioUi.MUTED));
        String mode=running?"run":"pause";
        if(!mode.equals(cardMode)){
            cardMode=mode;cardButtons.removeAllViews();
            if(running){
                cardButton("Pausar",false,()->{ProcessingService.pause(this);cardTitle.setText("Pausando…");cardEta.setText("");
                    cardBar.setProgressTintList(android.content.res.ColorStateList.valueOf(StudioUi.MUTED));});
                cardButton("Hacer otra",false,()->{newWhileBusy=true;hideCard();setupPage.setVisibility(View.VISIBLE);});
                cardButton("Ir al inicio",true,this::finish);
            }else{
                cardButton("Descartar",false,()->new Sheet(this).setTitle("¿Descartar esta tarea?").setMessage("Se detiene por completo. Lo ya transcrito se queda guardado en el proyecto.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Descartar",(d,w)->{try{ProcessingService.cancel(this);}catch(Exception e){note(e.getMessage());}hideCard();progressPanel.clearStopped();}).show());
                cardButton("Reanudar",true,()->{ProcessingService.start(this);cardTitle.setText("Reanudando…");});
            }
        }
    }
    private void hideCard(){
        if(progressCard==null||progressCard.getVisibility()!=View.VISIBLE)return;
        progressCard.setVisibility(View.GONE);cardMode="";if(status.getText().length()>0)progressPanel.setVisibility(View.VISIBLE);
        showDocument(project!=null&&documentPage.getVisibility()==View.VISIBLE);
        if(project==null)setupPage.setVisibility(View.VISIBLE);
    }

    private String finishedSeen="";
    private void refreshBackground(){
        if(isDestroyed())return;
        ProcessingJob j=ProcessingJob.read(this);
        // This Word was finished in the background: the one on the screen is the one before, so it is read again.
        if(j!=null&&"finish".equals(j.data.optString("kind"))&&"done".equals(j.data.optString("state"))&&!j.id.equals(finishedSeen)){
            finishedSeen=j.id;
            if(project!=null&&project.folder.getName().equals(j.data.optString("editorialFolder"))&&!project.state.has("fullEdited"))for(EditorialProject p:EditorialProject.byFolder(this,project.folder.getName()))
                if(!p.state.has("fullEdited")&&!p.text("full").equals(project.text("full"))){
                    boolean same="full".equals(selectedOutput)&&body.getText().toString().equals(project.text("full"));project=p;currentKey=p.key;
                    if(same){body.setText(p.text("full"));showDocument(true);note(j.data.optString("message"));}
                }
        }
        if(j==null||!"word".equals(j.data.optString("kind"))){hideCard();return;}
        // A Word is open: keep showing it. The background job (e.g. the folleto) reports in its own small card.
        boolean docOpen=project!=null&&progressCard.getVisibility()!=View.VISIBLE&&!editedText(project,"full").trim().isEmpty();
        if(ProcessingService.running&&docOpen){
            int pct=j.data.optInt("overallPercent",-1);
            String low=j.data.optString("message").toLowerCase(java.util.Locale.ROOT);
            // What is really happening now (the Word is written before the folleto), how far, and the time left.
            String what=low.contains("folleto")?"Haciendo el folleto":low.contains("redact")?"Redactando el Word":low.contains("escuch")||low.contains("transcrib")?"Escuchando la clase":"Trabajando";
            java.util.regex.Matcher sm=java.util.regex.Pattern.compile("\\((\\d{1,3})%\\)").matcher(j.data.optString("message"));
            String step=sm.find()?" (este paso "+sm.group(1)+"%)":"";
            String eta=j.data.optString("eta","");
            progressPanel.busy(true);progressPanel.show(what+(pct>=0?" · "+pct+"%":"")+step+(eta.isEmpty()?"":" · "+eta),pct);inlineJob=j.id;return;
        }
        if(inlineJob!=null&&!ProcessingService.running){
            progressPanel.busy(false);
            String done=inlineJob;inlineJob=null;
            if(j.id.equals(done)&&"done".equals(j.data.optString("state"))){
                String folder=j.data.optString("editorialFolder");boolean brief=j.data.optBoolean("brief");
                Runnable openBrief=()->{for(EditorialProject p:EditorialProject.byFolder(this,folder)){saveEdit();project=p;currentKey=p.key;selectedOutput="brief";
                        output.setSelection(1);body.setText(editedText(p,"brief"));showDocument(true);break;}};
                Runnable openWord=()->{for(EditorialProject p:EditorialProject.byFolder(this,folder)){saveEdit();project=p;currentKey=p.key;selectedOutput="full";
                        output.setSelection(0);body.setText(editedText(p,"full"));showDocument(true);break;}};
                Popup.show(this,true,brief?"Tu folleto está listo":"Listo",null,brief?"Ver folleto":"Ver",brief?openBrief:openWord,"Ir al inicio",this::finish);
                return;
            }
        }
        if(ProcessingService.running&&newWhileBusy){int pct=j.data.optInt("overallPercent",-1);progressPanel.busy(true);
            progressPanel.show("Hay una tarea en curso"+(pct>=0?" ("+pct+"%)":"")+" · lo que pidas aquí queda en la fila",pct);return;}
        // The folleto open while only the Word is being redone: the folleto is not touched, so it is shown as it is.
        if(ProcessingService.running&&!j.data.optBoolean("brief")&&briefShown()&&project!=null&&!editedText(project,"brief").trim().isEmpty()){
            int pct=j.data.optInt("overallPercent",-1);
            if(documentPage.getVisibility()!=View.VISIBLE){hideCard();body.setText(editedText(project,"brief"));showDocument(true);}
            progressPanel.busy(true);
            progressPanel.show("Se está rehaciendo el Word"+(pct>=0?" · "+pct+"%":"")+" · este folleto no cambia",pct);return;}
        if(ProcessingService.running){showCard(j,true);observedJob=j.id;
            if(ProcessingService.stopping){cardTitle.setText(ProcessingService.cancelAfterStop?"Cancelando…":"Pausando…");cardEta.setText("");}
            return;}
        String st=j.data.optString("state");
        if(j.pending()){
            showCard(j,false);
            // Stopped by an error while you were here: said in the middle of the screen, with the way back.
            if("error".equals(st)&&j.id.equals(observedJob)){observedJob="";
                Popup.show(this,false,"Se detuvo por un error",j.data.optString("message").replace(" · Puedes reanudar desde Inicio.",""),
                        "Reanudar",()->{ProcessingService.start(this);cardTitle.setText("Reanudando…");},"Cerrar",null);}
            return;}
        hideCard();
        if(working)busy(false);
        if(j.id.equals(observedJob)){
            observedJob="";
            String folder=j.data.optString("editorialFolder");
            if(!folder.isEmpty())for(EditorialProject p:EditorialProject.byFolder(this,folder)){
                project=p;currentKey=p.key;selectedOutput=j.data.optBoolean("brief")?"brief":"full";
                body.setText(editedText(p,selectedOutput));showDocument(true);break;
            }
            // Finished: the document opens and a card in the middle says so (the form never stays on screen).
            boolean brief=j.data.optBoolean("brief")&&!j.data.optBoolean("wantWord",true);
            Popup.show(this,true,brief?"Tu folleto está listo":"Tu Word está listo",null,"Ver",null,"Ir al inicio",this::finish);
        }
    }
    /** The Word (or folleto) as it was before each redo; one can be put back. */
    private void showVersions() {
        if (project == null) return;
        String kind = "brief".equals(selectedOutput) ? "brief" : "full";
        org.json.JSONArray versions = project.state.optJSONArray("versions_" + kind);
        if (versions == null || versions.length() == 0) { note("Todavía no hay versiones anteriores: se guardan cada vez que rehaces el " + what() + "."); return; }
        CharSequence[] names = new CharSequence[versions.length()];
        java.text.DateFormat when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        for (int i = 0; i < versions.length(); i++) {
            org.json.JSONObject v = versions.optJSONObject(versions.length() - 1 - i);
            String text = v.optString("text").trim();
            names[i] = when.format(new java.util.Date(v.optLong("when"))) + "\n" + (text.length() > 90 ? text.substring(0, 90) + "…" : text);
        }
        new Sheet(this).setTitle("Versiones anteriores del " + what()).setItems(names, (d, w) -> {
            org.json.JSONObject v = versions.optJSONObject(versions.length() - 1 - w);
            new Sheet(this).setTitle("¿Volver a esta versión?").setMessage("La de ahora también se guarda aquí, por si quieres regresar.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Volver", (x, y) -> {
                        try {
                            String now = editedText(project, kind);
                            if (!now.trim().isEmpty()) versions.put(new org.json.JSONObject().put("when", System.currentTimeMillis()).put("text", now));
                            while (versions.length() > 6) versions.remove(0);
                            project.state.put(kind + "Edited", v.optString("text"));
                            project.save();
                            body.setText(v.optString("text"));
                            note("Listo: volviste a esa versión.");
                        } catch (Exception e) { note("No se pudo: " + e.getMessage()); }
                    }).show();
        }).show();
    }

    private String editedText(EditorialProject p, String kind) {
        String key = kind + "Edited";
        return p.state.has(key) ? p.text(key) : p.text(kind);
    }

    private void openLibrary() {
        saveEdit();
        java.util.List<EditorialProject> entries = EditorialProject.library(this);
        if (entries.isEmpty()) { note("Aún no hay conferencias guardadas."); return; }
        String[] names = new String[entries.size()];
        for (int i = 0; i < names.length; i++) {
            EditorialProject p = entries.get(i);
            String heading = p.text("title").trim();
            names[i] = (heading.isEmpty() ? p.key : heading) + "\n"
                    + (p.state.optBoolean("transcribed") ? "Transcripción lista" : "Transcripción pendiente")
                    + " · " + p.state.optJSONArray("drafts").length() + " secciones redactadas";
        }
        new Sheet(this).setTitle("Biblioteca editorial").setItems(names, (d,i) -> {
            loading = true;
            project = entries.get(i);
            currentKey = project.key;
            boolean fromYoutube = project.state.optBoolean("youtube");
            link.setText(fromYoutube ? project.key : "");
            local = fromYoutube ? null : Uri.parse(project.key);
            sourceLabel.setText(fromYoutube ? "Conferencia de YouTube" : "Archivo local seleccionado");
            method.setSelection(project.text("method").equals("captions") ? 1 : 0);
            model.setSelection(WhisperEngine.Model.valueOf(project.text("model")).ordinal());
            title.setText(project.text("title"));
            author.setText(project.text("author"));
            date.setText(project.text("date"));
            body.setText(editedText(project, selectedOutput));
            loading = false;
            showDocument(project.state.optBoolean("transcribed"));
            note("Conferencia abierta. Continúa la transcripción o redacción cuando quieras.");
        }).show();
    }

    /**
     * Comprobar fidelidad: every part of the class with a mark — ✓ in the document, ring = not used (the folleto
     * summarizes), red = in red because it did not fit. Tapping one opens the screen split in two: how it was written
     * (top) and what was said in the class (bottom).
     */
    private void reviewSections() {
        if (project == null) { note("Abre una conferencia primero."); return; }
        org.json.JSONArray blocks = project.state.optJSONArray("blocks");
        if (blocks == null || blocks.length() == 0) { note("Todavía no hay secciones."); return; }
        boolean brief = briefShown();
        org.json.JSONArray written = project.state.optJSONArray(brief ? "briefs" : "drafts");
        String doc = WordText.marksOff(body.getText().toString());
        String[] docLines = body.getText().toString().split("\\r?\\n");
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        TextView legend = new TextView(this); legend.setTextSize(13); legend.setTextColor(StudioUi.MUTED);
        legend.setText("✓ la mayor parte está en el " + what() + " · vacío: casi no se usó · rojo: no cupo. El % dice cuánto de esa parte quedó. Toca una para comparar.");
        legend.setPadding(0, 0, 0, StudioUi.dp(this, 10));
        list.addView(legend);
        // How the last check went: what was put back, if it could not finish, and sentences the class never said.
        org.json.JSONObject rv = project.state.optJSONObject("review" + what());
        StringBuilder say = new StringBuilder();
        if (project.state.has("cut" + what())) say.append("Atención: Gemini cortó la redacción antes del final. Conviene rehacer el ").append(what()).append(".\n");
        if (rv != null) {
            if (rv.has("verified") && !rv.optBoolean("verified"))
                say.append("Word pendiente de revisión editorial. No se considera comprobado.\n");
            if (rv.optInt("unread") > 0) say.append(rv.optInt("unread") == 1 ? "1 sección no se pudo comparar con el audio.\n" : rv.optInt("unread") + " secciones no se pudieron comparar con el audio.\n");
            if (rv.optInt("unpolished") > 0) say.append(rv.optInt("unpolished") == 1 ? "1 sección quedó sin pulir.\n" : rv.optInt("unpolished") + " secciones quedaron sin pulir.\n");
            org.json.JSONArray missing = rv.optJSONArray("missing"), doubts = rv.optJSONArray("doubts");
            if (missing != null && missing.length() > 0) {
                say.append("\nPosibles enseñanzas omitidas:\n");
                for (int k = 0; k < missing.length(); k++) {
                    org.json.JSONObject item = missing.optJSONObject(k);
                    if (item != null) say.append(item.optString("time")).append(": ").append(item.optString("reason"))
                            .append("\n").append(item.optString("source")).append("\n");
                }
            }
            org.json.JSONArray places = rv.optJSONArray("wrongSources");
            if (places != null && places.length() > 0) { say.append("\nLugares citados que no existen (revísalos):\n"); for (int k = 0; k < places.length(); k++) say.append(places.optString(k)).append("\n"); }
            org.json.JSONArray gone = rv.optJSONArray("unsaid");
            if (gone != null && gone.length() > 0) { say.append("\nLugares que quité: el Rab no los dijo y no se pudieron comprobar:\n"); for (int k = 0; k < gone.length(); k++) say.append(gone.optString(k)).append("\n"); }
            org.json.JSONArray quotes = rv.optJSONArray("quotes");
            if (quotes != null && quotes.length() > 0) {
                say.append("\nCitas que no parecen decir lo que dice el Pasuk (compáralas):\n");
                for (int k = 0; k < quotes.length(); k++) { org.json.JSONObject q = quotes.optJSONObject(k); if (q != null) say.append(q.optString("place")).append(": \"").append(q.optString("quote")).append("\"\n").append(q.optString("pasuk")).append("\n"); }
            }
            if (doubts != null && doubts.length() > 0) {
                say.append("\nDudas editoriales:\n");
                for (int k = 0; k < doubts.length(); k++) {
                    org.json.JSONObject item = doubts.optJSONObject(k);
                    if (item != null) say.append(item.optString("time")).append(": ").append(item.optString("reason"))
                            .append("\n").append(item.optString("paragraph").replaceFirst("^!! ", "")).append("\n");
                }
            }
            if (!rv.optBoolean("complete", true)) say.append("Atención: la revisión de enseñanzas no se completó: puede faltar algo.\n");
            int added = rv.optInt("added"), dropped = rv.optInt("dropped");
            if (added > 0) say.append("Se agregaron ").append(added).append(added == 1 ? " parte que faltaba.\n" : " partes que faltaban.\n");
            if (dropped > 0) say.append(dropped).append(dropped == 1 ? " propuesta no se agregó: no coincidía con la clase.\n" : " propuestas no se agregaron: no coincidían con la clase.\n");
            org.json.JSONArray inv = rv.optJSONArray("invented");
            if (inv != null && inv.length() > 0) {
                say.append("Frases que la clase no dijo (revísalas):");
                for (int k = 0; k < inv.length(); k++) say.append("\n• ").append(inv.optString(k));
                say.append("\n");
            }
        }
        if (say.length() > 0) {
            TextView rvText = new TextView(this); rvText.setTextSize(14); rvText.setTextColor(StudioUi.TEXT);
            rvText.setText(say.toString().trim()); rvText.setTextIsSelectable(true);
            rvText.setBackground(StudioUi.shape(this, StudioUi.SURFACE_HI, 0, 12));
            rvText.setPadding(StudioUi.dp(this, 12), StudioUi.dp(this, 10), StudioUi.dp(this, 12), StudioUi.dp(this, 10));
            LinearLayout.LayoutParams rvp = new LinearLayout.LayoutParams(-1, -2); rvp.bottomMargin = StudioUi.dp(this, 12);
            list.addView(rvText, rvp);
        }
        // A document written in one go (Gemini) keeps no text per part: each paragraph of the document is matched to
        // the part of the class whose words it shares most.
        Object[] cov = coverage(blocks, docLines);
        double[] cover = (double[]) cov[0];
        String[] matched = (String[]) cov[1];
        for (int i = 0; i < blocks.length(); i++) {
            org.json.JSONObject b = blocks.optJSONObject(i);
            String piece = written == null ? "" : written.optString(i, "");
            String probe = probe(piece);
            int state = 0; // 0 not used, 1 in, 2 red
            String inDoc = "";
            if (probe.isEmpty()) {
                // Most of what this part says is in the document: ✓ (red when it sits in a part that did not fit).
                if (cover[i] >= .3) state = matched[i] != null && matched[i].startsWith("!! ") ? 2 : 1;
                if (matched[i] != null) inDoc = matched[i].replaceFirst("^!! ", "");
            } else if (!probe.isEmpty() && doc.contains(probe)) {
                state = 1;
                for (String l : docLines) if (WordText.marksOff(l).contains(probe)) { if (l.trim().startsWith("!! ")) state = 2; break; }
                inDoc = paragraphsOf(docLines, probe);
            }
            String head = headingOf(piece);
            LinearLayout row = new LinearLayout(this); row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(StudioUi.dp(this, 4), StudioUi.dp(this, 10), StudioUi.dp(this, 4), StudioUi.dp(this, 10));
            View mark = new View(this);
            if (state == 2) mark.setBackground(StudioUi.shape(this, StudioUi.ALERT, 0, 12)); else StudioUi.mark(mark, state == 1);
            row.addView(mark, new LinearLayout.LayoutParams(StudioUi.dp(this, 22), StudioUi.dp(this, 22)));
            TextView t = new TextView(this); t.setTextSize(15); t.setTextColor(StudioUi.TEXT);
            // What the part is about (its first words) and how much of it is in the document, so the list says something.
            String about = head.isEmpty() ? gist(b.optString("raw")) : head;
            String amount = probe.isEmpty() ? " · " + Math.round(cover[i] * 100) + "%" : "";
            android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder(clock(b.optDouble("start")) + " – " + clock(b.optDouble("end")) + amount);
            if (!about.isEmpty()) {
                int from = line.length();
                line.append("\n").append(about);
                line.setSpan(new android.text.style.ForegroundColorSpan(StudioUi.MUTED), from, line.length(), 0);
                line.setSpan(new android.text.style.RelativeSizeSpan(.87f), from, line.length(), 0);
            }
            t.setText(line);
            t.setPadding(StudioUi.dp(this, 12), 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            final String writtenText = inDoc, said = b.optString("raw");
            final String when = clock(b.optDouble("start")) + " – " + clock(b.optDouble("end"));
            final int st = state;
            row.setOnClickListener(v -> compare(when, writtenText, said, st));
            StudioUi.pressable(row);
            list.addView(row);
        }
        ScrollView sc = new ScrollView(this); sc.addView(list);
        new Sheet(this).setTitle("Comprobar fidelidad").setView(sc).setPositiveButton("Cerrar", null).show();
    }

    /** Pantalla dividida: arriba cómo quedó, abajo lo que se dijo. */
    private void compare(String when, String written, String said, int state) {
        android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setBackgroundColor(StudioUi.BG);
        int p = StudioUi.dp(this, 16);
        box.setPadding(p, StudioUi.dp(this, 20), p, p);
        LinearLayout top = new LinearLayout(this); top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(StudioUi.back(this, "Fidelidad", d::dismiss), new LinearLayout.LayoutParams(0, -2, 1));
        TextView w = new TextView(this); w.setText(when); w.setTextSize(14); w.setTextColor(StudioUi.MUTED); top.addView(w);
        box.addView(top);
        box.addView(half("Cómo quedó en el " + what(), written.isEmpty() ? "Esta parte no se usó en el " + what() + "." : written, state == 2), new LinearLayout.LayoutParams(-1, 0, 1));
        box.addView(half("Lo que se dijo en la clase", said, false), new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(box);
        d.show();
    }

    private View half(String title, String text, boolean red) {
        LinearLayout h = new LinearLayout(this); h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(0, StudioUi.dp(this, 14), 0, 0);
        TextView t = new TextView(this); t.setText(title); t.setTextSize(16); t.setTextColor(StudioUi.TEXT);
        t.setTypeface(StudioUi.medium());
        t.setPadding(StudioUi.dp(this, 4), 0, 0, StudioUi.dp(this, 8));
        h.addView(t);
        TextView body = new TextView(this); body.setText(text); body.setTextIsSelectable(true); body.setTextSize(16);
        body.setTextColor(red ? 0xffc00000 : StudioUi.TEXT); body.setLineSpacing(0, 1.25f);
        int p = StudioUi.dp(this, 14); body.setPadding(p, p, p, p);
        ScrollView sc = new ScrollView(this);
        sc.setBackground(StudioUi.shape(this, StudioUi.SURFACE, StudioUi.BORDER, 16));
        sc.addView(body);
        h.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        return h;
    }

    /** A recognizable slice of a written part, to find it in the document even after small edits. */
    /**
     * For each part of the class: how much of what it says made it into the document (0..1) and the document's
     * paragraphs that carry it. A document written in one go (Gemini) rewrites freely, so the test is not exact
     * sentences but the part's own words (the ones that only it uses: names, terms, the key nouns), looked for in the
     * whole document with their endings ignored.
     */
    private static Object[] coverage(org.json.JSONArray blocks, String[] docLines) {
        int n = blocks.length();
        double[] cover = new double[n];
        String[] text = new String[n];
        java.util.List<java.util.Set<String>> said = new java.util.ArrayList<>();
        java.util.Map<String, Integer> df = new java.util.HashMap<>();
        for (int i = 0; i < n; i++) {
            java.util.Set<String> w = stems(blocks.optJSONObject(i) == null ? "" : blocks.optJSONObject(i).optString("raw"));
            said.add(w);
            for (String x : w) df.merge(x, 1, Integer::sum);
        }
        java.util.List<String> paras = new java.util.ArrayList<>();
        java.util.List<java.util.Set<String>> pstems = new java.util.ArrayList<>();
        java.util.Set<String> all = new java.util.HashSet<>();
        for (String line : docLines) {
            String l = line.trim();
            if (l.isEmpty() || WordText.heading(l) != null) continue;
            java.util.Set<String> st = stems(WordText.marksOff(l.replaceFirst("^!! ", "")));
            paras.add(l); pstems.add(st); all.addAll(st);
        }
        int rare = Math.max(2, n / 8);
        for (int i = 0; i < n; i++) {
            java.util.List<String> key = new java.util.ArrayList<>();
            for (String x : said.get(i)) if (df.get(x) <= rare) key.add(x);
            if (key.size() < 6) key = new java.util.ArrayList<>(said.get(i));
            if (key.isEmpty()) continue;
            int hit = 0;
            for (String x : key) if (all.contains(x)) hit++;
            cover[i] = hit / (double) key.size();
            // The paragraphs that carry most of this part's words (up to three, in the document's order).
            int[] score = new int[paras.size()];
            for (int p = 0; p < paras.size(); p++) for (String x : key) if (pstems.get(p).contains(x)) score[p]++;
            java.util.List<Integer> order = new java.util.ArrayList<>();
            for (int p = 0; p < paras.size(); p++) if (score[p] >= 2) order.add(p);
            order.sort((a, b) -> score[b] - score[a]);
            if (order.size() > 3) order = order.subList(0, 3);
            java.util.Collections.sort(order);
            StringBuilder b = new StringBuilder();
            boolean red = false;
            for (int p : order) { String l = paras.get(p); red |= l.startsWith("!! "); if (b.length() > 0) b.append("\n\n"); b.append(WordText.marksOff(l.replaceFirst("^!! ", ""))); }
            if (b.length() > 0) text[i] = (red ? "!! " : "") + b;
        }
        return new Object[]{cover, text};
    }
    /** Words of 5+ letters, without accents, cut to their first 6 letters (so "enseñanza" and "enseñanzas" match). */
    private static java.util.Set<String> stems(String raw) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String x : words(raw)) out.add(x.length() > 6 ? x.substring(0, 6) : x);
        return out;
    }
    /** What a part of the class is about, in a few of its own words. */
    private static String gist(String raw) {
        String t = raw.replaceAll("\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]", " ").replaceAll("\\s+", " ").trim();
        String[] w = t.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length && i < 9; i++) { if (b.length() > 0) b.append(' '); b.append(w[i]); }
        return b.length() == 0 ? "" : b + (w.length > 9 ? "…" : "");
    }
    /** The meaningful words of a text (no accents, no short words). */
    private static java.util.Set<String> words(String text) {
        java.util.Set<String> w = new java.util.HashSet<>();
        String plain = java.text.Normalizer.normalize(text.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String x : plain.split("[^a-z0-9ñ]+")) if (x.length() >= 5) w.add(x);
        return w;
    }

    private static String probe(String piece) {
        for (String l : piece.split("\\r?\\n")) {
            String x = WordText.marksOff(l.trim().replaceFirst("^!! ", ""));
            if (x.isEmpty() || x.startsWith("#")) continue;
            return x.length() > 60 ? x.substring(0, 60) : x;
        }
        return "";
    }

    private static String headingOf(String piece) {
        for (String l : piece.split("\\r?\\n")) { String h = WordText.heading(l.trim()); if (h != null) return h; }
        return "";
    }

    /** The document's paragraphs of this part: from its heading (or first paragraph) to the next heading. */
    private static String paragraphsOf(String[] lines, String probe) {
        int at = -1;
        for (int i = 0; i < lines.length; i++) if (WordText.marksOff(lines[i]).contains(probe)) { at = i; break; }
        if (at < 0) return "";
        // Its heading, if it is right above (blank lines between are fine).
        int from = at, k = at - 1;
        while (k >= 0 && lines[k].trim().isEmpty()) k--;
        if (k >= 0 && WordText.heading(lines[k].trim()) != null) from = k;
        StringBuilder out = new StringBuilder();
        for (int i = from; i < lines.length; i++) {
            String l = lines[i].trim();
            if (i > at && WordText.heading(l) != null) break;
            if (l.isEmpty()) continue;
            String h = WordText.heading(l);
            if (out.length() > 0) out.append("\n\n");
            out.append(h != null ? h.toUpperCase(java.util.Locale.ROOT) : WordText.marksOff(l.replaceFirst("^!! ", "")));
        }
        return out.toString();
    }

    private static String clock(double seconds) {
        long s = (long) seconds;
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /**
     * What he corrected in the Word, paragraph by paragraph ("así no → así sí"): learned for the next Words and
     * translations. Only real rewrites (similar paragraphs that changed), not moved or deleted blocks.
     */
    private void learnEdits(String before, String after) {
        if (before == null || after == null || before.equals(after)) return;
        java.util.Set<String> was = new java.util.HashSet<>(java.util.Arrays.asList(before.split("\\n\\s*\\n|\\n")));
        String[] old = before.split("\\n\\s*\\n|\\n"), now = after.split("\\n\\s*\\n|\\n");
        int learned = 0;
        for (String p : now) {
            String n = ParaFormat.of(p).text.trim();
            if (n.length() < 60 || was.contains(p)) continue;
            String best = null; double score = 0;
            java.util.Set<String> w = new java.util.HashSet<>(java.util.Arrays.asList(n.toLowerCase().split("\\W+")));
            for (String o : old) {
                String ot = ParaFormat.of(o).text.trim(); if (ot.length() < 60) continue;
                int common = 0; String[] ow = ot.toLowerCase().split("\\W+");
                for (String x : ow) if (w.contains(x)) common++;
                double s = common / (double) Math.max(ow.length, w.size());
                if (s > score) { score = s; best = ot; }
            }
            if (best != null && score > 0.5 && !best.equals(n) && learned < 20) { BookTranslation.learnCorrection(this, best, n); learned++; }
        }
    }
    void saveEdit() {
        if (project == null || body == null || loading || working) return;
        try {
            String value = body.getText().toString();
            learnEdits(editedText(project, selectedOutput), value);
            if ((!value.isEmpty() && !value.equals(project.text(selectedOutput))) || project.state.has(selectedOutput + "Edited")) {
                project.state.put(selectedOutput + "Edited", value);
            }
            project.state.put("title", title.getText().toString());
            project.state.put("author", author.getText().toString());
            project.state.put("date", date.getText().toString());
            project.save();
        } catch (Exception e) { note("No se pudo guardar: " + e.getMessage()); }
    }
    private void sendToClips() {
        if (project == null || !project.state.optBoolean("transcribed")) {
            note("Primero completa la transcripción.");
            return;
        }
        saveEdit();
        Intent result = new Intent();
        if(project.state.optBoolean("youtube"))result.putExtra("clipUrl",project.key);
        else result.putExtra("clipLocal",Uri.parse(project.key));
        // Opened from a project (not "for a result"): the answer went nowhere and nothing happened. Now it goes to Inicio.
        if (getCallingActivity() == null) {
            result.setClass(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(result);
        } else setResult(RESULT_OK, result);
        finish();
    }

    // ---------- Guardar o abrir · Rehacer · Eliminar ----------
    boolean briefShown() { return "brief".equals(selectedOutput); }
    String what() { return briefShown() ? "folleto" : "Word"; }

    void saveOrOpen() {
        if (body.getText().toString().trim().isEmpty()) { note("No hay documento todavía."); return; }
        int reds = redLines().size();
        if (!briefShown() && reds > 0) {
            new Sheet(this).setTitle("Word con dudas editoriales")
                    .setMessage("Los fragmentos en rojo se conservarán para revisión; no se convertirán automáticamente en texto aprobado.")
                    .setPositiveButton("Guardar en rojo", (d,w) -> saveOrOpenChoice())
                    .setNegativeButton("Revisar", (d,w) -> reviewSections()).show();
            return;
        }
        if (reds > 0) {
            new Sheet(this).setTitle(reds == 1 ? "Queda 1 parte en rojo" : "Quedan " + reds + " partes en rojo")
                    .setMessage("¿Qué hago con ellas antes de guardar?")
                    .setItems(new CharSequence[]{"Dejarlas (en negro)", "Quitarlas", "Guardar así, en rojo, para revisarlas después"}, (d, w) -> {
                        if (w < 2) {
                            String[] now = body.getText().toString().split("\\r?\\n", -1);
                            for (int i = 0; i < now.length; i++) if (now[i].trim().startsWith("!! ")) now[i] = w == 0 ? now[i].trim().substring(3) : "";
                            setBodyLines(now);
                        }
                        saveOrOpenChoice();
                    }).show();
            return;
        }
        saveOrOpenChoice();
    }

    private void saveOrOpenChoice() {
        new Sheet(this).setTitle("Guardar o abrir").setItems(new CharSequence[]{"Guardar en el teléfono (Word)", "Abrir en Google Docs"}, (d, w) -> {
            if (w == 0) export(); else openInDocs();
        }).show();
    }

    void redoMenu() {
        if (project == null) return;
        if (!project.state.optBoolean("transcribed")) { note("Primero tiene que terminar la transcripción."); return; }
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int[] what = {0}; Sheet[] sheet = {null}; TextView[] go = {null};
        box.addView(ReaderKit.answers(this, new String[][]{{"Suena mal", "Dice lo que se dijo, pero está seco o cortado. Se pule con tu estilo."}, {"Está mal o incompleto", !project.hearsAgain() ? "Se escribe otra vez a partir de la clase. No se transcribe de nuevo." : "Se vuelve a oír la clase y se escribe otra vez. Si hoy ya no hay Gemini gratis, espera solo a que vuelva."}}, 0,
                k -> { what[0] = k; go[0].setText(k == 0 ? "Pulir el " + what() : "Escribirlo otra vez"); }));
        go[0] = ReaderKit.pill(this, "Pulir el " + what(), true, () -> {
            sheet[0].dismiss(); if (what[0] == 0) { polish(); return; }
            // What to redo, asked in the middle of the screen.
            Popup.show(this, true, "¿Qué rehago?", "El folleto se escribe a partir del Word.", "Word y folleto", this::askPagesThenBoth, briefShown() ? "Solo el folleto" : "Solo el Word", () -> redo(null, null, -1));
        });
        box.addView(go[0], ReaderKit.wide(this, 54, 16));
        box.addView(ReaderKit.pill(this, "Escribirlo con otros ajustes", false, () -> { sheet[0].dismiss(); redoSettings(); }), ReaderKit.wide(this, 48, 10));
        sheet[0] = new Sheet(this).setTitle("¿Qué le falta?").setView(box); sheet[0].show();
    }

    /** "Suena mal": only the writing changes, paragraph by paragraph; the version there was goes to Versiones anteriores. */
    private void polish() {
        String key = GeminiWriter.key(this); if (key.isEmpty()) { note("Para pulirlo, pon tu clave de Gemini en Ajustes."); return; }
        if (!"es".equals(project.language())) { note("Por ahora solo se pule en español."); return; }
        saveEdit(); String was = body.getText().toString(), kind = selectedOutput; EditorialProject p = project; boolean limit = briefShown() && design().maxPages > 0; Context app = getApplicationContext();
        busy(true); pauseButton.setVisibility(View.GONE); note("Puliendo el " + what() + "…");
        new Thread(() -> {
            String[] one = {was}; String problem = null; int n = 0;
            try { n = BookTranslation.lastHand(app, key, one, "", p.transcript(), p.spelling(), "", limit, this::note, "del " + (kind.equals("brief") ? "folleto" : "Word")); }
            catch (Exception ex) { String m = String.valueOf(ex.getMessage()); problem = m.startsWith(GeminiWriter.DAILY) ? "Se acabó el Gemini gratis de hoy. Vuelve a las 2:05." : m; }
            // Gemini filled up halfway: the paragraphs already polished are good and stay.
            String half = null;
            if (problem != null && !one[0].equals(was)) { half = problem; problem = null; String[] x = was.split("\n", -1), y = one[0].split("\n", -1); for (int k = 0; k < Math.min(x.length, y.length); k++) if (!x[k].equals(y[k])) n++; }
            int changed = n; String why = problem, stopped = half;
            if (changed > 0 && why == null) try {
                p.keepVersion(kind, was); p.state.put(kind + "Edited", one[0]); org.json.JSONObject rv = p.state.optJSONObject("reviewWord"); if (rv != null && stopped == null && !kind.equals("brief")) rv.remove("unpolished"); p.save(); } catch (Exception ex) { why = "No se pudo guardar: " + ex.getMessage(); }
            String end = why;
            runOnUiThread(() -> {
                if (isDestroyed()) return; busy(false);
                if (end != null) { note("No se pudo pulir. " + end); return; }
                if (changed == 0) { note("No hubo cambios: ningún párrafo nuevo conservaba todo lo que dice el tuyo."); return; }
                if (project == p && selectedOutput.equals(kind)) body.setText(one[0]);
                note("Listo: " + changed + (changed == 1 ? " párrafo pulido." : " párrafos pulidos.") + " El de antes está en Más, Versiones anteriores." + (stopped == null ? "" : " Falta el resto: " + stopped));
            });
        }, "pulir-word").start();
    }

    /** "Word y folleto": the folleto's page limit is asked first (it was missing on this path). */
    private void askPagesThenBoth() {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        final String designId = design().id;
        final int[] pages = {BookletDesign.load(this, designId).maxPages};
        StudioUi.pages(box, "Hojas del folleto", pages[0], v -> pages[0] = v);
        new Sheet(this).setTitle("Word y folleto").setView(box).setNegativeButton("Cancelar", null)
                .setPositiveButton("Rehacer", (d, w) -> {
                    BookletDesign.Design ds = BookletDesign.load(this, designId);
                    if (ds.maxPages != pages[0]) { ds.maxPages = pages[0]; BookletDesign.save(this, ds); }
                    redoBoth = true; redo(null, designId, pages[0]);
                }).show();
    }

    /** Different settings before writing again: what to redo, who writes, folleto design and page limit. */
    void redoSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final String[] target = {briefShown() ? "brief" : "full"};
        final String[] writer = {project.state.optString("writerChoice", "gemini")};
        final String[] designId = {design().id};
        final int[] pages = {BookletDesign.load(this, designId[0]).maxPages};
        LinearLayout card = StudioUi.section(box, null, null);
        StudioUi.choice(card, "Qué rehacer", null, new String[]{"Folleto", "Word completo", "Ambos"}, target[0].equals("brief") ? 0 : 1, i -> target[0] = i == 0 ? "brief" : i == 1 ? "full" : "both");
        StudioUi.choice(card, "Quién escribe", null, new String[]{"Gemini", "IA del teléfono"}, writer[0].equals("phone") ? 1 : 0, i -> writer[0] = i == 1 ? "phone" : "gemini");
        java.util.List<String[]> all = BookletDesign.list(this);
        String[] names = new String[all.size()];
        int chosen = 0;
        for (int i = 0; i < all.size(); i++) { names[i] = all.get(i)[1]; if (all.get(i)[0].equals(designId[0])) chosen = i; }
        if (names.length > 1) StudioUi.choice(card, "Diseño del folleto", null, names, chosen, i -> designId[0] = all.get(i)[0]);
        StudioUi.pages(card, "Hojas del folleto", pages[0], v -> pages[0] = v);
        ScrollView sc = new ScrollView(this); sc.addView(box);
        new Sheet(this).setTitle("Rehacer con otros ajustes").setView(sc).setNegativeButton("Cancelar", null)
                .setPositiveButton("Rehacer", (d, w) -> {
                    // The page limit belongs to the design: saved there, so the next folletos use it too.
                    BookletDesign.Design ds = BookletDesign.load(this, designId[0]);
                    if (ds.maxPages != pages[0]) { ds.maxPages = pages[0]; BookletDesign.save(this, ds); }
                    if (target[0].equals("both")) redoBoth = true; else selectedOutput = target[0];
                    redo(writer[0], designId[0], pages[0]);
                }).show();
    }

    /** Clears the chosen text (and its edits) and writes it again from the saved transcription. */
    /** "Ambos": the Word and the folleto are written again together. */
    private boolean redoBoth;
    /** The transcription repeats itself: the same sentences in several parts (a loop, not the class). */
    private static boolean repeats(org.json.JSONArray blocks) {
        if (blocks == null || blocks.length() < 4) return false;
        java.util.Map<String, Integer> count = new java.util.HashMap<>();
        int lines = 0, dup = 0;
        for (int i = 0; i < blocks.length(); i++) {
            org.json.JSONObject b = blocks.optJSONObject(i);
            if (b == null) continue;
            for (String l : b.optString("raw").split("\\r?\\n")) {
                String n = l.replaceAll("\\[[^\\]]*\\]", "").toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                if (n.length() < 25) continue;
                lines++;
                if (count.merge(n, 1, Integer::sum) > 1) dup++;
            }
        }
        return lines > 0 && dup > Math.max(3, lines / 12);
    }
    private void redo(String writer, String designId, int pages) {
        final boolean both = redoBoth; redoBoth = false;
        // A transcription with repeated stretches (Gemini looping) is not reused: the class is listened to again.
        final boolean again = repeats(project.state.optJSONArray("blocks"));
        try {
            saveEdit();
            if (!History.keep(this, getFilesDir(), "editorial/" + project.folder.getName() + "/project.json", "rehacer"))
                throw new java.io.IOException("No se pudo respaldar el documento anterior. No se modificó.");
            // The class is listened to again: the old transcription (with its repeated stretches) goes.
            if (again) { project.state.put("blocks", new org.json.JSONArray()); project.state.put("transcribed", false); project.state.remove("transcriber"); project.state.remove("parts"); project.state.remove("phoneHeard"); project.state.remove("secondEar"); project.state.remove("lastEar"); project.state.remove("passages"); project.state.remove("passagesRead"); project.state.remove("ear2"); project.state.remove("ear3"); project.state.remove("patched"); project.state.remove("crossChecked"); project.state.remove("unheard"); }
            else if (project.state.optString("secondEar").startsWith("no") || project.state.has("lastEar") && !"ok".equals(project.state.optString("lastEar"))) { project.state.remove("secondEar"); project.state.remove("lastEar"); project.state.remove("passages"); project.state.remove("passagesRead"); project.state.remove("earRests"); } // it could not be heard again whole that day: now it may
            boolean brief = both || briefShown();
            if (brief && !both) { project.state.put("brief", ""); project.state.put("briefs", new org.json.JSONArray()); project.state.remove("briefEdited"); }
            else {
                project.state.put("full", ""); project.state.put("drafts", new org.json.JSONArray()); project.state.remove("fullEdited"); project.state.remove("later");
                project.state.remove("editorialProtocol"); project.state.remove("reviewWord"); project.state.remove("cutWord"); project.state.remove("editorialWork");
                // Only "Ambos" redoes the folleto too; redoing the Word alone keeps the folleto you have.
                if (both) { project.state.put("brief", ""); project.state.put("briefs", new org.json.JSONArray()); project.state.remove("briefEdited"); }
            }
            if (writer != null) project.state.put("writerChoice", writer);
            if (designId != null) project.state.put("design", designId);
            project.save();
            org.json.JSONObject options = new org.json.JSONObject();
            boolean yt = project.state.optBoolean("youtube");
            options.put("kind", "word"); options.put("url", yt ? project.key : ""); options.put("local", yt ? "" : project.key);
            options.put("method", project.state.optString("method", "whisper")); options.put("model", project.state.optString("model", "BASE"));
            options.put("brief", brief); options.put("redact", true);
            if (both) options.put("wantWord", true); options.put("dictionary", project.state.optString("dictionary"));
            options.put("title", title.getText().toString().trim().isEmpty() ? "Conferencia" : title.getText().toString().trim());
            options.put("author", author.getText().toString()); options.put("date", date.getText().toString());
            options.put("writer", project.state.optString("writerChoice", "gemini"));
            if (!project.state.optString("design").isEmpty()) options.put("design", project.state.optString("design"));
            if (ProcessingJob.occupied(this)) {
                int place = ProcessingJob.enqueue(this, options);
                // Nothing to show here meanwhile: back to the project; the mini bar shows the line.
                Popup.show(this, true, "Quedó en la fila", (place == 1 ? "Se rehace en cuanto termine la tarea de ahora." : "Va en el lugar " + place + ".")
                        + " Lo ves en la barra de abajo.", "Entendido", this::finish, null, null);
                return;
            }
            ProcessingJob j = ProcessingJob.create(this, options); observedJob = j.id;
            ProcessingService.start(this);
            body.setText("");
            j.data.put("message", "Rehaciendo el " + what() + "…"); showCard(j, true);
        } catch (Exception e) { note(e.getMessage()); }
    }

    /** Deletes what is on screen: this Word or this folleto. (The whole project is deleted from the project's menu.) */
    private void deleteMenu() {
        if (project == null) return;
        String output = briefShown() ? "brief" : "full";
        new Sheet(this).setTitle("¿Eliminar el " + what() + "?")
                .setMessage("Se borra solo el " + what() + ". La clase transcrita se queda: puedes volver a hacerlo cuando quieras.")
                .setNegativeButton("Cancelar", null).setPositiveButton("Eliminar", (x, y) -> {
                    try {
                        project.clearOutput(output);
                        body.setText("");
                        Snack.show(this, briefShown() ? "Folleto eliminado" : "Word eliminado", null, null);
                        finish();
                    } catch (Exception e) { note(e.getMessage()); }
                }).show();
    }

    private static void deleteRecursively(java.io.File f) {
        java.io.File[] in = f.listFiles();
        if (in != null) for (java.io.File x : in) deleteRecursively(x);
        f.delete();
    }

    private void showTranscript() {
        if (project == null) { note("Primero transcribe o reabre la conferencia."); return; }
        try {
            TextView t = new TextView(this);
            t.setText(project.transcript());
            t.setTextIsSelectable(true);
            t.setTextColor(StudioUi.TEXT); t.setTextSize(15); t.setLineSpacing(0, 1.2f);
            t.setPadding(20, 12, 20, 12);
            ScrollView s = new ScrollView(this);
            s.addView(t);
            new Sheet(this).setTitle("Fuente original · sin edición").setView(s)
                    .setPositiveButton("Cerrar", null).show();
        } catch (Exception e) { note(e.getMessage()); }
    }
    private String exportBody = "";
    private boolean exportBooklet, exportEditorial;
    private String exportTitle;
    private void export() {
        if (body.getText().toString().trim().isEmpty()) { note("No hay borrador editorial."); return; }
        if (title.getText().toString().trim().isEmpty()) title.setText("Conferencia");
        saveEdit();
        exportBody = body.getText().toString();
        exportBooklet = selectedOutput.equals("brief");
        exportEditorial = !exportBooklet && project != null && project.state.optInt("editorialProtocol") == 1;
        exportTitle = title.getText().toString();
        createWord();
    }
    /** The folleto design chosen for this class (or the one in use). */
    private BookletDesign.Design design() {
        return BookletDesign.load(this, project == null ? "" : project.state.optString("design"));
    }
    /** Pick which saved design this class's folleto uses. */
    private void chooseDesign() {
        if (project == null) return;
        java.util.List<String[]> all = BookletDesign.list(this);
        String now = design().id;
        CharSequence[] items = new CharSequence[all.size() + 1];
        int chosen = 0;
        for (int i = 0; i < all.size(); i++) { items[i] = all.get(i)[1]; if (all.get(i)[0].equals(now)) chosen = i; }
        items[all.size()] = "Editar diseños…";
        new Sheet(this).setTitle("Diseño del folleto").setChoices(all.size(), chosen).setItems(items, (d, w) -> {
            if (w == all.size()) { BookletEditor.open(this); return; }
            try { project.state.put("design", all.get(w)[0]); project.save(); } catch (Exception ignored) { }
            paintDesignRow();
        }).show();
    }
    private TextView designRowText;
    private void paintDesignRow() {
        if (designRowText == null) return;
        boolean brief = selectedOutput.equals("brief");
        ((View) designRowText.getParent()).setVisibility(brief && BookletDesign.list(this).size() > 0 ? View.VISIBLE : View.GONE);
        designRowText.setText(design().name);
    }
    private void openInDocs() {
        if (body.getText().toString().trim().isEmpty()) { note("No hay documento todavía."); return; }
        saveEdit();
        try {
            boolean brief = selectedOutput.equals("brief");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            String t = title.getText().toString().trim().isEmpty() ? "Conferencia" : title.getText().toString().trim();
            EditorialDocx.write(out, t, author.getText().toString(), date.getText().toString(), body.getText().toString(), brief,
                    brief ? design() : null, !brief && project != null && project.state.optInt("editorialProtocol") == 1);
            progressPanel.show("Subiendo a Google Docs…");
            GoogleDocs.open(this, t, out.toByteArray(), error -> {
                if (isDestroyed()) return;
                if (error == null) progressPanel.show("Abierto en Google Docs. Queda guardado en tu Drive.");
                else progressPanel.show(error);
            });
        } catch (Exception e) { note("No se pudo preparar el documento."); }
    }
    private void exportSource() {
        if (project == null) { note("Primero transcribe la conferencia."); return; }
        try {
            exportBody = project.transcript();
            exportBooklet = false;
            exportEditorial = false;
            exportTitle = "Transcripción original · " + title.getText().toString();
            createWord();
        } catch (Exception e) { note(e.getMessage()); }
    }
    private void createWord() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        i.putExtra(Intent.EXTRA_TITLE, exportTitle.replaceAll("[\\\\/:*?\"<>|]", "_") + ".docx");
        startActivityForResult(i, 51);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == GoogleDocs.REQUEST) { GoogleDocs.onResult(this, result, data); return; }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == 50) {
            local = data.getData();
            try { getContentResolver().takePersistableUriPermission(local, data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (SecurityException ignored) {}
            link.setText("");
            sourceLabel.setText("Archivo local seleccionado");
        } else if (request == 51) {
            if (exportBody.trim().isEmpty() || exportTitle == null) { note("La exportación se interrumpió. Vuelve a exportar."); return; }
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                if (out == null) throw new IllegalStateException("No se pudo abrir destino.");
                EditorialDocx.write(out, exportTitle, author.getText().toString(), date.getText().toString(),
                        exportBody, exportBooklet, exportBooklet ? design() : null, exportEditorial);
                note("Documento Word guardado.");
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
                share.putExtra(Intent.EXTRA_STREAM, data.getData());
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                new Sheet(this).setMessage("¿Compartir el documento?")
                        .setNegativeButton("Cerrar", null).setPositiveButton("Compartir", (d, w) ->
                                startActivity(Intent.createChooser(share, "Compartir Word"))).show();
            } catch (Exception e) { note("Error Word: " + e.getMessage()); }
        }
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        getWindow().getDecorView().requestApplyInsets();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("link", link.getText().toString());
        out.putParcelable("local", local);
        out.putString("title", title.getText().toString());
        out.putString("author", author.getText().toString());
        out.putString("date", date.getText().toString());
        if (!working) saveEdit();
        if (project != null) out.putString("projectFolder", project.folder.getName());
        else if (body.length() < 50000) out.putString("body", body.getText().toString());
        out.putInt("model", model.getSelectedItemPosition());
        out.putInt("method", method.getSelectedItemPosition());
        out.putString("output", selectedOutput);
        out.putString("exportBody", exportBody.length() < 50000 ? exportBody : "");
        out.putBoolean("exportBooklet", exportBooklet);
        out.putBoolean("exportEditorial", exportEditorial);
        out.putString("exportTitle", exportTitle);
    }
    @Override protected void onPause() { super.onPause(); if (reader != null) reader.remember(); StudioUi.cancelAutofill(this); }
    @Override protected void onResume() { super.onResume(); paintDesignRow(); }
    @Override protected void onStop() { saveEdit(); super.onStop(); }
    // ---- what the reader asks of this screen ----
    boolean isWorking() { return working; }
    boolean documentShown() { return documentPage.getVisibility() == View.VISIBLE && project != null && !body.getText().toString().trim().isEmpty() && !editing; }
    boolean spanish() { return project != null && "es".equals(project.language()); }
    /** This class and what is open of it, to remember the place; "" with nothing open. */
    String docKey() { return project == null ? "" : project.folder.getName() + ":" + selectedOutput; }
    /** The width of the sheets after turning the tablet. */
    void sheetWidth(int screen) { pageWidth = Math.min(StudioUi.dp(this, 640), screen - StudioUi.dp(this, 48)); }
    String docText() { return body.getText().toString(); }
    String docTitle() { String t = title.getText().toString().trim(); return t.isEmpty() ? "Conferencia" : t; }
    String docAuthor() { return author.getText().toString().trim(); }
    String docDate() { return date.getText().toString().trim(); }
    boolean hasOutput(String kind) { return project != null && !editedText(project, kind).trim().isEmpty(); }
    void setDocText(String t) { body.setText(t); saveEdit(); }
    void showOutput(String kind) { reader.remember(); saveEdit(); selectedOutput = kind; output.setSelection(kind.equals("brief") ? 1 : 0); body.setText(editedText(project, kind)); showDocument(true); }
    void leaveDocument() { if (working) { onBackPressed(); return; } reader.remember(); saveEdit(); if (getIntent().getStringExtra("completedFolder") != null) finish(); else showDocument(false); }
    @Override public void onBackPressed() {
        if (inlineBar != null && inlineBar.on()) { inlineBar.stop(); return; }
        if (working&&ProcessingService.running) { finish(); return; }
        if (working) { requestPause(); return; }
        saveEdit();
        super.onBackPressed();
    }
    @Override protected void onDestroy() { jobHandler.removeCallbacks(poll);worker.shutdownNow(); super.onDestroy(); }
}
