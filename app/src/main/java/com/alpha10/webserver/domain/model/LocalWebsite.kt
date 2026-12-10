package com.alpha10.webserver.domain.model

import java.io.File

data class LocalWebsite(
    val id: String,
    val name: String,
    val folderName: String,
    val directory: File,
    val domainName: String = if (folderName == "default") "localhost" else "$folderName.localhost",
    val safTreeUri: String? = null,
    val safDisplayPath: String? = null,
    val port: Int = 8080,
    val engine: EngineType = EngineType.NGINX,
    val phpEnabled: Boolean = false,
    val httpsEnabled: Boolean = false,
    val fileCount: Int = 0,
    val fileNamesPreview: List<String> = emptyList(),
    val isActiveRoot: Boolean = false,
    val lastSyncedAt: Long? = null
)

data class LocalFileEntry(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

data class DeviceMetrics(
    val availableStorageText: String = "--",
    val totalStorageText: String = "--",
    val runtimeStorageText: String = "--",
    val availableRamText: String = "--",
    val totalRamText: String = "--",
    val cpuCores: Int = 0,
    val abiText: String = "arm64-v8a"
)

data class DiagnosticCheckResult(
    val name: String,
    val passed: Boolean,
    val detail: String,
    val suggestion: String? = null
)

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System Default")
}

enum class AppLanguage(val label: String) {
    ENGLISH("English"),
    BANGLA("বাংলা")
}
