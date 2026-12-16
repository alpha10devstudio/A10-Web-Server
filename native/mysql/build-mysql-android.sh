#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
source "${SCRIPT_DIR}/VERSION"

WORK_DIR="${REPO_ROOT}/native/work/mysql-arm64"
SRC_DIR="${WORK_DIR}/src"
STAGE_DIR="${WORK_DIR}/stage"
HOST_BUILD_DIR="${WORK_DIR}/host-build"
TARGET_BUILD_DIR="${WORK_DIR}/target-build"
OUT_DIR="${REPO_ROOT}/native/out/arm64-v8a"
OUT_SHARE_DIR="${REPO_ROOT}/native/out/mysql-share"

mkdir -p "${WORK_DIR}" "${SRC_DIR}" "${STAGE_DIR}" "${OUT_DIR}" "${OUT_SHARE_DIR}/english"
BUILD_LOG="${WORK_DIR}/build.log"
: > "${BUILD_LOG}"

print_build_error_summary() {
  local component="$1"
  local log_file="$2"
  local exit_code="$3"
  python3 - "$component" "$log_file" "$exit_code" <<'PYEOF'
import os
import pathlib
import re
import sys

component, log_path, exit_code = sys.argv[1], pathlib.Path(sys.argv[2]), sys.argv[3]
lines = log_path.read_text(errors="replace").splitlines() if log_path.exists() else []

err_re = re.compile(
    r"(?:^|\s)(?:fatal\s+)?error:|"
    r"^CMake Error|"
    r"^CMake Generate step failed|"
    r"^Configuring incomplete, errors occurred!|"
    r"^configure:\s*error:|"
    r"^ld(?:\.lld)?:\s*error:|"
    r"undefined symbol:|"
    r"undefined reference to|"
    r"cannot find -l|"
    r"No rule to make target|"
    r"^FAILED:|"
    r"^ERROR:|"
    r"Traceback \(most recent call last\):|"
    r"^curl:\s*\(\d+\)",
    re.IGNORECASE,
)

hit_indices = [
    i for i, ln in enumerate(lines)
    if err_re.search(ln) and not re.search(r"write error:\s*Broken pipe", ln, re.IGNORECASE)
]
windows = []
for idx in hit_indices:
    start = max(0, idx - 4)
    end = min(len(lines), idx + 6)
    if windows and start <= windows[-1][1] + 1:
        windows[-1] = (windows[-1][0], max(windows[-1][1], end))
    else:
        windows.append((start, end))

selected = windows[:6] + (windows[-2:] if len(windows) > 8 else windows[6:])
first_err = lines[hit_indices[0]].strip() if hit_indices else (lines[-1].strip() if lines else f"Exited with code {exit_code}")

summary_lines = []
summary_lines.append("")
summary_lines.append("========================================================================")
summary_lines.append(f"[ERROR SUMMARY] {component} build failed (exit code: {exit_code})")
summary_lines.append(f"Primary error: {first_err}")
summary_lines.append("------------------------------------------------------------------------")
if selected:
    summary_lines.append("Key error blocks (root cause first):")
    for bi, (s, e) in enumerate(selected, 1):
        if bi > 1:
            summary_lines.append("------------------------------------------------------------------------")
        summary_lines.extend(lines[s:e])
    if len(windows) > len(selected):
        summary_lines.append(f"... ({len(windows) - len(selected)} additional error block(s) omitted; full log: {log_path})")
else:
    summary_lines.append("Last 40 lines of build output:")
    summary_lines.extend(lines[-40:])
summary_lines.append("========================================================================")

output = "\n".join(summary_lines)
sys.stderr.write(output + "\n")
sys.stderr.flush()

if os.environ.get("GITHUB_ACTIONS") == "true":
    clean_msg = re.sub(r"[\r\n]+", " ", first_err)[:400]
    clean_msg = clean_msg.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    sys.stderr.write(f"::error title={component} build failed (exit {exit_code})::{clean_msg}\n")
    sys.stderr.flush()

step_summary = os.environ.get("GITHUB_STEP_SUMMARY")
if step_summary:
    try:
        with open(step_summary, "a", encoding="utf-8") as fh:
            fh.write(f"### {component} Build Failed (exit code {exit_code})\n\n```text\n")
            fh.write("\n".join(summary_lines[4:-1]))
            fh.write("\n```\n\n")
    except OSError:
        pass
PYEOF
}

MAKE_SYNC_ARGS=()
if make --version 2>/dev/null | grep -qE "GNU Make [4-9]\."; then
  MAKE_SYNC_ARGS=(-- -Otarget)
fi

