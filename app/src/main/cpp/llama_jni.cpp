#include <jni.h>

#include "llama.h"

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#if defined(EDUBRAIN_RUST_CORE_LINKED)
extern "C" {
uint32_t edubrain_core_abi_version();
uint8_t edubrain_core_priority_rank(uint8_t priority);
bool edubrain_core_timeout_is_valid(uint64_t timeout_ms);
}
#else
// Keeps local Android builds working when the optional Rust toolchain has not
// been installed. CI builds and links the real Rust static library.
extern "C" uint32_t edubrain_core_abi_version() { return 0; }
extern "C" uint8_t edubrain_core_priority_rank(uint8_t priority) {
    return priority <= 3 ? priority : 0;
}
extern "C" bool edubrain_core_timeout_is_valid(uint64_t timeout_ms) {
    return timeout_ms > 0;
}
#endif

namespace {

struct ModelSession {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    std::mutex generationMutex;
    std::atomic<bool> cancelled{false};

    ~ModelSession() {
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};

std::mutex sessionsMutex;
std::unordered_map<jlong, std::shared_ptr<ModelSession>> sessions;
std::atomic<jlong> nextHandle{1};

std::shared_ptr<ModelSession> findSession(jlong handle) {
    std::lock_guard<std::mutex> guard(sessionsMutex);
    const auto found = sessions.find(handle);
    return found == sessions.end() ? nullptr : found->second;
}

void throwJava(JNIEnv * env, const char * message) {
    jclass exceptionClass = env->FindClass("java/io/IOException");
    if (exceptionClass) env->ThrowNew(exceptionClass, message);
}

bool emitToken(JNIEnv * env, jobject callback, jmethodID method, const std::string & token) {
    if (token.empty()) return true;
    std::vector<jchar> utf16;
    for (size_t i = 0; i < token.size();) {
        const unsigned char first = static_cast<unsigned char>(token[i]);
        uint32_t codePoint = 0;
        size_t length = 0;
        if (first < 0x80) {
            codePoint = first;
            length = 1;
        } else if ((first & 0xe0) == 0xc0) {
            codePoint = first & 0x1f;
            length = 2;
        } else if ((first & 0xf0) == 0xe0) {
            codePoint = first & 0x0f;
            length = 3;
        } else if ((first & 0xf8) == 0xf0) {
            codePoint = first & 0x07;
            length = 4;
        } else {
            codePoint = 0xfffd;
            length = 1;
        }
        bool valid = i + length <= token.size();
        for (size_t j = 1; valid && j < length; ++j) {
            const unsigned char next = static_cast<unsigned char>(token[i + j]);
            if ((next & 0xc0) != 0x80) {
                valid = false;
            } else {
                codePoint = (codePoint << 6) | (next & 0x3f);
            }
        }
        if (!valid || (length == 2 && codePoint < 0x80) ||
            (length == 3 && codePoint < 0x800) ||
            (length == 4 && (codePoint < 0x10000 || codePoint > 0x10ffff)) ||
            (codePoint >= 0xd800 && codePoint <= 0xdfff)) {
            codePoint = 0xfffd;
            length = 1;
        }
        i += length;
        if (codePoint <= 0xffff) {
            utf16.push_back(static_cast<jchar>(codePoint));
        } else {
            codePoint -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xd800 + (codePoint >> 10)));
            utf16.push_back(static_cast<jchar>(0xdc00 + (codePoint & 0x3ff)));
        }
    }
    jstring text = env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
    if (!text) return false;
    env->CallVoidMethod(callback, method, text);
    env->DeleteLocalRef(text);
    return !env->ExceptionCheck();
}

