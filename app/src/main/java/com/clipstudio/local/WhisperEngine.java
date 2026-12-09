package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

final class WhisperEngine {
    enum Model {
        TINY("tiny", "c521a4b02f422512d734391fdf08bb08c0862f68",
                "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7"),
        BASE("base", "c521a4b02f422512d734391fdf08bb08c0862f68",
                "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"),
        SMALL("small", "fb5ed9369c26eaf08392504d8446da431e0fffb9",
                "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb"),
        /** Large-v3 turbo: the best for Spanish and English, slower. */
        TURBO("ggerganov/whisper.cpp", "5359861c739e955e79d9a303bcbc70fb988958b1", "ggml-large-v3-turbo-q5_0.bin",
                "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"),
        /** ivrit.ai Hebrew fine-tune of large-v3 turbo (Apache-2.0); plain Whisper does not work for Hebrew. */
        HEBREW("linkstar612/polyvox-whisper-ggml", "3c34e5b0bf3fd8da9efc0e00a4c72ca1fc91b82f", "ggml-ivrit-he-turbo-q8_0.bin",
                "123a936e686b06d45b52dc1790251a1418841352ca94079ae643d57893ffc9a6");

        final String fileName;
        final String revision;
        final String sha256;
        final String repo;
        Model(String name, String revision, String sha256) {
            this("ggerganov/whisper.cpp", revision, "ggml-" + name + "-q5_1.bin", sha256);
        }
        Model(String repo, String revision, String file, String sha256) {
            this.repo = repo;
            this.fileName = file;
            this.revision = revision;
            this.sha256 = sha256;
        }
        /** Hebrew classes always use the Hebrew model. */
        /** Only one Whisper: the large one (turbo), or its Hebrew version for Hebrew classes. */
        Model forLanguage(String language) { return "he".equals(language) ? HEBREW : TURBO; }
    }

    /**
     * With the app on screen, 4 threads use the fast cores. In the background Samsung moves the
     * app to 2-3 slow cores; more threads than cores make ggml's spin-waits stall almost to zero.
     */
    static volatile android.os.PowerManager power;

    /**
     * Threads for the AI: 4 while the phone is cool, even with the app in the background (the work runs in a
     * foreground service), fewer as it heats up so it does not throttle or drain the battery.
     */
    static int threadsNow() {
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int want = 4;
        android.os.PowerManager pm = power;
        if (pm != null) {
            int t = pm.getCurrentThermalStatus();
            if (t >= android.os.PowerManager.THERMAL_STATUS_SEVERE) want = 1;
            else if (t >= android.os.PowerManager.THERMAL_STATUS_MODERATE) want = 2;
            else if (t >= android.os.PowerManager.THERMAL_STATUS_LIGHT) want = 3;
        } else {
            android.app.ActivityManager.RunningAppProcessInfo me = new android.app.ActivityManager.RunningAppProcessInfo();
            android.app.ActivityManager.getMyMemoryState(me);
            if (me.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) want = 2;
        }
        return Math.max(1, Math.min(want, cores));
    }
    private static native byte[] transcribeNative(String path, float[] pcm, int threads, NativeProgress callback, String language, String hint);
    private static final class NativeProgress {
        final YouTubeEngine.Status status;
        RuntimeException error;
        int previous = -1;
        NativeProgress(YouTubeEngine.Status status) { this.status = status; }
        public void onProgress(int value) {
            if (error != null || value == previous) return;
            previous = value;
            try { status.set("Whisper: transcribiendo bloque (" + value + "%)"); }
            catch (RuntimeException e) { error = e; }
        }
    }
    private static native void releaseNative();
    private static native void abortNative(boolean value);
    private static volatile boolean aborted;
    /** "Pausar": stops the block being transcribed right away (what was finished stays saved). */
    /**
     * Never waits: it used to take the same lock as the transcription in progress, so pausing or cancelling froze the
     * app until the whole block ended ("Derashtudio no responde").
     */
    static void abort() { aborted = true; try { if (loaded) abortNative(true); } catch (Throwable ignored) { } }
    private static volatile boolean loaded;
    private static String verifiedPath;
    private static long verifiedLength;
    private static long verifiedModified;

    private static synchronized void loadLibrary() {
        if (!loaded) {
            NativeLibs.load("clipwhisper");
            loaded = true;
        }
    }

