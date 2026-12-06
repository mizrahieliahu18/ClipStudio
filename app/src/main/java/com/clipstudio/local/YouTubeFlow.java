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

/** Making clips from a YouTube link by hand: find, suggestions, download, prepare, transcribe. */
final class YouTubeFlow {
    final MainActivity act;
    YouTubeFlow(MainActivity act) { this.act = act; }
    void findYouTube() {
        final String url;
        try {
            url = YouTubeEngine.checkUrl(act.youtube.getText().toString());
        } catch (Exception e) {
            act.note(e.getMessage());
            return;
        }
        final boolean useAi = act.semanticSearch.isChecked();
        final String focus = act.semanticFocus.getText().toString();
        act.getPreferences(act.MODE_PRIVATE).edit().putBoolean("semantic", useAi)
                .putString("semanticFocus", focus).apply();
        act.task(() -> {
            try {
                YouTubeEngine.Search result = YouTubeEngine.search(act, url, useAi, focus, act::note);
                act.runOnUiThread(() -> {
                    if (act.isDestroyed()) return;
                    act.activeUrl = url;
                    act.searchResult = result;
                    act.progressPanel.show(result.semantic ? "Búsqueda semántica terminada." : "Búsqueda por reglas/capítulos terminada.");
                    showSuggestions();
                });
            } catch (Exception e) {
                act.note("YouTube: " + e.getMessage() + ". Puedes importar un video local.");
            }
        });
    }
    void showSuggestions() {
        if (act.searchResult == null) {
            act.note("Primero busca un video de YouTube.");
            return;
        }
        List<YouTubeEngine.Suggestion> list = act.searchResult.suggestions;
        String[] items = new String[list.size() + (list.isEmpty() ? 1 : 2)];
        for (int i = 0; i < list.size(); i++) {
            YouTubeEngine.Suggestion x = list.get(i);
            items[i] = act.time(x.a) + " – " + act.time(x.b) + "\n"
                    + x.text.substring(0, Math.min(110, x.text.length()));
        }
        items[list.size()] = "Elegir intervalo manual";
        if (!list.isEmpty()) items[list.size() + 1] = "Preparar todos los clips y transcribir";
        new Sheet(act)
                .setTitle(list.isEmpty() ? "No hay subtítulos/capítulos utilizables" : act.searchResult.semantic ? "Fragmentos sugeridos por IA local" : "Fragmentos sugeridos por reglas de texto")
                .setItems(items, (d, i) -> {
                    if (act.working) return;
                    if (i == list.size()) manualYouTube();
                    else if (i == list.size() + 1) prepareAll();
                    else downloadClip(list.get(i).a, list.get(i).b);
                }).show();
    }
    void manualYouTube() {
        LinearLayout layout = new LinearLayout(act);
        layout.setOrientation(LinearLayout.VERTICAL);
        act.label(layout, "Inicio en segundos (video completo)");
        EditText a = act.number(layout, "0", false);
        act.label(layout, "Fin en segundos");
        EditText b = act.number(layout, String.valueOf(Math.min(60, act.searchResult.duration)), false);
        new Sheet(act).setTitle("Duración: " + act.time(act.searchResult.duration))
                .setView(layout).setNegativeButton("Cancelar", null)
                .setPositiveButton("Descargar", (d, w) -> {
                    double aa = act.seconds(a);
                    double bb = act.seconds(b);
                    if (aa >= 0 && bb > aa && bb <= act.searchResult.duration) downloadClip(aa, bb);
                    else act.note("Intervalo inválido.");
                }).show();
    }
    void downloadClip(double a, double b) {
        final String url = act.activeUrl;
        act.task(() -> {
            try {
                File file = YouTubeEngine.download(act, url, a, b, act::note);
                act.runOnUiThread(() -> {
                    if (!act.isDestroyed()) {
                        act.autosave();
                        act.loadSource(Uri.fromFile(file), null);
                    }
                });
            } catch (Exception e) {
                act.note("Descarga: " + e.getMessage());
            }
        });
    }
    void prepareAll() {
        if (act.searchResult == null || act.searchResult.suggestions.isEmpty() || act.working) return;
        final String url = act.activeUrl;
        final List<YouTubeEngine.Suggestion> clips = new ArrayList<>(act.searchResult.suggestions);
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[act.model.getSelectedItemPosition()];
        final String rules = act.getPreferences(act.MODE_PRIVATE).getString("dictionary", "");
        final Bundle template = act.snapshot();
        template.putBoolean("interrupted", false);
        act.task(() -> {
            int completed = 0;
            Bundle first = null;
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < clips.size(); i++) {
                final String prefix = "Clip " + (i + 1) + "/" + clips.size() + " · ";
                YouTubeEngine.Suggestion s = clips.get(i);
                try {
                    File file = YouTubeEngine.download(act, url, s.a, s.b, text -> act.note(prefix + text));
                    Uri uri = Uri.fromFile(file);
                    double duration;
                    try (android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever()) {
                        retriever.setDataSource(act, uri);
                        duration = Long.parseLong(retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
                    }
                    double endTime = Math.min(duration, s.b - s.a);
                    if (!Double.isFinite(endTime) || endTime <= 0) throw new IllegalStateException("Duración inválida.");
                    String raw = WhisperEngine.transcribe(act, uri, 0, endTime, selected,
                            text -> act.note(prefix + text));
                    String corrected = CaptionDictionary.apply(raw, rules, endTime);
                    Bundle state = new Bundle(template);
                    state.putString("source", uri.toString());
                    state.putString("start", "0");
                    state.putString("end", Double.toString(endTime));
                    state.putString("caption", corrected);
                    state.putInt("position", 0);
                    act.drafts.save("clip_" + System.currentTimeMillis(), state);
                    if (first == null) first = state;
                    completed++;
                } catch (Exception | LinkageError e) {
                    errors.add("Clip " + (i + 1) + ": " + e.getMessage());
                }
            }
            final Bundle initial = first;
            final String summary = completed + "/" + clips.size() + " clips preparados y guardados."
                    + (errors.isEmpty() ? "" : "\n" + String.join("\n", errors));
            act.runOnUiThread(() -> {
                if (act.isDestroyed()) return;
                if (initial != null) {
                    act.restore(initial);
                    act.draftsSaveQuietly(initial);
                }
                act.note(summary);
                new Sheet(act).setTitle("Preparación de clips").setMessage(summary)
                        .setPositiveButton("Aceptar", null).show();
            });
        });
    }
    void transcribe() {
        if (act.working || !act.valid()) return;
        final Uri uri = act.source;
        final double a = act.seconds(act.start);
        final double b = act.seconds(act.end);
        final WhisperEngine.Model selected = WhisperEngine.Model.values()[act.model.getSelectedItemPosition()];
        final String rules = act.getPreferences(act.MODE_PRIVATE).getString("dictionary", "");
        act.getPreferences(act.MODE_PRIVATE).edit().putInt("model", act.model.getSelectedItemPosition()).apply();
        act.player.pause();
        act.task(() -> {
            try {
                String raw = WhisperEngine.transcribe(act, uri, a, b, selected, act::note);
                String text = Captions.serialize(Captions.readable(Captions.parse(CaptionDictionary.apply(raw, rules, b - a),b-a)));
                if(text.isEmpty())throw new IllegalStateException("No se detectaron palabras.");
                act.runOnUiThread(() -> {
                    if (act.isDestroyed()||act.taskCancelled) return;
                    act.caption.setText(text);
                    act.refreshCaptions();
                    act.autosave();
                    act.progressPanel.show(text.isEmpty() ? "No se detectaron palabras" : "Transcripción lista. Corrige el texto si es necesario.");
                });
            } catch (Throwable e) {
                act.note("Whisper: " + e.getMessage());
            }
        });
    }
}
