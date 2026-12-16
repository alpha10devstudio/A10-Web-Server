#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles Apache HTTP Server (httpd 2.4.62) + APR + APR-util + Expat + PCRE2 + OpenSSL + zlib
# for Android arm64-v8a (API 26+) and produces PIE ELF binary staged as liba10_apache.so.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
source "${SCRIPT_DIR}/VERSION"

WORK_DIR="${REPO_ROOT}/native/work/apache-arm64"
SRC_DIR="${WORK_DIR}/src"
STAGE_DIR="${WORK_DIR}/stage"
OUT_DIR="${REPO_ROOT}/native/out/arm64-v8a"

mkdir -p "${WORK_DIR}" "${SRC_DIR}" "${STAGE_DIR}" "${OUT_DIR}"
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

hit_indices = [i for i, ln in enumerate(lines) if err_re.search(ln)]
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

summary_lines = [
    "",
    "========================================================================",
    f"[ERROR SUMMARY] {component} build failed (exit code: {exit_code})",
    f"Primary error: {first_err}",
    "------------------------------------------------------------------------",
]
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

sys.stderr.write("\n".join(summary_lines) + "\n")
sys.stderr.flush()

if os.environ.get("GITHUB_ACTIONS") == "true":
    clean_msg = re.sub(r"[\r\n]+", " ", first_err)[:400].replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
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
if [[ ! -d "${TOOLCHAIN}" ]]; then
  echo "ERROR: LLVM toolchain not found at ${TOOLCHAIN}" >&2
  exit 1
fi

TARGET="aarch64-linux-android"
CC="${TOOLCHAIN}/bin/${TARGET}${ANDROID_API}-clang"
CXX="${TOOLCHAIN}/bin/${TARGET}${ANDROID_API}-clang++"
AR="${TOOLCHAIN}/bin/llvm-ar"
RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
STRIP="${TOOLCHAIN}/bin/llvm-strip"
NM="${TOOLCHAIN}/bin/llvm-nm"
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

EXPAT_TAG="R_${EXPAT_VERSION//./_}"
download_with_fallback "expat-${EXPAT_VERSION}.tar.xz" \
  "https://github.com/libexpat/libexpat/releases/download/${EXPAT_TAG}/expat-${EXPAT_VERSION}.tar.xz"

download_with_fallback "apr-${APR_VERSION}.tar.gz" \
  "https://archive.apache.org/dist/apr/apr-${APR_VERSION}.tar.gz" \
  "https://downloads.apache.org/apr/apr-${APR_VERSION}.tar.gz"

download_with_fallback "apr-util-${APR_UTIL_VERSION}.tar.gz" \
  "https://archive.apache.org/dist/apr/apr-util-${APR_UTIL_VERSION}.tar.gz" \
  "https://downloads.apache.org/apr/apr-util-${APR_UTIL_VERSION}.tar.gz"

download_with_fallback "httpd-${APACHE_VERSION}.tar.bz2" \
  "https://archive.apache.org/dist/httpd/httpd-${APACHE_VERSION}.tar.bz2" \
  "https://downloads.apache.org/httpd/httpd-${APACHE_VERSION}.tar.bz2"

export PKG_CONFIG_PATH="${STAGE_DIR}/lib/pkgconfig"
export PKG_CONFIG_LIBDIR="${STAGE_DIR}/lib/pkgconfig"

# 1. zlib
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

# 2. OpenSSL
if [[ ! -f "${STAGE_DIR}/lib/libssl.a" ]]; then
  echo "=== Building OpenSSL ${OPENSSL_VERSION} ==="
  rm -rf "${WORK_DIR}/openssl-${OPENSSL_VERSION}"
  tar -xzf "${SRC_DIR}/openssl-${OPENSSL_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/openssl-${OPENSSL_VERSION}" >/dev/null
  export ANDROID_NDK_ROOT="${NDK_HOME}"
  PATH="${TOOLCHAIN}/bin:${PATH}" ./Configure android-arm64 \
    -D__ANDROID_API__="${ANDROID_API}" \
    --prefix="${STAGE_DIR}" \
    --libdir=lib \
    no-shared \
    no-tests \
    no-ui-console
  PATH="${TOOLCHAIN}/bin:${PATH}" make -j"${CPUS}" build_libs
  PATH="${TOOLCHAIN}/bin:${PATH}" make install_dev
  popd >/dev/null
