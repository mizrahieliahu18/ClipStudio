package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Ajustes · "Papelera": the list, and bringing one back. */
final class TrashSheet {
    private TrashSheet() { }
    /** "Papelera": newest first; one tap (and a yes) puts that copy back. */
    static void show(Activity a, Runnable restored){
        java.util.List<History.Entry> all=History.all(a);
        if(all.isEmpty()){Snack.show(a,"La papelera está vacía.",null,null);return;}
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        java.text.DateFormat when=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        // A deleted project is one row: one tap brings back the project with everything that was inside.
        java.util.Set<String> grouped=new java.util.HashSet<>();
        for(org.json.JSONObject g:History.groups(a)){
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
                    try{ProjectFolders.bringBack(a,folder);History.restoreGroup(a,g);if(sheet[0]!=null)sheet[0].dismiss();Snack.show(a,"Proyecto recuperado.",null,null);restored.run();}
                    catch(Exception ex){Snack.show(a,"No se pudo recuperar: "+ex.getMessage(),null,null);}}).show());
            StudioUi.pressable(pl);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(pl,rp);
        }
        for(History.Entry e:all){
            if(grouped.contains(e.file.getName()))continue;
            String why=e.why.equals("eliminado")?"Borrado":e.why.equals("conflicto")?"Versión del otro aparato":"Versión anterior";
            // Cover on the left (when the clip had one), so it is easy to tell which clip it is.
            LinearLayout line=new LinearLayout(a);line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            java.io.File cover=History.cover(a,e);
            if(cover!=null){android.widget.ImageView img=new android.widget.ImageView(a);img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setImageBitmap(android.graphics.BitmapFactory.decodeFile(cover.getPath()));img.setClipToOutline(true);img.setBackground(StudioUi.shape(a,StudioUi.SURFACE,0,10));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(StudioUi.dp(a,48),StudioUi.dp(a,64));ip.rightMargin=StudioUi.dp(a,12);line.addView(img,ip);}
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            line.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));line.setPadding(StudioUi.dp(a,10),0,0,0);
            TextView t=new TextView(a);t.setText(e.name);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            TextView d=new TextView(a);d.setText(why+" · "+when.format(new java.util.Date(e.when)));d.setTextSize(13);d.setTextColor(StudioUi.MUTED);row.addView(d);
            line.setOnClickListener(v->new Sheet(a).setTitle("¿Recuperar?").setMessage(e.name+"\n\nVuelve a quedar como estaba ese día.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(x,y)->{
                    try{History.restore(a,e);if(sheet[0]!=null)sheet[0].dismiss();Snack.show(a,"Recuperado.",null,null);restored.run();}
                    catch(Exception ex){Snack.show(a,"No se pudo recuperar: "+ex.getMessage(),null,null);}}).show());
            line.addView(row,new LinearLayout.LayoutParams(0,-2,1));
            StudioUi.pressable(line);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(line,rp);
        }
        ScrollView sc=new ScrollView(a);sc.addView(box);
        sheet[0]=new Sheet(a).setTitle("Papelera").setView(sc).setPositiveButton("Cerrar",null);sheet[0].show();
    }
}
