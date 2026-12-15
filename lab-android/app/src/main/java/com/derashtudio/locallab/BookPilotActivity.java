package com.derashtudio.locallab;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.util.AtomicFile;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** Independent local, foreground book pilot. One active project; atomic group checkpoints. */
public final class BookPilotActivity extends Activity {
 private static final String MODEL="Hy-MT3-1.8B-Q4_K_M.gguf";
 private static final String SHA="bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942";
 private static final AtomicBoolean ENGINE=new AtomicBoolean();
 private volatile boolean stop,busy;
 private TextView status,preview;
 private Button pick,start,pause,export,review;
 private AtomicFile state;
 private JSONObject project;
 private List<String> source=Collections.emptyList();
 private List<BookPilotCore.Group> groups=Collections.emptyList();
 private final int PICK=41,EXPORT=42;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);state=new AtomicFile(new File(getFilesDir(),"book-pilot-v1.json"));
  LinearLayout col=new LinearLayout(this);col.setOrientation(1);col.setPadding(24,42,24,24);
  TextView title=new TextView(this);title.setTextSize(24);title.setText("Dera · Prueba de libros");col.addView(title);
  TextView note=new TextView(this);note.setText("Motor local 1.8B fijo · sin Gemini. DOCX de texto simple o TXT hebreo. Conserva los párrafos, no el formato original ni encabezados/pies de página. Borrador no aprobado. Al salir, se pausa.");col.addView(note);
  pick=button(col,"Importar libro (DOCX o TXT)",()->new AlertDialog.Builder(this).setMessage("Se sustituirá únicamente el proyecto de ensayo actual después de validar el nuevo archivo. Exporta el avance anterior si lo necesitas.").setNegativeButton("Cancelar",null).setPositiveButton("Elegir archivo",(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK)).show());
  start=button(col,"Traducir / continuar",()->translate());
  pause=button(col,"Pausar",()->{stop=true;status.setText("Pausando; se conserva el último grupo completo…");});
  export=button(col,"Exportar borrador Word",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document").putExtra(Intent.EXTRA_TITLE,"Dera-borrador.docx"),EXPORT));
  review=button(col,"Copiar diagnóstico / último grupo",()->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Dera diagnóstico",preview.getText()));Toast.makeText(this,"Copiado",Toast.LENGTH_SHORT).show();});
  status=new TextView(this);col.addView(status);preview=new TextView(this);preview.setTextIsSelectable(true);col.addView(preview);
  ScrollView sc=new ScrollView(this);sc.addView(col);setContentView(sc);load();refresh();
 }
 private Button button(LinearLayout c,String label,Runnable r){Button b=new Button(this);b.setText(label);b.setOnClickListener(v->r.run());c.addView(b);return b;}
 private void save(JSONObject p)throws Exception{
  FileOutputStream f=state.startWrite();try{f.write(p.toString().getBytes(StandardCharsets.UTF_8));state.finishWrite(f);}catch(Exception e){state.failWrite(f);throw e;}
 }
 private List<String> strings(JSONArray a)throws Exception{List<String> x=new ArrayList<>();for(int i=0;i<a.length();i++)x.add(a.getString(i));return x;}
 private void assign(JSONObject p)throws Exception{
  if(!BookPilotCore.POLICY.equals(p.getString("policy"))||!SHA.equals(p.getString("sha")))throw new IOException("Proyecto incompatible");
  List<String> src=strings(p.getJSONArray("source"));List<BookPilotCore.Group> g=BookPilotCore.groups(src);int done=p.getInt("done");
  if(done<0||done>g.size()||p.getJSONArray("translated").length()!=(done==0?0:g.get(done-1).last))throw new IOException("Punto de control inválido");
  project=p;source=src;groups=g;
 }
 private void load(){try{assign(new JSONObject(new String(state.readFully(),StandardCharsets.UTF_8)));}catch(FileNotFoundException e){}catch(Exception e){status.setText("No se pudo leer el avance: "+e.getMessage());}}
 private void refresh(){
  boolean has=project!=null;int done=has?project.optInt("done"):0;
  pick.setEnabled(!busy);start.setEnabled(!busy&&has&&done<groups.size());pause.setEnabled(busy);export.setEnabled(!busy&&has&&done>0);review.setEnabled(!busy);
  if(!has){status.setText("Importa una copia del libro. El original no se modifica.");return;}
  status.setText("Grupos: "+done+"/"+groups.size()+" · párrafos: "+project.optJSONArray("translated").length()+"/"+source.size()+" · "+String.format(Locale.US,"%.1f s de inferencia",project.optDouble("seconds",0)));
  try{
   JSONObject failure=project.optJSONObject("failure");
   if(failure!=null){preview.setText("GRUPO DETENIDO · "+failure.optString("reason")+"\n\nHEBREO:\n"+failure.optString("source")+"\n\nRESPUESTA SIN ACEPTAR:\n"+failure.optString("raw"));return;}
   if(done==0){preview.setText("Primer grupo:\n"+String.join("\n\n",source.subList(0,groups.get(0).last)));return;}
   BookPilotCore.Group g=groups.get(done-1);preview.setText("Último grupo guardado · pendiente de revisión humana\n\nHEBREO:\n"+String.join("\n\n",source.subList(g.first,g.last))+"\n\nESPAÑOL:\n"+String.join("\n\n",strings(project.getJSONArray("translated")).subList(g.first,g.last)));
  }catch(Exception e){preview.setText("Error de informe: "+e.getMessage());}
 }
 @Override protected void onActivityResult(int r,int result,Intent data){
  super.onActivityResult(r,result,data);if(result!=RESULT_OK||data==null||data.getData()==null||busy)return;Uri uri=data.getData();
  if(r==PICK){busy=true;refresh();status.setText("Leyendo y validando documento…");new Thread(()->{
   try(InputStream in=getContentResolver().openInputStream(uri)){
    List<String> src=BookPilotCore.read(in);BookPilotCore.groups(src);
    JSONObject p=new JSONObject().put("policy",BookPilotCore.POLICY).put("sha",SHA).put("source",new JSONArray(src)).put("translated",new JSONArray()).put("done",0).put("seconds",0);
    save(p);runOnUiThread(()->{try{assign(p);busy=false;refresh();}catch(Exception e){busy=false;refresh();status.setText(e.getMessage());}});
   }catch(Exception e){runOnUiThread(()->{busy=false;refresh();status.setText("Importación rechazada: "+e.getMessage());});}
  },"book-import").start();}
  if(r==EXPORT){busy=true;refresh();new Thread(()->{
   String msg="Borrador exportado";try{BookPilotCore.exportDocx(getContentResolver().openOutputStream(uri,"wt"),strings(project.getJSONArray("translated")),project.getInt("done")==groups.size());}catch(Exception e){msg="Exportación fallida: "+e.getMessage();}
   String m=msg;runOnUiThread(()->{busy=false;refresh();status.setText(m);});
  },"book-export").start();}
 }
 private boolean allowed(){if(stop)return false;PowerManager p=getSystemService(PowerManager.class);int b=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);if(p.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE||(b>=0&&b<15)){stop=true;return false;}return true;}
 private void check()throws IOException{if(!allowed())throw new InterruptedIOException("Pausado por usuario, batería o temperatura");}
 private String hash(File f)throws Exception{MessageDigest m=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] a=new byte[262144];int n;while((n=in.read(a))!=-1){check();m.update(a,0,n);}}StringBuilder s=new StringBuilder();for(byte v:m.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
 private void say(String s){runOnUiThread(()->status.setText(s));}
 private void translate(){
  if(busy||project==null||!ENGINE.compareAndSet(false,true))return;
  File model=new File(getFilesDir(),MODEL);if(!model.isFile()){ENGINE.set(false);status.setText("Falta el modelo 1.8B. Vuelve al laboratorio e impórtalo desde Descargas; no se descarga automáticamente aquí.");return;}
  busy=true;stop=false;refresh();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  new Thread(()->{String end="Libro procesado; borrador pendiente de revisión";
   try{
    say("Verificando modelo 1.8B…");if(!SHA.equals(hash(model)))throw new IOException("SHA-256 del modelo no coincide");
    JSONObject p=new JSONObject(project.toString());int n=p.getInt("done");int threads=Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()));
    for(int k=n;k<groups.size();k++){
     check();BookPilotCore.Group g=groups.get(k);List<String> src=source.subList(g.first,g.last);String hebrew=String.join("\n\n",src);
     final String prefix="Grupo "+(k+1)+"/"+groups.size();say(prefix+" · cargando / leyendo contexto…");long t=SystemClock.elapsedRealtime();
     String raw;
     try{
      byte[] b=LabActivity.infer(model.getAbsolutePath(),(BookPilotCore.RULES+"\n\n"+hebrew).getBytes(StandardCharsets.UTF_8),threads,tokens->{say(prefix+" · "+(tokens==0?"preparando contexto":tokens+" tokens"));return allowed();});
      check();raw=new String(b,StandardCharsets.UTF_8).trim();
     }catch(Exception e){if(stop)throw e;p.put("failure",new JSONObject().put("reason",String.valueOf(e.getMessage())).put("source",hebrew).put("raw",""));save(p);project=p;throw e;}
     double elapsed=(SystemClock.elapsedRealtime()-t)/1000.0;List<String> es=BookPilotCore.split(raw);String issue=BookPilotCore.issue(src,es);
     if(!issue.isEmpty()){p.put("failure",new JSONObject().put("reason",issue).put("source",hebrew).put("raw",raw));save(p);project=p;throw new IOException(issue);}
     JSONArray arr=p.getJSONArray("translated");for(String s:es)arr.put(s.trim());
     p.put("done",k+1).put("seconds",p.optDouble("seconds",0)+elapsed);p.remove("failure");save(p);project=new JSONObject(p.toString());
     final int done=k+1,pc=arr.length();say("Guardados "+done+"/"+groups.size()+" grupos · "+pc+"/"+source.size()+" párrafos");
    }
   }catch(Throwable e){end=stop?"Pausado; último grupo completo conservado":"Detenido: "+String.valueOf(e.getMessage());}
   finally{try{LabActivity.release();}finally{ENGINE.set(false);String msg=end;runOnUiThread(()->{busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);load();refresh();status.append("\n"+msg);});}}
  },"book-translate").start();
 }
 @Override protected void onStop(){stop=true;super.onStop();}
 @Override public void onBackPressed(){if(busy){stop=true;status.setText("Pausando antes de salir. Cuando termine, vuelve atrás.");return;}super.onBackPressed();}
}
