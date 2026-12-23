package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** "Papelera": its own screen, with a filter on top (Todo, Proyectos, Clips, Words, Folletos, Prompts). */
final class TrashSheet {
    private TrashSheet() { }
    static final String[] FILTERS={"Todo","Proyectos","Clips","Words","Folletos","Prompts"};
    private static String filter="Todo";
    /** Choosing rows to delete for good: what is chosen ("g:" a project, "e:" one copy) and every row on screen. */
    private static boolean selecting;
    private static final java.util.Set<String> chosen=new java.util.HashSet<>();
    private static void selectable(Activity a,android.view.View row,String key,java.util.List<String> keys){
        keys.add(key);
        if(!selecting)return;
        Runnable paint=()->row.setForeground(chosen.contains(key)?StudioUi.shape(a,0x00000000,StudioUi.ACCENT,12):null);
        paint.run();
        row.setOnClickListener(v->{if(!chosen.remove(key))chosen.add(key);paint.run();});
    }
    /** Deletes for good: the copy (or every copy of a project, with its picture). */
    private static void erase(Activity a,String key){
        try{
            if(key.startsWith("e:")){new java.io.File(key.substring(2)).delete();return;}
            java.io.File g=new java.io.File(key.substring(2));
            org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(g.toPath()),java.nio.charset.StandardCharsets.UTF_8));
            org.json.JSONArray files=o.optJSONArray("files");
            java.io.File dir=g.getParentFile().getParentFile();
            if(files!=null)for(int i=0;i<files.length();i++)new java.io.File(dir,files.optString(i)).delete();
            if(o.has("cover"))new java.io.File(o.optString("cover")).delete();
            g.delete();
        }catch(Exception ignored){}
    }

    /** What kind of thing a saved copy is, for the filter. */
    static String kindOf(History.Entry e){
        if(e.path.startsWith("prompts/"))return "Prompts";
        if(e.path.equals("folders.json"))return "Proyectos";
        if(e.path.startsWith("projects/"))return "Clips";
        if(e.path.startsWith("editorial/"))return e.why.contains("folleto")?"Folletos":"Words";
        return "Todo";
    }

    static void show(Activity a, Runnable restored){
        if(!(a instanceof MainActivity)){Snack.show(a,"Abre la papelera desde Ajustes.",null,null);return;}
        MainActivity act=(MainActivity)a;
        LinearLayout page=act.trashPage;page.removeAllViews();
        page.addView(StudioUi.back(act,"Ajustes",()->{selecting=false;chosen.clear();act.showPage(act.settingsPage);}));
        TextView head=new TextView(act);head.setText("Papelera");head.setTextSize(StudioUi.PAGE);head.setTextColor(StudioUi.TEXT);head.setTypeface(StudioUi.display(act));
        head.setPadding(act.dp(4),act.dp(6),0,act.dp(4));page.addView(head);
        TextView sub=new TextView(act);sub.setText("Lo que borras se guarda aquí 60 días. Toca uno para recuperarlo.");sub.setTextColor(StudioUi.MUTED);sub.setTextSize(13);
        sub.setPadding(act.dp(4),0,0,act.dp(12));page.addView(sub);
        // The filter: one row of chips.
        android.widget.HorizontalScrollView hs=new android.widget.HorizontalScrollView(act);hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=new LinearLayout(act);hs.addView(chips);
        for(String f:FILTERS){
            TextView c=new TextView(act);c.setText(f);c.setTextSize(14);c.setGravity(android.view.Gravity.CENTER);
            boolean on=f.equals(filter);
            c.setTextColor(on?StudioUi.ON_ACCENT:StudioUi.TEXT);c.setBackground(StudioUi.shape(act,on?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));
            c.setPadding(act.dp(16),act.dp(8),act.dp(16),act.dp(8));
            c.setOnClickListener(v->{filter=f;show(a,restored);});StudioUi.pressable(c);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);cp.rightMargin=act.dp(8);chips.addView(c,cp);
        }
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.bottomMargin=act.dp(14);page.addView(hs,hp);
        // Select (one, several or all) and delete for good.
        final java.util.List<String> keys=new java.util.ArrayList<>();
        LinearLayout tools=new LinearLayout(act);
        java.util.function.BiFunction<String,Runnable,TextView> pill=(label,run)->{TextView t=new TextView(act);t.setText(label);t.setTextSize(14);t.setTextColor(StudioUi.TEXT);
            t.setBackground(StudioUi.shape(act,StudioUi.SURFACE_HI,0,20));t.setPadding(act.dp(14),act.dp(8),act.dp(14),act.dp(8));t.setOnClickListener(v->run.run());StudioUi.pressable(t);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=act.dp(8);tools.addView(t,lp);return t;};
        if(!selecting)pill.apply("Seleccionar",()->{selecting=true;chosen.clear();show(a,restored);});
        else{
            pill.apply("Todos",()->{if(chosen.containsAll(keys))chosen.clear();else chosen.addAll(keys);show(a,restored);});
            TextView del=pill.apply("Eliminar",()->{
                if(chosen.isEmpty()){Snack.show(a,"Toca lo que quieres eliminar.",null,null);return;}
                new Sheet(a).setTitle("¿Eliminar definitivamente?").setMessage(chosen.size()+(chosen.size()==1?" elemento se borra":" elementos se borran")+" para siempre. No se puede deshacer.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(x,y)->{for(String k:chosen)erase(a,k);chosen.clear();selecting=false;Snack.show(a,"Eliminado.",null,null);show(a,restored);}).show();});
            del.setTextColor(StudioUi.ALERT);
            pill.apply("Cancelar",()->{selecting=false;chosen.clear();show(a,restored);});
        }
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.bottomMargin=act.dp(12);page.addView(tools,tp);
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);page.addView(box);
        java.util.List<History.Entry> all=History.all(a);
        final Sheet[] sheet=new Sheet[1];
        Runnable again=()->show(a,restored);
        java.text.DateFormat when=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        // A deleted project is one row: one tap brings back the project with everything that was inside.
        java.util.Set<String> grouped=new java.util.HashSet<>();
        for(org.json.JSONObject g:History.groups(a)){
            if(!filter.equals("Todo")&&!filter.equals("Proyectos")){org.json.JSONArray fs=g.optJSONArray("files");for(int i=0;i<fs.length();i++)grouped.add(fs.optString(i));continue;}
            org.json.JSONArray files=g.optJSONArray("files");int n=0;
            for(int i=0;i<files.length();i++){String f=files.optString(i);grouped.add(f);if(!f.endsWith(History.code("folders.json")))n++;}
            org.json.JSONObject folder=g.optJSONObject("folder");
            String title="Proyecto "+(folder==null?"":"«"+folder.optString("name")+"»");
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            TextView t=new TextView(a);t.setText(title);t.setTextColor(StudioUi.TEXT);t.setTextSize(15);t.setTypeface(StudioUi.display(a));row.addView(t);
            TextView d=new TextView(a);d.setText("Borrado con "+n+(n==1?" cosa adentro · ":" cosas adentro · ")+when.format(new java.util.Date(g.optLong("when"))));
            d.setTextColor(StudioUi.MUTED);d.setTextSize(13);row.addView(d);
            LinearLayout pl=new LinearLayout(a);pl.setGravity(android.view.Gravity.CENTER_VERTICAL);
            pl.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));pl.setPadding(StudioUi.dp(a,10),0,0,0);
            java.io.File pc=g.has("cover")?new java.io.File(g.optString("cover")):null;
            if(pc!=null&&pc.isFile()){android.widget.ImageView img=new android.widget.ImageView(a);img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setImageBitmap(android.graphics.BitmapFactory.decodeFile(pc.getPath()));img.setClipToOutline(true);img.setBackground(StudioUi.shape(a,StudioUi.SURFACE,0,10));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(StudioUi.dp(a,48),StudioUi.dp(a,64));ip.rightMargin=StudioUi.dp(a,2);pl.addView(img,ip);}
            pl.addView(row,new LinearLayout.LayoutParams(0,-2,1));
            pl.setOnClickListener(v->new Sheet(a).setTitle("¿Recuperar el proyecto?").setMessage(title+"\n\nVuelve con sus clips, Word y folleto.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(x,y)->{
                    try{ProjectFolders.bringBack(a,folder);History.restoreGroup(a,g);Snack.show(a,"Proyecto recuperado.",null,null);restored.run();again.run();}
                    catch(Exception ex){Snack.show(a,"No se pudo recuperar: "+ex.getMessage(),null,null);}}).show());
            StudioUi.pressable(pl);
            selectable(a,pl,"g:"+g.optString("file"),keys);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(pl,rp);
        }
        for(History.Entry e:all){
            if(grouped.contains(e.file.getName()))continue;
            if(!filter.equals("Todo")&&!kindOf(e).equals(filter))continue;
            String why=e.why.startsWith("eliminado")?"Borrado":e.why.equals("conflicto")?"Versión del otro aparato":"Versión anterior";
            // Cover on the left (when the clip had one), so it is easy to tell which clip it is.
            LinearLayout line=new LinearLayout(a);line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            java.io.File cover=History.cover(a,e);
            if(cover!=null){android.widget.ImageView img=new android.widget.ImageView(a);img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setImageBitmap(android.graphics.BitmapFactory.decodeFile(cover.getPath()));img.setClipToOutline(true);img.setBackground(StudioUi.shape(a,StudioUi.SURFACE,0,10));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(StudioUi.dp(a,48),StudioUi.dp(a,64));ip.rightMargin=StudioUi.dp(a,12);line.addView(img,ip);}
            else{
                // No picture kept (deleted before covers were saved, or a Word): an icon of what it is instead.
                String k=kindOf(e);
                android.widget.ImageView ic=new android.widget.ImageView(a);
                ic.setImageResource(k.equals("Clips")?R.drawable.ic_clip:k.equals("Prompts")?R.drawable.ic_translate:k.equals("Proyectos")?R.drawable.ic_tab_projects:R.drawable.ic_doc);
                ic.setColorFilter(StudioUi.ACCENT);ic.setScaleType(android.widget.ImageView.ScaleType.CENTER);
                ic.setBackground(StudioUi.shape(a,StudioUi.SURFACE,0,10));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(StudioUi.dp(a,48),StudioUi.dp(a,64));ip.rightMargin=StudioUi.dp(a,12);line.addView(ic,ip);}
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            line.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));line.setPadding(StudioUi.dp(a,10),0,0,0);
            TextView t=new TextView(a);t.setText(e.path.startsWith("prompts/")?"Prompt «"+Prompts.nameOf(e.file)+"»":e.name);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            TextView d=new TextView(a);d.setText(why+" · "+when.format(new java.util.Date(e.when)));d.setTextSize(13);d.setTextColor(StudioUi.MUTED);row.addView(d);
            line.setOnClickListener(v->new Sheet(a).setTitle("¿Recuperar?").setMessage(e.name+"\n\nVuelve a quedar como estaba ese día.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(x,y)->{
                    try{History.restore(a,e);Snack.show(a,"Recuperado.",null,null);restored.run();again.run();}
                    catch(Exception ex){Snack.show(a,"No se pudo recuperar: "+ex.getMessage(),null,null);}}).show());
            line.addView(row,new LinearLayout.LayoutParams(0,-2,1));
            StudioUi.pressable(line);
            selectable(a,line,"e:"+e.file.getPath(),keys);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(line,rp);
        }
        if(box.getChildCount()==0){TextView none=new TextView(act);none.setText(filter.equals("Todo")?"La papelera está vacía.":"No hay "+filter.toLowerCase(java.util.Locale.ROOT)+" en la papelera.");
            none.setTextColor(StudioUi.MUTED);none.setPadding(act.dp(4),act.dp(10),0,0);box.addView(none);}
        act.showPage(page);
    }
}
