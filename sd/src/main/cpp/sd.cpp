// On-demand image generation with stable-diffusion.cpp. Nothing stays loaded between calls:
// the context is created, used once and freed, so the LLM keeps the memory the rest of the time.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <mutex>
#include <string>

#include "stable-diffusion.h"

#define TAG "sd"

static std::string g_error;

// Stop in the chat comes from another thread. g_lock keeps the context alive while it is being cancelled.
static std::mutex g_lock;
static sd_ctx_t *g_ctx = nullptr;
static std::atomic<bool> g_cancel{false};

// Makes ctx cancellable; false if Stop was already pressed (e.g. while the model was loading).
// shortcut: a Stop in the microseconds between publish() and the engine starting is missed and the picture
// finishes; fine for a button press, revisit if cancel is ever automated.
static bool publish(sd_ctx_t *ctx) {
    std::lock_guard<std::mutex> l(g_lock);
    g_ctx = ctx;
    if (g_cancel) g_error = "cancelled";
    return !g_cancel;
}

static void log_cb(enum sd_log_level_t level, const char *text, void *) {
    if (level >= SD_LOG_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

static std::string jstr(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

static bool ok(sd_status_t s) {
    if (s == SD_STATUS_OK) return true;
    if (s == SD_STATUS_CANCELLED) {
        g_error = "cancelled";
        return false;
    }
    const char *e = sd_get_last_error();
    g_error = e && *e ? e : "status " + std::to_string((int) s);
    return false;
}

extern "C" {

JNIEXPORT jstring JNICALL Java_com_localrunner_sd_Sd_lastError(JNIEnv *env, jobject) {
    return env->NewStringUTF(g_error.c_str());
}

JNIEXPORT void JNICALL Java_com_localrunner_sd_Sd_cancel(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> l(g_lock);
    g_cancel = true;
    if (g_ctx) sd_cancel_generation(g_ctx, SD_CANCEL_ALL);
}

// Returns width*height*3 RGB bytes, or null (see lastError). An empty llm means model is one checkpoint
// file (SD1.5 family); otherwise model is a diffusion transformer with its own text encoder and VAE.
JNIEXPORT jbyteArray JNICALL Java_com_localrunner_sd_Sd_generate(
        JNIEnv *env, jobject, jstring model, jstring llm, jstring vae, jstring prompt, jstring negative,
        jint width, jint height, jint steps, jfloat cfg, jlong seed, jint threads) {
    g_error.clear();
    g_cancel = false;
    sd_set_log_callback(log_cb, nullptr, false);

    sd_ctx_t *ctx = nullptr;
    sd_result_t *result = nullptr;
    jbyteArray out = nullptr;
    sd_ctx_opt_t *co = sd_ctx_opt_create();
    sd_img_gen_opt_t *io = sd_img_gen_opt_create();

    const std::string llm_path = jstr(env, llm);
    const bool split = !llm_path.empty();
    if (co && io &&
        (split ? ok(sd_opt_set_string(co, "diffusion_model_path", jstr(env, model).c_str())) &&
                 ok(sd_opt_set_string(co, "llm_path", llm_path.c_str())) &&
                 ok(sd_opt_set_string(co, "vae_path", jstr(env, vae).c_str())) &&
                 ok(sd_opt_set_bool(co, "diffusion_flash_attn", true))  // attention memory grows with the square of image size
               : ok(sd_opt_set_string(co, "model_path", jstr(env, model).c_str()))) &&
        ok(sd_opt_set_int(co, "n_threads", threads)) &&
        ok(sd_opt_set_bool(co, "run_once", true)) &&
        ok(sd_ctx_create(co, &ctx)) &&
        ok(sd_opt_set_string(io, "prompt", jstr(env, prompt).c_str())) &&
        ok(sd_opt_set_string(io, "negative_prompt", jstr(env, negative).c_str())) &&
        ok(sd_opt_set_int(io, "width", width)) &&
        ok(sd_opt_set_int(io, "height", height)) &&
        ok(sd_opt_set_int(io, "seed", seed)) &&
        ok(sd_opt_set_int(io, "sample.steps", steps)) &&
        ok(sd_opt_set_float(io, "sample.guidance.txt_cfg", cfg)) &&
        publish(ctx) &&
        ok(sd_generate_image(ctx, io, &result))) {
        if (sd_result_get_image_count(result) > 0) {
            const sd_tensor_t *img = sd_result_get_image(result, 0);
            const int64_t c = sd_tensor_dim(img, 0), w = sd_tensor_dim(img, 1), h = sd_tensor_dim(img, 2);
            if (c == 3 && w == width && h == height) {
                const jsize n = (jsize) (w * h * 3);
                out = env->NewByteArray(n);
                env->SetByteArrayRegion(out, 0, n, static_cast<const jbyte *>(sd_tensor_data(img)));
            } else {
                g_error = "unexpected image shape";
            }
        } else {
            g_error = "no image";
        }
    }
    if (!co || !io) g_error = "out of memory";
    {
        std::lock_guard<std::mutex> l(g_lock);
        g_ctx = nullptr;
    }
    sd_result_free(result);
    sd_ctx_free(ctx);
    sd_opt_free(co);
    sd_opt_free(io);
    return out;
}

}  // extern "C"
