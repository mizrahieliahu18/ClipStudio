#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex lock;
llama_model * model = nullptr;
std::string loaded;
bool initialized = false;

void release_model() {
    if (model) llama_model_free(model);
    model = nullptr;
    loaded.clear();
}
jbyteArray fail(JNIEnv* env, const char* reason) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), reason);
    return nullptr;
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_clipstudio_local_EditorialModel_releaseNative(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> guard(lock);
    release_model();
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_clipstudio_local_EditorialModel_generateNative(JNIEnv* env, jclass, jstring file,
        jbyteArray prompt_bytes, jint threads, jint max_output, jobject progress) {
    std::lock_guard<std::mutex> guard(lock);
    if (!file || !prompt_bytes) return fail(env, "Modelo o texto inválido");
    const char* path = env->GetStringUTFChars(file, nullptr);
    if (!path) return nullptr;
    std::string requested(path);
    env->ReleaseStringUTFChars(file, path);
    if (!initialized) {
        llama_backend_init();
        initialized = true;
    }
    if (!model || loaded != requested) {
        release_model();
        auto p = llama_model_default_params();
        p.n_gpu_layers = 0;
        p.load_mode = LLAMA_LOAD_MODE_MMAP;
        model = llama_model_load_from_file(requested.c_str(), p);
        if (!model) return fail(env, "No se pudo cargar el modelo editorial");
        loaded = requested;
    }
    std::string prompt(env->GetArrayLength(prompt_bytes), '\0');
    env->GetByteArrayRegion(prompt_bytes, 0, prompt.size(),
            reinterpret_cast<jbyte*>(prompt.data()));
    if (env->ExceptionCheck()) return nullptr;
    const llama_vocab* vocab = llama_model_get_vocab(model);
    int count = -llama_tokenize(vocab, prompt.data(), prompt.size(), nullptr, 0, false, true);
    if (count <= 0 || count + max_output + 8 > 4096) {
        return fail(env, "La sección supera el contexto editorial; divídela.");
    }
    // Progress + cooperative pause: Java's tick() may throw (pause); we stop at once and return.
    jmethodID tick = nullptr;
    if (progress) {
        jclass cls = env->GetObjectClass(progress);
        tick = env->GetMethodID(cls, "tick", "(I)V");
        if (!tick || env->ExceptionCheck()) return nullptr;
    }
    auto report = [&](int produced) -> bool {
        if (!tick) return true;
        env->CallVoidMethod(progress, tick, static_cast<jint>(produced));
        return !env->ExceptionCheck();
    };
    std::vector<llama_token> tokens(count);
    if (llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(), count, false, true) != count) {
        return fail(env, "No se pudo tokenizar el texto.");
    }
    auto cp = llama_context_default_params();
    cp.n_ctx = 4096;
    cp.n_batch = 256;
    cp.n_ubatch = 256;
    cp.n_threads = std::max(1, static_cast<int>(threads));
    cp.n_threads_batch = cp.n_threads;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model, cp), llama_free);
    if (!ctx) return fail(env, "Memoria insuficiente para el modelo editorial.");
    for (int i = 0; i < count; i += 256) {
        int n = std::min(256, count - i);
        if (llama_decode(ctx.get(), llama_batch_get_one(tokens.data() + i, n)) != 0) {
            return fail(env, "Error al procesar la sección.");
        }
        if (!report(0)) return nullptr;
    }
    // Greedy + light repetition penalty: small models otherwise loop on the same sentence until the limit.
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>
        sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_penalties(llama_vocab_n_tokens(llama_model_get_vocab(model)), 256, 1.15f, 0.0f, 0.0f));
    // DRY stops the paragraph loops small models fall into on long lectures.
    static const char *breakers[] = {"\n", ".", ",", ":", "\""};
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_dry(llama_model_get_vocab(model), 0.8f, 1.75f, 2, -1, breakers, 5));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
    std::string result;
    bool ended = false;
    for (int i = 0; i < max_output; i++) {
        llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) {
            ended = true;
            break;
        }
        char piece[256];
        int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (n < 0) {
            std::vector<char> large(-n);
            n = llama_token_to_piece(vocab, token, large.data(), large.size(), 0, false);
            if (n < 0) return fail(env, "Token editorial inválido");
            result.append(large.data(), n);
        } else result.append(piece, n);
        if (llama_decode(ctx.get(), llama_batch_get_one(&token, 1)) != 0) {
            return fail(env, "Error durante la redacción.");
        }
        if (i % 8 == 7 && !report(i + 1)) return nullptr;
    }
    if (!ended) {
        // Keep what was written up to the last complete sentence instead of failing the whole section.
        size_t cut = result.find_last_of(".!?");
        if (cut == std::string::npos || cut < result.size() / 3) return fail(env, "La redacción no terminó la sección; vuelve a intentar.");
        result.resize(cut + 1);
    }
    jbyteArray bytes = env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes, 0, result.size(), reinterpret_cast<const jbyte*>(result.data()));
    return bytes;
}
