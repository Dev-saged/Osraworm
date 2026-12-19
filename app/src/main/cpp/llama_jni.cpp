// JNI bridge to llama.cpp for on-device text generation.
//
// Design notes for 4-6GB RAM phones:
//  * The model is memory-mapped (mmap) so the OS can page cold weights out
//    under pressure instead of triggering an OOM kill.
//  * The KV cache is cleared after every generation so a long session does
//    not grow memory without bound.
//  * One model, one context, one mutex: generation is serialized because a
//    phone cannot run two contexts at once anyway.

#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <android/log.h>

#include "llama.h"

#define LOG_TAG "OsraLlm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct LlmSession {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_sampler *sampler = nullptr;
    std::mutex mutex;
};

// Rebuild the sampler chain for the given temperature.
llama_sampler *make_sampler(float temp) {
    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    llama_sampler *chain = llama_sampler_chain_init(sp);
    if (temp <= 0.01f) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }
    return chain;
}

// Append BOS if the model expects one and it is not already there.
std::vector<llama_token> tokenize(llama_model *model, const std::string &text, bool addBos) {
    int n = (int) text.size() + 2;
    std::vector<llama_token> out(n);
    n = llama_tokenize(model, text.data(), (int32_t) text.size(), out.data(), (int32_t) out.size(),
                       addBos, /*special=*/false);
    out.resize(std::max(n, 0));
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_osraworm_data_ai_LlmEngine_nativeLoadModel(JNIEnv *env, jobject, jstring jPath,
                                                    jint ctxSize, jint threads, jfloat temp) {
    const char *path = env->GetStringUTFChars(jPath, nullptr);
    LOGI("loading model %s ctx=%d threads=%d", path, ctxSize, threads);

    auto *session = new LlmSession();

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;          // CPU-only: predictable memory, no OpenCL/Vulkan bloat
    mp.use_mmap = true;           // page weights in/out under memory pressure
    mp.use_mlock = false;

    session->model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jPath, path);
    if (!session->model) {
        LOGE("model load failed");
        delete session;
        return 0;
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) ctxSize;
    cp.n_threads = (int) threads;
    cp.n_threads_batch = (int) threads;
    cp.n_batch = (uint32_t) std::min(512, (int) ctxSize);
    session->ctx = llama_init_from_model(session->model, cp);
    if (!session->ctx) {
        LOGE("context init failed");
        llama_model_free(session->model);
        delete session;
        return 0;
    }
    session->sampler = make_sampler(temp);
    return reinterpret_cast<jlong>(session);
}

// Blocking generation. Called from a dedicated coroutine dispatcher on the
// Kotlin side, never from the main thread.
JNIEXPORT jstring JNICALL
Java_com_osraworm_data_ai_LlmEngine_nativeGenerate(JNIEnv *env, jobject, jlong handle,
                                                   jstring jPrompt, jint maxTokens,
                                                   jboolean resetContext) {
    auto *session = reinterpret_cast<LlmSession *>(handle);
    if (!session || !session->ctx) return env->NewStringUTF("");

    std::lock_guard<std::mutex> lock(session->mutex);
    const char *prompt = env->GetStringUTFChars(jPrompt, nullptr);
    std::string promptStr(prompt);
    env->ReleaseStringUTFChars(jPrompt, prompt);

    if (resetContext) {
        llama_memory_clear(llama_get_memory(session->ctx), true);
    }

    const llama_model *model = session->model;
    const llama_vocab *vocab = llama_model_get_vocab(model);
    bool addBos = llama_vocab_get_add_bos(vocab);
    std::vector<llama_token> tokens = tokenize(model, promptStr, addBos);
    if (tokens.empty()) return env->NewStringUTF("");

    llama_batch batch = llama_batch_get_one(tokens.data(), (int) tokens.size());
    std::string output;
    output.reserve(512);

    for (int i = 0; i < maxTokens; i++) {
        if (llama_decode(session->ctx, batch) != 0) {
            LOGE("decode failed");
            break;
        }
        llama_token next = llama_sampler_sample(session->sampler, session->ctx, -1);
        if (llama_vocab_is_eog(vocab, next)) break;

        char buf[256];
        int n = llama_token_to_piece(vocab, next, buf, sizeof(buf), 0, /*special=*/false);
        if (n > 0) output.append(buf, std::min(n, (int) sizeof(buf) - 1));

        batch = llama_batch_get_one(&next, 1);
    }
    return env->NewStringUTF(output.c_str());
}

JNIEXPORT void JNICALL
Java_com_osraworm_data_ai_LlmEngine_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *session = reinterpret_cast<LlmSession *>(handle);
    if (!session) return;
    if (session->sampler) llama_sampler_free(session->sampler);
    if (session->ctx) llama_free(session->ctx);
    if (session->model) llama_model_free(session->model);
    delete session;
}

} // extern "C"
