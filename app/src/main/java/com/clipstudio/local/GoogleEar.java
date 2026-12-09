package com.clipstudio.local;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A test, not part of the work yet: the phone's own Google speech recognizer (built into Android, free, offline)
 * hears the first five minutes of a class, and its text is shown beside Whisper's for the same minutes, with how long
 * each took. If Google's ear is as good, it becomes the second ear for every class.
 */
final class GoogleEar {
    private GoogleEar() { }
    static final int ASK_MIC = 96;
    private static final double SECONDS = 300;

    static void test(Activity a, EditorialProject p) {
        if (Build.VERSION.SDK_INT < 33) { Snack.show(a, "Esta prueba necesita Android 13 o más nuevo.", null, null); return; }
        if (!p.state.optBoolean("transcribed")) { Snack.show(a, "Primero tiene que terminar la transcripción de la clase.", null, null); return; }
        // Android asks for the microphone permission before its recognizer listens to anything, even a file.
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, ASK_MIC);
            Snack.show(a, "Android pide permiso de micrófono para su reconocedor. Acepta y vuelve a tocar la prueba.", null, null);
            return;
        }
        File audio = new File(p.folder, "conference.audio"), local = new File(p.folder, "local.media");
        Uri uri = audio.isFile() ? Uri.fromFile(audio) : local.isFile() ? Uri.fromFile(local) : p.state.optBoolean("youtube") ? null : Uri.parse(p.key);
        if (uri == null) { Snack.show(a, "El audio de esta clase ya no está en el teléfono.", null, null); return; }
        TextView status = new TextView(a); status.setText("Preparando el audio…"); status.setTextColor(StudioUi.TEXT);
        Sheet wait = new Sheet(a).setTitle("Probando el oído de Google").setView(status);
        wait.show();
        new Thread(() -> {
            try {
                float[] samples = AudioDecoder.read(a, uri, 0, SECONDS, s -> { });
                File pcm = new File(a.getCacheDir(), "google-ear.pcm");
                try (FileOutputStream out = new FileOutputStream(pcm)) {
                    byte[] buf = new byte[samples.length * 2];
                    for (int i = 0; i < samples.length; i++) {
                        int v = Math.max(-32768, Math.min(32767, Math.round(samples[i] * 32767f)));
                        buf[2 * i] = (byte) v; buf[2 * i + 1] = (byte) (v >> 8);
                    }
                    out.write(buf);
                }
                a.runOnUiThread(() -> listen(a, p, pcm, status, wait));
            } catch (Exception e) {
                a.runOnUiThread(() -> { status.setText("No se pudo leer el audio: " + e.getMessage()); });
            }
        }).start();
    }

    private static void listen(Activity a, EditorialProject p, File pcm, TextView status, Sheet wait) {
        try {
            boolean onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(a);
            SpeechRecognizer r = onDevice ? SpeechRecognizer.createOnDeviceSpeechRecognizer(a) : SpeechRecognizer.createSpeechRecognizer(a);
            ParcelFileDescriptor fd = ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY);
            StringBuilder heard = new StringBuilder();
            long started = System.currentTimeMillis();
            status.setText("Escuchando con el reconocedor de Google" + (onDevice ? " (en el teléfono)" : " (en línea)") + "…");
            r.setRecognitionListener(new RecognitionListener() {
                private void done(String problem) {
                    try { fd.close(); } catch (Exception ignored) { }
                    r.destroy(); pcm.delete();
                    wait.dismiss();
                    show(a, p, heard.toString().trim(), (System.currentTimeMillis() - started) / 1000, onDevice, problem);
                }
                @Override public void onSegmentResults(Bundle b) {
                    ArrayList<String> got = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (got != null && !got.isEmpty()) { heard.append(got.get(0)).append(' '); status.setText("Escuchando… " + heard.length() + " letras"); }
                }
                @Override public void onEndOfSegmentedSession() { done(null); }
                @Override public void onResults(Bundle b) {
                    ArrayList<String> got = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (got != null && !got.isEmpty()) heard.append(got.get(0));
                    done(null);
                }
                @Override public void onError(int error) { done(heard.length() > 0 ? null : "El reconocedor respondió con el error " + error + "."); }
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onPartialResults(Bundle b) { }
                @Override public void onEvent(int t, Bundle b) { }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX");
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, fd);
            i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1);
            i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000);
            i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE);
            r.startListening(i);
        } catch (Exception e) {
            status.setText("El reconocedor de Google no está disponible: " + e.getMessage());
        }
    }

    /** Google's text and Whisper's for the same minutes, one under the other. */
    private static void show(Activity a, EditorialProject p, String google, long seconds, boolean onDevice, String problem) {
        StringBuilder whisper = new StringBuilder();
        try {
            JSONArray blocks = p.state.getJSONArray("blocks");
            for (int i = 0; i < blocks.length(); i++) {
                JSONArray timed = blocks.getJSONObject(i).optJSONArray("timed");
                if (timed != null) for (int k = 0; k < timed.length(); k++) {
                    JSONObject cue = timed.getJSONObject(k);
                    if (cue.optDouble("a") < SECONDS) whisper.append(cue.optString("text")).append(' ');
                }
            }
        } catch (Exception ignored) { }
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView g = new TextView(a), w = new TextView(a);
        g.setTextIsSelectable(true); w.setTextIsSelectable(true);
        g.setTextColor(StudioUi.TEXT); w.setTextColor(StudioUi.TEXT); g.setTextSize(14); w.setTextSize(14);
        g.setText("GOOGLE" + (onDevice ? " (en el teléfono)" : " (en línea)") + " · " + seconds + " s\n\n"
                + (problem != null ? problem : google.isEmpty() ? "No escuchó nada." : google));
        w.setText("\nWHISPER (lo que ya tiene esta clase)\n\n" + whisper.toString().trim());
        box.addView(g); box.addView(w);
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        new Sheet(a).setTitle("Oído de Google frente a Whisper (5 min)").setView(scroll).setPositiveButton("Listo", null).show();
    }
}
