#include <jni.h>
#include "llama.h"
#include <string>
#include <vector>
#include <memory>
#include <mutex>
#include <algorithm>
#include <cstdio>
#include <unistd.h>
#include <sys/stat.h>
namespace {
std::mutex guard;
llama_model *model=nullptr;
FILE *model_file=nullptr;
int model_fd=-1;
bool initialized=false;
void unload(){if(model)llama_model_free(model);model=nullptr;if(model_file)std::fclose(model_file);model_file=nullptr;model_fd=-1;}
jbyteArray fail(JNIEnv *e,const char *s){e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),s);return nullptr;}
}
extern "C" JNIEXPORT void JNICALL Java_com_derashtudio_locallab_LabActivity_release(JNIEnv*,jclass){
 std::lock_guard<std::mutex> l(guard);unload();
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_derashtudio_locallab_LabActivity_infer(JNIEnv *e,jclass,jint fd,jbyteArray promptBytes,jint threads,jobject progress){
 std::lock_guard<std::mutex> l(guard);
 if(fd<0||!promptBytes||!progress)return fail(e,"Datos inválidos");
 jmethodID tick=e->GetMethodID(e->GetObjectClass(progress),"tick","(I)Z");
 if(!tick||e->ExceptionCheck())return nullptr;
 auto active=[&](int n){return e->CallBooleanMethod(progress,tick,(jint)n)==JNI_TRUE&&!e->ExceptionCheck();};
 if(!active(-1))return fail(e,"Pausado");
 if(!initialized){llama_backend_init();initialized=true;}
 if(!model||model_fd!=fd){
  unload();
  int owned=dup(fd);if(owned<0)return fail(e,"No se pudo duplicar el descriptor de lectura");
  if(lseek(owned,0,SEEK_SET)<0){close(owned);return fail(e,"El archivo no permite acceso aleatorio");}
  model_file=fdopen(owned,"rb");if(!model_file){close(owned);return fail(e,"No se pudo abrir el descriptor");}
  auto mp=llama_model_default_params();mp.n_gpu_layers=0;mp.load_mode=LLAMA_LOAD_MODE_MMAP;
  model=llama_model_load_from_file_ptr(model_file,mp);
  if(!model){unload();return fail(e,"No se pudo cargar el GGUF desde el descriptor");}
  model_fd=fd;
 }
 std::string user(e->GetArrayLength(promptBytes),'\0');
 e->GetByteArrayRegion(promptBytes,0,user.size(),reinterpret_cast<jbyte*>(user.data()));
 if(e->ExceptionCheck())return nullptr;
 const char *tmpl=llama_model_chat_template(model,nullptr);
 if(!tmpl)return fail(e,"Modelo sin plantilla de chat");
 llama_chat_message msg={"user",user.c_str()};
 std::vector<char> formatted(user.size()*4+2048);
 int n=llama_chat_apply_template(tmpl,&msg,1,true,formatted.data(),formatted.size());
 if(n<0)return fail(e,"Plantilla GGUF no compatible con el formateador nativo");
 if(n>=(int)formatted.size()){formatted.resize(n+1);n=llama_chat_apply_template(tmpl,&msg,1,true,formatted.data(),formatted.size());}
 if(n<=0||n>=(int)formatted.size())return fail(e,"Plantilla inválida");
 const auto *vocab=llama_model_get_vocab(model);
 int count=-llama_tokenize(vocab,formatted.data(),n,nullptr,0,true,true);
 constexpr int limit=768;
 if(count<=0||count+limit+8>4096)return fail(e,"Contexto excedido");
 std::vector<llama_token> tokens(count);
 if(llama_tokenize(vocab,formatted.data(),n,tokens.data(),count,true,true)!=count)return fail(e,"Tokenización inválida");
 if(!active(-2))return fail(e,"Pausado");
 auto cp=llama_context_default_params();cp.n_ctx=4096;cp.n_batch=256;cp.n_ubatch=256;cp.n_threads=std::max(1,(int)threads);cp.n_threads_batch=cp.n_threads;
 std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model,cp),llama_free);
 if(!ctx)return fail(e,"Memoria insuficiente");
 for(int i=0;i<count;i+=256){if(!active(-1000-i))return fail(e,"Pausado");if(llama_decode(ctx.get(),llama_batch_get_one(tokens.data()+i,std::min(256,count-i)))!=0)return fail(e,"Error al leer el contexto");}
 std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> smpl(llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
 llama_sampler_chain_add(smpl.get(),llama_sampler_init_penalties(llama_vocab_n_tokens(vocab),64,1.05f,0.0f,0.0f));
 llama_sampler_chain_add(smpl.get(),llama_sampler_init_top_k(20));
 llama_sampler_chain_add(smpl.get(),llama_sampler_init_top_p(0.6f,1));
 llama_sampler_chain_add(smpl.get(),llama_sampler_init_temp(0.7f));
 llama_sampler_chain_add(smpl.get(),llama_sampler_init_dist(7));
 std::string result;bool ended=false;
 for(int i=0;i<limit;i++){
  if(i%8==0&&!active(i))return fail(e,"Pausado");
  llama_token t=llama_sampler_sample(smpl.get(),ctx.get(),-1);
  if(llama_vocab_is_eog(vocab,t)){ended=true;break;}
  char piece[256];int len=llama_token_to_piece(vocab,t,piece,sizeof(piece),0,false);
  if(len<0){std::vector<char> big(-len);len=llama_token_to_piece(vocab,t,big.data(),big.size(),0,false);if(len<0)return fail(e,"Token inválido");result.append(big.data(),len);}else result.append(piece,len);
  if(llama_decode(ctx.get(),llama_batch_get_one(&t,1))!=0)return fail(e,"Error al generar");
 }
 if(!ended||result.empty())return fail(e,"Salida incompleta: no se guarda el bloque");
 jbyteArray out=e->NewByteArray(result.size());if(out)e->SetByteArrayRegion(out,0,result.size(),reinterpret_cast<const jbyte*>(result.data()));return out;
}
