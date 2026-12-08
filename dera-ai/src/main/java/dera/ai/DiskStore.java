package dera.ai;

import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Single-process atomic store. Android adapter must serialize cross-process workers separately.
 * Stores derived artifacts, not keys or provider secrets. Caller selects a private directory. */
public final class DiskStore implements Job.Store {
    private static final int MAGIC=0x44455241, VERSION=1, MAX_FIELD=32*1024*1024;
    private final Path root;
    public DiskStore(Path root)throws IOException{this.root=Files.createDirectories(root);}
    private Path file(Job.Key key){return root.resolve(key.fingerprint()+".checkpoint");}
    private static void put(DataOutputStream out,String value)throws IOException{
        byte[] b=value.getBytes(StandardCharsets.UTF_8);
        if(b.length>MAX_FIELD)throw new IOException("Checkpoint field too large");
        out.writeInt(b.length);out.write(b);
    }
    private static String get(DataInputStream in)throws IOException{
        int n=in.readInt();if(n<0||n>MAX_FIELD)throw new IOException("Invalid checkpoint size");
        byte[] b=in.readNBytes(n);if(b.length!=n)throw new EOFException("Truncated checkpoint");
        return new String(b,StandardCharsets.UTF_8);
    }
    @Override public synchronized Optional<Job.State> load(Job.Key key)throws IOException{
        Path p=file(key);if(!Files.exists(p))return Optional.empty();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))){
            if(in.readInt()!=MAGIC||in.readInt()!=VERSION)throw new IOException("Unknown checkpoint format");
            Job.Key actual=new Job.Key(get(in),get(in),get(in),get(in));
            if(!actual.equals(key))throw new IOException("Checkpoint identity mismatch");
            long revision=in.readLong();Job.Stage stage=Job.Stage.valueOf(get(in));Job.Status status=Job.Status.valueOf(get(in));
            long wake=in.readLong();String reason=get(in);
            int count=in.readInt();if(count<0||count>Job.Stage.values().length)throw new IOException("Invalid artifact count");
            Map<Job.Stage,Job.Artifact> artifacts=new EnumMap<>(Job.Stage.class);
            for(int i=0;i<count;i++){
                Job.Stage s=Job.Stage.valueOf(get(in));
                Job.Artifact a=new Job.Artifact(s,get(in),get(in));
                if(artifacts.put(s,a)!=null)throw new IOException("Duplicate artifact");
            }
            if(in.read()!=-1)throw new IOException("Unexpected trailing bytes");
            return Optional.of(new Job.State(actual,revision,stage,status,artifacts,wake,reason));
        }catch(IllegalArgumentException e){throw new IOException("Invalid checkpoint",e);}
    }
    @Override public synchronized boolean save(Job.State state,long expectedRevision)throws IOException{
        Optional<Job.State> previous=load(state.key());
        long actual=previous.map(Job.State::revision).orElse(-1L);
        if(actual!=expectedRevision||state.revision()<=actual)return false;
        Path tmp=Files.createTempFile(root,"dera-",".tmp");
        try{
            try(FileOutputStream f=new FileOutputStream(tmp.toFile());DataOutputStream out=new DataOutputStream(new BufferedOutputStream(f))){
                out.writeInt(MAGIC);out.writeInt(VERSION);
                Job.Key k=state.key();put(out,k.sourceHash());put(out,k.profileHash());put(out,k.task());put(out,k.configurationHash());
                out.writeLong(state.revision());put(out,state.next().name());put(out,state.status().name());
                out.writeLong(state.wakeAtMs());put(out,state.reason());out.writeInt(state.artifacts().size());
                for(Job.Stage s:Job.Stage.values()){
                    Job.Artifact a=state.artifacts().get(s);if(a==null)continue;
                    put(out,s.name());put(out,a.digest());put(out,a.payload());
                }
                out.flush();f.getFD().sync();
            }
            // No non-atomic fallback: fail rather than silently risking the last good checkpoint.
            Files.move(tmp,file(state.key()),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return true;
        }finally{Files.deleteIfExists(tmp);}
    }
}
