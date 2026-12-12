package com.alpha10.webserver.domain.model

data class MariaDbSettings(
    val port: Int = 3306,
    val allowLan: Boolean = false,
    val charset: String = "utf8mb4",
    val collation: String = "utf8mb4_unicode_ci",
    val innodbBufferPoolSizeMb: Int = 64,
    val maxConnections: Int = 50,
    val hasRootPassword: Boolean = false
) {
    val bindAddress: String
        get() = if (allowLan) "0.0.0.0" else "127.0.0.1"
}

data class MySqlSettings(
    val port: Int = 3307,
    val allowLan: Boolean = false,
    val charset: String = "utf8mb4",
    val collation: String = "utf8mb4_0900_ai_ci",
    val innodbBufferPoolSizeMb: Int = 64,
    val maxConnections: Int = 50,
    val hasRootPassword: Boolean = false
) {
    val bindAddress: String
        get() = if (allowLan) "0.0.0.0" else "127.0.0.1"
}

data class DatabaseSchemaInfo(
    val name: String,
    val tablesCount: Int = 0,
    val sizeBytes: Long = 0L,
    val charset: String = "utf8mb4",
    val collation: String = "utf8mb4_unicode_ci",
    val isSystemDatabase: Boolean = false
)

data class DatabaseUserInfo(
    val username: String,
    val host: String,
    val privilegesSummary: String = "USAGE",
    val isProtectedAccount: Boolean = false
)

enum class DatabasePrivilege(
    val label: String,
    val sqlClause: String
) {
    ALL_PRIVILEGES("ALL PRIVILEGES", "ALL PRIVILEGES"),
    READ_ONLY("SELECT Only", "SELECT"),
    READ_WRITE_DATA("SELECT, INSERT, UPDATE, DELETE", "SELECT, INSERT, UPDATE, DELETE"),
    DEVELOPER_DDL(
        "Read/Write + DDL (CREATE, ALTER, INDEX, DROP)",
        "SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP"
    )
}

data class SqlExecutionResult(
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val rawOutput: String = "",
    val executionTimeMs: Long = 0L
)
