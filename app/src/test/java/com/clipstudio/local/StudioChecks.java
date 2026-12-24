package com.clipstudio.local;
import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StudioChecks {
    @Test public void actualSamplesProduceExpectedWaveformPeaks() {
        float[] peaks=WaveformTrim.peaks(new float[]{0f,-.3f,.1f,.8f},2);
        assertEquals(.3f,peaks[0],.0001f);assertEquals(.8f,peaks[1],.0001f);
    }
    @Test public void trimRetimesSubtitlesAndKeepsValidBounds() {
        java.util.List<Captions.Cue> original=java.util.Arrays.asList(new Captions.Cue(0,2,"Uno dos",new double[]{0,1}),new Captions.Cue(2,4,"Tres cuatro",new double[]{2,3}));
        java.util.List<Captions.Cue> trimmed=Captions.slice(original,1,3.5);
        assertEquals(2,trimmed.size());assertEquals("dos",trimmed.get(0).text);
        assertEquals(0,trimmed.get(0).start,.001);assertEquals(2.5,trimmed.get(1).end,.001);
        assertEquals(2,Captions.parse(Captions.serialize(trimmed),2.5).size());
    }
    @Test public void batchOutputNamesAreStableAndDistinct() {
        assertEquals("Derashtudio_123_clip_01.mp4",BatchPublisher.videoName("123",0));
        assertNotEquals(BatchPublisher.videoName("123",0),BatchPublisher.videoName("123",1));
        assertNotEquals(BatchPublisher.wordName("123","full"),BatchPublisher.wordName("123","brief"));
    }
    @Test public void jobCheckpointSurvivesReadAndResumesWithoutOverwrite() throws Exception {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        org.json.JSONObject input=new org.json.JSONObject();
        input.put("kind","batch");input.put("count",4);input.put("limit",60);
        ProcessingJob j=ProcessingJob.create(a,input);
        j.data.put("wordDone",true);
        j.data.put("clips",new org.json.JSONArray(java.util.Arrays.asList("clip_123")));
        j.update("paused","Pausado");
        ProcessingJob recovered=ProcessingJob.read(a);
        assertEquals(j.id,recovered.id);assertTrue(recovered.pending());
        assertTrue(recovered.data.optBoolean("wordDone"));assertEquals("clip_123",recovered.clips().get(0));
        try{ProcessingJob.create(a,new org.json.JSONObject());fail("Overwrote pending job");}catch(IllegalStateException expected){}
        ProcessingJob.discard(a);
        assertFalse(ProcessingJob.read(a).pending());
    }
    /** The phone's old AIs are erased; Whisper Turbo (subtitles) and his projects are not touched. */
    @Test public void onlyTheOldPhoneAisAreErased() throws Exception {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();java.io.File root=a.getFilesDir(),semantic=new java.io.File(root,"semantic");semantic.mkdirs();
        java.io.File[] gone={new java.io.File(root,"gemma-4-E2B-it.litertlm"),new java.io.File(root,"Qwen3.5-4B-Q4_K_M.gguf.part"),new java.io.File(root,"ggml-small-q5_1.bin"),new java.io.File(semantic,"model.onnx")};
        java.io.File[] stay={new java.io.File(root,WhisperEngine.Model.TURBO.fileName),new java.io.File(root,WhisperEngine.Model.HEBREW.fileName),new java.io.File(root,"project.json")};
        for(java.io.File[] all:new java.io.File[][]{gone,stay})for(java.io.File f:all)try(java.io.FileOutputStream out=new java.io.FileOutputStream(f)){out.write(new byte[100]);}
        assertEquals(400L,ModelStorage.clean(a));
        for(java.io.File f:gone)assertFalse(f.getName(),f.exists());for(java.io.File f:stay)assertTrue(f.getName(),f.exists());
        assertEquals("la segunda vez no hay nada",0L,ModelStorage.clean(a));
    }
    @Test public void brandWordmarkUsesApprovedLettersAndColors() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TextView mark = StudioUi.wordmark(a, 34);
        assertEquals("Derashtudio", mark.getText().toString());
        assertEquals(StudioUi.BRAND_LIGHT, mark.getCurrentTextColor());
        android.text.Spanned text = (android.text.Spanned) mark.getText();
        android.text.style.ForegroundColorSpan[] spans = text.getSpans(0, text.length(),
                android.text.style.ForegroundColorSpan.class);
        assertEquals(2, spans.length);
        for (android.text.style.ForegroundColorSpan span : spans)
            assertEquals(StudioUi.BRAND_MINT, span.getForegroundColor());
        java.util.Set<String> highlighted = new java.util.HashSet<>();
        for (android.text.style.ForegroundColorSpan span : spans)
            highlighted.add(text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString());
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("s", "tudio")), highlighted);
    }
    @Test public void workspaceKeepsChildrenAcrossWidths() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        StudioUi.Workspace workspace = new StudioUi.Workspace(a);
        TextView original = new TextView(a);
        original.setText("Texto que no se debe perder");
        workspace.first.addView(original);
        a.setContentView(workspace);
        layout(workspace, StudioUi.dp(a,400));
        assertEquals(LinearLayout.VERTICAL, workspace.getOrientation());
        layout(workspace, StudioUi.dp(a,900));
        assertEquals(LinearLayout.HORIZONTAL, workspace.getOrientation());
        layout(workspace, StudioUi.dp(a,400));
        assertEquals(LinearLayout.VERTICAL, workspace.getOrientation());
        assertSame(original, workspace.first.getChildAt(0));
    }
    private void layout(View v, int width) {
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.AT_MOST));
        v.layout(0,0,width,v.getMeasuredHeight());
    }
    @Test public void progressUsesMeasuredNumbersOnly() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        StudioUi.ProgressPanel p = new StudioUi.ProgressPanel(a);
        p.busy(true);
        p.show("Preparando audio");
        assertTrue(p.bar.isIndeterminate());
        p.show("Whisper (37%)");
        assertFalse(p.bar.isIndeterminate());
        assertEquals(37,p.bar.getProgress());
        p.show("Verificando archivo");
        assertTrue(p.bar.isIndeterminate());
        p.busy(false);
        assertEquals(View.GONE,p.bar.getVisibility());
    }
    @Test public void clipDraftSurvivesReopen() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Bundle state = new Bundle();
        state.putString("source","content://example/video/1");
        state.putString("caption","0 | 3 | Torá");
        state.putString("start","0");
        state.putString("end","3");
        state.putInt("font",2);
        state.putBoolean("interrupted",true);
        new DraftStore(a).save("test_recovery",state);
        Bundle restored = new DraftStore(a).load("test_recovery");
        assertEquals(state.getString("caption"),restored.getString("caption"));
        assertEquals(state.getString("source"),restored.getString("source"));
        assertEquals(2,restored.getInt("font"));
        assertTrue(restored.getBoolean("interrupted"));
    }
    @Test public void editorialCheckpointPreservesSourceAndEditedText() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        String source = "https://youtu.be/abcdefghijk";
        EditorialProject p = new EditorialProject(a,source,true,"whisper",WhisperEngine.Model.BASE,"");
        p.state.put("title","Conferencia");
        p.state.put("full","Original generado");
        p.state.put("fullEdited","Texto revisado");
        p.save();
        EditorialProject reopened = new EditorialProject(a,source,true,"whisper",WhisperEngine.Model.BASE,"");
        assertEquals("Original generado",reopened.text("full"));
        assertEquals("Texto revisado",reopened.text("fullEdited"));
        assertEquals(source,reopened.key);
        assertTrue(EditorialProject.library(a).stream().anyMatch(x -> x.key.equals(source)));
    }
}
