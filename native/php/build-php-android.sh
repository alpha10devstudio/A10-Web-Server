#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
source "${SCRIPT_DIR}/VERSION"

WORK_DIR="${REPO_ROOT}/native/work/php-arm64"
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

download_with_fallback "libiconv-${LIBICONV_VERSION}.tar.gz" \
  "https://ftp.gnu.org/pub/gnu/libiconv/libiconv-${LIBICONV_VERSION}.tar.gz" \
  "https://ftpmirror.gnu.org/libiconv/libiconv-${LIBICONV_VERSION}.tar.gz"

download_with_fallback "libxml2-${LIBXML2_VERSION}.tar.xz" \
  "https://download.gnome.org/sources/libxml2/2.13/libxml2-${LIBXML2_VERSION}.tar.xz"

download_with_fallback "onig-${ONIGURUMA_VERSION}.tar.gz" \
  "https://github.com/kkos/oniguruma/releases/download/v${ONIGURUMA_VERSION}/onig-${ONIGURUMA_VERSION}.tar.gz"

download_with_fallback "libpng-${LIBPNG_VERSION}.tar.xz" \
  "https://downloads.sourceforge.net/project/libpng/libpng16/${LIBPNG_VERSION}/libpng-${LIBPNG_VERSION}.tar.xz" \
  "https://sourceforge.net/projects/libpng/files/libpng16/${LIBPNG_VERSION}/libpng-${LIBPNG_VERSION}.tar.xz/download"

download_with_fallback "curl-${CURL_VERSION}.tar.gz" \
  "https://curl.se/download/curl-${CURL_VERSION}.tar.gz" \
  "https://github.com/curl/curl/releases/download/curl-${CURL_VERSION//./_}/curl-${CURL_VERSION}.tar.gz"

download_with_fallback "libzip-${LIBZIP_VERSION}.tar.gz" \
  "https://libzip.org/download/libzip-${LIBZIP_VERSION}.tar.gz" \
  "https://github.com/nih-at/libzip/releases/download/v${LIBZIP_VERSION}/libzip-${LIBZIP_VERSION}.tar.gz"

download_with_fallback "php-${PHP_VERSION}.tar.xz" \
  "https://www.php.net/distributions/php-${PHP_VERSION}.tar.xz" \
  "https://museum.php.net/php8/php-${PHP_VERSION}.tar.xz"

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

# 3. libiconv (needed for Android API 26 Bionic)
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

# 4. libxml2
if [[ ! -f "${STAGE_DIR}/lib/libxml2.a" ]]; then
  echo "=== Building libxml2 ${LIBXML2_VERSION} ==="
  rm -rf "${WORK_DIR}/libxml2-${LIBXML2_VERSION}"
  tar -xJf "${SRC_DIR}/libxml2-${LIBXML2_VERSION}.tar.xz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/libxml2-${LIBXML2_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" \
    CPPFLAGS="-I${STAGE_DIR}/include" \
    CFLAGS="-fPIC -O2 -I${STAGE_DIR}/include" \
    LDFLAGS="-L${STAGE_DIR}/lib" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --without-python \
      --without-lzma \
      --without-icu \
      --with-zlib="${STAGE_DIR}" \
      --with-iconv="${STAGE_DIR}"
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 5. Oniguruma (for mbstring)
if [[ ! -f "${STAGE_DIR}/lib/libonig.a" ]]; then
  echo "=== Building Oniguruma ${ONIGURUMA_VERSION} ==="
  rm -rf "${WORK_DIR}/onig-${ONIGURUMA_VERSION}"
  tar -xzf "${SRC_DIR}/onig-${ONIGURUMA_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/onig-${ONIGURUMA_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" CFLAGS="-fPIC -O2" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 6. libpng (for gd)
if [[ ! -f "${STAGE_DIR}/lib/libpng16.a" ]]; then
  echo "=== Building libpng ${LIBPNG_VERSION} ==="
  rm -rf "${WORK_DIR}/libpng-${LIBPNG_VERSION}"
  tar -xJf "${SRC_DIR}/libpng-${LIBPNG_VERSION}.tar.xz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/libpng-${LIBPNG_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" \
    CPPFLAGS="-I${STAGE_DIR}/include" \
    CFLAGS="-fPIC -O2 -I${STAGE_DIR}/include" \
    LDFLAGS="-L${STAGE_DIR}/lib" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --disable-tools \
      --disable-tests \
      --enable-arm-neon=yes
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 7. libcurl
if [[ ! -f "${STAGE_DIR}/lib/libcurl.a" ]]; then
  echo "=== Building curl ${CURL_VERSION} ==="
  rm -rf "${WORK_DIR}/curl-${CURL_VERSION}"
  tar -xzf "${SRC_DIR}/curl-${CURL_VERSION}.tar.gz" -C "${WORK_DIR}"
  pushd "${WORK_DIR}/curl-${CURL_VERSION}" >/dev/null
  CC="${CC}" AR="${AR}" RANLIB="${RANLIB}" \
    CPPFLAGS="-I${STAGE_DIR}/include" \
    CFLAGS="-fPIC -O2 -I${STAGE_DIR}/include" \
    LDFLAGS="-L${STAGE_DIR}/lib" \
    LIBS="-ldl" \
    ./configure \
      --host="${TARGET}" \
      --prefix="${STAGE_DIR}" \
      --enable-static \
      --disable-shared \
      --with-openssl="${STAGE_DIR}" \
      --with-zlib="${STAGE_DIR}" \
      --disable-ldap \
      --disable-ldaps \
      --without-libpsl \
      --without-nghttp2 \
      --without-zstd \
      --without-brotli \
      --without-libidn2 \
      --disable-manual
  make -j"${CPUS}"
  make install
  popd >/dev/null
