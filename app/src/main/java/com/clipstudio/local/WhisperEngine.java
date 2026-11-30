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
                "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb");

        final String fileName;
        final String revision;
        final String sha256;
        Model(String name, String revision, String sha256) {
            this.fileName = "ggml-" + name + "-q5_1.bin";
            this.revision = revision;
            this.sha256 = sha256;
        }
    }

    private static native byte[] transcribeNative(String path, float[] pcm, int threads, NativeProgress callback);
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
    private static boolean loaded;
    private static String verifiedPath;
    private static long verifiedLength;
    private static long verifiedModified;

    private static synchronized void loadLibrary() {
        if (!loaded) {
            System.loadLibrary("clipwhisper");
            loaded = true;
        }
    }

    static synchronized void release() {
        if (loaded) releaseNative();
        verifiedPath = null;
    }

    static synchronized String transcribe(Context context, Uri source, double a, double b,
                                           Model selected, YouTubeEngine.Status status) throws Exception {
        if (!Double.isFinite(a) || !Double.isFinite(b) || a < 0 || b <= a || b - a > 180) {
            throw new IllegalArgumentException("Selecciona un intervalo válido de hasta 3 minutos.");
        }
        YouTubeEngine.init(context);
        File input = null;
        boolean copied = false;
        File pcm = File.createTempFile("audio-", ".pcm", context.getCacheDir());
        try {
            if ("file".equals(source.getScheme())) {
                input = new File(source.getPath());
            } else {
                input = File.createTempFile("source-", ".video", context.getCacheDir());
                copied = true;
                status.set("Preparando archivo local…");
                try (InputStream in = context.getContentResolver().openInputStream(source);
                     OutputStream out = new FileOutputStream(input)) {
                    if (in == null) throw new IOException("No se pudo leer video");
                    transfer(in, out);
                }
            }
            status.set("Extrayendo audio del fragmento…");
            extractAudio(context, input, pcm, a, b);
            float[] samples = readPcm(pcm);
            File model = verifiedModel(context, selected, status);
            loadLibrary();
            int threads = Math.max(1, Runtime.getRuntime().availableProcessors());
            status.set("Whisper: transcribiendo fragmento (" + threads + " hilos)…");
            NativeProgress progress = new NativeProgress(status);
            byte[] result = transcribeNative(model.getAbsolutePath(), samples, threads, progress);
            if (progress.error != null) throw progress.error;
            return new String(result, StandardCharsets.UTF_8).trim();
        } finally {
            pcm.delete();
            if (copied && input != null) input.delete();
        }
    }

    private static void extractAudio(Context c, File input, File pcm, double a, double b)
            throws Exception {
        String bin = new File(c.getApplicationInfo().nativeLibraryDir, "libffmpeg.so").getAbsolutePath();
        ProcessBuilder pb = new ProcessBuilder(bin, "-hide_banner", "-loglevel", "error", "-y",
                "-ss", String.format(Locale.US, "%.3f", a), "-i", input.getAbsolutePath(),
                "-t", String.format(Locale.US, "%.3f", b - a), "-vn", "-ac", "1", "-ar", "16000",
                "-f", "f32le", pcm.getAbsolutePath());
        pb.environment().put("LD_LIBRARY_PATH",
                new File(c.getNoBackupFilesDir(), "youtubedl-android/packages/ffmpeg/usr/lib").getAbsolutePath()
                        + ":" + c.getApplicationInfo().nativeLibraryDir);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        try {
            String output;
            try (InputStream in = p.getInputStream()) {
                output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (p.waitFor() != 0) throw new IOException("Error de audio: " + output);
        } finally {
            if (p.isAlive()) p.destroyForcibly();
        }
    }

    private static float[] readPcm(File pcm) throws IOException {
        long length = pcm.length();
        if (length == 0 || length % 4 != 0 || length > 16000L * 4 * 185) {
            throw new IOException("Audio vacío, inválido o demasiado largo.");
        }
        float[] samples = new float[(int) (length / 4)];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(pcm)))) {
            for (int i = 0; i < samples.length; i++) {
                samples[i] = Float.intBitsToFloat(Integer.reverseBytes(in.readInt()));
            }
        }
        return samples;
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
        File tmp = File.createTempFile("whisper-", ".part", c.getFilesDir());
        HttpURLConnection connection = null;
        try {
            status.set("Descargando modelo " + m.name() + " (solo primera vez)…");
            URL url = new URL("https://huggingface.co/ggerganov/whisper.cpp/resolve/"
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
                            status.set("Descargando Whisper " + m.name() + " (" + percent + "%)");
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
