package com.alpha10.webserver.infrastructure.logging

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.alpha10.webserver.BuildConfig
import com.alpha10.webserver.domain.model.DiagnosticCheckResult
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class LogServiceOption(
    val key: String,
    val label: String
)

object A10LogExporter {

    private const val DOWNLOADS_SUBDIR = "A10WebServer"
    private const val SHARE_CACHE_DIR = "exported_logs"
    private const val MAX_RAW_FILE_LINES = 500
    private const val MAX_DIAGNOSTIC_LOG_LINES = 200

    private val secretPatterns = listOf(
        Regex("(?i)(password|passwd|secret|token|key_password|store_password)\\s*[:=]\\s*\\S+"),
        Regex("(?i)Authorization:\\s*\\S+\\s+\\S+")
    )

    val serviceOptions: List<LogServiceOption> = listOf(
        LogServiceOption("all", "All Service Logs (Combined)"),
        LogServiceOption("apache", "Apache (error.log & access.log)"),
        LogServiceOption("nginx", "Nginx (error.log & access.log)"),
        LogServiceOption("php", "PHP-FPM & PHP Error Logs"),
        LogServiceOption("mariadb", "MariaDB (error/slow logs)"),
        LogServiceOption("mysql", "MySQL (error/slow logs)"),
        LogServiceOption("app", "App & Installer Logs")
    )

