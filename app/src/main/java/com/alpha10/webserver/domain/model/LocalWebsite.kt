package com.alpha10.webserver.domain.model

import java.io.File

data class LocalWebsite(
    val name: String,
    val folderName: String,
    val directory: File,
    val fileCount: Int,
    val fileNamesPreview: List<String>,
    val isActiveRoot: Boolean
)

data class DeviceMetrics(
    val availableStorageText: String = "--",
    val availableRamText: String = "--",
    val totalRamText: String = "--",
    val abiText: String = "arm64-v8a"
)
