#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles Nginx + OpenSSL + PCRE2 + zlib for Android arm64-v8a (API 26+)
# Produces PIE ELF binary staged as liba10_nginx.so for jniLibs/nativeLibraryDir execution.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ANDROID_API="${ANDROID_API:-26}"
NGINX_VERSION="${NGINX_VERSION:-1.26.2}"
OPENSSL_VERSION="${OPENSSL_VERSION:-3.3.2}"
PCRE2_VERSION="${PCRE2_VERSION:-10.44}"
ZLIB_VERSION="${ZLIB_VERSION:-1.3.1}"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  exit 1
fi

HOST_TAG="linux-x86_64"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
TARGET_TRIPLE="aarch64-linux-android"

export CC="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${ANDROID_API}-clang"
export CXX="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${ANDROID_API}-clang++"
export AR="${TOOLCHAIN}/bin/llvm-ar"
export RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
export STRIP="${TOOLCHAIN}/bin/llvm-strip"
export LD="${TOOLCHAIN}/bin/ld.lld"

WORK_DIR="${REPO_ROOT}/native/work/nginx-arm64"
SRC_DIR="${WORK_DIR}/src"
STAGE_DIR="${WORK_DIR}/stage"
OUT_DIR="${REPO_ROOT}/native/out/arm64-v8a"

mkdir -p "${SRC_DIR}" "${STAGE_DIR}" "${OUT_DIR}"

NPROC="$(nproc 2>/dev/null || echo 4)"

fetch_tarball() {
  local url="$1"
  local file="$2"
  local fallback_url="${3:-}"
  if [[ ! -f "${SRC_DIR}/${file}" ]]; then
    echo "Downloading ${file}..."
    if ! curl -fsSL --retry 3 -o "${SRC_DIR}/${file}" "${url}"; then
      if [[ -n "${fallback_url}" ]]; then
        echo "Primary URL failed, trying fallback for ${file}..."
        curl -fsSL --retry 3 -o "${SRC_DIR}/${file}" "${fallback_url}"
      else
        return 1
      fi
    fi
  fi
}

fetch_tarball \
  "https://github.com/madler/zlib/releases/download/v${ZLIB_VERSION}/zlib-${ZLIB_VERSION}.tar.gz" \
  "zlib-${ZLIB_VERSION}.tar.gz" \
  "https://zlib.net/fossils/zlib-${ZLIB_VERSION}.tar.gz"
fetch_tarball "https://github.com/PCRE2Project/pcre2/releases/download/pcre2-${PCRE2_VERSION}/pcre2-${PCRE2_VERSION}.tar.gz" "pcre2-${PCRE2_VERSION}.tar.gz"
fetch_tarball "https://github.com/openssl/openssl/releases/download/openssl-${OPENSSL_VERSION}/openssl-${OPENSSL_VERSION}.tar.gz" "openssl-${OPENSSL_VERSION}.tar.gz"
fetch_tarball "https://nginx.org/download/nginx-${NGINX_VERSION}.tar.gz" "nginx-${NGINX_VERSION}.tar.gz"

echo "=== Building zlib ${ZLIB_VERSION} ==="
rm -rf "${WORK_DIR}/zlib-${ZLIB_VERSION}"
tar -xzf "${SRC_DIR}/zlib-${ZLIB_VERSION}.tar.gz" -C "${WORK_DIR}"
pushd "${WORK_DIR}/zlib-${ZLIB_VERSION}" >/dev/null
CFLAGS="-fPIC -O2" ./configure --static --prefix="${STAGE_DIR}"
make -j"${NPROC}"
make install
popd >/dev/null

