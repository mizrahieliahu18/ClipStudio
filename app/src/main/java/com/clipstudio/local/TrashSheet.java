package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Ajustes · "Papelera y versiones": the list, and bringing one back. */
final class TrashSheet {
    private TrashSheet() { }
    /** "Papelera y versiones": newest first; one tap (and a yes) puts that copy back. */
    static void show(Activity a, Runnable restored){
        java.util.List<History.Entry> all=History.all(a);
        if(all.isEmpty()){Snack.show(a,"No hay nada en la papelera.",null,null);return;}
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        java.text.DateFormat when=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        for(History.Entry e:all){
            String why=e.why.equals("eliminado")?"Borrado":e.why.equals("conflicto")?"Otra versión (cambiado en dos aparatos)":e.why.equals("antes")?"Antes de recuperar":"Reemplazado al sincronizar";
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            row.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));
            TextView t=new TextView(a);t.setText(e.name);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            TextView d=new TextView(a);d.setText(why+" · "+when.format(new java.util.Date(e.when)));d.setTextSize(13);d.setTextColor(StudioUi.MUTED);row.addView(d);
            row.setOnClickListener(v->new Sheet(a).setTitle("¿Recuperar?").setMessage(e.name+"\n\nVuelve a quedar como estaba entonces. Lo que hay ahora se guarda aquí mismo, por si acaso.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(x,y)->{
                    try{History.restore(a,e);if(sheet[0]!=null)sheet[0].dismiss();Snack.show(a,"Recuperado.",null,null);restored.run();}
                    catch(Exception ex){Snack.show(a,"No se pudo recuperar: "+ex.getMessage(),null,null);}}).show());
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(row,rp);
        }
        ScrollView sc=new ScrollView(a);sc.addView(box);
        sheet[0]=new Sheet(a).setTitle("Papelera y versiones").setView(sc).setPositiveButton("Cerrar",null);sheet[0].show();
    }
}
