#include <jni.h>
#include <android/log.h>
#include <cstring>
#include <cstdio>

#define TAG "OMEGA_NATIVE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_roblox_client_OmegaNative_run(JNIEnv* env, jclass clazz, jstring script) {
    const char* cstr = env->GetStringUTFChars(script, nullptr);
    if (!cstr) {
        return env->NewStringUTF("ERROR: null script");
    }
    size_t len = strlen(cstr);
    LOGI("Native bridge reached, script len=%zu", len);

    // Stage 1: только подтверждаем что мост работает.
    // Stage 2 (позже): здесь будет поиск Luau функций в libroblox.so
    // и вызов luau_load + lua_pcall.

    char buf[128];
    snprintf(buf, sizeof(buf), "Native OK, received %zu bytes", len);

    env->ReleaseStringUTFChars(script, cstr);
    return env->NewStringUTF(buf);
}
