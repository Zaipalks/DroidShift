#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <fcntl.h>
#include <dlfcn.h>
#include <cerrno>
#include <cstring>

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
        "/dev", "/proc", "/sys", "/apex", "/linkerconfig", "/mnt", "/storage", "/metadata"
    };
    for (const char* d : dirs) {
        mkdir((rootfs + d).c_str(), 0777);
    }

    std::string talloc_src = libDir + "/libtalloc.so";
    std::string talloc_dst = tmp_dir + "/libtalloc.so.2";
    unlink(talloc_dst.c_str());
    symlink(talloc_src.c_str(), talloc_dst.c_str());

    {
        int pre_fd = open(log_file.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
        if (pre_fd >= 0) {
            dprintf(pre_fd, "[INIT] rootfs=%s libDir=%s proot=%s loader=%s\n",
                    rootfs.c_str(), libDir.c_str(), proot_bin.c_str(), loader_bin.c_str());
            close(pre_fd);
        }
    }

    pid_t pid = fork();
    if (pid == 0) {
        int fd = open(log_file.c_str(), O_WRONLY | O_CREAT | O_APPEND, 0644);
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
            dprintf(STDERR_FILENO, "[OK] PROOT_LOADER=%s (size=%lld)\n",
                    loader_bin.c_str(), (long long)st.st_size);
        } else {
            dprintf(STDERR_FILENO, "[WARN] loader missing: %s (errno=%d)\n",
                    loader_bin.c_str(), errno);
        }
        if (stat(proot_bin.c_str(), &st) != 0) {
            dprintf(STDERR_FILENO, "[ERR] proot missing: %s (%s, errno=%d)\n",
                    proot_bin.c_str(), strerror(errno), errno);
            _exit(127);
        }

        setenv("ANDROID_ROOT", "/system", 1);
        setenv("ANDROID_DATA", "/data", 1);
        setenv("PATH", "/system/bin:/system/xbin:/vendor/bin:/vendor/bin/hw:/apex/com.android.runtime/bin:/apex/com.android.art/bin", 1);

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
                  "echo '[1/3] DalvikVM64:'; "
                  "/apex/com.android.art/bin/dalvikvm64 -showversion 2>&1 || echo \"dalvikvm exit=$?\"; "
                  "echo '[2/3] Binderfs check:'; ls -ld /dev/binder* 2>&1; "
                  R"SH(echo '[3/3] Tombstones:'; ls -la /data/tombstones 2>&1; echo '[4/5] Props & binaries:'; for f in /system/build.prop /vendor/build.prop /product/etc/build.prop /system_ext/etc/build.prop /odm/etc/build.prop /system/bin/linker64 /system/bin/app_process64; do if [ -e "$f" ]; then echo "  OK: $f"; else echo "  MISS: $f"; fi; done; echo '[5/5] APEX & symlinks:'; ls -la /apex 2>&1 | head -n 20; echo "[DONE] rc=$?")SH",
                  nullptr);
        }
        dprintf(STDERR_FILENO, "[ERR] exec proot failed: %s (errno=%d)\n", strerror(errno), errno);
        _exit(127);
    }

    return env->NewStringUTF(("PRoot PID=" + std::to_string(pid)).c_str());
}
