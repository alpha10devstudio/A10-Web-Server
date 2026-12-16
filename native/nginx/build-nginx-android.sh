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

WORK_DIR="${REPO_ROOT}/native/work/nginx-arm64"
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

# 4. Patch Linux/Unix Bionic incompatibilities (no crypt.h, no libcrypt, no API <28 glob)
python3 - <<'PYEOF'
from pathlib import Path
import re

# 4a. Remove <crypt.h> and use <fnmatch.h> instead of <glob.h> in ngx_linux_config.h
linux_cfg = Path("src/os/unix/ngx_linux_config.h")
cfg_src = linux_cfg.read_text()
cfg_src = cfg_src.replace("#include <crypt.h>", "/* crypt.h unavailable on Android Bionic */")
cfg_src = cfg_src.replace("#include <glob.h>", "#include <fnmatch.h>")
linux_cfg.write_text(cfg_src)

# 4b. Replace ngx_libc_crypt in ngx_user.c (Nginx internal $apr1$/{SHA}/{SSHA}/{PLAIN} still work)
user_c = Path("src/os/unix/ngx_user.c")
user_c.write_text("""
#include <ngx_config.h>
#include <ngx_core.h>

#if (NGX_CRYPT)
ngx_int_t
ngx_libc_crypt(ngx_pool_t *pool, u_char *key, u_char *salt, u_char **encrypted)
{
    ngx_log_error(NGX_LOG_CRIT, pool->log, 0,
                  "system crypt() is unavailable on Android Bionic; use $apr1$, {SHA}, {SSHA}, or {PLAIN}");
    return NGX_ERROR;
}
#endif
""")

# 4c. Replace glob_t in ngx_files.h with Bionic API 26 compatible struct
files_h = Path("src/os/unix/ngx_files.h")
fh_src = files_h.read_text()
fh_src_new = re.sub(
    r"typedef struct \{\s*size_t\s+n;\s*glob_t\s+pglob;[^}]+\} ngx_glob_t;",
    """typedef struct {
    size_t                       n;
    char                       **paths;
    size_t                       count;
    u_char                      *pattern;
    ngx_log_t                   *log;
    ngx_uint_t                   test;
} ngx_glob_t;""",
    fh_src,
    flags=re.S
)
if fh_src_new == fh_src:
    raise RuntimeError("Failed to patch ngx_glob_t in ngx_files.h")
files_h.write_text(fh_src_new)

