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
 private static final String SHA=BookEngine.SMALL;
 
 private volatile boolean busy;
 private TextView status,preview;
 private Button pick,start,pause,export,review,edit,exportComparison,normalized,restore;
 private AtomicFile state;
 private JSONObject project;
 private List<String> source=Collections.emptyList();
 private List<BookPilotCore.Group> groups=Collections.emptyList();
 private final int PICK=41,EXPORT=42,COMPARE=43;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);state=new AtomicFile(new File(getFilesDir(),"book-pilot-v1.json"));
  LinearLayout col=new LinearLayout(this);col.setOrientation(1);col.setPadding(24,42,24,24);
  TextView title=new TextView(this);title.setTextSize(24);title.setText("Dera · Prueba de libros");col.addView(title);
  TextView note=new TextView(this);note.setText("Motor local fijo por prueba · 1.8B o 7B · sin Gemini. DOCX de texto simple o TXT hebreo. Conserva los párrafos, no el formato original ni encabezados/pies de página. Borrador no aprobado. La traducción puede seguir con pantalla apagada y notificación.");col.addView(note);
  pick=button(col,"Importar libro (DOCX o TXT)",()->new AlertDialog.Builder(this).setMessage("Se sustituirá únicamente el proyecto de ensayo actual después de validar el nuevo archivo. Exporta el avance anterior si lo necesitas.").setNegativeButton("Cancelar",null).setPositiveButton("Elegir archivo",(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK)).show());
  start=button(col,"Traducir / continuar",()->translate());
  normalized=button(col,"Nueva comparación normalizada (1.8B / 7B)",()->restartNormalized());
  restore=button(col,"Restaurar comparación guardada",()->restorePrevious());
  pause=button(col,"Pausar",()->{BookService.pause();status.setText("Pausando; se conserva el último grupo completo…");});
  export=button(col,"Exportar borrador Word",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document").putExtra(Intent.EXTRA_TITLE,"Dera-borrador.docx"),EXPORT));
  edit=button(col,"Revisar / corregir último grupo",()->editGroup());
  exportComparison=button(col,"Exportar comparación hebreo-español",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"Dera-revision-bilingue.txt"),COMPARE));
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
  if(!BookPilotCore.POLICY.equals(p.getString("policy")))throw new IOException("Proyecto incompatible");
  BookEngine.validate(p.getString("sha"),p.optString("inputMode",BookInput.RAW));
  List<String> src=strings(p.getJSONArray("source"));List<BookPilotCore.Group> g=BookPilotCore.groups(src);int done=p.getInt("done");
  if(done<0||done>g.size()||p.getJSONArray("translated").length()!=(done==0?0:g.get(done-1).last))throw new IOException("Punto de control inválido");
  project=p;source=src;groups=g;
 }
 private void load(){try{assign(new JSONObject(new String(state.readFully(),StandardCharsets.UTF_8)));}catch(FileNotFoundException e){}catch(Exception e){status.setText("No se pudo leer el avance: "+e.getMessage());}}
 private void refresh(){
  boolean has=project!=null;int done=has?project.optInt("done"):0;
  boolean locked=busy||BookService.active();normalized.setEnabled(!locked&&has);restore.setEnabled(!locked&&snapshots().length>0);pick.setEnabled(!locked);start.setEnabled(!locked&&has&&done<groups.size()&&!project.has("failure"));pause.setEnabled(BookService.active());export.setEnabled(!locked&&has&&done>0);review.setEnabled(!locked);edit.setEnabled(!locked&&has&&(done>0||project.has("failure")));exportComparison.setEnabled(!locked&&has&&done>0);
  if(!has){status.setText("Importa una copia del libro. El original no se modifica.");return;}
  status.setText(BookEngine.label(BookEngine.index(project.optString("sha")))+" · "+(BookInput.NORMAL.equals(project.optString("inputMode",BookInput.RAW))?"Sin Nikud · ":"Original · ")+"Grupos: "+done+"/"+groups.size()+" · párrafos: "+project.optJSONArray("translated").length()+"/"+source.size()+" · "+String.format(Locale.US,"%.1f s de inferencia",project.optDouble("seconds",0)));
  JSONArray lexical=project.optJSONArray("lexicalAudit");int flagged=0;if(lexical!=null)for(int i=0;i<lexical.length();i++){JSONObject a=lexical.optJSONObject(i);if(a!=null&&a.optJSONArray("warnings")!=null&&a.optJSONArray("warnings").length()>0)flagged++;}if(flagged>0)status.append("\nPárrafos con alertas de vocabulario: "+flagged+" (borrador no aprobado)");
  try{
   JSONObject failure=project.optJSONObject("failure");
   if(failure!=null){preview.setText("GRUPO DETENIDO · "+failure.optString("reason")+"\n\nHEBREO:\n"+failure.optString("source")+"\n\nRESPUESTA SIN ACEPTAR:\n"+failure.optString("raw"));return;}
   if(done==0){preview.setText("Primer grupo:\n"+String.join("\n\n",source.subList(0,groups.get(0).last)));return;}
   BookPilotCore.Group g=groups.get(done-1);preview.setText("Último grupo guardado · pendiente de revisión humana\n\nHEBREO:\n"+String.join("\n\n",source.subList(g.first,g.last))+"\n\nESPAÑOL:\n"+String.join("\n\n",strings(project.getJSONArray("translated")).subList(g.first,g.last)));
  }catch(Exception e){preview.setText("Error de informe: "+e.getMessage());}
 }
 @Override protected void onActivityResult(int r,int result,Intent data){
  super.onActivityResult(r,result,data);if(result!=RESULT_OK||data==null||data.getData()==null||busy||BookService.active())return;Uri uri=data.getData();
  if(r==PICK){busy=true;refresh();status.setText("Leyendo y validando documento…");new Thread(()->{
   try(InputStream in=getContentResolver().openInputStream(uri)){
    List<String> src=BookPilotCore.read(in);BookPilotCore.groups(src);
    JSONObject p=new JSONObject().put("policy",BookPilotCore.POLICY).put("sha",SHA).put("source",new JSONArray(src)).put("translated",new JSONArray()).put("done",0).put("seconds",0);
    save(p);runOnUiThread(()->{try{assign(p);busy=false;refresh();}catch(Exception e){busy=false;refresh();status.setText(e.getMessage());}});
   }catch(Exception e){runOnUiThread(()->{busy=false;refresh();status.setText("Importación rechazada: "+e.getMessage());});}
  },"book-import").start();}
  if(r==COMPARE){busy=true;refresh();new Thread(()->{
   String msg="Comparación exportada";try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
    if(out==null)throw new IOException("No se pudo abrir el destino");
    List<String> es=strings(project.getJSONArray("translated"));
    try(Writer w=new OutputStreamWriter(out,StandardCharsets.UTF_8)){
     w.write("BORRADOR DE REVISIÓN · "+es.size()+"/"+source.size()+" párrafos\n");
     JSONArray audit=project.optJSONArray("lexicalAudit");
     Map<Integer,JSONObject> alerts=new HashMap<>();
     if(audit!=null)for(int j=0;j<audit.length();j++){JSONObject a=audit.optJSONObject(j);if(a!=null)alerts.put(a.optInt("paragraph"),a);}
     for(int i=0;i<es.size();i++){
      w.write("\nPÁRRAFO "+(i+1)+"\nHEBREO:\n"+source.get(i)+"\nESPAÑOL:\n"+es.get(i)+"\n");
      JSONObject a=alerts.get(i+1);
      if(a!=null)w.write("AUDITORÍA LÉXICA INICIAL (puede requerir revisión aun si hubo corrección posterior):\n"+a.toString()+"\n");
     }
    }
   }catch(Exception e){msg="Exportación fallida: "+e.getMessage();}
   String m=msg;runOnUiThread(()->{busy=false;refresh();status.setText(m);});
  },"book-comparison").start();}
  if(r==EXPORT){busy=true;refresh();new Thread(()->{
   String msg="Borrador exportado";try{BookPilotCore.exportDocx(getContentResolver().openOutputStream(uri,"wt"),strings(project.getJSONArray("translated")),project.getInt("done")==groups.size());}catch(Exception e){msg="Exportación fallida: "+e.getMessage();}
   String m=msg;runOnUiThread(()->{busy=false;refresh();status.setText(m);});
  },"book-export").start();}
 }
 private File[] snapshots(){
  File[] files=getFilesDir().listFiles((d,n)->n.equals("book-pilot-before-normalized.json")||(n.startsWith("book-pilot-snapshot-")&&n.endsWith(".json")));
  if(files==null)return new File[0];Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());return files;
 }
 private void writeBackup(JSONObject p)throws Exception{
  AtomicFile f=new AtomicFile(new File(getFilesDir(),"book-pilot-snapshot-"+UUID.randomUUID()+".json"));
  FileOutputStream o=f.startWrite();try{o.write(p.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(o);}catch(Exception e){f.failWrite(o);throw e;}
 }
 private void restartNormalized(){
  if(busy||BookService.active()||project==null)return;
  new AlertDialog.Builder(this).setTitle("Motor de la nueva comparación").setItems(new String[]{"1.8B · más rápido","7B · más lento y mayor memoria"},(d,index)->{
   if(!ModelVault.ready(this,index)){status.setText("Vincula el GGUF existente de "+BookEngine.label(index)+" en el laboratorio. No se descarga aquí.");return;}
   new AlertDialog.Builder(this).setTitle("Comparar con "+BookEngine.label(index)).setMessage("Se guarda la prueba actual completa, incluidos errores y revisiones. La nueva comparación vuelve al primer párrafo con hebreo sin Nikud y un único motor durante todo el libro. No se modifica el Word ni se descargan pesos. El resultado requiere revisión humana.").setNegativeButton("Cancelar",null).setPositiveButton("Preparar comparación",(a,w)->{
    try{
     JSONObject p=new JSONObject(project.toString());writeBackup(p);
     p.put("sha",BookEngine.sha(index)).put("inputMode",BookInput.NORMAL).put("translated",new JSONArray()).put("done",0).put("seconds",0);p.remove("failure");p.remove("reviews");p.remove("lexicalAudit");
     save(p);assign(p);refresh();status.append("\nPrueba preparada. Pulsa Traducir / continuar.");
    }catch(Exception e){load();refresh();status.setText("No se pudo preparar: "+e.getMessage());}
   }).show();
  }).setNegativeButton("Cancelar",null).show();
 }
 private void restorePrevious(){
  if(busy||BookService.active())return;
  File[] files=snapshots();List<File> valid=new ArrayList<>();List<String> labels=new ArrayList<>();
  for(File f:files)try{
   JSONObject p=new JSONObject(new String(new AtomicFile(f).readFully(),StandardCharsets.UTF_8));
   int index=BookEngine.validate(p.getString("sha"),p.optString("inputMode",BookInput.RAW));
   valid.add(f);labels.add(BookEngine.label(index)+" · "+p.optInt("done")+" grupos · "+new java.text.SimpleDateFormat("dd/MM HH:mm",Locale.getDefault()).format(new Date(f.lastModified())));
  }catch(Exception ignored){}
  if(valid.isEmpty()){status.setText("No se encontró una comparación compatible.");return;}
  new AlertDialog.Builder(this).setTitle("Restaurar comparación guardada").setItems(labels.toArray(new String[0]),(d,index)->{
   try{
    JSONObject p=new JSONObject(new String(new AtomicFile(valid.get(index)).readFully(),StandardCharsets.UTF_8));
    if(project!=null)writeBackup(project);
    assign(p);save(p);refresh();
   }catch(Exception e){load();refresh();status.setText("Restauración fallida: "+e.getMessage());}
  }).setNegativeButton("Cancelar",null).show();
 }
 private void editGroup(){
  if(busy||project==null||BookService.active())return;
  try{
   final JSONObject p=new JSONObject(project.toString());final int done=p.getInt("done");final JSONObject failure=p.optJSONObject("failure");
   final boolean rejected=failure!=null;final int k=rejected?done:done-1;if(k<0||k>=groups.size())return;
   final BookPilotCore.Group g=groups.get(k);
   final List<String> src=source.subList(g.first,g.last);
   final String raw=rejected?failure.optString("raw"):String.join("\n\n",strings(p.getJSONArray("translated")).subList(g.first,g.last));
   LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(20,8,20,8);
   TextView original=new TextView(this);original.setText("Hebreo original · "+src.size()+" párrafos\n\n"+String.join("\n\n",src));original.setTextIsSelectable(true);panel.addView(original);
   EditText field=new EditText(this);field.setGravity(android.view.Gravity.TOP);field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);field.setMinLines(8);field.setText(raw);field.setHint("Separa los párrafos con una línea vacía");panel.addView(field);
   ScrollView sc=new ScrollView(this);sc.addView(panel);
   AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Revisión humana del grupo "+(k+1)).setView(sc).setNegativeButton("Cancelar",null).setPositiveButton("Guardar revisión",null).create();
   dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
    String text=field.getText().toString().trim();List<String> es=BookPilotCore.split(text);
    String issue=BookInput.issue(src,es,p.optString("inputMode",BookInput.RAW));
    Runnable commit=()->{try{
     JSONArray translations=p.getJSONArray("translated");for(int i=0;i<es.size();i++)translations.put(g.first+i,es.get(i).trim());
     JSONArray log=p.optJSONArray("reviews");if(log==null)log=new JSONArray();
     log.put(new JSONObject().put("group",k+1).put("first",g.first).put("last",g.last).put("before",raw).put("after",text).put("reviewedByUser",true).put("warning",issue));p.put("reviews",log);
     if(rejected){p.put("done",done+1);p.remove("failure");}
     save(p);assign(p);refresh();dialog.dismiss();status.append("\nRevisión guardada localmente. No se han entrenado los pesos.");
    }catch(Exception e){Toast.makeText(this,"No se pudo guardar: "+e.getMessage(),Toast.LENGTH_LONG).show();}};
    if(issue.isEmpty()){new AlertDialog.Builder(this).setMessage("Confirma que revisaste el significado completo contra el hebreo. Los controles automáticos no lo garantizan.").setNegativeButton("Volver",null).setPositiveButton("Confirmar revisión",(d,b)->commit.run()).show();}
    else if(issue.startsWith("Números escritos con cifras diferentes")){new AlertDialog.Builder(this).setMessage(issue+". Solo confirma si verificaste manualmente todas las cifras, por ejemplo cuando se escriben con palabras.").setNegativeButton("Volver",null).setPositiveButton("Confirmar cifras revisadas",(d,b)->commit.run()).show();}
    else new AlertDialog.Builder(this).setMessage(issue).setPositiveButton("Corregir",null).show();
   }));dialog.show();
  }catch(Exception e){status.setText("No se pudo abrir la revisión: "+e.getMessage());}
 }
 private final Handler ui=new Handler(Looper.getMainLooper());
 private boolean observed=false;
 private final Runnable observe=new Runnable(){public void run(){
  boolean a=BookService.active();
  if(!busy&&a){if(!observed){refresh();observed=true;}status.setText(BookService.message());}
  else if(observed&&!a){observed=false;load();refresh();status.append("\n"+BookService.message());}
  ui.postDelayed(this,1200);
 }};
 private void translate(){
  if(busy||project==null||BookService.active())return;
  if(project.has("failure")){status.setText("Revisa / corrige el grupo detenido antes de continuar.");return;}
  int model=BookEngine.index(project.optString("sha"));if(!ModelVault.ready(this,model)){status.setText("Selecciona el GGUF existente de "+BookEngine.label(model)+" en el laboratorio. No se copia ni descarga aquí.");return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},61);return;
  }
  if(!BookService.launch(this)){status.setText("Motor ocupado o servicio no disponible. "+BookService.message());return;}
  observed=true;refresh();status.setText(BookService.message());
 }
 @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==61){if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)translate();else status.setText("Activa las notificaciones para controlar la traducción en segundo plano.");}}
 @Override protected void onResume(){super.onResume();if(!busy&&!BookService.active()){load();refresh();}ui.removeCallbacks(observe);ui.post(observe);}
 @Override protected void onStop(){ui.removeCallbacks(observe);super.onStop();}
 @Override public void onBackPressed(){if(busy){status.setText("Hay una importación o exportación en curso.");return;}super.onBackPressed();}
}