    fun timestampedFileName(prefix: String): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        sdf.timeZone = TimeZone.getDefault()
        val safePrefix = prefix.lowercase(Locale.US).replace(Regex("[^a-z0-9_-]+"), "_")
        return "${safePrefix}_${sdf.format(Date())}.txt"
    }

    fun formatLogEntries(title: String, entries: List<LogEntry>): String = buildString {
        appendLine("============================================================")
        appendLine("A10 WEB SERVER — $title")
        appendLine("Generated : ${nowTimestamp()}")
        appendLine("Version   : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Entries   : ${entries.size}")
        appendLine("============================================================")
        appendLine()
        if (entries.isEmpty()) {
            appendLine("(No log entries recorded)")
        } else {
            entries.forEach { entry ->
                val cleanMsg = redactSecrets(entry.message)
                appendLine("[${entry.timestamp}] [${entry.severity.name}] [${entry.source.uppercase(Locale.US)}] $cleanMsg")
            }
        }
    }

    fun collectServiceLogBundle(
        storageManager: A10StorageManager,
        serviceKey: String
    ): String {
        val normalized = serviceKey.lowercase(Locale.US)
        val targets = if (normalized == "all") {
            listOf("apache", "nginx", "php", "mariadb", "mysql", "app")
        } else {
            listOf(normalized)
        }

        return buildString {
            appendLine("============================================================")
            appendLine("A10 WEB SERVER — SERVICE LOG EXPORT (${normalized.uppercase(Locale.US)})")
            appendLine("Generated : ${nowTimestamp()}")
            appendLine("Version   : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android   : API ${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
            appendLine("============================================================")
            appendLine()

            for (key in targets) {
                val files = resolveServiceLogFiles(storageManager, key)
                appendLine("-------------------- ${key.uppercase(Locale.US)} --------------------")
                if (files.isEmpty()) {
                    appendLine("(No log files mapped for $key)")
                    appendLine()
                    continue
                }
                for ((label, file) in files) {
                    appendLine()
                    appendLine(">> $label")
                    appendLine("   Path: ${file.absolutePath}")
                    if (!file.exists()) {
                        appendLine("   (File does not exist)")
                        continue
                    }
                    if (file.length() == 0L) {
                        appendLine("   (File is empty)")
                        continue
                    }
                    val tailLines = readTailLines(file, MAX_RAW_FILE_LINES)
                    appendLine("   Size: ${file.length()} bytes (showing last ${tailLines.size} line(s))")
                    tailLines.forEach { line -> appendLine(redactSecrets(line)) }
                }
                appendLine()
            }
        }
    }

    fun buildDiagnosticsReport(
        storageManager: A10StorageManager,
        statuses: Map<EngineType, EngineStatus>,
        activeWebEngine: EngineType,
        webPort: Int,
        allowLan: Boolean,
        isNativeCoreLoaded: Boolean,
        diagnostics: List<DiagnosticCheckResult>,
        logs: List<LogEntry>
    ): String = buildString {
        appendLine("============================================================")
        appendLine("A10 WEB SERVER — DIAGNOSTICS REPORT")
        appendLine("Generated     : ${nowTimestamp()}")
        appendLine("App Version   : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android SDK   : ${Build.VERSION.SDK_INT} (Release ${Build.VERSION.RELEASE})")
        appendLine("Supported ABI : ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("JNI Core      : ${if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded"}")
        appendLine("Active Web    : ${activeWebEngine.displayName} (Port $webPort, LAN=$allowLan)")
        appendLine("Native LibDir : ${storageManager.nativeLibraryDir.absolutePath}")
        appendLine("Runtime Root  : ${storageManager.rootDir.absolutePath}")
        appendLine("============================================================")
        appendLine()

        appendLine("[SERVICE STATUS]")
        EngineType.entries.forEach { type ->
            val s = statuses[type]
            val state = s?.state?.name ?: "UNKNOWN"
            val ver = s?.version ?: "N/A"
            val port = s?.port?.toString() ?: "N/A"
            val pid = s?.pid?.toString() ?: "N/A"
            val bind = s?.bindAddress ?: "N/A"
            appendLine("- ${type.displayName}: state=$state | version=$ver | bind=$bind | port=$port | pid=$pid")
            s?.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                appendLine("    Last Error: ${redactSecrets(err)}")
            }
        }
        appendLine()

        appendLine("[CONFIG FILES]")
        resolveConfigFiles(storageManager).forEach { (label, file) ->
            val status = if (file.exists()) "EXISTS (${file.length()} bytes)" else "MISSING"
            appendLine("- $label: ${file.absolutePath} [$status]")
        }
        appendLine()

        appendLine("[DIAGNOSTIC CHECKS]")
        if (diagnostics.isEmpty()) {
            appendLine("(No diagnostic test run recorded yet)")
        } else {
            diagnostics.forEach { check ->
                val tag = if (check.passed) "PASS" else "FAIL"
                appendLine("[$tag] ${check.name}: ${redactSecrets(check.detail)}")
                check.suggestion?.takeIf { it.isNotBlank() }?.let { tip ->
                    appendLine("    Fix: $tip")
                }
            }
        }
        appendLine()

        val recentLogs = logs.takeLast(MAX_DIAGNOSTIC_LOG_LINES)
        appendLine("[LAST ${recentLogs.size} LOG ENTRIES (MAX $MAX_DIAGNOSTIC_LOG_LINES)]")
        if (recentLogs.isEmpty()) {
            appendLine("(No in-memory log entries recorded)")
        } else {
            recentLogs.forEach { entry ->
                appendLine(
                    "[${entry.timestamp}] [${entry.severity.name}] [${entry.source.uppercase(Locale.US)}] ${redactSecrets(entry.message)}"
                )
            }
        }
        appendLine()

        appendLine("[ENGINE ERROR LOG TAILS]")
        val rawErrorFiles = listOf(
            "Apache error.log" to File(storageManager.getLogDir("apache"), "error.log"),
            "Nginx error.log" to File(storageManager.getLogDir("nginx"), "error.log"),
            "PHP-FPM error.log" to File(storageManager.getLogDir("php"), "php-fpm-error.log"),
            "MariaDB error.log" to File(storageManager.mariadbLogsDir, "mariadb-error.log"),
            "MySQL error.log" to File(storageManager.mysqlLogsDir, "mysql-error.log")
        )
        rawErrorFiles.forEach { (label, file) ->
            appendLine("--- $label (${file.absolutePath}) ---")
            if (!file.exists() || file.length() == 0L) {
                appendLine("(empty or missing)")
            } else {
                readTailLines(file, 40).forEach { line -> appendLine(redactSecrets(line)) }
            }
        }
    }

    fun saveToDownloads(
        context: Context,
        fileName: String,
        content: String
    ): Result<String> = runCatching {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBDIR")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create MediaStore Downloads entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("Failed to open output stream for $fileName")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            "Downloads/$DOWNLOADS_SUBDIR/$fileName"
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            val targetDir = File(baseDir, DOWNLOADS_SUBDIR)
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                error("Failed to create export directory: ${targetDir.absolutePath}")
            }
            val outFile = File(targetDir, fileName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }
    }

    fun shareTextFile(
        context: Context,
        fileName: String,
        content: String,
        chooserTitle: String = "Export A10 Logs"
    ): Result<Unit> = runCatching {
        val shareDir = File(context.cacheDir, SHARE_CACHE_DIR)
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            error("Failed to create share cache directory")
        }
        val outFile = File(shareDir, fileName)
        outFile.writeText(content, Charsets.UTF_8)

        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, outFile)

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun resolveServiceLogFiles(
        storageManager: A10StorageManager,
        serviceKey: String
    ): List<Pair<String, File>> = when (serviceKey) {
        "apache" -> listOf(
            "Apache error.log" to File(storageManager.getLogDir("apache"), "error.log"),
            "Apache access.log" to File(storageManager.getLogDir("apache"), "access.log"),
            "Apache app log" to File(storageManager.getLogDir("apache"), "apache.log"),
            "Apache stderr.log" to File(storageManager.getLogDir("apache"), "stderr.log"),
            "Apache stdout.log" to File(storageManager.getLogDir("apache"), "stdout.log")
        )
        "nginx" -> listOf(
            "Nginx error.log" to File(storageManager.getLogDir("nginx"), "error.log"),
            "Nginx access.log" to File(storageManager.getLogDir("nginx"), "access.log"),
            "Nginx app log" to File(storageManager.getLogDir("nginx"), "nginx.log"),
            "Nginx stderr.log" to File(storageManager.getLogDir("nginx"), "stderr.log"),
            "Nginx stdout.log" to File(storageManager.getLogDir("nginx"), "stdout.log")
        )
        "php" -> listOf(
            "PHP-FPM error.log" to File(storageManager.getLogDir("php"), "php-fpm-error.log"),
            "PHP error.log" to File(storageManager.getLogDir("php"), "php-error.log"),
            "PHP app log" to File(storageManager.getLogDir("php"), "php.log"),
            "PHP stderr.log" to File(storageManager.getLogDir("php"), "stderr.log"),
            "PHP stdout.log" to File(storageManager.getLogDir("php"), "stdout.log")
        )
        "mariadb" -> listOf(
            "MariaDB error.log" to File(storageManager.mariadbLogsDir, "mariadb-error.log"),
            "MariaDB slow.log" to File(storageManager.mariadbLogsDir, "mariadb-slow.log"),
            "MariaDB app log" to File(storageManager.getLogDir("mariadb"), "mariadb.log"),
            "MariaDB stderr.log" to File(storageManager.getLogDir("mariadb"), "stderr.log"),
            "MariaDB stdout.log" to File(storageManager.getLogDir("mariadb"), "stdout.log")
        )
        "mysql" -> listOf(
            "MySQL error.log" to File(storageManager.mysqlLogsDir, "mysql-error.log"),
            "MySQL slow.log" to File(storageManager.mysqlLogsDir, "mysql-slow.log"),
            "MySQL app log" to File(storageManager.getLogDir("mysql"), "mysql.log"),
            "MySQL stderr.log" to File(storageManager.getLogDir("mysql"), "stderr.log"),
            "MySQL stdout.log" to File(storageManager.getLogDir("mysql"), "stdout.log")
        )
        "app" -> listOf(
            "App log" to File(storageManager.getLogDir("app"), "app.log"),
            "Installer log" to File(storageManager.getLogDir("installer"), "installer.log")
        )
        else -> emptyList()
    }

    private fun resolveConfigFiles(storageManager: A10StorageManager): List<Pair<String, File>> = listOf(
        "Nginx nginx.conf" to File(storageManager.nginxConfigDir, "nginx.conf"),
        "Apache httpd.conf" to File(storageManager.apacheConfigDir, "httpd.conf"),
        "PHP php.ini" to File(storageManager.phpConfigDir, "php.ini"),
        "PHP-FPM php-fpm.conf" to File(storageManager.phpConfigDir, "php-fpm.conf"),
        "MariaDB my.cnf" to File(storageManager.mariadbConfigDir, "my.cnf"),
        "MySQL my.cnf" to File(storageManager.mysqlConfigDir, "my.cnf")
    )

    private fun readTailLines(file: File, maxLines: Int): List<String> = runCatching {
        val maxReadBytes = 256L * 1024L
        val len = file.length()
        val text = if (len > maxReadBytes) {
            file.inputStream().use { input ->
                var remaining = len - maxReadBytes
                while (remaining > 0L) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0L) break
                    remaining -= skipped
                }
                input.readBytes().toString(Charsets.UTF_8)
            }
        } else {
            file.readText(Charsets.UTF_8)
        }
        val lines = text.lines()
        val trimmed = if (len > maxReadBytes && lines.isNotEmpty()) lines.drop(1) else lines
        trimmed.takeLast(maxLines)
    }.getOrDefault(listOf("(Failed to read log file)"))

    private fun redactSecrets(input: String): String {
        var out = input
        for (pattern in secretPatterns) {
            out = pattern.replace(out) { match ->
                val prefix = match.value.substringBefore('=', match.value.substringBefore(':', ""))
                if (prefix.isNotEmpty()) "$prefix=[REDACTED]" else "[REDACTED]"
            }
        }
        return out
    }

    private fun nowTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS z", Locale.US)
        sdf.timeZone = TimeZone.getDefault()
        return sdf.format(Date())
    }
}
