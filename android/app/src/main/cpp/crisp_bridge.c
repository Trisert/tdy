// crisp_bridge: the small JNI line between Tdy (fork of Tdy) and CrispASR (Cohere Transcribe 2.0 Nano).
//
// Adapted from icemunk/cohere-nano-android bridge/crisp_bridge.c (MIT).
// Differences: binds to ly.anoma.hex.speech.CrispEngine, and adds nativeTranscribeShort
// so the Kotlin side can pass PCM signed 16-bit straight from AudioRecord; the
// samples are converted to float (-1..1) here.
//
// It links nothing from CrispASR: nativeLoad() dlopens the engine's libraries
// from a folder in dependency order (libcrisp_bridge.so is not needed), and a
// missing or broken library comes back as a sentence, not a crash.
#include <jni.h>
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifndef CRISP_BRIDGE_CLASS
#define CRISP_BRIDGE_CLASS "ly/anoma/hex/speech/CrispEngine"
#endif

typedef struct crispasr_session crispasr_session;
typedef struct crispasr_session_result crispasr_session_result;

typedef struct crispasr_session_request crispasr_session_request;
struct crispasr_session_request {
    int abi_version;
    int n_threads;
    int use_gpu;
    int verbosity;
    int flash_attn;
    int n_gpu_layers;
    int reserved[6];
};

static crispasr_session* (*p_open)(const char*, int);
static crispasr_session* (*p_open_params)(const char*, const char*, const struct crispasr_session_request*);
static void (*p_set_gpu_backend)(const char*);
static int (*p_save_cache)(const char*);
static crispasr_session_result* (*p_transcribe)(crispasr_session*, const float*, int, const char*);
static int (*p_n_segments)(crispasr_session_result*);
static const char* (*p_segment_text)(crispasr_session_result*, int);
static void (*p_result_free)(crispasr_session_result*);
static void (*p_close)(crispasr_session*);

// Dependencies first: each later library finds the earlier ones by soname. Vulkan must be loaded before
// libggml.so (its DT_NEEDED); libggml-vulkan.so is the patched persistent-pipeline-cache build.
static const char* LIBS[] = {
    "libomp.so", "libggml-base.so", "libggml-cpu.so", "libggml-vulkan.so", "libggml.so", "libcrispasr.so",
};

static jstring err(JNIEnv* env, const char* what, const char* detail) {
    char buf[512];
    snprintf(buf, sizeof buf, "%s%s%s", what, detail ? ": " : "", detail ? detail : "");
    return (*env)->NewStringUTF(env, buf);
}

// Null when the engine is ready; otherwise what went wrong.
static jstring nativeLoad(JNIEnv* env, jclass cls, jstring jdir) {
    if (p_open) return NULL;
    const char* dir = (*env)->GetStringUTFChars(env, jdir, NULL);
    void* engine = NULL;
    void* vk = NULL;
    for (size_t i = 0; i < sizeof LIBS / sizeof LIBS[0]; i++) {
        char path[1024];
        snprintf(path, sizeof path, "%s/%s", dir, LIBS[i]);
        void* h = dlopen(path, RTLD_NOW | RTLD_GLOBAL);
        if (!h) {
            jstring e = err(env, "Could not load the engine", dlerror());
            (*env)->ReleaseStringUTFChars(env, jdir, dir);
            return e;
        }
        if (strcmp(LIBS[i], "libggml-vulkan.so") == 0) vk = h;
        engine = h;
    }
    (*env)->ReleaseStringUTFChars(env, jdir, dir);
    p_open = dlsym(engine, "crispasr_session_open");
    p_open_params = dlsym(engine, "crispasr_session_open_with_params");
    p_set_gpu_backend = dlsym(engine, "crispasr_set_gpu_backend");
    p_transcribe = dlsym(engine, "crispasr_session_transcribe_lang");
    p_n_segments = dlsym(engine, "crispasr_session_result_n_segments");
    p_segment_text = dlsym(engine, "crispasr_session_result_segment_text");
    p_result_free = dlsym(engine, "crispasr_session_result_free");
    p_close = dlsym(engine, "crispasr_session_close");
    p_save_cache = vk ? dlsym(vk, "ggml_vk_save_pipeline_cache") : NULL;
    if (!p_open || !p_transcribe || !p_n_segments || !p_segment_text || !p_result_free || !p_close) {
        p_open = NULL;
        return err(env, "The engine library is missing a call the bridge needs", NULL);
    }
    return NULL;
}

