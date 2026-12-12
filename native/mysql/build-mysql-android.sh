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

mkdir -p "${SRC_DIR}" "${STAGE_DIR}" "${OUT_DIR}" "${OUT_SHARE_DIR}/english"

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
      --enable-termcap
  make -j"${CPUS}"
  make install
  if [[ -f "${STAGE_DIR}/lib/libncurses.a" && ! -f "${STAGE_DIR}/lib/libtinfo.a" ]]; then
    ln -sf libncurses.a "${STAGE_DIR}/lib/libtinfo.a"
  fi
  popd >/dev/null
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
python3 - <<PYEOF
import pathlib

src = pathlib.Path("${MYSQL_SRC}")

os_cmake_dir = src / "cmake" / "os"
android_cmake = os_cmake_dir / "Android.cmake"
if os_cmake_dir.is_dir():
    android_cmake.write_text(
        "# Android NDK Bionic compatibility rules for A10 Web Server\n"
        "SET(LINUX 1)\n"
        "ADD_DEFINITIONS(-D_GNU_SOURCE -DMYSQL_ANDROID_BUILD)\n"
        "SET(LIBPTHREAD \"\")\n"
        "SET(LIBRT \"\")\n"
        "SET(LIBCRYPT \"\")\n"
        "SET(LIBNSL \"\")\n"
        "SET(LIBRESOLV \"\")\n"
    )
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
  -DWITH_AUTHENTICATION_OCI=OFF \
  -DWITH_AUTHENTICATION_CLIENT_PLUGINS=OFF \
  -DWITH_NUMA=OFF

cmake --build "${HOST_BUILD_DIR}" --target \
  comp_err comp_client_err comp_sql gen_lex_hash gen_lex_token gen_pfs_lex_token \
  -j"${CPUS}"

# Export host tools into a cross-compilation import file if MySQL did not auto-generate one
IMPORT_CMAKE="${HOST_BUILD_DIR}/a10_import_executables.cmake"
cat > "${IMPORT_CMAKE}" <<EOF
# Auto-generated host import executables for MySQL 8.0 Android cross-compile
EOF
for tool in comp_err comp_client_err comp_sql gen_lex_hash gen_lex_token gen_pfs_lex_token json_schema_embedder uca9dump; do
  if cmake --build "${HOST_BUILD_DIR}" --target "${tool}" -j"${CPUS}" >/dev/null 2>&1 || true; then
    TOOL_BIN="$(find "${HOST_BUILD_DIR}/runtime_output_directory" "${HOST_BUILD_DIR}" -maxdepth 4 -type f -name "${tool}" -executable -print -quit 2>/dev/null || true)"
    if [[ -n "${TOOL_BIN}" ]]; then
      cat >> "${IMPORT_CMAKE}" <<EOF
IF(NOT TARGET ${tool})
  ADD_EXECUTABLE(${tool} IMPORTED)
  SET_TARGET_PROPERTIES(${tool} PROPERTIES IMPORTED_LOCATION "${TOOL_BIN}")
ENDIF()
EOF
    fi
  fi
done

# 6. Stage 2: Cross-compile MySQL server, client & mysqldump for Android arm64-v8a
echo "=== Stage 2: Cross-compiling MySQL ${MYSQL_VERSION} for Android ${ABI} API ${ANDROID_API} ==="
ANDROID_COMMON_FLAGS="-fPIC -fPIE -O2 -I${STAGE_DIR}/include -D_GNU_SOURCE -Wno-unused-command-line-argument"

cmake -S "${MYSQL_SRC}" -B "${TARGET_BUILD_DIR}" \
  -DCMAKE_TOOLCHAIN_FILE="${TOOLCHAIN_CMAKE}" \
  -DANDROID_ABI="${ABI}" \
  -DANDROID_PLATFORM="android-${ANDROID_API}" \
  -DANDROID_STL=c++_static \
  -DFORCE_UNSUPPORTED_COMPILER=ON \
  -DWITH_BOOST="${BOOST_DIR}" \
  -C "${IMPORT_CMAKE}" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="/data/user/0/com.alpha10.webserver/files/a10/runtime/mysql" \
  -DCMAKE_PREFIX_PATH="${STAGE_DIR}" \
  -DCMAKE_C_FLAGS="${ANDROID_COMMON_FLAGS}" \
  -DCMAKE_CXX_FLAGS="${ANDROID_COMMON_FLAGS}" \
  -DCMAKE_EXE_LINKER_FLAGS="-pie -L${STAGE_DIR}/lib" \
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  -DSTACK_DIRECTION=-1 \
  -DHAVE_GETTID=1 \
  -DHAVE_FDATASYNC=1 \
  -DHAVE_POSIX_FALLOCATE=1 \
  -DHAVE_POLL_FINE_EXITCODE=0 \
  -DWITH_SSL=system \
  -DOPENSSL_ROOT_DIR="${STAGE_DIR}" \
  -DOPENSSL_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DOPENSSL_SSL_LIBRARY="${STAGE_DIR}/lib/libssl.a" \
  -DOPENSSL_CRYPTO_LIBRARY="${STAGE_DIR}/lib/libcrypto.a" \
  -DWITH_ZLIB=system \
  -DZLIB_INCLUDE_DIR="${STAGE_DIR}/include" \
  -DZLIB_LIBRARY="${STAGE_DIR}/lib/libz.a" \
  -DWITH_ZSTD=bundled \
  -DWITH_LZ4=bundled \
  -DWITH_ICU=bundled \
  -DWITH_LIBEVENT=bundled \
  -DWITH_RE2=bundled \
  -DWITH_EDITLINE=bundled \
  -DCURSES_INCLUDE_PATH="${STAGE_DIR}/include" \
  -DCURSES_LIBRARY="${STAGE_DIR}/lib/libncurses.a" \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_ROUTER=OFF \
  -DWITH_MYSQLX=OFF \
  -DWITH_NDB=OFF \
  -DWITH_NDBCLUSTER_STORAGE_ENGINE=OFF \
  -DWITH_RAPID=OFF \
  -DWITH_LIBWRAP=OFF \
  -DWITH_NUMA=OFF \
  -DWITH_JEMALLOC=OFF \
  -DWITH_TCMALLOC=OFF \
  -DWITH_VALGRIND=OFF \
  -DWITH_AUTHENTICATION_LDAP=OFF \
  -DWITH_AUTHENTICATION_KERBEROS=OFF \
  -DWITH_AUTHENTICATION_FIDO=OFF \
  -DWITH_AUTHENTICATION_OCI=OFF \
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

cmake --build "${TARGET_BUILD_DIR}" --target mysqld mysql mysqldump -j"${CPUS}"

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
