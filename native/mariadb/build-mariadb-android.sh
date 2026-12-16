#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
source "${SCRIPT_DIR}/VERSION"

WORK_DIR="${REPO_ROOT}/native/work/mariadb-arm64"
SRC_DIR="${WORK_DIR}/src"
STAGE_DIR="${WORK_DIR}/stage"
HOST_BUILD_DIR="${WORK_DIR}/host-build"
TARGET_BUILD_DIR="${WORK_DIR}/target-build"
OUT_DIR="${REPO_ROOT}/native/out/arm64-v8a"
OUT_SHARE_DIR="${REPO_ROOT}/native/out/mariadb-share"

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

download_with_fallback "pcre2-${PCRE2_VERSION}.tar.gz" \
  "https://github.com/PCRE2Project/pcre2/releases/download/pcre2-${PCRE2_VERSION}/pcre2-${PCRE2_VERSION}.tar.gz"

download_with_fallback "libiconv-${LIBICONV_VERSION}.tar.gz" \
  "https://ftp.gnu.org/pub/gnu/libiconv/libiconv-${LIBICONV_VERSION}.tar.gz" \
  "https://ftpmirror.gnu.org/libiconv/libiconv-${LIBICONV_VERSION}.tar.gz"

download_with_fallback "ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://ftp.gnu.org/pub/gnu/ncurses/ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://ftpmirror.gnu.org/ncurses/ncurses-${NCURSES_VERSION}.tar.gz" \
  "https://invisible-mirror.net/archives/ncurses/ncurses-${NCURSES_VERSION}.tar.gz"

download_with_fallback "mariadb-${MARIADB_VERSION}.tar.gz" \
  "https://archive.mariadb.org/mariadb-${MARIADB_VERSION}/source/mariadb-${MARIADB_VERSION}.tar.gz" \
  "https://downloads.mariadb.org/rest-api/mariadb/${MARIADB_VERSION}/mariadb-${MARIADB_VERSION}.tar.gz"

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

# 3. PCRE2 (static, 8-bit + posix)
if [[ ! -f "${STAGE_DIR}/lib/libpcre2-8.a" ]]; then
  echo "=== Building PCRE2 ${PCRE2_VERSION} ==="
  rm -rf "${WORK_DIR}/pcre2-${PCRE2_VERSION}"
  tar -xzf "${SRC_DIR}/pcre2-${PCRE2_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/pcre2-${PCRE2_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --enable-pcre2-8 \
      --enable-pcre2grep-libz=no \
      --disable-pcre2test-libreadline
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 4. libiconv (static)
if [[ ! -f "${STAGE_DIR}/lib/libiconv.a" ]]; then
  echo "=== Building libiconv ${LIBICONV_VERSION} ==="
  rm -rf "${WORK_DIR}/libiconv-${LIBICONV_VERSION}"
  tar -xzf "${SRC_DIR}/libiconv-${LIBICONV_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/libiconv-${LIBICONV_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --disable-nls
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 5. ncurses (static, for MariaDB CLI bundled libedit)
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

# 6. Extract MariaDB source
MARIADB_SRC="${WORK_DIR}/mariadb-${MARIADB_VERSION}"
rm -rf "${MARIADB_SRC}" "${HOST_BUILD_DIR}" "${TARGET_BUILD_DIR}"
echo "=== Extracting MariaDB ${MARIADB_VERSION} ==="
tar -xzf "${SRC_DIR}/mariadb-${MARIADB_VERSION}.tar.gz" -C "${WORK_DIR}"

# Patch MariaDB CMake/source safely for Android Bionic API 26 cross-compilation
MARIADB_SRC="${MARIADB_SRC}" python3 - <<'PYEOF'
import os
import pathlib

src = pathlib.Path(os.environ["MARIADB_SRC"])

# Remove unsupported POSIX -lpthread / -lrt / -lcrypt checks from top-level configure if needed
# and ensure Android is recognized without breaking glibc checks
os_cmake_dir = src / "cmake" / "os"
android_cmake = os_cmake_dir / "Android.cmake"
if os_cmake_dir.is_dir() and not android_cmake.exists():
    android_cmake.write_text(
        "# Android NDK Bionic compatibility rules for A10 Web Server\n"
        "SET(_GNU_SOURCE 1)\n"
        "SET(_FILE_OFFSET_BITS 64)\n"
        "ADD_DEFINITIONS(-D_GNU_SOURCE -D_FILE_OFFSET_BITS=64 -DMYSQL_ANDROID_BUILD)\n"
        "SET(LIBPTHREAD \"\")\n"
        "SET(LIBRT \"\")\n"
        "SET(LIBCRYPT \"\")\n"
        "SET(LIBNSL \"\")\n"
        "SET(LIBEXECINFO \"\")\n"
    )

