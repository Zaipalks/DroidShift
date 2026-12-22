#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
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

    std::string libDir = getNativeLibDir();
    std::string proot_bin = libDir + "/libproot.so";
    std::string loader_bin = libDir + "/libproot_loader.so";
    std::string tmp_dir = rootfs + "/tmp";
    std::string log_file = rootfs + "/boot.log";
    unlink(log_file.c_str());

    const char* dirs[] = {
        "/tmp", "/data", "/data/dalvik-cache", "/data/dalvik-cache/arm64",
        "/data/system", "/data/misc", "/data/user", "/data/user/0",
        "/data/data", "/data/oplus", "/data/oplus/multimedia", "/data/tombstones",
        "/dev", "/dev/pts", "/dev/shm", "/dev/__properties__",
        "/proc", "/sys", "/apex", "/linkerconfig", "/mnt", "/storage", "/metadata"
    };
    for (const char* d : dirs) {
        mkdir((rootfs + d).c_str(), 0777);
    }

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

        struct stat st{};
        if (stat(loader_bin.c_str(), &st) == 0) {
            setenv("PROOT_LOADER", loader_bin.c_str(), 1);
        }

        setenv("ANDROID_ROOT", "/system", 1);
        setenv("ANDROID_DATA", "/data", 1);
        setenv("PATH", "/system/bin:/system/xbin:/vendor/bin:/vendor/bin/hw:/apex/com.android.runtime/bin:/apex/com.android.art/bin", 1);

        if (stat(proot_bin.c_str(), &st) == 0) {
            execl(proot_bin.c_str(),
                  "proot",
                  "-0",
                  "-r", rootfs.c_str(),
                  "-b", "/dev/null",
                  "-b", "/dev/zero",
                  "-b", "/dev/urandom",
                  "-b", "/dev/random",
                  "-b", "/dev/ashmem",
                  "-b", "/dev/ptmx",
                  "-b", "/dev/pts",
                  "-b", "/proc",
                  "-b", "/sys",
                  "-w", "/",
                  "/system/bin/sh",
                  "-c",
                  "APEX_LIBS=$(for d in /apex/*/lib64; do [ -d \"$d\" ] && printf '%s:' \"$d\"; done); "
                  "export LD_LIBRARY_PATH=\"/system/lib64:/system_ext/lib64:/product/lib64:/vendor/lib64:/vendor/lib64/hw:${APEX_LIBS}\"; "
                  "{ echo '<?xml version=\"1.0\" encoding=\"utf-8\"?><apex-info-list>'; "
                  "  for d in /apex/*; do "
                  "    [ -d \"$d\" ] || continue; "
                  "    n=$(basename \"$d\"); "
                  "    echo \"  <apex-info moduleName=\\\"$n\\\" modulePath=\\\"$d\\\" preinstalledModulePath=\\\"/system/apex/$n.apex\\\" versionCode=\\\"1\\\" isFactory=\\\"true\\\" isActive=\\\"true\\\" />\"; "
                  "  done; "
                  "  echo '</apex-info-list>'; "
                  "} > /apex/apex-info-list.xml; "
                  "if [ -x /apex/com.android.runtime/bin/linkerconfig ]; then /apex/com.android.runtime/bin/linkerconfig --target /linkerconfig; fi; "
                  "echo '[1/3] Testing DalvikVM64:'; "
                  "/apex/com.android.art/bin/dalvikvm64 -showversion 2>&1 || true; "
                  "echo '[2/3] Testing app_process64 (Zygote):'; "
                  "/system/bin/app_process64 -Xzygote /system/bin --zygote --start-system-server 2>&1 || true; "
                  "echo '[3/3] Crash / Tombstone check:'; "
                  "ls -la /data/tombstones 2>/dev/null || true",
                  nullptr);
        }
        perror("exec proot failed");
        _exit(1);
    }

    return env->NewStringUTF(("PRoot PID=" + std::to_string(pid)).c_str());
}