fi

# 3. PCRE2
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
      --disable-cpp
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 4. Expat
if [[ ! -f "${STAGE_DIR}/lib/libexpat.a" ]]; then
  echo "=== Building Expat ${EXPAT_VERSION} ==="
  rm -rf "${WORK_DIR}/expat-${EXPAT_VERSION}"
  tar -xJf "${SRC_DIR}/expat-${EXPAT_VERSION}.tar.xz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/expat-${EXPAT_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --without-docbook \
      --without-examples \
      --without-tests
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 5. APR 1.7.5
if [[ ! -f "${STAGE_DIR}/lib/libapr-1.a" ]]; then
  echo "=== Building APR ${APR_VERSION} ==="
  rm -rf "${WORK_DIR}/apr-${APR_VERSION}"
  tar -xzf "${SRC_DIR}/apr-${APR_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/apr-${APR_VERSION}" >/dev/null

  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" NM="${NM}" \
    CPPFLAGS="-I${STAGE_DIR}/include" \
    CFLAGS="-fPIC -O2 -I${STAGE_DIR}/include -Wno-unused-command-line-argument" \
    LDFLAGS="-L${STAGE_DIR}/lib" \
    ac_cv_file__dev_zero=yes \
    ac_cv_func_setpgrp_void=yes \
    apr_cv_process_shared_works=no \
    apr_cv_mutex_robust_shared=no \
    apr_cv_mutex_recursive=yes \
    apr_cv_pthreads_lib="" \
    ac_cv_search_pthread_create="none required" \
    ac_cv_sizeof_struct_iovec=16 \
    apr_cv_use_lfs64=yes \
    ac_cv_o_nonblock_inherited=no \
    apr_cv_epoll=yes \
    apr_cv_epoll_create1=yes \
    apr_cv_dup3=yes \
    apr_cv_accept4=yes \
    apr_cv_sock_cloexec=yes \
    apr_cv_type_rwlock_t=yes \
    ac_cv_struct_rlimit=yes \
    ac_cv_func_strerror_r=yes \
    apr_cv_strerror_r_rc=no \
    ac_cv_func_semget=no \
    ac_cv_func_semctl=no \
    ac_cv_func_sem_open=no \
    apr_cv_ipc_shmget=no \
    ac_cv_func_shmget=no \
    ac_cv_func_shmat=no \
    apr_cv_define_USE_FLOCK_SERIALIZE=yes \
    ac_cv_func_flock=yes \
    apr_cv_define_F_SETLK=yes \
    apr_cv_mmap_tmpfile=yes \
    apr_cv_mmap_zero=no \
    ac_cv_func_mmap=yes \
    ac_cv_func_munmap=yes \
    apr_cv_tcp_nodelay_with_cork=yes \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --enable-threads \
      --enable-nonportable-atomics=yes

  # Build tools/gen_test_char with the host C compiler to avoid Exec format error during cross-compile
  gcc -O2 -Iinclude tools/gen_test_char.c -o tools/gen_test_char
  mkdir -p include/private
  ./tools/gen_test_char > include/private/apr_escape_test_char.h
  python3 - <<'PYEOF'
from pathlib import Path

def neutralize_targets(text: str, targets: tuple[str, ...]) -> str:
    out = []
    skip_recipe = False
    for line in text.splitlines(keepends=True):
        if skip_recipe:
            if line.startswith("\t"):
                continue
            skip_recipe = False
        if any(line.startswith(f"{t}:") for t in targets):
            target_name = line.split(":", 1)[0]
            out.append(f"{target_name}:\n\t@true\n")
            skip_recipe = True
        else:
            out.append(line)
    return "".join(out)

mk = Path("Makefile")
src = neutralize_targets(mk.read_text(), ("tools/gen_test_char@EXEEXT@", "tools/gen_test_char"))
import re
src = re.sub(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt)(?![A-Za-z0-9_-])", "", src)
mk.write_text(src)
PYEOF

  touch tools/gen_test_char
  sleep 1
  touch include/private/apr_escape_test_char.h
  make -j"${CPUS}"
  make install

  # Strip -lpthread/-lrt/-lcrypt from staged APR build metadata for Android Bionic (preserve -lcrypto!)
  python3 - "${STAGE_DIR}/bin/apr-1-config" "${STAGE_DIR}/lib/libapr-1.la" "${STAGE_DIR}/build-1/apr_rules.mk" <<'PYEOF'
