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
 private static native byte[] infer(String model,byte[] prompt,int threads,Progress progress);
 private static native void release();
 private static final String[] MODELS={"Hy-MT3-1.8B","Hy-MT3-7B"};
 private static final String[] SHA={"bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942","e08a5098918c6615e1a84fbe714637237bfdc832e17761bdde4bb65878eb17c9"};
 private static final long[] SPACE={2_000_000_000L,6_000_000_000L};
 private static final String VERSION="continuity-v1";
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
 private Button run,pause,reset,copy;
 private Spinner modelSelector;
 private PowerManager power;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);power=getSystemService(PowerManager.class);
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(24,42,24,24);
  TextView heading=new TextView(this);heading.setText("Laboratorio de traducción local");heading.setTextSize(24);heading.setTypeface(null,Typeface.BOLD);col.addView(heading);
  TextView desc=new TextView(this);desc.setText("Prueba CPU · 6 párrafos ficticios · un solo modelo por prueba. Descarga inicial por Wi-Fi. Al salir se pausa; los bloques completos se conservan.");col.addView(desc);
  modelSelector=new Spinner(this);modelSelector.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,MODELS));col.addView(modelSelector);
  run=new Button(this);run.setText("Descargar / iniciar / reanudar");col.addView(run);
  pause=new Button(this);pause.setText("Pausar");pause.setEnabled(false);col.addView(pause);
  reset=new Button(this);reset.setText("Borrar avance de la prueba");col.addView(reset);
  copy=new Button(this);copy.setText("Copiar informe y traducción");col.addView(copy);
  status=new TextView(this);status.setText("Selecciona el modelo.");col.addView(status);
  output=new TextView(this);output.setTextIsSelectable(true);output.setTextSize(16);col.addView(output);
  ScrollView scroll=new ScrollView(this);scroll.addView(col);setContentView(scroll);
  modelSelector.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> a,android.view.View v,int p,long id){if(!busy)showSaved(p);}public void onNothingSelected(android.widget.AdapterView<?> a){}});
  run.setOnClickListener(v->{int m=modelSelector.getSelectedItemPosition();if(busy)return;new AlertDialog.Builder(this).setTitle(MODELS[m]).setMessage("Solo se descargan los pesos por Wi-Fi si no están verificados. Modelo pequeño: ~1.35 GB; grande: ~5.15 GB. El texto se procesa aquí, sin Gemini. Mantén abierta esta prueba inicial.").setNegativeButton("Cancelar",null).setPositiveButton("Iniciar",(d,w)->start(m)).show();});
  pause.setOnClickListener(v->{stop=true;status.setText("Pausando; se conserva el último bloque completo…");});
  reset.setOnClickListener(v->{if(!busy)new AlertDialog.Builder(this).setMessage("¿Borrar únicamente el avance de este modelo? Los pesos se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar",(d,w)->{checkpoint(modelSelector.getSelectedItemPosition()).delete();showSaved(modelSelector.getSelectedItemPosition());}).show();});
  copy.setOnClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Informe local",output.getText()));Toast.makeText(this,"Informe copiado",Toast.LENGTH_SHORT).show();});
 }
 @Override protected void onStop(){stop=true;super.onStop();}
 private AtomicFile checkpoint(int m){return new AtomicFile(new File(getFilesDir(),VERSION+"-"+MODELS[m]+".json"));}
 private JSONObject read(int m)throws Exception{
  AtomicFile f=checkpoint(m);try{JSONObject j=new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));
   if(!VERSION.equals(j.getString("version"))||!MODELS[m].equals(j.getString("model"))||!SHA[m].equals(j.getString("sha")))throw new IOException("Punto de control incompatible");
   if(j.getJSONArray("blocks").length()>SRC.length)throw new IOException("Punto de control inválido");return j;
  }catch(FileNotFoundException ex){return new JSONObject().put("version",VERSION).put("model",MODELS[m]).put("sha",SHA[m]).put("blocks",new JSONArray());}
 }
 private void save(int m,JSONObject j)throws Exception{AtomicFile f=checkpoint(m);FileOutputStream s=f.startWrite();try{s.write(j.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(s);}catch(Exception e){f.failWrite(s);throw e;}}
 private void showSaved(int m){try{JSONObject j=read(m);status.setText(j.getJSONArray("blocks").length()+"/"+SRC.length+" bloques guardados · "+MODELS[m]);output.setText(report(j));}catch(Exception e){status.setText("Error leyendo avance: "+e.getMessage());}}
 private String report(JSONObject j)throws Exception{
  JSONArray a=j.getJSONArray("blocks");StringBuilder t=new StringBuilder(j.getString("model")+" · CPU · "+VERSION+"\n"+a.length()+"/"+SRC.length+" bloques\n");
  double total=0;for(int i=0;i<a.length();i++)total+=a.getJSONObject(i).getDouble("seconds");
  t.append(String.format(Locale.US,"Tiempo medido (sin descarga): %.1f s\n",total));
  for(int i=0;i<a.length();i++){JSONObject b=a.getJSONObject(i);t.append("\n").append(i+1).append(". ").append(b.getString("es")).append("\n[").append(b.getDouble("seconds")).append(" s; ").append(b.optInt("pssMiB")).append(" MiB PSS; térmico ").append(b.optInt("thermal")).append("; batería ").append(b.optInt("battery")).append("%; ").append(b.optString("warning")).append("]\n");}
  return t.toString();
 }
 private void say(String text){runOnUiThread(()->status.setText(text));}
 private boolean allowed(){if(stop)return false;if(power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE){stop=true;return false;}int battery=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);if(battery>=0&&battery<15){stop=true;return false;}return true;}
 private void check()throws IOException{if(!allowed())throw new InterruptedIOException("Pausado por usuario, temperatura o batería baja");}
 private String sha(File f)throws Exception{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){check();md.update(b,0,n);}}StringBuilder s=new StringBuilder();for(byte x:md.digest())s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 private boolean wifi(){ConnectivityManager cm=getSystemService(ConnectivityManager.class);NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());return n!=null&&n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);}
 private File weights(int m)throws Exception{
  String name=MODELS[m]+"-Q4_K_M.gguf";File f=new File(getFilesDir(),name),part=new File(getFilesDir(),name+".part");
  if(f.isFile()){say("Verificando SHA-256…");if(SHA[m].equals(sha(f)))return f;throw new IOException("Modelo dañado; borra los datos del laboratorio para volver a descargar");}
  if(!wifi())throw new IOException("Conecta Wi-Fi para descargar el modelo");
  if(getFilesDir().getUsableSpace()<Math.max(200_000_000L,SPACE[m]-part.length()))throw new IOException("Espacio insuficiente");
  long offset=part.length();HttpURLConnection h=(HttpURLConnection)new URL("https://huggingface.co/tencent/"+MODELS[m]+"-GGUF/resolve/main/"+name).openConnection();
  h.setConnectTimeout(20000);h.setReadTimeout(30000);if(offset>0)h.setRequestProperty("Range","bytes="+offset+"-");
  try{
   int code=h.getResponseCode();
   boolean append=code==206&&String.valueOf(h.getHeaderField("Content-Range")).startsWith("bytes "+offset+"-");
   if(code!=200&&!append)throw new IOException("Descarga HTTP "+code);
   long done=append?offset:0,last=0;
   try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(part,append)){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){check();if(!wifi())throw new IOException("Wi-Fi desconectado; descarga conservada");out.write(b,0,n);done+=n;if(done-last>16_000_000){last=done;say("Descargando "+done/1_000_000+" MB…");}}out.getFD().sync();}
  }finally{h.disconnect();}
  say("Verificando SHA-256…");if(!SHA[m].equals(sha(part))){part.delete();throw new IOException("SHA-256 incorrecto: no se ejecuta");}if(!part.renameTo(f))throw new IOException("No se pudo guardar el modelo");return f;
 }
 private String prompt(int i,JSONArray blocks)throws Exception{
  StringBuilder p=new StringBuilder("Translate only the TARGET Hebrew paragraph into natural editorial Spanish. Preserve all meaning, speakers, negation, numbers, quotes and the logical links. Do not translate context or instructions. Use Rab, Torá, alumno consistently. Output only the target paragraph. No headings. Never add ideas.");
  if(i>0)p.append("\nPrevious Hebrew context:\n").append(SRC[i-1]).append("\nPrevious Spanish translation, maintain voice:\n").append(blocks.getJSONObject(i-1).getString("es"));
  if(i+1<SRC.length)p.append("\nFollowing Hebrew context, not to translate:\n").append(SRC[i+1]);
  p.append("\nTARGET:\n").append(SRC[i]);return p.toString();
 }
 private String warn(String text){ArrayList<String> w=new ArrayList<>();if(text.matches("(?s).*[\u0590-\u05ff].*"))w.add("hebreo residual");if(text.contains("\n\n"))w.add("párrafos adicionales");if(text.matches("(?is).*(TARGET:|Previous Hebrew|Following Hebrew|Output only).*"))w.add("eco de instrucciones");return w.isEmpty()?"sin alertas superficiales; requiere revisión":String.join(", ",w);}
 private void start(int m){
  if(busy)return;busy=true;stop=false;modelSelector.setEnabled(false);run.setEnabled(false);reset.setEnabled(false);pause.setEnabled(true);
  new Thread(()->{String end="Prueba terminada; falta revisión editorial";try{
   JSONObject j=read(m);JSONArray blocks=j.getJSONArray("blocks");if(blocks.length()==SRC.length){end="Prueba ya completada";return;}
   File f=weights(m);int threads=Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()));
   for(int i=blocks.length();i<SRC.length;i++){
    check();final int index=i;long begin=SystemClock.elapsedRealtime();String input=prompt(i,blocks);say("Abriendo modelo / bloque "+(i+1)+"/"+SRC.length);
    final long[] last={0};byte[] raw=infer(f.getAbsolutePath(),input.getBytes(StandardCharsets.UTF_8),threads,n->{long now=SystemClock.elapsedRealtime();if(now-last[0]>1500){last[0]=now;say("Bloque "+(index+1)+"/"+SRC.length+" · "+n+" tokens");}return allowed();});
    check();String es=new String(raw,StandardCharsets.UTF_8).trim();if(es.isEmpty())throw new IOException("Respuesta vacía");
    JSONObject result=new JSONObject().put("es",es).put("seconds",(SystemClock.elapsedRealtime()-begin)/1000.0).put("pssMiB",Debug.getPss()/1024).put("thermal",power.getCurrentThermalStatus()).put("battery",getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).put("warning",warn(es));
    blocks.put(result);save(m,j);String rendered=report(j);runOnUiThread(()->output.setText(rendered));
   }
  }catch(Throwable e){end=stop?"Pausado; avance guardado":"Prueba detenida: "+String.valueOf(e.getMessage());}finally{release();String msg=end;runOnUiThread(()->{busy=false;modelSelector.setEnabled(true);run.setEnabled(true);reset.setEnabled(true);pause.setEnabled(false);showSaved(m);status.setText(msg+" · "+MODELS[m]);});}},"local-lab").start();
 }
}
