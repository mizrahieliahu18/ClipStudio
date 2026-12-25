package com.clipstudio.local;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Projects: the list, a project's page (clips, Word, folleto), the library, clip rows, covers and menus. */
final class ProjectsScreen {
    final MainActivity act;
    ProjectsScreen(MainActivity act) { this.act = act; }
    /** Covers on screen, to show how far the following of each clip is. */
    final java.util.Map<String,android.view.View[]> coverViews=new java.util.HashMap<>();
    boolean coversListening;
    void showFolders(){
        act.foldersPage.removeAllViews();act.currentFolder=null;act.folderGrid=null;act.cloudIcons.clear();act.libraryKind=null;
        LinearLayout head=new LinearLayout(act);head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ht=new TextView(act);ht.setText("Proyectos");ht.setTextSize(StudioUi.PAGE);ht.setTextColor(StudioUi.TEXT);ht.setTypeface(StudioUi.display(act));
        head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));
        TextView plus=new TextView(act);plus.setText(StudioUi.icon(act,R.drawable.ic_plus,24,StudioUi.ON_ACCENT));plus.setGravity(Gravity.CENTER);plus.setTextColor(StudioUi.ON_ACCENT);
        plus.setBackground(StudioUi.shape(act,StudioUi.ACCENT,0,22));plus.setContentDescription("Nuevo proyecto");plus.setIncludeFontPadding(false);
        plus.setOnClickListener(v->{if(!act.working)act.showPage(act.createPage);});StudioUi.pressable(plus);
        // Search inside everything said in every class.
        android.widget.ImageView find=new android.widget.ImageView(act);find.setImageResource(R.drawable.ic_search);find.setColorFilter(StudioUi.TEXT);find.setPadding(act.dp(13),act.dp(13),act.dp(13),act.dp(13));
        find.setBackground(StudioUi.shape(act,StudioUi.SURFACE_HI,0,22));find.setContentDescription("Buscar en mis clases");
        find.setOnClickListener(v->{if(!act.working)ClassSearch.show(act);});StudioUi.pressable(find);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(act.dp(48),act.dp(48));fp.rightMargin=act.dp(10);head.addView(find,fp);
        head.addView(plus,new LinearLayout.LayoutParams(act.dp(48),act.dp(48)));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=act.dp(8);hp.bottomMargin=act.dp(14);act.foldersPage.addView(head,hp);
        List<org.json.JSONObject> drafts2=CreateDrafts.all(act);
        List<ProjectFolders.Folder> list=ProjectFolders.all(act,act.drafts);
        // Translations are projects too, and so is a class that is only text: they stand together, like books on a shelf. With clips, the
        // class goes below with its picture.
        List<BookTranslation> books=BookTranslation.all(act);
        List<ProjectFolders.Folder> words=new ArrayList<>();
        for(ProjectFolders.Folder f:list)if((ProjectFolders.hasDocument(act,f,"full")||ProjectFolders.hasDocument(act,f,"brief")||ProjectFolders.advance(act,f)!=null)&&ProjectFolders.clips(act.drafts,f).isEmpty())words.add(f);
        list.removeAll(words);
        LinearLayout shelf=new LinearLayout(act);shelf.setOrientation(LinearLayout.VERTICAL);
        if(list.size()+words.size()>2){
            EditText search=StudioUi.search(act,"Buscar proyecto",q->{act.folderQuery=q;fillShelf(shelf,books,words,false);fillFolders(list);});
            search.setText(act.folderQuery);
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.bottomMargin=act.dp(16);act.foldersPage.addView(search,sp);
        }
        act.foldersPage.addView(shelf);fillShelf(shelf,books,words,false);
        if(list.isEmpty()&&drafts2.isEmpty()&&books.isEmpty()&&words.isEmpty()){TextView none=ReaderKit.words(act,"Aquí van a estar tus clases, con sus clips, su Word y su folleto.",16,StudioUi.MUTED,500);none.setLineSpacing(0,1.2f);none.setPadding(0,act.dp(12),0,act.dp(18));act.foldersPage.addView(none);
            act.foldersPage.addView(ReaderKit.pill(act,"Crear mi primer proyecto",true,()->{if(!act.working)act.showPage(act.createPage);}),new LinearLayout.LayoutParams(-1,act.dp(56)));act.showPage(act.foldersPage);return;}
        if(!drafts2.isEmpty()){
            TextView dl=act.homeLabel("Borradores");dl.setPadding(act.dp(4),0,0,act.dp(10));act.foldersPage.addView(dl);
            android.widget.HorizontalScrollView hs=new android.widget.HorizontalScrollView(act);hs.setHorizontalScrollBarEnabled(false);
            LinearLayout strip=new LinearLayout(act);hs.addView(strip);
            for(int i=0;i<drafts2.size();i++){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);if(i>0)p.leftMargin=act.dp(12);strip.addView(draftCard(drafts2.get(i)),p);}
            LinearLayout.LayoutParams hsp=new LinearLayout.LayoutParams(-1,-2);hsp.bottomMargin=act.dp(22);act.foldersPage.addView(hs,hsp);
        }
        if(list.isEmpty()){act.showPage(act.foldersPage);return;}
        if(!drafts2.isEmpty()||!books.isEmpty()||!words.isEmpty()){TextView pl=act.homeLabel("Clases con clips");pl.setPadding(act.dp(4),0,0,act.dp(10));act.foldersPage.addView(pl);}
        act.folderGrid=new LinearLayout(act);act.folderGrid.setOrientation(LinearLayout.VERTICAL);act.foldersPage.addView(act.folderGrid);
        fillFolders(list);
        act.showPage(act.foldersPage);StudioUi.stagger(act.folderGrid);
    }
    /** Books and written classes, each a cover with its name on it (a class without clips has no picture of its own). */
    void fillShelf(LinearLayout shelf,List<BookTranslation> books,List<ProjectFolders.Folder> words,boolean whole){
        shelf.removeAllViews();if(books.isEmpty()&&words.isEmpty())return;
        String q=StudioUi.fold(act.folderQuery).trim();List<android.view.View> cards=new ArrayList<>();int nBooks=0,left=0;
        // Smaller than the class cards (one column more): a book on a shelf, not a poster.
        int cols=Math.max(3,Math.min(6,(int)(act.contentWidthDp()/150)));
        for(BookTranslation b:books){
            if(!q.isEmpty()&&!StudioUi.fold(b.title()).contains(q))continue;nBooks++;
            TextView meta=new TextView(act);meta.setText(b.finished()?"Lista":(100*b.done()/Math.max(1,b.pages()))+"% traducido");
            // While it translates, the percentage follows the book on disk.
            Runnable[] tick={null};tick[0]=()->{if(!meta.isAttachedToWindow())return;
                // Read the (big) book off the screen's thread: doing it here every 4 s made Proyectos stutter.
                new Thread(()->{try{BookTranslation f=BookTranslation.open(b.folder);String t=f.finished()?"Lista":(100*f.done()/Math.max(1,f.pages()))+"% traducido";meta.post(()->meta.setText(t));}catch(Exception ignored){}}).start();
                meta.postDelayed(tick[0],8000);};
            meta.postDelayed(tick[0],4000);
            cards.add(standing(b.title(),meta,()->{if(b.done()>0)BookReader.open(act,b);else TranslateSheet.options(act,b,null);},()->TranslateSheet.options(act,b,null)));
        }
        // With many written classes only the newest two rows show: the rest are one tap (or a search) away.
        int most=whole||!q.isEmpty()?Integer.MAX_VALUE:((nBooks+cols-1)/cols+2)*cols;
        for(ProjectFolders.Folder f:words){
            if(!q.isEmpty()&&!StudioUi.fold(f.name).contains(q))continue;if(cards.size()>=most){left++;continue;}
            boolean full=ProjectFolders.hasDocument(act,f,"full"),brief=ProjectFolders.hasDocument(act,f,"brief");java.io.File half=full?null:ProjectFolders.advance(act,f);
            TextView meta=new TextView(act);meta.setText(half!=null?"Van "+Advance.count(half):full&&brief?"Word · Folleto":full?"Word":"Folleto");
            cards.add(standing(f.name,meta,()->{if(act.working)return;if(half!=null)Advance.open(act,half);else openWritten(f,full?"full":"brief");},()->folderMenu(f,true)));
        }
        if(cards.isEmpty())return;
        TextView tl=act.homeLabel(words.isEmpty()?"Traducciones":books.isEmpty()?"Word":"Libros y Word");tl.setPadding(act.dp(4),0,0,act.dp(10));shelf.addView(tl);
        LinearLayout row=null;
        for(int k=0;k<cards.size();k++){
            if(k%cols==0){row=new LinearLayout(act);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=act.dp(16);shelf.addView(row,rp);}
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);if(k%cols>0)cp.leftMargin=act.dp(12);row.addView(cards.get(k),cp);
        }
        while(row!=null&&row.getChildCount()<cols){android.view.View sp=new android.view.View(act);LinearLayout.LayoutParams spp=new LinearLayout.LayoutParams(0,1,1);spp.leftMargin=act.dp(12);row.addView(sp,spp);}
        if(left>0){LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,act.dp(48));mp.bottomMargin=act.dp(10);shelf.addView(ReaderKit.pill(act,"Ver "+left+" más",false,()->fillShelf(shelf,books,words,true)),mp);}
        android.view.View gap=new android.view.View(act);shelf.addView(gap,new LinearLayout.LayoutParams(1,act.dp(10)));
    }
    /** One of them: deep green, a thin frame and the title in the middle (the cover it has in "Mis libros" and inside), with its menu. */
    private android.view.View standing(String called,TextView meta,Runnable open,Runnable menu){
        String t=called.replaceAll("[\\s\\u200e\\u200f\\u202a-\\u202e]+"," ").trim();
        LinearLayout card=new LinearLayout(act);card.setOrientation(LinearLayout.VERTICAL);
        FrameLayout cover=new FrameLayout(act){@Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);super.onMeasure(w,MeasureSpec.makeMeasureSpec(width*3/2,MeasureSpec.EXACTLY));}};
        cover.setBackground(StudioUi.shape(act,ReaderKit.COVER,0,8));cover.setClipToOutline(true);cover.setElevation(act.dp(3));
        android.view.View frame=new android.view.View(act);frame.setBackground(StudioUi.shape(act,0,ReaderKit.COVER_LINE,4));
        FrameLayout.LayoutParams frp=new FrameLayout.LayoutParams(-1,-1);frp.setMargins(act.dp(7),act.dp(7),act.dp(7),act.dp(7));cover.addView(frame,frp);
        TextView title=new TextView(act);title.setText(t);title.setTextColor(0xFFEDEDED);title.setTextSize(14);title.setTypeface(Typeface.create("serif",Typeface.BOLD));
        title.setGravity(Gravity.CENTER);title.setMaxLines(5);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setLineSpacing(0,1.1f);
        title.setPadding(act.dp(14),act.dp(14),act.dp(14),act.dp(14));cover.addView(title,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        card.addView(cover,new LinearLayout.LayoutParams(-1,-2));
        TextView name=new TextView(act);name.setText(t);name.setTextSize(13);name.setTextColor(StudioUi.TEXT);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTypeface(StudioUi.medium());name.setPadding(0,act.dp(6),0,0);card.addView(name);
        meta.setTextSize(12);meta.setTextColor(StudioUi.MUTED);card.addView(meta);
        card.setOnClickListener(v->open.run());card.setOnLongClickListener(v->{menu.run();return true;});StudioUi.pressable(card);return card;
    }
    private void openWritten(ProjectFolders.Folder f,String output){
        EditorialProject doc=ProjectFolders.document(act,f,output);if(doc==null){showFolder(f);return;}
        act.startActivity(new Intent(act,EditorialActivity.class).putExtra("dictionary",act.getPreferences(act.MODE_PRIVATE).getString("dictionary","")).putExtra("completedFolder",doc.folder.getName()).putExtra("completedOutput",output));
    }
    void fillFolders(List<ProjectFolders.Folder> all){
        LinearLayout grid=act.folderGrid;if(grid==null)return;grid.removeAllViews();
        String q=StudioUi.fold(act.folderQuery).trim();
        List<ProjectFolders.Folder> list=new ArrayList<>();
        for(ProjectFolders.Folder f:all)if(q.isEmpty()||StudioUi.fold(f.name).contains(q))list.add(f);
        if(list.isEmpty()){TextView none=new TextView(act);none.setText("Ningún proyecto se llama así.");none.setTextColor(StudioUi.MUTED);
            none.setTextSize(15);none.setPadding(act.dp(4),act.dp(12),0,0);grid.addView(none);return;}
        LinearLayout row=null;
        // Columns follow the real width: 2 on phones, 3-4 on tablets.
        int cols=Math.max(2,Math.min(4,(int)(act.contentWidthDp()/230)));
        for(int i=0;i<list.size();i++){
            if(i%cols==0){row=new LinearLayout(act);row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=StudioUi.dp(act,16);grid.addView(row,rp);}
            ProjectFolders.Folder f=list.get(i);
            LinearLayout card=new LinearLayout(act);card.setOrientation(LinearLayout.VERTICAL);
            android.widget.ImageView cover=coverView(f,16,9);card.addView(cover);
            LinearLayout info=new LinearLayout(act);info.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout texts=new LinearLayout(act);texts.setOrientation(LinearLayout.VERTICAL);
            TextView name=new TextView(act);name.setText(f.name);name.setTextSize(15);name.setTextColor(StudioUi.TEXT);name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTypeface(StudioUi.medium());name.setPadding(0,StudioUi.dp(act,8),0,0);texts.addView(name);
            TextView meta=new TextView(act);meta.setTextSize(12);meta.setTextColor(StudioUi.MUTED);meta.setText(folderSummary(f));texts.addView(meta);
            info.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(act.dp(22),act.dp(22));ip.topMargin=act.dp(10);
            info.addView(cloudIcon(()->folderCloud(f)),ip);
            info.addView(dots(()->folderMenu(f,true)));
            card.addView(info);
            card.setClickable(true);card.setOnClickListener(v->{if(!act.working)showFolder(f);});StudioUi.pressable(card);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);
            if(i%cols>0)cp.leftMargin=StudioUi.dp(act,16);
            row.addView(card,cp);
        }
        while(row!=null&&row.getChildCount()<cols){android.view.View spacer=new android.view.View(act);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,1,1);sp.leftMargin=StudioUi.dp(act,16);row.addView(spacer,sp);}
    }
    /** Grey cover with "Borrador" written on it; the video's thumbnail, if any, shows through in grey. */
    android.view.View draftCard(org.json.JSONObject d){
        LinearLayout card=new LinearLayout(act);card.setOrientation(LinearLayout.VERTICAL);
        FrameLayout cover=new FrameLayout(act);cover.setBackground(StudioUi.shape(act,StudioUi.SURFACE_HI,0,16));cover.setClipToOutline(true);
        String yt=d.optString("youtube");
        if(ProjectFolders.youtubeId(yt)!=null){
            android.widget.ImageView img=new android.widget.ImageView(act);img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            android.graphics.ColorMatrix gray=new android.graphics.ColorMatrix();gray.setSaturation(0);
            img.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));img.setAlpha(0.35f);
            ProjectFolders.Folder tmp=new ProjectFolders.Folder();tmp.source=yt;tmp.name="";tmp.id="";
            Thumbs.into(img,()->ProjectFolders.cover(act.getApplicationContext(),tmp));
            cover.addView(img,new FrameLayout.LayoutParams(-1,-1));
        }
        TextView tag=new TextView(act);tag.setText("BORRADOR");tag.setTextSize(13);tag.setLetterSpacing(0.15f);tag.setTextColor(0xffd0d0d0);
        tag.setTypeface(StudioUi.medium());
        cover.addView(tag,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        card.addView(cover,new LinearLayout.LayoutParams(act.dp(176),act.dp(99)));
        LinearLayout info=new LinearLayout(act);
        TextView n=new TextView(act);String name=d.optString("name");n.setText(name.isEmpty()?"Sin nombre":name);n.setTextSize(14);
        n.setTextColor(StudioUi.TEXT);n.setMaxLines(1);n.setEllipsize(android.text.TextUtils.TruncateAt.END);n.setPadding(0,act.dp(8),0,0);
        info.addView(n,new LinearLayout.LayoutParams(0,-2,1));
        info.addView(dots(()->menu(act.menuAnchor,new String[]{"Continuar","Eliminar borrador"},new Runnable[]{()->act.openCreateDraft(d),()->{CreateDrafts.delete(act,d.optString("id"));showFolders();}})));
        card.addView(info,new LinearLayout.LayoutParams(act.dp(176),-2));
        card.setClickable(true);card.setOnClickListener(v->{if(!act.working)act.openCreateDraft(d);});StudioUi.pressable(card);
        return card;
    }
    android.widget.ImageView coverView(ProjectFolders.Folder f,int w,int h){
        android.widget.ImageView cover=new android.widget.ImageView(act){
            @Override protected void onMeasure(int ws,int hs){int width=MeasureSpec.getSize(ws);int height=width*h/w;int max=getResources().getDisplayMetrics().heightPixels*2/5;setMeasuredDimension(width,Math.min(height,max));}
        };
        cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,16));cover.setClipToOutline(true);
        DraftStore store=act.drafts;android.content.Context app=act.getApplicationContext();
        Thumbs.into(cover,"folder-"+f.key(),()->{
            android.graphics.Bitmap b=ProjectFolders.cover(app,f);
            // The class is on the other device: the first clip's picture (from its cloud piece) stands in.
            if(b==null)for(String clip:ProjectFolders.clips(store,f)){try{b=ProjectFolders.clipCover(app,clip,store.load(clip));}catch(Exception ignored){}if(b!=null)break;}
            return b;});
        return cover;
    }
    android.widget.ImageView cloudIcon(java.util.function.Supplier<CloudMedia.State> state){
        android.widget.ImageView v=new android.widget.ImageView(act);v.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        act.cloudIcons.add(new Object[]{v,state});paintCloud(v,state.get());return v;
    }
    void paintCloud(android.widget.ImageView v,CloudMedia.State s){
        if(s==CloudMedia.State.OFF||s==CloudMedia.State.MISSING){v.setVisibility(android.view.View.GONE);return;}
        v.setVisibility(android.view.View.VISIBLE);
        v.setImageResource(s==CloudMedia.State.DONE?R.drawable.ic_cloud_done:s==CloudMedia.State.UPLOADING?R.drawable.ic_cloud_up:R.drawable.ic_cloud_down);
        v.setColorFilter(s==CloudMedia.State.DONE?StudioUi.MUTED:StudioUi.ACCENT);
        v.setContentDescription(s==CloudMedia.State.DONE?"Guardado en la nube":s==CloudMedia.State.UPLOADING?"Falta subir a la nube":"En la nube, sin bajar a este aparato");
    }
    void refreshCloudIcons(){
        for(Object[] o:act.cloudIcons)paintCloud((android.widget.ImageView)o[0],((java.util.function.Supplier<CloudMedia.State>)o[1]).get());
    }
    /** A project's icon sums up its clips. */
    CloudMedia.State folderCloud(ProjectFolders.Folder f){
        boolean any=false,up=false,down=false;
        for(String clip:ProjectFolders.clips(act.drafts,f)){
            CloudMedia.State s;try{s=CloudMedia.state(act,clip,act.drafts.load(clip));}catch(Exception e){continue;}
            if(s==CloudMedia.State.OFF)return s;
            if(s==CloudMedia.State.UPLOADING)up=true;else if(s==CloudMedia.State.IN_CLOUD)down=true;else if(s==CloudMedia.State.DONE)any=true;
        }
        return up?CloudMedia.State.UPLOADING:down?CloudMedia.State.IN_CLOUD:any?CloudMedia.State.DONE:CloudMedia.State.OFF;
    }
    String folderSummary(ProjectFolders.Folder f){
        int clips=ProjectFolders.clips(act.drafts,f).size();
        EditorialProject full=ProjectFolders.document(act,f,"full"),brief=ProjectFolders.document(act,f,"brief");
        List<String> parts=new ArrayList<>();
        parts.add(clips==1?"1 clip":clips+" clips");
        if(full!=null&&!full.text("full").trim().isEmpty())parts.add("Word");
        if(brief!=null&&!brief.text("brief").trim().isEmpty())parts.add("Folleto");
        return String.join(" · ",parts);
    }
    /** Inside a project: cover, name and the three sections. */
    void showFolder(ProjectFolders.Folder f){
        act.currentFolder=f;act.folderPage.removeAllViews();act.cloudIcons.clear();act.libraryKind=null;
        LinearLayout.LayoutParams backp=new LinearLayout.LayoutParams(-2,-2);backp.bottomMargin=act.dp(8);
        act.folderPage.addView(StudioUi.back(act,"Proyectos",()->{if(!act.working)act.showFolders();}),backp);
        act.folderPage.addView(coverView(f,16,9));
        LinearLayout header=new LinearLayout(act);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(0,StudioUi.dp(act,14),0,StudioUi.dp(act,16));
        TextView name=new TextView(act);name.setText(f.name);name.setTextSize(24);name.setTextColor(StudioUi.TEXT);name.setTypeface(StudioUi.display(act));
        header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(dots(()->folderMenu(f,false)));
        act.folderPage.addView(header);

        List<String> clips=ProjectFolders.clips(act.drafts,f);
        LinearLayout clipList=new LinearLayout(act);clipList.setOrientation(LinearLayout.VERTICAL);
        clipList.setVisibility((act.returning?act.returnClipsOpen:!clips.isEmpty())?android.view.View.VISIBLE:android.view.View.GONE);act.folderClipList=clipList;
        LinearLayout clipsRow=StudioUi.row(act,"Clips",clips.isEmpty()?"Aún no hay clips · toca para crear":(clips.size()==1?"1 clip":clips.size()+" clips")+" · toca para ocultar o mostrar",()->{
            if(clips.isEmpty()){act.startClipsFor(f);return;}
            boolean show=clipList.getVisibility()!=android.view.View.VISIBLE;
            clipList.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);if(show)StudioUi.stagger(clipList);
        });
        StudioUi.add(act.folderPage,clipsRow);act.folderPage.addView(clipList);
        for(String clip:clips)clipItem(clipList,clip,true);
        if(!clips.isEmpty()){TextView more=new TextView(act);more.setText("Crear más clips de este video");more.setTextSize(14);more.setTextColor(StudioUi.ACCENT);
            more.setMinHeight(StudioUi.dp(act,44));more.setGravity(android.view.Gravity.CENTER_VERTICAL);StudioUi.pressable(more);more.setOnClickListener(v->act.startClipsFor(f));clipList.addView(more);}

        documentRow(f,"full","Word","Documento completo de la clase");
        documentRow(f,"brief","Folleto","Versión corta para imprimir");
        act.showPage(act.folderPage);
    }
    void showLibrary(String kind){
        boolean clipsOnly=kind.equals("clips");
        act.folderPage.removeAllViews();act.cloudIcons.clear();
        act.folderPage.addView(StudioUi.back(act,"Inicio",()->{act.libraryKind=null;act.showPage(act.homePage);}),new LinearLayout.LayoutParams(-2,-2));
        TextView title=new TextView(act);title.setText(clipsOnly?"Clips":"Documentos");title.setTextSize(StudioUi.PAGE);title.setTextColor(StudioUi.TEXT);
        title.setTypeface(StudioUi.display(act));title.setPadding(0,act.dp(10),0,act.dp(6));act.folderPage.addView(title);
        boolean any=false;
        for(ProjectFolders.Folder f:ProjectFolders.all(act,act.drafts)){
            List<String> clips=clipsOnly?ProjectFolders.clips(act.drafts,f):new ArrayList<>();
            boolean full=!clipsOnly&&ProjectFolders.hasDocument(act,f,"full"),brief=!clipsOnly&&ProjectFolders.hasDocument(act,f,"brief");
            if(clipsOnly?clips.isEmpty():!full&&!brief)continue;
            any=true;
            TextView head=new TextView(act);head.setText(StudioUi.withIcon(act,f.name+" ",R.drawable.ic_chevron,18,StudioUi.MUTED));head.setTextSize(18);head.setTextColor(StudioUi.TEXT);
            head.setTypeface(StudioUi.strong());head.setPadding(act.dp(4),act.dp(18),0,act.dp(10));
            StudioUi.pressable(head);head.setOnClickListener(v->{if(!act.working)showFolder(f);});act.folderPage.addView(head);
            act.currentFolder=f;
            if(clipsOnly){LinearLayout group=new LinearLayout(act);group.setOrientation(LinearLayout.VERTICAL);act.folderPage.addView(group);for(String clip:clips)clipItem(group,clip,false);}
            else{if(full)documentRow(f,"full","Word","Documento completo de la clase");if(brief)documentRow(f,"brief","Folleto","Versión corta para imprimir");}
        }
        act.currentFolder=null;act.libraryKind=kind;
        if(!any)act.label(act.folderPage,clipsOnly?"Todavía no hay clips.":"Todavía no hay documentos.");
        act.showPage(act.folderPage);if(!act.returning)StudioUi.stagger(act.folderPage);
    }
    void paintCover(String clip){
        android.view.View[] v=coverViews.get(clip);if(v==null)return;
        android.widget.ImageView thumb=(android.widget.ImageView)v[0];TextView pct=(TextView)v[1];
        int p=Tracks.progress(clip);
        if(p<0){
            boolean wasBusy=thumb.getColorFilter()!=null;
            thumb.setColorFilter(null);pct.setText("");
            // Just finished: the cover is made again, framed on the person.
            if(wasBusy){Bundle st=null;try{st=act.drafts.load(clip);}catch(Exception ignored){}final Bundle fs=st;
                if(fs!=null){Thumbs.forget("clip-"+clip);Thumbs.into(thumb,"clip-"+clip,()->ProjectFolders.clipCover(act.getApplicationContext(),clip,fs));}}
        }else{
            android.graphics.ColorMatrix m=new android.graphics.ColorMatrix();m.setSaturation(p/100f);
            thumb.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));pct.setText(p+"%");
        }
        if(!coversListening){coversListening=true;Tracks.listen(()->{for(String k:new java.util.ArrayList<>(coverViews.keySet()))paintCover(k);});}
    }
    /** @param follow the clips of the open project are followed in the background; the list of all clips is not. */
    void clipItem(LinearLayout list,String clip,boolean follow){
        try{
            Bundle state=act.drafts.load(clip);if(state==null)return;
            LinearLayout item=new LinearLayout(act);item.setOrientation(LinearLayout.HORIZONTAL);item.setGravity(android.view.Gravity.CENTER_VERTICAL);
            item.setPadding(StudioUi.dp(act,10),StudioUi.dp(act,10),StudioUi.dp(act,12),StudioUi.dp(act,10));
            item.setBackground(StudioUi.shape(act,StudioUi.SURFACE,0,16));
            android.widget.ImageView thumb=new android.widget.ImageView(act);thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(StudioUi.shape(act,StudioUi.BORDER,0,10));thumb.setClipToOutline(true);
            // While the person is still being followed, the cover is grey, fills with color as it goes and shows the
            // percent; the clip opens at 100 %.
            android.widget.FrameLayout cover=new android.widget.FrameLayout(act);
            cover.addView(thumb,new android.widget.FrameLayout.LayoutParams(-1,-1));
            TextView pctView=new TextView(act);pctView.setTextColor(0xffffffff);pctView.setTextSize(15);pctView.setGravity(Gravity.CENTER);
            pctView.setTypeface(StudioUi.medium());pctView.setShadowLayer(act.dp(3),0,0,0xcc000000);
            cover.addView(pctView,new android.widget.FrameLayout.LayoutParams(-1,-1));
            item.addView(cover,new LinearLayout.LayoutParams(StudioUi.dp(act,54),StudioUi.dp(act,96)));
            Thumbs.into(thumb,"clip-"+clip,()->ProjectFolders.clipCover(act.getApplicationContext(),clip,state));
            if(follow)Tracks.want(act,clip,state);
            coverViews.put(clip,new android.view.View[]{thumb,pctView});
            paintCover(clip);
            LinearLayout texts=new LinearLayout(act);texts.setOrientation(LinearLayout.VERTICAL);texts.setPadding(StudioUi.dp(act,12),0,0,0);
            String title=state.getString("clipTitle","");if(title.trim().isEmpty())title="Clip";
            TextView t=new TextView(act);t.setText(title);t.setTextSize(15);t.setTextColor(StudioUi.TEXT);t.setMaxLines(3);t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setTypeface(StudioUi.medium());texts.addView(t);
            double a=Double.parseDouble(state.getString("start","0")),b=Double.parseDouble(state.getString("end","0"));
            String first="";try{List<Captions.Cue> cs=Captions.parse(state.getString("caption",""),b-a);if(!cs.isEmpty())first=cs.get(0).text;}catch(Exception ignored){}
            CloudMedia.State cloudState=CloudMedia.state(act,clip,state);
            String where=cloudState==CloudMedia.State.IN_CLOUD?"En la nube · se baja al abrirlo":cloudState==CloudMedia.State.MISSING?"El video está en el otro aparato":"";
            TextView d=new TextView(act);d.setText(where.isEmpty()?Math.round(b-a)+" s"+(first.isEmpty()?"":" · "+first):where);d.setTextSize(13);d.setTextColor(StudioUi.MUTED);d.setMaxLines(2);d.setEllipsize(android.text.TextUtils.TruncateAt.END);texts.addView(d);
            item.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
            item.addView(cloudIcon(()->{try{return CloudMedia.state(act,clip,act.drafts.load(clip));}catch(Exception e){return CloudMedia.State.OFF;}}),new LinearLayout.LayoutParams(act.dp(22),act.dp(22)));
            Runnable open=()->{if(act.working)return;
                int p=Tracks.progress(clip);
                if(p>=0){Snack.show(act,"Preparando el clip para seguir a la persona · "+p+"%",null,null);return;}
                act.openClip(clip,state);};
            final ProjectFolders.Folder owner=act.currentFolder;
            TextView up=new TextView(act),down=new TextView(act);
            Runnable paintVote=()->{int v=ClipFeedback.vote(act,clip);up.setText(StudioUi.icon(act,R.drawable.ic_like,22,v>0?StudioUi.ACCENT:StudioUi.MUTED));down.setText(StudioUi.icon(act,R.drawable.ic_dislike,22,v<0?StudioUi.ALERT:StudioUi.MUTED));up.setSelected(v>0);down.setSelected(v<0);};
            for(TextView vt:new TextView[]{up,down}){StudioUi.pressable(vt);vt.setGravity(Gravity.CENTER);
                vt.setContentDescription(vt==up?"Me gusta":"No me gusta");
                vt.setOnClickListener(v->{int want=vt==up?1:-1;int now=ClipFeedback.vote(act,clip);ClipFeedback.rate(act,clip,state,now==want?0:want);paintVote.run();
                    if(now!=want)Snack.show(act,want>0?"Anotado: buscaré más momentos así.":"Anotado: evitaré momentos así.",null,null);});
                item.addView(vt,new LinearLayout.LayoutParams(act.dp(44),act.dp(48)));}
            paintVote.run();
            item.addView(dots(null));
            android.view.View clipDots=item.getChildAt(item.getChildCount()-1);
            clipDots.setOnClickListener(v->menu(v,new String[]{"Editar","Rehacer clip","Eliminar"},new Runnable[]{open,()->{if(act.working)return;act.redoAfterOpen=true;open.run();
                // Already open and ready (no new loading): start right away.
                if(act.redoAfterOpen&&act.ready&&act.source!=null&&clip.equals(act.openProjectName)){act.redoAfterOpen=false;act.handler.postDelayed(()->act.redoClip(false),300);}
                // The video player can be slow to open while another clip is being redone: the picture for the person
                // is read straight from the file, so it does not have to wait for the player.
                act.handler.postDelayed(()->{if(act.redoAfterOpen&&act.source!=null&&clip.equals(act.openProjectName)){act.redoAfterOpen=false;act.redoAnyway=true;act.redoClip(false);}},2500);},()->{if(!act.working&&owner!=null)act.confirmDeleteClip(clip,owner);}}));
            item.setClickable(true);item.setOnClickListener(v->open.run());StudioUi.pressable(item);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=StudioUi.dp(act,8);list.addView(item,p);
        }catch(Exception ignored){}
    }
    void documentRow(ProjectFolders.Folder f,String output,String title,String what){
        EditorialProject doc=ProjectFolders.document(act,f,output);
        boolean ready=doc!=null&&!doc.text(output).trim().isEmpty();
        // Being made (or redone) right now, or waiting in line: say so, and opening it shows the progress.
        int making=makingNow(f,output);
        String detail=making==1?"Se está haciendo · toca para ver el avance":making==2?"En la fila · se hace después":ready?"Listo · toca para abrir":what+" · toca para crearlo";
        StudioUi.add(act.folderPage,StudioUi.row(act,title,detail,()->{
            if(act.working)return;
            if(making==1){act.startActivity(new Intent(act,EditorialActivity.class));return;}
            if(making==2){act.jobMenu();return;}
            Intent intent=new Intent(act,EditorialActivity.class);
            intent.putExtra("dictionary",act.getPreferences(act.MODE_PRIVATE).getString("dictionary",""));
            if(ready){intent.putExtra("completedFolder",doc.folder.getName());intent.putExtra("completedOutput",output);}
            else{if(ProjectFolders.youtubeId(f.source)!=null)intent.putExtra("url",f.source);intent.putExtra("title",f.name);intent.putExtra("output",output);}
            act.startActivity(intent);
        }));
    }
    /** 1 = this class's Word/folleto is being made now, 2 = it waits in line, 0 = neither. */
    int makingNow(ProjectFolders.Folder f,String output){
        ProcessingJob j=ProcessingJob.read(act);
        if(j!=null&&(ProcessingService.running||j.pending())&&JobLabels.makes(j.data,f,output))return 1;
        org.json.JSONArray q=ProcessingJob.queue(act);
        for(int i=0;i<q.length();i++){org.json.JSONObject o=q.optJSONObject(i);if(o!=null&&JobLabels.makes(o,f,output))return 2;}
        return 0;
    }
    /** Three-dot button: 44dp tap target, quiet until pressed. */
    TextView dots(Runnable action){
        TextView d=new TextView(act);d.setText(StudioUi.icon(act,R.drawable.ic_dots,24,StudioUi.MUTED));d.setTextColor(StudioUi.MUTED);
        d.setGravity(android.view.Gravity.CENTER);d.setContentDescription("Más opciones");
        d.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(act,48),StudioUi.dp(act,48)));
        d.setBackground(StudioUi.shape(act,0x00000000,0,22));d.setClickable(true);
        if(action!=null)d.setOnClickListener(v->{if(!act.working){act.menuAnchor=v;action.run();}});
        StudioUi.pressable(d);
        return d;
    }
    /** Dark popup anchored to the dots; the last destructive item is painted red. */
    void menu(android.view.View anchor,String[] labels,Runnable[] actions){
        android.widget.PopupMenu m=new android.widget.PopupMenu(new android.view.ContextThemeWrapper(act,android.R.style.Theme_DeviceDefault),anchor,android.view.Gravity.END);
        for(int i=0;i<labels.length;i++){
            CharSequence label=labels[i];
            if(labels[i].startsWith("Eliminar")){android.text.SpannableString red=new android.text.SpannableString(labels[i]);
                red.setSpan(new android.text.style.ForegroundColorSpan(0xffff6b6b),0,red.length(),0);label=red;}
            m.getMenu().add(0,i,i,label);
        }
        m.setOnMenuItemClickListener(item->{actions[item.getItemId()].run();return true;});
        m.show();
    }
    /** Saves the chosen picture as the project's cover, cropped to 16:9. */
    void setCover(Uri uri){
        final ProjectFolders.Folder f=act.coverFolder;if(f==null||uri==null)return;
        new Thread(()->{
            boolean ok=false;
            try(java.io.InputStream in=act.getContentResolver().openInputStream(uri)){
                android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeStream(in);
                if(b!=null){
                    int w=b.getWidth(),h=b.getHeight(),cw=w,ch=w*9/16;if(ch>h){ch=h;cw=h*16/9;}
                    android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(b,(w-cw)/2,(h-ch)/2,cw,ch);
                    android.graphics.Bitmap out=android.graphics.Bitmap.createScaledBitmap(crop,Math.min(960,cw),Math.min(960,cw)*9/16,true);
                    try(java.io.FileOutputStream o=new java.io.FileOutputStream(ProjectFolders.thumbFile(act,"folder-"+f.key()))){out.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,o);}Thumbs.forget("folder-"+f.key());
                    act.getSharedPreferences("covers",act.MODE_PRIVATE).edit().putBoolean(f.key(),true).apply();ok=true;
                }
            }catch(Exception ignored){}
            final boolean done=ok;
            act.runOnUiThread(()->{if(!done){Snack.show(act,"No se pudo usar esa imagen.",null,null);return;}
                Snack.show(act,"Portada cambiada.",null,null);if(act.coverFromList)showFolders();else showFolder(f);});
        },"cover").start();
    }
    void folderMenu(ProjectFolders.Folder f,boolean fromList){
        java.util.List<String> labels=new java.util.ArrayList<>();java.util.List<Runnable> actions=new java.util.ArrayList<>();
        if(fromList){labels.add("Abrir");actions.add(()->showFolder(f));}
        labels.add("Cambiar nombre");actions.add(()->act.renameFolder(f));
        labels.add("Crear más clips");actions.add(()->act.startClipsFor(f));
        labels.add("Cambiar portada");actions.add(()->{
            java.io.File cover=ProjectFolders.thumbFile(act,"folder-"+f.key());
            Runnable pick=()->{act.coverFolder=f;act.coverFromList=fromList;Intent i=new Intent(Intent.ACTION_GET_CONTENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);
                act.startActivityForResult(Intent.createChooser(i,"Elige la portada"),92);};
            if(act.getSharedPreferences("covers",act.MODE_PRIVATE).getBoolean(f.key(),false))
                new Sheet(act).setTitle("Portada").setItems(new CharSequence[]{"Elegir otra imagen","Volver a la original"},(d,w)->{
                    if(w==0)pick.run();else{cover.delete();Thumbs.forget("folder-"+f.key());act.getSharedPreferences("covers",act.MODE_PRIVATE).edit().remove(f.key()).apply();if(fromList)showFolders();else showFolder(f);}}).show();
            else pick.run();
        });
        labels.add("Archivar proyecto");actions.add(()->act.archiveProject(f));
        labels.add("Eliminar…");actions.add(()->act.deleteFromProject(f));
        menu(act.menuAnchor,labels.toArray(new String[0]),actions.toArray(new Runnable[0]));
    }
}