# Android Bionic lacks getpass(), exposing #ifndef HAVE_GETPASS in mysys/get_password.c
# which uses iscntrl() and isspace() without including <ctype.h> (fatal in Clang 17)
get_pw = src / "mysys" / "get_password.c"
if get_pw.exists():
    text = get_pw.read_text()
    if "<ctype.h>" not in text:
        text = text.replace("#include <m_ctype.h>\n", "#include <m_ctype.h>\n#include <ctype.h>\n", 1)
        get_pw.write_text(text)

# Android Bionic <sys/types.h> defines uint (triggering HAVE_UINT) but omits ushort,
# causing my_global.h and libmariadb/include/ma_global.h to skip typedef unsigned short ushort;
my_global = src / "include" / "my_global.h"
if my_global.exists():
    text = my_global.read_text()
    target = "typedef unsigned short ushort;\n#endif"
    if target in text and "A10_ANDROID_USHORT_DEFINED" not in text:
        replacement = (
            target
            + "\n\n#if defined(__ANDROID__) && !defined(A10_ANDROID_USHORT_DEFINED)"
            + "\n#define A10_ANDROID_USHORT_DEFINED 1"
            + "\n#ifndef HAVE_USHORT"
            + "\n#define HAVE_USHORT 1"
            + "\n#endif"
            + "\ntypedef unsigned short ushort;"
            + "\n#endif"
        )
        my_global.write_text(text.replace(target, replacement, 1))

ma_global = src / "libmariadb" / "include" / "ma_global.h"
if ma_global.exists():
    text = ma_global.read_text()
    target = "typedef unsigned short ushort;\n#endif"
    if target in text and "A10_ANDROID_USHORT_DEFINED" not in text:
        replacement = (
            target
            + "\n\n#if defined(__ANDROID__) && !defined(A10_ANDROID_USHORT_DEFINED)"
            + "\n#define A10_ANDROID_USHORT_DEFINED 1"
            + "\ntypedef unsigned short ushort;"
            + "\n#endif"
        )
        ma_global.write_text(text.replace(target, replacement, 1))

# Bundled GNU readline histlib.h omits && !defined(__STDC__) before extern char *strchr ();
# which conflicts with Android Bionic <string.h>'s Clang overloadable strchr() declarations.
histlib_h = src / "extra" / "readline" / "histlib.h"
if histlib_h.exists():
    text = histlib_h.read_text()
    old_strchr = "#  ifndef strchr\nextern char *strchr ();\n#  endif"
    if old_strchr in text:
        new_strchr = "#  if !defined (strchr) && !defined (__STDC__)\nextern char *strchr ();\n#  endif"
        histlib_h.write_text(text.replace(old_strchr, new_strchr, 1))
PYEOF

# 7. Stage 1: Build native host import_executables (comp_err, comp_sql, gen_lex_hash, etc.)
echo "=== Stage 1: Building MariaDB host import_executables ==="
cmake -S "${MARIADB_SRC}" -B "${HOST_BUILD_DIR}" \
  -DCMAKE_BUILD_TYPE=Release \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_WSREP=OFF \
  -DWITH_EMBEDDED_SERVER=OFF \
  -DWITH_LIBWRAP=OFF \
  -DWITH_NUMA=OFF \
  -DWITH_VALGRIND=OFF \
  -DPLUGIN_ARCHIVE=NO \
  -DPLUGIN_ARIA=STATIC \
  -DPLUGIN_INNODB=NO \
  -DPLUGIN_MYISAM=STATIC \
  -DPLUGIN_MYISAMMRG=NO \
  -DPLUGIN_PERFSCHEMA=NO \
  -DPLUGIN_ROCKSDB=NO \
  -DPLUGIN_TOKUDB=NO \
  -DPLUGIN_MROONGA=NO \
  -DPLUGIN_SPIDER=NO \
  -DPLUGIN_CONNECT=NO \
  -DPLUGIN_OQGRAPH=NO \
  -DPLUGIN_COLUMNSTORE=NO \
  -DPLUGIN_S3=NO \
  -DPLUGIN_FEDERATED=NO \
  -DPLUGIN_FEDERATEDX=NO \
  -DPLUGIN_SPHINX=NO

