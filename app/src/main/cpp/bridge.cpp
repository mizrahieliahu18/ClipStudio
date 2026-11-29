#include <jni.h>
#include "whisper.h"
#include <string>
#include <vector>
#include <sstream>
#include <iomanip>
#include <algorithm>
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_clipstudio_local_ClipEngine_transcribeNative(JNIEnv* env,jclass,jstring path,jfloatArray pcm){
    const char* p=env->GetStringUTFChars(path,nullptr);
    auto cparams=whisper_context_default_params();
    cparams.use_gpu=false;
    whisper_context* ctx=whisper_init_from_file_with_params(p,cparams);
    env->ReleaseStringUTFChars(path,p);
    auto fail=[&](const char* msg)->jbyteArray {env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),msg);return nullptr;};
    if(!ctx)return fail("No se pudo abrir el modelo Whisper.");
    int n=env->GetArrayLength(pcm);std::vector<float> samples(n);env->GetFloatArrayRegion(pcm,0,n,samples.data());
    auto params=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language="es";params.n_threads=6;params.translate=false;params.print_progress=false;params.print_realtime=false;params.print_timestamps=false;params.no_context=true;
    if(whisper_full(ctx,params,samples.data(),n)!=0){whisper_free(ctx);return fail("Whisper no pudo transcribir.");}
    std::ostringstream out;out<<std::fixed<<std::setprecision(2);
    int count=whisper_full_n_segments(ctx);double prev=0,limit=n/16000.0;
    for(int i=0;i<count;i++){double a=std::max(prev,whisper_full_get_segment_t0(ctx,i)/100.0),b=std::min(limit,whisper_full_get_segment_t1(ctx,i)/100.0);std::string t=whisper_full_get_segment_text(ctx,i);
        for(char& ch:t)if(ch=='\n'||ch=='\r'||ch=='|')ch=' ';
        if(b-a<0.015||t.find_first_not_of(' ')==std::string::npos)continue;
        out<<a<<" | "<<b<<" | "<<t<<"\n";prev=b;
    }
    whisper_free(ctx);std::string s=out.str();jbyteArray bytes=env->NewByteArray(s.size());env->SetByteArrayRegion(bytes,0,s.size(),reinterpret_cast<const jbyte*>(s.data()));return bytes;
}
