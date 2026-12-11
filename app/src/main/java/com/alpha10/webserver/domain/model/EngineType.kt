package com.alpha10.webserver.domain.model

enum class EngineType(
    val displayName: String,
    val defaultPort: Int?,
    val category: EngineCategory,
    val phaseNote: String
) {
    NGINX(
        displayName = "Nginx",
        defaultPort = 8080,
        category = EngineCategory.HTTP_SERVER,
        phaseNote = "Phase 01 Primary HTTP Engine"
    ),
    APACHE(
        displayName = "Apache HTTP Server",
        defaultPort = 8080,
        category = EngineCategory.HTTP_SERVER,
        phaseNote = "Phase 03 Secondary HTTP Engine"
    ),
    PHP_CLI(
        displayName = "PHP CLI",
        defaultPort = null,
        category = EngineCategory.PHP_RUNTIME,
        phaseNote = "Phase 02 CLI Runtime"
    ),
    PHP_FPM(
        displayName = "PHP-FPM",
        defaultPort = null,
        category = EngineCategory.PHP_RUNTIME,
        phaseNote = "Phase 02 FastCGI Daemon (Unix Socket)"
    ),
    MARIADB(
        displayName = "MariaDB",
        defaultPort = 3306,
        category = EngineCategory.DATABASE,
        phaseNote = "Phase 04 Primary Database Engine"
    ),
    MYSQL(
        displayName = "MySQL (Experimental)",
        defaultPort = 3307,
        category = EngineCategory.DATABASE,
        phaseNote = "Experimental — Scheduled for Phase 05 (v0.5.0)"
    )
}

enum class EngineCategory {
    HTTP_SERVER,
    PHP_RUNTIME,
    DATABASE
}
