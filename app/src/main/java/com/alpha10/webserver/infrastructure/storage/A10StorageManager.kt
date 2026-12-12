package com.alpha10.webserver.infrastructure.storage

import android.content.Context
import java.io.File
import java.security.MessageDigest

class A10StorageManager(private val context: Context) {

    val rootDir: File = File(context.filesDir, "a10")
    val runtimeDir: File = File(rootDir, "runtime")
    val nginxRuntimeDir: File = File(runtimeDir, "nginx")
    val apacheRuntimeDir: File = File(runtimeDir, "apache")
    val phpRuntimeDir: File = File(runtimeDir, "php")
    val mariadbRuntimeDir: File = File(runtimeDir, "mariadb")
    val mariadbShareDir: File = File(mariadbRuntimeDir, "share")
    val mysqlRuntimeDir: File = File(runtimeDir, "mysql")
    val mysqlShareDir: File = File(mysqlRuntimeDir, "share")

    val websitesDir: File = File(rootDir, "websites")
    val defaultWebsiteDir: File = File(websitesDir, "default")

    val databaseDir: File = File(rootDir, "database")
    val mariadbDataDir: File = File(databaseDir, "mariadb/data")
    val mariadbConfigDir: File = File(databaseDir, "mariadb/config")
    val mariadbLogsDir: File = File(databaseDir, "mariadb/logs")
    val mysqlDataDir: File = File(databaseDir, "mysql/data")
    val mysqlConfigDir: File = File(databaseDir, "mysql/config")
    val mysqlLogsDir: File = File(databaseDir, "mysql/logs")

    val configDir: File = File(rootDir, "config")
    val nginxConfigDir: File = File(configDir, "nginx")
    val apacheConfigDir: File = File(configDir, "apache")
    val apacheVhostsDir: File = File(apacheConfigDir, "vhosts")
    val apacheSslDir: File = File(apacheConfigDir, "ssl")
    val phpConfigDir: File = File(configDir, "php")

    val logsDir: File = File(rootDir, "logs")
    val backupsDir: File = File(rootDir, "backups")
    val mariadbBackupsDir: File = File(backupsDir, "mariadb")
    val mysqlBackupsDir: File = File(backupsDir, "mysql")
    val tempDir: File = File(rootDir, "temp")
    val nginxTempDir: File = File(tempDir, "nginx")
    val apacheTempDir: File = File(tempDir, "apache")
    val apacheLocksDir: File = File(apacheTempDir, "locks")
    val phpTempDir: File = File(tempDir, "php")
    val phpSessionDir: File = File(phpTempDir, "sessions")
    val phpOpcacheDir: File = File(phpTempDir, "opcache")
    val mariadbTempDir: File = File(tempDir, "mariadb")
    val mysqlTempDir: File = File(tempDir, "mysql")
    val metadataDir: File = File(rootDir, "metadata")

    val nativeLibraryDir: File
        get() = File(context.applicationInfo.nativeLibraryDir)

    fun getNativeLibraryFile(libraryFileName: String): File =
        File(nativeLibraryDir, libraryFileName)

    fun ensureDirectoryLayout(): Result<Unit> = runCatching {
        val requiredDirs = listOf(
            rootDir,
            runtimeDir,
            nginxRuntimeDir,
            File(nginxRuntimeDir, "conf"),
            File(nginxRuntimeDir, "logs"),
            File(nginxRuntimeDir, "temp"),
            apacheRuntimeDir,
            File(apacheRuntimeDir, "logs"),
            phpRuntimeDir,
            mariadbRuntimeDir,
            mariadbShareDir,
            File(mariadbShareDir, "english"),
            mysqlRuntimeDir,
            mysqlShareDir,
            File(mysqlShareDir, "english"),
            websitesDir,
            defaultWebsiteDir,
            mariadbDataDir,
            mariadbConfigDir,
            mariadbLogsDir,
            mysqlDataDir,
            mysqlConfigDir,
            mysqlLogsDir,
            configDir,
            nginxConfigDir,
            apacheConfigDir,
            apacheVhostsDir,
            apacheSslDir,
            phpConfigDir,
            File(phpConfigDir, "conf.d"),
            logsDir,
            File(logsDir, "app"),
            File(logsDir, "nginx"),
            File(logsDir, "apache"),
            File(logsDir, "php"),
            File(logsDir, "mariadb"),
            File(logsDir, "mysql"),
            File(logsDir, "installer"),
            backupsDir,
            mariadbBackupsDir,
            mysqlBackupsDir,
            tempDir,
            nginxTempDir,
            File(nginxTempDir, "client_body"),
            File(nginxTempDir, "proxy"),
            File(nginxTempDir, "fastcgi"),
            File(nginxTempDir, "uwsgi"),
            File(nginxTempDir, "scgi"),
            apacheTempDir,
            apacheLocksDir,
            phpTempDir,
            phpSessionDir,
            phpOpcacheDir,
            mariadbTempDir,
            mysqlTempDir,
            metadataDir
        )
        requiredDirs.forEach { dir ->
            if (!dir.exists() && !dir.mkdirs()) {
                error("Failed to create required directory: ${dir.absolutePath}")
            }
        }
    }

    fun getLogDir(source: String): File {
        val dir = File(logsDir, source.lowercase())
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
