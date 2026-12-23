package com.clipstudio.local;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** The clip editor: video stage, tabs, trim, speed, subtitle look, title, person framing and following. */
final class EditorScreen {
    final MainActivity act;
    EditorScreen(MainActivity act) { this.act = act; }
    void layoutEditRow(){
        if(act.editRow==null)return;
        android.util.DisplayMetrics m=act.getResources().getDisplayMetrics();
        boolean wide=m.widthPixels>m.heightPixels&&m.widthPixels/m.density>=600;
        act.editRow.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        int h=(int)(m.heightPixels*(wide?0.62f:0.40f));
        if(act.previewFrame.getLayoutParams()!=null){act.previewFrame.getLayoutParams().width=h*9/16;act.previewFrame.getLayoutParams().height=h;act.previewFrame.requestLayout();}
        act.editStage.setLayoutParams(wide?new LinearLayout.LayoutParams((int)(m.widthPixels*0.40f),-1):new LinearLayout.LayoutParams(-1,-2));
        act.editStage.setGravity(wide?Gravity.CENTER_VERTICAL:Gravity.NO_GRAVITY);
        act.scroll.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
    }
    /** On phones the video gets smaller as you scroll down, so the controls have room; it grows back at the top. */
    void shrinkStage(){
        if(act.editStage==null||act.previewFrame==null||act.activePage!=act.editPage||act.keyboardShown||act.editRow==null||act.editRow.getOrientation()!=LinearLayout.VERTICAL)return;
        android.util.DisplayMetrics m=act.getResources().getDisplayMetrics();
        float k=Math.min(1f,act.scroll.getScrollY()/(float)act.dp(260));
        int h=(int)(m.heightPixels*(0.40f-0.20f*k));
        android.view.ViewGroup.LayoutParams lp=act.previewFrame.getLayoutParams();
        if(lp!=null&&Math.abs(lp.height-h)>2){lp.height=h;lp.width=h*9/16;act.previewFrame.requestLayout();}
    }
    void editTab(int k){if(act.editTabs!=null)act.editTabs[k].performClick();}
    void buildEditStage(StudioUi.Workspace workspace,android.view.View back,android.view.View head,int styleAt){
        // Swiping up/down on the video scrolls the page below (a tap still plays; dragging the subtitles still moves them).
        act.editStage=new LinearLayout(act){
            float downY,lastY;boolean dragging;android.view.VelocityTracker vt;
            final int slop=android.view.ViewConfiguration.get(act).getScaledTouchSlop();
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e){
                if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){downY=lastY=e.getRawY();dragging=false;}
                else if(e.getActionMasked()==android.view.MotionEvent.ACTION_MOVE&&!dragging&&Math.abs(e.getRawY()-downY)>slop*1.5f&&getOrientation()==VERTICAL&&act.editRow!=null&&act.editRow.getOrientation()==VERTICAL){dragging=true;lastY=e.getRawY();}
                return dragging;
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e){
                if(vt==null)vt=android.view.VelocityTracker.obtain();vt.addMovement(e);
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_MOVE:act.scroll.scrollBy(0,(int)(lastY-e.getRawY()));lastY=e.getRawY();return true;
                    case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
                        vt.computeCurrentVelocity(1000);if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP)act.scroll.fling((int)-vt.getYVelocity());
                        vt.recycle();vt=null;dragging=false;return true;
                    default:return true;
                }
            }
        };
        act.editStage.setOrientation(LinearLayout.VERTICAL);act.editStage.setBackgroundColor(StudioUi.BG);
        act.editStage.setPadding(act.dp(16),0,act.dp(16),act.dp(8));
        ((android.view.ViewGroup)back.getParent()).removeView(back);((android.view.ViewGroup)head.getParent()).removeView(head);
        LinearLayout top=new LinearLayout(act);top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(back,new LinearLayout.LayoutParams(-2,-2));
        // The title row keeps undo/redo and ⋮; the big "Editar clip" text goes, the video speaks for itself.
        if(((LinearLayout)head).getChildAt(0) instanceof TextView)((LinearLayout)head).getChildAt(0).setVisibility(android.view.View.INVISIBLE);
        top.addView(head,new LinearLayout.LayoutParams(0,-2,1));
        act.editStage.addView(top);
        ((android.view.ViewGroup)act.previewFrame.getParent()).removeView(act.previewFrame);
        int h=(int)(act.getResources().getDisplayMetrics().heightPixels*0.40f);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(h*9/16,h);fp.gravity=Gravity.CENTER_HORIZONTAL;
        act.editStage.addView(act.previewFrame,fp);
        TextView tapHint=new TextView(act);act.tapHintView=tapHint;tapHint.setText("Toca el video para reproducir o pausar");tapHint.setTextSize(12);
        tapHint.setTextColor(StudioUi.MUTED);tapHint.setGravity(Gravity.CENTER);tapHint.setPadding(0,act.dp(6),0,0);
        act.editStage.addView(tapHint,new LinearLayout.LayoutParams(-1,-2));
        act.hookOverlay=new TextView(act);act.hookOverlay.setGravity(Gravity.CENTER);act.hookOverlay.setTextColor(Color.WHITE);
        act.hookOverlay.setTypeface(StudioUi.black(act));act.hookOverlay.setShadowLayer(act.dp(3),0,act.dp(1),0xcc000000);act.hookOverlay.setPadding(act.dp(10),0,act.dp(10),0);
        act.hookOverlay.setVisibility(android.view.View.GONE);
        act.dimView=new android.view.View(act);act.dimView.setBackgroundColor(0x8c000000);act.dimView.setVisibility(android.view.View.GONE);
        act.previewFrame.addView(act.dimView,new FrameLayout.LayoutParams(-1,-1));
        act.previewFrame.addView(act.hookOverlay,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        dragVertically(act.hookOverlay,true);
        // Tabs
        ReaderKit.Slider tabs=new ReaderKit.Slider(act,0);tabs.fill=StudioUi.SURFACE_HI;tabs.round=18;act.editTabsView=tabs;tabs.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,22));tabs.setPadding(act.dp(4),act.dp(4),act.dp(4),act.dp(4));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,act.dp(48));tp.topMargin=act.dp(12);act.editStage.addView(tabs,tp);
        int at=act.editPage.indexOfChild(workspace);act.editPage.removeView(workspace);
        LinearLayout trim=new LinearLayout(act),subs=new LinearLayout(act),looks=new LinearLayout(act);
        for(LinearLayout t:new LinearLayout[]{trim,subs,looks})t.setOrientation(LinearLayout.VERTICAL);
        while(workspace.first.getChildCount()>0){android.view.View v=workspace.first.getChildAt(0);workspace.first.removeViewAt(0);trim.addView(v);}
        int i=0;
        while(workspace.second.getChildCount()>0){android.view.View v=workspace.second.getChildAt(0);workspace.second.removeViewAt(0);(i<styleAt?subs:looks).addView(v);i++;}
        if(subs.getChildCount()>0)subs.getChildAt(0).setVisibility(android.view.View.GONE);   // "Subtítulos" heading: the tab says it
        if(looks.getChildCount()>0)looks.getChildAt(0).setVisibility(android.view.View.GONE);  // "Estilo de subtítulos" heading
        buildHookControls(looks);
        LinearLayout[] panes={trim,subs,looks};String[] names={"Recorte","Subtítulos","Estilo"};TextView[] labels=new TextView[3];act.editTabs=labels;
        for(int k=0;k<3;k++){
            final int index=k;TextView t=new TextView(act);t.setText(names[k]);t.setTextSize(14);t.setGravity(Gravity.CENTER);
            t.setTypeface(StudioUi.medium());
            t.setOnClickListener(v->{int from=0;for(int j=0;j<3;j++)if(panes[j].getVisibility()==android.view.View.VISIBLE)from=j;
                if(from!=index)v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                for(int j=0;j<3;j++){panes[j].setVisibility(j==index?android.view.View.VISIBLE:android.view.View.GONE);
                labels[j].setSelected(j==index);labels[j].setTextColor(j==index?StudioUi.TEXT:StudioUi.MUTED);}tabs.to(index);
                // The new tab slides in from the side it is on (left tab from the left, right tab from the right).
                if(StudioUi.motion()&&from!=index)StudioUi.enter(panes[index],index>from);act.scroll.scrollTo(0,0);});
            labels[k]=t;tabs.addView(t,new LinearLayout.LayoutParams(0,-1,1));
            LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=act.dp(14);act.editPage.addView(panes[k],at+k,pp);
        }
        labels[0].performClick();
        // Stage and page share a row: stacked on phones, side by side when the screen is wide.
        act.editRow=new LinearLayout(act);
        int at2=act.shellRoot.indexOfChild(act.scroll);android.view.ViewGroup.LayoutParams slp=act.scroll.getLayoutParams();
        act.shellRoot.removeView(act.scroll);act.shellRoot.addView(act.editRow,at2,slp);
        act.editRow.addView(act.editStage);act.editRow.addView(act.scroll);act.editStage.setVisibility(android.view.View.GONE);
        layoutEditRow();
    }
    static int nearest(float pos){int best=0;for(int i=1;i<MainActivity.POSITIONS.length;i++)if(Math.abs(MainActivity.POSITIONS[i]-pos)<Math.abs(MainActivity.POSITIONS[best]-pos))best=i;return Math.abs(MainActivity.POSITIONS[best]-pos)<0.08f?best:-1;}
    /** Slider value (100 = 1×) to a speed in 0.05 steps; it settles on 1.25 / 1.5 / 1.75 when you pass close by. */
    static float snapSpeed(int v){
        float x=Math.round(v/5f)*0.05f;
        for(float p:ClipLook.SPEEDS)if(Math.abs(x-p)<0.021f)return p;
        return Math.max(1f,Math.min(2f,Math.round(x*100)/100f));
    }
    /**
     * Tapping the speed opens a panel right under the video (the controls below move down a little): a wide bar with
     * the usual speeds marked and tappable, and the exact value while sliding.
     */
    void toggleSpeedGlass(FrameLayout frame){
        if(act.speedGlass==null){
            act.speedGlass=new LinearLayout(act);act.speedGlass.setOrientation(LinearLayout.VERTICAL);act.speedGlass.setPadding(act.dp(14),act.dp(10),act.dp(14),act.dp(4));
            act.speedGlass.setBackground(StudioUi.shape(act,StudioUi.SURFACE,StudioUi.BORDER,20));
            LinearLayout top=new LinearLayout(act);top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=new TextView(act);name.setText("Velocidad");name.setTextSize(15);name.setTextColor(StudioUi.TEXT);
            name.setTypeface(StudioUi.medium());top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            act.glassValue=new TextView(act);act.glassValue.setTextSize(17);act.glassValue.setTextColor(StudioUi.ACCENT);act.glassValue.setTypeface(StudioUi.strong());
            top.addView(act.glassValue);
            act.speedGlass.addView(top);
            act.speedSlider=new SpeedBar(act);
            act.speedSlider.listen((sp,done)->{act.glassValue.setText(ClipLook.speedLabel(sp));act.setSpeed(sp);
                act.handler.removeCallbacks(act.hideGlass);act.handler.postDelayed(act.hideGlass,5000);});
            act.speedGlass.addView(act.speedSlider,new LinearLayout.LayoutParams(-1,-2));
            act.speedGlass.setClickable(true);
            // Under the video, inside the editor column.
            android.view.ViewGroup parent=(android.view.ViewGroup)frame.getParent();
            LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,-2);gp.topMargin=act.dp(10);gp.bottomMargin=act.dp(2);
            parent.addView(act.speedGlass,parent.indexOfChild(frame)+1,gp);
            act.speedGlass.setVisibility(android.view.View.GONE);
        }
        act.handler.removeCallbacks(act.hideGlass);
        if(act.speedGlass.getVisibility()==android.view.View.VISIBLE){act.collapse(act.speedGlass);return;}
        act.speedSlider.set(act.look.speed);act.glassValue.setText(ClipLook.speedLabel(act.look.speed));
        act.expand(act.speedGlass);
        act.handler.postDelayed(act.hideGlass,5000);
    }
    void paintSpeed(){
        if(act.speedChip!=null)act.speedChip.setText(ClipLook.speedLabel(act.look.speed));
        if(act.speedRecorte!=null)act.speedRecorte.set(act.look.speed);
        if(act.speedSlider!=null)act.speedSlider.set(act.look.speed);
        if(act.glassValue!=null)act.glassValue.setText(ClipLook.speedLabel(act.look.speed));
    }
    void paintBack(){
        if(act.backSection!=null&&act.style!=null){int m=act.style.getSelectedItemPosition();act.backSection.setVisibility(m==2||m==CaptionStyle.POP?android.view.View.VISIBLE:android.view.View.GONE);}
        if(act.noBackChip==null)return;boolean none=act.look.captionBackground==ClipLook.NO_BACKGROUND;
        if(act.alphaBar!=null){act.alphaBar.setEnabled(!none);((android.view.View)act.alphaBar.getParent()).setAlpha(none?0.4f:1f);}
        act.noBackChip.setBackground(StudioUi.shape(act,none?StudioUi.ACCENT:StudioUi.SURFACE_HI,0,20));act.noBackChip.setTextColor(none?StudioUi.ON_ACCENT:StudioUi.TEXT);
        if(none||act.look.captionBackground==0)act.backRow.selectNone();else act.backRow.select(0xff000000|(act.look.captionBackground&0xffffff));
    }
    /**
     * Keyboard open: the bottom tabs hide, and on a clip the video becomes a small strip with the tabs and hint hidden,
     * so what you are typing stays in view right above the keyboard.
     */
    void keyboardChanged(boolean open){
        if(act.tabBar!=null)act.tabBar.setVisibility(open?android.view.View.GONE:android.view.View.VISIBLE);
        if(act.previewFrame==null||act.editStage==null||act.activePage!=act.editPage)return;
        int vis=open?android.view.View.GONE:android.view.View.VISIBLE;
        if(act.editTabsView!=null)act.editTabsView.setVisibility(vis);
        if(act.tapHintView!=null)act.tapHintView.setVisibility(vis);
        int h=(int)(act.getResources().getDisplayMetrics().heightPixels*(open?0.13f:0.40f));
        android.view.ViewGroup.LayoutParams lp=act.previewFrame.getLayoutParams();lp.height=h;lp.width=h*9/16;act.previewFrame.requestLayout();
        if(!open){shrinkStage();return;}
        act.scroll.postDelayed(()->{android.view.View f=act.getCurrentFocus();if(f==null)return;
            android.graphics.Rect r=new android.graphics.Rect();f.getDrawingRect(r);
            try{act.scroll.offsetDescendantRectToMyCoords(f,r);}catch(Exception e){return;}
            int target=r.top-act.dp(24);
            if(r.bottom-target>act.scroll.getHeight())target=r.bottom-act.scroll.getHeight()+act.dp(16);
            act.scroll.smoothScrollTo(0,Math.max(0,target));},180);
    }
    void dragVertically(android.view.View v,boolean isTitle){
        final float[] down=new float[2];final boolean[] moved=new boolean[1];
        v.setOnTouchListener((view,e)->{
            int h=act.previewFrame==null?0:act.previewFrame.getHeight();if(h==0||act.working)return false;
            switch(e.getActionMasked()){
                case android.view.MotionEvent.ACTION_DOWN:down[0]=e.getRawY();down[1]=view.getTranslationY();moved[0]=false;
                    view.getParent().requestDisallowInterceptTouchEvent(true);return true;
                case android.view.MotionEvent.ACTION_MOVE:{float dy=e.getRawY()-down[0];
                    if(!moved[0]&&Math.abs(dy)<act.dp(6))return true;
                    if(!moved[0]){moved[0]=true;act.draggingText=true;StudioUi.haptic(view,false);}
                    float pos=ClipLook.safe(-(down[1]+dy)*2f/h);view.setTranslationY(-pos*h/2f);
                    if(isTitle)act.look.titlePos=pos;else act.look.captionPos=pos;return true;}
                case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                    if(moved[0]){act.draggingText=false;
                        // Snap to Arriba / En medio / Abajo when close.
                        for(float snap:act.POSITIONS)if(Math.abs((isTitle?act.look.titlePos:act.look.captionPos)-snap)<0.06f){if(isTitle)act.look.titlePos=snap;else act.look.captionPos=snap;}
                        paintHook();act.lookChanged();}
                    else if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP)act.previewFrame.performClick();
                    return true;
                default:return true;
            }
        });
    }
    /**
     * The Estilo tab, top to bottom: style, letter color, letter (typeface and size), position,
     * background (only for the styles that have one), title, real sample, follow the face.
     */
    void buildHookControls(LinearLayout looks){
        android.view.View head=looks.getChildCount()>0?looks.getChildAt(0):null;
        java.util.List<android.view.View> keep=new java.util.ArrayList<>();
        for(int i=0;i<looks.getChildCount();i++)keep.add(looks.getChildAt(i));
        looks.removeAllViews();
        if(head!=null)looks.addView(head);
        // A topic at a time, right under the video: it was one page so long that the change and its result were never seen together.
        String[] topics={"Estilo","Color","Letra","Título","Encuadre"};LinearLayout[] parts=new LinearLayout[topics.length];TextView[] chips=new TextView[topics.length];
        android.widget.HorizontalScrollView chipScroll=new android.widget.HorizontalScrollView(act);chipScroll.setHorizontalScrollBarEnabled(false);chipScroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        LinearLayout chipRow=new LinearLayout(act);chipScroll.addView(chipRow);looks.addView(chipScroll,new LinearLayout.LayoutParams(-1,-2));
        for(int k=0;k<topics.length;k++){
            final int index=k;parts[k]=new LinearLayout(act);parts[k].setOrientation(LinearLayout.VERTICAL);
            TextView chip=ReaderKit.role(ReaderKit.words(act,topics[k],14,StudioUi.TEXT,600));chips[k]=chip;chip.setGravity(Gravity.CENTER);chip.setPadding(act.dp(12),0,act.dp(12),0);StudioUi.pressable(chip);
            chip.setOnClickListener(v->{
                boolean changed=parts[index].getVisibility()!=android.view.View.VISIBLE;
                for(int n=0;n<parts.length;n++){boolean on=n==index;parts[n].setVisibility(on?android.view.View.VISIBLE:android.view.View.GONE);chips[n].setSelected(on);
                    chips[n].setBackground(StudioUi.shape(act,on?StudioUi.TEXT:StudioUi.SURFACE_HI,0,22));chips[n].setTextColor(on?StudioUi.BG:StudioUi.TEXT);}
                if(changed&&StudioUi.motion()){parts[index].setAlpha(0f);parts[index].animate().alpha(1f).setDuration(160).setInterpolator(StudioUi.EASE_OUT).start();}
                chipScroll.smoothScrollTo(Math.max(0,v.getLeft()-act.dp(60)),0);act.scroll.scrollTo(0,0);});
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,act.dp(44));if(k>0)cp.leftMargin=act.dp(6);chipRow.addView(chip,cp);
            LinearLayout.LayoutParams part=new LinearLayout.LayoutParams(-1,-2);part.topMargin=act.dp(12);looks.addView(parts[k],part);
        }
        act.styleTopics=chips;
        // 1. Style.
        parts[0].addView(act.presets);
        // 2. Letter color.
        TextView colorTitle=new TextView(act);colorTitle.setText("Color de la letra");colorTitle.setTextSize(16);colorTitle.setTextColor(StudioUi.TEXT);
        colorTitle.setPadding(act.dp(2),act.dp(4),0,act.dp(4));parts[1].addView(colorTitle);
        parts[1].addView(act.colorRow);
        // 2b. Background color, the line right under the letter color (only Clásico and Pop have a background).
        act.backSection=new LinearLayout(act);act.backSection.setOrientation(LinearLayout.VERTICAL);parts[1].addView(act.backSection);
        TextView backTitle=new TextView(act);backTitle.setText("Color del fondo");backTitle.setTextSize(16);backTitle.setTextColor(StudioUi.TEXT);
        backTitle.setPadding(act.dp(2),act.dp(14),0,act.dp(4));act.backSection.addView(backTitle);
        if(act.backLineView.getParent()!=null)((android.view.ViewGroup)act.backLineView.getParent()).removeView(act.backLineView);
        act.backSection.addView(act.backLineView);
        LinearLayout back=new LinearLayout(act);back.setOrientation(LinearLayout.VERTICAL);back.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,16));
        LinearLayout.LayoutParams bkp=new LinearLayout.LayoutParams(-1,-2);bkp.topMargin=act.dp(10);act.backSection.addView(back,bkp);
        act.alphaBar=slider(back,"Transparencia del fondo",10,100,100,v->{act.look.captionAlpha=Math.round(v*2.55f);act.lookChanged();},v->v==100?"Sólido":(100-v)+"% transparente");
        // 3. Letter: typeface and size.
        LinearLayout letter=StudioUi.section(parts[2],"Letra",null);
        act.fontPills=StudioUi.choice(letter,"Tipografía",null,new String[]{"Normal","Condensada","Serif","Gruesa"},act.font.getSelectedItemPosition(),i->{act.font.setSelection(i);act.lookChanged();});
        act.sizeBar=slider(letter,"Tamaño",60,180,Math.round(act.look.captionScale*100),v->{act.look.captionScale=v/100f;act.lookChanged();},v->v+"%");
        // 4. Position.
        LinearLayout where=StudioUi.section(parts[2],"Posición",null);
        act.capPosPills=StudioUi.choice(where,"Subtítulos",null,act.POSITION_NAMES,nearest(act.look.captionPos),i->{act.look.captionPos=act.POSITIONS[i];act.lookChanged();});
        // 6. Title.
        LinearLayout card=StudioUi.section(parts[3],"Título",null);
        act.titleModePills=StudioUi.choice(card,"Mostrar el título",null,new String[]{"No","Al inicio","Al final","Todo el tiempo"},act.look.titleMode,i->{
            act.look.titleMode=i;paintHook();act.lookChanged();
            if(i!=ClipLook.TITLE_OFF&&act.player!=null&&act.ready&&!act.restoring){double d=act.seconds(act.end)-act.seconds(act.start);
                act.player.seekTo((int)((act.seconds(act.start)+(i==ClipLook.TITLE_END?Math.max(0,d-ClipLook.TITLE_SECONDS):0))*1000));act.player.start();}});
        act.titleExtras=new LinearLayout(act);act.titleExtras.setOrientation(LinearLayout.VERTICAL);card.addView(act.titleExtras);
        act.hookField=StudioUi.edit(act);act.hookField.setSingleLine(false);act.hookField.setMaxLines(3);act.hookField.setHint("Escribe el título");
        act.hookField.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        StudioUi.fieldRow(act.titleExtras,"Texto del título",null,act.hookField);
        act.hookField.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable e){act.look.title=e.toString();act.lookChanged();}
        });
        act.titlePosPills=StudioUi.choice(act.titleExtras,"Posición del título",null,act.POSITION_NAMES,nearest(act.look.titlePos),i->{act.look.titlePos=act.POSITIONS[i];act.lookChanged();});
        act.dimSwitch=new Switch(act);
        StudioUi.toggle(act.titleExtras,"Oscurecer el video detrás",null,act.dimSwitch);
        act.dimSwitch.setOnCheckedChangeListener((b,c)->{act.look.dim=c;act.lookChanged();});
        // 7. Real sample.  8. Follow the face.
        if(act.styleCardView.getParent()!=null)((android.view.ViewGroup)act.styleCardView.getParent()).removeView(act.styleCardView);
        LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(-1,-2);scp.topMargin=act.dp(24);looks.addView(act.styleCardView,scp);
        LinearLayout face=StudioUi.section(parts[4],"Encuadre",null);
        StudioUi.item(face,"Persona en el centro","",act::pickPerson);
        act.personRow=(LinearLayout)face.getChildAt(face.getChildCount()-1);
        paintPersonRow();
        StudioUi.toggle(face,"Seguir a la persona","Para videos horizontales: el cuadro se mueve con ella. Revisa con «Ver muestra real».",act.faceTracking);
        // Hidden pieces that other code still reads (spinners).
        for(android.view.View v:keep)if(v!=head&&v!=act.presets&&v!=act.colorRow&&v!=act.backLineView&&v!=act.styleCardView&&v.getParent()==null){v.setVisibility(android.view.View.GONE);looks.addView(v);}
        for(int k=2;k<5;k++)parts[k].getChildAt(0).setVisibility(android.view.View.GONE); // its button already says the name
        chips[0].performClick();
        paintHook();
    }
    /** A labelled slider that applies live while you move it. */
    SeekBar slider(LinearLayout card,String title,int min,int max,int value,java.util.function.IntConsumer changed,java.util.function.IntFunction<String> label){
        StudioUi.divider(card);
        LinearLayout box=new LinearLayout(act);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(act.dp(16),act.dp(12),act.dp(16),act.dp(10));
        LinearLayout top=new LinearLayout(act);
        TextView t=new TextView(act);t.setText(title);t.setTextSize(16);t.setTextColor(StudioUi.TEXT);top.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        TextView v=new TextView(act);v.setTextSize(14);v.setTextColor(StudioUi.MUTED);top.addView(v);box.addView(top);
        SeekBar bar=new SeekBar(act);bar.setMax(max-min);bar.setProgress(Math.max(0,Math.min(max-min,value-min)));StudioUi.decorate(bar);
        v.setText(label.apply(value));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){v.setText(label.apply(p+min));if(user&&!act.restoring)changed.accept(p+min);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){StudioUi.haptic(s,false);}
        });
        bar.setTag(min);
        box.addView(bar,new LinearLayout.LayoutParams(-1,act.dp(40)));card.addView(box);
        return bar;
    }
    void paintFont(){if(act.fontPills!=null&&act.font!=null)act.fontPills.accept(act.font.getSelectedItemPosition());}
    void paintHook(){
        paintSpeed();if(act.player!=null)act.player.setSpeed(act.look.speed);
        if(act.hookField==null)return;
        boolean was=act.restoring;act.restoring=true;
        if(act.titleModePills!=null)act.titleModePills.accept(act.look.titleMode);
        if(!act.hookField.getText().toString().equals(act.look.title))act.hookField.setText(act.look.title);
        act.titleExtras.setVisibility(act.look.titleMode==ClipLook.TITLE_OFF?android.view.View.GONE:android.view.View.VISIBLE);
        if(act.titlePosPills!=null)act.titlePosPills.accept(nearest(act.look.titlePos));
        if(act.capPosPills!=null)act.capPosPills.accept(nearest(act.look.captionPos));
        if(act.sizeBar!=null)act.sizeBar.setProgress(Math.round(act.look.captionScale*100)-60);
        if(act.alphaBar!=null)act.alphaBar.setProgress((act.look.captionAlpha<0?100:Math.round(act.look.captionAlpha/2.55f))-10);
        paintFont();
        paintBack();
        act.dimSwitch.setChecked(act.look.dim);
        ((android.view.View)act.dimSwitch.getParent()).setVisibility(act.look.titleMode==ClipLook.TITLE_ALWAYS?android.view.View.GONE:android.view.View.VISIBLE);
        act.restoring=was;
    }
    /** While you scroll down to edit phrases and style, the video stays visible as a small floating preview. */
    void floatPreview(){
        shrinkStage();
        if(act.previewFrame==null||act.previewPane==null)return;
        if(act.editStage!=null)return; // the video is always visible in the stage now
        boolean want=false;int top=0;android.view.View content=act.scroll.getChildAt(0);
        if(act.activePage==act.editPage&&act.previewFrame.getHeight()>0){
            for(android.view.View v=act.previewFrame;v!=null&&v!=content;v=(android.view.View)v.getParent())top+=v.getTop();
            want=act.scroll.getScrollY()>top+act.previewFrame.getHeight()*0.55f;
        }
        if(!want){
            if(act.previewFloating){act.previewFloating=false;
                act.previewFrame.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0).setDuration(160).setInterpolator(StudioUi.EASE_OUT).start();
                act.previewFrame.setElevation(0);act.previewPane.setTranslationZ(0);}
            return;
        }
        if(!act.previewFloating){act.previewFloating=true;
            for(android.view.View v=act.previewFrame;v!=null&&v!=act.scroll;v=(android.view.View)v.getParent())if(v instanceof android.view.ViewGroup&&v!=act.previewFrame){((android.view.ViewGroup)v).setClipChildren(false);((android.view.ViewGroup)v).setClipToPadding(false);}
            act.previewFrame.setElevation(act.dp(12));act.previewPane.setTranslationZ(act.dp(12));
            act.previewFrame.setPivotX(act.previewFrame.getWidth());act.previewFrame.setPivotY(0);
            act.previewFrame.animate().cancel();act.previewFrame.setScaleX(0.38f);act.previewFrame.setScaleY(0.38f);}
        int left=0;for(android.view.View v=act.previewFrame;v!=null&&v!=content;v=(android.view.View)v.getParent())left+=v.getLeft();
        act.previewFrame.setTranslationX(content.getWidth()-act.dp(14)-(left+act.previewFrame.getWidth()));
        act.previewFrame.setTranslationY(act.scroll.getScrollY()-top+act.dp(10));
    }
    /** Small editable box under the wave: "Inicio 22:28.4". Accepts m:ss, m:ss.s or seconds. */
    EditText trimBox(String label){
        LinearLayout box=new LinearLayout(act);box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView l=new TextView(act);l.setText(label);l.setTextSize(12);l.setTextColor(StudioUi.MUTED);l.setGravity(Gravity.CENTER);box.addView(l);
        EditText e=StudioUi.edit(act);e.setSingleLine(true);e.setTextSize(15);e.setTextColor(StudioUi.TEXT);e.setGravity(Gravity.CENTER);
        e.setFontFeatureSettings("tnum");e.setBackground(StudioUi.shape(act,StudioUi.SURFACE,StudioUi.BORDER,12));
        e.setPadding(act.dp(6),act.dp(8),act.dp(6),act.dp(8));
        // Number keyboard: type seconds ("5.3") or minutes:seconds ("1:05.3").
        e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.:,"));
        e.setRawInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setSelectAllOnFocus(true);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        Runnable apply=()->{
            double v=parseClock(e.getText().toString());
            if(v<0){e.setText(act.clockFine(label.equals("Inicio")?act.seconds(act.start):act.seconds(act.end)));return;}
            double a=act.seconds(act.start),b=act.seconds(act.end);
            // Same path as dragging the wave: the subtitles are cut to the new interval, never lost.
            if(label.equals("Inicio")){if(v>=b){act.note("El inicio debe ser antes del fin.");return;}if(Math.abs(v-a)>0.001)applyTrim(v,b);}
            else{if(v<=a){act.note("El fin debe ser después del inicio.");return;}if(Math.abs(v-b)>0.001)applyTrim(a,v);}
        };
        e.setOnEditorActionListener((v,id,ev)->{apply.run();e.clearFocus();
            ((android.view.inputmethod.InputMethodManager)act.getSystemService(act.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(),0);return true;});
        // Tap = the whole time is selected, ready to type over. The keyboard opening shrinks the video and moves the
        // box, which used to drop the selection: it is selected again once the layout settles.
        // First tap: everything selected (type over it). Any tap after that puts the cursor where you touch, to fix
        // one digit; it used to select everything again on every tap, so you could never place the cursor.
        Runnable reselect=()->{if(e.hasFocus())e.selectAll();};
        e.setOnFocusChangeListener((v,f)->{if(!f){e.removeCallbacks(reselect);apply.run();}else{e.postDelayed(reselect,120);e.postDelayed(reselect,400);}});
        final boolean[] wasFocused={false};
        e.setOnTouchListener((v,ev)->{
            if(ev.getAction()==android.view.MotionEvent.ACTION_DOWN)wasFocused[0]=e.hasFocus();
            if(ev.getAction()==android.view.MotionEvent.ACTION_UP&&wasFocused[0])e.removeCallbacks(reselect);
            return false;});
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=act.dp(4);p.leftMargin=act.dp(4);p.rightMargin=act.dp(4);box.addView(e,p);
        act.controls.add(e);
        return e;
    }
    LinearLayout nudgeGroup(boolean isStart){
        LinearLayout g=new LinearLayout(act);g.setGravity(Gravity.CENTER);
        g.setBackground(StudioUi.shape(act,StudioUi.SURFACE,StudioUi.BORDER,16));
        TextView minus=nudgeButton("−0.1"),here=nudgeButton(isStart?"Inicio aquí":"Fin aquí"),plus=nudgeButton("+0.1");
        here.setTextColor(StudioUi.ACCENT);
        minus.setOnClickListener(v->nudgeTrim(isStart,-0.1));plus.setOnClickListener(v->nudgeTrim(isStart,0.1));
        here.setOnClickListener(v->{if(!act.ready||act.working)return;double now=act.player.getCurrentPosition()/1000.0;
            if(isStart)applyTrim(Math.min(now,act.seconds(act.end)-0.3),act.seconds(act.end));else applyTrim(act.seconds(act.start),Math.max(now,act.seconds(act.start)+0.3));
            StudioUi.haptic(v,false);});
        g.addView(minus,new LinearLayout.LayoutParams(act.dp(48),act.dp(44)));g.addView(here,new LinearLayout.LayoutParams(0,act.dp(44),1));g.addView(plus,new LinearLayout.LayoutParams(act.dp(48),act.dp(44)));
        return g;
    }
    TextView nudgeButton(String text){
        TextView t=new TextView(act);t.setText(text);t.setTextSize(13);t.setGravity(Gravity.CENTER);t.setTextColor(StudioUi.TEXT);
        t.setTypeface(StudioUi.medium());t.setSingleLine(true);StudioUi.pressable(t);act.controls.add(t);return t;
    }
    void nudgeTrim(boolean isStart,double by){
        if(!act.ready||act.working)return;double a=act.seconds(act.start),b=act.seconds(act.end);
        if(isStart){a=Math.max(0,Math.min(b-0.3,a+by));applyTrim(a,b);act.player.seekTo((int)(a*1000));}
        else{b=Math.max(a+0.3,b+by);applyTrim(a,b);act.player.seekTo((int)(Math.max(a,b-1.5)*1000));}
    }
    static double parseClock(String t){
        try{t=t.trim().replace(',','.');if(t.isEmpty())return -1;
            if(t.contains(":")){String[] p=t.split(":");double v=0;for(String x:p)v=v*60+Double.parseDouble(x.trim());return v;}
            return Double.parseDouble(t);}catch(Exception e){return -1;}
    }
    void editMenu(){
        act.menu(act.menuAnchor,new String[]{"Guardar ahora","Inicio y fin exactos","Rehacer clip","Actualizar onda","Compartir el último MP4","Eliminar el clip"},
            new Runnable[]{act::saveProject,act::exactTrim,act::redoClip,act::loadWaveform,act::shareLastExport,act::deleteOpenClip});
    }
    void loadWaveform(){
        // Also while a class is being processed (it used to stay empty then): it only reads a few minutes of audio.
        if(!act.ready||act.source==null||act.waveform==null||act.activePage!=act.editPage)return;
        final Uri uri=act.source;final int version=++act.waveformVersion;
        double a=act.seconds(act.start),b=act.seconds(act.end),duration=act.player.getDuration()/1000.0;
        if(a<0||b<=a||duration<=0)return;
        final double l=Math.max(0,a-8),r=Math.min(duration,Math.min(b+8,l+196));
        if(r<=l)return;
        act.waveform.loading(l,r,a,b);
        act.waveformWorker.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try{float[] peaks=WaveformTrim.peaks(AudioDecoder.read(act,uri,l,r,text->{if(version!=act.waveformVersion)throw new java.util.concurrent.CancellationException();}),120);
                act.runOnUiThread(()->{if(!act.isDestroyed()&&version==act.waveformVersion)act.waveform.setPeaks(peaks);});
            }catch(Exception|LinkageError e){act.runOnUiThread(()->{if(!act.isDestroyed()&&version==act.waveformVersion)act.waveform.unavailable();});}
        });
    }
    void applyTrim(double a,double b){
        if(!act.ready||act.working||b<=a)return;
        act.lastExportUri=null;
        double oldA=act.seconds(act.start),oldB=act.seconds(act.end);
        // Cut from the subtitles as they were before trimming started: moving a handle in and back out
        // brings them all back, and widening the clip keeps the ones it had.
        if(act.trimBase==null){act.trimBase=act.caption.getText().toString();act.trimBaseA=oldA;act.trimBaseB=oldB;}
        List<Captions.Cue> adjusted=Collections.emptyList();
        boolean extendsRange=a<act.trimBaseA-.6||b>act.trimBaseB+.6;
        try{adjusted=Captions.slice(Captions.parse(act.trimBase,act.trimBaseB-act.trimBaseA),a-act.trimBaseA,b-act.trimBaseA);}
        catch(Exception e){adjusted=null;}
        if(adjusted==null){act.note("No se pudieron ajustar los subtítulos; se dejaron como estaban.");adjusted=Collections.emptyList();
            try{adjusted=Captions.slice(Captions.parse(act.caption.getText().toString(),1e6),a-oldA,b-oldA);}catch(Exception ignored){}}
        act.adjustingTrim=true;
        act.start.setText(String.format(Locale.US,"%.3f",a));act.end.setText(String.format(Locale.US,"%.3f",b));
        act.caption.setText(Captions.serialize(adjusted));act.adjustingTrim=false;
        act.refreshCaptions();act.waveform.interval(a,b);act.player.seekTo((int)(a*1000));act.autosave();
        if(extendsRange&&!act.trimAsked){act.trimAsked=true;new Sheet(act).setTitle("Actualizar subtítulos").setMessage("La parte nueva del clip todavía no tiene subtítulos. Los que ya tenías se quedan. ¿Hacer los de la parte nueva?").setPositiveButton("Hacer subtítulos",(d,w)->act.transcribe()).setNegativeButton("Después",null).show();}
    }
    void paintPersonRow(){if(act.personRow!=null)StudioUi.rowDetailIn(act.personRow,act.look.frameX>=0?"Elegida · toca para cambiar":"Toca para elegir a quien habla");}
    /** "Toca a la persona que habla": a frame of the class with the vertical box over the chosen person. */
    void pickPerson(){
        if(act.source==null||!act.ready||act.working)return;
        final Uri uri=act.source;final double t=(act.seconds(act.start)+act.seconds(act.end))/2;
        act.progressPanel.show("Abriendo el video…");
        act.frameWorker.execute(()->{
            android.graphics.Bitmap frame=null;
            try(android.media.MediaMetadataRetriever m=new android.media.MediaMetadataRetriever()){
                m.setDataSource(act,uri);frame=m.getScaledFrameAtTime(Math.round(t*1000000),android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,1280,1280);
            }catch(Exception ignored){}
            final android.graphics.Bitmap f=frame;
            act.runOnUiThread(()->{act.progressPanel.show("");if(act.isDestroyed())return;if(f==null){act.note("No se pudo leer el video.");return;}act.showPersonPicker(f);});
        });
    }
    void askPerson(ProcessingJob j){
        if(act.working||j==null||act.personAsked.contains(j.id)||PersonPicker.answered(act,j.id))return;
        java.util.List<java.io.File> files=PersonPicker.frames(act,j.id);
        if(files.isEmpty())return;
        java.util.List<android.graphics.Bitmap> frames=new java.util.ArrayList<>();
        java.util.Set<String> shown=new java.util.HashSet<>();
        for(java.io.File f:files){android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeFile(f.getPath());if(b!=null){frames.add(b);shown.add(f.getName());}}
        if(frames.isEmpty())return;
        act.personAsked.add(j.id);
        final String id=j.id;
        // More pictures keep arriving while the question is open: «Otra imagen» picks them up.
        act.morePictures=()->{for(java.io.File f:PersonPicker.frames(act,id))if(shown.add(f.getName())){android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeFile(f.getPath());if(b!=null)frames.add(b);}};
        act.showPersonPicker(frames,.5f,"Selecciona a la persona que habla",
            "Si no sale (una intro, un título), toca «Otra imagen». Tócala en la imagen: todos los clips de esta clase se centran en ella. La clase se sigue procesando.",
            x->{PersonPicker.choose(act,id,x,act.lastPickedY,act.lastPickedZoom);act.note("Listo: los clips se centran en ella.");},
            ()->PersonPicker.choose(act,id,-2f,-1f));
    }
    /** The preview framed like the export: the box you chose, or the automatic one. */
    void applyFocus(){if(act.player==null||act.look==null)return;if(act.look.zoom>0)act.player.setFocus(act.look.frameX,act.look.frameY,act.look.zoom);else act.player.setFocus(act.look.frameX,act.look.frameY);}
    void ensureTrack(){
        if(act.faceTracking==null||!act.faceTracking.isChecked()||act.source==null||!act.ready){act.previewTrack=null;act.trackKey="";if(act.player!=null&&act.look!=null)applyFocus();return;}
        final Uri uri=act.source;final double a=act.seconds(act.start),b=act.seconds(act.end);final float person=act.look.frameX;
        String key=uri+"|"+Math.round(a*10)+"|"+Math.round(b*10)+"|"+Math.round(person*100);
        if(key.equals(act.trackKey)||act.tracking)return;
        // Already followed in this session (same clip, trim and person): no need to look again.
        FaceCrop known=act.trackCache.get(key);
        if(known==null)known=Tracks.stored(act,act.openProjectName,Tracks.key(uri.toString(),a,b,person));
        if(known!=null){act.previewTrack=known;act.trackKey=key;act.trackCache.put(key,known);return;}
        // The background follow is on this clip right now: wait for it instead of looking twice.
        if(act.openProjectName!=null&&Tracks.busy(act.openProjectName)){
            act.waitClip=act.openProjectName;
            if(act.tapHintView instanceof TextView)((TextView)act.tapHintView).setText("Siguiendo a la persona · "+Math.max(0,Tracks.progress(act.waitClip))+"%");
            Tracks.listen(act.trackWaiter);
            return;
        }
        act.tracking=true;
        if(act.tapHintView instanceof TextView)((TextView)act.tapHintView).setText("Siguiendo a la persona…");
        final int gen=act.trackGeneration;
        act.worker.execute(()->{
            FaceCrop t=null;
            // Another clip opened meanwhile: stop looking at this one (it held up the next clip for a minute).
            try{t=FaceCrop.scan(act,uri,a,b,person,x->{if(gen!=act.trackGeneration)throw new java.util.concurrent.CancellationException();
                    // The percentage, so you can see it is working.
                    java.util.regex.Matcher pm=java.util.regex.Pattern.compile("(\\d+)%").matcher(x);
                    if(pm.find()){String pct=pm.group(1);act.runOnUiThread(()->{if(gen==act.trackGeneration&&act.tapHintView instanceof TextView)((TextView)act.tapHintView).setText("Siguiendo a la persona · "+pct+"%");});}},
                // What is known so far: the preview already follows the first part of the clip.
                part->act.runOnUiThread(()->{if(gen==act.trackGeneration&&uri.equals(act.source)&&part.foundFace())act.previewTrack=part;}));}catch(Exception ignored){}
            final FaceCrop track=t;
            act.runOnUiThread(()->{if(gen!=act.trackGeneration)return;act.tracking=false;
                if(act.tapHintView instanceof TextView)((TextView)act.tapHintView).setText(track==null||!track.foundFace()
                    ?"No se encontró a la persona"+(BodyTrack.lastError.isEmpty()?"":" ("+BodyTrack.lastError+")")
                    :"cara".equals(track.how)?"Siguiendo su cara"+(BodyTrack.lastError.isEmpty()?"":" (cuerpo: "+BodyTrack.lastError+")")
                    :"Siguiendo a la persona ✓");
                act.handler.postDelayed(()->{if(!act.tracking&&act.tapHintView instanceof TextView)((TextView)act.tapHintView).setText("Toca el video para reproducir o pausar");},6000);
                if(uri.equals(act.source)&&!act.player.isPlaying())act.player.reload();
                if(act.isDestroyed()||!uri.equals(act.source))return;
                act.previewTrack=track!=null&&track.foundFace()?track:null;act.trackKey=key;
                if(act.previewTrack!=null){act.trackCache.put(key,act.previewTrack);Tracks.store(act,act.openProjectName,Tracks.key(uri.toString(),a,b,person),act.previewTrack);if(act.trackCache.size()>8)act.trackCache.remove(act.trackCache.keySet().iterator().next());}
                // The trim or the person may have changed while it looked: look again.
                act.handler.post(act::ensureTrack);});
        });
    }
    /** Clips made before framing existed: find the speaker once, then the preview and the export center on them. */
    void ensureFrame(){
        // -1: never looked. -2: an older search found nobody (it looked at small pictures): try once more. -3: nobody.
        // Also clips that know where the person is left-right but not how high (from before the closer framing).
        boolean needY=act.look.frameX>=0&&act.look.frameY<0;
        if(((act.look.frameX!=-1f&&act.look.frameX!=-2f)&&!needY)||act.source==null)return;
        final Uri uri=act.source;final double a=act.seconds(act.start),b=act.seconds(act.end);
        act.worker.execute(()->{
            float[] face=FaceCrop.findFace(act,uri,a,b);
            act.runOnUiThread(()->{if(act.isDestroyed()||!uri.equals(act.source))return;
                if(!needY)act.look.frameX=face[0]<0?-3f:face[0];
                act.look.frameY=face[0]<0?-2f:face[1];
                applyFocus();paintPersonRow();act.autosave();});
        });
    }
}