fi

# 8. libzip
if [[ ! -f "${STAGE_DIR}/lib/libzip.a" ]]; then
  echo "=== Building libzip ${LIBZIP_VERSION} ==="
  rm -rf "${WORK_DIR}/libzip-${LIBZIP_VERSION}" "${WORK_DIR}/libzip-build"
  tar -xzf "${SRC_DIR}/libzip-${LIBZIP_VERSION}.tar.gz" -C "${WORK_DIR}"
  cmake -S "${WORK_DIR}/libzip-${LIBZIP_VERSION}" -B "${WORK_DIR}/libzip-build" \
    -DCMAKE_TOOLCHAIN_FILE="${NDK_HOME}/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="${ABI}" \
    -DANDROID_PLATFORM="android-${ANDROID_API}" \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX="${STAGE_DIR}" \
    -DCMAKE_PREFIX_PATH="${STAGE_DIR}" \
    -DZLIB_INCLUDE_DIR="${STAGE_DIR}/include" \
    -DZLIB_LIBRARY="${STAGE_DIR}/lib/libz.a" \
    -DOPENSSL_INCLUDE_DIR="${STAGE_DIR}/include" \
    -DOPENSSL_SSL_LIBRARY="${STAGE_DIR}/lib/libssl.a" \
    -DOPENSSL_CRYPTO_LIBRARY="${STAGE_DIR}/lib/libcrypto.a" \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DBUILD_SHARED_LIBS=OFF \
    -DENABLE_OPENSSL=ON \
    -DENABLE_GNUTLS=OFF \
    -DENABLE_MBEDTLS=OFF \
    -DENABLE_BZIP2=OFF \
    -DENABLE_LZMA=OFF \
    -DENABLE_ZSTD=OFF \
    -DBUILD_TOOLS=OFF \
    -DBUILD_REGRESS=OFF \
    -DBUILD_EXAMPLES=OFF \
    -DBUILD_DOC=OFF
  cmake --build "${WORK_DIR}/libzip-build" -j"${CPUS}"
  cmake --install "${WORK_DIR}/libzip-build"
fi

# 9. PHP 8.3 (CLI + PHP-FPM + OPcache)
echo "=== Building PHP ${PHP_VERSION} (CLI + FPM) for Android ${ABI} API ${ANDROID_API} ==="
rm -rf "${WORK_DIR}/php-${PHP_VERSION}"
tar -xJf "${SRC_DIR}/php-${PHP_VERSION}.tar.xz" -C "${WORK_DIR}"
pushd "${WORK_DIR}/php-${PHP_VERSION}" >/dev/null

# Ensure static libiconv + zlib + openssl resolve cleanly without -lpthread/-lrt
export CC="${CC}"
export CXX="${CXX}"
export AR="${AR}"
export RANLIB="${RANLIB}"
export NM="${NM}"
export CFLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include -Wno-unused-command-line-argument"
export CXXFLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include"
export CPPFLAGS="-I${STAGE_DIR}/include"
export LDFLAGS="-pie -Wl,--export-dynamic -L${STAGE_DIR}/lib"
export LIBS="-liconv -lssl -lcrypto -lz -lm -ldl"

export ac_cv_c_bigendian_php=no
export ac_cv_func_memfd_create=no
export ac_cv_func_getaddrinfo=yes
export php_cv_func_getaddrinfo=yes
export ac_cv_func_pread=yes
export ac_cv_func_pwrite=yes
export ac_cv_pwrite_pos=yes
export ac_cv_pread_pos=yes
export ac_cv_func_crypt_r=no
export ac_cv_crypt_blowfish=yes
export ac_cv_crypt_des=yes
export ac_cv_crypt_md5=yes
export ac_cv_crypt_sha256=yes
export ac_cv_crypt_sha512=yes
export ac_cv_func_utime_null=yes
export ac_cv_func_strnlen=yes
export ac_cv_func_strlcpy=yes
export ac_cv_func_strlcat=yes
export ac_cv_have_broken_glibc_fopen_append=no
export ac_cv_func_res_nsearch=no
export ac_cv_func___res_nsearch=no
export ac_cv_func_res_search=no
export ac_cv_func___res_search=no
export ac_cv_func_res_nclose=no
export ac_cv_func___res_nclose=no
export ac_cv_func_res_ndestroy=no
export ac_cv_func___res_ndestroy=no
export ac_cv_func_res_ninit=no
export ac_cv_func_res_nmkquery=no
export ac_cv_func_res_nsend=no
export ac_cv_func_dns_search=no
export ac_cv_func___dns_search=no
export ac_cv_func_dn_skipname=no
export ac_cv_func___dn_skipname=no
export ac_cv_func_dn_expand=no
export ac_cv_func___dn_expand=no
export ac_cv_func_explicit_bzero=no
export ac_cv_func_getdtablesize=no
export ac_cv_func_getlogin_r=no
export ac_cv_func_eaccess=no
export php_cv_shm_ipc=no
export php_cv_shm_mmap_anon=yes
export php_cv_shm_mmap_posix=no
export php_cv_have_pcre2_jit=no

