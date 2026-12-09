package com.alpha10.webserver.infrastructure.logging

import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.domain.model.LogSeverity
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong

class A10Logger(private val storageManager: A10StorageManager) {

    private val idCounter = AtomicLong(0L)
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val lock = Any()
    private val maxInMemoryEntries = 500

    private val secretPatterns = listOf(
        Regex("(?i)(password|passwd|secret|token|key_password|store_password)\\s*[:=]\\s*\\S+"),
        Regex("(?i)Authorization:\\s*\\S+\\s+\\S+")
    )

    fun log(severity: LogSeverity, source: String, message: String) {
        val sanitized = redactSecrets(message)
        val timestamp = formatTimestamp()
        val entry = LogEntry(
            id = idCounter.incrementAndGet(),
            timestamp = timestamp,
            severity = severity,
            source = source.lowercase(),
            message = sanitized
        )

        _logs.update { current ->
            (current + entry).takeLast(maxInMemoryEntries)
        }

        synchronized(lock) {
            runCatching {
                val logFile = File(storageManager.getLogDir(source), "${source.lowercase()}.log")
                logFile.appendText("[$timestamp] [${severity.name}] [${source.uppercase()}] $sanitized\n")
            }
        }
    }

    fun debug(source: String, message: String) = log(LogSeverity.DEBUG, source, message)
    fun info(source: String, message: String) = log(LogSeverity.INFO, source, message)
    fun warning(source: String, message: String) = log(LogSeverity.WARNING, source, message)
    fun error(source: String, message: String) = log(LogSeverity.ERROR, source, message)
    fun critical(source: String, message: String) = log(LogSeverity.CRITICAL, source, message)

    fun clearInMemory() {
        _logs.value = emptyList()
    }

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

    private fun formatTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        sdf.timeZone = TimeZone.getDefault()
        return sdf.format(Date())
    }
}
