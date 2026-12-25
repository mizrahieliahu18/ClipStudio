package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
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
    static void dictionary(Activity a,android.content.SharedPreferences prefs,Runnable changed,Runnable fromWord) {
        List<String[]> rules=new ArrayList<>();
        for(String line:prefs.getString("dictionary","").split("\\r?\\n")){int i=line.indexOf('=');
            if(i>0&&!line.substring(i+1).trim().isEmpty())rules.add(new String[]{line.substring(0,i).trim(),line.substring(i+1).trim()});}
        final String before=prefs.getString("dictionary","");
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText heard=field(a,form,"Se escucha así","");
        EditText written=field(a,form,"Se escribe así","");
        TextView add=new TextView(a);add.setText("Agregar corrección");add.setTextSize(16);add.setGravity(Gravity.CENTER);
        add.setTextColor(StudioUi.ON_ACCENT);add.setBackground(StudioUi.shape(a,StudioUi.ACCENT,0,26));
        add.setTypeface(StudioUi.medium());StudioUi.pressable(add);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,StudioUi.dp(a,52));ap.topMargin=StudioUi.dp(a,14);form.addView(add,ap);
        TextView count=new TextView(a);count.setTextSize(13);count.setTextColor(StudioUi.ACCENT);count.setPadding(0,StudioUi.dp(a,24),0,StudioUi.dp(a,8));form.addView(count);
        String[] query={""};
        Runnable[] refresh=new Runnable[1];
        EditText find=StudioUi.search(a,"Buscar en tu diccionario",q->{query[0]=q;if(refresh[0]!=null)refresh[0].run();});
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.bottomMargin=StudioUi.dp(a,10);form.addView(find,fp);
        LinearLayout list=new LinearLayout(a);list.setOrientation(LinearLayout.VERTICAL);form.addView(list);
        TextView foot=new TextView(a);foot.setTextSize(13);foot.setTextColor(StudioUi.MUTED);foot.setPadding(0,StudioUi.dp(a,14),0,0);
        foot.setText("Valen para clases, clips y libros, también los que ya tienes.");form.addView(foot);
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
                to.setTypeface(StudioUi.medium());texts.addView(to);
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
        sheet.setTitle("Nombres y términos");
        sheet.setMessage("Si escribe mal una palabra, enséñale cómo va. También puede sacarlas de un Word que ya corregiste.")
            .setView(form).setNegativeButton("Sacarlas de un Word",(d,w)->fromWord.run()).setPositiveButton("Listo",null);
        sheet.setOnDismissListener(d->{if(!prefs.getString("dictionary","").equals(before))changed.run();});
        sheet.show();
    }
    /** What he always wants in a Word or a folleto, in his words. Empty = the app's own rules only. */
    static void writingStyle(Activity a,java.util.function.Consumer<String> saved) {
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText text=StudioUi.edit(a);text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(6);text.setGravity(Gravity.TOP);text.setText(WritingStyle.usesOwn(a)?WritingStyle.own(a):"");
        text.setHint("Ej.: habla de «nosotros», párrafos cortos, cada cita con su lugar al final…");
        StudioUi.field(text);form.addView(text);
        TextView help=new TextView(a);help.setTextSize(13);help.setTextColor(StudioUi.MUTED);help.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,10),0,0);help.setLineSpacing(0,1.2f);
        help.setText("Escribe ideas sueltas y toca «Ordenar con Gemini»: las convierte en instrucciones claras. Si lo dejas vacío, solo usa lo que aprendió de tus libros.");
        form.addView(help);
        TextView improve=ReaderKit.pill(a,"Ordenar con Gemini",false,()->{});form.addView(improve,ReaderKit.wide(a,48,14));
        improve.setOnClickListener(v->{
            String notes=text.getText().toString().trim();
            if(notes.length()<5){help.setTextColor(Sheet.DANGER);help.setText("Escribe primero algunas ideas de cómo quieres que escriba.");return;}
            String key=GeminiWriter.key(a);
            if(key.isEmpty()){help.setTextColor(Sheet.DANGER);help.setText("Para esto falta tu clave de Gemini: Ajustes, Clave de Gemini.");return;}
            help.setTextColor(StudioUi.MUTED);help.setText("Ordenando tus ideas…");improve.setEnabled(false);
            new Thread(()->{String out=null,err=null;try{out=GeminiWriter.improveStyle(key,notes);}catch(Exception e){err=e.getMessage();}
                final String o=out,er=err;a.runOnUiThread(()->{improve.setEnabled(true);
                    if(o!=null){text.setText(o);help.setTextColor(StudioUi.ACCENT);help.setText("Listo. Revísalo y ajústalo si quieres.");}
                    else{help.setTextColor(Sheet.DANGER);help.setText(er==null?"No se pudo.":er);}});},"style").start();
        });
        new Sheet(a).setTitle("Instrucciones para Word y folletos").setView(form).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{
            String t=text.getText().toString().trim();WritingStyle.setOwn(a,!t.isEmpty(),t);saved.accept(t.isEmpty()?"Quitaste tus instrucciones.":"Instrucciones guardadas.");}).show();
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
            +"El uso gratis se renueva cada día. Si se acaba, tus tareas esperan y siguen solas a las 3:10. La clave se guarda solo en este aparato. Para quitarla, deja el espacio vacío y toca Guardar.");
        form.addView(how);
        TextView state=new TextView(a);state.setTextSize(14);state.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,14),0,0);state.setVisibility(android.view.View.GONE);
        form.addView(state,1+form.indexOfChild(key));
        Sheet sheet=new Sheet(a);sheet.setTitle("Clave de Gemini");
        sheet.setMessage("Gemini escucha tus clases, las escribe y traduce tus libros. Sin la clave, solo funcionan los clips.").setView(form)
            .setNegativeButton("Cancelar",null)
            .setPositiveManual("Guardar",()->{
                String k=key.getText().toString().trim().replaceAll("\\s+","");
                if(k.isEmpty()&&!GeminiWriter.key(a).isEmpty()){remove(a,"¿Quitar tu clave de Gemini?","Sin ella no se escriben clases ni se traducen libros. Tus proyectos no se borran.",()->{GeminiWriter.setKey(a,"");sheet.dismiss();changed.run();note.accept("Clave quitada.");});return;}
                state.setVisibility(android.view.View.VISIBLE);
                if(k.equals(Credit.key(a))&&!k.isEmpty()){state.setTextColor(Sheet.DANGER);state.setText("Esa es la clave de tu crédito: aquí gastaría dinero en todo. Pega la gratis, la del proyecto «Default Gemini Project».");return;}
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
                        state.setTextColor(StudioUi.ACCENT);state.setText(err==null?"Listo: Gemini ya funciona.":"Clave guardada. "+err);
                        state.postDelayed(sheet::dismiss,1400);
                    });
                },"gemini-check").start();
            });
        sheet.show();
    }
    /** A key goes away only by emptying its field, and after asking: the button to remove it was where «Cancelar» always is. */
    private static void remove(Activity a,String title,String what,Runnable yes){
        new Sheet(a).setTitle(title).setMessage(what).setNegativeButton("Cancelar",null).setPositiveButton("Quitar",(d,w)->yes.run()).show();
    }
    /** The key of a Google project with payments, and how much a month may be used. */
    static void credit(Activity a,Runnable changed,java.util.function.Consumer<String> note){
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);boolean had=!Credit.key(a).isEmpty();
        EditText key=field(a,form,"La clave de tu crédito","Pega aquí la otra clave");
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setTypeface(Typeface.DEFAULT);key.setText(Credit.key(a));
        EditText limit=field(a,form,"Lo más que puede gastar al mes, en dólares","8");limit.setInputType(InputType.TYPE_CLASS_NUMBER);limit.setText(String.valueOf(Credit.limit(a)));
        TextView state=new TextView(a);state.setTextSize(14);state.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,14),0,0);form.addView(state);
        if(had){state.setTextColor(StudioUi.TEXT);state.setText(Credit.line(a));}else state.setVisibility(android.view.View.GONE);
        TextView how=new TextView(a);how.setTextSize(13);how.setTextColor(StudioUi.MUTED);how.setPadding(StudioUi.dp(a,4),StudioUi.dp(a,14),0,0);how.setLineSpacing(0,1.2f);
        how.setText("Tiene que ser otra clave, de un proyecto aparte. Si activas pagos en el proyecto de tu clave gratis, esa clave pierde lo gratis.\n\nLa app cuenta lo gastado y se detiene en tu tope. Pon también un tope en aistudio.google.com, en Gasto: ese lo cuida Google.\n\nPara quitarla, deja el espacio vacío y toca Guardar.");
        form.addView(how);
        Sheet sheet=new Sheet(a);sheet.setTitle("Crédito de tu plan de Google");
        sheet.setMessage("Solo se usa para clases: cuando los mejores Gemini gratis están llenos o ya no tienen cupo, el Word lo siguen escribiendo ellos con tu crédito. Tus libros nunca lo gastan.").setView(form)
            .setNegativeButton("Cancelar",null)
            .setPositiveManual("Guardar",()->{
                String k=key.getText().toString().trim().replaceAll("\\s+",""),n=limit.getText().toString().trim();
                if(k.isEmpty()&&had){remove(a,"¿Quitar tu crédito?","Tus clases vuelven a esperar a lo gratis cuando Google esté lleno.",()->{Credit.set(a,"",Credit.limit(a));sheet.dismiss();changed.run();note.accept("Crédito quitado.");});return;}
                state.setVisibility(android.view.View.VISIBLE);state.setTextColor(Sheet.DANGER);
                if(k.length()<20){state.setText("Esa clave está incompleta. Cópiala completa desde AI Studio.");return;}
                if(k.equals(GeminiWriter.key(a))){state.setText("Esa es tu clave gratis. Aquí va la otra, la del proyecto con crédito.");return;}
                if(!n.matches("[1-9]\\d{0,2}")){state.setText("Escribe un tope de 1 dólar o más, sin centavos.");return;}
                if(testingKey)return;testingKey=true;
                state.setTextColor(StudioUi.MUTED);state.setText("Probando la clave con Google…");
                new Thread(()->{
                    String error=null;
                    try{GeminiWriter.check(k);}catch(Exception e){error=e.getMessage()==null?"No hubo respuesta de Google.":e.getMessage();}
                    final String err=error;
                    a.runOnUiThread(()->{
                        testingKey=false;
                        if(err!=null){state.setTextColor(Sheet.DANGER);state.setText(err);return;}
                        Credit.set(a,k,Integer.parseInt(n));changed.run();
                        state.setTextColor(StudioUi.ACCENT);state.setText("Listo: tus clases ya no tienen que esperar tanto.");
                        state.postDelayed(sheet::dismiss,1400);
                    });
                },"credit-check").start();
            });
        sheet.show();
    }
}