echo "=== Building PCRE2 ${PCRE2_VERSION} ==="
rm -rf "${WORK_DIR}/pcre2-${PCRE2_VERSION}"
tar -xzf "${SRC_DIR}/pcre2-${PCRE2_VERSION}.tar.gz" -C "${WORK_DIR}"
pushd "${WORK_DIR}/pcre2-${PCRE2_VERSION}" >/dev/null
CFLAGS="-fPIC -O2" ./configure \
  --host="${TARGET_TRIPLE}" \
  --prefix="${STAGE_DIR}" \
  --disable-shared \
  --enable-static \
  --enable-pcre2-8 \
  --disable-cpp
make -j"${NPROC}"
make install
popd >/dev/null

echo "=== Building OpenSSL ${OPENSSL_VERSION} ==="
rm -rf "${WORK_DIR}/openssl-${OPENSSL_VERSION}"
tar -xzf "${SRC_DIR}/openssl-${OPENSSL_VERSION}.tar.gz" -C "${WORK_DIR}"
pushd "${WORK_DIR}/openssl-${OPENSSL_VERSION}" >/dev/null
export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}"
PATH="${TOOLCHAIN}/bin:${PATH}" ./Configure android-arm64 \
  -D__ANDROID_API__="${ANDROID_API}" \
  no-shared no-tests \
  --prefix="${STAGE_DIR}" \
  --libdir=lib \
  --openssldir="${STAGE_DIR}/ssl"
PATH="${TOOLCHAIN}/bin:${PATH}" make -j"${NPROC}" build_libs
PATH="${TOOLCHAIN}/bin:${PATH}" make install_dev
popd >/dev/null

echo "=== Staged Libraries ==="
ls -la "${STAGE_DIR}/lib" || true

echo "=== Preparing Nginx ${NGINX_VERSION} for Android NDK Cross-Compilation ==="
rm -rf "${WORK_DIR}/nginx-${NGINX_VERSION}"
tar -xzf "${SRC_DIR}/nginx-${NGINX_VERSION}.tar.gz" -C "${WORK_DIR}"
pushd "${WORK_DIR}/nginx-${NGINX_VERSION}" >/dev/null

# Patch Nginx configure probes for aarch64-linux-android cross-compilation
python3 - <<'PYEOF'
from pathlib import Path

# 1. Patch auto/types/sizeof for LP64 aarch64
sizeof_path = Path("auto/types/sizeof")
sizeof_patched = """
echo $ngx_n "checking for $ngx_type size ...$ngx_c"
echo >> $NGX_AUTOCONF_ERR
echo "checking for $ngx_type size" >> $NGX_AUTOCONF_ERR
case "$ngx_type" in
    "int"|"sig_atomic_t") ngx_size=4 ;;
    "long"|"long long"|"void *"|"size_t"|"off_t"|"time_t") ngx_size=8 ;;
    *) ngx_size=8 ;;
esac
echo " $ngx_size bytes"
case $ngx_size in
    4)
        ngx_max_value=2147483647
        ngx_max_len='(sizeof("-2147483648") - 1)'
    ;;
    8)
        ngx_max_value=9223372036854775807LL
        ngx_max_len='(sizeof("-9223372036854775808") - 1)'
    ;;
    *)
        echo "$0: error: unsupported size $ngx_size for $ngx_type"
        exit 1
    ;;
esac
"""
sizeof_path.write_text(sizeof_patched)

# 2. Patch auto/endianness for little-endian aarch64
endian_path = Path("auto/endianness")
endian_path.write_text("""
echo $ngx_n "checking for system byte ordering ...$ngx_c"
echo " little endian"
have=NGX_HAVE_LITTLE_ENDIAN . auto/have
ngx_endian=little
""")

# 3. Patch auto/feature to compile-check instead of running target ELF on build host
feat_path = Path("auto/feature")
feat_src = feat_path.read_text()

target_exec = "if /bin/sh -c $NGX_AUTOTEST >> $NGX_AUTOCONF_ERR 2>&1; then"
if target_exec not in feat_src:
    raise RuntimeError(f"Unexpected auto/feature format: '{target_exec}' not found")

