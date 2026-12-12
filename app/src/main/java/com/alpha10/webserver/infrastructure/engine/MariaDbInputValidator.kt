package com.alpha10.webserver.infrastructure.engine

import java.util.Locale

object MariaDbInputValidator {

    private val IDENTIFIER_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")
    private val USERNAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_.-]{0,31}$")
    private val HOST_REGEX = Regex("^(localhost|127\\.0\\.0\\.1|::1|%|[A-Za-z0-9._:-]{1,64})$")
    private val CHARSET_REGEX = Regex("^[a-z0-9_]{2,32}$")
    private val SQL_FILE_NAME_REGEX = Regex("^[A-Za-z0-9._-]+\\.sql$")

    val systemDatabases: Set<String> = setOf(
        "information_schema",
        "performance_schema",
        "mysql",
        "sys"
    )

    val protectedUsers: Set<String> = setOf(
        "root",
        "mariadb.sys",
        "mysql"
    )

    val mysqlProtectedUsers: Set<String> = setOf(
        "root",
        "mysql.sys",
        "mysql.session",
        "mysql.infoschema"
    )

    fun validateDatabaseName(raw: String): String {
        val clean = raw.trim()
        require(clean.isNotEmpty()) { "Database name cannot be empty" }
        require(IDENTIFIER_REGEX.matches(clean)) {
            "Database name must start with a letter and use only letters, digits, or underscore (max 64 chars)"
        }
        return clean
    }

    fun validateMutableDatabaseName(raw: String): String {
        val clean = validateDatabaseName(raw)
        require(clean.lowercase(Locale.US) !in systemDatabases) {
            "System database '$clean' cannot be modified or deleted"
        }
        return clean
    }

    fun validateUsername(raw: String): String {
        val clean = raw.trim()
        require(clean.isNotEmpty()) { "Username cannot be empty" }
        require(USERNAME_REGEX.matches(clean)) {
            "Username must start with a letter and use only letters, digits, _, ., or - (max 32 chars)"
        }
        return clean
    }

    fun validateMutableUsername(raw: String): String {
        val clean = validateUsername(raw)
        require(clean.lowercase(Locale.US) !in protectedUsers) {
            "Protected system account '$clean' cannot be deleted"
        }
        return clean
    }

    fun validateMutableMySqlUsername(raw: String): String {
        val clean = validateUsername(raw)
        require(clean.lowercase(Locale.US) !in mysqlProtectedUsers) {
            "Protected MySQL system account '$clean' cannot be deleted"
        }
        return clean
    }

    fun validateHost(raw: String): String {
        val clean = raw.trim()
        require(clean.isNotEmpty() && HOST_REGEX.matches(clean)) {
            "Host must be 'localhost', '127.0.0.1', '%', or a valid hostname/IP"
        }
        return clean
    }

    fun validateCharset(raw: String): String {
        val clean = raw.trim().lowercase(Locale.US)
        require(CHARSET_REGEX.matches(clean)) { "Invalid character set name" }
        return clean
    }

    fun validateCollation(raw: String): String {
        val clean = raw.trim().lowercase(Locale.US)
        require(CHARSET_REGEX.matches(clean)) { "Invalid collation name" }
        return clean
    }

    fun validateBackupFileName(raw: String): String {
        val clean = raw.trim()
        require(SQL_FILE_NAME_REGEX.matches(clean) && !clean.contains("..")) {
            "Backup filename must use letters, digits, '.', '_', '-' and end with .sql"
        }
        return clean
    }

    fun quoteIdentifier(validatedIdentifier: String): String {
        val escaped = validatedIdentifier.replace("`", "``")
        return "`$escaped`"
    }

    fun quoteSqlLiteral(value: String): String {
        val sb = StringBuilder(value.length + 4)
        sb.append('\'')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '\u0000' -> sb.append("\\0")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\u001a' -> sb.append("\\Z")
                else -> sb.append(ch)
            }
        }
        sb.append('\'')
        return sb.toString()
    }
}