cmake --build "${HOST_BUILD_DIR}" --target import_executables -j"${CPUS}" "${MAKE_SYNC_ARGS[@]}"

if [[ ! -f "${HOST_BUILD_DIR}/import_executables.cmake" ]]; then
  echo "ERROR: import_executables.cmake was not generated in ${HOST_BUILD_DIR}" >&2
  exit 1
fi

# 8. Stage 2: Cross-compile MariaDB server, client & mariadb-dump for Android arm64-v8a
echo "=== Stage 2: Cross-compiling MariaDB ${MARIADB_VERSION} for Android ${ABI} API ${ANDROID_API} ==="
ANDROID_COMMON_FLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include -D_GNU_SOURCE -Wno-unused-command-line-argument"
ANDROID_C_FLAGS="${ANDROID_COMMON_FLAGS} -Wno-error=implicit-function-declaration -Wno-error=implicit-int -Wno-error=incompatible-function-pointer-types -Wno-error=int-conversion -Wno-deprecated-non-prototype"

PKG_CONFIG_LIBDIR="${STAGE_DIR}/lib/pkgconfig" \
PKG_CONFIG_PATH="${STAGE_DIR}/lib/pkgconfig" \
cmake -S "${MARIADB_SRC}" -B "${TARGET_BUILD_DIR}" \
  -DCMAKE_TOOLCHAIN_FILE="${TOOLCHAIN_CMAKE}" \
  -DANDROID_ABI="${ABI}" \
  -DANDROID_PLATFORM="android-${ANDROID_API}" \
  -DANDROID_STL=c++_static \
  -DCMAKE_FIND_ROOT_PATH="${STAGE_DIR}" \
  -DIMPORT_EXECUTABLES="${HOST_BUILD_DIR}/import_executables.cmake" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="/data/user/0/com.alpha10.webserver/files/a10/runtime/mariadb" \
  -DCMAKE_PREFIX_PATH="${STAGE_DIR}" \
  -DCMAKE_C_FLAGS="${ANDROID_C_FLAGS}" \
  -DCMAKE_CXX_FLAGS="${ANDROID_COMMON_FLAGS}" \
  -DCMAKE_EXE_LINKER_FLAGS="-pie -L${STAGE_DIR}/lib" \
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  -DWITH_PIC=ON \
  -DSTACK_DIRECTION=-1 \
  -DHAVE_GETTID=1 \
  -DHAVE_POSIX_FALLOCATE=1 \
  -DHAVE_POLL_FINE_EXITCODE=0 \
  -DHAVE_SYSTEM_REGEX_EXITCODE=0 \
  -DHAVE_FALLOC_PUNCH_HOLE_AND_KEEP_SIZE_EXITCODE=0 \
  -DHAVE_GCC_C11_ATOMICS_WITHOUT_LIBATOMIC=ON \
  -DHAVE_GCC_C11_ATOMICS_WITHOUT_LIBATOMIC_EXITCODE=0 \
  -DHAVE_IB_GCC_ATOMIC_BUILTINS=ON \
  -DHAVE_IB_GCC_ATOMIC_BUILTINS_BYTE=ON \
  -DHAVE_IB_GCC_ATOMIC_BUILTINS_64=ON \
  -DHAVE_IB_GCC_SYNC_SYNCHRONISE=ON \
  -DHAVE_IB_ATOMIC_PTHREAD_T_GCC=ON \
  -DHAVE_UCONTEXT_H=OFF \
  -DWITH_LIBFMT=bundled \
  -DWITH_SSL=system \
  -DOPENSSL_ROOT_DIR="${STAGE_DIR}" \
  -DOPENSSL_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DOPENSSL_SSL_LIBRARY="${STAGE_DIR}/lib/libssl.a" \
  -DOPENSSL_CRYPTO_LIBRARY="${STAGE_DIR}/lib/libcrypto.a" \
  -DCONC_WITH_SSL=OPENSSL \
  -DCONC_WITH_CURL=OFF \
  -DCONC_WITH_UNIT_TESTS=OFF \
  -DWITH_ZLIB=system \
  -DZLIB_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DZLIB_LIBRARY="${STAGE_DIR}/lib/libz.a" \
  -DWITH_PCRE=system \
  -DPCRE2_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DPCRE2_LIBRARY="${STAGE_DIR}/lib/libpcre2-8.a" \
  -DPCRE2_POSIX_LIBRARY="${STAGE_DIR}/lib/libpcre2-posix.a" \
  -DCURSES_INCLUDE_PATH="${STAGE_DIR}/include" \
  -DCURSES_LIBRARY="${STAGE_DIR}/lib/libncurses.a" \
  -DCURSES_HAVE_CURSES_H=1 \
  -DCURSES_HAVE_NCURSES_H=1 \
  -DHAVE_TPUTS_IN_CURSES=1 \
  -DHAVE_TERM_H=1 \
  -DHAVE_TERMCAP_H=1 \
  -DWITH_READLINE=OFF \
  -DWITH_LIBWRAP=OFF \
  -DWITH_JEMALLOC=OFF \
  -DWITH_TCMALLOC=OFF \
  -DWITH_VALGRIND=OFF \
  -DWITH_SAFEMALLOC=OFF \
  -DWITH_NUMA=OFF \
  -DWITH_INNODB_AIO=OFF \
  -DIGNORE_AIO_CHECK=ON \
  -DWITH_INNODB_BZIP2=OFF \
  -DWITH_INNODB_LZ4=OFF \
  -DWITH_INNODB_LZMA=OFF \
  -DWITH_INNODB_LZO=OFF \
  -DWITH_INNODB_SNAPPY=OFF \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_EMBEDDED_SERVER=OFF \
  -DWITH_WSREP=OFF \
  -DENABLED_LOCAL_INFILE=OFF \
  -DPLUGIN_ARCHIVE=STATIC \
  -DPLUGIN_ARIA=STATIC \
  -DPLUGIN_BLACKHOLE=STATIC \
  -DPLUGIN_CSV=STATIC \
  -DPLUGIN_HEAP=STATIC \
  -DPLUGIN_INNODB=STATIC \
  -DPLUGIN_MYISAM=STATIC \
  -DPLUGIN_MYISAMMRG=STATIC \
  -DPLUGIN_PARTITION=STATIC \
  -DPLUGIN_AUTH_ED25519=STATIC \
  -DPLUGIN_CLIENT_ED25519=STATIC \
  -DPLUGIN_PERFSCHEMA=NO \
  -DPLUGIN_FEDERATED=NO \
  -DPLUGIN_FEDERATEDX=NO \
  -DPLUGIN_SEQUENCE=NO \
  -DPLUGIN_SPHINX=NO \
  -DPLUGIN_SPIDER=NO \
  -DPLUGIN_TOKUDB=NO \
  -DPLUGIN_ROCKSDB=NO \
  -DPLUGIN_MROONGA=NO \
  -DPLUGIN_OQGRAPH=NO \
  -DPLUGIN_CONNECT=NO \
  -DPLUGIN_COLUMNSTORE=NO \
  -DPLUGIN_S3=NO \
  -DPLUGIN_AUTH_PAM=NO \
  -DPLUGIN_AUTH_PAM_V1=NO \
  -DPLUGIN_AUTH_GSSAPI=NO \
  -DPLUGIN_CRACKLIB_PASSWORD_CHECK=NO \
  -DPLUGIN_SIMPLE_PASSWORD_CHECK=STATIC \
  -DPLUGIN_DAEMON_EXAMPLE=NO \
  -DPLUGIN_FTEXAMPLE=NO \
  -DPLUGIN_EXAMPLE=NO \
  -DPLUGIN_LOCALES=NO \
  -DPLUGIN_QUERY_CACHE_INFO=NO \
  -DPLUGIN_QUERY_RESPONSE_TIME=NO \
  -DPLUGIN_SERVER_AUDIT=NO \
  -DPLUGIN_SQL_ERRLOG=NO \
  -DPLUGIN_WSREP_INFO=NO \
  -DPLUGIN_HANDLERSOCKET=NO \
  -DPLUGIN_DISKS=NO \
  -DPLUGIN_PROVIDER_BZIP2=NO \
  -DPLUGIN_PROVIDER_LZ4=NO \
  -DPLUGIN_PROVIDER_LZMA=NO \
  -DPLUGIN_PROVIDER_LZO=NO \
  -DPLUGIN_PROVIDER_SNAPPY=NO

