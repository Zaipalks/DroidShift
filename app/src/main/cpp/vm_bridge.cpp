#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <fcntl.h>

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
        return env->NewStringUTF("ERR: Не удалось захватить ANativeWindow");
    }

    int width = ANativeWindow_getWidth(window);
    int height = ANativeWindow_getHeight(window);
    ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);

    // Отрисовываем бут-логотип контейнера в аппаратный буфер экрана
    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(window, &buffer, nullptr) == 0) {
        uint32_t* pixels = static_cast<uint32_t*>(buffer.bits);
        for (int y = 0; y < buffer.height; ++y) {
            for (int x = 0; x < buffer.stride; ++x) {
                bool isCenterBox = (x > width/2 - 120 && x < width/2 + 120 && y > height/2 - 120 && y < height/2 + 120);
                pixels[y * buffer.stride + x] = isCenterBox ? 0xFF10B981 : 0xFF090D16;
            }
        }
        ANativeWindow_unlockAndPost(window);
    }
    ANativeWindow_release(window);

    std::string init_bin = rootfs + "/system/bin/init";
    struct stat st{};
    if (stat(init_bin.c_str(), &st) != 0) {
        return env->NewStringUTF("ERR: /system/bin/init ещё не извлечён из system.img (EROFS). Подключаем распаковщик EROFS на следующем шаге.");
    }

    // Если /system/bin/init извлечен — форкаем изолированный процесс гостевой ОС
    pid_t pid = fork();
    if (pid == 0) {
        setenv("ANDROID_ROOT", (rootfs + "/system").c_str(), 1);
        setenv("ANDROID_DATA", (rootfs + "/data").c_str(), 1);
        execl(init_bin.c_str(), "init", "--second-stage", nullptr);
        _exit(1);
    }

    return env->NewStringUTF(("OK: Запущен процесс гостевой ОС (PID=" + std::to_string(pid) + ")").c_str());
}
