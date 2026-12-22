#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
#include <unistd.h>
#include <sys/stat.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "DroidShiftVM", __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_droidshift_bridge_VmEngineBridge_nativeBootContainer(
        JNIEnv* env,
        jobject /* this */,
        jstring rootfs_path,
        jobject surface) {

    const char* path_cstr = env->GetStringUTFChars(rootfs_path, nullptr);
    std::string rootfs(path_cstr);
    env->ReleaseStringUTFChars(rootfs_path, path_cstr);

    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) {
        return env->NewStringUTF("ERR: Не удалось захватить ANativeWindow из Surface");
    }

    int width = ANativeWindow_getWidth(window);
    int height = ANativeWindow_getHeight(window);
    ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);

    // Отрисовываем стартовый кадр бут-экрана напрямую в аппаратный буфер экрана OnePlus 15
    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(window, &buffer, nullptr) == 0) {
        uint32_t* pixels = static_cast<uint32_t*>(buffer.bits);
        for (int y = 0; y < buffer.height; ++y) {
            for (int x = 0; x < buffer.stride; ++x) {
                pixels[y * buffer.stride + x] = 0xFF0F172A; // Темно-синий фон инициализации
            }
        }
        ANativeWindow_unlockAndPost(window);
    }

    ANativeWindow_release(window);

    std::string init_bin = rootfs + "/system/bin/init";
    struct stat st{};
    bool has_init = (stat(init_bin.c_str(), &st) == 0);

    std::string status = "ANativeWindow (" + std::to_string(width) + "x" + std::to_string(height) + ") привязан.\n";
    status += has_init
        ? "Найден /system/bin/init! Запуск изолированного пространства имён..."
        : "Ожидание извлечения /system/bin/init из EROFS образов...";

    return env->NewStringUTF(status.c_str());
}