# Strip any stray glibc-only -lpthread / -lrt / -lcrypt / -lnsl / -lresolv / -lexecinfo tokens (preserving -lcrypto)
python3 - <<PYEOF
import pathlib, re

token_re = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt|nsl|resolv|execinfo)(?![A-Za-z0-9_-])")
build_dir = pathlib.Path("${TARGET_BUILD_DIR}")
for path in build_dir.rglob("*"):
    if path.is_file() and (path.name in ("link.txt", "flags.make", "build.ninja") or path.suffix == ".make"):
        text = path.read_text(errors="ignore")
        cleaned = token_re.sub("", text)
        if cleaned != text:
            path.write_text(cleaned)
PYEOF

cmake --build "${TARGET_BUILD_DIR}" --target mariadbd mariadb mariadb-dump -j"${CPUS}" "${MAKE_SYNC_ARGS[@]}"

resolve_bin() {
  for candidate in "$@"; do
    if [[ -f "${TARGET_BUILD_DIR}/${candidate}" ]]; then
      echo "${TARGET_BUILD_DIR}/${candidate}"
      return 0
    fi
  done
  return 1
}

MARIADBD_BIN="$(resolve_bin sql/mariadbd sql/mysqld || true)"
MARIADB_CLI_BIN="$(resolve_bin client/mariadb client/mysql || true)"
MARIADB_DUMP_BIN="$(resolve_bin client/mariadb-dump client/mysqldump || true)"

