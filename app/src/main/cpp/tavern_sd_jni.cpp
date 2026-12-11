#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <deque>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "stable-diffusion.h"
#include "ggml-backend.h"

#define LOG_TAG "TavernSD"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_ctx_mutex;
sd_ctx_t* g_ctx = nullptr;
std::string g_loaded_key;
std::atomic<bool> g_log_initialized{false};

std::mutex g_log_mutex;
std::deque<std::string> g_recent_logs;
std::string g_last_error_log;
constexpr size_t kMaxRecentLogs = 40;

struct ProgressBridge {
    JNIEnv* env = nullptr;
    jobject callback = nullptr;
    jmethodID on_progress = nullptr;
};

void record_log_line(enum sd_log_level_t level, const char* text) {
    if (!text) return;
    std::string line(text);
    while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) {
        line.pop_back();
    }
    if (line.empty()) return;

    const char* prefix = "[I] ";
    if (level == SD_LOG_WARN) prefix = "[W] ";
    else if (level == SD_LOG_ERROR) prefix = "[E] ";
    else if (level == SD_LOG_DEBUG || level == SD_LOG_VERBOSE) prefix = "[D] ";

    std::lock_guard<std::mutex> lock(g_log_mutex);
    if (g_recent_logs.size() >= kMaxRecentLogs) {
        g_recent_logs.pop_front();
    }
    g_recent_logs.push_back(std::string(prefix) + line);
    if (level == SD_LOG_ERROR) {
        g_last_error_log = line;
    }
}

void clear_last_error_log() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    g_last_error_log.clear();
}

std::string get_last_error_log() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    return g_last_error_log;
}

void sd_android_log_cb(enum sd_log_level_t level, const char* text, void* /*data*/) {
    if (!text) return;
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case SD_LOG_DEBUG:   prio = ANDROID_LOG_DEBUG; break;
        case SD_LOG_VERBOSE: prio = ANDROID_LOG_VERBOSE; break;
        case SD_LOG_INFO:    prio = ANDROID_LOG_INFO; break;
        case SD_LOG_WARN:    prio = ANDROID_LOG_WARN; break;
        case SD_LOG_ERROR:   prio = ANDROID_LOG_ERROR; break;
    }
    __android_log_print(prio, LOG_TAG, "%s", text);
    if (level >= SD_LOG_INFO) {
        record_log_line(level, text);
    }
}

void ensure_logging() {
    bool expected = false;
    if (g_log_initialized.compare_exchange_strong(expected, true)) {
        sd_set_log_callback(sd_android_log_cb, nullptr, false);
    }
}

