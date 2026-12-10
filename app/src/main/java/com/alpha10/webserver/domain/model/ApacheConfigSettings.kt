package com.alpha10.webserver.domain.model

data class ApacheConfigSettings(
    val httpsEnabled: Boolean = false,
    val httpsPort: Int = 8443,
    val directoryListing: Boolean = false,
    val allowHtaccess: Boolean = true,
    val enableRewrite: Boolean = true,
    val enableHeaders: Boolean = true,
    val enableDeflate: Boolean = true,
    val enableStatus: Boolean = true,
    val maxRequestWorkers: Int = 16
)