# 4d. Replace glob()/globfree() in ngx_files.c with opendir/readdir/fnmatch (API 21+)
# IMPORTANT: use raw string + lambda replacement so '\\0' is never unescaped into a null byte
files_c = Path("src/os/unix/ngx_files.c")
fc_src = files_c.read_text()
glob_impl = r"""ngx_int_t
ngx_open_glob(ngx_glob_t *gl)
{
    const char *pat = (const char *) gl->pattern;
    const char *slash = strrchr(pat, '/');
    char *dir_path = NULL;
    const char *file_pat = pat;

    gl->n = 0;
    gl->count = 0;
    gl->paths = NULL;

    if (slash != NULL) {
        size_t dir_len = (size_t) (slash - pat);
        if (dir_len == 0) {
            dir_path = strdup("/");
        } else {
            dir_path = (char *) malloc(dir_len + 1);
            if (!dir_path) return NGX_ERROR;
            memcpy(dir_path, pat, dir_len);
            dir_path[dir_len] = '\0';
        }
        file_pat = slash + 1;
    } else {
        dir_path = strdup(".");
        if (!dir_path) return NGX_ERROR;
    }

    DIR *d = opendir(dir_path);
    if (!d) {
        free(dir_path);
        return gl->test ? NGX_OK : NGX_ERROR;
    }

    size_t cap = 0;
    struct dirent *ent;
    while ((ent = readdir(d)) != NULL) {
        if (strcmp(ent->d_name, ".") == 0 || strcmp(ent->d_name, "..") == 0) {
            continue;
        }
        if (fnmatch(file_pat, ent->d_name, FNM_PERIOD) == 0) {
            size_t plen = strlen(dir_path) + 1 + strlen(ent->d_name) + 1;
            char *full = (char *) malloc(plen);
            if (!full) {
                closedir(d);
                free(dir_path);
                return NGX_ERROR;
            }
            if (strcmp(dir_path, "/") == 0) {
                snprintf(full, plen, "/%s", ent->d_name);
            } else {
                snprintf(full, plen, "%s/%s", dir_path, ent->d_name);
            }
            if (gl->count == cap) {
                size_t new_cap = cap == 0 ? 8 : cap * 2;
                char **tmp = (char **) realloc(gl->paths, new_cap * sizeof(char *));
                if (!tmp) {
                    free(full);
                    closedir(d);
                    free(dir_path);
                    return NGX_ERROR;
                }
                gl->paths = tmp;
                cap = new_cap;
            }
            gl->paths[gl->count++] = full;
        }
    }

    closedir(d);
    free(dir_path);
    return NGX_OK;
}


ngx_int_t
ngx_read_glob(ngx_glob_t *gl, ngx_str_t *name)
{
    if (gl->n < gl->count) {
        name->len = (size_t) ngx_strlen(gl->paths[gl->n]);
        name->data = (u_char *) gl->paths[gl->n];
        gl->n++;
        return NGX_OK;
    }

    return NGX_DONE;
}


void
ngx_close_glob(ngx_glob_t *gl)
{
    size_t i;
    if (gl->paths) {
        for (i = 0; i < gl->count; i++) {
            free(gl->paths[i]);
        }
        free(gl->paths);
        gl->paths = NULL;
    }
    gl->count = 0;
    gl->n = 0;
}"""

fc_src_new = re.sub(
    r"ngx_int_t\s+ngx_open_glob\(ngx_glob_t \*gl\).*?void\s+ngx_close_glob\(ngx_glob_t \*gl\)\s*\{[^}]*\}",
    lambda _: glob_impl,
    fc_src,
    flags=re.S
)
if fc_src_new == fc_src:
    raise RuntimeError("Failed to patch ngx_open_glob in ngx_files.c")
files_c.write_text(fc_src_new)

# 4e. Avoid upstream -Werror aborting on benign NDK Clang 17 warnings
clang_auto = Path("auto/cc/clang")
clang_src = clang_auto.read_text()
clang_src = clang_src.replace('CFLAGS="$CFLAGS -Werror"', '# -Werror disabled for NDK cross-compile')
clang_auto.write_text(clang_src)

# 4f. Fix NDK r26 <linux/eventpoll.h> (__poll_t) cast inside #if preprocessor checks
epoll_c = Path("src/event/modules/ngx_epoll_module.c")
ep_src = epoll_c.read_text()
ep_src_new = ep_src.replace(
    "#if (NGX_READ_EVENT != EPOLLIN|EPOLLRDHUP)\n        events = EPOLLIN|EPOLLRDHUP;\n#endif",
    "/* Android NDK defines EPOLLIN with (__poll_t) cast; NGX_READ_EVENT == (EPOLLIN|EPOLLRDHUP) */"
).replace(
    "#if (NGX_WRITE_EVENT != EPOLLOUT)\n        events = EPOLLOUT;\n#endif",
    "/* Android NDK defines EPOLLOUT with (__poll_t) cast; NGX_WRITE_EVENT == EPOLLOUT */"
)
if ep_src_new == ep_src:
    raise RuntimeError("Failed to patch ngx_epoll_module.c #if EPOLL checks")
epoll_c.write_text(ep_src_new)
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
}

set +e
(
  set -euo pipefail
  build_main "$@"
) 2>&1 | tee -a "${BUILD_LOG}"
BUILD_RC="${PIPESTATUS[0]}"
set -e

if [[ "${BUILD_RC}" -ne 0 ]]; then
  print_build_error_summary "Nginx ${NGINX_VERSION}" "${BUILD_LOG}" "${BUILD_RC}"
  exit "${BUILD_RC}"
fi
