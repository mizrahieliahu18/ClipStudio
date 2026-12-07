package com.clipstudio.local;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;
import android.view.TextureView;

/** Center-cropped 9:16 video preview, using the same crop geometry as the default exporter. */
final class VerticalPreview extends TextureView implements TextureView.SurfaceTextureListener {
    private MediaPlayer player;
    private Uri uri;
    private Surface surface;
    private boolean prepared;
    private int videoWidth,videoHeight,position;
    private MediaPlayer.OnPreparedListener onPrepared;
    private MediaPlayer.OnErrorListener onError;
    VerticalPreview(Context c){super(c);setSurfaceTextureListener(this);}
    void setOnPreparedListener(MediaPlayer.OnPreparedListener l){onPrepared=l;}
    void setOnErrorListener(MediaPlayer.OnErrorListener l){onError=l;}
    void setVideoURI(Uri u){stopPlayback();uri=u;retries=0;if(isAvailable())open();}
    private int retries;
    /** Opens the same video again where it was (after heavy picture reading, in case the picture went black). */
    void reload(){if(uri==null||!isAvailable())return;position=getCurrentPosition();boolean was=isPlaying();open();if(was)postDelayed(this::start,400);}
    private void open(){
        if(uri==null||!isAvailable())return;
        releasePlayer();
        try{
            surface=new Surface(getSurfaceTexture());
            MediaPlayer m=new MediaPlayer();player=m;m.setSurface(surface);
            m.setDataSource(getContext(),uri);
            m.setOnPreparedListener(v->{
                if(player!=v)return;
                prepared=true;videoWidth=v.getVideoWidth();videoHeight=v.getVideoHeight();crop();
                if(position>0)v.seekTo(position);
                if(onPrepared!=null)onPrepared.onPrepared(v);
            });
            m.setOnVideoSizeChangedListener((v,w,h)->{if(player==v){videoWidth=w;videoHeight=h;crop();}});
            m.setOnErrorListener((v,w,e)->{if(player!=v)return true;prepared=false;
                // The phone ran out of video decoders for a moment (the app was reading pictures of the same video):
                // open it again instead of leaving the preview black.
                if(retries<3){retries++;position=Math.max(position,0);postDelayed(this::open,500L*retries);return true;}
                return onError!=null&&onError.onError(v,w,e);});
            m.setOnInfoListener((v,what,extra)->{if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)retries=0;return false;});
            m.prepareAsync();
        }catch(Exception e){prepared=false;if(onError!=null)onError.onError(player,MediaPlayer.MEDIA_ERROR_UNKNOWN,0);releasePlayer();}
    }
    private void crop(){
        if(videoWidth<=0||videoHeight<=0||getWidth()<=0||getHeight()<=0)return;
        float vw=getWidth(),vh=getHeight();
        // Same framing as the export: closer when the speaker is low in the picture, centered on them.
        float zoom=fixedZoom>0?fixedZoom:FaceCrop.zoomFor(focusY);
        float scale=Math.max(vw/videoWidth,vh/videoHeight)*zoom;
        Matrix matrix=new Matrix();
        matrix.setScale(videoWidth*scale/vw,videoHeight*scale/vh,vw/2,vh/2);
        float w=videoWidth*scale,h=videoHeight*scale,spareX=(w-vw)/2,spareY=(h-vh)/2;
        if(focusX>=0)matrix.postTranslate(Math.max(-spareX,Math.min(spareX,(.5f-focusX)*w)),0);
        if(focusY>=0&&spareY>0){float center=focusY+FaceCrop.HEADROOM*vh/h;matrix.postTranslate(0,Math.max(-spareY,Math.min(spareY,(.5f-center)*h)));}
        setTransform(matrix);
    }
    private float focusX=-1,focusY=-1;
    void setFocusX(float x){move(x,focusY,fixedZoom);}
    /** Where the speaker's face is (0..1 each); a face low in the picture brings the camera a little closer. */
    void setFocus(float x,float y){move(x,y,-1);}
    /** While following: the closeness stays the same as the export's, only the position moves. */
    void setFocus(float x,float y,float zoom){move(x,y,zoom);}
    /** A big jump (picking the person, then the follow taking over) glides there instead of snapping side to side;
     *  the small steps of following play straight. */
    private android.animation.ValueAnimator glide;
    private void move(float x,float y,float zoom){
        boolean far=focusX>=0&&x>=0&&Math.abs(x-focusX)>.06f;
        if(glide!=null){glide.cancel();glide=null;}
        if(!far||!android.animation.ValueAnimator.areAnimatorsEnabled()){focusX=x;focusY=y;fixedZoom=zoom;crop();return;}
        final float fx=focusX,fy=focusY;fixedZoom=zoom;
        glide=android.animation.ValueAnimator.ofFloat(0f,1f);glide.setDuration(320);
        glide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        glide.addUpdateListener(an->{float k=(float)an.getAnimatedValue();focusX=fx+(x-fx)*k;focusY=fy<0||y<0?y:fy+(y-fy)*k;crop();});
        glide.start();
    }
    private float fixedZoom=-1;
    private void releasePlayer(){
        prepared=false;
        if(player!=null){player.release();player=null;}
        if(surface!=null){surface.release();surface=null;}
    }
    void stopPlayback(){uri=null;position=0;releasePlayer();}
    boolean isPlaying(){try{return prepared&&player!=null&&player.isPlaying();}catch(Exception e){return false;}}
    int getDuration(){try{return prepared?player.getDuration():0;}catch(Exception e){return 0;}}
    int getCurrentPosition(){try{return prepared?player.getCurrentPosition():position;}catch(Exception e){return position;}}
    // SEEK_CLOSEST: land on the exact frame (the default jumps to the previous keyframe, seconds earlier).
    void seekTo(int value){position=Math.max(0,value);if(prepared)try{player.seekTo((long)position,MediaPlayer.SEEK_CLOSEST);}catch(Exception ignored){}}
    private float speed=1f;private boolean paramsUsed;
    /** Speed like the export: faster, but the voice keeps its tone (no chipmunk sound). */
    void setSpeed(float s){speed=s;if(isPlaying())start();}
    void start(){if(!prepared)return;
        try{if(speed!=1f||paramsUsed){paramsUsed=true;player.setPlaybackParams(new android.media.PlaybackParams().setSpeed(speed).setPitch(1f)
                .setAudioFallbackMode(android.media.PlaybackParams.AUDIO_FALLBACK_MODE_DEFAULT));}
            else player.start();}catch(Exception e){try{player.start();}catch(Exception ignored){}}}
    void pause(){if(isPlaying())player.pause();}
    public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){open();}
    public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){crop();}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture t){position=getCurrentPosition();releasePlayer();return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture t){}
}
