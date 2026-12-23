package com.clipstudio.local;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.*;
import java.util.*;

/**
 * Edit the subtitle you are hearing: the card follows the video and shows only the current phrase
 * as normal text. No timestamps, no symbols. Typing changes that phrase; timings stay as they were.
 */
final class PhraseCard extends LinearLayout {
    private final CaptionEditor.Host host;
    private final TextView counter;
    private final EditText text;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int index = -1;
    private boolean filling;
    private final Runnable commit = this::commitText;

    PhraseCard(Context c, CaptionEditor.Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        int pad = StudioUi.dp(c, 16);
        setPadding(pad, StudioUi.dp(c, 14), pad, StudioUi.dp(c, 12));
        setBackground(StudioUi.shape(c, StudioUi.SURFACE, StudioUi.BORDER, 16));

        counter = new TextView(c);
        counter.setTextSize(13);
        counter.setTextColor(StudioUi.MUTED);
        addView(counter);

        text = StudioUi.edit(c);
        text.setTextSize(18);
        text.setTextColor(StudioUi.TEXT);
        text.setHint("Aquí aparece la frase que se escucha");
        text.setHintTextColor(StudioUi.MUTED);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setBackground(null);
        text.setPadding(0, StudioUi.dp(c, 6), 0, StudioUi.dp(c, 6));
        text.setMinLines(2);
        addView(text, new LayoutParams(-1, -2));
        // Editing and playback are independent: writing pauses the video so the phrase stays put.
        text.setOnFocusChangeListener((v, focus) -> { if (focus) host.pause(); else commitText(); });
        text.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            public void onTextChanged(CharSequence s, int a, int b, int n) { }
            public void afterTextChanged(Editable e) {
                if (filling) return;
                handler.removeCallbacks(commit);
                handler.postDelayed(commit, 500);
            }
        });

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(-1, -2));
        arrow(row, R.drawable.ic_chevron_left, "Frase anterior", () -> jump(-1));
        arrow(row, R.drawable.ic_chevron, "Frase siguiente", () -> jump(1));
        action(row, "Dividir", this::split);
        action(row, "Unir", this::merge);
        action(row, "Borrar", this::delete);
    }

    /** Square 44 dp arrow, so labels never wrap on narrow phones. */
    private void arrow(LinearLayout row, int symbol, String description, Runnable run) {
        Context c = getContext();
        TextView b = new TextView(c);
        b.setText(StudioUi.icon(c, symbol, 24, StudioUi.TEXT));
        b.setTextSize(24);
        b.setTextColor(StudioUi.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(description);
        b.setBackground(StudioUi.shape(c, StudioUi.SURFACE_HI, 0, 12));
        b.setClickable(true);
        b.setOnClickListener(v -> run.run());
        StudioUi.pressable(b);
        LayoutParams p = new LayoutParams(StudioUi.dp(c, 44), StudioUi.dp(c, 44));
        p.rightMargin = StudioUi.dp(c, 8);
        row.addView(b, p);
    }

    private void action(LinearLayout row, String label, Runnable run) {
        TextView b = new TextView(getContext());
        b.setText(label);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setTextColor(StudioUi.ACCENT);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(StudioUi.dp(getContext(), 44));
        b.setPadding(StudioUi.dp(getContext(), 6), 0, StudioUi.dp(getContext(), 6), 0);
        b.setOnClickListener(v -> run.run());
        b.setClickable(true);
        StudioUi.pressable(b);
        row.addView(b, new LayoutParams(0, -2, 1));
    }

    /** Called by the preview loop with the clip-relative playback time. */
    private int pinned = -1;

    void follow(double seconds) {
        if (text.hasFocus()) return; // never replace what the user is typing
        List<Captions.Cue> cues = safeRead();
        // After an arrow tap the video lands on the nearest keyframe, often a little before the
        // phrase. Keep the chosen phrase until playback really moves away from it.
        if (pinned >= 0 && pinned < cues.size()) {
            Captions.Cue p = cues.get(pinned);
            if (seconds >= p.start - 1.5 && seconds <= p.end + 0.05) { show(cues, pinned); return; }
            pinned = -1;
        }
        int found = -1;
        for (int i = 0; i < cues.size(); i++) if (seconds >= cues.get(i).start - 0.05) found = i;
        show(cues, found);
    }

    private void show(List<Captions.Cue> cues, int at) {
        if (cues.isEmpty()) { index = -1; counter.setText("Sin subtítulos todavía"); fill(""); return; }
        at = Math.max(0, Math.min(cues.size() - 1, at));
        counter.setText("Frase " + (at + 1) + " de " + cues.size());
        if (at != index || !text.getText().toString().equals(cues.get(at).text)) {
            index = at;
            fill(cues.get(at).text);
        }
    }

    private void fill(String value) {
        filling = true;
        text.setText(value);
        filling = false;
    }

    private List<Captions.Cue> safeRead() {
        try { return new ArrayList<>(host.read()); } catch (Exception e) { return new ArrayList<>(); }
    }

    private void commitText() {
        List<Captions.Cue> cues = safeRead();
        if (index < 0 || index >= cues.size()) return;
        String value = text.getText().toString().trim().replaceAll("\\s+", " ");
        Captions.Cue old = cues.get(index);
        if (value.equals(old.text)) return;
        if (value.isEmpty()) return; // use "Borrar" to remove a phrase
        boolean sameWords = Captions.words(value).length == Captions.words(old.text).length;
        cues.set(index, new Captions.Cue(old.start, old.end, value, sameWords ? old.wordStarts : null));
        host.write(cues);
    }

    private void jump(int step) {
        commitText();
        text.clearFocus();
        List<Captions.Cue> cues = safeRead();
        if (cues.isEmpty()) return;
        int next = Math.max(0, Math.min(cues.size() - 1, index + step));
        pinned = next;
        show(cues, next);
        host.seek(cues.get(next).start + 0.05);
        host.pause();
    }

    private void split() {
        commitText();
        List<Captions.Cue> cues = safeRead();
        if (index < 0 || index >= cues.size()) return;
        Captions.Cue cue = cues.get(index);
        String value = cue.text;
        int cut = text.getSelectionStart();
        if (cut <= 0 || cut >= value.length()) cut = value.length() / 2;
        int space = value.lastIndexOf(' ', cut);
        if (space <= 0) space = value.indexOf(' ', cut);
        if (space <= 0) { host.error("La frase es muy corta para dividirla."); return; }
        String left = value.substring(0, space).trim(), right = value.substring(space).trim();
        double middle = cue.start + (cue.end - cue.start) * left.length() / Math.max(1, value.length());
        cues.set(index, new Captions.Cue(cue.start, middle, left, null));
        cues.add(index + 1, new Captions.Cue(middle, cue.end, right, null));
        host.write(cues);
        show(cues, index);
    }

    private void merge() {
        commitText();
        List<Captions.Cue> cues = safeRead();
        if (index < 0 || index + 1 >= cues.size()) { host.error("No hay una frase siguiente para unir."); return; }
        Captions.Cue a = cues.get(index), b = cues.get(index + 1);
        cues.set(index, new Captions.Cue(a.start, b.end, a.text + " " + b.text, null));
        cues.remove(index + 1);
        host.write(cues);
        show(cues, index);
    }

    private void delete() {
        List<Captions.Cue> cues = safeRead();
        if (index < 0 || index >= cues.size()) return;
        cues.remove(index);
        host.write(cues);
        text.clearFocus();
        show(cues, index);
    }
}
