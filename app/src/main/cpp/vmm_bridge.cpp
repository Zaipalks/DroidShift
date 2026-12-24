#include <jni.h>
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
