// Thin JNI engine for Qwen3.5 on llama.cpp.
// The chat is append-only: every turn only decodes its new tokens, and the system prompt state
// is saved to disk once, so a new chat restores it instead of re-reading it.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>

#include "common.h"
#include "sampling.h"
#include "llama.h"

#define TAG "llm"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static std::vector<llama_token> g_tokens;  // everything currently in the context
static std::atomic<bool> g_stop{false};
static std::atomic<int> g_done{0}, g_total{0};  // progress of the current append(), read from the UI thread
static constexpr int BATCH = 256;  // small enough for smooth progress, ~2% slower than 512

static void log_cb(ggml_log_level level, const char *text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

static std::string jstr(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

// Java strings arrive as modified UTF-8; emoji are fine because we go through getBytes on the Kotlin side.
static std::string jbytes(JNIEnv *env, jbyteArray a) {
    jsize n = env->GetArrayLength(a);
    std::string out(n, '\0');
    env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(out.data()));
    return out;
}

static bool decode(const std::vector<llama_token> &toks, bool want_logits) {
    common_batch batch(g_ctx);
    for (size_t i = 0; i < toks.size(); i += BATCH) {
        const size_t n = std::min((size_t) BATCH, toks.size() - i);
        batch.clear();
        for (size_t j = 0; j < n; j++) {
            const bool last = want_logits && i + j == toks.size() - 1;
            batch.add(toks[i + j], (llama_pos) g_tokens.size(), 0, last);
            g_tokens.push_back(toks[i + j]);
        }
        if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGE("decode failed");
            return false;
        }
        g_done += (int) n;
        if (g_stop) return false;
    }
    return true;
}