std::string jstr_to_std(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* chars = env->GetStringUTFChars(s, nullptr);
    if (!chars) return "";
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

void sd_jni_progress_cb(const sd_generation_progress_t* progress, void* userdata) {
    if (!progress || !userdata) return;
    auto* bridge = static_cast<ProgressBridge*>(userdata);
    if (!bridge->env || !bridge->callback || !bridge->on_progress) return;

    const char* stage_c = progress->stage ? progress->stage : "working";
    const char* detail_c = progress->detail ? progress->detail : "";
    jstring jstage = bridge->env->NewStringUTF(stage_c);
    jstring jdetail = bridge->env->NewStringUTF(detail_c);
    bridge->env->CallVoidMethod(
        bridge->callback,
        bridge->on_progress,
        jstage,
        jdetail,
        static_cast<jint>(progress->completed),
        static_cast<jint>(progress->total)
    );
    if (bridge->env->ExceptionCheck()) {
        bridge->env->ExceptionClear();
    }
    if (jstage) bridge->env->DeleteLocalRef(jstage);
    if (jdetail) bridge->env->DeleteLocalRef(jdetail);
}

bool set_non_empty_str(sd_opt_t* opt, const char* key, const std::string& val, std::string& err) {
    if (val.empty()) return true;
    sd_status_t st = sd_opt_set_string(opt, key, val.c_str());
    if (st != SD_STATUS_OK) {
        const char* e = sd_get_last_error();
        err = std::string("Option ") + key + "='" + val + "' failed: " + (e ? e : "error");
        return false;
    }
    return true;
}

std::string find_vulkan_device_name() {
    static std::once_flag backends_once;
    std::call_once(backends_once, []() { ggml_backend_load_all(); });
    size_t n = ggml_backend_dev_count();
    for (size_t i = 0; i < n; ++i) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        if (!dev) continue;
        const char* name = ggml_backend_dev_name(dev);
        if (name && std::strncmp(name, "Vulkan", 6) == 0) {
            return std::string(name);
        }
    }
    return "";
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeDetectHardware(
    JNIEnv* env,
    jobject /*thiz*/
) {
    ensure_logging();
    static std::once_flag backends_once;
    std::call_once(backends_once, []() { ggml_backend_load_all(); });

    std::ostringstream ss;
    size_t count = ggml_backend_dev_count();
    bool has_vulkan = false;
    std::string gpu_desc;
    std::string vk_name;
    for (size_t i = 0; i < count; ++i) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        if (!dev) continue;
        const char* name = ggml_backend_dev_name(dev);
        const char* desc = ggml_backend_dev_description(dev);
        if (name && std::strncmp(name, "Vulkan", 6) == 0) {
            has_vulkan = true;
            if (vk_name.empty()) {
                vk_name = name;
                gpu_desc = desc ? desc : name;
            }
        }
        LOGI("Detected GGML device #%zu: %s (%s)", i, name ? name : "?", desc ? desc : "?");
    }

    ss << (has_vulkan ? "1" : "0") << "|" << vk_name << "|" << gpu_desc << "|" << count;
    return env->NewStringUTF(ss.str().c_str());
}

JNIEXPORT jstring JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeGetLastLogs(
    JNIEnv* env,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    std::ostringstream ss;
    for (const auto& line : g_recent_logs) {
        ss << line << "\n";
    }
    return env->NewStringUTF(ss.str().c_str());
}

