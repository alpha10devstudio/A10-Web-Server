# Changelog

## [0.5.0] - Phase 05: MySQL (Experimental)
### Added
- Native Android NDK `arm64-v8a` cross-compilation pipeline (`mysql-build.yml`, `build-mysql-android.sh`, `android-build.yml`) for MySQL `8.0.40` Community Server (`liba10_mysqld.so`, `liba10_mysql.so`, `liba10_mysqldump.so`) with bundled offline `mysql-share` error messages (`english/errmsg.sys`) and two-stage host-tools cross-compile workflow.
- `MySqlEngine`, `MySqlConfigGenerator`, and `MySqlSettings` with strict storage isolation under `files/a10/database/mysql/`, default localhost port `3307` (`127.0.0.1`), protected `chmod 0600` admin defaults file (`.a10_mysql_client.cnf`), Android-safe InnoDB configuration (`innodb_use_native_aio=0`, `innodb_flush_method=fsync`, `innodb_redo_log_capacity`), and MySQL 8.0 `ALTER USER` / `mysql.user` credential & privilege compatibility.
- Full `MySQL (Experimental)` engine controls and dual-engine Databases, Users & Privileges, SQL Runner, `mysqldump` Backups, SAF `.sql` Export/Import, Error Logs, Diagnostics, Settings `my.cnf`, Console `--validate` & `mysql` log filters, and Foreground Service tracking across `ServerCoreManager`, `DatabaseScreen`, `DashboardScreen`, `SettingsScreen`, and `ConsoleScreen`.
- Unit tests in `MySqlConfigGeneratorTest`.

## [0.4.0] - Phase 04: MariaDB Database
### Added
- Native Android NDK `arm64-v8a` cross-compilation pipeline (`mariadb-build.yml`, `build-mariadb-android.sh`, `android-build.yml`) for MariaDB `10.11.10` (`liba10_mariadbd.so`, `liba10_mariadb.so`, `liba10_mariadb_dump.so`) with bundled offline `mariadb-share` assets (`errmsg.sys` and bootstrap system table SQL).
- Native C++ JNI `nativeExecWithIo` helper in `liba10_core.so` for shell-free stdin/stdout file redirection when bootstrapping MariaDB, executing SQL batches, and importing `.sql` dumps.
- `MariaDbEngine`, `MariaDbConfigGenerator`, and `MariaDbInputValidator` with strictly isolated storage under `files/a10/database/mariadb/`, localhost default binding (`127.0.0.1:3306`), protected `chmod 0600` admin defaults file (`.a10_client.cnf`), and Android-safe InnoDB settings (`innodb_use_native_aio=0`, `innodb_flush_method=fsync`).
- Full Database Manager UI (`DatabaseScreen`) with Engines, Databases, Users, SQL Runner, and Backups & Logs tabs, schema/user/privilege management, table inspector, root password configuration, logical `.sql` backup/restore, SAF `.sql` export/import, and `my.cnf` editor in Settings.
- Unit tests in `MariaDbInputValidatorTest` and `MariaDbConfigGeneratorTest`.

## [0.3.0] - Phase 03: Apache HTTP Server
### Added
- Cross-compilation pipeline for Apache HTTP Server `2.4.62` (`APR 1.7.5`, `APR-util 1.6.3`, `Expat 2.6.4`, `PCRE2 10.44`, `OpenSSL 3.3.2`, `zlib 1.3.1`) targeting `arm64-v8a` (`liba10_apache.so`).
- Standalone `apache-build.yml` GitHub Actions workflow and `build-native-apache` integration inside `android-build.yml`.
- `ApacheEngine` and `ApacheConfigGenerator` generating unprivileged Android `httpd.conf`, `Mutex fcntl:`, per-site VirtualHost files (`config/apache/vhosts/*.conf`), `.htaccess` (`AllowOverride All`/`None`), `Options Indexes`, `mod_rewrite`, `mod_headers`, `mod_deflate`, `mod_status`, and `mod_proxy_fcgi` integration with PHP-FPM (`php-fpm.sock`).
- Offline self-signed X.509 SSL certificate generation using embedded PHP OpenSSL and Apache HTTPS VirtualHost support (`mod_ssl`, default port `8443`).
- Mutual-exclusion HTTP engine selector (`Nginx Only` vs `Apache Only`) across `ServerCoreManager`, `DashboardScreen`, `SitesScreen`, `WebsiteDetailsScreen`, `SettingsScreen`, `ConsoleScreen`, and `A10ServerForegroundService`.
- Unit tests in `ApacheConfigGeneratorTest` and extended `WebsiteRegistryRepositoryTest`.

## [0.2.0] - Phase 02: PHP 8.3 Runtime
### Added
- Native Android NDK `arm64-v8a` cross-compilation pipeline (`php-build.yml`, `build-php-android.sh`) for PHP `8.3.14` CLI (`liba10_php.so`) and PHP-FPM (`liba10_php_fpm.so`) with `OPcache`, `OpenSSL`, `cURL`, `mbstring`, `PDO SQLite`, `SQLite3`, `GD`, `Zip`, `BCMath`, `Exif`, `Fileinfo`, and `Intl`.
- `PhpCliEngine`, `PhpFpmEngine`, `PhpConfigGenerator`, SAF folder project management, file editor, PHP-FPM Unix socket integration with Nginx, and `php.ini` configuration UI.

## [0.1.0] - Phase 01: Foundation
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

