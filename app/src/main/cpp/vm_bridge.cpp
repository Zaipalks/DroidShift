#include <jni.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <fcntl.h>
#include <dlfcn.h>
#include <libgen.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "DroidShiftVM", __VA_ARGS__)

static std::string getNativeLibDir() {
    Dl_info info;
if (!window) {
return env->NewStringUTF("ERR: Не удалось захватить ANativeWindow");
}
int width = ANativeWindow_getWidth(window);
int height = ANativeWindow_getHeight(window);
ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);
// Очищаем экран перед запуском гостевой системы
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
struct stat st{};
if (stat(init_bin.c_str(), &st) != 0) {
return env->NewStringUTF("ERR: /system/bin/init не найден после распаковки EROFS. Проверьте лог выше.");
}
std::string libDir = getNativeLibDir();
std::string proot_bin = libDir + "/libproot.so";
std::string tmp_dir = rootfs + "/tmp";
mkdir(tmp_dir.c_str(), 0755);
mkdir((rootfs + "/data").c_str(), 0755);
mkdir((rootfs + "/dev").c_str(), 0755);
mkdir((rootfs + "/proc").c_str(), 0755);
mkdir((rootfs + "/sys").c_str(), 0755);
pid_t pid = fork();
if (pid == 0) {
setenv("PROOT_TMP_DIR", tmp_dir.c_str(), 1);
setenv("PROOT_NO_SECCOMP", "1", 1);
setenv("ANDROID_ROOT", "/system", 1);
setenv("ANDROID_DATA", "/data", 1);
setenv("PATH", "/system/bin:/system/xbin:/vendor/bin", 1);
std::string bind_sys = rootfs + "/system:/system";
std::string bind_vnd = rootfs + "/vendor:/vendor";
std::string bind_prd = rootfs + "/product:/product";
std::string bind_ext = rootfs + "/system_ext:/system_ext";
std::string bind_odm = rootfs + "/odm:/odm";
std::string bind_dat = rootfs + "/data:/data";
if (stat(proot_bin.c_str(), &st) == 0) {
execl(proot_bin.c_str(),
"proot",
"-0",
"-r", rootfs.c_str(),
"-b", "/dev",
"-b", "/proc",
"-b", "/sys",
"-b", bind_sys.c_str(),
"-b", bind_vnd.c_str(),
"-b", bind_prd.c_str(),
"-b", bind_ext.c_str(),
"-b", bind_odm.c_str(),
"-b", bind_dat.c_str(),
"-w", "/",
"/system/bin/init",
"--second-stage",
nullptr);
} else {
execl(init_bin.c_str(), "init", "--second-stage", nullptr);
}
_exit(1);
}
return env->NewStringUTF(("OK: Контейнер запущен через PRoot (PID=" + std::to_string(pid) + ")").c_str());
}
