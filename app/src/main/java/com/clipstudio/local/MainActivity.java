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
    private VideoView player;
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
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExportEngine exporter;
    private CaptionEditor editor;
    private SeekBar timeline;
    private TextView playTime;
    private boolean seeking;
    private DraftStore drafts;
    private boolean restoring;
    private boolean advanced;
    private boolean boundedPlayback;
    private Switch faceTracking;
    private Switch semanticSearch;
    private EditText semanticFocus;
    private final Runnable previewLoop = new Runnable() {
        @Override public void run() {
            if (player != null && ready) {
                int position = player.getCurrentPosition();
                int stop = (int)(seconds(end) * 1000);
                if (boundedPlayback && player.isPlaying() && stop > 0 && position >= stop) {
                    player.pause();
                }
                if (!seeking) timeline.setProgress(position);
                playTime.setText(time(position / 1000.0) + " / " + time(player.getDuration() / 1000.0));
                updateOverlay(position);
            }
            handler.postDelayed(this, 150);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        exporter = new ExportEngine(this);
        drafts = new DraftStore(this);
        buildUi();
        if (state == null) {
            try { state = drafts.load("autosave"); }
            catch (Exception ignored) {}
        }
        if (state != null) restore(state);
        handler.post(previewLoop);
        new Thread(() -> YouTubeEngine.updateDaily(getApplicationContext()), "yt-dlp-update").start();
    }

    // Keep the Activity and worker alive on rotation / size changes.
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        scroll.getRootView().requestApplyInsets();
    }

    private void buildUi() {
        scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(12), dp(16), dp(20));
        layout.setBackgroundColor(StudioUi.BG);
        scroll.addView(layout);
        progressPanel = new StudioUi.ProgressPanel(this);
        status = progressPanel.message;
        StudioUi.shell(this, scroll, progressPanel);
        progressPanel.show("Listo para editar");
        TextView title = new TextView(this);
        title.setText("ClipStudio");
        title.setTextSize(30);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(StudioUi.TEXT);
        layout.addView(title);
        label(layout, "Editor local · Sin suscripciones");
        button(layout, "Estudio editorial · Conferencia a Word", () -> {
            autosave();
            Intent intent = new Intent(this, EditorialActivity.class);
            intent.putExtra("url", youtube.getText().toString());
            intent.putExtra("dictionary", getPreferences(MODE_PRIVATE).getString("dictionary", ""));
            if (source != null && "content".equals(source.getScheme())) intent.putExtra("local", source);
            startActivityForResult(intent, 73);
        });
        button(layout, "Guardar proyecto", this::saveProject);
        button(layout, "Abrir proyectos guardados", this::openProjects);
        button(layout, "Respaldar o transferir proyectos", this::backupMenu);
        StudioUi.Workspace workspace = new StudioUi.Workspace(this);
        layout.addView(workspace, new LinearLayout.LayoutParams(-1, -2));
        layout = workspace.first;
        StudioUi.heading(layout, "Importar video");
        label(layout, "YouTube · videos propios o autorizados");
        youtube = new EditText(this);
        youtube.setSingleLine(true);
        youtube.setHint("https://youtu.be/...");
        youtube.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addControl(layout, youtube);
        semanticSearch = new Switch(this);
        semanticSearch.setText("IA semántica local (descarga inicial ~135 MB)");
        semanticSearch.setChecked(getPreferences(MODE_PRIVATE).getBoolean("semantic", true));
        addControl(layout, semanticSearch);
        semanticFocus = new EditText(this);
        semanticFocus.setHint("Tema de interés (opcional)");
        semanticFocus.setText(getPreferences(MODE_PRIVATE).getString("semanticFocus", ""));
        addControl(layout, semanticFocus);
        button(layout, "Buscar fragmentos de YouTube", this::findYouTube);
        button(layout, "Ver sugerencias anteriores", this::showSuggestions);
        button(layout, "Elegir video", this::chooseVideo);

        StudioUi.heading(layout, "Vista previa");
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        layout.addView(frame, new LinearLayout.LayoutParams(-1, dp(240)));
        player = new VideoView(this);
        frame.addView(player, new FrameLayout.LayoutParams(-1, -1));
        overlay = new TextView(this);
        overlay.setTextSize(24);
        overlay.setGravity(Gravity.CENTER);
        overlay.setShadowLayer(3, 1, 1, Color.BLACK);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        p.bottomMargin = dp(16);
        frame.addView(overlay, p);
        timeline = new SeekBar(this);
        timeline.setMax(1);
        addControl(layout, timeline);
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
        playTime = new TextView(this);
        layout.addView(playTime);
        button(layout, "Reproducir / Pausar", () -> {
            if (!ready) return;
            boundedPlayback = false;
            if (player.isPlaying()) player.pause(); else player.start();
        });
        button(layout, "Marcar inicio del clip aquí", () -> {
            if (ready) start.setText(String.format(Locale.US, "%.2f", player.getCurrentPosition() / 1000.0));
        });
        button(layout, "Marcar fin del clip aquí", () -> {
            if (ready) end.setText(String.format(Locale.US, "%.2f", player.getCurrentPosition() / 1000.0));
        });

        label(layout, "Inicio (segundos)");
        start = number(layout, "0", true);
        label(layout, "Fin (segundos)");
        end = number(layout, "60", true);
        label(layout, "Modelo Whisper");
        model = spinner(layout, new String[]{"Tiny q5_1 · rápido", "Base q5_1 · equilibrado", "Small q5_1 · mayor precisión"});
        model.setSelection(getPreferences(MODE_PRIVATE).getInt("model", 0));
        button(layout, "Transcribir solo este clip (Whisper)", this::transcribe);
        layout = workspace.second;
        StudioUi.heading(layout, "Subtítulos y edición");
        label(layout, "Toca una frase para corregirla, ajustar tiempos o reproducirla.");
        caption = new EditText(this);
        caption.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        caption.setMinLines(3);
        caption.setHint("0 | 3 | Primera frase\n3 | 6 | Segunda frase");
        addControl(layout, caption);
        caption.setVisibility(android.view.View.GONE);
        button(layout, "Mostrar / ocultar editor avanzado", () -> {
            advanced = !advanced;
            caption.setVisibility(advanced ? android.view.View.VISIBLE : android.view.View.GONE);
            if (!advanced) refreshCaptions();
        });
        editor = new CaptionEditor(this, new CaptionEditor.Host() {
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
        });
        layout.addView(editor);
        caption.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int before, int count) {
                if (!advanced && editor != null) refreshCaptions();
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        android.text.TextWatcher intervalWatcher = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (editor != null) refreshCaptions();
            }
            public void afterTextChanged(android.text.Editable e) {}
        };
        start.addTextChangedListener(intervalWatcher);
        end.addTextChangedListener(intervalWatcher);
        label(layout, "Color");
        color = spinner(layout, new String[]{"Blanco", "Amarillo", "Verde", "Dorado", "Celeste", "Rosa"});
        label(layout, "Tipografía");
        font = spinner(layout, new String[]{"Sans serif", "Condensada", "Serif", "Extra gruesa"});
        label(layout, "Estilo de subtítulos");
        style = spinner(layout, new String[]{"Clásico", "Negrita", "Bloque oscuro", "Karaoke · palabra destacada", "Pop · palabra en bloque"});
        button(layout, "Diccionario de correcciones", this::editDictionary);
        faceTracking = new Switch(this);
        faceTracking.setText("Seguimiento automático del rostro (experimental)");
        addControl(layout, faceTracking);
        button(layout, "Previsualizar fragmento", this::preview);
        button(layout, "Ver muestra vertical real", () -> render(true));
        button(layout, "Exportar MP4 vertical", () -> render(false));
        refreshCaptions();
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void label(LinearLayout layout, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(14);
        view.setTextColor(StudioUi.MUTED);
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
                || value.startsWith("Transcribir"));
        button.setOnClickListener(v -> {
            if (!working) action.run();
        });
    }

    private EditText number(LinearLayout layout, String value, boolean control) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(value);
        if (control) addControl(layout, e);
        else layout.addView(e);
        return e;
    }

    private Spinner spinner(LinearLayout layout, String[] options) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        addControl(layout, s);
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
        working = true;
        progressPanel.busy(true);
        for (android.view.View control : controls) control.setEnabled(false);
        editor.setBusy(true);
        player.pause();
        return true;
    }

    private void finish(String message) {
        if (isDestroyed()) return;
        working = false;
        for (android.view.View control : controls) control.setEnabled(true);
        editor.setBusy(false);
        progressPanel.busy(false);
        if (message != null) progressPanel.show(message);
    }

    private void task(Runnable work) {
        if (!begin()) return;
        worker.execute(() -> {
            try {
                work.run();
            } finally {
                runOnUiThread(() -> finish(null));
            }
        });
    }

    private void backupMenu() {
        new AlertDialog.Builder(this).setTitle("Copia de seguridad de ClipStudio")
                .setItems(new String[]{"Crear copia ZIP", "Importar copia ZIP"}, (d,i) -> {
                    if (i == 0) {
                        autosave();
                        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.setType("application/zip");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.putExtra(Intent.EXTRA_TITLE, "ClipStudio-copia-" + System.currentTimeMillis() + ".zip");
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

    private void loadSource(Uri uri, Bundle state) {
        source = uri;
        ready = false;
        player.stopPlayback();
        overlay.setText("");
        player.setOnPreparedListener(m -> {
            ready = true;
            timeline.setMax(Math.max(1, m.getDuration()));
            if (state == null) {
                start.setText("0");
                end.setText(String.valueOf(Math.min(60, m.getDuration() / 1000.0)));
                caption.setText("");
                player.seekTo(1);
            } else {
                player.seekTo(Math.max(0, Math.min(m.getDuration(), state.getInt("position", 0))));
            }
            refreshCaptions();
            autosave();
            if (!working) progressPanel.show("Video listo · " + (m.getDuration() / 1000) + " s");
        });
        player.setOnErrorListener((m, w, e) -> {
            ready = false;
            progressPanel.show("No se pudo reproducir el video");
            return true;
        });
        player.setVideoURI(uri);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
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
        if (request == 73 && result == RESULT_OK && data != null) {
            String url = data.getStringExtra("clipUrl");
            if (url != null && !url.isEmpty()) {
                youtube.setText(url);
                findYouTube();
            }
            return;
        }
        if (request == 10 && result == RESULT_OK && data != null && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(),
                        data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {}
            autosave();
            loadSource(data.getData(), null);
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
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this).setTitle("Duración: " + time(searchResult.duration))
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
                new AlertDialog.Builder(this).setTitle("Preparación de clips").setMessage(summary)
                        .setPositiveButton("Aceptar", null).show();
            });
        });
    }

    private void draftsSaveQuietly(Bundle state) {
        try { drafts.save("autosave", state); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e); }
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
                String text = CaptionDictionary.apply(raw, rules, b - a);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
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
        int[] colors = {Color.WHITE, Color.YELLOW, Color.GREEN, 0xffe6c47d, 0xff67d8ff, 0xffff92bb};
        return colors[Math.min(colors.length - 1, Math.max(0, color.getSelectedItemPosition()))];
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
    }

    private void updateOverlay(int position) {
        if (style == null || color == null) return;
        int mode = style.getSelectedItemPosition();
        overlay.setText(CaptionStyle.render(previewCues, position / 1000.0 - seconds(start),
                chosenColor(), mode, 0, font.getSelectedItemPosition()));
        overlay.setBackgroundColor(Color.TRANSPARENT);
    }

    private void saveProject() {
        if (!ready || source == null) { note("Primero abre un video."); return; }
        try {
            cues();
            String name = "clip_" + System.currentTimeMillis();
            drafts.save(name, snapshot());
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
        new AlertDialog.Builder(this).setTitle("Proyectos guardados").setItems(labels, (d, i) -> {
            try {
                Bundle state = drafts.load(names[i]);
                if (state != null) {
                    autosave();
                    restore(state);
                }
            } catch (Exception e) { note("No se pudo abrir: " + e.getMessage()); }
        }).show();
    }

    private void autosave() {
        if (restoring || drafts == null || caption == null || (source != null && !ready)) return;
        try { drafts.save("autosave", snapshot()); }
        catch (Exception e) { android.util.Log.w("ClipStudio", "Autoguardado", e); }
    }

    @Override protected void onStop() {
        autosave();
        super.onStop();
    }

    private void editDictionary() {
        EditText text = new EditText(this);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setMinLines(5);
        text.setHint("palabra incorrecta = palabra correcta");
        text.setText(getPreferences(MODE_PRIVATE).getString("dictionary", ""));
        new AlertDialog.Builder(this).setTitle("Diccionario personal")
                .setMessage("Una corrección por línea: original = corrección. Se aplica después de Whisper.")
                .setView(text).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    getPreferences(MODE_PRIVATE).edit().putString("dictionary",
                            text.getText().toString()).apply();
                    note("Diccionario guardado para futuras transcripciones.");
                }).show();
    }

    private void render(boolean sample) {
        if (working || !valid()) return;
        final List<Captions.Cue> parsed;
        try {
            parsed = cues();
        } catch (Exception e) {
            note("Subtítulos: " + e.getMessage());
            return;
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
        worker.execute(() -> {
            FaceCrop crop = null;
            try {
                crop = FaceCrop.scan(this, uri, a, b, this::note);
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
            exporter.start(uri, a, b, parsed, tint, mode, fontIndex, crop, sample, new ExportEngine.Listener() {
                @Override public void progress(String message, int percent) {
                    if (isDestroyed()) return;
                    progressPanel.show(message, percent);
                }
                @Override public void finished(String message) {
                    finish(message);
                }
                @Override public void previewReady(File file) {
                    if (isDestroyed()) { file.delete(); return; }
                    VideoView video = new VideoView(MainActivity.this);
                    video.setVideoURI(Uri.fromFile(file));
                    video.setOnPreparedListener(p -> { p.setLooping(true); video.start(); });
                    LinearLayout box = new LinearLayout(MainActivity.this);
                    box.setGravity(Gravity.CENTER);
                    box.addView(video, new LinearLayout.LayoutParams(dp(240), dp(420)));
                    AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Muestra real · 1080 × 1920")
                            .setView(box).setPositiveButton("Cerrar", null).create();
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
    }

    private Bundle snapshot() {
        Bundle out = new Bundle();
        if (source != null) out.putString("source", source.toString());
        out.putString("start", start.getText().toString());
        out.putString("end", end.getText().toString());
        out.putString("caption", caption.getText().toString());
        out.putString("youtube", youtube.getText().toString());
        out.putInt("color", color.getSelectedItemPosition());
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
        return out;
    }

    private void restore(Bundle state) {
        restoring = true;
        searchResult = null;
        start.setText(state.getString("start", "0"));
        end.setText(state.getString("end", "60"));
        caption.setText(state.getString("caption", ""));
        youtube.setText(state.getString("youtube", ""));
        color.setSelection(state.getInt("color", 0));
        style.setSelection(state.getInt("style", 0));
        font.setSelection(state.getInt("font", 0));
        model.setSelection(state.getInt("model", 0));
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
        if (saved != null) loadSource(Uri.parse(saved), state);
        else { source = null; ready = false; player.stopPlayback(); }
        refreshCaptions();
        restoring = false;
        if (state.getBoolean("interrupted")) note("La tarea anterior se interrumpió; vuelve a iniciarla.");
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(previewLoop);
        exporter.cancel();
        worker.shutdown();
        if (player != null) player.stopPlayback();
        super.onDestroy();
    }
}
