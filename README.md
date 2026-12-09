# A10 Web Server

**Your Android. Your Server.**  
Developed by **Alpha 10 Dev Studio**

A10 Web Server is a modular, offline-first native Android Web Hosting and Development Environment built with Kotlin, Jetpack Compose, Android NDK (C++/CMake), and GitHub Actions.

## Architecture & Tech Stack
- **Package ID:** `com.alpha10.webserver`
- **Target / Min SDK:** Android 14 (API 34) / Android 8.0 (API 26)
- **Primary ABI:** `arm64-v8a`
- **UI:** Jetpack Compose (Material 3, Dark Theme)
- **Architecture:** Clean Modular MVVM + Repository (`presentation`, `application`, `domain`, `infrastructure`, `service`)
- **Native Core:** C++20 JNI Process Supervisor (`liba10_core.so`) + NDK-compiled Nginx (`liba10_nginx.so` with OpenSSL, PCRE2, zlib)

## Release Signing (GitHub Actions)
Configure these repository secrets under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded release `.keystore` file
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Signing key alias
- `KEY_PASSWORD`: Signing key password

Generate a release keystore safely (for example in Termux on Android):
```bash
keytool -genkey -v -keystore a10-release.keystore -alias a10key -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 a10-release.keystore > keystore.base64.txt
```
Store `a10-release.keystore` securely offline—losing the keystore prevents future signed updates.

## Documentation
- [Technical Foundation Document v1.0.0](docs/Technical_Foundation_Document_v1.0.0.txt)
- [Offline-First Requirements](docs/Offline_First_Requirements.txt)
- [Changelog](CHANGELOG.md)