    static synchronized void release() {
        if (loaded) releaseNative();
        verifiedPath = null;
    }

    static String transcribe(Context context, Uri source, double a, double b,
                             Model selected, YouTubeEngine.Status status) throws Exception {
        return transcribe(context, source, a, b, selected, ClassLanguage.current(context), status);
    }

    static synchronized String transcribe(Context context, Uri source, double a, double b,
                                           Model selected, String language, YouTubeEngine.Status status) throws Exception {
        if (!Double.isFinite(a) || !Double.isFinite(b) || a < 0 || b <= a || b - a > 180) {
            throw new IllegalArgumentException("Selecciona un intervalo válido de hasta 3 minutos.");
        }
        selected = selected.forLanguage(language);
        float[] samples = AudioDecoder.read(context, source, a, b, status);
        File model = verifiedModel(context, selected, status);
        loadLibrary();
        if (power == null) power = (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
        int threads = threadsNow();
        status.set("Whisper: preparando transcripción…");
        NativeProgress progress = new NativeProgress(status);
        aborted = false;
        abortNative(false);
        byte[] result;
        try { result = transcribeNative(model.getAbsolutePath(), samples, threads, progress, language, ClassLanguage.whisperPrompt(context, language)); }
        catch (RuntimeException e) {
            if (aborted) throw new java.util.concurrent.CancellationException("Procesamiento pausado");
            throw e;
        }
        if (aborted) throw new java.util.concurrent.CancellationException("Procesamiento pausado");
        if (progress.error != null) throw progress.error;
        if (result == null) throw new IOException("Whisper no devolvió resultado.");
        String raw = new String(result, StandardCharsets.UTF_8).trim();
        // Each phrase starts and ends with the voice; pauses stay empty.
        try { return Captions.serialize(Captions.tighten(Captions.parse(raw, samples.length / 16000.0), samples, 16000)); }
        catch (Exception e) { return raw; }
    }

    private static File verifiedModel(Context c, Model m, YouTubeEngine.Status status) throws Exception {
        File model = new File(c.getFilesDir(), m.fileName);
        if (model.isFile()) {
            if (model.getAbsolutePath().equals(verifiedPath) && model.length() == verifiedLength
                    && model.lastModified() == verifiedModified) return model;
            status.set("Verificando SHA-256 del modelo…");
            if (m.sha256.equals(hash(model))) {
                rememberVerified(model);
                return model;
            }
            if (!model.delete()) throw new IOException("No se pudo eliminar el modelo dañado.");
        }
        NetworkGate.waitForWifi(c, m == Model.TURBO ? 574_000_000L : m == Model.HEBREW ? 874_000_000L : 0, status);
        File tmp = File.createTempFile("whisper-", ".part", c.getFilesDir());
        HttpURLConnection connection = null;
        try {
            status.set("Bajando el modelo para escuchar " + (m == Model.HEBREW ? "en hebreo" : "la clase") + " (solo la primera vez)…");
            URL url = new URL("https://huggingface.co/" + m.repo + "/resolve/"
                    + m.revision + "/" + m.fileName);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                long total = connection.getContentLengthLong(), received = 0;
                int previous = -1, n;
                byte[] buffer = new byte[131072];
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                    received += n;
                    if (total > 0) {
                        int percent = (int)Math.min(100, 100 * received / total);
                        if (percent != previous) {
                            status.set("Bajando el modelo para escuchar " + (m == Model.HEBREW ? "en hebreo" : "la clase") + " (solo la primera vez) · "
                                    + EditorialModel.size(received) + " de " + EditorialModel.size(total));
                            previous = percent;
                        }
                    }
                }
                out.getFD().sync();
            }
            status.set("Verificando SHA-256 del archivo descargado…");
            if (!m.sha256.equals(hash(tmp))) throw new IOException("SHA-256 incorrecto; modelo rechazado.");
            if (!tmp.renameTo(model)) throw new IOException("No se pudo guardar el modelo verificado.");
            rememberVerified(model);
            return model;
        } finally {
            if (connection != null) connection.disconnect();
            tmp.delete();
        }
    }

    private static void rememberVerified(File file) {
        verifiedPath = file.getAbsolutePath();
        verifiedLength = file.length();
        verifiedModified = file.lastModified();
    }

    private static String hash(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder(64);
        for (byte b : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return result.toString();
    }

    private static void transfer(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        int n;
        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
    }
}