./configure \
  --host="${TARGET}" \
  --prefix="${STAGE_DIR}/php" \
  --enable-cli \
  --enable-fpm \
  --disable-cgi \
  --disable-phpdbg \
  --disable-all \
  --disable-rpath \
  --with-config-file-path="/data/user/0/com.alpha10.webserver/files/a10/config/php" \
  --with-config-file-scan-dir="/data/user/0/com.alpha10.webserver/files/a10/config/php/conf.d" \
  --with-iconv="${STAGE_DIR}" \
  --with-openssl \
  --with-zlib \
  --with-curl \
  --with-libxml \
  --enable-dom \
  --enable-xml \
  --enable-simplexml \
  --enable-xmlreader \
  --enable-xmlwriter \
  --enable-ctype \
  --enable-fileinfo \
  --enable-filter \
  --enable-gd \
  --enable-mbstring \
  --enable-mysqlnd \
  --with-mysqli=mysqlnd \
  --enable-pdo \
  --with-pdo-mysql=mysqlnd \
  --enable-phar \
  --enable-posix \
  --enable-session \
  --enable-sockets \
  --enable-tokenizer \
  --with-zip \
  --enable-opcache \
  --disable-opcache-jit

# Android Bionic does not declare full POSIX resolv.h DNS functions (res_nclose/dn_skipname) for API 26
sed -i -E 's/^#define (HAVE_FULL_DNS_FUNCS|HAVE_DNS_SEARCH_FUNC|HAVE_RES_NSEARCH|HAVE_RES_SEARCH|HAVE_RES_NCLOSE|HAVE_RES_NDESTROY|HAVE_DN_SKIPNAME|HAVE_DN_EXPAND|HAVE_DNS_SEARCH|HAVE_GETDTABLESIZE) .*/\/* #undef \1 *\//' main/php_config.h

# Android Bionic does not provide getdtablesize(); use POSIX sysconf(_SC_OPEN_MAX)
sed -i 's/getdtablesize()/((int)sysconf(_SC_OPEN_MAX))/g' ext/standard/php_fopen_wrapper.c

# Android Bionic does not have separate libpthread/librt; remove any stray flags if generated
sed -i 's/-lpthread//g; s/-lrt//g' Makefile

make -j"${CPUS}" cli fpm modules || make -j"${CPUS}" cli fpm

if [[ ! -f "sapi/cli/php" || ! -f "sapi/fpm/php-fpm" ]]; then
  echo "ERROR: Expected PHP CLI and PHP-FPM binaries were not produced." >&2
  exit 1
fi

cp -f sapi/cli/php "${OUT_DIR}/liba10_php_cli.so"
cp -f sapi/fpm/php-fpm "${OUT_DIR}/liba10_php_fpm.so"
"${STRIP}" "${OUT_DIR}/liba10_php_cli.so"
"${STRIP}" "${OUT_DIR}/liba10_php_fpm.so"
chmod 755 "${OUT_DIR}/liba10_php_cli.so" "${OUT_DIR}/liba10_php_fpm.so"

if [[ -f "modules/opcache.so" ]]; then
  cp -f modules/opcache.so "${OUT_DIR}/liba10_opcache.so"
  "${STRIP}" "${OUT_DIR}/liba10_opcache.so"
  chmod 755 "${OUT_DIR}/liba10_opcache.so"
fi

echo "=== Verifying PHP ELF binaries ==="
for bin in "${OUT_DIR}/liba10_php_cli.so" "${OUT_DIR}/liba10_php_fpm.so"; do
  file "${bin}"
  file "${bin}" | grep -q "ARM aarch64"
  if [[ -x "${READELF}" ]]; then
    "${READELF}" -d "${bin}" | grep NEEDED || true
  fi
done

popd >/dev/null
echo "SUCCESS: Built PHP ${PHP_VERSION} CLI & FPM binaries in ${OUT_DIR}"
}

set +e
(
  set -euo pipefail
  build_main "$@"
) 2>&1 | tee -a "${BUILD_LOG}"
BUILD_RC="${PIPESTATUS[0]}"
set -e

if [[ "${BUILD_RC}" -ne 0 ]]; then
  print_build_error_summary "PHP ${PHP_VERSION}" "${BUILD_LOG}" "${BUILD_RC}"
  exit "${BUILD_RC}"
fi
