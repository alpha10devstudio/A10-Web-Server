#include <jni.h>
#include <android/log.h>

#include <arpa/inet.h>
#include <cerrno>
#include <csignal>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <netinet/in.h>
#include <string>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#include <vector>

#define LOG_TAG "A10NativeCore"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

std::vector<std::string> toStringVector(JNIEnv* env, jobjectArray array) {
    std::vector<std::string> out;
    if (array == nullptr) return out;
    jsize len = env->GetArrayLength(array);
    out.reserve(static_cast<size_t>(len));
    for (jsize i = 0; i < len; ++i) {
        auto jstr = static_cast<jstring>(env->GetObjectArrayElement(array, i));
        if (jstr != nullptr) {
            const char* chars = env->GetStringUTFChars(jstr, nullptr);
            if (chars != nullptr) {
                out.emplace_back(chars);
                env->ReleaseStringUTFChars(jstr, chars);
            }
            env->DeleteLocalRef(jstr);
        }
    }
    return out;
}

bool isPidZombie(int pid) {
    char procPath[64];
    std::snprintf(procPath, sizeof(procPath), "/proc/%d/stat", pid);
    FILE* f = std::fopen(procPath, "r");
    if (!f) {
        return false;
    }
    char buf[512];
    size_t n = std::fread(buf, 1, sizeof(buf) - 1, f);
    std::fclose(f);
    if (n == 0) return false;
    buf[n] = '\0';

    // Format: pid (comm) state ...
    const char* rparen = std::strrchr(buf, ')');
    if (rparen != nullptr && rparen[1] == ' ' && rparen[2] != '\0') {
        char state = rparen[2];
        return state == 'Z' || state == 'X';
    }
    return false;
}