if [[ -z "${MARIADBD_BIN}" || -z "${MARIADB_CLI_BIN}" || -z "${MARIADB_DUMP_BIN}" ]]; then
  echo "ERROR: Expected MariaDB binaries (mariadbd, mariadb, mariadb-dump) were not produced." >&2
  exit 1
fi

cp -f "${MARIADBD_BIN}" "${OUT_DIR}/liba10_mariadbd.so"
cp -f "${MARIADB_CLI_BIN}" "${OUT_DIR}/liba10_mariadb.so"
cp -f "${MARIADB_DUMP_BIN}" "${OUT_DIR}/liba10_mariadb_dump.so"

for bin in "${OUT_DIR}/liba10_mariadbd.so" "${OUT_DIR}/liba10_mariadb.so" "${OUT_DIR}/liba10_mariadb_dump.so"; do
  "${STRIP}" "${bin}"
  chmod 755 "${bin}"
done

# Copy runtime share files (errmsg.sys + bootstrap SQL scripts) for 100% offline Android initialization
ERRMSG_SYS="$(resolve_bin sql/share/english/errmsg.sys share/english/errmsg.sys || true)"
if [[ -z "${ERRMSG_SYS}" ]]; then
  ERRMSG_SYS="$(find "${TARGET_BUILD_DIR}" -path "*/english/errmsg.sys" -print -quit || true)"
fi
if [[ -z "${ERRMSG_SYS}" || ! -f "${ERRMSG_SYS}" ]]; then
  echo "ERROR: Compiled english/errmsg.sys was not found." >&2
  exit 1
fi
cp -f "${ERRMSG_SYS}" "${OUT_SHARE_DIR}/english/errmsg.sys"

for sql_name in mysql_system_tables.sql mysql_system_tables_data.sql mysql_performance_tables.sql maria_add_gis_sp_bootstrap.sql; do
  if [[ -f "${MARIADB_SRC}/scripts/${sql_name}" ]]; then
    cp -f "${MARIADB_SRC}/scripts/${sql_name}" "${OUT_SHARE_DIR}/${sql_name}"
  fi
done

echo "=== Verifying MariaDB ELF binaries ==="
for bin in "${OUT_DIR}/liba10_mariadbd.so" "${OUT_DIR}/liba10_mariadb.so" "${OUT_DIR}/liba10_mariadb_dump.so"; do
  file "${bin}"
  file "${bin}" | grep -q "ARM aarch64"
  if [[ -x "${READELF}" ]]; then
    "${READELF}" -d "${bin}" | grep NEEDED || true
  fi
done

echo "SUCCESS: Built MariaDB ${MARIADB_VERSION} binaries and share assets in ${OUT_DIR}"
}

set +e
(
  set -euo pipefail
  build_main "$@"
) 2>&1 | tee -a "${BUILD_LOG}"
BUILD_RC="${PIPESTATUS[0]}"
set -e

if [[ "${BUILD_RC}" -ne 0 ]]; then
  print_build_error_summary "MariaDB ${MARIADB_VERSION}" "${BUILD_LOG}" "${BUILD_RC}"
  exit "${BUILD_RC}"
fi
