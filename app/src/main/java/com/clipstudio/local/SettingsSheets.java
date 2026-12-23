package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Ajustes: the dictionary of corrections and the writing style. */
final class SettingsSheets {
    private SettingsSheets() { }
    static EditText field(Activity a,LinearLayout form,String label,String hint){
        TextView l=new TextView(a);l.setText(label);l.setTextSize(13);l.setTextColor(StudioUi.MUTED);
        l.setPadding(StudioUi.dp(a,4),form.getChildCount()==0?0:StudioUi.dp(a,12),0,StudioUi.dp(a,6));form.addView(l);
        EditText e=StudioUi.edit(a);e.setSingleLine(true);e.setHint(hint);StudioUi.field(e);e.setTextSize(17);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(e,new LinearLayout.LayoutParams(-1,StudioUi.dp(a,54)));
        return e;
    }
    /** Two clear boxes (how it is heard / how it is written) and the saved list below. */
    static void dictionary(Activity a,android.content.SharedPreferences prefs,Runnable changed) {
        List<String[]> rules=new ArrayList<>();
        for(String line:prefs.getString("dictionary","").split("\\r?\\n")){int i=line.indexOf('=');
            if(i>0&&!line.substring(i+1).trim().isEmpty())rules.add(new String[]{line.substring(0,i).trim(),line.substring(i+1).trim()});}
        final String before=prefs.getString("dictionary","");
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText heard=field(a,form,"Se escucha así","");
        EditText written=field(a,form,"Se escribe así","");
        TextView add=new TextView(a);add.setText("Agregar corrección");add.setTextSize(16);add.setGravity(Gravity.CENTER);
        add.setTextColor(StudioUi.ON_ACCENT);add.setBackground(StudioUi.shape(a,StudioUi.ACCENT,0,26));
        add.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));StudioUi.pressable(add);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,StudioUi.dp(a,52));ap.topMargin=StudioUi.dp(a,14);form.addView(add,ap);
        TextView count=new TextView(a);count.setTextSize(13);count.setTextColor(StudioUi.ACCENT);count.setPadding(0,StudioUi.dp(a,24),0,StudioUi.dp(a,8));form.addView(count);
        String[] query={""};
        Runnable[] refresh=new Runnable[1];
        EditText find=StudioUi.search(a,"Buscar en tu diccionario",q->{query[0]=q;if(refresh[0]!=null)refresh[0].run();});
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.bottomMargin=StudioUi.dp(a,10);form.addView(find,fp);
        LinearLayout list=new LinearLayout(a);list.setOrientation(LinearLayout.VERTICAL);form.addView(list);
        TextView foot=new TextView(a);foot.setTextSize(13);foot.setTextColor(StudioUi.MUTED);foot.setPadding(0,StudioUi.dp(a,14),0,0);
        foot.setText("Tus correcciones se aplican también a los clips que ya tienes.");form.addView(foot);
        Runnable persist=()->{List<String> lines=new ArrayList<>();for(String[] r:rules)lines.add(r[0]+" = "+r[1]);prefs.edit().putString("dictionary",String.join("\n",lines)).apply();};
        refresh[0]=()->{
            list.removeAllViews();
            count.setText(rules.isEmpty()?"Todavía no agregas correcciones":"Tus correcciones · "+rules.size());
            find.setVisibility(rules.size()>3?android.view.View.VISIBLE:android.view.View.GONE);
            String q=StudioUi.fold(query[0]).trim();int shown=0;
            for(int i=rules.size()-1;i>=0;i--){
                String[] r=rules.get(i);
                if(!q.isEmpty()&&!StudioUi.fold(r[0]).contains(q)&&!StudioUi.fold(r[1]).contains(q))continue;
                shown++;
                LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,16));row.setPadding(StudioUi.dp(a,16),StudioUi.dp(a,10),StudioUi.dp(a,6),StudioUi.dp(a,10));
                LinearLayout texts=new LinearLayout(a);texts.setOrientation(LinearLayout.VERTICAL);
                TextView from=new TextView(a);from.setText(r[0]);from.setTextSize(13);from.setTextColor(StudioUi.MUTED);
                from.setPaintFlags(from.getPaintFlags()|android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);texts.addView(from);
                TextView to=new TextView(a);to.setText(r[1]);to.setTextSize(17);to.setTextColor(StudioUi.TEXT);
                to.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));texts.addView(to);
                row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
                TextView remove=new TextView(a);remove.setText(StudioUi.icon(a,R.drawable.ic_close,18,StudioUi.MUTED));remove.setTextSize(16);remove.setTextColor(StudioUi.MUTED);
                remove.setGravity(Gravity.CENTER);remove.setContentDescription("Quitar "+r[1]);StudioUi.pressable(remove);
                // Asks first: one tap on the ✕ by mistake used to take it away.
                remove.setOnClickListener(v->new Sheet(a).setTitle("¿Quitar esta corrección?").setMessage(r[0]+"  →  "+r[1])
                        .setNegativeButton("Dejarla",null).setPositiveButton("Quitar",(x,y)->{rules.remove(r);persist.run();refresh[0].run();}).show());
                row.addView(remove,new LinearLayout.LayoutParams(StudioUi.dp(a,48),StudioUi.dp(a,48)));
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);list.addView(row,rp);
            }
            if(shown==0&&!q.isEmpty()){TextView none=new TextView(a);none.setText("No hay ninguna corrección con «"+query[0].trim()+"».");
                none.setTextColor(StudioUi.MUTED);none.setTextSize(14);none.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,6),0,0);list.addView(none);}
        };
        add.setOnClickListener(v->{
            String f=heard.getText().toString().trim().replace("=",""),t=written.getText().toString().trim().replace("=","");
            if(f.isEmpty()){heard.setError("Escribe cómo se escucha");return;}
            if(t.isEmpty()){written.setError("Escribe cómo se escribe");return;}
            rules.removeIf(r->r[0].equalsIgnoreCase(f));rules.add(new String[]{f,t});persist.run();
            heard.setText("");written.setText("");heard.requestFocus();refresh[0].run();StudioUi.success(list);
        });
        refresh[0].run();
        Sheet sheet=new Sheet(a);
        sheet.setTitle("Diccionario");
        sheet.setMessage("Si los subtítulos escriben mal una palabra, enséñale cómo va.")
            .setView(form).setPositiveButton("Listo",null);
        sheet.setOnDismissListener(d->{if(!prefs.getString("dictionary","").equals(before))changed.run();});
        sheet.show();
    }
    /** By default the app's base style is used (hidden). A switch lets each person write in their own style. */
    static void writingStyle(Activity a,java.util.function.Consumer<String> saved) {
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,18));
        Switch own=new Switch(a);own.setChecked(WritingStyle.usesOwn(a));
        StudioUi.toggle(card,"Mis instrucciones adicionales","El protocolo de fidelidad sigue activo aunque desactives estas preferencias.",own);
        if(card.getChildCount()>0&&!(card.getChildAt(0)instanceof LinearLayout))card.getChildAt(0).setVisibility(android.view.View.GONE);
        StudioUi.item(form,"Protocolo editorial maestro","Siempre activo para el Word en español con Gemini",()->new Sheet(a)
                .setTitle("Protocolo editorial maestro").setMessage(EditorialProtocol.RULES)
                .setPositiveButton("Cerrar",null).show());
        form.addView(card,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout mine=new LinearLayout(a);mine.setOrientation(LinearLayout.VERTICAL);
        TextView l=new TextView(a);l.setText("Instrucciones adicionales");l.setTextSize(13);l.setTextColor(StudioUi.MUTED);l.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,18),0,StudioUi.dp(a,8));mine.addView(l);
        EditText text=StudioUi.edit(a);text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(6);text.setGravity(Gravity.TOP);text.setText(WritingStyle.own(a));
        text.setHint("Cómo quieres que escriba: tono, si habla de «nosotros» o «yo», cómo citar, largo de los párrafos…");
        StudioUi.field(text);mine.addView(text);
        TextView help=new TextView(a);help.setTextSize(13);help.setTextColor(StudioUi.MUTED);help.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,10),0,0);help.setLineSpacing(0,1.2f);
        help.setText("¿No sabes cómo describirlo? Escribe unas ideas sueltas y toca «Mejorar con IA»: Gemini las convierte en instrucciones claras.");
        mine.addView(help);
        TextView improve=new TextView(a);improve.setText("✦  Mejorar con IA");improve.setTextSize(15);improve.setGravity(Gravity.CENTER);
        improve.setTextColor(StudioUi.ACCENT);improve.setBackground(StudioUi.shape(a,0x00000000,StudioUi.ACCENT,24));
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,StudioUi.dp(a,48));ip.topMargin=StudioUi.dp(a,12);mine.addView(improve,ip);StudioUi.pressable(improve);
        improve.setOnClickListener(v->{
            String notes=text.getText().toString().trim();
            if(notes.length()<5){help.setTextColor(Sheet.DANGER);help.setText("Escribe primero algunas ideas de cómo quieres que escriba.");return;}
            String key=GeminiWriter.key(a);
            if(key.isEmpty()){help.setTextColor(Sheet.DANGER);help.setText("Para esto necesitas tu clave de Gemini (Ajustes → Redacción con Gemini).");return;}
            help.setTextColor(StudioUi.MUTED);help.setText("Mejorando con Gemini…");improve.setEnabled(false);
            new Thread(()->{String out=null,err=null;try{out=GeminiWriter.improveStyle(key,notes);}catch(Exception e){err=e.getMessage();}
                final String o=out,er=err;a.runOnUiThread(()->{improve.setEnabled(true);
                    if(o!=null){text.setText(o);help.setTextColor(StudioUi.ACCENT);help.setText("Listo. Revísalo y ajústalo si quieres.");}
                    else{help.setTextColor(Sheet.DANGER);help.setText(er==null?"No se pudo mejorar.":er);}});},"style").start();
        });
        form.addView(mine);
        Runnable paint=()->{boolean on=own.isChecked();mine.setAlpha(on?1f:0.35f);text.setEnabled(on);improve.setEnabled(on);
            mine.setVisibility(on?android.view.View.VISIBLE:android.view.View.GONE);};
        own.setOnCheckedChangeListener((b,c)->{paint.run();if(c)text.requestFocus();});
        paint.run();
        TextView sampleLabel=new TextView(a);sampleLabel.setText("Ejemplos de tus libros (solo de referencia: Gemini no los recibe, porque copiaba sus historias)");sampleLabel.setTextSize(13);
        sampleLabel.setTextColor(StudioUi.MUTED);sampleLabel.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,18),0,StudioUi.dp(a,8));form.addView(sampleLabel);
        EditText examples=StudioUi.edit(a);examples.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        examples.setMinLines(5);examples.setGravity(Gravity.TOP);examples.setText(WritingStyle.examples(a));StudioUi.field(examples);
        examples.setHint("Pega fragmentos que tú hayas aprobado. Solo se usan como ejemplo de estilo.");form.addView(examples);
        TextView sampleHelp=new TextView(a);sampleHelp.setText("Hasta 8,000 caracteres. Selecciona ejemplos variados, no libros enteros. Se envían a Gemini como referencia de estilo.");
        sampleHelp.setTextSize(13);sampleHelp.setTextColor(StudioUi.MUTED);form.addView(sampleHelp);
        Switch learn=new Switch(a);learn.setChecked(WritingStyle.learns(a));
        LinearLayout learnCard=new LinearLayout(a);learnCard.setOrientation(LinearLayout.VERTICAL);
        StudioUi.toggle(learnCard,"Aprender de mis correcciones","Usa las notas que decides guardar al valorar un Word. No entrena un modelo nuevo.",learn);
        form.addView(learnCard);
        StudioUi.item(form,"Ver correcciones guardadas","Consulta lo que se enviará como preferencia de redacción",()->{
            String notes=WordFeedback.hints(a);
            new Sheet(a).setTitle("Correcciones guardadas").setMessage(notes.isEmpty()?"Aún no hay notas.":notes).setPositiveButton("Cerrar",null).show();
        });
        Sheet sheet=new Sheet(a);sheet.setTitle("Estilo editorial");
        sheet.setView(form).setNegativeButton("Cancelar",null).setPositiveManual("Guardar",()->{
            String t=text.getText().toString().trim();
            if(own.isChecked()&&t.isEmpty()){help.setTextColor(Sheet.DANGER);help.setText("Escribe tu estilo o apaga el switch para usar el de la app.");return;}
            String samples=examples.getText().toString().trim();
            if(samples.length()>WritingStyle.EXAMPLE_LIMIT){examples.setError("Reduce los ejemplos a 8,000 caracteres.");return;}
            WritingStyle.setOwn(a,own.isChecked(),t);WritingStyle.setEditorial(a,samples,learn.isChecked());sheet.dismiss();
            saved.accept("Tu estilo editorial quedó guardado.");
        });
        sheet.show();
    }
    /** Only one key test at a time. */
    private static boolean testingKey;
    static void gemini(Activity a,Runnable changed,java.util.function.Consumer<String> note){
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText key=field(a,form,"Tu clave de Gemini","Pega aquí la clave");
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setTypeface(Typeface.DEFAULT);
        key.setText(GeminiWriter.key(a));
        TextView how=new TextView(a);how.setTextSize(13);how.setTextColor(StudioUi.MUTED);how.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,14),0,0);how.setLineSpacing(0,1.2f);
        how.setText("Cómo obtenerla (gratis, 2 min): entra a aistudio.google.com con tu cuenta de Google → «Get API key» → «Create API key» → cópiala y pégala aquí.\n\n"
            +"Sin internet, o si se acaba el uso gratuito, la app usa sola la IA del teléfono. La clave se guarda solo en este aparato. "
            +"El texto de la clase pasa por Google para redactarlo.");
        form.addView(how);
        TextView state=new TextView(a);state.setTextSize(14);state.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,14),0,0);state.setVisibility(android.view.View.GONE);
        form.addView(state,1+form.indexOfChild(key));
        Sheet sheet=new Sheet(a);sheet.setTitle("Redacción con Gemini");
        sheet.setMessage("El Word sale como en NotebookLM: completo, ordenado y con estructura de libro.").setView(form)
            .setNegativeButton(GeminiWriter.key(a).isEmpty()?"Cancelar":"Quitar clave",(d,w)->{if(!GeminiWriter.key(a).isEmpty()){GeminiWriter.setKey(a,"");changed.run();note.accept("Gemini desactivado.");}})
            .setPositiveManual("Guardar",()->{
                String k=key.getText().toString().trim().replaceAll("\\s+","");
                state.setVisibility(android.view.View.VISIBLE);
                if(k.length()<20){state.setTextColor(Sheet.DANGER);state.setText("Esa clave está incompleta. Cópiala completa desde AI Studio.");return;}
                if(testingKey)return;testingKey=true;
                state.setTextColor(StudioUi.MUTED);state.setText("Probando la clave con Google…");
                new Thread(()->{
                    String error=null;
                    try{GeminiWriter.check(k);}catch(Exception e){error=e.getMessage()==null?"No hubo respuesta de Google.":e.getMessage();}
                    final String err=error;
                    a.runOnUiThread(()->{
                        testingKey=false;
                        if(err!=null&&!err.contains("gratuito")){state.setTextColor(Sheet.DANGER);state.setText(err+(err.contains("respuesta")||err.contains("timeout")?" Revisa tu internet.":""));return;}
                        GeminiWriter.setKey(a,k);changed.run();
                        state.setTextColor(StudioUi.ACCENT);state.setText(err==null?"¡Listo! Gemini quedó activado.":"Clave guardada. "+err);
                        state.postDelayed(sheet::dismiss,1400);
                    });
                },"gemini-check").start();
            });
        sheet.show();
    }
}
