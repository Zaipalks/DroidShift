#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <string>
#include <unistd.h>
#include <fcntl.h>
#include <sys/utsname.h>
#include <cerrno>

extern "C" JNIEXPORT jstring JNICALL
Java_com_droidshift_bridge_VmEngineBridge_nativeProbeHypervisor(
        JNIEnv* env,
        jobject /* thiz */) {
    struct utsname uts{};
    uname(&uts);

    int kvm_fd = open("/dev/kvm", O_RDWR | O_CLOEXEC);
    int kvm_errno = errno;
    bool kvm_ok = (kvm_fd >= 0);
    if (kvm_fd >= 0) close(kvm_fd);

    bool vhost_ok = (access("/dev/vhost-vsock", R_OK | W_OK) == 0);

    std::string report = "KERNEL=" + std::string(uts.release) +
                         " | KVM=" + (kvm_ok ? "READY" : ("UNAVAILABLE(errno=" + std::to_string(kvm_errno) + ")")) +
                         " | VHOST_VSOCK=" + (vhost_ok ? "OK" : "NO");
    return env->NewStringUTF(report.c_str());
}


extern "C" JNIEXPORT jboolean JNICALL
Java_com_droidshift_bridge_VmEngineBridge_nativeDrawVmPlaceholderFrame(
        JNIEnv* env,
        jobject /* thiz */,
        jobject surface,
        jstring status_jstr) {
    if (!surface) return JNI_FALSE;
    ANativeWindow* win = ANativeWindow_fromSurface(env, surface);
    if (!win) return JNI_FALSE;

    ANativeWindow_Buffer buf{};
    if (ANativeWindow_lock(win, &buf, nullptr) != 0) {
        ANativeWindow_release(win);
        return JNI_FALSE;
    }

    const char* status = status_jstr ? env->GetStringUTFChars(status_jstr, nullptr) : "TCG";
    uint32_t* pixels = static_cast<uint32_t*>(buf.bits);
    int stride = buf.stride;
    int w = buf.width;
    int h = buf.height;

    uint32_t bg = 0xFF0D1117;      // тёмный фон окна VM
    uint32_t grid = 0xFF1F2937;    // сетка
    uint32_t bar = 0xFF2563EB;     // акцентная полоса TCG/fallback
    uint32_t warn = 0xFFD97706;    // индикатор отсутствия KVM

    for (int y = 0; y < h; ++y) {
        uint32_t* row = pixels + y * stride;
        for (int x = 0; x < w; ++x) {
            uint32_t color = bg;
            if (y < 96) {
                color = (x < w / 3) ? warn : bar;
            } else if ((x % 128 == 0) || (y % 128 == 0)) {
                color = grid;
            }
            row[x] = color;
        }
    }

    if (status && status_jstr) {
        env->ReleaseStringUTFChars(status_jstr, status);
    }

    ANativeWindow_unlockAndPost(win);
    ANativeWindow_release(win);
    return JNI_TRUE;
}
