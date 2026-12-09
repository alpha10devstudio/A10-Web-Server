package com.alpha10.webserver.domain.model

data class RuntimeFileEntry(
    val relativePath: String,
    val sha256: String
)

data class RuntimePackageManifest(
    val packageId: String,
    val engine: String,
    val version: String,
    val abi: String,
    val packageType: String,
    val files: List<RuntimeFileEntry>
)
