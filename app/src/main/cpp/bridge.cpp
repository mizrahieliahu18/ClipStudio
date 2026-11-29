#include <jni.h>
#include "whisper.h"
#include <algorithm>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>
#include <locale>

namespace {
std::mutex model_mutex;
whisper_context* context = nullptr;
std::string loaded_path;

void release_model() {
    if (context) {
        whisper_free(context);
        context = nullptr;
    }
    loaded_path.clear();
}

jbyteArray fail(JNIEnv* env, const char* message) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
    return nullptr;
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_clipstudio_local_WhisperEngine_releaseNative(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(model_mutex);
    release_model();
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_clipstudio_local_WhisperEngine_transcribeNative(
        JNIEnv* env, jclass, jstring path, jfloatArray pcm, jint threads) {
    std::lock_guard<std::mutex> lock(model_mutex);
    if (!path || !pcm) return fail(env, "Modelo o audio inválido.");
    const char* raw_path = env->GetStringUTFChars(path, nullptr);
    if (!raw_path) return nullptr;
    std::string requested_path(raw_path);
    env->ReleaseStringUTFChars(path, raw_path);
    if (!context || loaded_path != requested_path) {
        release_model();
        auto config = whisper_context_default_params();
        config.use_gpu = false;
        context = whisper_init_from_file_with_params(requested_path.c_str(), config);
        if (!context) return fail(env, "No se pudo abrir el modelo Whisper.");
        loaded_path = requested_path;
    }
    int n = env->GetArrayLength(pcm);
    if (n <= 0) return fail(env, "Audio vacío.");
    std::vector<float> samples(n);
    env->GetFloatArrayRegion(pcm, 0, n, samples.data());
    if (env->ExceptionCheck()) return nullptr;
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language = "es";
    params.n_threads = std::max(1, static_cast<int>(threads));
    params.translate = false;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.no_context = true;
    if (whisper_full(context, params, samples.data(), n) != 0) {
        release_model();
        return fail(env, "Whisper no pudo transcribir.");
    }
    std::ostringstream out;
    out.imbue(std::locale::classic());
    out << std::fixed << std::setprecision(2);
    int count = whisper_full_n_segments(context);
    double previous = 0;
    double limit = n / 16000.0;
    for (int i = 0; i < count; i++) {
        double a = std::max(previous, whisper_full_get_segment_t0(context, i) / 100.0);
        double b = std::min(limit, whisper_full_get_segment_t1(context, i) / 100.0);
        std::string text = whisper_full_get_segment_text(context, i);
        for (char& ch : text) {
            if (ch == '\n' || ch == '\r' || ch == '|') ch = ' ';
        }
        if (b - a < 0.015 || text.find_first_not_of(' ') == std::string::npos) continue;
        out << a << " | " << b << " | " << text << "\n";
        previous = b;
    }
    std::string result = out.str();
    jbyteArray bytes = env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes, 0, result.size(),
            reinterpret_cast<const jbyte*>(result.data()));
    return bytes;
}