std::string readFdToString(int fd) {
    std::string result;
    char buf[4096];
    ssize_t n;
    while ((n = read(fd, buf, sizeof(buf))) > 0) {
        result.append(buf, static_cast<size_t>(n));
    }
    return result;
}

} // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeSpawnDaemon(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jExecutable,
    jobjectArray jArgs,
    jobjectArray jEnvVars,
    jstring jWorkingDir,
    jstring jStdoutPath,
    jstring jStderrPath
) {
    if (jExecutable == nullptr) return -EINVAL;

    const char* execC = env->GetStringUTFChars(jExecutable, nullptr);
    const char* workDirC = jWorkingDir ? env->GetStringUTFChars(jWorkingDir, nullptr) : nullptr;
    const char* stdoutC = jStdoutPath ? env->GetStringUTFChars(jStdoutPath, nullptr) : nullptr;
    const char* stderrC = jStderrPath ? env->GetStringUTFChars(jStderrPath, nullptr) : nullptr;

    std::string executable(execC ? execC : "");
    std::string workingDir(workDirC ? workDirC : "");
    std::string stdoutPath(stdoutC ? stdoutC : "/dev/null");
    std::string stderrPath(stderrC ? stderrC : "/dev/null");

    if (execC) env->ReleaseStringUTFChars(jExecutable, execC);
    if (workDirC) env->ReleaseStringUTFChars(jWorkingDir, workDirC);
    if (stdoutC) env->ReleaseStringUTFChars(jStdoutPath, stdoutC);
    if (stderrC) env->ReleaseStringUTFChars(jStderrPath, stderrC);

    std::vector<std::string> args = toStringVector(env, jArgs);
    std::vector<std::string> envVars = toStringVector(env, jEnvVars);

    if (access(executable.c_str(), X_OK) != 0) {
        int err = errno;
        LOGE("Executable not accessible/executable: %s (errno=%d)", executable.c_str(), err);
        return -err;
    }

    int errPipe[2];
    if (pipe(errPipe) != 0) {
        return -errno;
    }
    fcntl(errPipe[0], F_SETFD, FD_CLOEXEC);
    fcntl(errPipe[1], F_SETFD, FD_CLOEXEC);

    pid_t pid = fork();
    if (pid < 0) {
        int err = errno;
        close(errPipe[0]);
        close(errPipe[1]);
        return -err;
    }

    if (pid == 0) {
        close(errPipe[0]);
        setsid();

        if (!workingDir.empty()) {
            if (chdir(workingDir.c_str()) != 0) {
                int err = errno;
                write(errPipe[1], &err, sizeof(err));
                _exit(126);
            }
        }

        int devNull = open("/dev/null", O_RDONLY);
        if (devNull >= 0) {
            dup2(devNull, STDIN_FILENO);
            if (devNull > STDERR_FILENO) close(devNull);
        }

        int outFd = open(stdoutPath.c_str(), O_WRONLY | O_CREAT | O_APPEND, 0644);
        if (outFd >= 0) {
            dup2(outFd, STDOUT_FILENO);
            if (outFd > STDERR_FILENO) close(outFd);
        }

        int errFd = open(stderrPath.c_str(), O_WRONLY | O_CREAT | O_APPEND, 0644);
        if (errFd >= 0) {
            dup2(errFd, STDERR_FILENO);
            if (errFd > STDERR_FILENO) close(errFd);
        }

        std::vector<char*> argvPtrs;
        argvPtrs.push_back(const_cast<char*>(executable.c_str()));
        for (auto& a : args) {
            argvPtrs.push_back(const_cast<char*>(a.c_str()));
        }
        argvPtrs.push_back(nullptr);

        if (!envVars.empty()) {
            std::vector<char*> envPtrs;
            envPtrs.reserve(envVars.size() + 1);
            for (auto& e : envVars) {
                envPtrs.push_back(const_cast<char*>(e.c_str()));
            }
            envPtrs.push_back(nullptr);
            execve(executable.c_str(), argvPtrs.data(), envPtrs.data());
        } else {
            execv(executable.c_str(), argvPtrs.data());
        }

        int err = errno;
        write(errPipe[1], &err, sizeof(err));
        _exit(127);
    }

    // Parent process
    close(errPipe[1]);
    int childErr = 0;
    ssize_t n = read(errPipe[0], &childErr, sizeof(childErr));
    close(errPipe[0]);

    if (n == sizeof(childErr) && childErr != 0) {
        int status = 0;
        waitpid(pid, &status, 0);
        return -childErr;
    }

    LOGI("Spawned daemon pid=%d executable=%s", static_cast<int>(pid), executable.c_str());
    return static_cast<jint>(pid);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeIsProcessAlive(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint pid
) {
    if (pid <= 0) return JNI_FALSE;

    // Reap if it happens to be our direct child that exited
    int status = 0;
    pid_t waited = waitpid(static_cast<pid_t>(pid), &status, WNOHANG);
    if (waited == static_cast<pid_t>(pid)) {
        return JNI_FALSE;
    }

    if (kill(static_cast<pid_t>(pid), 0) != 0) {
        return JNI_FALSE;
    }

    if (isPidZombie(static_cast<int>(pid))) {
        return JNI_FALSE;
    }

    return JNI_TRUE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeTerminateProcess(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint pid,
    jint timeoutMs
) {
    if (pid <= 0) return -EINVAL;

    if (kill(static_cast<pid_t>(pid), SIGTERM) != 0) {
        int err = errno;
        if (err == ESRCH) return 0;
        return -err;
    }

    const int stepMs = 50;
    int elapsed = 0;
    while (elapsed < timeoutMs) {
        int status = 0;
        pid_t w = waitpid(static_cast<pid_t>(pid), &status, WNOHANG);
        if (w == static_cast<pid_t>(pid)) {
            return 0;
        }
        if (kill(static_cast<pid_t>(pid), 0) != 0 && errno == ESRCH) {
            return 0;
        }
        if (isPidZombie(static_cast<int>(pid))) {
            return 0;
        }
        usleep(stepMs * 1000);
        elapsed += stepMs;
    }

    // Escalate to SIGKILL if graceful termination timed out
    kill(static_cast<pid_t>(pid), SIGKILL);
    int status = 0;
    waitpid(static_cast<pid_t>(pid), &status, WNOHANG);
    return 0;
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeExecSync(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jExecutable,
    jobjectArray jArgs,
    jobjectArray jEnvVars,
    jstring jWorkingDir
) {
    jclass resultCls = env->FindClass("com/alpha10/webserver/infrastructure/nativebridge/NativeExecResult");
    jmethodID ctor = env->GetMethodID(resultCls, "<init>", "(ILjava/lang/String;Ljava/lang/String;)V");

    if (jExecutable == nullptr) {
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF("Executable path is null");
        return env->NewObject(resultCls, ctor, -EINVAL, empty, errStr);
    }

    const char* execC = env->GetStringUTFChars(jExecutable, nullptr);
    const char* workDirC = jWorkingDir ? env->GetStringUTFChars(jWorkingDir, nullptr) : nullptr;
    std::string executable(execC ? execC : "");
    std::string workingDir(workDirC ? workDirC : "");
    if (execC) env->ReleaseStringUTFChars(jExecutable, execC);
    if (workDirC) env->ReleaseStringUTFChars(jWorkingDir, workDirC);

    std::vector<std::string> args = toStringVector(env, jArgs);
    std::vector<std::string> envVars = toStringVector(env, jEnvVars);

    if (access(executable.c_str(), X_OK) != 0) {
        int err = errno;
        std::string msg = std::string("Executable not found or not executable: ") + std::strerror(err);
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF(msg.c_str());
        return env->NewObject(resultCls, ctor, -err, empty, errStr);
    }

    int stdoutPipe[2];
    int stderrPipe[2];
    if (pipe(stdoutPipe) != 0 || pipe(stderrPipe) != 0) {
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF("Failed to create pipes");
        return env->NewObject(resultCls, ctor, -errno, empty, errStr);
    }

    pid_t pid = fork();
    if (pid < 0) {
        int err = errno;
        close(stdoutPipe[0]); close(stdoutPipe[1]);
        close(stderrPipe[0]); close(stderrPipe[1]);
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF(std::strerror(err));
        return env->NewObject(resultCls, ctor, -err, empty, errStr);
    }

    if (pid == 0) {
        close(stdoutPipe[0]);
        close(stderrPipe[0]);

        if (!workingDir.empty()) {
            chdir(workingDir.c_str());
        }

        int devNull = open("/dev/null", O_RDONLY);
        if (devNull >= 0) {
            dup2(devNull, STDIN_FILENO);
            if (devNull > STDERR_FILENO) close(devNull);
        }

        dup2(stdoutPipe[1], STDOUT_FILENO);
        dup2(stderrPipe[1], STDERR_FILENO);
        close(stdoutPipe[1]);
        close(stderrPipe[1]);

        std::vector<char*> argvPtrs;
        argvPtrs.push_back(const_cast<char*>(executable.c_str()));
        for (auto& a : args) {
            argvPtrs.push_back(const_cast<char*>(a.c_str()));
        }
        argvPtrs.push_back(nullptr);

        if (!envVars.empty()) {
            std::vector<char*> envPtrs;
            envPtrs.reserve(envVars.size() + 1);
            for (auto& e : envVars) {
                envPtrs.push_back(const_cast<char*>(e.c_str()));
            }
            envPtrs.push_back(nullptr);
            execve(executable.c_str(), argvPtrs.data(), envPtrs.data());
        } else {
            execv(executable.c_str(), argvPtrs.data());
        }
        _exit(127);
    }

    close(stdoutPipe[1]);
    close(stderrPipe[1]);

    std::string outStr = readFdToString(stdoutPipe[0]);
    std::string errStr = readFdToString(stderrPipe[0]);
    close(stdoutPipe[0]);
    close(stderrPipe[0]);

    int status = 0;
    waitpid(pid, &status, 0);
    int exitCode = WIFEXITED(status) ? WEXITSTATUS(status) : -1;

    jstring jOut = env->NewStringUTF(outStr.c_str());
    jstring jErr = env->NewStringUTF(errStr.c_str());
    return env->NewObject(resultCls, ctor, exitCode, jOut, jErr);
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeExecWithIo(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jExecutable,
    jobjectArray jArgs,
    jobjectArray jEnvVars,
    jstring jWorkingDir,
    jstring jStdinFilePath,
    jstring jStdoutFilePath
) {
    jclass resultCls = env->FindClass("com/alpha10/webserver/infrastructure/nativebridge/NativeExecResult");
    jmethodID ctor = env->GetMethodID(resultCls, "<init>", "(ILjava/lang/String;Ljava/lang/String;)V");

    if (jExecutable == nullptr) {
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF("Executable path is null");
        return env->NewObject(resultCls, ctor, -EINVAL, empty, errStr);
    }

    const char* execC = env->GetStringUTFChars(jExecutable, nullptr);
    const char* workDirC = jWorkingDir ? env->GetStringUTFChars(jWorkingDir, nullptr) : nullptr;
    const char* stdinC = jStdinFilePath ? env->GetStringUTFChars(jStdinFilePath, nullptr) : nullptr;
    const char* stdoutC = jStdoutFilePath ? env->GetStringUTFChars(jStdoutFilePath, nullptr) : nullptr;

    std::string executable(execC ? execC : "");
    std::string workingDir(workDirC ? workDirC : "");
    std::string stdinPath(stdinC ? stdinC : "");
    std::string stdoutPath(stdoutC ? stdoutC : "");

    if (execC) env->ReleaseStringUTFChars(jExecutable, execC);
    if (workDirC) env->ReleaseStringUTFChars(jWorkingDir, workDirC);
    if (stdinC) env->ReleaseStringUTFChars(jStdinFilePath, stdinC);
    if (stdoutC) env->ReleaseStringUTFChars(jStdoutFilePath, stdoutC);

    std::vector<std::string> args = toStringVector(env, jArgs);
    std::vector<std::string> envVars = toStringVector(env, jEnvVars);

    if (access(executable.c_str(), X_OK) != 0) {
        int err = errno;
        std::string msg = std::string("Executable not found or not executable: ") + std::strerror(err);
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF(msg.c_str());
        return env->NewObject(resultCls, ctor, -err, empty, errStr);
    }

    int stdoutPipe[2];
    int stderrPipe[2];
    if (pipe(stdoutPipe) != 0 || pipe(stderrPipe) != 0) {
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF("Failed to create pipes");
        return env->NewObject(resultCls, ctor, -errno, empty, errStr);
    }

    pid_t pid = fork();
    if (pid < 0) {
        int err = errno;
        close(stdoutPipe[0]); close(stdoutPipe[1]);
        close(stderrPipe[0]); close(stderrPipe[1]);
        jstring empty = env->NewStringUTF("");
        jstring errStr = env->NewStringUTF(std::strerror(err));
        return env->NewObject(resultCls, ctor, -err, empty, errStr);
    }

    if (pid == 0) {
        close(stdoutPipe[0]);
        close(stderrPipe[0]);

        if (!workingDir.empty()) {
            chdir(workingDir.c_str());
        }

        int inFd = !stdinPath.empty() ? open(stdinPath.c_str(), O_RDONLY) : open("/dev/null", O_RDONLY);
        if (inFd >= 0) {
            dup2(inFd, STDIN_FILENO);
            if (inFd > STDERR_FILENO) close(inFd);
        }

        if (!stdoutPath.empty()) {
            int outFileFd = open(stdoutPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0600);
            if (outFileFd >= 0) {
                dup2(outFileFd, STDOUT_FILENO);
                if (outFileFd > STDERR_FILENO) close(outFileFd);
            }
            close(stdoutPipe[1]);
        } else {
            dup2(stdoutPipe[1], STDOUT_FILENO);
            close(stdoutPipe[1]);
        }

        dup2(stderrPipe[1], STDERR_FILENO);
        close(stderrPipe[1]);

        std::vector<char*> argvPtrs;
        argvPtrs.push_back(const_cast<char*>(executable.c_str()));
        for (auto& a : args) {
            argvPtrs.push_back(const_cast<char*>(a.c_str()));
        }
        argvPtrs.push_back(nullptr);

        if (!envVars.empty()) {
            std::vector<char*> envPtrs;
            envPtrs.reserve(envVars.size() + 1);
            for (auto& e : envVars) {
                envPtrs.push_back(const_cast<char*>(e.c_str()));
            }
            envPtrs.push_back(nullptr);
            execve(executable.c_str(), argvPtrs.data(), envPtrs.data());
        } else {
            execv(executable.c_str(), argvPtrs.data());
        }
        _exit(127);
    }

    close(stdoutPipe[1]);
    close(stderrPipe[1]);

    std::string outStr = stdoutPath.empty() ? readFdToString(stdoutPipe[0]) : "";
    std::string errStr = readFdToString(stderrPipe[0]);
    close(stdoutPipe[0]);
    close(stderrPipe[0]);

    int status = 0;
    waitpid(pid, &status, 0);
    int exitCode = WIFEXITED(status) ? WEXITSTATUS(status) : -1;

    jstring jOut = env->NewStringUTF(outStr.c_str());
    jstring jErr = env->NewStringUTF(errStr.c_str());
    return env->NewObject(resultCls, ctor, exitCode, jOut, jErr);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeChmod(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jint mode
) {
    if (jPath == nullptr) return -EINVAL;
    const char* pathC = env->GetStringUTFChars(jPath, nullptr);
    int rc = chmod(pathC, static_cast<mode_t>(mode));
    int err = errno;
    env->ReleaseStringUTFChars(jPath, pathC);
    return rc == 0 ? 0 : -err;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_alpha10_webserver_infrastructure_nativebridge_NativeProcessSupervisor_nativeIsPortAvailable(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jHost,
    jint port
) {
    if (port <= 0 || port > 65535) return JNI_FALSE;
    const char* hostC = jHost ? env->GetStringUTFChars(jHost, nullptr) : "127.0.0.1";

    int sock = socket(AF_INET, SOCK_STREAM, 0);
    if (sock < 0) {
        if (jHost) env->ReleaseStringUTFChars(jHost, hostC);
        return JNI_FALSE;
    }

    int opt = 1;
    setsockopt(sock, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));

    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(static_cast<uint16_t>(port));
    if (inet_pton(AF_INET, hostC, &addr.sin_addr) != 1) {
        addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    }

    if (jHost) env->ReleaseStringUTFChars(jHost, hostC);

    int rc = bind(sock, reinterpret_cast<sockaddr*>(&addr), sizeof(addr));
    close(sock);
    return rc == 0 ? JNI_TRUE : JNI_FALSE;
}
