package com.clipstudio.local;

import android.os.Bundle;
import java.util.ArrayDeque;

/** Undo / redo of a clip's edits (trim, subtitles, colors, look): up to 60 steps; equal states are not repeated. */
final class EditHistory {
    private final ArrayDeque<Bundle> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Bundle now;
    /** True while a past state is being put back (its own changes are not recorded). */
    boolean applying;

    private static String key(Bundle b) {
        return b.getString("start") + "|" + b.getString("end") + "|" + b.getString("caption") + "|" + b.getInt("colorValue") + "|"
                + b.getInt("style") + "|" + b.getInt("font") + "|" + ClipLook.read(b).key();
    }
    /** @return true when it was a real change (the buttons need repainting). */
    boolean record(Bundle state) {
        if (applying) return false;
        if (now != null && key(now).equals(key(state))) return false;
        if (now != null) { undo.push(now); while (undo.size() > 60) undo.removeLast(); redo.clear(); }
        now = state;
        return true;
    }
    void reset() { undo.clear(); redo.clear(); now = null; }
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }
    /** The state to put back, or null. */
    Bundle undo() { if (undo.isEmpty()) return null; redo.push(now); return undo.pop(); }
    Bundle redo() { if (redo.isEmpty()) return null; undo.push(now); return redo.pop(); }
    /** The state that was just put back becomes the current one. */
    void applied(Bundle b) { now = b; }
}
