// JNI bridge to whisper.cpp for offline speech-to-text.

#include <jni.h>
#include <string>
#include <mutex>
#include <android/log.h>

#include "whisper.h"

#define LOG_TAG "OsraWhisper"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
struct WhisperSession {
    whisper_context *ctx = nullptr;
    std::mutex mutex;
};
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_osraworm_data_ai_WhisperSttEngine_nativeLoadModel(JNIEnv *env, jobject, jstring jPath) {
    const char *path = env->GetStringUTFChars(jPath, nullptr);
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;                 // CPU-only for predictable memory
    whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(jPath, path);
    if (!ctx) LOGE("whisper model load failed: %s", path);
    return reinterpret_cast<jlong>(ctx);
}

// pcm: 16kHz mono float samples of one utterance.
JNIEXPORT jstring JNICALL
Java_com_osraworm_data_ai_WhisperSttEngine_nativeTranscribe(JNIEnv *env, jobject, jlong handle,
                                                            jfloatArray jPcm, jint sampleRate,
                                                            jstring jLanguage) {
    auto *session = reinterpret_cast<WhisperSession *>(handle);
    if (!session || !session->ctx) return env->NewStringUTF("");

    std::lock_guard<std::mutex> lock(session->mutex);

    jsize n = env->GetArrayLength(jPcm);
    std::vector<float> pcm(n);
    env->GetFloatArrayRegion(jPcm, 0, n, pcm.data());

    const char *lang = env->GetStringUTFChars(jLanguage, nullptr);
    std::string language(lang);
    env->ReleaseStringUTFChars(jLanguage, lang);

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.language = language.empty() || language == "auto" ? nullptr : language.c_str();
    p.translate = false;
    p.print_progress = false;
    p.print_special = false;
    p.print_realtime = false;
    p.no_context = true;                     // each utterance stands alone
    p.single_segment = false;

    if (whisper_full(session->ctx, p, pcm.data(), n) != 0) {
        LOGE("whisper_full failed");
        return env->NewStringUTF("");
    }

    std::string text;
    int segments = whisper_full_n_segments(session->ctx);
    for (int i = 0; i < segments; i++) {
        text += whisper_full_get_segment_text(session->ctx, i);
    }
    return env->NewStringUTF(text.c_str());
}

JNIEXPORT void JNICALL
Java_com_osraworm_data_ai_WhisperSttEngine_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *session = reinterpret_cast<WhisperSession *>(handle);
    if (!session) return;
    if (session->ctx) whisper_free(session->ctx);
    delete session;
}

} // extern "C"
