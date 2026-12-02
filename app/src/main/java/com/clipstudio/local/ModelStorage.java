package com.clipstudio.local;
import android.content.Context;
import java.io.*;
import java.util.*;

final class ModelStorage {
    static File[] files(Context c){
        List<File> out=new ArrayList<>();
        File root=c.getFilesDir();
        for(WhisperEngine.Model m:WhisperEngine.Model.values())add(out,new File(root,m.fileName));
        for(String name:new String[]{GemmaWriter.FILE,EditorialModel.CLIP_FILE,EditorialModel.FILE,"Qwen3-1.7B-Q4_K_M.gguf","Qwen3-4B-Q4_K_M.gguf"}){
            add(out,new File(root,name));add(out,new File(root,name+".part"));
        }
        File semantic=new File(root,"semantic");
        add(out,new File(semantic,"model.onnx"));add(out,new File(semantic,"tokenizer.json"));
        return out.toArray(new File[0]);
    }
    private static void add(List<File> out,File f){if(f.isFile())out.add(f);}
    static long remove(Context c,File[] selected,boolean[] checked)throws Exception{
        if(ProcessingService.running)throw new IllegalStateException("Hay procesamiento activo.");
        WhisperEngine.release();
        Set<String> allowed=new HashSet<>();
        for(File f:files(c))allowed.add(f.getCanonicalPath());
        long freed=0;
        for(int i=0;i<selected.length&&i<checked.length;i++){
            File f=selected[i];
            if(!checked[i]||!allowed.contains(f.getCanonicalPath()))continue;
            long size=f.length();
            if(!f.delete()&&f.exists())throw new IOException("No se pudo eliminar "+f.getName());
            freed+=size;
        }
        return freed;
    }
}