feat_src_new = feat_src.replace(target_exec, "if true; then")
feat_src_new = feat_src_new.replace("`$NGX_AUTOTEST`", "135")

feat_path.write_text(feat_src_new)
PYEOF

# Disable features unavailable on Android Bionic API 26 (glob, crypt, crypt_r, sys_nerr)
# and remove -lpthread because pthread is built into Android Bionic libc
python3 - <<'PYEOF'
from pathlib import Path
unix_path = Path("auto/unix")
unix_src = unix_path.read_text()
unix_src = unix_src.replace('ngx_feature="sys_nerr"', 'ngx_feature="sys_nerr_disabled_for_android"')
unix_src = unix_src.replace('ngx_feature="_sys_nerr"', 'ngx_feature="_sys_nerr_disabled_for_android"')
unix_src = unix_src.replace('ngx_feature="glob()"', 'ngx_feature="glob_disabled_api26"')
unix_src = unix_src.replace('ngx_feature="crypt_r()"', 'ngx_feature="crypt_r_disabled_android"')
unix_src = unix_src.replace('ngx_feature="crypt()"', 'ngx_feature="crypt_disabled_android"')
unix_src = unix_src.replace('-lpthread', '')
unix_path.write_text(unix_src)

threads_path = Path("auto/threads")
threads_src = threads_path.read_text()
threads_src = threads_src.replace('CORE_LIBS="$CORE_LIBS -lpthread"', '# pthread is built into Android Bionic libc')
threads_src = threads_src.replace('NGX_LIBPTHREAD="-lpthread"', 'NGX_LIBPTHREAD=""')
threads_path.write_text(threads_src)
PYEOF

# Provide PCRE2, OpenSSL & zlib via staged include/lib flags directly
CC_OPT="-fPIC -fPIE -O2 -DNGX_SYS_NERR=135 -Wno-deprecated-declarations -Wno-unused-parameter -I${STAGE_DIR}/include"
LD_OPT="-pie -L${STAGE_DIR}/lib -L${STAGE_DIR}/lib64"

if ! ./configure \
  --prefix="runtime/nginx" \
  --conf-path="conf/nginx.conf" \
  --pid-path="temp/nginx.pid" \
  --error-log-path="logs/error.log" \
  --http-log-path="logs/access.log" \
  --http-client-body-temp-path="temp/client_body" \
  --http-proxy-temp-path="temp/proxy" \
  --http-fastcgi-temp-path="temp/fastcgi" \
  --http-uwsgi-temp-path="temp/uwsgi" \
  --http-scgi-temp-path="temp/scgi" \
  --with-cc="${CC}" \
  --with-cc-opt="${CC_OPT}" \
  --with-ld-opt="${LD_OPT}" \
  --with-http_ssl_module \
  --with-http_v2_module \
  --with-http_realip_module \
  --with-http_stub_status_module \
  --with-threads \
  --with-pcre; then
  echo "=== tail -n 100 objs/autoconf.err ===" >&2
  tail -n 100 objs/autoconf.err >&2 || true
  exit 1
fi

# Force static linking for PCRE2, OpenSSL, and zlib to keep binary self-contained
sed -i "s|-lpcre2-8|${STAGE_DIR}/lib/libpcre2-8.a|g" objs/Makefile || true
sed -i "s|-lssl -lcrypto|${STAGE_DIR}/lib/libssl.a ${STAGE_DIR}/lib/libcrypto.a|g" objs/Makefile || true
sed -i "s|-lz|${STAGE_DIR}/lib/libz.a|g" objs/Makefile || true

make -j"${NPROC}"

"${STRIP}" --strip-unneeded objs/nginx
cp objs/nginx "${OUT_DIR}/liba10_nginx.so"
chmod 755 "${OUT_DIR}/liba10_nginx.so"
popd >/dev/null

echo "Nginx Android arm64-v8a build complete: ${OUT_DIR}/liba10_nginx.so"
