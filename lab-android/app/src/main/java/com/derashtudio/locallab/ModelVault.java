package com.derashtudio.locallab;

import android.app.DownloadManager;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.system.Os;
import android.system.OsConstants;
import java.io.*;

/** A single external GGUF, selected through SAF or owned by Android DownloadManager.
 * Never copy selected weights into app-private storage. Never delete a user's model.
 */
final class ModelVault {
 static final String[] NAMES={"Hy-MT3-1.8B","Hy-MT3-7B"};
 static String filename(int m){return NAMES[m]+"-Q4_K_M.gguf";}
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("model-vault-v1",Context.MODE_PRIVATE);}
 static DownloadManager dm(Context c){return c.getSystemService(DownloadManager.class);}
 static long id(Context c,int m){return prefs(c).getLong("download."+m,-1);}
 static int state(Context c,long id){
  if(id<0)return -1;
  try(Cursor q=dm(c).query(new DownloadManager.Query().setFilterById(id))){
   return q!=null&&q.moveToFirst()?q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)):-1;
  }
 }
 static String status(Context c,int m){
  if(prefs(c).contains("uri."+m))return "Archivo seleccionado (SHA-256 se verifica antes de usar)";
  long id=id(c,m);if(id<0)return "Sin archivo seleccionado";
  try(Cursor q=dm(c).query(new DownloadManager.Query().setFilterById(id))){
   if(q==null||!q.moveToFirst())return "Descarga no disponible";
   int s=q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
   long done=q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
   long total=q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
   if(s==DownloadManager.STATUS_SUCCESSFUL)return "Descarga completa; pendiente de verificar SHA-256";
   if(s==DownloadManager.STATUS_FAILED)return "Descarga fallida; revisa notificaciones o selecciona el archivo existente";
   return "Descarga del sistema · "+done/1_000_000+" MB"+(total>0?" / "+total/1_000_000+" MB":"");
  }
 }
 static Intent picker(){return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);}
 static void select(Context c,int m,Intent data)throws Exception{
  Uri u=data.getData();if(u==null)throw new IOException("Archivo no seleccionado");
  // Verify random-access support before persisting; hash is checked before inference.
  try(Lease l=openUri(c,u)){}
  int flags=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
  if(flags==0)throw new IOException("No hay permiso de lectura permanente");
  c.getContentResolver().takePersistableUriPermission(u,flags);
  if(!prefs(c).edit().putString("uri."+m,u.toString()).commit())throw new IOException("No se guardó la selección");
 }
 static boolean ready(Context c,int m){
  return prefs(c).contains("uri."+m)||state(c,id(c,m))==DownloadManager.STATUS_SUCCESSFUL||new File(c.getFilesDir(),filename(m)).isFile();
 }
 static void download(Context c,int m)throws IOException{
  if(ready(c,m))throw new IOException("Ya hay un archivo seleccionado o descargado. No se crea otra copia.");
  long previous=id(c,m);int s=state(c,previous);
  if(s==DownloadManager.STATUS_PENDING||s==DownloadManager.STATUS_RUNNING||s==DownloadManager.STATUS_PAUSED)throw new IOException("Ya existe una descarga; consulta la notificación del sistema");
  if(s==DownloadManager.STATUS_FAILED)throw new IOException("La descarga anterior falló; usa el navegador o selecciona el archivo. No se elimina ni duplica automáticamente.");
  DownloadManager.Request r=new DownloadManager.Request(Uri.parse("https://huggingface.co/tencent/"+NAMES[m]+"-GGUF/resolve/main/"+filename(m)));
  r.setTitle(filename(m)).setDescription("Dera · modelo local, solo Wi-Fi").setMimeType("application/octet-stream").setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI).setAllowedOverMetered(false).setAllowedOverRoaming(false).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
  r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"DeraModelos/"+filename(m));
  long next=dm(c).enqueue(r);
  if(!prefs(c).edit().putLong("download."+m,next).commit())throw new IOException("Descarga iniciada; consulta la notificación del sistema");
 }
 static void forgetSelection(Context c,int m){
  // Unlink only; leave the user's file and any DownloadManager file intact.
  prefs(c).edit().remove("uri."+m).apply();
 }
 static Lease open(Context c,int m)throws Exception{
  String u=prefs(c).getString("uri."+m,null);
  if(u!=null)return openUri(c,Uri.parse(u));
  long id=id(c,m);if(state(c,id)==DownloadManager.STATUS_SUCCESSFUL){
   Uri downloaded=dm(c).getUriForDownloadedFile(id);if(downloaded==null)throw new IOException("No se encuentra el archivo descargado");
   return openUri(c,downloaded);
  }
  File old=new File(c.getFilesDir(),filename(m));
  if(old.isFile())return validate(ParcelFileDescriptor.open(old,ParcelFileDescriptor.MODE_READ_ONLY));
  throw new IOException("Selecciona el GGUF existente desde Descargas. No se copia ni descarga automáticamente.");
 }
 static Lease openUri(Context c,Uri u)throws Exception{
  ParcelFileDescriptor p=c.getContentResolver().openFileDescriptor(u,"r");
  return validate(p);
 }
 private static Lease validate(ParcelFileDescriptor p)throws Exception{
  if(p==null)throw new IOException("No se pudo abrir el modelo");
  try{
   if(!OsConstants.S_ISREG(Os.fstat(p.getFileDescriptor()).st_mode))throw new IOException("El archivo debe estar guardado localmente y permitir lectura aleatoria; no se admite un flujo remoto");
   Lease l=new Lease(p);
   try(InputStream in=l.stream()){if(in.read()!='G'||in.read()!='G'||in.read()!='U'||in.read()!='F')throw new IOException("El archivo seleccionado no es GGUF");}
   return l;
  }catch(Exception e){p.close();throw e;}
 }
 static final class Lease implements AutoCloseable{
  final ParcelFileDescriptor descriptor;
  Lease(ParcelFileDescriptor descriptor){this.descriptor=descriptor;}
  int fd(){return descriptor.getFd();}
  InputStream stream()throws Exception{
   Os.lseek(descriptor.getFileDescriptor(),0,OsConstants.SEEK_SET);
   return new ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(descriptor.getFileDescriptor()));
  }
  public void close()throws IOException{descriptor.close();}
 }
 private ModelVault(){}
}