JNIEXPORT jstring JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeLoadModel(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jModelPath,
    jstring jDiffusionPath,
    jstring jVaePath,
    jstring jClipLPath,
    jstring jT5xxlPath,
    jstring jLlmPath,
    jstring jBackendMode,
    jint nThreads,
    jboolean flashAttn,
    jboolean offloadParamsToCpu,
    jboolean keepClipOnCpu,
    jboolean enableMmap,
    jboolean lowMemoryMode,
    jfloat maxRamGib,
    jfloat maxVramGib
) {
    ensure_logging();
    clear_last_error_log();

    const std::string modelPath = jstr_to_std(env, jModelPath);
    const std::string diffusionPath = jstr_to_std(env, jDiffusionPath);
    const std::string vaePath = jstr_to_std(env, jVaePath);
    const std::string clipLPath = jstr_to_std(env, jClipLPath);
    const std::string t5xxlPath = jstr_to_std(env, jT5xxlPath);
    const std::string llmPath = jstr_to_std(env, jLlmPath);
    const std::string backendMode = jstr_to_std(env, jBackendMode);

    char ramBuf[32] = {0};
    char vramBuf[32] = {0};
    if (maxRamGib > 0.5f) {
        std::snprintf(ramBuf, sizeof(ramBuf), "%.2f", static_cast<double>(maxRamGib));
    }
    if (maxVramGib > 0.5f) {
        std::snprintf(vramBuf, sizeof(vramBuf), "%.2f", static_cast<double>(maxVramGib));
    }

    std::ostringstream keySs;
    keySs << modelPath << "|" << diffusionPath << "|" << vaePath << "|" << clipLPath << "|"
          << t5xxlPath << "|" << llmPath << "|" << backendMode << "|" << nThreads << "|"
          << (flashAttn ? 1 : 0) << "|" << (offloadParamsToCpu ? 1 : 0) << "|"
          << (keepClipOnCpu ? 1 : 0) << "|" << (enableMmap ? 1 : 0) << "|"
          << (lowMemoryMode ? 1 : 0) << "|" << ramBuf << "|" << vramBuf;
    const std::string configKey = keySs.str();

    std::lock_guard<std::mutex> lock(g_ctx_mutex);
    if (g_ctx != nullptr && g_loaded_key == configKey) {
        return env->NewStringUTF("OK");
    }

    if (g_ctx != nullptr) {
        sd_ctx_free(g_ctx);
        g_ctx = nullptr;
        g_loaded_key.clear();
    }

    sd_ctx_opt_t* opt = sd_ctx_opt_create();
    if (!opt) {
        return env->NewStringUTF("ERR:Out of memory allocating SD context options");
    }

    std::string err;
    bool ok = true;
    ok = ok && set_non_empty_str(opt, "model_path", modelPath, err);
    ok = ok && set_non_empty_str(opt, "diffusion_model_path", diffusionPath, err);
    ok = ok && set_non_empty_str(opt, "vae_path", vaePath, err);
    ok = ok && set_non_empty_str(opt, "clip_l_path", clipLPath, err);
    ok = ok && set_non_empty_str(opt, "t5xxl_path", t5xxlPath, err);
    ok = ok && set_non_empty_str(opt, "llm_path", llmPath, err);

    if (ok && nThreads > 0) {
        sd_opt_set_int(opt, "n_threads", static_cast<int64_t>(nThreads));
    }
    if (ok) {
        sd_opt_set_bool(opt, "enable_mmap", enableMmap == JNI_TRUE);
        sd_opt_set_bool(opt, "auto_fit", true);
        if (flashAttn == JNI_TRUE) {
            sd_opt_set_bool(opt, "diffusion_flash_attn", true);
        }

        // Android unified-memory safety: sequential component execution, no overlapping prefetch,
        // no batched CFG double-buffer, and on-demand disk parameter streaming prevents Android lmkd OOM kills!
        if (lowMemoryMode == JNI_TRUE) {
            sd_opt_set_bool(opt, "run_once", true);
            sd_opt_set_bool(opt, "disable_prefetch", true);
            sd_opt_set_bool(opt, "batched_cfg", false);
            sd_opt_set_int(opt, "conditioning_cache_size", 0);
        }
        if (ramBuf[0] != '\0') {
            ok = ok && set_non_empty_str(opt, "max_ram", ramBuf, err);
        }
        if (vramBuf[0] != '\0') {
            ok = ok && set_non_empty_str(opt, "max_vram", vramBuf, err);
        }
    }

    // Backend selection: AUTO_VULKAN, VULKAN_GPU, CPU
    if (ok) {
        std::string vkDev = find_vulkan_device_name();
        if (backendMode == "CPU") {
            ok = ok && set_non_empty_str(opt, "backend", "CPU", err);
        } else if (backendMode == "VULKAN_GPU") {
            if (!vkDev.empty()) {
                std::string spec = vkDev;
                if (keepClipOnCpu == JNI_TRUE) {
                    spec += ",te=CPU";
                }
                ok = ok && set_non_empty_str(opt, "backend", spec, err);
            } else {
                ok = ok && set_non_empty_str(opt, "backend", "CPU", err);
            }
        } else {
            // AUTO: use Vulkan0 if available, keep text encoder on CPU if requested
            if (!vkDev.empty()) {
                std::string spec = vkDev;
                if (keepClipOnCpu == JNI_TRUE) {
                    spec += ",te=CPU";
                }
                ok = ok && set_non_empty_str(opt, "backend", spec, err);
            }
        }

        // Stream parameters from disk in low-memory mode (zero RAM double-buffering on Android UMA!)
        if (ok) {
            if (lowMemoryMode == JNI_TRUE) {
                ok = ok && set_non_empty_str(opt, "params_backend", "disk", err);
            } else if (offloadParamsToCpu == JNI_TRUE) {
                ok = ok && set_non_empty_str(opt, "params_backend", "CPU", err);
            }
        }
    }

    sd_ctx_t* new_ctx = nullptr;
    if (ok) {
        sd_status_t st = sd_ctx_create(opt, &new_ctx);
        if (st != SD_STATUS_OK || !new_ctx) {
            const char* e = sd_get_last_error();
            std::string logErr = get_last_error_log();
            err = std::string("Failed to create SD context: ") + (e && *e ? e : "unknown error");
            if (!logErr.empty() && err.find(logErr) == std::string::npos) {
                err += " | " + logErr;
            }
            ok = false;
        }
    }
    sd_opt_free(opt);

    if (!ok) {
        LOGE("%s", err.c_str());
        return env->NewStringUTF((std::string("ERR:") + err).c_str());
    }

    g_ctx = new_ctx;
    g_loaded_key = configKey;
    const char* ver = sd_get_model_version_name(g_ctx);
    LOGI("Loaded SD context (%s), backendMode=%s, lowMem=%d, maxRam=%s, maxVram=%s",
         ver ? ver : "Unknown", backendMode.c_str(), lowMemoryMode == JNI_TRUE ? 1 : 0, ramBuf, vramBuf);
    return env->NewStringUTF((std::string("OK:") + (ver ? ver : "Loaded")).c_str());
}

