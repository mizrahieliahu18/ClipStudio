package com.clipstudio.local;

import android.app.ActivityManager;
import android.content.Context;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;
import com.google.ai.edge.litertlm.NoRepeatNgramConfig;
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig;
import com.google.ai.edge.litertlm.SamplerConfig;

import java.io.File;
import java.util.Collections;

/**
 * Google's Gemma 4 E2B through LiteRT-LM: free, offline, uses the phone's GPU when it can.
 * Same model and runtime exist for iPhone, so the writing works the same on both.
 */
final class GemmaWriter implements AutoCloseable {
    static final String FILE = "gemma-4-E2B-it.litertlm";
    private static final String URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/"
            + "2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it.litertlm";
    private static final String SHA = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c";
    static final long SIZE = 2588147712L;

    /** 0 automatic (Gemma when the phone has the memory), 1 always Gemma, 2 light model. */
    static int choice(Context c) { return c.getSharedPreferences("writing", Context.MODE_PRIVATE).getInt("engine", 0); }
    static void setChoice(Context c, int v) { c.getSharedPreferences("writing", Context.MODE_PRIVATE).edit().putInt("engine", v).apply(); }

    static boolean preferred(Context c) {
        int ch = choice(c);
        if (ch == 2) return false;
        if (ch == 1) return true;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        boolean memory = mi.totalMem >= 5_500_000_000L;
        boolean space = new File(c.getFilesDir(), FILE).isFile() || c.getFilesDir().getUsableSpace() > SIZE + 800_000_000L;
        return memory && space;
    }

    private final File file;
    private final String cache;
    private Engine engine;
    boolean gpu;

    GemmaWriter(Context c, YouTubeEngine.Status status) throws Exception {
        file = EditorialModel.download(c, status, FILE, URL, SHA, SIZE);
        cache = c.getCacheDir().getPath();
        status.set("Abriendo la IA del teléfono (la primera vez tarda unos minutos)…");
        try { Engine.Companion.setNativeMinLogSeverity(com.google.ai.edge.litertlm.LogSeverity.ERROR); } catch (Throwable ignored) { }
        android.content.SharedPreferences w = c.getSharedPreferences("writing", Context.MODE_PRIVATE);
        prefs = w;
        // The GPU is much faster, but if it ever crashed the app (flag left behind), stay on the processor.
        boolean emulator = android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish");
        boolean tryGpu = !emulator && !w.getBoolean("gemmaGpuCrashed", false);
        if (tryGpu) {
            w.edit().putBoolean("gemmaGpuCrashed", true).commit();
            try { engine = open(new Backend.GPU()); gpu = true; }
            catch (Throwable e) { engine = null; }
        }
        if (engine == null) { engine = open(new Backend.CPU()); gpu = false; w.edit().putBoolean("gemmaGpuCrashed", tryGpu ? false : w.getBoolean("gemmaGpuCrashed", false)).commit(); }
    }
    private final android.content.SharedPreferences prefs;
    private boolean gpuConfirmed;

    private Engine open(Backend backend) throws Exception {
        Engine e = new Engine(new EngineConfig(file.getAbsolutePath(), backend, null, null, 4096, null, cache));
        e.initialize();
        return e;
    }

    /** One independent request: the system text, the user text and a token limit. */
    String ask(String system, String text, int maxTokens) throws Exception {
        try {
            String out = once(system, text, maxTokens);
            if (gpu && !gpuConfirmed) { gpuConfirmed = true; prefs.edit().putBoolean("gemmaGpuCrashed", false).apply(); }
            return out;
        }
        catch (Exception first) {
            if (!gpu) throw first;
            // Some phones load the GPU but fail on the first answer: fall back to the processor once.
            try { engine.close(); } catch (Throwable ignored) { }
            engine = open(new Backend.CPU()); gpu = false;
            return once(system, text, maxTokens);
        }
    }

    private String once(String system, String text, int maxTokens) throws Exception {
        ConversationConfig config = new ConversationConfig(Contents.Companion.of(system),
                Collections.emptyList(), Collections.emptyList(), new SamplerConfig(40, 0.9, 0.3, 0));
        try (Conversation conversation = engine.createConversation(config)) {
            Message m = conversation.sendMessage(text, Collections.emptyMap(),
                    new RepetitionPenaltyConfig(1.1f), new NoRepeatNgramConfig(6), null, Math.max(16, maxTokens));
            String out = text(m).trim();
            if (out.isEmpty()) throw new java.io.IOException("Respuesta vacía.");
            return out;
        }
    }

    /** Plain text of an answer (toString gives it; older builds print the data class instead). */
    private static String text(Message m) {
        String s = String.valueOf(m);
        if (!s.startsWith("Message(")) return s;
        StringBuilder b = new StringBuilder();
        for (Object part : m.getContents().getContents()) {
            try { b.append(part.getClass().getMethod("getText").invoke(part)); } catch (Exception ignored) { }
        }
        return b.toString();
    }

    @Override public void close() {
        if (engine != null) { try { engine.close(); } catch (Throwable ignored) { } engine = null; }
    }
}
