package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The bell's list: newest first; opening one goes there and clears it; seeing them clears the phone's notification. */
final class NoticeSheet {
    private NoticeSheet() { }
    /** The notices: newest first; opening one takes you there and clears it; "Borrar todos" clears the list. */
    static void show(Activity a, Runnable changed, java.util.function.Consumer<org.json.JSONObject> open, Runnable resume){
        org.json.JSONArray list=Notices.all(a);
        // Seen here = read: the "listo / error" notification in the phone's top bar goes away (the one of a job that is
        // still running stays).
        try{a.getSystemService(android.app.NotificationManager.class).cancel(ProcessingService.DONE_NOTIFICATION);}catch(Exception ignored){}
        org.json.JSONObject timing=Notices.lastTiming(a);
        if(list.length()==0 && timing.optString("text").isEmpty()){Snack.show(a,"No tienes avisos.",null,null);return;}
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        boolean shown=false;
        for(int i=0;i<list.length();i++){
            org.json.JSONObject n=list.optJSONObject(i);
            if(n!=null&&(n.optString("id").equals("done-"+timing.optString("id"))||n.optString("id").equals("err-"+timing.optString("id")))){shown=true;break;}
        }
        if(!shown&&!timing.optString("text").isEmpty()){
            // One line; the details only when tapped.
            TextView time=new TextView(a);time.setText("Último procesamiento · "+timing.optString("title"));
            time.setTextColor(StudioUi.TEXT);time.setTextSize(14);
            final String detail=timing.optString("text");final boolean[] open1={false};
            time.setOnClickListener(v->{open1[0]=!open1[0];time.setText("Último procesamiento · "+timing.optString("title")+(open1[0]?"\n\n"+detail:""));});
            time.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            time.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.bottomMargin=StudioUi.dp(a,8);box.addView(time,tp);
        }
        final Sheet[] sheet=new Sheet[1];
        for(int i=0;i<list.length();i++){
            org.json.JSONObject n=list.optJSONObject(i);if(n==null)continue;
            boolean error=n.optBoolean("error");
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,12));
            row.setBackground(StudioUi.shape(a,error?(StudioUi.LIGHT?0xffffecec:0xff3a1416):StudioUi.SURFACE_HI,error?StudioUi.ALERT:0,12));
            TextView t=new TextView(a);t.setText(n.optString("title"));t.setTextSize(15);t.setTextColor(error?StudioUi.ALERT:StudioUi.TEXT);
            t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));row.addView(t);
            // Only the title and when; the long text and the buttons show when the notice is tapped.
            TextView ago=new TextView(a);ago.setText(android.text.format.DateUtils.getRelativeTimeSpanString(n.optLong("time"),System.currentTimeMillis(),android.text.format.DateUtils.MINUTE_IN_MILLIS));
            ago.setTextSize(12);ago.setTextColor(StudioUi.MUTED);row.addView(ago);
            TextView d=new TextView(a);d.setText(n.optString("text"));d.setTextSize(13);d.setTextColor(error?StudioUi.ALERT:StudioUi.MUTED);d.setPadding(0,StudioUi.dp(a,8),0,0);
            d.setVisibility(android.view.View.GONE);row.addView(d);
            final String id=n.optString("id");final org.json.JSONObject job=n.optJSONObject("job");
            LinearLayout actions=new LinearLayout(a);actions.setVisibility(android.view.View.GONE);actions.setPadding(0,StudioUi.dp(a,10),0,0);
            android.widget.Button go=new android.widget.Button(a);go.setText(error?"Ver qué hacer":"Abrir");go.setAllCaps(false);StudioUi.button(go,true);
            android.widget.Button drop=new android.widget.Button(a);drop.setText("Quitar");drop.setAllCaps(false);StudioUi.button(drop,false);
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.rightMargin=StudioUi.dp(a,8);
            if(error||job!=null)actions.addView(go,bp);actions.addView(drop,new LinearLayout.LayoutParams(-2,-2));row.addView(actions);
            go.setOnClickListener(v->{Notices.remove(a,id);changed.run();if(sheet[0]!=null)sheet[0].dismiss();if(error)resume.run();else open.accept(job);});
            drop.setOnClickListener(v->{Notices.remove(a,id);changed.run();row.setVisibility(android.view.View.GONE);});
            row.setOnClickListener(v->{boolean show=d.getVisibility()!=android.view.View.VISIBLE;
                d.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);actions.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);});
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(a,8);box.addView(row,rp);
        }
        ScrollView sc=new ScrollView(a);sc.addView(box);
        sheet[0]=new Sheet(a).setTitle("Avisos").setView(sc)
            .setNegativeButton("Borrar todos",(x,w)->{Notices.clear(a);changed.run();}).setPositiveButton("Cerrar",null);
        sheet[0].show();
    }
}
