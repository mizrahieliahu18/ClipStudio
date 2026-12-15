package com.derashtudio.locallab;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.AtomicFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class StablePilotRuntimeChecks {
 private static final String SHA="bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942";
 private static final String[] SRC={
 "אדם אחד קבע לעצמו זמן ללמוד בכל ערב. בתחילה חשב שעליו למצוא שעה פנויה בלבד, אולם לאחר כמה ימים הבין שעליו לשמור גם על ההחלטה שקיבל.",
 "פעם באו אליו אורחים בשעה שקבע ללימוד. למחרת שאל את רבו אם עליו לוותר על כל מה שקיבל על עצמו בגלל אותו שינוי.",
 "השיב לו הרב: \"אין הכוונה שעליך להתעלם מן האורחים. עליך לברר אם אפשר לקיים את ההחלטה בשעה אחרת\". התלמיד ביקש ממנו להסביר את הדברים."
 };
 private static Context c(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
 private static AtomicFile checkpoint(){return new AtomicFile(new File(c().getFilesDir(),"book-pilot-v1.json"));}
 private static JSONObject read()throws Exception{return new JSONObject(new String(checkpoint().readFully(),StandardCharsets.UTF_8));}
 private static void seed()throws Exception{
  JSONObject p=new JSONObject().put("policy",BookPilotCore.POLICY).put("sha",SHA).put("source",new JSONArray(Arrays.asList(SRC))).put("translated",new JSONArray()).put("done",0).put("seconds",0);
  AtomicFile f=checkpoint();FileOutputStream out=f.startWrite();try{out.write(p.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);}catch(Exception e){f.failWrite(out);throw e;}
 }
 private static void shell(String s)throws Exception{
  try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(s))){byte[] b=new byte[4096];while(in.read(b)!=-1){}}
 }
 private static Uri sharedWeights()throws Exception{
  Context c=c();String existing=ModelVault.prefs(c).getString("uri.0",null);
  if(existing!=null)return Uri.parse(existing);
  File staged=new File(c.getFilesDir(),"ci-model-fixture.gguf");assertTrue("CI model staged",staged.isFile());
  ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,"dera-ci-1.8b.gguf");v.put(MediaStore.MediaColumns.MIME_TYPE,"application/octet-stream");v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/DeraTest");v.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri uri=c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);assertNotNull(uri);
  try{
   try(InputStream in=new BufferedInputStream(new FileInputStream(staged));OutputStream out=c.getContentResolver().openOutputStream(uri,"w")){
    assertNotNull(out);byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
   }
   ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);assertEquals(1,c.getContentResolver().update(uri,done,null,null));
   assertTrue(ModelVault.prefs(c).edit().putString("uri.0",uri.toString()).commit());assertTrue(staged.delete());return uri;
  }catch(Exception e){c.getContentResolver().delete(uri,null,null);throw e;}
 }
 private static void waitInactive(long ms){
  long end=SystemClock.elapsedRealtime()+ms;while(BookService.active()&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(500);
  assertFalse("Service did not stop: "+BookService.message(),BookService.active());
 }
 private static Activity visible(){
  Activity a=InstrumentationRegistry.getInstrumentation().startActivitySync(new Intent(c(),LabActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));InstrumentationRegistry.getInstrumentation().waitForIdleSync();return a;
 }
 private static void start(Activity a){
  InstrumentationRegistry.getInstrumentation().runOnMainSync(()->assertTrue("Service launch",BookService.launch(a)));
 }
 @Test public void sharedModelBackgroundPauseAndResume()throws Exception{
  Uri u=sharedWeights();assertNotNull(u);
  try(ModelVault.Lease lease=ModelVault.open(c(),0)){
   assertTrue(lease.fd()>=0);assertNotNull(lease.descriptor);
   try(InputStream in=lease.stream()){assertEquals('G',in.read());assertEquals('G',in.read());assertEquals('U',in.read());assertEquals('F',in.read());}
  }
  assertFalse("No private GGUF copy",new File(c().getFilesDir(),ModelVault.filename(0)).exists());
  seed();Activity a=visible();
  try{
   start(a);BookService.pause();waitInactive(120000);assertEquals(0,read().getInt("done"));assertEquals(0,read().getJSONArray("translated").length());
   start(a);shell("input keyevent KEYCODE_HOME");shell("input keyevent KEYCODE_SLEEP");
   waitInactive(15*60*1000L);
   JSONObject p=read();assertFalse("Unexpected rejection: "+p.optString("failure"),p.has("failure"));assertEquals(1,p.getInt("done"));assertEquals(SRC.length,p.getJSONArray("translated").length());
   assertFalse("No private GGUF copy after inference",new File(c().getFilesDir(),ModelVault.filename(0)).exists());
   assertEquals(u.toString(),ModelVault.prefs(c()).getString("uri.0",null));
   c().getSharedPreferences("runtime-upgrade",Context.MODE_PRIVATE).edit().putString("sentinel","persist").commit();
  }finally{BookService.pause();shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard");InstrumentationRegistry.getInstrumentation().runOnMainSync(a::finish);}
 }
 @Test public void normalizedBookPreservesMarkedSource()throws Exception{
  assertEquals("persist",c().getSharedPreferences("runtime-upgrade",Context.MODE_PRIVATE).getString("sentinel",""));
  JSONObject old=read();
  String src="הַתַּלְמִיד רָאָה בְּעֶזְרַת הַמַּרְאָה אֶת הַסֵּפֶר שֶׁהָיָה מֵאֲחוֹרָיו. הוּא לֹא רָאָה אֶת הַסֵּפֶר בְּמִישְׁרִין.";
  assertNotEquals(src,BookInput.prepare(src,BookInput.NORMAL));
  assertEquals("Presencia Divina.",BookLexicalReview.inspect("שכינה","Shejiná.").text);
  assertEquals("preShejiná",BookLexicalReview.inspect("שכינה","preShejiná").text);
  assertEquals("El Rab dijo",BookLexicalReview.inspect("הרב אמר","El rabino dijo").text);
  JSONObject p=new JSONObject().put("policy",BookPilotCore.POLICY).put("sha",BookEngine.SMALL).put("inputMode",BookInput.NORMAL).put("source",new JSONArray(Collections.singletonList(src))).put("translated",new JSONArray()).put("done",0).put("seconds",0);
  write(p);Activity a=visible();
  try{
   start(a);shell("input keyevent KEYCODE_HOME");shell("input keyevent KEYCODE_SLEEP");waitInactive(15*60*1000L);
   JSONObject result=read();assertEquals(src,result.getJSONArray("source").getString(0));assertFalse("Unexpected rejection "+result.optString("failure"),result.has("failure"));assertEquals("Service result: "+BookService.message(),1,result.getInt("done"));
   String out=result.getJSONArray("translated").getString(0);assertTrue(out.toLowerCase(Locale.ROOT).contains("espejo"));assertTrue(out.toLowerCase(Locale.ROOT).contains("libro"));
   assertEquals(BookEngine.SMALL,result.getString("sha"));
   assertEquals(1,BookEngine.validate(BookEngine.LARGE,BookInput.NORMAL));
  }finally{BookService.pause();shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard");InstrumentationRegistry.getInstrumentation().runOnMainSync(a::finish);write(old);}
 }
 private static void write(JSONObject p)throws Exception{
  AtomicFile f=checkpoint();FileOutputStream out=f.startWrite();try{out.write(p.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);}catch(Exception e){f.failWrite(out);throw e;}
 }
 @Test public void afterUpdateRetainsExternalModelAndProject()throws Exception{
  assertEquals("persist",c().getSharedPreferences("runtime-upgrade",Context.MODE_PRIVATE).getString("sentinel",""));
  assertEquals(1,read().getInt("done"));assertEquals(SRC.length,read().getJSONArray("translated").length());
  try(ModelVault.Lease lease=ModelVault.open(c(),0)){assertTrue(lease.fd()>=0);try(InputStream in=lease.stream()){assertEquals('G',in.read());}}
  assertFalse(new File(c().getFilesDir(),ModelVault.filename(0)).exists());
  ByteArrayOutputStream out=new ByteArrayOutputStream();JSONArray a=read().getJSONArray("translated");List<String> es=new ArrayList<>();for(int i=0;i<a.length();i++)es.add(a.getString(i));BookPilotCore.exportDocx(out,es,true);assertTrue(out.size()>100);
 }
}
