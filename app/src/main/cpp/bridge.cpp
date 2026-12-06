#include <jni.h>
#include "whisper.h"
#include <algorithm>
#include <atomic>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>
#include <locale>
#include <cctype>

namespace {
std::mutex model_mutex;
whisper_context* context = nullptr;
std::string loaded_path;
// Set by "Pausar": stops Whisper in the middle of a block instead of at its end.
std::atomic<bool> abort_requested{false};
bool should_abort(void*) { return abort_requested.load(); }
bool keep_encoding(whisper_context*, whisper_state*, void*) { return !abort_requested.load(); }
struct ProgressData { JNIEnv* env; jobject callback; jmethodID method; };
void report_progress(whisper_context*, whisper_state*, int value, void* opaque) {
    auto* p = static_cast<ProgressData*>(opaque);
    if (p && p->callback && p->method && !p->env->ExceptionCheck()) {
        p->env->CallVoidMethod(p->callback, p->method, static_cast<jint>(value));
    }
}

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

extern "C" JNIEXPORT void JNICALL
Java_com_clipstudio_local_WhisperEngine_abortNative(JNIEnv*, jclass, jboolean value) {
    abort_requested.store(value == JNI_TRUE);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_clipstudio_local_WhisperEngine_transcribeNative(
        JNIEnv* env, jclass, jstring path, jfloatArray pcm, jint threads, jobject callback, jstring lang, jstring hint) {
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
        // Word times from the model's own attention (DTW, as in OpenAI's word timestamps): each word lands on the
        // moment it is said, instead of the rough guess of plain token timestamps (often a second or two early).
        std::string file = requested_path.substr(requested_path.find_last_of('/') + 1);
        whisper_alignment_heads_preset preset = WHISPER_AHEADS_NONE;
        // (Not the Hebrew fine-tune: its attention heads are not the ones the preset names.)
        if (file.find("ivrit") != std::string::npos) preset = WHISPER_AHEADS_NONE;
        else if (file.find("turbo") != std::string::npos) preset = WHISPER_AHEADS_LARGE_V3_TURBO;
        else if (file.find("small") != std::string::npos) preset = file.find(".en") != std::string::npos ? WHISPER_AHEADS_SMALL_EN : WHISPER_AHEADS_SMALL;
        else if (file.find("base") != std::string::npos) preset = file.find(".en") != std::string::npos ? WHISPER_AHEADS_BASE_EN : WHISPER_AHEADS_BASE;
        else if (file.find("tiny") != std::string::npos) preset = file.find(".en") != std::string::npos ? WHISPER_AHEADS_TINY_EN : WHISPER_AHEADS_TINY;
        if (preset != WHISPER_AHEADS_NONE) {
            config.flash_attn = false;
            config.dtw_token_timestamps = true;
            config.dtw_aheads_preset = preset;
        }
        context = whisper_init_from_file_with_params(requested_path.c_str(), config);
        if (!context && preset != WHISPER_AHEADS_NONE) {
            config.dtw_token_timestamps = false;
            config.dtw_aheads_preset = WHISPER_AHEADS_NONE;
            context = whisper_init_from_file_with_params(requested_path.c_str(), config);
        }
        if (!context) return fail(env, "No se pudo abrir el modelo Whisper.");
        loaded_path = requested_path;
    }
    int n = env->GetArrayLength(pcm);
    if (n <= 0) return fail(env, "Audio vacío.");
    std::vector<float> samples(n);
    env->GetFloatArrayRegion(pcm, 0, n, samples.data());
    if (env->ExceptionCheck()) return nullptr;
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    std::string language = "es", prompt;
    if (lang) { const char* l = env->GetStringUTFChars(lang, nullptr); if (l) { language = l; env->ReleaseStringUTFChars(lang, l); } }
    if (hint) { const char* h = env->GetStringUTFChars(hint, nullptr); if (h) { prompt = h; env->ReleaseStringUTFChars(hint, h); } }
    params.language = language.c_str();
    // Spelling hint: Whisper writes Torah terms the way the community does instead of guessing.
    params.initial_prompt = prompt.empty() ? nullptr : prompt.c_str();
    params.n_threads = std::max(1, static_cast<int>(threads));
    params.translate = false;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.no_context = true;
    params.token_timestamps = true;
    // No "[Música]" / "(aplausos)" style tokens invented in pauses.
    params.suppress_nst = true;
    params.abort_callback = should_abort;
    params.abort_callback_user_data = nullptr;
    params.encoder_begin_callback = keep_encoding;
    params.encoder_begin_callback_user_data = nullptr;
    ProgressData progress{env, callback, nullptr};
    if (callback) {
        jclass cls = env->GetObjectClass(callback);
        progress.method = env->GetMethodID(cls, "onProgress", "(I)V");
        env->DeleteLocalRef(cls);
        if (env->ExceptionCheck()) return nullptr;
        params.progress_callback = report_progress;
        params.progress_callback_user_data = &progress;
    }
    if (whisper_full(context, params, samples.data(), n) != 0) {
        if (abort_requested.load()) return fail(env, "Procesamiento pausado");
        release_model();
        return fail(env, "Whisper no pudo transcribir.");
    }
    if (env->ExceptionCheck()) return nullptr;
    report_progress(nullptr, nullptr, 100, &progress);
    if (env->ExceptionCheck()) return nullptr;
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
        std::vector<std::string> words;
        std::vector<double> starts;
        std::string current;
        double word_start = a;
        bool valid = true;
        for (int j = 0; j < whisper_full_n_tokens(context, i); j++) {
            if (whisper_full_get_token_id(context, i, j) >= whisper_token_eot(context)) continue;
            auto token = whisper_full_get_token_data(context, i, j);
            std::string part = whisper_full_get_token_text(context, i, j);
            for (unsigned char ch : part) {
                if (std::isspace(ch) || ch == '|') {
                    if (!current.empty()) {
                        words.push_back(current);
                        starts.push_back(word_start);
                        current.clear();
                    }
                } else {
                    if (current.empty()) {
                        // The DTW time when there is one (precise); the plain token time otherwise.
                        long long at = token.t_dtw >= 0 ? token.t_dtw : token.t0;
                        if (at < 0) valid = false;
                        word_start = std::max(a, std::min(b, at / 100.0));
                    }
                    current.push_back(static_cast<char>(ch));
                }
            }
        }
        if (!current.empty()) {
            words.push_back(current);
            starts.push_back(word_start);
        }
        std::vector<std::string> expected;
        std::istringstream in(text);
        std::string word;
        while (in >> word) expected.push_back(word);
        out << a << " | " << b << " | " << text;
        if (valid && !words.empty() && words == expected) {
            out << " | @";
            double last = a;
            for (size_t j = 0; j < starts.size(); j++) {
                if (j > 0) out << ",";
                last = std::max(last, starts[j]);
                out << last;
            }
        }
        out << "\n";
        previous = b;
    }
    std::string result = out.str();
    jbyteArray bytes = env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes, 0, result.size(),
            reinterpret_cast<const jbyte*>(result.data()));
    return bytes;
}
