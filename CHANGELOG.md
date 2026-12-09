# Changelog

## [0.1.0] - Phase 01: Foundation (In Progress)
### Added
- Clean modular Android Gradle project (`com.alpha10.webserver`, `minSdk 26`, `targetSdk 34`, `arm64-v8a`).
- Domain layer (`ServerEngine`, `EngineType`, `EngineState`, `EngineStatus`, `LogEntry`, `RuntimePackageManifest`).
- Infrastructure storage initializer (`files/a10/` directory layout) and redacted file/stream logger (`A10Logger`).
- Native C++ JNI Process Supervisor (`liba10_core.so`) via Android NDK + CMake for POSIX daemon spawning, process liveness checks, and graceful termination.
- Cross-compilation pipeline for Nginx 1.26.2 + OpenSSL 3.3.2 + PCRE2 10.44 + zlib 1.3.1 (`arm64-v8a`) packaged via `jniLibs` (`liba10_nginx.so`).
- `NginxEngine` with real `nginx -t` config validation, PID tracking, port conflict verification, and offline default static website.
- Offline ZIP Runtime Package installer with Zip-Slip protection and SHA-256 manifest checksum verification.
- Android Foreground Service (`A10ServerForegroundService`) with notification controls.
- Jetpack Compose Dark UI: Dashboard, Live Logs Viewer, and Settings/Diagnostics.
- GitHub Actions CI workflows (`nginx-build.yml`, `android-build.yml`) with Debug APK and optional Secret-based Release APK signing.