from pathlib import Path
import re, sys

pat = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt)(?![A-Za-z0-9_-])")
for arg in sys.argv[1:]:
    p = Path(arg)
    if p.is_file():
        p.write_text(pat.sub("", p.read_text()))
PYEOF
  popd >/dev/null
fi

# 6. APR-util 1.6.3
if [[ ! -f "${STAGE_DIR}/lib/libaprutil-1.a" ]]; then
  echo "=== Building APR-util ${APR_UTIL_VERSION} ==="
  rm -rf "${WORK_DIR}/apr-util-${APR_UTIL_VERSION}"
  tar -xzf "${SRC_DIR}/apr-util-${APR_UTIL_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/apr-util-${APR_UTIL_VERSION}" >/dev/null

  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" NM="${NM}" \
    CPPFLAGS="-I${STAGE_DIR}/include" \
    CFLAGS="-fPIC -O2 -I${STAGE_DIR}/include -Wno-unused-command-line-argument" \
    LDFLAGS="-L${STAGE_DIR}/lib" \
    ac_cv_header_crypt_h=no \
    ac_cv_func_crypt=no \
    ac_cv_func_crypt_r=no \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --with-apr="${STAGE_DIR}" \
      --with-expat="${STAGE_DIR}" \
      --with-openssl="${STAGE_DIR}" \
      --with-crypto \
      --without-iconv \
      --without-pgsql \
      --without-mysql \
      --without-sqlite2 \
      --without-sqlite3 \
      --without-oracle \
      --without-berkeley-db \
      --without-gdbm \
      --without-ndbm \
      --without-odbc \
      --without-ldap

  python3 - Makefile build/rules.mk <<'PYEOF'
from pathlib import Path
import re, sys

pat = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt)(?![A-Za-z0-9_-])")
for arg in sys.argv[1:]:
    p = Path(arg)
    if p.is_file():
        p.write_text(pat.sub("", p.read_text()))
PYEOF
  make -j"${CPUS}"
  make install

  python3 - "${STAGE_DIR}/bin/apu-1-config" "${STAGE_DIR}/lib/libaprutil-1.la" "${STAGE_DIR}/lib/pkgconfig/apr-util-1.pc" <<'PYEOF'
from pathlib import Path
import re, sys

pat = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt)(?![A-Za-z0-9_-])")
for arg in sys.argv[1:]:
    p = Path(arg)
    if p.is_file():
        p.write_text(pat.sub("", p.read_text()))
PYEOF
  popd >/dev/null
fi

# 7. Apache HTTP Server (httpd 2.4.62)
echo "=== Building Apache HTTP Server ${APACHE_VERSION} for Android ${ABI:-arm64-v8a} API ${ANDROID_API} ==="
rm -rf "${WORK_DIR}/httpd-${APACHE_VERSION}"
tar -xjf "${SRC_DIR}/httpd-${APACHE_VERSION}.tar.bz2" -C "${WORK_DIR}"
pushd "${WORK_DIR}/httpd-${APACHE_VERSION}" >/dev/null

export CC="${CC}"
export CXX="${CXX}"
export AR="${AR}"
export RANLIB="${RANLIB}"
export NM="${NM}"
export CFLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include -Wno-unused-command-line-argument"
export CXXFLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include"
export CPPFLAGS="-I${STAGE_DIR}/include"
export LDFLAGS="-pie -L${STAGE_DIR}/lib"
export LIBS="-lssl -lcrypto -lexpat -lpcre2-8 -lz -lm -ldl"

export ap_cv_void_ptr_lt_long=no
export ac_cv_func_getloadavg=no
export ac_cv_header_execinfo_h=no
export ac_cv_func_backtrace=no
export ac_cv_header_crypt_h=no
export ac_cv_func_crypt=no
export ac_cv_func_crypt_r=no
export ac_cv_func_pthread_cancel=no
export ac_cv_file__dev_zero=yes

STATIC_MODS="access_compat alias auth_basic authn_core authn_file authz_core authz_host authz_user autoindex deflate dir env expires filter headers log_config mime negotiation proxy proxy_fcgi reqtimeout rewrite setenvif socache_shmcb ssl status unixd version vhost_alias"

