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
    @Test public void modelCleanupCannotDeleteProjectFiles() throws Exception {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        java.io.File model=new java.io.File(a.getFilesDir(),"Qwen3-1.7B-Q4_K_M.gguf.part");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(model)){out.write(new byte[100]);}
        java.io.File protectedFile=new java.io.File(a.getFilesDir(),"project.json");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(protectedFile)){out.write(1);}
        assertEquals(100L,ModelStorage.remove(a,new java.io.File[]{model,protectedFile},new boolean[]{true,true}));
        assertFalse(model.exists());assertTrue(protectedFile.exists());
    }
    @Test public void editorialEvaluationRejectsInvalidScore() throws Exception {
        EditorialClipRanker.Evaluation e=EditorialClipRanker.parse("{\"score\":85,\"standalone\":true,\"title\":\"La enseñanza\",\"reason\":\"Idea completa\"}");
        assertEquals(85,e.score);assertTrue(e.standalone);assertEquals("La enseñanza",e.title);
        try { EditorialClipRanker.parse("{\"score\":101,\"standalone\":true,\"title\":\"X\",\"reason\":\"Y\"}");fail("score invalid"); }
        catch(IllegalArgumentException expected){}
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
    @Test public void brandIconAlignsToActualTextBaseline() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TextView mark = StudioUi.wordmark(a, 34);
        android.text.Spanned text = (android.text.Spanned) mark.getText();
        StudioUi.WordmarkDSpan[] spans = text.getSpans(0, 1, StudioUi.WordmarkDSpan.class);
        assertEquals(1, spans.length);
        assertEquals(0, text.getSpanStart(spans[0]));
        assertEquals(1, text.getSpanEnd(spans[0]));
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setTextSize(34f);
        int h = spans[0].getDrawable().getBounds().bottom;
        assertTrue(h > 0);
        assertEquals(100 - h - 1, spans[0].drawableTop(100, paint));
        assertEquals(150 - h - 1, spans[0].drawableTop(150, paint));
        paint.setTextSize(68f);
        assertEquals(100 - h - 3, spans[0].drawableTop(100, paint));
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