// A session with the model loaded, or 0. use_gpu=1 tries Vulkan (skipping the first cold transcribe's
// pipeline compilation by loading the persistent cache at cache_path), falling back to CPU if the GPU
// session cannot open; use_gpu=0 is the plain CPU path. Settings are applied before the session opens.
static jlong nativeOpen(JNIEnv* env, jclass cls, jstring jmodel, jint threads, jint use_gpu, jstring jcache) {
    if (!p_open) return 0;
    const char* model = (*env)->GetStringUTFChars(env, jmodel, NULL);
    const char* cache = jcache ? (*env)->GetStringUTFChars(env, jcache, NULL) : NULL;
    crispasr_session_request params;
    memset(&params, 0, sizeof params);
    params.abi_version = 1;
    params.n_threads = threads;
    params.verbosity = 0;
    crispasr_session* s = NULL;
    if (use_gpu) {
        setenv("CRISPASR_COHERE_V2_KSTEP", "4", 1);
        setenv("CRISPASR_COHERE_V2_GQA_BROADCAST", "1", 1);
        setenv("CRISPASR_COHERE_V2_DIRECT_CONV", "1", 1);
        if (cache && *cache) setenv("GGML_VK_PIPELINE_CACHE", cache, 1);
        else unsetenv("GGML_VK_PIPELINE_CACHE");
        if (p_set_gpu_backend) p_set_gpu_backend("vulkan");
        params.use_gpu = 1;
        s = p_open_params ? p_open_params(model, NULL, &params) : p_open(model, threads);
        if (!s) {
            if (p_set_gpu_backend) p_set_gpu_backend("cpu");
            params.use_gpu = 0;
            s = p_open_params ? p_open_params(model, NULL, &params) : p_open(model, threads);
        }
    } else {
        unsetenv("GGML_VK_PIPELINE_CACHE");
        if (p_set_gpu_backend) p_set_gpu_backend("cpu");
        params.use_gpu = 0;
        s = p_open_params ? p_open_params(model, NULL, &params) : p_open(model, threads);
    }
    if (cache) (*env)->ReleaseStringUTFChars(env, jcache, cache);
    (*env)->ReleaseStringUTFChars(env, jmodel, model);
    return (jlong)(intptr_t)s;
}

// Flushes the Vulkan pipeline cache to path (WKB file); returns 0 on success, negative on error.
static jint nativeSaveCache(JNIEnv* env, jclass cls, jstring jpath) {
    if (!p_save_cache || !jpath) return -2;
    const char* path = (*env)->GetStringUTFChars(env, jpath, NULL);
    int rc = path ? p_save_cache(path) : -1;
    if (path) (*env)->ReleaseStringUTFChars(env, jpath, path);
    return (jint)rc;
}

// Reads a segment result into one trimmed string.
static jstring collect(JNIEnv* env, crispasr_session_result* r) {
    size_t cap = 256, len = 0;
    char* text = malloc(cap);
    if (!text) { p_result_free(r); return NULL; }
    text[0] = 0;
    int segments = p_n_segments(r);
    for (int i = 0; i < segments; i++) {
        const char* t = p_segment_text(r, i);
        if (!t) continue;
        size_t add = strlen(t);
        if (len + add + 1 > cap) {
            while (len + add + 1 > cap) cap *= 2;
            char* grown = realloc(text, cap);
            if (!grown) break;
            text = grown;
        }
        memcpy(text + len, t, add + 1);
        len += add;
    }
    p_result_free(r);
    jstring out = (*env)->NewStringUTF(env, text);
    free(text);
    return out;
}

// The text of 16 kHz mono signed 16-bit samples; converted to float here.
static jstring nativeTranscribeShort(JNIEnv* env, jclass cls, jlong handle, jshortArray jpcm, jstring jlang) {
    if (!p_transcribe || !handle) return NULL;
    jsize n = (*env)->GetArrayLength(env, jpcm);
    if (n <= 0) return NULL;
    jshort* samples = (*env)->GetShortArrayElements(env, jpcm, NULL);
    if (!samples) return NULL;
    float* pcm = malloc((size_t)n * sizeof(float));
    if (!pcm) { (*env)->ReleaseShortArrayElements(env, jpcm, samples, JNI_ABORT); return NULL; }
    for (jsize i = 0; i < n; i++) pcm[i] = samples[i] / 32768.0f;
    (*env)->ReleaseShortArrayElements(env, jpcm, samples, JNI_ABORT);
    const char* lang = (*env)->GetStringUTFChars(env, jlang, NULL);
    crispasr_session_result* r = p_transcribe((crispasr_session*)(intptr_t)handle, pcm, n, lang);
    (*env)->ReleaseStringUTFChars(env, jlang, lang);
    free(pcm);
    if (!r) return NULL;
    return collect(env, r);
}

static void nativeClose(JNIEnv* env, jclass cls, jlong handle) {
    if (p_close && handle) p_close((crispasr_session*)(intptr_t)handle);
}

// Must list exactly the native methods declared in CrispEngine.kt: RegisterNatives fails on a name or
// signature that is missing, and leaves a pending exception. Fail soft (clear it and return JNI_ERR)
// so CrispEngine.load() catches UnsatisfiedLinkError and dictation falls back to Whisper instead of crashing.
static const JNINativeMethod METHODS[] = {
    {"nativeLoad", "(Ljava/lang/String;)Ljava/lang/String;", (void*)nativeLoad},
    {"nativeOpen", "(Ljava/lang/String;IILjava/lang/String;)J", (void*)nativeOpen},
    {"nativeSaveCache", "(Ljava/lang/String;)I", (void*)nativeSaveCache},
    {"nativeTranscribeShort", "(J[SLjava/lang/String;)Ljava/lang/String;", (void*)nativeTranscribeShort},
    {"nativeClose", "(J)V", (void*)nativeClose},
};

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void* reserved) {
    JNIEnv* env;
    if ((*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass cls = (*env)->FindClass(env, CRISP_BRIDGE_CLASS);
    if (!cls) { if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env); return JNI_ERR; }
    if ((*env)->RegisterNatives(env, cls, METHODS, sizeof METHODS / sizeof METHODS[0]) != 0) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}
