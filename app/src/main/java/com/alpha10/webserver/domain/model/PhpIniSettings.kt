package com.alpha10.webserver.domain.model

data class PhpIniSettings(
    val memoryLimit: String = "128M",
    val uploadMaxFilesize: String = "32M",
    val postMaxSize: String = "32M",
    val maxExecutionTime: Int = 60,
    val maxInputTime: Int = 60,
    val displayErrors: Boolean = true,
    val errorReporting: String = "E_ALL",
    val timezone: String = "UTC",
    val opcacheEnabled: Boolean = true
)