./configure \
  --host="${TARGET}" \
  --prefix="/data/user/0/com.alpha10.webserver/files/a10/runtime/apache" \
  --with-apr="${STAGE_DIR}/bin/apr-1-config" \
  --with-apr-util="${STAGE_DIR}/bin/apu-1-config" \
  --with-pcre="${STAGE_DIR}/bin/pcre2-config" \
  --with-ssl="${STAGE_DIR}" \
  --with-z="${STAGE_DIR}" \
  --disable-so \
  --enable-mpms-shared=no \
  --with-mpm=prefork \
  --disable-dtrace \
  --enable-modules=none \
  --enable-mods-static="${STATIC_MODS}"

# Pre-build server/gen_test_char using host gcc with staged APR headers so make does not execute an arm64 ELF on x86_64
APR_INCLUDES="$("${STAGE_DIR}/bin/apr-1-config" --includes)"
APU_INCLUDES="$("${STAGE_DIR}/bin/apu-1-config" --includes)"
gcc -O2 ${APR_INCLUDES} ${APU_INCLUDES} -I"${STAGE_DIR}/include" server/gen_test_char.c -o server/gen_test_char
./server/gen_test_char > server/test_char.h

python3 - <<'PYEOF'
from pathlib import Path
import re

def neutralize_targets(text: str, targets: tuple[str, ...]) -> str:
    out = []
    skip_recipe = False
    for line in text.splitlines(keepends=True):
        if skip_recipe:
            if line.startswith("\t"):
                continue
            skip_recipe = False
        if any(line.startswith(f"{t}:") or line.startswith(f"{t}$(EXEEXT):") for t in targets):
            target_name = line.split(":", 1)[0]
            out.append(f"{target_name}:\n\t@true\n")
            skip_recipe = True
        else:
            out.append(line)
    return "".join(out)

server_mk = Path("server/Makefile")
server_mk.write_text(neutralize_targets(server_mk.read_text(), ("gen_test_char", "test_char.h")))

pat = re.compile(r"(?<![A-Za-z0-9_-])-l(?:pthread|rt|crypt)(?![A-Za-z0-9_-])")
for path_str in ["build/config_vars.mk", "Makefile", "server/Makefile"]:
    p = Path(path_str)
    if p.exists():
        txt = pat.sub("", p.read_text())
        if path_str == "Makefile":
            # Build os, server, and modules without support CLI binaries (htpasswd/ab/etc.)
            lines = []
            for line in txt.splitlines(keepends=True):
                if line.startswith("SUBDIRS") and "=" in line:
                    lhs, rhs = line.split("=", 1)
                    parts = [w for w in rhs.split() if w != "support"]
                    lines.append(f"{lhs}= {' '.join(parts)}\n")
                else:
                    lines.append(line)
            txt = "".join(lines)
        p.write_text(txt)
PYEOF

touch server/gen_test_char
sleep 1
touch server/test_char.h

make -j"${CPUS}"

if [[ ! -f "httpd" ]]; then
  echo "ERROR: Expected Apache httpd binary was not produced." >&2
  exit 1
fi

cp -f httpd "${OUT_DIR}/liba10_apache.so"
"${STRIP}" --strip-unneeded "${OUT_DIR}/liba10_apache.so"
chmod 755 "${OUT_DIR}/liba10_apache.so"

echo "=== Verifying Apache ELF binary ==="
file "${OUT_DIR}/liba10_apache.so"
file "${OUT_DIR}/liba10_apache.so" | grep -q "ARM aarch64"
if [[ -x "${READELF}" ]]; then
  "${READELF}" -d "${OUT_DIR}/liba10_apache.so" | grep NEEDED || true
fi

popd >/dev/null
echo "SUCCESS: Built Apache httpd ${APACHE_VERSION} binary in ${OUT_DIR}/liba10_apache.so"
}

set +e
(
  set -euo pipefail
  build_main "$@"
) 2>&1 | tee -a "${BUILD_LOG}"
BUILD_RC="${PIPESTATUS[0]}"
set -e

if [[ "${BUILD_RC}" -ne 0 ]]; then
  print_build_error_summary "Apache ${APACHE_VERSION}" "${BUILD_LOG}" "${BUILD_RC}"
  exit "${BUILD_RC}"
fi
