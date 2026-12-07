#include <jni.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>
#include <android/log.h>
#include <vector>
#include <string>

#define LOG_TAG "ForgeLabPTY"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static int throwErrnoException(JNIEnv* env, const char* context) {
    char msg[256];
    snprintf(msg, sizeof(msg), "%s: %s (errno=%d)", context, strerror(errno), errno);
    LOGE("%s", msg);
    jclass exClass = env->FindClass("java/io/IOException");
    if (exClass != nullptr) {
        env->ThrowNew(exClass, msg);
    }
    return -1;
}

static std::vector<std::string> toStringVector(JNIEnv* env, jobjectArray arr) {
    std::vector<std::string> out;
    if (!arr) return out;
    jsize len = env->GetArrayLength(arr);
    out.reserve(len);
    for (jsize i = 0; i < len; ++i) {
        jstring jstr = (jstring)env->GetObjectArrayElement(arr, i);
        if (jstr) {
            const char* chars = env->GetStringUTFChars(jstr, nullptr);
            if (chars) {
                out.emplace_back(chars);
                env->ReleaseStringUTFChars(jstr, chars);
            }
            env->DeleteLocalRef(jstr);
        }
    }
    return out;
}

static void closeOpenFdsExceptStd() {
    DIR* dir = opendir("/proc/self/fd");
    if (!dir) {
        for (int fd = 3; fd < 1024; ++fd) {
            close(fd);
        }
        return;
    }
    int dirFd = dirfd(dir);
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        int fd = atoi(entry->d_name);
        if (fd > STDERR_FILENO && fd != dirFd) {
            close(fd);
        }
    }
    closedir(dir);
}

extern "C" {

/**
 * Allocates a POSIX pseudoterminal (PTY) via /dev/ptmx, forks a child process,
 * attaches the slave PTY as controlling terminal, chdirs to cwd, and executes
 * cmd with argv + envp.
 *
 * Returns jintArray { pid, ptmFd }.
 */
JNIEXPORT jintArray JNICALL
Java_com_forgelab_aiterminal_terminal_NativePtyBridge_createSubprocess(
        JNIEnv* env,
        jobject /* thiz */,
        jstring jCmd,
        jstring jCwd,
        jobjectArray jArgv,
        jobjectArray jEnvp,
        jint rows,
        jint cols) {
    const char* cmdChars = env->GetStringUTFChars(jCmd, nullptr);
    const char* cwdChars = env->GetStringUTFChars(jCwd, nullptr);
    std::string cmd = cmdChars ? cmdChars : "";
    std::string cwd = cwdChars ? cwdChars : "/";
    if (cmdChars) env->ReleaseStringUTFChars(jCmd, cmdChars);
    if (cwdChars) env->ReleaseStringUTFChars(jCwd, cwdChars);

    std::vector<std::string> argvStrings = toStringVector(env, jArgv);
    std::vector<std::string> envpStrings = toStringVector(env, jEnvp);

    int ptm = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (ptm < 0) {
        throwErrnoException(env, "open(/dev/ptmx) failed");
        return nullptr;
    }

    if (grantpt(ptm) != 0 || unlockpt(ptm) != 0) {
        close(ptm);
        throwErrnoException(env, "grantpt/unlockpt failed");
        return nullptr;
    }

    char ptsName[256] = {0};
    if (ptsname_r(ptm, ptsName, sizeof(ptsName)) != 0) {
        close(ptm);
        throwErrnoException(env, "ptsname_r failed");
        return nullptr;
    }

    struct termios tios;
    if (tcgetattr(ptm, &tios) == 0) {
        tios.c_iflag |= IUTF8;
        tios.c_iflag &= ~(IXOFF | IXANY);
        tios.c_lflag |= (ICANON | ECHO | ECHOE | ECHOK | ISIG | IEXTEN);
        tios.c_oflag |= (OPOST | ONLCR);
        tios.c_cc[VERASE] = 0x7f;
        tcsetattr(ptm, TCSANOW, &tios);
    }

    struct winsize sz;
    memset(&sz, 0, sizeof(sz));
    sz.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    sz.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    ioctl(ptm, TIOCSWINSZ, &sz);

    pid_t pid = fork();
    if (pid < 0) {
        close(ptm);
        throwErrnoException(env, "fork() failed");
        return nullptr;
    }

    if (pid == 0) {
        // Child process: detach signals, create new session, bind controlling TTY
        sigset_t signalsToUnblock;
        sigfillset(&signalsToUnblock);
        sigprocmask(SIG_UNBLOCK, &signalsToUnblock, nullptr);

        close(ptm);
        setsid();

        int pts = open(ptsName, O_RDWR);
        if (pts < 0) {
            _exit(126);
        }

        ioctl(pts, TIOCSCTTY, 0);
        dup2(pts, STDIN_FILENO);
        dup2(pts, STDOUT_FILENO);
        dup2(pts, STDERR_FILENO);
        if (pts > STDERR_FILENO) {
            close(pts);
        }

        closeOpenFdsExceptStd();

        if (!cwd.empty()) {
            if (chdir(cwd.c_str()) != 0) {
                // Non-fatal fallback handled by shell
            }
        }

        std::vector<char*> cArgv;
        cArgv.reserve(argvStrings.size() + 1);
        for (auto& s : argvStrings) {
            cArgv.push_back(const_cast<char*>(s.c_str()));
        }
        cArgv.push_back(nullptr);

        std::vector<char*> cEnvp;
        cEnvp.reserve(envpStrings.size() + 1);
        for (auto& s : envpStrings) {
            cEnvp.push_back(const_cast<char*>(s.c_str()));
        }
        cEnvp.push_back(nullptr);

        execve(cmd.c_str(), cArgv.data(), cEnvp.data());
        // If execve returns, try execvpe fallback
        _exit(errno == ENOENT ? 127 : 126);
    }

    // Parent process returns [pid, ptmFd]
    jintArray result = env->NewIntArray(2);
    if (!result) {
        close(ptm);
        return nullptr;
    }
    jint buf[2] = { static_cast<jint>(pid), static_cast<jint>(ptm) };
    env->SetIntArrayRegion(result, 0, 2, buf);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_forgelab_aiterminal_terminal_NativePtyBridge_setPtyWindowSize(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint fd,
        jint rows,
        jint cols) {
    if (fd < 0) return -1;
    struct winsize sz;
    memset(&sz, 0, sizeof(sz));
    sz.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    sz.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    return ioctl(fd, TIOCSWINSZ, &sz);
}

JNIEXPORT jint JNICALL
Java_com_forgelab_aiterminal_terminal_NativePtyBridge_waitFor(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint pid) {
    if (pid <= 0) return -1;
    int status = 0;
    pid_t res;
    do {
        res = waitpid(static_cast<pid_t>(pid), &status, 0);
    } while (res == -1 && errno == EINTR);

    if (res == -1) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_forgelab_aiterminal_terminal_NativePtyBridge_sendSignal(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint pid,
        jint signalNumber) {
    if (pid <= 0) return -1;
    // Send to process group first so child pipelines receive SIGINT/SIGTERM/SIGTSTP
    int pgRes = kill(-static_cast<pid_t>(pid), static_cast<int>(signalNumber));
    if (pgRes == 0) return 0;
    return kill(static_cast<pid_t>(pid), static_cast<int>(signalNumber));
}

} // extern "C"