std::string readJavaString(JNIEnv * env, jstring value) {
    const jsize length = env->GetStringLength(value);
    const jchar * chars = env->GetStringChars(value, nullptr);
    if (!chars) return {};
    std::string result;
    for (jsize i = 0; i < length; ++i) {
        uint32_t codePoint = chars[i];
        if (codePoint >= 0xd800 && codePoint <= 0xdbff && i + 1 < length &&
            chars[i + 1] >= 0xdc00 && chars[i + 1] <= 0xdfff) {
            codePoint = 0x10000 + ((codePoint - 0xd800) << 10) + (chars[++i] - 0xdc00);
        } else if (codePoint >= 0xd800 && codePoint <= 0xdfff) {
            codePoint = 0xfffd;
        }
        if (codePoint < 0x80) {
            result.push_back(static_cast<char>(codePoint));
        } else if (codePoint < 0x800) {
            result.push_back(static_cast<char>(0xc0 | (codePoint >> 6)));
            result.push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
        } else if (codePoint < 0x10000) {
            result.push_back(static_cast<char>(0xe0 | (codePoint >> 12)));
            result.push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3f)));
            result.push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
        } else {
            result.push_back(static_cast<char>(0xf0 | (codePoint >> 18)));
            result.push_back(static_cast<char>(0x80 | ((codePoint >> 12) & 0x3f)));
            result.push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3f)));
            result.push_back(static_cast<char>(0x80 | (codePoint & 0x3f)));
        }
    }
    env->ReleaseStringChars(value, chars);
    return result;
}

