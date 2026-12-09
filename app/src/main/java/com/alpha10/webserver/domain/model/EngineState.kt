package com.alpha10.webserver.domain.model

enum class EngineState {
    NOT_INSTALLED,
    INSTALLING,
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR,
    UPDATING
}

data class EngineStatus(
    val type: EngineType,
    val state: EngineState,
    val pid: Int? = null,
    val port: Int? = null,
    val version: String? = null,
    val bindAddress: String = "127.0.0.1",
    val isSupportedInCurrentBuild: Boolean = false,
    val errorMessage: String? = null,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)
