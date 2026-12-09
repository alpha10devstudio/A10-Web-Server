package com.alpha10.webserver.domain.model

enum class LogSeverity {
    DEBUG,
    INFO,
    WARNING,
    ERROR,
    CRITICAL
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val severity: LogSeverity,
    val source: String,
    val message: String
)