bool emitPendingUtf8(
    JNIEnv * env, jobject callback, jmethodID method, std::string & pending, bool flush) {
    size_t completeBytes = 0;
    for (size_t i = 0; i < pending.size();) {
        const unsigned char first = static_cast<unsigned char>(pending[i]);
        const size_t length = first < 0x80 ? 1 :
            (first & 0xe0) == 0xc0 ? 2 :
            (first & 0xf0) == 0xe0 ? 3 :
            (first & 0xf8) == 0xf0 ? 4 : 1;
        if (i + length > pending.size()) break;
        i += length;
        completeBytes = i;
    }
    if (flush && completeBytes != pending.size()) {
        pending.replace(completeBytes, std::string::npos, "\xef\xbf\xbd");
        completeBytes = pending.size();
    }
    if (completeBytes == 0) return true;
    const std::string complete = pending.substr(0, completeBytes);
    pending.erase(0, completeBytes);
    return emitToken(env, callback, method, complete);
}

}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_rustAbiVersion(JNIEnv *, jobject) {
    return static_cast<jint>(edubrain_core_abi_version());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_rustPriorityRank(JNIEnv *, jobject, jint priority) {
    return static_cast<jint>(edubrain_core_priority_rank(static_cast<uint8_t>(priority)));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_rustTimeoutIsValid(
    JNIEnv *, jobject, jlong timeoutMillis) {
    return edubrain_core_timeout_is_valid(static_cast<uint64_t>(timeoutMillis))
        ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_loadModel(
    JNIEnv * env, jobject, jstring path, jint contextSize) {
    const char * pathChars = env->GetStringUTFChars(path, nullptr);
    if (!pathChars) return 0;

    auto session = std::make_shared<ModelSession>();
    auto modelParams = llama_model_default_params();
    session->model = llama_model_load_from_file(pathChars, modelParams);
    env->ReleaseStringUTFChars(path, pathChars);
    if (!session->model) {
        throwJava(env, "llama.cpp could not load this GGUF model.");
        return 0;
    }

    auto contextParams = llama_context_default_params();
    contextParams.n_ctx = static_cast<uint32_t>(contextSize);
    contextParams.n_batch = static_cast<uint32_t>(contextSize);
    const unsigned int cores = std::max(1u, std::thread::hardware_concurrency());
    const int32_t threads = static_cast<int32_t>(std::min(4u, cores));
    contextParams.n_threads = threads;
    contextParams.n_threads_batch = threads;
    session->context = llama_init_from_model(session->model, contextParams);
    if (!session->context) {
        throwJava(env, "llama.cpp could not create an inference context.");
        return 0;
    }
    session->vocab = llama_model_get_vocab(session->model);

    const jlong handle = nextHandle.fetch_add(1);
    std::lock_guard<std::mutex> guard(sessionsMutex);
    sessions.emplace(handle, std::move(session));
    return handle;
}

extern "C" JNIEXPORT void JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_generate(
    JNIEnv * env, jobject, jlong handle, jstring prompt, jobject callback) {
    auto session = findSession(handle);
    if (!session) {
        throwJava(env, "The model is not loaded.");
        return;
    }

    std::lock_guard<std::mutex> generationGuard(session->generationMutex);
    session->cancelled.store(false);
    const std::string promptText = readJavaString(env, prompt);
    if (env->ExceptionCheck()) return;

    const int32_t tokenCount = -llama_tokenize(
        session->vocab, promptText.c_str(), static_cast<int32_t>(promptText.size()),
        nullptr, 0, true, true);
    if (tokenCount <= 0 || tokenCount + 256 > static_cast<int32_t>(llama_n_ctx(session->context))) {
        throwJava(env, "The prompt is too long for the configured model context.");
        return;
    }

    std::vector<llama_token> promptTokens(static_cast<size_t>(tokenCount));
    if (llama_tokenize(
            session->vocab, promptText.c_str(), static_cast<int32_t>(promptText.size()),
            promptTokens.data(), tokenCount, true, true) < 0) {
        throwJava(env, "Could not tokenize the prompt.");
        return;
    }

    jclass callbackClass = env->GetObjectClass(callback);
    jmethodID onToken = env->GetMethodID(
        callbackClass, "onToken", "(Ljava/lang/String;)V");
    if (!onToken) return;

    llama_memory_clear(llama_get_memory(session->context), false);
    llama_batch_ext * batch = llama_batch_ext_init(session->context);
    if (!batch) {
        throwJava(env, "Could not allocate an inference batch.");
        return;
    }

    auto samplerParams = llama_sampler_chain_default_params();
    llama_sampler * sampler = llama_sampler_chain_init(samplerParams);
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string pendingUtf8;
    int32_t position = 0;
    int32_t lastPromptIndex = -1;
    for (const llama_token token : promptTokens) {
        const int32_t index = llama_batch_ext_add_token(batch, 0, token);
        lastPromptIndex = index;
        const llama_pos tokenPosition = position++;
        if (index < 0 || !llama_batch_ext_set_pos(batch, index, &tokenPosition)) {
            throwJava(env, "Could not prepare prompt tokens for inference.");
            break;
        }
    }
    if (!env->ExceptionCheck() &&
        (!llama_batch_ext_set_output_logits(batch, lastPromptIndex, true) ||
         llama_process(session->context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0)) {
        throwJava(env, "llama.cpp failed while evaluating the prompt.");
    }

    for (int32_t generated = 0; generated < 256 && !env->ExceptionCheck(); ++generated) {
        if (session->cancelled.load()) break;
        const llama_token token = llama_sampler_sample(sampler, session->context, -1);
        if (llama_vocab_is_eog(session->vocab, token)) break;

        char pieceBuffer[256];
        int32_t pieceSize = llama_token_to_piece(
            session->vocab, token, pieceBuffer, sizeof(pieceBuffer), 0, true);
        std::string piece;
        if (pieceSize < 0) {
            piece.resize(static_cast<size_t>(-pieceSize));
            pieceSize = llama_token_to_piece(
                session->vocab, token, piece.data(), -pieceSize, 0, true);
        } else {
            piece.assign(pieceBuffer, static_cast<size_t>(pieceSize));
        }
        if (pieceSize < 0) {
            throwJava(env, "Could not decode a generated token.");
            break;
        }
        pendingUtf8.append(piece);
        if (!emitPendingUtf8(env, callback, onToken, pendingUtf8, false)) break;

        llama_batch_ext_clear(batch);
        const int32_t index = llama_batch_ext_add_token(batch, 0, token);
        const llama_pos tokenPosition = position++;
        if (index < 0 || !llama_batch_ext_set_pos(batch, index, &tokenPosition) ||
            !llama_batch_ext_set_output_logits(batch, index, true) ||
            llama_process(session->context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            throwJava(env, "llama.cpp failed while generating a token.");
            break;
        }
    }

    if (!env->ExceptionCheck()) {
        emitPendingUtf8(env, callback, onToken, pendingUtf8, true);
    }
    llama_sampler_free(sampler);
    llama_batch_ext_free(batch);
}

extern "C" JNIEXPORT void JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_cancel(JNIEnv *, jobject, jlong handle) {
    if (auto session = findSession(handle)) session->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_edubrain_mobile_ai_LlamaCppNative_unloadModel(JNIEnv *, jobject, jlong handle) {
    std::lock_guard<std::mutex> guard(sessionsMutex);
    sessions.erase(handle);
}