build_main() {
NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "${NDK_HOME}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_HOME="$(ls -d "${ANDROID_HOME}/ndk/"* 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -z "${NDK_HOME}" || ! -d "${NDK_HOME}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME / ANDROID_NDK_ROOT is not set." >&2
  exit 1
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
HOST_TAG="${HOST_OS}-x86_64"
TOOLCHAIN="${NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
TOOLCHAIN_CMAKE="${NDK_HOME}/build/cmake/android.toolchain.cmake"
if [[ ! -d "${TOOLCHAIN}" || ! -f "${TOOLCHAIN_CMAKE}" ]]; then
  echo "ERROR: Android NDK toolchain/CMake file not found under ${NDK_HOME}" >&2
  exit 1
fi

TARGET="aarch64-linux-android"
CC="${TOOLCHAIN}/bin/${TARGET}${ANDROID_API}-clang"
CXX="${TOOLCHAIN}/bin/${TARGET}${ANDROID_API}-clang++"
AR="${TOOLCHAIN}/bin/llvm-ar"
RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
STRIP="${TOOLCHAIN}/bin/llvm-strip"
READELF="${TOOLCHAIN}/bin/llvm-readelf"
CPUS="$(nproc 2>/dev/null || echo 4)"

for tool in "${CC}" "${CXX}" "${AR}" "${RANLIB}" "${STRIP}"; do
  if [[ ! -x "${tool}" ]]; then
    echo "ERROR: Required NDK tool missing or not executable: ${tool}" >&2
    exit 1
  fi
done

download_with_fallback() {
  local filename="$1"
  shift
  local dest="${SRC_DIR}/${filename}"
  if [[ -f "${dest}" ]]; then
    return 0
  fi
  for url in "$@"; do
    echo "Downloading ${filename} from ${url}..."
    if curl -fsSL --retry 3 --retry-delay 2 -L "${url}" -o "${dest}.part"; then
      mv "${dest}.part" "${dest}"
      return 0
    fi
    rm -f "${dest}.part"
  done
  echo "ERROR: Failed to download ${filename}" >&2
  exit 1
}

download_with_fallback "zlib-${ZLIB_VERSION}.tar.gz" \
  "https://github.com/madler/zlib/releases/download/v${ZLIB_VERSION}/zlib-${ZLIB_VERSION}.tar.gz" \
  "https://zlib.net/fossils/zlib-${ZLIB_VERSION}.tar.gz"

download_with_fallback "openssl-${OPENSSL_VERSION}.tar.gz" \
  "https://github.com/openssl/openssl/releases/download/openssl-${OPENSSL_VERSION}/openssl-${OPENSSL_VERSION}.tar.gz"

download_with_fallback "ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://ftp.gnu.org/pub/gnu/ncurses/ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://ftpmirror.gnu.org/ncurses/ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://invisible-mirror.net/archives/ncurses/ncurses-${NCURSES_VERSION}.tar.gz"

download_with_fallback "mysql-boost-${MYSQL_VERSION}.tar.gz" \
  "https://dev.mysql.com/get/Downloads/MySQL-8.0/mysql-boost-${MYSQL_VERSION}.tar.gz" \
  "https://cdn.mysql.com/Downloads/MySQL-8.0/mysql-boost-${MYSQL_VERSION}.tar.gz"

# 1. zlib (static)
if [[ ! -f "${STAGE_DIR}/lib/libz.a" ]]; then
  echo "=== Building zlib ${ZLIB_VERSION} ==="
  rm -rf "${WORK_DIR}/zlib-${ZLIB_VERSION}"
  tar -xzf "${SRC_DIR}/zlib-${ZLIB_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/zlib-${ZLIB_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure --prefix="${STAGE_DIR}" --static
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 2. OpenSSL (static)
if [[ ! -f "${STAGE_DIR}/lib/libssl.a" ]]; then
  echo "=== Building OpenSSL ${OPENSSL_VERSION} ==="
  rm -rf "${WORK_DIR}/openssl-${OPENSSL_VERSION}"
  tar -xzf "${SRC_DIR}/openssl-${OPENSSL_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/openssl-${OPENSSL_VERSION}" >/dev/null
  export ANDROID_NDK_ROOT="${NDK_HOME}"
  export PATH="${TOOLCHAIN}/bin:${PATH}"
  ./Configure android-arm64 \
    -D__ANDROID_API__="${ANDROID_API}" \
    --prefix="${STAGE_DIR}" \
    --libdir=lib \
    no-shared \
    no-tests \
    no-ui-console
  make -j"${CPUS}" build_libs
  make install_dev
  popd >/dev/null
fi

# 3. ncurses (static, for MySQL CLI bundled editline)
if [[ ! -f "${STAGE_DIR}/lib/libncurses.a" ]]; then
  echo "=== Building ncurses ${NCURSES_VERSION} ==="
  rm -rf "${WORK_DIR}/ncurses-${NCURSES_VERSION}"
  tar -xzf "${SRC_DIR}/ncurses-${NCURSES_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/ncurses-${NCURSES_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --without-shared \
      --with-normal \
      --without-cxx \
      --without-cxx-binding \
      --without-ada \
      --without-manpages \
      --without-progs \
      --without-tests \
      --without-debug \
      --disable-stripping \
      --disable-widec \
      --enable-overwrite \
      --enable-termcap
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi
if [[ ! -f "${STAGE_DIR}/lib/libncurses.a" && -f "${STAGE_DIR}/lib/libncursesw.a" ]]; then
  ln -sf libncursesw.a "${STAGE_DIR}/lib/libncurses.a"
fi
if [[ -f "${STAGE_DIR}/lib/libncurses.a" ]]; then
  ln -sf libncurses.a "${STAGE_DIR}/lib/libtinfo.a"
  ln -sf libncurses.a "${STAGE_DIR}/lib/libcurses.a"
fi

# 4. Extract MySQL 8.0 source (with bundled Boost)
MYSQL_SRC="${WORK_DIR}/mysql-${MYSQL_VERSION}"
rm -rf "${MYSQL_SRC}" "${HOST_BUILD_DIR}" "${TARGET_BUILD_DIR}"
echo "=== Extracting MySQL ${MYSQL_VERSION} ==="
tar -xzf "${SRC_DIR}/mysql-boost-${MYSQL_VERSION}.tar.gz" -C "${WORK_DIR}"

BOOST_DIR="$(find "${MYSQL_SRC}/boost" -maxdepth 1 -type d -name 'boost_*' -print -quit || true)"
if [[ -z "${BOOST_DIR}" || ! -d "${BOOST_DIR}" ]]; then
  BOOST_DIR="${MYSQL_SRC}/boost"
fi

# Patch CMake/source for Android NDK Bionic API 26 cross-compilation
MYSQL_SRC="${MYSQL_SRC}" python3 - <<'PYEOF'
import os
import pathlib

src = pathlib.Path(os.environ["MYSQL_SRC"])

# 1. Android platform rules (loaded after PROJECT() via cmake/os/${CMAKE_SYSTEM_NAME}.cmake)
os_cmake_dir = src / "cmake" / "os"
if os_cmake_dir.is_dir():
    (os_cmake_dir / "Android.cmake").write_text(
        "# Android NDK Bionic compatibility rules for A10 Web Server\n"
        "SET(LINUX 1)\n"
        "SET(SYSTEM_TYPE \"Linux\")\n"
        "IF(CMAKE_SYSTEM_PROCESSOR MATCHES \"aarch64\")\n"
        "  SET(LINUX_ARM 1)\n"
        "ENDIF()\n"
        "ADD_DEFINITIONS(-D_GNU_SOURCE -D_FILE_OFFSET_BITS=64 -DMYSQL_ANDROID_BUILD)\n"
        "SET(LIBPTHREAD \"\")\n"
        "SET(LIBRT \"\")\n"
        "SET(LIBCRYPT \"\")\n"
        "SET(LIBNSL \"\")\n"
        "SET(LIBRESOLV \"\")\n"
        "SET(LIBEXECINFO \"\")\n"
    )

# 2. Allow MYSQL_ADD_EXECUTABLE to resolve host codegen tools cleanly during cross-compilation
mae_path = src / "cmake" / "mysql_add_executable.cmake"
if mae_path.exists():
    mae = mae_path.read_text()
    hook = (
        "FUNCTION(MYSQL_ADD_EXECUTABLE target_arg)\n"
        "  IF(CMAKE_CROSSCOMPILING AND DEFINED A10_HOST_TOOL_${target_arg} AND EXISTS \"${A10_HOST_TOOL_${target_arg}}\")\n"
        "    IF(NOT TARGET ${target_arg})\n"
        "      ADD_EXECUTABLE(${target_arg} IMPORTED GLOBAL)\n"
        "      SET_TARGET_PROPERTIES(${target_arg} PROPERTIES IMPORTED_LOCATION \"${A10_HOST_TOOL_${target_arg}}\")\n"
        "    ENDIF()\n"
        "    RETURN()\n"
        "  ENDIF()\n"
    )
    if "A10_HOST_TOOL_" not in mae:
        assert "FUNCTION(MYSQL_ADD_EXECUTABLE target_arg)\n" in mae
        mae = mae.replace("FUNCTION(MYSQL_ADD_EXECUTABLE target_arg)\n", hook, 1)
        mae_path.write_text(mae)

# 3. Import host comp_err when CMAKE_CROSSCOMPILING skips building it in utilities/CMakeLists.txt
util_cmake = src / "utilities" / "CMakeLists.txt"
if util_cmake.exists():
    text = util_cmake.read_text()
    target_snippet = (
        "IF(NOT CMAKE_CROSSCOMPILING)\n"
        "  MYSQL_ADD_EXECUTABLE(comp_err\n"
        "    comp_err.cc\n"
        "    COMPONENT Test\n"
        "    LINK_LIBRARIES mysys\n"
        "    )\n"
        "ENDIF()"
    )
    if target_snippet in text and "A10_HOST_TOOL_comp_err" not in text:
        replacement = target_snippet + (
            "\nIF(CMAKE_CROSSCOMPILING AND DEFINED A10_HOST_TOOL_comp_err AND NOT TARGET comp_err)\n"
            "  ADD_EXECUTABLE(comp_err IMPORTED GLOBAL)\n"
            "  SET_TARGET_PROPERTIES(comp_err PROPERTIES IMPORTED_LOCATION \"${A10_HOST_TOOL_comp_err}\")\n"
            "ENDIF()"
        )
        util_cmake.write_text(text.replace(target_snippet, replacement, 1))

# 4. Guard TARGET_COMPILE_OPTIONS(gen_keyword_list PRIVATE ...) when imported
sql_cmake = src / "sql" / "CMakeLists.txt"
if sql_cmake.exists():
    text = sql_cmake.read_text()
    old = '  TARGET_COMPILE_OPTIONS(gen_keyword_list PRIVATE "-fno-lto")'
    if old in text and "NOT CMAKE_CROSSCOMPILING" not in text.split(old)[0].splitlines()[-1]:
        text = text.replace(
            old,
            '  IF(NOT CMAKE_CROSSCOMPILING)\n    TARGET_COMPILE_OPTIONS(gen_keyword_list PRIVATE "-fno-lto")\n  ENDIF()',
            1,
        )
        sql_cmake.write_text(text)

# 5. Use host protoc during cross-compile and link bundled protobuf statically on Android
pb_cmake = src / "cmake" / "protobuf.cmake"
if pb_cmake.exists():
    text = pb_cmake.read_text()
    old_protoc = '  SET(PROTOBUF_PROTOC_EXECUTABLE protoc CACHE INTERNAL "")'
    if old_protoc in text and "A10_HOST_TOOL_protoc" not in text:
        new_protoc = (
            '  IF(CMAKE_CROSSCOMPILING AND DEFINED A10_HOST_TOOL_protoc AND EXISTS "${A10_HOST_TOOL_protoc}")\n'
            '    SET(PROTOBUF_PROTOC_EXECUTABLE "${A10_HOST_TOOL_protoc}" CACHE INTERNAL "")\n'
            '  ELSE()\n'
            '    SET(PROTOBUF_PROTOC_EXECUTABLE protoc CACHE INTERNAL "")\n'
            '  ENDIF()'
        )
        pb_cmake.write_text(text.replace(old_protoc, new_protoc, 1))

pb_extra_cmake = src / "extra" / "protobuf" / "CMakeLists.txt"
if pb_extra_cmake.exists():
    text = pb_extra_cmake.read_text()
    old_shared = '    SET(protobuf_BUILD_SHARED_LIBS ON CACHE INTERNAL "")'
    if old_shared in text:
        pb_extra_cmake.write_text(
            text.replace(old_shared, '    SET(protobuf_BUILD_SHARED_LIBS OFF CACHE INTERNAL "")', 1)
        )

# 6. Support Android libc built-in DNS SRV resolver (no libresolv) and skip running libmysql_api_test
libmysql_cmake = src / "libmysql" / "CMakeLists.txt"
if libmysql_cmake.exists():
    text = libmysql_cmake.read_text()
    if "ELSEIF(FREEBSD)\n" in text and "ELSEIF(FREEBSD OR ANDROID)" not in text:
        text = text.replace("ELSEIF(FREEBSD)\n", "ELSEIF(FREEBSD OR ANDROID)\n", 1)
    marker = "# Verify that libmysql_api_test runs OK"
    end_marker = "MY_ADD_CUSTOM_TARGET(run_libmysql_api_test ALL\n  DEPENDS ${CMAKE_CURRENT_BINARY_DIR}/libmysql_api_test.out\n  )"
    if marker in text and end_marker in text and "IF(NOT CMAKE_CROSSCOMPILING)\n# Verify that libmysql_api_test" not in text:
        text = text.replace(marker, "IF(NOT CMAKE_CROSSCOMPILING)\n" + marker, 1)
        text = text.replace(end_marker, end_marker + "\nENDIF()", 1)
    libmysql_cmake.write_text(text)

dns_srv_cc = src / "libmysql" / "dns_srv.cc"
if dns_srv_cc.exists():
    text = dns_srv_cc.read_text()
    if "#ifdef LINUX_ALPINE" in text and "__ANDROID__" not in text:
        text = text.replace("#ifdef LINUX_ALPINE", "#if defined(LINUX_ALPINE) || defined(__ANDROID__)")
        dns_srv_cc.write_text(text)

# 7. Fix missing <ctype.h>/<unistd.h> and C++ uchar* my_read() call when HAVE_GETPASS is unset (Android Bionic)
getpass_cc = src / "sql-common" / "get_password.cc"
if getpass_cc.exists():
    text = getpass_cc.read_text()
    if "<ctype.h>" not in text and "<cctype>" not in text:
        text = text.replace('#include "m_ctype.h"\n', '#include "m_ctype.h"\n#include <ctype.h>\n#include <unistd.h>\n', 1)
    old_read = "if (my_read(fd, &tmp, 1, MYF(0)) != 1) break;"
    new_read = "if (my_read(fd, reinterpret_cast<uchar *>(&tmp), 1, MYF(0)) != 1) break;"
    if old_read in text:
        text = text.replace(old_read, new_read, 1)
    getpass_cc.write_text(text)

# 8. Android Bionic omits pthread_cancel(); guard my_thread_cancel cleanly
my_thread_cc = src / "mysys" / "my_thread.cc"
if my_thread_cc.exists():
    text = my_thread_cc.read_text()
    old_cancel = "  return pthread_cancel(thread->thread);"
    if old_cancel in text and "__ANDROID__" not in text:
        new_cancel = (
            "#ifdef __ANDROID__\n"
            "  (void)thread;\n"
            "  return ENOSYS;\n"
            "#else\n"
            "  return pthread_cancel(thread->thread);\n"
            "#endif"
        )
        my_thread_cc.write_text(text.replace(old_cancel, new_cancel, 1))

# 8b. Android Bionic <sys/types.h> defines uint and u_short, not ushort
my_inttypes_h = src / "include" / "my_inttypes.h"
if my_inttypes_h.exists():
    text = my_inttypes_h.read_text()
    target = "#if !defined(HAVE_ULONG) && !defined(MYSQL_ABI_CHECK)\n"
    if target in text and "HAVE_USHORT" not in text:
        patch = (
            "#if defined(__ANDROID__) && !defined(HAVE_USHORT) && !defined(MYSQL_ABI_CHECK)\n"
            "typedef unsigned short ushort;\n"
            "#endif\n"
        )
        my_inttypes_h.write_text(text.replace(target, patch + target, 1))

# 9. Bypass NDK CMAKE_FIND_ROOT_PATH_MODE_INCLUDE/LIBRARY=ONLY for bundled Boost and staged OpenSSL
boost_cmake = src / "cmake" / "boost.cmake"
if boost_cmake.exists():
    text = boost_cmake.read_text()
    if "NO_CMAKE_FIND_ROOT_PATH" not in text:
        text = text.replace("NO_DEFAULT_PATH", "NO_DEFAULT_PATH NO_CMAKE_FIND_ROOT_PATH")
        text = text.replace(
            "FIND_PATH(BOOST_INCLUDE_DIR\n  NAMES boost/version.hpp)",
            "FIND_PATH(BOOST_INCLUDE_DIR\n  NAMES boost/version.hpp\n  NO_CMAKE_FIND_ROOT_PATH)",
        )
        boost_cmake.write_text(text)

ssl_cmake = src / "cmake" / "ssl.cmake"
if ssl_cmake.exists():
    text = ssl_cmake.read_text()
    if "NO_CMAKE_FIND_ROOT_PATH" not in text:
        text = text.replace(
            "HINTS ${WITH_SSL_PATH}\n    )",
            "HINTS ${WITH_SSL_PATH}\n      NO_CMAKE_FIND_ROOT_PATH\n    )",
        )
        text = text.replace(
            "HINTS ${OPENSSL_ROOT_DIR}/include\n    )",
            "HINTS ${OPENSSL_ROOT_DIR}/include\n      NO_CMAKE_FIND_ROOT_PATH\n    )",
        )
        text = text.replace(
            "HINTS ${OPENSSL_ROOT_DIR}/lib ${OPENSSL_ROOT_DIR}/lib64)",
            "HINTS ${OPENSSL_ROOT_DIR}/lib ${OPENSSL_ROOT_DIR}/lib64 NO_CMAKE_FIND_ROOT_PATH)",
        )
        ssl_cmake.write_text(text)

# 10. Bypass cross-compile TRY_RUN in FIND_LIBEVENT_VERSION when using bundled libevent
libevent_cmake = src / "cmake" / "libevent.cmake"
if libevent_cmake.exists():
    text = libevent_cmake.read_text()
    marker = "FUNCTION(FIND_LIBEVENT_VERSION LIBEVENT_INCLUDE_DIRS)\n"
    if marker in text and "WITH_LIBEVENT STREQUAL \"bundled\"" not in text.split(marker, 1)[1].split("ENDFUNCTION", 1)[0]:
        guard = (
            marker
            + "  IF(CMAKE_CROSSCOMPILING AND WITH_LIBEVENT STREQUAL \"bundled\")\n"
            + "    SET(LIBEVENT_VERSION \"2.1.11\" CACHE INTERNAL \"\" FORCE)\n"
            + "    MESSAGE(STATUS \"LIBEVENT_VERSION (${WITH_LIBEVENT}) ${LIBEVENT_VERSION}\")\n"
            + "    MESSAGE(STATUS \"LIBEVENT_INCLUDE_DIRS ${LIBEVENT_INCLUDE_DIRS}\")\n"
            + "    MESSAGE(STATUS \"LIBEVENT_LIBRARIES ${LIBEVENT_LIBRARIES}\")\n"
            + "    RETURN()\n"
            + "  ENDIF()\n"
        )
        libevent_cmake.write_text(text.replace(marker, guard, 1))

# 11. Skip host/tirpc RPC lookup on Android (group_replication is disabled and Bionic omits rpc/rpc.h)
rpc_cmake = src / "cmake" / "rpc.cmake"
if rpc_cmake.exists():
    text = rpc_cmake.read_text()
    old_fn = "FUNCTION(MYSQL_CHECK_RPC)\n"
    if old_fn in text and "ANDROID" not in text.split(old_fn, 1)[1][:120]:
        guard = (
            old_fn
            + "  IF(ANDROID)\n"
            + "    SET(RPC_INCLUDE_DIRS \"\" PARENT_SCOPE)\n"
            + "    RETURN()\n"
            + "  ENDIF()\n"
        )
        rpc_cmake.write_text(text.replace(old_fn, guard, 1))

# 12. Clang 16+ (NDK r26) decouples AArch64 +aes from +crypto; vmull_p64 requires +aes
crc32_cc = src / "storage" / "innobase" / "ut" / "crc32.cc"
if crc32_cc.exists():
    text = crc32_cc.read_text()
    old_poly = 'MY_ATTRIBUTE((target("+crypto")))'
    old_flat = 'MY_ATTRIBUTE((target("+crc+crypto"), flatten))'
    new_poly = (
        "#ifdef __clang__\n"
        'MY_ATTRIBUTE((target("+crypto+aes")))\n'
        "#else\n"
        'MY_ATTRIBUTE((target("+crypto")))\n'
        "#endif"
    )
    new_flat = (
        "#ifdef __clang__\n"
        'MY_ATTRIBUTE((target("+crc+crypto+aes"), flatten))\n'
        "#else\n"
        'MY_ATTRIBUTE((target("+crc+crypto"), flatten))\n'
        "#endif"
    )
    if old_poly in text and 'target("+crypto+aes")' not in text:
        text = text.replace(old_poly, new_poly, 1)
    if old_flat in text and 'target("+crc+crypto+aes")' not in text:
        text = text.replace(old_flat, new_flat, 1)
    crc32_cc.write_text(text)

# 13. Android Bionic uses 32-bit UTF-32 wchar_t without defining __STDC_ISO_10646__; also ensure NBBY is defined for libedit vis.c
libedit_src = src / "extra" / "libedit" / "libedit-20221030-3.1" / "src"
chartype_h = libedit_src / "chartype.h"
if chartype_h.exists():
    text = chartype_h.read_text()
    old_guard = "\t!defined(__DragonFly__)\n"
    if old_guard in text and "!defined(__ANDROID__)" not in text:
        chartype_h.write_text(text.replace(old_guard, "\t!defined(__DragonFly__) && \\\n\t!defined(__ANDROID__)\n", 1))

libedit_sys_h = libedit_src / "sys.h"
if libedit_sys_h.exists():
    text = libedit_sys_h.read_text()
    marker = "#include <limits.h> // SIZE_MAX\n"
    if marker in text and "NBBY" not in text:
        libedit_sys_h.write_text(text.replace(marker, marker + "#if defined(__ANDROID__) && !defined(NBBY)\n#define NBBY CHAR_BIT\n#endif\n", 1))

libedit_rl_c = libedit_src / "readline.c"
if libedit_rl_c.exists():
    text = libedit_rl_c.read_text()
    old_pw = "username_completion_function(const char *text, int state)\n{\n\tstruct passwd *pass = NULL;"
    if old_pw in text and "#ifdef __ANDROID__" not in text.split(old_pw, 1)[1][:60]:
        new_pw = (
            "username_completion_function(const char *text, int state)\n"
            "{\n"
            "#ifdef __ANDROID__\n"
            "\t(void)text;\n"
            "\t(void)state;\n"
            "\treturn NULL;\n"
            "#else\n"
            "\tstruct passwd *pass = NULL;"
        )
        text = text.replace(old_pw, new_pw, 1)
        old_ret = "\treturn strdup(pass->pw_name);\n}"
        if old_ret in text:
            text = text.replace(old_ret, "\treturn strdup(pass->pw_name);\n#endif\n}", 1)
        libedit_rl_c.write_text(text)
PYEOF

# 5. Stage 1: Build host helper executables for cross-compilation
echo "=== Stage 1: Building MySQL host code-generation tools ==="
cmake -S "${MYSQL_SRC}" -B "${HOST_BUILD_DIR}" \
  -DCMAKE_BUILD_TYPE=Release \
  -DWITH_BOOST="${BOOST_DIR}" \
  -DFORCE_UNSUPPORTED_COMPILER=ON \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_ROUTER=OFF \
  -DWITH_MYSQLX=OFF \
  -DWITH_NDB=OFF \
  -DWITH_NDBCLUSTER_STORAGE_ENGINE=OFF \
  -DWITH_RAPID=OFF \
  -DWITH_AUTHENTICATION_LDAP=OFF \
  -DWITH_AUTHENTICATION_KERBEROS=OFF \
  -DWITH_AUTHENTICATION_FIDO=OFF \
  -DWITH_AUTHENTICATION_CLIENT_PLUGINS=OFF \
  -DWITH_NUMA=OFF

HOST_TOOLS=(
  comp_err
  comp_client_err
  comp_sql
  uca9dump
  gen_lex_hash
  gen_lex_token
  gen_keyword_list
  protoc
)

cmake --build "${HOST_BUILD_DIR}" --target "${HOST_TOOLS[@]}" -j"${CPUS}" "${MAKE_SYNC_ARGS[@]}"

# Record host tool paths in an initial CMake cache file for Stage 2
IMPORT_CMAKE="${HOST_BUILD_DIR}/a10_import_executables.cmake"
cat > "${IMPORT_CMAKE}" <<EOF
# Auto-generated host tool paths for MySQL 8.0 Android cross-compile
EOF
for tool in "${HOST_TOOLS[@]}"; do
  TOOL_BIN="$(find "${HOST_BUILD_DIR}/runtime_output_directory" "${HOST_BUILD_DIR}/bin" "${HOST_BUILD_DIR}" -maxdepth 5 \( -type f -o -type l \) -name "${tool}" -executable -print -quit 2>/dev/null || true)"
  if [[ -z "${TOOL_BIN}" ]]; then
    echo "ERROR: Required host codegen tool '${tool}' was not produced under ${HOST_BUILD_DIR}" >&2
    exit 1
  fi
  TOOL_BIN="$(readlink -f "${TOOL_BIN}")"
  echo "SET(A10_HOST_TOOL_${tool} \"${TOOL_BIN}\" CACHE FILEPATH \"Host ${tool} binary\")" >> "${IMPORT_CMAKE}"
done

# 6. Stage 2: Cross-compile MySQL server, client & mysqldump for Android arm64-v8a
echo "=== Stage 2: Cross-compiling MySQL ${MYSQL_VERSION} for Android ${ABI} API ${ANDROID_API} ==="
ANDROID_COMMON_FLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include -D_GNU_SOURCE -Wno-unused-command-line-argument"
ANDROID_C_FLAGS="${ANDROID_COMMON_FLAGS} -Wno-error=implicit-function-declaration -Wno-error=implicit-int -Wno-error=incompatible-function-pointer-types -Wno-error=int-conversion -Wno-deprecated-non-prototype"

cmake -S "${MYSQL_SRC}" -B "${TARGET_BUILD_DIR}" \
  -DCMAKE_TOOLCHAIN_FILE="${TOOLCHAIN_CMAKE}" \
  -DANDROID_ABI="${ABI}" \
  -DANDROID_PLATFORM="android-${ANDROID_API}" \
  -DANDROID_STL=c++_static \
  -DFORCE_UNSUPPORTED_COMPILER=ON \
  -DCMAKE_FIND_ROOT_PATH="${STAGE_DIR};${BOOST_DIR}" \
  -DWITH_BOOST="${BOOST_DIR}" \
  -DLOCAL_BOOST_DIR="${BOOST_DIR}" \
  -DBOOST_INCLUDE_DIR="${BOOST_DIR}" \
  -C "${IMPORT_CMAKE}" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="/data/user/0/com.alpha10.webserver/files/a10/runtime/mysql" \
  -DCMAKE_PREFIX_PATH="${STAGE_DIR}" \
  -DCMAKE_C_FLAGS="${ANDROID_C_FLAGS}" \
  -DCMAKE_CXX_FLAGS="${ANDROID_COMMON_FLAGS}" \
  -DCMAKE_EXE_LINKER_FLAGS="-pie -L${STAGE_DIR}/lib" \
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  -DHAVE_FDATASYNC=1 \
  -DHAVE_POSIX_FALLOCATE=1 \
  -DHAVE_CLOCK_GETTIME_EXITCODE=0 \
  -DHAVE_CLOCK_REALTIME_EXITCODE=0 \
  -DHAVE_SETNS_EXITCODE=1 \
  -DHAVE_FALLOC_PUNCH_HOLE_AND_KEEP_SIZE_EXITCODE=0 \
  -DHAVE_IB_GCC_SYNC_SYNCHRONISE=1 \
  -DHAVE_IB_GCC_ATOMIC_THREAD_FENCE=1 \
  -DHAVE_IB_LINUX_FUTEX=1 \
  -DIGNORE_AIO_CHECK=ON \
  -Dprotobuf_BUILD_PROTOC_BINARIES=OFF \
  -Dprotobuf_BUILD_LIBPROTOC=ON \
  -DWITH_SSL="${STAGE_DIR}" \
  -DOPENSSL_ROOT_DIR="${STAGE_DIR}" \
  -DOPENSSL_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DOPENSSL_LIBRARY="${STAGE_DIR}/lib/libssl.a" \
  -DCRYPTO_LIBRARY="${STAGE_DIR}/lib/libcrypto.a" \
  -DWITH_ZLIB=bundled \
  -DWITH_ZSTD=bundled \
  -DWITH_LZ4=bundled \
  -DWITH_ICU=bundled \
  -DWITH_LIBEVENT=bundled \
  -DEVENT__DISABLE_TESTS=ON \
  -DEVENT__DISABLE_REGRESS=ON \
  -DEVENT__DISABLE_BENCHMARK=ON \
  -DEVENT__DISABLE_SAMPLES=ON \
  -DWITH_RAPIDJSON=bundled \
  -DWITH_CURL=none \
  -DWITH_EDITLINE=bundled \
  -DCURSES_INCLUDE_PATH="${STAGE_DIR}/include" \
  -DCURSES_LIBRARY="${STAGE_DIR}/lib/libncurses.a" \
  -DCURSES_NCURSES_LIBRARY="${STAGE_DIR}/lib/libncurses.a" \
  -DCURSES_HAVE_CURSES_H=1 \
  -DHAVE_TERM_H=1 \
  -DHAVE_TPUTS_IN_CURSES=1 \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_ROUTER=OFF \
  -DWITH_MYSQLX=OFF \
  -DWITH_NDB=OFF \
  -DWITH_NDBCLUSTER_STORAGE_ENGINE=OFF \
  -DWITHOUT_GROUP_REPLICATION=1 \
  -DWITH_LIBWRAP=OFF \
  -DWITH_NUMA=OFF \
  -DWITH_JEMALLOC=OFF \
  -DWITH_TCMALLOC=OFF \
  -DWITH_VALGRIND=OFF \
  -DWITH_AUTHENTICATION_LDAP=OFF \
  -DWITH_AUTHENTICATION_KERBEROS=OFF \
  -DWITH_AUTHENTICATION_FIDO=OFF \
  -DWITH_AUTHENTICATION_CLIENT_PLUGINS=OFF \
  -DENABLED_LOCAL_INFILE=OFF \
  -DWITH_ARCHIVE_STORAGE_ENGINE=ON \
  -DWITH_BLACKHOLE_STORAGE_ENGINE=ON \
  -DWITH_EXAMPLE_STORAGE_ENGINE=OFF \
  -DWITH_FEDERATED_STORAGE_ENGINE=OFF

# Strip stray glibc-only -lpthread / -lrt / -lcrypt / -lnsl / -lresolv tokens (preserving -lcrypto)
python3 - <<PYEOF
import pathlib, re

token_re = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt|nsl|resolv)(?![A-Za-z0-9_-])")
build_dir = pathlib.Path("${TARGET_BUILD_DIR}")
for path in build_dir.rglob("*"):
    if path.is_file() and (path.name in ("link.txt", "flags.make", "build.ninja") or path.suffix == ".make"):
        text = path.read_text(errors="ignore")
        cleaned = token_re.sub("", text)
        if cleaned != text:
            path.write_text(cleaned)
PYEOF

cmake --build "${TARGET_BUILD_DIR}" --target mysqld mysql mysqldump -j"${CPUS}" "${MAKE_SYNC_ARGS[@]}"

resolve_bin() {
  for candidate in "$@"; do
    if [[ -f "${TARGET_BUILD_DIR}/${candidate}" ]]; then
      echo "${TARGET_BUILD_DIR}/${candidate}"
      return 0
    fi
  done
  return 1
}

MYSQLD_BIN="$(resolve_bin runtime_output_directory/mysqld sql/mysqld || true)"
MYSQL_CLI_BIN="$(resolve_bin runtime_output_directory/mysql client/mysql || true)"
MYSQLDUMP_BIN="$(resolve_bin runtime_output_directory/mysqldump client/mysqldump || true)"

if [[ -z "${MYSQLD_BIN}" || -z "${MYSQL_CLI_BIN}" || -z "${MYSQLDUMP_BIN}" ]]; then
  echo "ERROR: Expected MySQL binaries (mysqld, mysql, mysqldump) were not produced." >&2
  exit 1
fi

cp -f "${MYSQLD_BIN}" "${OUT_DIR}/liba10_mysqld.so"
cp -f "${MYSQL_CLI_BIN}" "${OUT_DIR}/liba10_mysql.so"
cp -f "${MYSQLDUMP_BIN}" "${OUT_DIR}/liba10_mysqldump.so"

for bin in "${OUT_DIR}/liba10_mysqld.so" "${OUT_DIR}/liba10_mysql.so" "${OUT_DIR}/liba10_mysqldump.so"; do
  "${STRIP}" "${bin}"
  chmod 755 "${bin}"
done

# Copy compiled english/errmsg.sys for offline Android initialization and diagnostics
ERRMSG_SYS="$(resolve_bin share/english/errmsg.sys sql/share/english/errmsg.sys || true)"
if [[ -z "${ERRMSG_SYS}" ]]; then
  ERRMSG_SYS="$(find "${TARGET_BUILD_DIR}" "${HOST_BUILD_DIR}" -path "*/english/errmsg.sys" -print -quit || true)"
fi
if [[ -z "${ERRMSG_SYS}" || ! -f "${ERRMSG_SYS}" ]]; then
  echo "ERROR: Compiled MySQL english/errmsg.sys was not found." >&2
  exit 1
fi
cp -f "${ERRMSG_SYS}" "${OUT_SHARE_DIR}/english/errmsg.sys"

echo "=== Verifying MySQL ELF binaries ==="
for bin in "${OUT_DIR}/liba10_mysqld.so" "${OUT_DIR}/liba10_mysql.so" "${OUT_DIR}/liba10_mysqldump.so"; do
  file "${bin}"
  file "${bin}" | grep -q "ARM aarch64"
  if [[ -x "${READELF}" ]]; then
    "${READELF}" -d "${bin}" | grep NEEDED || true
  fi
done

echo "SUCCESS: Built MySQL ${MYSQL_VERSION} binaries and share assets in ${OUT_DIR}"
}

set +e
(
  set -euo pipefail
  build_main "$@"
) 2>&1 | tee -a "${BUILD_LOG}"
BUILD_RC="${PIPESTATUS[0]}"
set -e

if [[ "${BUILD_RC}" -ne 0 ]]; then
  print_build_error_summary "MySQL ${MYSQL_VERSION}" "${BUILD_LOG}" "${BUILD_RC}"
  exit "${BUILD_RC}"
fi
