#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
#include <fstream>
#include <sstream>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <fcntl.h>
#include <dlfcn.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "DroidShiftVM", __VA_ARGS__)

static std::string getNativeLibDir() {
    Dl_info info;
    if (dladdr((void*)getNativeLibDir, &info) && info.dli_fname) {
        std::string path(info.dli_fname);
        size_t pos = path.find_last_of('/');
        if (pos != std::string::npos) {
            return path.substr(0, pos);
        }
    }
    return "";
}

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

    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(window, &buffer, nullptr) == 0) {
        uint32_t* pixels = static_cast<uint32_t*>(buffer.bits);
        for (int y = 0; y < buffer.height; ++y) {
            for (int x = 0; x < buffer.stride; ++x) {
                pixels[y * buffer.stride + x] = 0xFF000000;
            }
        }
        ANativeWindow_unlockAndPost(window);
    }
    ANativeWindow_release(window);

("EXITED(" + std::to_string(WEXITSTATUS(status)) + ")");
return env->NewStringUTF(("PRoot PID=" + std::to_string(pid) + " [" + state + "]\n" + log_out).c_str());
}
