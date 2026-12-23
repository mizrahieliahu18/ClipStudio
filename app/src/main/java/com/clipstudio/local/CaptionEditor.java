package com.clipstudio.local;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CaptionEditor extends LinearLayout {
    interface Host {
        List<Captions.Cue> read();
        void write(List<Captions.Cue> cues);
        void seek(double seconds);
        double position();
        double duration();
        void error(String message);
        default void pause() { }
        /** Show this moment without playing (while dragging). */
        default void peek(double seconds) { seek(seconds); }
    }

    private final Host host;
    private boolean busy;

    CaptionEditor(Context context, Host host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
    }

    void setBusy(boolean value) {
        busy = value;
        setChildrenEnabled(this, !value);
    }

    private void setChildrenEnabled(android.view.ViewGroup parent, boolean enabled) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            android.view.View child = parent.getChildAt(i);
            child.setEnabled(enabled);
            if (child instanceof android.view.ViewGroup) {
                setChildrenEnabled((android.view.ViewGroup)child, enabled);
            }
        }
    }

    void refresh() {
        removeAllViews();
        List<Captions.Cue> cues;
        try {
            cues = host.read();
        } catch (Exception e) {
            TextView message = new TextView(getContext());
            message.setText("Revisa el intervalo o el texto avanzado: " + e.getMessage());
            addView(message);
            return;
        }
        if (cues.isEmpty()) {
            TextView hint = new TextView(getContext());
            hint.setText("Transcribe un clip o añade una frase manualmente.");
            addView(hint);
        }
        for (int i = 0; i < cues.size(); i++) {
            final int index = i;
            Captions.Cue cue = cues.get(i);
            LinearLayout card = new LinearLayout(getContext());
            card.setOrientation(VERTICAL);
            card.setPadding(16, 10, 16, 12);
            card.setBackground(StudioUi.shape(getContext(), StudioUi.SURFACE, StudioUi.BORDER, 12));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = 10;
            addView(card, params);
            TextView time = new TextView(getContext());
            time.setText("Frase " + (i + 1));
            time.setTextColor(StudioUi.MUTED);
            card.addView(time);
            TextView text = new TextView(getContext());
            text.setText(cue.text);
            text.setTextSize(18);
            card.addView(text);
            text.setOnClickListener(v -> edit(index));
            LinearLayout row = new LinearLayout(getContext());
            card.addView(row);
            action(row, "Ver", () -> host.seek(cue.start));
            action(row, "Editar", () -> edit(index));
            action(row, StudioUi.icon(getContext(), R.drawable.ic_dots, 22, StudioUi.TEXT), () -> menu(index));
        }
        Button add = new Button(getContext());
        add.setText("Añadir frase en este punto");
        StudioUi.button(add, false);
        addView(add);
        add.setOnClickListener(v -> edit(-1));
        setChildrenEnabled(this, !busy);
    }

    private void action(LinearLayout row, CharSequence title, Runnable run) {
        Button b = new Button(getContext());
        b.setText(title); if (title.toString().trim().replace("\u00a0", "").isEmpty()) b.setContentDescription("Más opciones");
        StudioUi.button(b, false);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        b.setOnClickListener(v -> {
            if (!busy) run.run();
        });
    }

    private double parse(EditText field) {
        return Double.parseDouble(field.getText().toString().trim());
    }

    void edit(int index) {
        if (busy) return;
        List<Captions.Cue> list;
        try { list = new ArrayList<>(host.read()); }
        catch (Exception e) { host.error(e.getMessage()); return; }
        if (index >= list.size()) return;
        double duration = host.duration();
        if (duration <= 0) { host.error("Selecciona primero un video y un intervalo."); return; }
        Captions.Cue original = index < 0 ? null : list.get(index);
        double position = Math.max(0, Math.min(duration, host.position()));
        if (index < 0 && position >= duration) position = Math.max(0, duration - 1);
        LinearLayout form = new LinearLayout(getContext());
        form.setOrientation(VERTICAL);
        EditText text = StudioUi.edit(getContext());
        StudioUi.field(text);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setHint("Texto de la frase");
        if (original != null) text.setText(original.text);
        form.addView(text);
        EditText a = timeField(form, "Empieza en (segundos del clip)", original == null ? position : original.start);
        EditText b = timeField(form, "Termina en (segundos del clip)", original == null
                ? Math.min(duration, position + 3) : original.end);
        LinearLayout marks = new LinearLayout(getContext());
        form.addView(marks);
        action(marks, "Inicio aquí", () -> a.setText(String.format(Locale.US, "%.2f", host.position())));
        action(marks, "Fin aquí", () -> b.setText(String.format(Locale.US, "%.2f", host.position())));
        Sheet dialog = new Sheet(getContext());
        dialog.setTitle(index < 0 ? "Nueva frase" : "Editar frase");
        dialog.setView(form).setNegativeButton("Cancelar", null).setPositiveManual("Guardar", () -> {
            try {
                double start = parse(a), end = parse(b);
                String value = text.getText().toString().trim().replaceAll("\\s+", " ");
                if (!Double.isFinite(start) || !Double.isFinite(end) || start < 0
                        || end <= start || end > duration + 0.001 || value.isEmpty()) {
                    throw new IllegalArgumentException("Introduce texto y un intervalo válido.");
                }
                double[] words = Captions.editedWordStarts(original, start, end, value);
                Captions.Cue updated = new Captions.Cue(start, end, value, words);
                if (index >= 0) list.set(index, updated);
                else list.add(updated);
                list.sort(java.util.Comparator.comparingDouble(c -> c.start));
                Captions.parse(Captions.serialize(list), duration);
                host.write(list);
                dialog.dismiss();
            } catch (Exception e) {
                text.setError(e.getMessage() == null ? "Datos incorrectos" : e.getMessage());
            }
        });
        dialog.show();
    }

    private EditText timeField(LinearLayout form, String title, double value) {
        TextView label = new TextView(getContext());
        label.setText(title);
        label.setTextSize(13); label.setTextColor(StudioUi.MUTED); label.setPadding(StudioUi.dp(getContext(), 4), StudioUi.dp(getContext(), 12), 0, StudioUi.dp(getContext(), 6));
        form.addView(label);
        EditText e = StudioUi.edit(getContext());
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(String.format(Locale.US, "%.2f", value));
        StudioUi.field(e);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = StudioUi.dp(getContext(), 4);
        form.addView(e, p);
        return e;
    }

    private void menu(int index) {
        if (busy) return;
        new Sheet(getContext()).setTitle("Frase")
                .setItems(new String[]{"Marcar inicio aquí", "Marcar fin aquí", "Dividir aquí",
                        "Unir con la siguiente", "Eliminar"}, (d, selection) -> {
                    try {
                        List<Captions.Cue> list = new ArrayList<>(host.read());
                        Captions.Cue c = list.get(index);
                        double point = host.position();
                        if (selection == 0) list.set(index, new Captions.Cue(point, c.end, c.text));
                        else if (selection == 1) list.set(index, new Captions.Cue(c.start, point, c.text));
                        else if (selection == 2) {
                            String[] words = Captions.words(c.text);
                            if (point <= c.start || point >= c.end || words.length < 2) {
                                throw new IllegalArgumentException("Marca un punto dentro de la frase con dos o más palabras.");
                            }
                            int split = Math.max(1, Math.min(words.length - 1, Captions.activeWord(c, point)));
                            String left = String.join(" ", java.util.Arrays.copyOfRange(words, 0, split));
                            String right = String.join(" ", java.util.Arrays.copyOfRange(words, split, words.length));
                            list.set(index, new Captions.Cue(c.start, point, left));
                            list.add(index + 1, new Captions.Cue(point, c.end, right));
                        } else if (selection == 3) {
                            if (index + 1 >= list.size()) throw new IllegalArgumentException("No hay otra frase.");
                            Captions.Cue next = list.remove(index + 1);
                            list.set(index, new Captions.Cue(c.start, next.end, c.text + " " + next.text));
                        } else {
                            list.remove(index);
                        }
                        Captions.parse(Captions.serialize(list), host.duration());
                        host.write(list);
                    } catch (Exception e) { host.error(e.getMessage()); }
                }).show();
    }
}
