#include <jni.h>
#include <algorithm>
#include <string>
#include <vector>
#include "whisper.h"

namespace {
struct RunCallbacks {
    JNIEnv *env;
    jobject control;
    jmethodID test;
    JavaVM *vm;
    int duration_ms;

    bool update(int processed_ms) const {
        JNIEnv *current = nullptr;
        if (vm->GetEnv(reinterpret_cast<void **>(&current), JNI_VERSION_1_6) != JNI_OK || current != env) {
            return false;
        }
        return env->ExceptionCheck() || env->CallBooleanMethod(control, test, processed_ms) || env->ExceptionCheck();
    }
};
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_goultra_transfer_camera_LocalWhisper_nativeOpen(JNIEnv *env, jobject, jstring path) {
    const char *name = env->GetStringUTFChars(path, nullptr);
    if (!name) return 0;
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    auto *ctx = whisper_init_from_file_with_params(name, params);
    env->ReleaseStringUTFChars(path, name);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_app_goultra_transfer_camera_LocalWhisper_nativeClose(JNIEnv *, jobject, jlong handle) {
    whisper_free(reinterpret_cast<whisper_context *>(handle));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_goultra_transfer_camera_LocalWhisper_nativeRun(JNIEnv *env, jobject, jlong handle,
        jfloatArray pcm, jstring language, jint threads, jobject control) {
    auto *ctx = reinterpret_cast<whisper_context *>(handle);
    auto control_class = env->GetObjectClass(control);
    if (!control_class) return nullptr;
    auto test = env->GetMethodID(control_class, "test", "(I)Z");
    env->DeleteLocalRef(control_class);
    JavaVM *vm = nullptr;
    if (!test || env->GetJavaVM(&vm) != JNI_OK) return nullptr;
    const int n_samples = env->GetArrayLength(pcm);
    RunCallbacks callbacks{env, control, test, vm, n_samples / 16};
    const char *lang = env->GetStringUTFChars(language, nullptr);
    if (!lang) return nullptr;
    std::vector<float> samples(n_samples);
    env->GetFloatArrayRegion(pcm, 0, static_cast<jsize>(samples.size()), samples.data());
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = threads;
    params.language = lang;
    params.no_context = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.token_timestamps = true;
    params.temperature_inc = 0.0f;
    params.abort_callback = [](void *data) { return static_cast<RunCallbacks *>(data)->update(-1); };
    params.abort_callback_user_data = &callbacks;
    params.progress_callback = [](whisper_context *, whisper_state *, int progress, void *data) {
        const auto *callbacks = static_cast<RunCallbacks *>(data);
        callbacks->update(progress * callbacks->duration_ms / 100);
    };
    params.progress_callback_user_data = &callbacks;
    params.new_segment_callback = [](whisper_context *, whisper_state *state, int, void *data) {
        const int last = whisper_full_n_segments_from_state(state) - 1;
        const auto *callbacks = static_cast<RunCallbacks *>(data);
        if (last >= 0) callbacks->update(std::min<int64_t>(callbacks->duration_ms,
            std::max<int64_t>(0, 10 * whisper_full_get_segment_t1_from_state(state, last))));
    };
    params.new_segment_callback_user_data = &callbacks;
    const int status = whisper_full(ctx, params, samples.data(), static_cast<int>(samples.size()));
    env->ReleaseStringUTFChars(language, lang);
    if (status != 0 || env->ExceptionCheck()) return nullptr;
    std::string result;
    for (int i = 0; i < whisper_full_n_segments(ctx); ++i) {
        result += std::to_string(10 * whisper_full_get_segment_t0(ctx, i));
        result += '\t';
        result += std::to_string(10 * whisper_full_get_segment_t1(ctx, i));
        result += '\t';
        int offset = 0;
        for (int j = 0; j < whisper_full_n_tokens(ctx, i); ++j) {
            const auto token = whisper_full_get_token_data(ctx, i, j);
            if (token.id >= whisper_token_eot(ctx)) continue;
            const auto *text = whisper_full_get_token_text(ctx, i, j);
            // Text arrives as UTF-8 bytes, and a token may split a code point.
            if (*text && (static_cast<unsigned char>(*text) & 0xC0) != 0x80 && token.t0 >= 0) {
                if (*text == ' ' && text[1]) {
                    // A leading space belongs to the token, but the cut is before the word.
                    result += std::to_string(offset + 1);
                } else {
                    result += std::to_string(offset);
                }
                result += ':';
                result += std::to_string(10 * token.t0);
                result += ',';
            }
            for (; *text; ++text) {
                if ((static_cast<unsigned char>(*text) & 0xC0) != 0x80) ++offset;
            }
        }
        result += '\t';
        result += whisper_full_get_segment_text(ctx, i);
        result += '\0';
    }
    auto bytes = env->NewByteArray(static_cast<jsize>(result.size()));
    if (bytes) env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(result.size()),
        reinterpret_cast<const jbyte *>(result.data()));
    return bytes;
}
