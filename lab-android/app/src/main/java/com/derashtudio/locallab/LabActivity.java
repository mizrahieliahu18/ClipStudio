package com.derashtudio.locallab;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.*;
import android.util.AtomicFile;
import android.widget.*;
import android.graphics.Typeface;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

public final class LabActivity extends Activity {
 static { System.loadLibrary("deralab"); }
 interface Progress { boolean tick(int tokens); }
 static native byte[] infer(String model,byte[] prompt,int threads,Progress progress);
 static native void release();
 private static final String[] MODELS={"Hy-MT3-1.8B","Hy-MT3-7B"};
 private static final String[] SHA={"bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942","e08a5098918c6615e1a84fbe714637237bfdc832e17761bdde4bb65878eb17c9"};
 private static final long[] SPACE={2_000_000_000L,6_000_000_000L};
 private static final String VERSION="alignment-v3-whole";
 // Original synthetic passage only. No private books, no external services.
 private static final String[] SRC={
 "אדם אחד קבע לעצמו זמן ללמוד בכל ערב. בתחילה חשב שעליו למצוא שעה פנויה בלבד, אולם לאחר כמה ימים הבין שעליו לשמור גם על ההחלטה שקיבל.",
 "פעם באו אליו אורחים בשעה שקבע ללימוד. למחרת שאל את רבו אם עליו לוותר על כל מה שקיבל על עצמו בגלל אותו שינוי.",
 "השיב לו הרב: \"אין הכוונה שעליך להתעלם מן האורחים. עליך לברר אם אפשר לקיים את ההחלטה בשעה אחרת\". התלמיד ביקש ממנו להסביר את הדברים.",
 "כאן יש להבחין בין שינוי הזמן ובין ביטול ההחלטה. אין ללמוד מכאן שכל התחייבות שאדם קיבל על עצמו מותר לו לשנות לפי רצונו.",
 "לאחר ששמע התלמיד את תשובת רבו נתיישבה דעתו. הוא הכיר טובה לרב על שהסביר לו את ההבדל, ולא טען שמעתה לא יהיו לו עוד קשיים.",
 "כעבור שבוע סיפר התלמיד שהקדיש 20 דקות ללימוד גם ביום שבו לא הגיע לבית רבו. בכך לא ביטל את החלטתו, אלא מצא דרך לקיים אותה."
 };
 private volatile boolean stop,busy;
 private TextView status,output;
 private Button run,pause,reset,copy,importWeights;
 private int pendingImport=-1;
 private Spinner modelSelector;
 private PowerManager power;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);power=getSystemService(PowerManager.class);
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(24,42,24,24);
  TextView heading=new TextView(this);heading.setText("Laboratorio de traducción local");heading.setTextSize(24);heading.setTypeface(null,Typeface.BOLD);col.addView(heading);
  TextView desc=new TextView(this);desc.setText("Prueba CPU · seis párrafos completos en una sola solicitud, con un único modelo. Selecciona un GGUF guardado en Descargas sin copiarlo. Descargas del sistema en segundo plano. Al salir se pausa la traducción.");col.addView(desc);
  modelSelector=new Spinner(this);modelSelector.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,MODELS));col.addView(modelSelector);
  run=new Button(this);run.setText("Iniciar / reanudar prueba");col.addView(run);
  importWeights=new Button(this);importWeights.setText("Seleccionar GGUF existente (sin copiar)");col.addView(importWeights);
  Button download=new Button(this);download.setText("Descargar una sola vez · segundo plano");download.setOnClickListener(v->{if(busy||EngineGate.busy())return;int m=modelSelector.getSelectedItemPosition();new AlertDialog.Builder(this).setMessage("¿Descargar "+MODELS[m]+" por Wi-Fi? Si ya tienes el GGUF en Descargas, cancela y selecciónalo; no crees otra copia.").setNegativeButton("Cancelar",null).setPositiveButton("Descargar",(d,w)->{try{ModelVault.download(this,m);status.setText(ModelVault.status(this,m));}catch(Exception e){status.setText(e.getMessage());}}).show();});col.addView(download);
  Button unlink=new Button(this);unlink.setText("Cambiar archivo seleccionado (sin borrarlo)");unlink.setOnClickListener(v->{if(!busy&&!EngineGate.busy()){ModelVault.forgetSelection(this,modelSelector.getSelectedItemPosition());status.setText("Selección desvinculada; archivo conservado");}});col.addView(unlink);
  pause=new Button(this);pause.setText("Pausar");pause.setEnabled(false);col.addView(pause);
  reset=new Button(this);reset.setText("Borrar avance de la prueba");col.addView(reset);
  Button books=new Button(this);books.setText("Prueba de libros completos (1.8B)");books.setOnClickListener(v->{if(!busy)startActivity(new Intent(this,BookPilotActivity.class));else Toast.makeText(this,"Pausa la prueba primero",Toast.LENGTH_SHORT).show();});col.addView(books);
  copy=new Button(this);copy.setText("Copiar informe y traducción");col.addView(copy);
  status=new TextView(this);status.setText("Selecciona el modelo.");col.addView(status);
  output=new TextView(this);output.setTextIsSelectable(true);output.setTextSize(16);col.addView(output);
  ScrollView scroll=new ScrollView(this);scroll.addView(col);setContentView(scroll);
  modelSelector.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> a,android.view.View v,int p,long id){if(!busy)showSaved(p);}public void onNothingSelected(android.widget.AdapterView<?> a){}});
  run.setOnClickListener(v->{int m=modelSelector.getSelectedItemPosition();if(busy)return;new AlertDialog.Builder(this).setTitle(MODELS[m]).setMessage("No se descargan pesos durante la traducción. Se verifica el archivo seleccionado. El texto se procesa aquí, sin Gemini.").setNegativeButton("Cancelar",null).setPositiveButton("Iniciar",(d,w)->start(m)).show();});
  importWeights.setOnClickListener(v->{if(busy||EngineGate.busy())return;pendingImport=modelSelector.getSelectedItemPosition();startActivityForResult(ModelVault.picker(),71);});
  pause.setOnClickListener(v->{stop=true;status.setText("Pausando; se conserva el último bloque completo…");});
  reset.setOnClickListener(v->{if(!busy)new AlertDialog.Builder(this).setMessage("¿Borrar únicamente el avance de este modelo? Los pesos se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar",(d,w)->{checkpoint(modelSelector.getSelectedItemPosition()).delete();showSaved(modelSelector.getSelectedItemPosition());}).show();});
  copy.setOnClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Informe local",output.getText()));Toast.makeText(this,"Informe copiado",Toast.LENGTH_SHORT).show();});
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=71||result!=RESULT_OK||data==null||data.getData()==null||pendingImport<0||busy||EngineGate.busy())return;
  int m=pendingImport;pendingImport=-1;try{ModelVault.select(this,m,data);status.setText("Archivo vinculado sin copiar. Se verificará antes de traducir.");}catch(Exception e){status.setText("Selección rechazada: "+e.getMessage());}
 }
 @Override protected void onResume(){super.onResume();if(!busy&&modelSelector!=null)showSaved(modelSelector.getSelectedItemPosition());}
 @Override protected void onStop(){stop=true;super.onStop();}
 private AtomicFile checkpoint(int m){return new AtomicFile(new File(getFilesDir(),VERSION+"-"+MODELS[m]+".json"));}
 private JSONObject read(int m)throws Exception{
  AtomicFile f=checkpoint(m);try{JSONObject j=new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));
   if(!VERSION.equals(j.getString("version"))||!MODELS[m].equals(j.getString("model"))||!SHA[m].equals(j.getString("sha")))throw new IOException("Punto de control incompatible");
   if(j.getJSONArray("blocks").length()>SRC.length)throw new IOException("Punto de control inválido");return j;
  }catch(FileNotFoundException ex){return new JSONObject().put("version",VERSION).put("model",MODELS[m]).put("sha",SHA[m]).put("blocks",new JSONArray());}
 }
 private void save(int m,JSONObject j)throws Exception{AtomicFile f=checkpoint(m);FileOutputStream s=f.startWrite();try{s.write(j.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(s);}catch(Exception e){f.failWrite(s);throw e;}}
 private void showSaved(int m){try{JSONObject j=read(m);status.setText(j.getJSONArray("blocks").length()+"/"+SRC.length+" bloques guardados · "+MODELS[m]+"\n"+ModelVault.status(this,m));output.setText(report(j));}catch(Exception e){status.setText("Error leyendo avance: "+e.getMessage());}}
 private String report(JSONObject j)throws Exception{
  JSONArray a=j.getJSONArray("blocks");StringBuilder t=new StringBuilder(j.getString("model")+" · CPU · "+VERSION+"\n"+a.length()+"/"+SRC.length+" bloques\n");
  if(j.has("seconds"))t.append(String.format(Locale.US,"Tiempo medido del grupo (sin descarga): %.1f s\n",j.getDouble("seconds"))).append("PSS al terminar: ").append(j.optInt("pssMiB")).append(" MiB; térmico ").append(j.optInt("thermal")).append("; batería ").append(j.optInt("battery")).append("%\n");
  for(int i=0;i<a.length();i++){JSONObject b=a.getJSONObject(i);t.append("\n").append(i+1).append(". ").append(b.getString("es")).append("\n[").append(b.optString("warning")).append("]\n");}
  JSONObject rejected=j.optJSONObject("rejected");if(rejected!=null)t.append("\nGRUPO NO ACEPTADO ").append(": ").append(rejected.optString("reason")).append("\n").append(rejected.optString("es")).append("\n");
  return t.toString();
 }
 static String phase(int n){if(n==-1)return "Cargando modelo…";if(n==-2)return "Preparando memoria y contexto…";if(n<=-1000)return "Leyendo contexto · "+(-n-1000)+" tokens de entrada procesados";if(n==0)return "Generando primera palabra…";return "Generando · "+n+" tokens";}
 private void say(String text){runOnUiThread(()->status.setText(text));}
 private boolean allowed(){if(stop)return false;if(power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE){stop=true;return false;}int battery=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);if(battery>=0&&battery<15){stop=true;return false;}return true;}
 private void check()throws IOException{if(!allowed())throw new InterruptedIOException("Pausado por usuario, temperatura o batería baja");}
 private String sha(File f)throws Exception{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){check();md.update(b,0,n);}}StringBuilder s=new StringBuilder();for(byte x:md.digest())s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 private String prompt(){
  return "Translate the Hebrew into natural editorial Spanish. Preserve every idea, actor, negation, number, dialogue and paragraph. Use Rab for the rabbinic teacher. Output only the translation.\n\n"+String.join("\n\n",SRC);
 }
 private void start(int m){
  if(busy||!EngineGate.acquire())return;busy=true;stop=false;modelSelector.setEnabled(false);run.setEnabled(false);reset.setEnabled(false);importWeights.setEnabled(false);pause.setEnabled(true);
  new Thread(()->{String end="Prueba terminada; falta revisión editorial";try(ModelVault.Lease weights=ModelVault.open(this,m)){
   JSONObject j=read(m);JSONArray blocks=j.getJSONArray("blocks");if(blocks.length()==SRC.length){end="Prueba ya completada";return;}
   say("Verificando SHA-256…");if(!SHA[m].equals(sha(new File(weights.path))))throw new IOException("SHA-256 incorrecto. Selecciona el GGUF correcto; no se borra el archivo.");int threads=Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()));
   check();long begin=SystemClock.elapsedRealtime();say("Traduciendo los seis párrafos juntos…");
   final long[] last={0};byte[] raw=infer(weights.path,prompt().getBytes(StandardCharsets.UTF_8),threads,n->{long now=SystemClock.elapsedRealtime();if(now-last[0]>1500){last[0]=now;say(phase(n));}return allowed();});
   check();String es=new String(raw,StandardCharsets.UTF_8).trim();
   double seconds=(SystemClock.elapsedRealtime()-begin)/1000.0;
   String[] translated=es.split("\\n\\s*\\n");String issue="";
   if(translated.length!=SRC.length)issue="Se esperaban "+SRC.length+" párrafos; llegaron "+translated.length;
   List<String> prev=new ArrayList<>();JSONArray accepted=new JSONArray();
   if(issue.isEmpty())for(int i=0;i<translated.length;i++){
    String paragraph=translated[i].trim();issue=LabAlignment.issue(i,paragraph,prev);
    if(!issue.isEmpty()){issue="Párrafo "+(i+1)+": "+issue;break;}
    prev.add(paragraph);accepted.put(new JSONObject().put("es",paragraph).put("warning",LabAlignment.warning(paragraph)));
   }
   j.put("seconds",seconds).put("pssMiB",Debug.getPss()/1024).put("thermal",power.getCurrentThermalStatus()).put("battery",getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY));
   if(!issue.isEmpty()){j.put("rejected",new JSONObject().put("index",0).put("reason",issue).put("es",es));save(m,j);throw new IOException(issue+"; grupo no aceptado");}
   j.remove("rejected");j.put("blocks",accepted);save(m,j);String rendered=report(j);runOnUiThread(()->output.setText(rendered));
  }catch(Throwable e){end=stop?"Pausado; avance guardado":"Prueba detenida: "+String.valueOf(e.getMessage());}finally{try{release();}finally{EngineGate.release();}String msg=end;runOnUiThread(()->{busy=false;modelSelector.setEnabled(true);run.setEnabled(true);reset.setEnabled(true);importWeights.setEnabled(true);pause.setEnabled(false);showSaved(m);status.setText(msg+" · "+MODELS[m]);});}},"local-lab").start();
 }
}
