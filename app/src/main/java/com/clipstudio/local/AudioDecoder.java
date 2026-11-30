package com.clipstudio.local;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.nio.*;
import java.util.Arrays;

/** Platform audio extraction: no child process, FFmpeg, or repeated copying of local videos. */
final class AudioDecoder {
    private static final int RATE = 16000;
    static float[] read(Context context, Uri uri, double start, double end,
                        YouTubeEngine.Status status) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);
            MediaFormat format = null;
            for (int i=0; i<extractor.getTrackCount(); i++) {
                MediaFormat f=extractor.getTrackFormat(i);
                String mime=f.getString(MediaFormat.KEY_MIME);
                if (mime!=null && mime.startsWith("audio/")) {
                    format=f; extractor.selectTrack(i); break;
                }
            }
            if (format==null) throw new IOException("El archivo no contiene una pista de audio.");
            long a=Math.round(start*1000000), b=Math.round(end*1000000);
            float[] result=new float[(int)Math.ceil((end-start)*RATE)];
            int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding=AudioFormat.ENCODING_PCM_16BIT;
            extractor.seekTo(a, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0);
            codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean inputDone=false, outputDone=false;
            int filled=0, lastPercent=-1, written=0;
            long lastActivity=android.os.SystemClock.elapsedRealtime();
            while (!outputDone) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Extracción interrumpida.");
                if (!inputDone) {
                    int index=codec.dequeueInputBuffer(10000);
                    if(index>=0) {
                        ByteBuffer in=codec.getInputBuffer(index);
                        if(in==null) throw new IOException("Buffer de audio no disponible.");
                        in.clear();
                        long time=extractor.getSampleTime();
                        int bytes=time<0||time>b+1000000 ? -1 : extractor.readSampleData(in,0);
                        if(bytes<0) {
                            codec.queueInputBuffer(index,0,0,Math.max(0,time),MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone=true;
                        } else {
                            codec.queueInputBuffer(index,0,bytes,time,0);
                            extractor.advance();
                        }
                        lastActivity=android.os.SystemClock.elapsedRealtime();
                    }
                }
                int index=codec.dequeueOutputBuffer(info,10000);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat out=codec.getOutputFormat();
                    rate=out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels=out.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    encoding=out.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ? out.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                    if(rate<=0||channels<=0||channels>32) throw new IOException("Formato de audio inválido.");
                } else if(index>=0) {
                    ByteBuffer data=codec.getOutputBuffer(index);
                    if(info.size>0 && data!=null) {
                        data.order(ByteOrder.LITTLE_ENDIAN);
                        int bytes=encoding==AudioFormat.ENCODING_PCM_FLOAT ? 4 :
                                encoding==AudioFormat.ENCODING_PCM_16BIT ? 2 : 0;
                        if(bytes==0) throw new IOException("Formato PCM no admitido: "+encoding);
                        int frames=info.size/(bytes*channels);
                        long pts=info.presentationTimeUs;
                        int from=Math.max(0,(int)Math.ceil((pts-a)*RATE/1000000.0));
                        int to=Math.min(result.length,(int)Math.ceil((pts-a)*RATE/1000000.0+frames*(double)RATE/rate));
                        for(int k=from;k<to;k++) {
                            double exact=((a-pts)/1000000.0+k/(double)RATE)*rate;
                            int f=Math.max(0,Math.min(frames-1,(int)Math.floor(exact)));
                            int next=Math.min(frames-1,f+1);
                            double fraction=Math.max(0,Math.min(1,exact-f));
                            double first=0,second=0;
                            for(int ch=0;ch<channels;ch++) {
                                int x=info.offset+(f*channels+ch)*bytes;
                                int y=info.offset+(next*channels+ch)*bytes;
                                first+=bytes==4?data.getFloat(x):data.getShort(x)/32768.0;
                                second+=bytes==4?data.getFloat(y):data.getShort(y)/32768.0;
                            }
                            result[k]=(float)Math.max(-1,Math.min(1,(first+(second-first)*fraction)/channels));
                            written++;
                        }
                        filled=Math.max(filled,to);
                        int percent=Math.min(100,100*filled/Math.max(1,result.length));
                        if(percent!=lastPercent) {status.set("Extrayendo audio ("+percent+"%)");lastPercent=percent;}
                    }
                    outputDone=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0||filled>=result.length;
                    codec.releaseOutputBuffer(index,false);
                    lastActivity=android.os.SystemClock.elapsedRealtime();
                }
                if(android.os.SystemClock.elapsedRealtime()-lastActivity>30000)
                    throw new IOException("El decodificador de audio no responde.");
            }
            if(written==0) throw new IOException("No se pudo decodificar audio del intervalo.");
            status.set("Audio extraído (100%)");
            return result;
        } finally {
            if(codec!=null) {try{codec.stop();}catch(Exception ignored){} codec.release();}
            extractor.release();
        }
    }
}
