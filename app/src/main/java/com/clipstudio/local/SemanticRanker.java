package com.clipstudio.local;

import android.content.Context;
import android.util.Log;
import ai.onnxruntime.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import org.json.*;

/** Local semantic retrieval. Downloads weights once, never sends text to a service. */
final class SemanticRanker implements AutoCloseable {
    private static final String BASE = "https://huggingface.co/Xenova/multilingual-e5-small/resolve/ae61bf0193ce3851dc8a45147e459b04ed783d8a/";
    private static final String MODEL_HASH = "f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193";
    private static final String TOKENIZER_HASH = "0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39";
    private static final int LIMIT = 192;
    private final OrtEnvironment env;
    private final OrtSession session;
    private final Unigram tokenizer;

    private SemanticRanker(Context context, YouTubeEngine.Status status) throws Exception {
        File directory = new File(context.getFilesDir(), "semantic");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Sin espacio para IA");
        File tokens = asset(directory, "tokenizer.json", "tokenizer.json", TOKENIZER_HASH, status);
        File model = asset(directory, "model.onnx", "onnx/model_quantized.onnx", MODEL_HASH, status);
        tokenizer = new Unigram(tokens);
        env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
            options.setInterOpNumThreads(1);
            session = env.createSession(model.getAbsolutePath(), options);
        }
    }

    static List<YouTubeEngine.Suggestion> rank(Context context, List<YouTubeEngine.Suggestion> candidates,
                                                String focus, YouTubeEngine.Status status) throws Exception {
        if (candidates.isEmpty()) return candidates;
        // Bound cost. First sample the strongest candidate in each 60-second region.
        Map<Long, YouTubeEngine.Suggestion> regions = new TreeMap<>();
        for (YouTubeEngine.Suggestion c : candidates) {
            long bucket = (long)(c.a / 60);
            YouTubeEngine.Suggestion old = regions.get(bucket);
            if (old == null || old.score < c.score) regions.put(bucket, c);
        }
        List<YouTubeEngine.Suggestion> pool = new ArrayList<>(regions.values());
        if (pool.size() > 96) {
            List<YouTubeEngine.Suggestion> sampled = new ArrayList<>();
            for (int i = 0; i < 96; i++) sampled.add(pool.get(i * (pool.size() - 1) / 95));
            pool = sampled;
        }
        if (pool.size() < 16) {
            List<YouTubeEngine.Suggestion> copy = new ArrayList<>(candidates);
            copy.sort((a,b) -> Double.compare(b.score, a.score));
            for (YouTubeEngine.Suggestion c : copy) {
                if (!pool.contains(c)) pool.add(c);
                if (pool.size() >= 16) break;
            }
        }
        String query = focus == null || focus.trim().isEmpty()
                ? "Una enseñanza profunda y práctica, una historia con una moraleja, una pregunta interesante con su respuesta o una reflexión que se comprende por sí sola."
                : focus.trim();
        try (SemanticRanker ranker = new SemanticRanker(context, status)) {
            float[] target = ranker.embed("query: " + query);
            List<YouTubeEngine.Suggestion> ranked = new ArrayList<>();
            double maxRule = 1;
            for (YouTubeEngine.Suggestion c : pool) maxRule = Math.max(maxRule, c.score);
            for (int i = 0; i < pool.size(); i++) {
                YouTubeEngine.Suggestion c = pool.get(i);
                status.set("IA local: analizando contenido " + (i + 1) + "/" + pool.size() + " (" + (100 * i / pool.size()) + "%)");
                float[] vector = ranker.embed("passage: " + c.text);
                double similarity = dot(target, vector);
                // Favor semantic relevance with a small editorial completeness prior.
                double score = 0.35 * similarity + 0.65 * c.score / maxRule;
                ranked.add(new YouTubeEngine.Suggestion(c.a, c.b, c.text, score));
            }
            return ranked;
        }
    }

    private float[] embed(String text) throws Exception {
        long[] ids = tokenizer.encode(text, LIMIT);
        long[] mask = new long[ids.length];
        Arrays.fill(mask, 1);
        long[] types = new long[ids.length];
        try (OnnxTensor input = OnnxTensor.createTensor(env, new long[][]{ids});
             OnnxTensor attention = OnnxTensor.createTensor(env, new long[][]{mask});
             OnnxTensor segment = OnnxTensor.createTensor(env, new long[][]{types})) {
            Map<String, OnnxTensor> feeds = new HashMap<>();
            for (String name : session.getInputNames()) {
                if (name.equals("input_ids")) feeds.put(name, input);
                else if (name.equals("attention_mask")) feeds.put(name, attention);
                else if (name.equals("token_type_ids")) feeds.put(name, segment);
                else throw new IOException("Entrada ONNX no admitida: " + name);
            }
            try (OrtSession.Result result = session.run(feeds)) {
                Object output = result.get("last_hidden_state").orElse(result.get(0)).getValue();
                float[] vector;
                if (output instanceof float[][][]) {
                    float[][] hidden = ((float[][][]) output)[0];
                    vector = new float[hidden[0].length];
                    for (int i = 0; i < hidden.length; i++) {
                        for (int j = 0; j < vector.length; j++) vector[j] += hidden[i][j] / hidden.length;
                    }
                } else if (output instanceof float[][]) {
                    vector = ((float[][]) output)[0].clone();
                } else throw new IOException("Salida ONNX no admitida");
                double norm = Math.sqrt(dot(vector, vector));
                if (!Double.isFinite(norm) || norm <= 0) throw new IOException("Vector semántico inválido");
                for (int i = 0; i < vector.length; i++) vector[i] /= norm;
                return vector;
            }
        }
    }

    static double dot(float[] a, float[] b) {
        if (a.length != b.length) throw new IllegalArgumentException("Dimensiones distintas");
        double value = 0;
        for (int i = 0; i < a.length; i++) value += (double)a[i] * b[i];
        return value;
    }

    @Override public void close() throws OrtException { session.close(); }

    private static File asset(File dir, String name, String remote, String expected,
                              YouTubeEngine.Status status) throws Exception {
        File target = new File(dir, name);
        if (target.isFile() && expected.equals(hash(target))) return target;
        File temporary = File.createTempFile("download-", ".part", dir);
        HttpURLConnection connection = null;
        try {
            status.set("Descargando IA local: " + name + " (una sola vez)");
            connection = (HttpURLConnection) new URL(BASE + remote).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            long length = connection.getContentLengthLong(), received = 0;
            int last = -1;
            try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                    received += n;
                    if (length > 0) {
                        int percent = (int)(100 * received / length);
                        if (percent != last) {
                            status.set("Descargando " + name + ": " + percent + "%");
                            last = percent;
                        }
                    }
                }
                out.getFD().sync();
            }
            if (!expected.equals(hash(temporary))) throw new IOException("SHA-256 incorrecto: " + name);
            if (target.exists() && !target.delete()) throw new IOException("No se pudo reemplazar " + name);
            if (!temporary.renameTo(target)) throw new IOException("No se pudo guardar " + name);
            return target;
        } finally {
            if (connection != null) connection.disconnect();
            temporary.delete();
        }
    }

    private static String hash(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        StringBuilder text = new StringBuilder();
        for (byte b : digest.digest()) text.append(String.format(Locale.ROOT, "%02x", b & 255));
        return text.toString();
    }

    /** Unigram Viterbi over the pinned XLM-R tokenizer vocabulary. */
    private static final class Unigram {
        private static final class Entry {
            final int id;
            final double score;
            Entry(int id, double score) { this.id = id; this.score = score; }
        }
        private final Map<String, Entry> pieces = new HashMap<>();
        private int maxLength = 1;
        private final int unk, cls, sep;
        private double minScore = 0;

        Unigram(File file) throws Exception {
            JSONObject model;
            try (InputStream in = new FileInputStream(file)) {
                model = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getJSONObject("model");
            }
            if (!model.optString("type").equals("Unigram")) throw new IOException("Tokenizador no admitido");
            JSONArray vocab = model.getJSONArray("vocab");
            unk = model.optInt("unk_id", 3);
            for (int i = 0; i < vocab.length(); i++) {
                JSONArray pair = vocab.getJSONArray(i);
                String piece = pair.getString(0);
                double score = pair.getDouble(1);
                pieces.put(piece, new Entry(i, score));
                maxLength = Math.max(maxLength, piece.length());
                minScore = Math.min(minScore, score);
            }
            if (!pieces.containsKey("<s>") || !pieces.containsKey("</s>")) {
                throw new IOException("Faltan tokens especiales.");
            }
            cls = pieces.get("<s>").id;
            sep = pieces.get("</s>").id;
        }

        long[] encode(String raw, int limit) {
            String normalized = Normalizer.normalize(raw, Normalizer.Form.NFKC)
                    .trim().replaceAll("[\\s\\p{Z}]+", " ");
            List<Integer> ids = new ArrayList<>();
            ids.add(cls);
            // Metaspace pretokenizer: prepend U+2581 and tokenize each whitespace unit.
            for (String word : normalized.split(" ")) {
                if (word.isEmpty()) continue;
                append("▁" + word, ids, limit - 1);
                if (ids.size() >= limit - 1) break;
            }
            ids.add(sep);
            long[] result = new long[ids.size()];
            for (int i = 0; i < result.length; i++) result[i] = ids.get(i);
            return result;
        }

        private void append(String word, List<Integer> ids, int limit) {
            int n = word.length();
            double[] score = new double[n + 1];
            Arrays.fill(score, Double.NEGATIVE_INFINITY);
            int[] previous = new int[n + 1], token = new int[n + 1];
            score[0] = 0;
            for (int i = 0; i < n; i++) {
                if (!Double.isFinite(score[i])) continue;
                int step = Character.charCount(word.codePointAt(i));
                int end = i + step;
                double unknownScore = score[i] + minScore - 10;
                if (unknownScore > score[end]) {
                    score[end] = unknownScore; previous[end] = i; token[end] = unk;
                }
                for (int j = end; j <= Math.min(n, i + maxLength); j++) {
                    if (j < n && Character.isLowSurrogate(word.charAt(j))) continue;
                    Entry e = pieces.get(word.substring(i, j));
                    if (e != null && score[i] + e.score > score[j]) {
                        score[j] = score[i] + e.score; previous[j] = i; token[j] = e.id;
                    }
                }
            }
            List<Integer> reverse = new ArrayList<>();
            for (int p = n; p > 0; p = previous[p]) reverse.add(token[p]);
            for (int i = reverse.size() - 1; i >= 0 && ids.size() < limit; i--) ids.add(reverse.get(i));
        }
    }
}
