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
    private Spinner style, color, model;
    private TextView status, overlay;
    private ProgressBar progress;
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
    private final Runnable previewLoop = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) {
                int stop = (int)(seconds(end) * 1000);
                if (stop > 0 && player.getCurrentPosition() >= stop) {
                    player.pause();
                    overlay.setText("");
                } else {
                    overlay.setText(Captions.at(previewCues, player.getCurrentPosition() / 1000.0 - seconds(start)));
                }
            }
            handler.postDelayed(this, 150);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        exporter = new ExportEngine(this);
        buildUi();
        if (state != null) restore(state);
        handler.post(previewLoop);
        new Thread(() -> YouTubeEngine.updateDaily(getApplicationContext()), "yt-dlp-update").start();
    }

    // Keep the Activity and worker alive on rotation / size changes.
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        scroll.requestApplyInsets();
    }

    private void buildUi() {
        scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(12), dp(16), dp(20));
        layout.setBackgroundColor(Color.rgb(20, 24, 34));
        scroll.addView(layout);
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll.requestApplyInsets();
        label(layout, "ClipStudio · Editor local");
        label(layout, "YouTube (videos propios o autorizados)");
        youtube = new EditText(this);
        youtube.setSingleLine(true);
        youtube.setHint("https://youtu.be/...");
        youtube.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addControl(layout, youtube);
        button(layout, "Buscar fragmentos de YouTube", this::findYouTube);
        button(layout, "Ver sugerencias anteriores", this::showSuggestions);
        button(layout, "Elegir video", this::chooseVideo);

        FrameLayout frame = new FrameLayout(this);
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

        label(layout, "Inicio (segundos)");
        start = number(layout, "0", true);
        label(layout, "Fin (segundos)");
        end = number(layout, "60", true);
        label(layout, "Modelo Whisper");
        model = spinner(layout, new String[]{"Tiny q5_1 · rápido", "Base q5_1 · equilibrado", "Small q5_1 · mayor precisión"});
        model.setSelection(getPreferences(MODE_PRIVATE).getInt("model", 0));
        button(layout, "Transcribir solo este clip (Whisper)", this::transcribe);
        label(layout, "Subtítulos del clip");
        label(layout, "Texto fijo o una frase por línea: inicio | fin | texto");
        caption = new EditText(this);
        caption.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        caption.setMinLines(3);
        caption.setHint("0 | 3 | Primera frase\n3 | 6 | Segunda frase");
        addControl(layout, caption);
        color = spinner(layout, new String[]{"Blanco", "Amarillo", "Verde"});
        style = spinner(layout, new String[]{"Clásico", "Negrita", "Bloque oscuro"});
        button(layout, "Previsualizar fragmento", this::preview);
        button(layout, "Exportar MP4 vertical", this::render);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(android.view.View.GONE);
        layout.addView(progress);
        status = new TextView(this);
        layout.addView(status);
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void label(LinearLayout layout, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(16);
        layout.addView(view);
    }

    private void addControl(LinearLayout layout, android.view.View view) {
        layout.addView(view);
        controls.add(view);
    }

    private void button(LinearLayout layout, String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        addControl(layout, button);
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
            if (!isDestroyed()) status.setText(message);
        });
    }

    private boolean begin() {
        if (working || isDestroyed()) return false;
        working = true;
        for (android.view.View control : controls) control.setEnabled(false);
        return true;
    }

    private void finish(String message) {
        if (isDestroyed()) return;
        working = false;
        for (android.view.View control : controls) control.setEnabled(true);
        progress.setVisibility(android.view.View.GONE);
        if (message != null) status.setText(message);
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
            if (state == null) {
                start.setText("0");
                end.setText(String.valueOf(Math.min(60, m.getDuration() / 1000.0)));
                caption.setText("");
                player.seekTo(1);
            } else {
                player.seekTo(Math.max(0, Math.min(m.getDuration(), state.getInt("position", 0))));
            }
            if (!working) status.setText("Video listo · " + (m.getDuration() / 1000) + " s");
        });
        player.setOnErrorListener((m, w, e) -> {
            ready = false;
            status.setText("No se pudo reproducir el video");
            return true;
        });
        player.setVideoURI(uri);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 10 && result == RESULT_OK && data != null && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(),
                        data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {}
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
        task(() -> {
            try {
                YouTubeEngine.Search result = YouTubeEngine.search(this, url, this::note);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    activeUrl = url;
                    searchResult = result;
                    status.setText("Búsqueda terminada.");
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
        String[] items = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) {
            YouTubeEngine.Suggestion x = list.get(i);
            items[i] = time(x.a) + " – " + time(x.b) + "\n"
                    + x.text.substring(0, Math.min(110, x.text.length()));
        }
        items[list.size()] = "Elegir intervalo manual";
        new AlertDialog.Builder(this)
                .setTitle(list.isEmpty() ? "No hay subtítulos/capítulos utilizables" : "Fragmentos sugeridos por reglas de texto")
                .setItems(items, (d, i) -> {
                    if (working) return;
                    if (i == list.size()) manualYouTube();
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
                    if (!isDestroyed()) loadSource(Uri.fromFile(file), null);
                });
            } catch (Exception e) {
                note("Descarga: " + e.getMessage());
            }
        });
    }

    private void transcribe() {
        if (working || !valid()) return;
        final Uri uri = source;
        final double a = seconds(start);
        final double b = seconds(end);
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[model.getSelectedItemPosition()];
        getPreferences(MODE_PRIVATE).edit().putInt("model", model.getSelectedItemPosition()).apply();
        player.pause();
        task(() -> {
            try {
                String text = WhisperEngine.transcribe(this, uri, a, b, selected, this::note);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    caption.setText(text);
                    status.setText(text.isEmpty() ? "No se detectaron palabras" : "Transcripción lista. Corrige el texto si es necesario.");
                });
            } catch (Throwable e) {
                note("Whisper: " + e.getMessage());
            }
        });
    }

    private int chosenColor() {
        return color.getSelectedItemPosition() == 1 ? Color.YELLOW
                : color.getSelectedItemPosition() == 2 ? Color.GREEN : Color.WHITE;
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
        overlay.setText(Captions.at(previewCues, 0));
        overlay.setTextColor(chosenColor());
        overlay.setTypeface(null, style.getSelectedItemPosition() == 1 ? Typeface.BOLD : Typeface.NORMAL);
        overlay.setBackgroundColor(style.getSelectedItemPosition() == 2 ? 0xbb000000 : Color.TRANSPARENT);
        player.seekTo((int)(seconds(start) * 1000));
        player.start();
    }

    private void render() {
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
        progress.setVisibility(android.view.View.VISIBLE);
        progress.setIndeterminate(true);
        status.setText("Preparando exportación…");
        try {
            exporter.start(source, seconds(start), seconds(end), parsed, chosenColor(),
                    style.getSelectedItemPosition(), new ExportEngine.Listener() {
                @Override public void progress(String message, int percent) {
                    if (isDestroyed()) return;
                    status.setText(message);
                    progress.setIndeterminate(percent < 0);
                    if (percent >= 0) progress.setProgress(percent);
                }
                @Override public void finished(String message) {
                    finish(message);
                }
            });
        } catch (Exception e) {
            finish("Error: " + e.getMessage());
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (source != null) out.putString("source", source.toString());
        out.putString("start", start.getText().toString());
        out.putString("end", end.getText().toString());
        out.putString("caption", caption.getText().toString());
        out.putString("youtube", youtube.getText().toString());
        out.putInt("color", color.getSelectedItemPosition());
        out.putInt("style", style.getSelectedItemPosition());
        out.putInt("model", model.getSelectedItemPosition());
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
    }

    private void restore(Bundle state) {
        start.setText(state.getString("start", "0"));
        end.setText(state.getString("end", "60"));
        caption.setText(state.getString("caption", ""));
        youtube.setText(state.getString("youtube", ""));
        color.setSelection(state.getInt("color", 0));
        style.setSelection(state.getInt("style", 0));
        model.setSelection(state.getInt("model", 0));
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
        if (saved != null) loadSource(Uri.parse(saved), state);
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
