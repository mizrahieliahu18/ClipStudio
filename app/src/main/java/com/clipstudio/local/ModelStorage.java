package com.clipstudio.local;

import android.content.Context;
import java.io.File;

/**
 * The writers that lived in the phone (Gemma, Qwen), the finder by topic and the small Whispers are not used any more:
 * Gemini writes and hears. Their files (up to 7 GB) are erased by themselves. Whisper Turbo stays: it times the subtitles.
 */
final class ModelStorage {
    private ModelStorage() { }
    private static final String[] GONE = {"gemma-4-E2B-it.litertlm", "Qwen3.5-4B-Q4_K_M.gguf", "Qwen3.5-2B-Q4_K_M.gguf", "Qwen3-4B-Q4_K_M.gguf", "Qwen3-1.7B-Q4_K_M.gguf"};

    /** Erases what is left of them; how many bytes it freed. Touches nothing else: only these names. */
    static long clean(Context c) {
        long freed = 0; File root = c.getFilesDir();
        for (String name : GONE) freed += drop(new File(root, name)) + drop(new File(root, name + ".part"));
        for (WhisperEngine.Model m : new WhisperEngine.Model[]{WhisperEngine.Model.TINY, WhisperEngine.Model.BASE, WhisperEngine.Model.SMALL}) freed += drop(new File(root, m.fileName));
        File semantic = new File(root, "semantic"); File[] in = semantic.listFiles();
        if (in != null) { for (File f : in) freed += drop(f); semantic.delete(); }
        // What the phone's Gemma kept ready to open faster, and Google's test.
        File[] cache = c.getCacheDir().listFiles();
        if (cache != null) for (File f : cache) if (f.isFile() && (f.getName().startsWith("gemma-4-E2B-it") || f.getName().equals("google-ear.pcm"))) freed += drop(f);
        return freed;
    }
    private static long drop(File f) { long size = f.isFile() ? f.length() : 0; return size > 0 && f.delete() ? size : 0; }
    static String size(long bytes) { return bytes >= 1_000_000_000L ? String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9) : Math.round(bytes / 1e6) + " MB"; }
}
