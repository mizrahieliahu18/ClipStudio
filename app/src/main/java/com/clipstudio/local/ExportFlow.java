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

/** Exporting the clip: the MP4 (or a sample), all clips, sharing the last one. */
final class ExportFlow {
    final MainActivity act;
    ExportFlow(MainActivity act) { this.act = act; }
    void exportAll() {
        if(act.generatedNames.isEmpty()){act.note("No hay clips para exportar.");return;}
        if(act.working)return;
        act.autosave();
        try{
            org.json.JSONObject options=new org.json.JSONObject();
            options.put("kind","export");options.put("clips",new org.json.JSONArray(act.generatedNames));
            act.submit(options);act.showPage(act.homePage);
        }catch(Exception e){act.note(e.getMessage());act.jobMenu();}
    }
    void shareLastExport(){
        if(act.lastExportUri==null&&act.openProjectName!=null){try{Bundle state=act.drafts.load(act.openProjectName);String uri=state==null?"":state.getString("exportUri","");if(!uri.isEmpty())act.lastExportUri=Uri.parse(uri);}catch(Exception ignored){}}
        if(act.lastExportUri==null){act.note("Exporta el clip primero.");return;}
        ShareTargets.video(act,act.lastExportUri);
    }
    void render(boolean sample) {
        if (act.working || !act.valid()) return;
        // The original video is on the other device: only the light cloud copy (720p) is here. Said before exporting,
        // so a lower-quality MP4 is never a surprise.
        if (!sample && act.fragmentUri != null && act.fragmentUri.equals(act.source) && !act.proxyAccepted) {
            Popup.show(act, false, "El video original no está en este aparato",
                    "Aquí solo está la copia ligera de la nube (720p). El MP4 saldrá con menos calidad. Para la calidad completa, exporta desde el aparato que tiene el video original.",
                    "Exportar así", () -> { act.proxyAccepted = true; try { render(false); } finally { act.proxyAccepted = false; } }, "Cancelar", null);
            return;
        }
        final List<Captions.Cue> parsed;
        try {
            parsed = act.cues();
        } catch (Exception e) {
            act.note("Subtítulos: " + e.getMessage());
            return;
        }
        if (parsed.isEmpty()) {
            new Sheet(act).setTitle("Faltan subtítulos").setMessage("Genera los subtítulos antes de previsualizar o exportar.").setPositiveButton("Generar", (d,w)->act.transcribe()).setNegativeButton("Cancelar",null).show();return;
        }
        if (!act.begin(true)) return;
        act.player.pause();
        act.progressPanel.busy(true);
        act.progressPanel.show("Preparando exportación…");
        final Uri uri = act.source;
        final double a = act.seconds(act.start);
        final double b = sample ? Math.min(act.seconds(act.end), a + 12) : act.seconds(act.end);
        final int tint = act.chosenColor();
        final int mode = act.style.getSelectedItemPosition();
        final int fontIndex = act.font.getSelectedItemPosition();
        final boolean follow = act.faceTracking.isChecked();
        if (!follow) {
            act.startExport(uri, a, b, parsed, tint, mode, fontIndex, null, sample);
            return;
        }
        // The preview already followed the person through this clip: the same path, no second look (it took a while).
        FaceCrop known = act.trackCache.get(uri+"|"+Math.round(a*10)+"|"+Math.round(act.seconds(act.end)*10)+"|"+Math.round(act.look.frameX*100));
        if (known == null) known = Tracks.stored(act, act.openProjectName, Tracks.key(uri.toString(), a, act.seconds(act.end), act.look.frameX));
        final FaceCrop ready = known;
        final float wantZoom = act.look.zoom;
        (ready != null ? act.frameWorker : act.worker).execute(() -> {
            FaceCrop crop = null;
            try {
                crop = ready != null ? ready.copyWithZoom(wantZoom) : FaceCrop.scan(act, uri, a, b, act.look.frameX, act::note).zoom(act.look.zoom);
            } catch (Exception e) {
                android.util.Log.w("ClipStudio", "Face tracking; centered fallback", e);
            }
            final FaceCrop result = crop;
            act.runOnUiThread(() -> {
                if (act.isDestroyed()) return;
                if (result == null || !result.foundFace()) {
                    android.widget.Toast.makeText(act, "No se detectó rostro; recorte centrado.",
                            android.widget.Toast.LENGTH_LONG).show();
                }
                act.startExport(uri, a, b, parsed, tint, mode, fontIndex, result, sample);
            });
        });
    }
}