extern "C" {

JNIEXPORT void JNICALL Java_com_localrunner_Llm_init(JNIEnv *env, jobject, jstring libDir) {
    llama_log_set(log_cb, nullptr);
    ggml_backend_load_all_from_path(jstr(env, libDir).c_str());
    llama_backend_init();
}

JNIEXPORT jboolean JNICALL
Java_com_localrunner_Llm_load(JNIEnv *env, jobject, jstring path, jint nCtx, jint nThreads) {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_tokens.clear();

    llama_model_params mp = llama_model_default_params();
    g_model = llama_model_load_from_file(jstr(env, path).c_str(), mp);
    if (!g_model) return JNI_FALSE;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = BATCH;
    cp.n_ubatch = BATCH;
    cp.n_threads = nThreads;
    cp.n_threads_batch = nThreads;
    cp.n_seq_max = 1;
    g_ctx = llama_init_from_model(g_model, cp);
    return g_ctx ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_localrunner_Llm_free(JNIEnv *, jobject) {
    if (g_ctx) llama_free(g_ctx);
    if (g_model) llama_model_free(g_model);
    g_ctx = nullptr;
    g_model = nullptr;
    g_tokens.clear();
}

JNIEXPORT jint JNICALL Java_com_localrunner_Llm_nPast(JNIEnv *, jobject) { return (jint) g_tokens.size(); }

JNIEXPORT jint JNICALL Java_com_localrunner_Llm_nCtx(JNIEnv *, jobject) { return g_ctx ? (jint) llama_n_ctx(g_ctx) : 0; }

JNIEXPORT jint JNICALL Java_com_localrunner_Llm_countTokens(JNIEnv *env, jobject, jbyteArray text) {
    if (!g_ctx) return 0;
    return (jint) common_tokenize(g_ctx, jbytes(env, text), false, true).size();
}

JNIEXPORT void JNICALL Java_com_localrunner_Llm_reset(JNIEnv *, jobject) {
    if (g_ctx) llama_memory_clear(llama_get_memory(g_ctx), true);
    g_tokens.clear();
}

// Decodes raw chat-template text (special tokens parsed) at the end of the context.
JNIEXPORT jboolean JNICALL Java_com_localrunner_Llm_append(JNIEnv *env, jobject, jbyteArray text) {
    if (!g_ctx) return JNI_FALSE;
    g_stop = false;
    auto toks = common_tokenize(g_ctx, jbytes(env, text), false, true);
    if (g_tokens.size() + toks.size() >= llama_n_ctx(g_ctx)) return JNI_FALSE;
    g_done = 0;
    g_total = (int) toks.size();
    return decode(toks, true) ? JNI_TRUE : JNI_FALSE;
}

// Percent of the running append(); safe to call from any thread.
JNIEXPORT jint JNICALL Java_com_localrunner_Llm_progress(JNIEnv *, jobject) {
    const int t = g_total;
    return t > 0 ? std::min(100, g_done * 100 / t) : 0;
}

JNIEXPORT jboolean JNICALL Java_com_localrunner_Llm_saveState(JNIEnv *env, jobject, jstring path) {
    if (!g_ctx) return JNI_FALSE;
    return llama_state_seq_save_file(g_ctx, jstr(env, path).c_str(), 0, g_tokens.data(), g_tokens.size()) > 0;
}

JNIEXPORT jboolean JNICALL Java_com_localrunner_Llm_loadState(JNIEnv *env, jobject, jstring path) {
    if (!g_ctx) return JNI_FALSE;
    llama_memory_clear(llama_get_memory(g_ctx), true);
    g_tokens.assign(llama_n_ctx(g_ctx), 0);
    size_t n = 0;
    if (llama_state_seq_load_file(g_ctx, jstr(env, path).c_str(), 0, g_tokens.data(), g_tokens.size(), &n) == 0) {
        g_tokens.clear();
        llama_memory_clear(llama_get_memory(g_ctx), true);
        return JNI_FALSE;
    }
    g_tokens.resize(n);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL Java_com_localrunner_Llm_stop(JNIEnv *, jobject) { g_stop = true; }

// Samples until an end-of-generation token, maxTokens, a full context or stop().
// Streams complete UTF-8 chunks to sink.onBytes(byte[]). The final EOG token is not decoded:
// the caller appends "<|im_end|>" itself when it continues the chat.
JNIEXPORT jint JNICALL Java_com_localrunner_Llm_generate(
        JNIEnv *env, jobject, jint maxTokens, jfloat temp, jfloat topP, jint topK, jfloat presence, jobject sink) {
    if (!g_ctx) return -1;
    g_stop = false;
    jmethodID onBytes = env->GetMethodID(env->GetObjectClass(sink), "onBytes", "([B)V");

    common_params_sampling sp;
    sp.temp = temp;
    sp.top_p = topP;
    sp.top_k = topK;
    sp.min_p = 0.0f;
    sp.penalty_present = presence;
    sp.seed = LLAMA_DEFAULT_SEED;
    common_sampler *smpl = common_sampler_init(g_model, sp);
    const llama_vocab *vocab = llama_model_get_vocab(g_model);

    std::string pending;
    int n = 0;
    while (n < maxTokens && !g_stop && g_tokens.size() + 1 < llama_n_ctx(g_ctx)) {
        llama_token tok = common_sampler_sample(smpl, g_ctx, -1);
        common_sampler_accept(smpl, tok, true);
        if (llama_vocab_is_eog(vocab, tok)) break;
        n++;
        pending += common_token_to_piece(g_ctx, tok, true);

        // emit only up to the last complete UTF-8 character
        size_t cut = pending.size();
        for (size_t back = 1; back <= 4 && back <= pending.size(); back++) {
            unsigned char c = pending[pending.size() - back];
            if ((c & 0xC0) == 0x80) continue;  // continuation byte
            size_t need = c >= 0xF0 ? 4 : c >= 0xE0 ? 3 : c >= 0xC0 ? 2 : 1;
            if (need > back) cut = pending.size() - back;
            break;
        }
        if (cut > 0) {
            jbyteArray arr = env->NewByteArray((jsize) cut);
            env->SetByteArrayRegion(arr, 0, (jsize) cut, reinterpret_cast<const jbyte *>(pending.data()));
            env->CallVoidMethod(sink, onBytes, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, cut);
        }
        if (!decode({tok}, true)) break;
    }
    common_sampler_free(smpl);
    return n;
}

}  // extern "C"
