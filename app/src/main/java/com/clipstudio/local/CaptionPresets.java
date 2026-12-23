package com.clipstudio.local;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.util.*;

final class CaptionPresets extends LinearLayout {
    interface Listener {void apply(int style,int color,int font);}
    private final TextView[] cards=new TextView[4];
    private static final int[] MODES={3,1,2,4},COLORS={0,0,0,4},FONTS={3,1,0,3};
    private final String[] names={"Karaoke","Impacto","Clásico","Pop"};
    CaptionPresets(Context c,Listener listener){
        super(c);setOrientation(VERTICAL);
        for(int row=0;row<2;row++){
            LinearLayout line=new LinearLayout(c);line.setOrientation(HORIZONTAL);addView(line);
            for(int col=0;col<2;col++){
                int i=row*2+col;
                LinearLayout card=new LinearLayout(c);card.setOrientation(VERTICAL);card.setPadding(StudioUi.dp(c,8),StudioUi.dp(c,6),StudioUi.dp(c,8),StudioUi.dp(c,6));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(StudioUi.dp(c,3),StudioUi.dp(c,3),StudioUi.dp(c,3),StudioUi.dp(c,3));line.addView(card,p);
                TextView preview=new TextView(c);cards[i]=preview;preview.setGravity(Gravity.CENTER);preview.setTextSize(19);preview.setTypeface(android.graphics.Typeface.DEFAULT);
                preview.setBackground(StudioUi.shape(c,NEUTRAL,StudioUi.LIGHT?0xffb5b9c0:0xff5a5f66,10));
                List<Captions.Cue> sample=Collections.singletonList(new Captions.Cue(0,3,"Una gran enseñanza"));
                preview.setText(CaptionStyle.render(sample,1.1,COLORS[i]==4?0xff67d8ff:Color.WHITE,MODES[i],0,FONTS[i]));
                card.addView(preview,new LayoutParams(-1,StudioUi.dp(c,84)));
                TextView name=new TextView(c);name.setText(names[i]);name.setTextColor(StudioUi.TEXT);name.setGravity(Gravity.CENTER);card.addView(name);
                card.setContentDescription("Estilo "+names[i]);card.setFocusable(true);card.setClickable(true);
                StudioUi.pressable(card);card.setOnClickListener(v->{listener.apply(MODES[i],COLORS[i],FONTS[i]);highlight(MODES[i]);});
            }
        }
    }
    /** A plain mid-grey: black blocks and white letters both stand out on it, in light and dark mode. */
    static final int NEUTRAL=0xff7d828a;
    void highlight(int mode){for(int i=0;i<cards.length;i++)if(cards[i]!=null){
        android.graphics.drawable.GradientDrawable g=StudioUi.shape(getContext(),NEUTRAL,0,10);
        g.setStroke(StudioUi.dp(getContext(),MODES[i]==mode?3:1),MODES[i]==mode?StudioUi.ACCENT:(StudioUi.LIGHT?0xffb5b9c0:0xff5a5f66));cards[i].setBackground(g);}}
}