JNIEXPORT jbyteArray JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeGenerateRgb(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jPrompt,
    jstring jNegativePrompt,
    jint width,
    jint height,
    jint steps,
    jfloat cfgScale,
    jlong seed,
    jstring jSampleMethod,
    jstring jScheduler,
    jboolean vaeTiling,
    jobject jProgressCallback,
    jobjectArray jOutInfo
) {
    ensure_logging();
    clear_last_error_log();

    auto set_out_info = [&](const std::string& msg) {
        if (jOutInfo != nullptr && env->GetArrayLength(jOutInfo) > 0) {
            jstring js = env->NewStringUTF(msg.c_str());
            env->SetObjectArrayElement(jOutInfo, 0, js);
            if (js) env->DeleteLocalRef(js);
        }
    };

    std::lock_guard<std::mutex> lock(g_ctx_mutex);
    if (!g_ctx) {
        set_out_info("No local image model is loaded.");
        return nullptr;
    }

    const std::string prompt = jstr_to_std(env, jPrompt);
    const std::string negPrompt = jstr_to_std(env, jNegativePrompt);
    const std::string sampleMethod = jstr_to_std(env, jSampleMethod);
    const std::string scheduler = jstr_to_std(env, jScheduler);

    sd_cancel_generation(g_ctx, SD_CANCEL_RESET);

    ProgressBridge bridge;
    if (jProgressCallback != nullptr) {
        jclass cls = env->GetObjectClass(jProgressCallback);
        jmethodID mid = cls ? env->GetMethodID(cls, "onProgress", "(Ljava/lang/String;Ljava/lang/String;II)V") : nullptr;
        if (cls) env->DeleteLocalRef(cls);
        if (mid != nullptr) {
            bridge.env = env;
            bridge.callback = jProgressCallback;
            bridge.on_progress = mid;
            sd_progress_options_t prog_opt{};
            prog_opt.console_progress = false;
            prog_opt.preview.mode = "none";
            sd_ctx_set_progress_callback(g_ctx, sd_jni_progress_cb, &bridge, &prog_opt);
        }
    }

    sd_img_gen_opt_t* opt = sd_img_gen_opt_create();
    if (!opt) {
        sd_ctx_set_progress_callback(g_ctx, nullptr, nullptr, nullptr);
        set_out_info("Out of memory creating generation options");
        return nullptr;
    }

    sd_opt_set_string(opt, "prompt", prompt.c_str());
    if (!negPrompt.empty()) {
        sd_opt_set_string(opt, "negative_prompt", negPrompt.c_str());
    }
    sd_opt_set_int(opt, "width", width);
    sd_opt_set_int(opt, "height", height);
    sd_opt_set_int(opt, "sample.steps", steps);
    sd_opt_set_float(opt, "sample.guidance.txt_cfg", static_cast<double>(cfgScale));
    sd_opt_set_int(opt, "seed", static_cast<int64_t>(seed));
    sd_opt_set_int(opt, "batch_count", 1);
    if (!sampleMethod.empty() && sampleMethod != "auto") {
        if (sd_opt_set_string(opt, "sample.method", sampleMethod.c_str()) != SD_STATUS_OK) {
            LOGW("Unsupported sampler '%s', falling back to auto", sampleMethod.c_str());
        }
    }
    if (!scheduler.empty() && scheduler != "auto") {
        if (sd_opt_set_string(opt, "sample.scheduler", scheduler.c_str()) != SD_STATUS_OK) {
            LOGW("Unsupported scheduler '%s', falling back to auto", scheduler.c_str());
        }
    }
    if (vaeTiling == JNI_TRUE) {
        sd_opt_set_bool(opt, "vae_tiling.enabled", true);
    }

    sd_result_t* result = nullptr;
    sd_status_t st = sd_generate_image(g_ctx, opt, &result);
    sd_opt_free(opt);
    sd_ctx_set_progress_callback(g_ctx, nullptr, nullptr, nullptr);

    if (st == SD_STATUS_CANCELLED) {
        sd_result_free(result);
        set_out_info("CANCELLED");
        return nullptr;
    }
    if (st != SD_STATUS_OK || !result || sd_result_get_image_count(result) == 0) {
        const char* e = sd_get_last_error();
        std::string errMsg = (e && *e) ? std::string(e) : std::string("Image generation failed");
        std::string logErr = get_last_error_log();
        if (!logErr.empty() && errMsg.find(logErr) == std::string::npos) {
            errMsg += " (" + logErr + ")";
        }
        LOGE("sd_generate_image failed (status=%d): %s", static_cast<int>(st), errMsg.c_str());
        sd_result_free(result);
        set_out_info(errMsg);
        return nullptr;
    }

    const sd_tensor_t* img = sd_result_get_image(result, 0);
    if (!img || sd_tensor_rank(img) < 3) {
        sd_result_free(result);
        set_out_info("Invalid output image tensor");
        return nullptr;
    }

    int64_t ch = sd_tensor_dim(img, 0);
    int64_t outW = sd_tensor_dim(img, 1);
    int64_t outH = sd_tensor_dim(img, 2);
    size_t byteSize = sd_tensor_byte_size(img);
    const void* raw = sd_tensor_data(img);

    if (!raw || byteSize == 0) {
        sd_result_free(result);
        set_out_info("Empty output image buffer");
        return nullptr;
    }

    jbyteArray outArr = env->NewByteArray(static_cast<jsize>(byteSize));
    if (outArr) {
        env->SetByteArrayRegion(outArr, 0, static_cast<jsize>(byteSize), static_cast<const jbyte*>(raw));
        std::ostringstream info;
        info << outW << "x" << outH << "x" << ch;
        set_out_info(info.str());
    } else {
        set_out_info("Out of memory copying generated pixels");
    }

    sd_result_free(result);
    return outArr;
}

JNIEXPORT void JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeCancel(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    sd_ctx_t* ctx = g_ctx;
    if (ctx != nullptr) {
        sd_cancel_generation(ctx, SD_CANCEL_ALL);
    }
}

JNIEXPORT void JNICALL
Java_com_sillyandroid_tavern_imagegen_LocalImageNative_nativeUnloadModel(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_ctx_mutex);
    if (g_ctx != nullptr) {
        sd_ctx_free(g_ctx);
        g_ctx = nullptr;
        g_loaded_key.clear();
        LOGI("Unloaded SD context");
    }
}

} // extern "C"
