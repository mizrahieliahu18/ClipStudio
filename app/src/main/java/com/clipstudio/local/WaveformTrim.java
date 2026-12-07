package com.clipstudio.local;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/** Actual decoded PCM peaks; drag either boundary or tap to seek. No fabricated waveform. */
final class WaveformTrim extends View {
    interface Listener {void seek(double t);void trim(double a,double b);
        /** While an edge is being dragged: the boxes show the time live. */
        default void moving(double a,double b){}}
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private float[] peaks;
    private double left,right=1,start,end=1,play,oldStart,oldEnd;
    private int drag;
    private String empty="Abre un clip para ver su audio.";
    WaveformTrim(Context c,Listener l){super(c);listener=l;setContentDescription("Línea de tiempo de audio. Arrastra los extremos para recortar.");setFocusable(true);}
    static float[] peaks(float[] samples,int bins){
        float[] result=new float[bins];
        for(int i=0;i<samples.length;i++){
            int bin=Math.min(bins-1,(int)((long)i*bins/Math.max(1,samples.length)));
            result[bin]=Math.max(result[bin],Math.abs(samples[i]));
        }
        return result;
    }
    /** The whole audio the wave covers; left/right is the part on screen (narrower while zoomed). */
    private double baseLeft,baseRight=1;
    private boolean zoomed;
    private float downX;
    /** Holding the finger still on the bar: it zooms in around the finger (5×) for exact frames; letting go zooms out. */
    private final Runnable zoomIn=()->{
        if(zoomed||drag==0||peaks==null)return;
        double span=Math.max(2,(baseRight-baseLeft)/5),t0=t(downX),f=downX/Math.max(1,getWidth());
        double l=Math.max(baseLeft,Math.min(baseRight-span,t0-f*span));
        left=l;right=l+span;zoomed=true;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);invalidate();
    };
    private void zoomOut(){removeCallbacks(zoomIn);if(zoomed){zoomed=false;left=baseLeft;right=baseRight;invalidate();}}
    void loading(double l,double r,double a,double b){
        zoomOut();baseLeft=l;baseRight=Math.max(l+.01,r);
        left=l;right=Math.max(l+.01,r);start=a;end=b;peaks=null;empty="Leyendo onda de audio…";invalidate();
    }
    void setPeaks(float[] values){peaks=values;invalidate();}
    void unavailable(){peaks=null;empty="Onda no disponible. Puedes ajustar los tiempos en Opciones.";invalidate();}
    void interval(double a,double b){if(drag==0){start=a;end=b;invalidate();}}
    void position(double t){play=t;invalidate();}
    private float x(double t){return (float)((t-left)/(right-left)*getWidth());}
    private double t(float x){return left+Math.max(0,Math.min(1,x/Math.max(1,getWidth())))*(right-left);}
    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float w=getWidth(),h=getHeight();
        paint.setColor(StudioUi.SURFACE);c.drawRoundRect(0,0,w,h,dp(10),dp(10),paint);
        float a=Math.max(0,Math.min(w,x(start))),b=Math.max(0,Math.min(w,x(end)));
        paint.setColor(0x335ef0dd);c.drawRect(a,dp(6),b,h-dp(22),paint);
        if(peaks==null){paint.setColor(StudioUi.MUTED);paint.setTextSize(dp(12));paint.setTextAlign(Paint.Align.CENTER);c.drawText(empty,w/2,h/2,paint);}
        else{
            float mid=(h-dp(20))/2,scale=mid-dp(8);
            paint.setStrokeWidth(Math.max(dp(1),w/peaks.length*.72f));paint.setStrokeCap(Paint.Cap.ROUND);
            if(zoomed)paint.setStrokeWidth(Math.max(dp(1),Math.min(dp(6),x(baseLeft+(baseRight-baseLeft)/peaks.length)-x(baseLeft))*.72f));
            for(int i=0;i<peaks.length;i++){
                float x=x(baseLeft+(baseRight-baseLeft)*(i+.5)/peaks.length),amp=Math.max(dp(1),scale*(float)Math.sqrt(peaks[i]));
                if(x<-dp(4)||x>w+dp(4))continue;
                paint.setColor(x>=a&&x<=b?StudioUi.BRAND_MINT:StudioUi.TRACK);c.drawLine(x,mid-amp,x,mid+amp,paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
        }
        paint.setColor(StudioUi.BRAND_MINT);paint.setStrokeWidth(dp(2));c.drawRect(a,dp(4),b,dp(7),paint);c.drawRect(a,h-dp(23),b,h-dp(20),paint);
        for(float edge:new float[]{a,b}){c.drawRoundRect(edge-dp(6),dp(4),edge+dp(6),h-dp(20),dp(3),dp(3),paint);paint.setColor(StudioUi.BG);c.drawRect(edge-dp(1),h*.32f,edge+dp(1),h*.58f,paint);paint.setColor(StudioUi.BRAND_MINT);}
        float cursor=x(play);if(cursor>=0&&cursor<=w){paint.setColor(Color.WHITE);paint.setStrokeWidth(dp(2));c.drawLine(cursor,0,cursor,h-dp(17),paint);}
        // While an edge moves, its exact time rides above it (and the length of the clip, in the middle).
        if(drag==1||drag==2){
            float edge=drag==1?a:b;String label=fine(drag==1?start:end);
            paint.setTextSize(dp(12));paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            float tw=paint.measureText(label)+dp(14),bx=Math.max(0,Math.min(w-tw,edge-tw/2));
            paint.setColor(StudioUi.BRAND_MINT);c.drawRoundRect(bx,h-dp(19),bx+tw,h-dp(1),dp(9),dp(9),paint);
            paint.setColor(StudioUi.BG);paint.setTextAlign(Paint.Align.CENTER);c.drawText(label,bx+tw/2,h-dp(6),paint);
            String len=String.format(Locale.US,"%.1f s",end-start);
            paint.setColor(StudioUi.TEXT);paint.setTextAlign(Paint.Align.CENTER);
            float lx=(a+b)/2;if(Math.abs(lx-edge)>tw)c.drawText(len,lx,h-dp(6),paint);
        }
    }
    private String fine(double n){if(n<0)n=0;long m=(long)(n/60);return String.format(Locale.US,"%d:%04.1f",m,n-m*60);}
    private String clock(double n){long s=(long)n;return String.format(Locale.US,"%02d:%02d",s/60,s%60);}
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        if(!isEnabled()||right<=left)return false;
        float x=e.getX();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            oldStart=start;oldEnd=end;
            float da=Math.abs(x-x(start)),db=Math.abs(x-x(end));
            // A thin grab zone on each edge (it used to catch taps meant for the wave).
            drag=Math.min(da,db)<=dp(10)?(da<=db?1:2):3;
            downX=x;removeCallbacks(zoomIn);postDelayed(zoomIn,450);
            // The time shows the moment the edge is touched, not only once it moves.
            if(drag==1||drag==2)listener.moving(start,end);
            getParent().requestDisallowInterceptTouchEvent(true);return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
            // Moved before the hold: no zoom (it is a normal drag).
            // A finger held "still" still rolls a little as it presses down (6 dp cancelled the hold now and then):
            // only a real slide counts.
            if(!zoomed&&Math.abs(x-downX)>dp(14))removeCallbacks(zoomIn);
            if(!zoomed&&Math.abs(x-downX)<=dp(14)&&(drag==1||drag==2)){invalidate();return true;}
            // Zoomed and pushing against a side: the view slides along.
            // Gently: the deeper into the side, the faster, and never more than a sliver per step (it used to yank
            // the view all the way to the end).
            if(zoomed&&(drag==1||drag==2)){double span=right-left;float zone=dp(28);
                float into=x<zone?(zone-x)/zone:x>getWidth()-zone?(x-(getWidth()-zone))/zone:0;
                double step=span*.003*Math.min(1,into);
                if(x<zone&&left>baseLeft){left=Math.max(baseLeft,left-step);right=left+span;}
                else if(x>getWidth()-zone&&right<baseRight){right=Math.min(baseRight,right+step);left=right-span;}}
            if(drag==1)start=Math.max(left,Math.max(end-180,Math.min(end-.5,t(x))));
            else if(drag==2)end=Math.min(right,Math.min(start+180,Math.max(start+.5,t(x))));
            else if(drag==3){play=t(x);listener.seek(play);}
            if(drag==1||drag==2)listener.moving(start,end);
            invalidate();return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_UP){
            if(drag==1||drag==2)listener.trim(start,end);
            else if(drag==3)listener.seek(t(x));
            drag=0;zoomOut();getParent().requestDisallowInterceptTouchEvent(false);performClick();invalidate();return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){start=oldStart;end=oldEnd;drag=0;zoomOut();invalidate();getParent().requestDisallowInterceptTouchEvent(false);return true;}
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    boolean dragging(){return drag==1||drag==2;}
}
