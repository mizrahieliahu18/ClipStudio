package com.clipstudio.local;

import android.app.Activity;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** The panel the mini bar opens: the job running now (pause/resume, cancel) and the line after it. */
final class TaskPanel {
    private TaskPanel() { }
    /** What the screen behind it does for the panel. */
    interface Host { void pause(); void start(); void cancel(); void refresh(); void again(); void note(String message); }
    /**
     * Tapping the mini bar: what is being done now (pause or resume, cancel) and the line after it, which you can
     * reorder or trim.
     */
    static void show(Activity a, Host host){
        ProcessingJob j=ProcessingJob.read(a);
        org.json.JSONArray q=ProcessingJob.queue(a);
        boolean running=ProcessingService.running,pending=j!=null&&j.pending();
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet=new Sheet[1];
        Runnable again=()->{if(sheet[0]!=null)sheet[0].dismiss();host.again();};
        if(j!=null&&(running||pending)){
            LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(StudioUi.dp(a,14),StudioUi.dp(a,12),StudioUi.dp(a,14),StudioUi.dp(a,10));
            boolean stopped=(!running||ProcessingService.stopping)&&JobLabels.now(j.data,running).what!=Situation.Do.NOTHING;
            card.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,stopped?StudioUi.ALERT:0,16));
            LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=new TextView(a);name.setText(JobLabels.label(j.data));name.setTextSize(15);name.setTextColor(StudioUi.TEXT);
            name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            int pct=Math.max(0,j.data.optInt("overallPercent",0));
            TextView pv=new TextView(a);pv.setText(pct+"%");pv.setTextSize(14);pv.setTextColor(stopped?StudioUi.ALERT:StudioUi.ACCENT);top.addView(pv);
            card.addView(top);
            ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(pct);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(stopped?StudioUi.ALERT:StudioUi.ACCENT));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(StudioUi.TRACK));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,StudioUi.dp(a,4));bp.topMargin=StudioUi.dp(a,8);bp.bottomMargin=StudioUi.dp(a,8);card.addView(bar,bp);
            TextView detail=new TextView(a);
            String msg=j.data.optString("message").replaceAll("\\s*\\(\\d{1,3}%[^)]*\\)","");
            Situation at=JobLabels.now(j.data,running);
            detail.setText(running?(j.data.optString("eta","").isEmpty()?msg:j.data.optString("eta")+" · "+msg)+"\n"+at.text:at.text);
            detail.setTextSize(14);detail.setTextColor(StudioUi.MUTED);detail.setLineSpacing(0,1.15f);card.addView(detail);
            LinearLayout buttons=new LinearLayout(a);buttons.setGravity(Gravity.END);buttons.setPadding(0,StudioUi.dp(a,6),0,0);
            TextView pause=new TextView(a);pause.setText(running?"Pausar":at.what==Situation.Do.KEY?"Poner la clave":at.what==Situation.Do.NOTHING?"Intentar ya":"Reanudar");pause.setTextSize(14);pause.setTextColor(StudioUi.TEXT);pause.setPadding(StudioUi.dp(a,12),StudioUi.dp(a,10),StudioUi.dp(a,12),StudioUi.dp(a,10));
            StudioUi.pressable(pause);pause.setMinHeight(StudioUi.dp(a,44));pause.setOnClickListener(v->{if(ProcessingService.running)host.pause();
                else try{host.start();}catch(Exception e){host.note(e.getMessage());}
                if(sheet[0]!=null)sheet[0].dismiss();});
            TextView cancel=new TextView(a);cancel.setText("Cancelar");cancel.setTextSize(14);cancel.setTextColor(StudioUi.ALERT);cancel.setPadding(StudioUi.dp(a,12),StudioUi.dp(a,10),StudioUi.dp(a,4),StudioUi.dp(a,10));
            StudioUi.pressable(cancel);cancel.setMinHeight(StudioUi.dp(a,44));cancel.setOnClickListener(v->{if(sheet[0]!=null)sheet[0].dismiss();host.cancel();});
            if(!ProcessingService.stopping)buttons.addView(pause);buttons.addView(cancel);
            card.addView(buttons);
            box.addView(card);
        }
        if(q.length()>0){
            TextView head=new TextView(a);head.setText("En fila");head.setTextSize(13);head.setTextColor(StudioUi.MUTED);head.setPadding(StudioUi.dp(a,2),StudioUi.dp(a,18),0,StudioUi.dp(a,4));box.addView(head);
            for(int i=0;i<q.length();i++){
                org.json.JSONObject o=q.optJSONObject(i);String k=o==null?"":o.optString("kind");
                String what=o==null?"Tarea":JobLabels.kind(o);
                String title=o==null?"Tarea":JobLabels.label(o);
                // Each waiting job: its place and name, and under it three clear buttons with words (Antes, Después,
                // Quitar); the arrows alone were hard to notice.
                LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(StudioUi.dp(a,12),StudioUi.dp(a,10),StudioUi.dp(a,12),StudioUi.dp(a,10));
                row.setBackground(StudioUi.shape(a,StudioUi.SURFACE_HI,0,12));
                TextView t=new TextView(a);t.setText((i+1)+"  "+(title.startsWith(what)?title:what+" · "+title)+(o!=null&&o.optLong("notBefore")>System.currentTimeMillis()?" · a las "+new java.text.SimpleDateFormat("H:mm",java.util.Locale.US).format(new java.util.Date(o.optLong("notBefore"))):""));t.setTextSize(14);t.setTextColor(StudioUi.TEXT);
                t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(t);
                LinearLayout buttons=new LinearLayout(a);buttons.setPadding(0,StudioUi.dp(a,8),0,0);
                final int at=i;
                String[] names={"Antes ","Después ","Quitar "};int[] signs={R.drawable.ic_up,R.drawable.ic_down,R.drawable.ic_close};
                for(int b=0;b<3;b++){
                    boolean off=(b==0&&i==0)||(b==1&&i==q.length()-1);
                    TextView bt=new TextView(a);bt.setText(StudioUi.withIcon(a,names[b],signs[b],16,b==2?StudioUi.ALERT:StudioUi.TEXT));bt.setTextSize(13);StudioUi.pressable(bt);bt.setGravity(Gravity.CENTER);
                    int color=b==2?StudioUi.ALERT:StudioUi.TEXT;
                    bt.setTextColor(off?StudioUi.TRACK:color);
                    bt.setBackground(StudioUi.shape(a,0,b==2?StudioUi.ALERT:StudioUi.TRACK,20));
                    bt.setEnabled(!off);
                    // First can't go before, last can't go after: those simply aren't shown (grey looked broken).
                    if(off)continue;
                    LinearLayout.LayoutParams bp2=new LinearLayout.LayoutParams(0,StudioUi.dp(a,44),1);if(buttons.getChildCount()>0)bp2.leftMargin=StudioUi.dp(a,6);
                    final int which=b;
                    final String label=t.getText().toString();
                    bt.setOnClickListener(v->{StudioUi.haptic(v,false);
                        // Taking a job out of the line asks first (it is easy to tap by mistake).
                        if(which==2){new Sheet(a).setTitle("¿Quitar de la fila?").setMessage(label+"\n\nNo se hará.").setNegativeButton("Dejarla",null)
                            .setPositiveButton("Quitar",(x,y)->{try{ProcessingJob.unqueue(a,at);}catch(Exception e){host.note(e.getMessage());}host.refresh();again.run();}).show();return;}
                        try{ProcessingJob.move(a,at,which==0?-1:1);}catch(Exception e){host.note(e.getMessage());}
                        host.refresh();again.run();});
                    buttons.addView(bt,bp2);
                }
                row.addView(buttons);
                LinearLayout.LayoutParams rp2=new LinearLayout.LayoutParams(-1,-2);rp2.bottomMargin=StudioUi.dp(a,8);
                box.addView(row,rp2);
            }
            if(!running&&!pending){TextView start=new TextView(a);start.setText("Empezar la fila");start.setTextSize(14);start.setTextColor(StudioUi.ACCENT);start.setPadding(StudioUi.dp(a,2),StudioUi.dp(a,14),0,StudioUi.dp(a,4));
                start.setOnClickListener(v->{if(sheet[0]!=null)sheet[0].dismiss();host.start();});box.addView(start);}
        }
        sheet[0]=new Sheet(a).setTitle(running?"Trabajando ahora":pending?JobLabels.now(j.data,false).title:"En la fila").setView(box).setNegativeButton("Cerrar",null);
        sheet[0].show();
    }
}
