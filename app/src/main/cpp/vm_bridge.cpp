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

    std::string init_bin = rootfs + "/system/bin/init";
    std::string sh_bin = rootfs + "/system/bin/sh";
    std::string runtime_linker = rootfs + "/apex/com.android.runtime/bin/linker64";

    chmod(init_bin.c_str(), 0755);
    chmod(sh_bin.c_str(), 0755);
    chmod(runtime_linker.c_str(), 0755);

    // Восстанавливаем симлинки на linker64 внутри гостевой ФС
    std::string sys_linker = rootfs + "/system/bin/linker64";
    unlink(sys_linker.c_str());
    symlink("/apex/com.android.runtime/bin/linker64", sys_linker.c_str());

    std::string boot_dir = rootfs + "/system/bin/bootstrap";
    mkdir(boot_dir.c_str(), 0755);
    std::string boot_linker = boot_dir + "/linker64";
    unlink(boot_linker.c_str());
    symlink("/apex/com.android.runtime/bin/linker64", boot_linker.c_str());

    std::string libDir = getNativeLibDir();
    std::string proot_bin = libDir + "/libproot.so";
    std::string tmp_dir = rootfs + "/tmp";
    std::string log_file = rootfs + "/boot.log";
    unlink(log_file.c_str());

    mkdir(tmp_dir.c_str(), 0755);
    mkdir((rootfs + "/data").c_str(), 0755);
    mkdir((rootfs + "/dev").c_str(), 0755);
    mkdir((rootfs + "/proc").c_str(), 0755);
    mkdir((rootfs + "/sys").c_str(), 0755);
    mkdir((rootfs + "/apex").c_str(), 0755);

    std::string talloc_src = libDir + "/libtalloc.so";
    std::string talloc_dst = tmp_dir + "/libtalloc.so.2";
    unlink(talloc_dst.c_str());
    symlink(talloc_src.c_str(), talloc_dst.c_str());

    pid_t pid = fork();
    if (pid == 0) {
        int fd = open(log_file.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
        if (fd >= 0) {
            dup2(fd, STDOUT_FILENO);
            dup2(fd, STDERR_FILENO);
            close(fd);
        }

        std::string ld_path = tmp_dir + ":" + libDir;
        setenv("LD_LIBRARY_PATH", ld_path.c_str(), 1);
        setenv("PROOT_TMP_DIR", tmp_dir.c_str(), 1);
        setenv("PROOT_NO_SECCOMP", "1", 1);
        setenv("ANDROID_ROOT", "/system", 1);
        setenv("ANDROID_DATA", "/data", 1);
        setenv("PATH", "/system/bin:/system/xbin:/vendor/bin:/apex/com.android.runtime/bin", 1);

        struct stat st{};
        if (stat(proot_bin.c_str(), &st) == 0) {
            execl(proot_bin.c_str(),
                  "proot",
                  "-0",
                  "-r", rootfs.c_str(),
                  "-b", "/dev",
                  "-b", "/proc",
                  "-b", "/sys",
                  "-w", "/",
                  "/system/bin/sh",
                  "-c",
                  "ls -la /system/bin/init /system/bin/linker64 /apex/com.android.runtime/bin/linker64 && exec /system/bin/init --second-stage",
                  nullptr);
        }
        perror("exec proot failed");
        _exit(1);
    }

    sleep(2);
    int status = 0;
    pid_t res = waitpid(pid, &status, WNOHANG);
    std::ifstream ifs(log_file);
    std::stringstream ss;
    ss << ifs.rdbuf();
    std::string log_out = ss.str();
    if (log_out.size() > 500) log_out = log_out.substr(log_out.size() - 500);

    std::string state = (res == 0) ? "RUNNING" : ("EXITED(" + std::to_string(WEXITSTATUS(status)) + ")");
    return env->NewStringUTF(("PRoot PID=" + std::to_string(pid) + " [" + state + "]\nLog:\n" + log_out).c_str());
}
