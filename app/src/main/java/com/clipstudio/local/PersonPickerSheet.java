package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** "Elige a la persona": the class picture with a 9:16 box to drag and resize by its corners. */
final class PersonPickerSheet {
    private PersonPickerSheet() { }
    /** The chosen box: center x (0..1), face height that gives it, and how close (1 = whole height). */
    interface Picked { void picked(float x, float faceY, float zoom); }
    static void show(Activity a,java.util.List<android.graphics.Bitmap> frames,float start,float startZoom,Runnable refill,String title,String message,Picked done,Runnable skip,Runnable closed){
        // The box: drag it to the person; pull a corner (like the logo) to choose how close. It starts where the app suggests.
        final float[] sel={start};final int[] at={0};
        float faceY=FaceCrop.faceYNear(frames.get(0),start);
        final float[] zoom={startZoom>0?startZoom:FaceCrop.zoomFor(faceY)};
        final float[] cy={faceY>=0?faceY+FaceCrop.HEADROOM/zoom[0]:.5f};
        final TextView closeness=new TextView(a);
        android.view.View pick=new android.view.View(a){
            final android.graphics.Paint shade=new android.graphics.Paint(),line=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                    knob=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            {shade.setColor(0x99000000);line.setStyle(android.graphics.Paint.Style.STROKE);line.setStrokeWidth(StudioUi.dp(a,3));line.setColor(StudioUi.ACCENT);knob.setColor(StudioUi.ACCENT);}
            float lastX,lastY,anchorX,anchorY;int corner=-1;boolean moving;
            /** The box now: left, top, width, height (pixels). */
            float[] boxRect(){int w=getWidth(),h=getHeight();float bh=h/zoom[0],bw=Math.min(w,bh*9f/16f);
                return new float[]{Math.max(0,Math.min(w-bw,sel[0]*w-bw/2)),Math.max(0,Math.min(h-bh,cy[0]*h-bh/2)),bw,bh};}
            @Override protected void onMeasure(int w,int h){android.graphics.Bitmap frame=frames.get(at[0]);int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.round(width*frame.getHeight()/(float)frame.getWidth()));}
            @Override protected void onDraw(android.graphics.Canvas c){
                android.graphics.Bitmap frame=frames.get(at[0]);
                int w=getWidth(),h=getHeight();
                c.drawBitmap(frame,null,new android.graphics.Rect(0,0,w,h),null);
                float[] b=boxRect();float x0=b[0],y0=b[1],bw=b[2],bh=b[3];
                c.drawRect(0,0,w,y0,shade);c.drawRect(0,y0+bh,w,h,shade);c.drawRect(0,y0,x0,y0+bh,shade);c.drawRect(x0+bw,y0,w,y0+bh,shade);
                c.drawRoundRect(x0+StudioUi.dp(a,2),y0+StudioUi.dp(a,2),x0+bw-StudioUi.dp(a,2),y0+bh-StudioUi.dp(a,2),StudioUi.dp(a,8),StudioUi.dp(a,8),line);
                // Corner handles, like the logo's.
                float r=StudioUi.dp(a,7);
                c.drawCircle(x0+StudioUi.dp(a,2),y0+StudioUi.dp(a,2),r,knob);c.drawCircle(x0+bw-StudioUi.dp(a,2),y0+StudioUi.dp(a,2),r,knob);
                c.drawCircle(x0+StudioUi.dp(a,2),y0+bh-StudioUi.dp(a,2),r,knob);c.drawCircle(x0+bw-StudioUi.dp(a,2),y0+bh-StudioUi.dp(a,2),r,knob);
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e){
                getParent().requestDisallowInterceptTouchEvent(true);
                if(e.getPointerCount()>1)return true;
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_DOWN:{
                        // On a corner: resize with the opposite corner held still (like the logo).
                        float[] b=boxRect();float[][] cs={{b[0],b[1]},{b[0]+b[2],b[1]},{b[0],b[1]+b[3]},{b[0]+b[2],b[1]+b[3]}};
                        corner=-1;
                        for(int i=0;i<4;i++)if(Math.hypot(e.getX()-cs[i][0],e.getY()-cs[i][1])<StudioUi.dp(a,30)){corner=i;anchorX=cs[3-i][0];anchorY=cs[3-i][1];break;}
                        // Only dragging moves it: a touch inside the box picks it up; a touch elsewhere does nothing.
                        moving=corner<0&&e.getX()>=b[0]-StudioUi.dp(a,8)&&e.getX()<=b[0]+b[2]+StudioUi.dp(a,8)&&e.getY()>=b[1]-StudioUi.dp(a,8)&&e.getY()<=b[1]+b[3]+StudioUi.dp(a,8);
                        lastX=e.getX();lastY=e.getY();return true;}
                    case android.view.MotionEvent.ACTION_MOVE:
                        if(corner>=0){
                            int w=getWidth(),h=getHeight();
                            // Size from the farthest of the two directions, always 9:16; no larger than the picture.
                            float bh=Math.max(Math.abs(e.getY()-anchorY),Math.abs(e.getX()-anchorX)*16f/9f);
                            bh=Math.max(h/1.8f,Math.min(h,Math.min(bh,w*16f/9f)));
                            float bw=bh*9f/16f;
                            float left=corner==0||corner==2?anchorX-bw:anchorX,top=corner==0||corner==1?anchorY-bh:anchorY;
                            zoom[0]=h/bh;
                            sel[0]=Math.max(0,Math.min(1,(left+bw/2)/w));cy[0]=Math.max(0,Math.min(1,(top+bh/2)/h));
                            closeness.setText(zoomText(zoom[0]));invalidate();return true;
                        }
                        if(!moving)return true;
                        sel[0]=Math.max(0,Math.min(1,sel[0]+(e.getX()-lastX)/getWidth()));
                        cy[0]=Math.max(0,Math.min(1,cy[0]+(e.getY()-lastY)/getHeight()));
                        lastX=e.getX();lastY=e.getY();invalidate();return true;
                    case android.view.MotionEvent.ACTION_UP:if(corner>=0||moving)StudioUi.haptic(this,false);corner=-1;moving=false;return true;
                    default:return true;
                }
            }
        };
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);box.addView(pick);
        // Two quick choices under the picture: the whole height, or closer (the corners fine-tune either).
        LinearLayout zoomRow=new LinearLayout(a);zoomRow.setPadding(0,StudioUi.dp(a,12),0,0);
        TextView full=new TextView(a),near=new TextView(a);
        full.setText("Toda la altura");near.setText("Acercamiento");
        final float suggested=Math.max(1.2f,FaceCrop.zoomFor(faceY));
        Runnable paintChoice=()->{boolean isFull=zoom[0]<1.02f;
            full.setBackground(StudioUi.shape(a,isFull?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));full.setTextColor(isFull?StudioUi.ON_ACCENT:StudioUi.TEXT);
            near.setBackground(StudioUi.shape(a,!isFull?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));near.setTextColor(!isFull?StudioUi.ON_ACCENT:StudioUi.TEXT);};
        for(TextView b:new TextView[]{full,near}){b.setTextSize(15);b.setGravity(Gravity.CENTER);StudioUi.pressable(b);}
        LinearLayout.LayoutParams h1=new LinearLayout.LayoutParams(0,StudioUi.dp(a,42),1),h2=new LinearLayout.LayoutParams(0,StudioUi.dp(a,42),1);h2.leftMargin=StudioUi.dp(a,8);
        zoomRow.addView(full,h1);zoomRow.addView(near,h2);
        full.setOnClickListener(v->{zoom[0]=1f;cy[0]=.5f;paintChoice.run();pick.invalidate();});
        near.setOnClickListener(v->{if(zoom[0]<1.02f){zoom[0]=suggested;if(faceY>=0)cy[0]=faceY+FaceCrop.HEADROOM/zoom[0];}paintChoice.run();pick.invalidate();});
        closeness.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence a,int b,int c,int d){}public void onTextChanged(CharSequence a,int b,int c,int d){}
            public void afterTextChanged(android.text.Editable e){paintChoice.run();}});
        paintChoice.run();
        box.addView(zoomRow);
        TextView tip=new TextView(a);tip.setTextSize(13);tip.setTextColor(StudioUi.MUTED);tip.setGravity(Gravity.CENTER);tip.setPadding(0,StudioUi.dp(a,8),0,0);
        tip.setText("Arrastra el recuadro a la persona y jala sus esquinas para acercar o alejar. Revisa que no se corten manos ni hombros.");
        box.addView(tip);
        if(frames.size()>1||refill!=null){
            TextView other=new TextView(a);other.setGravity(Gravity.CENTER);other.setTextSize(16);other.setTextColor(StudioUi.ACCENT);
            other.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));other.setPadding(0,StudioUi.dp(a,14),0,StudioUi.dp(a,4));
            other.setText(StudioUi.withIcon(other.getContext(), "Otra imagen ", R.drawable.ic_chevron, 18, StudioUi.MUTED));
            other.setOnClickListener(v->{if(refill!=null)refill.run();at[0]=(at[0]+1)%frames.size();other.setText("Otra imagen  ›   ("+(at[0]+1)+" de "+frames.size()+")");pick.requestLayout();pick.invalidate();StudioUi.haptic(v,false);});
            box.addView(other);
        }
        Sheet sheet=new Sheet(a).setTitle(title).setMessage(message).setView(box)
            .setNegativeButton(skip==null?"Cancelar":"Automático",skip==null?null:(d,w)->skip.run())
            .setPositiveButton("Listo",(d,w)->{
                // The pipeline puts the face a third from the top: the face height that gives exactly this box.
                done.picked(sel[0],zoom[0]>1.01f?cy[0]-FaceCrop.HEADROOM/zoom[0]:FaceCrop.faceYNear(frames.get(at[0]),sel[0]),zoom[0]);});
        // Closing it (back, tapping outside, dragging the bar down) also works: then the app looks for the face itself.
        if(skip!=null)sheet.setOnCancelListener(x->skip.run());
        sheet.setOnDismissListener(x->closed.run());
        sheet.show();
    }
    static String zoomText(float z){return z<1.02f?"Toda la altura":"Acercamiento "+String.format(java.util.Locale.US,"%.1f",z).replace(".0","")+"×";}
}
