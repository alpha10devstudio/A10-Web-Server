package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.MySqlSettings
import java.io.File

object MySqlConfigGenerator {

    fun generateMyCnf(
        baseDir: File,
        dataDir: File,
        tempDir: File,
        shareDir: File,
        socketFile: File,
        pidFile: File,
        errorLogFile: File,
        slowLogFile: File,
        settings: MySqlSettings
    ): String {
        val port = settings.port.coerceIn(1024, 65535)
        val bindAddress = if (settings.allowLan) "0.0.0.0" else "127.0.0.1"
        val charset = MariaDbInputValidator.validateCharset(settings.charset)
        val collation = MariaDbInputValidator.validateCollation(settings.collation)
        val bufferPoolMb = settings.innodbBufferPoolSizeMb.coerceIn(16, 512)
        val maxConnections = settings.maxConnections.coerceIn(10, 200)

        return """
            |# A10 Web Server — MySQL 8.0 Configuration (Experimental, Generated)
            |# Strictly isolated storage: database/mysql/ (never shared with MariaDB)
            |
            |[mysqld]
            |basedir=${baseDir.absolutePath}
            |datadir=${dataDir.absolutePath}
            |tmpdir=${tempDir.absolutePath}
            |lc-messages-dir=${shareDir.absolutePath}
            |lc-messages=en_US
            |
            |port=$port
            |bind-address=$bindAddress
            |socket=${socketFile.absolutePath}
            |pid-file=${pidFile.absolutePath}
            |
            |log-error=${errorLogFile.absolutePath}
            |slow_query_log=1
            |slow_query_log_file=${slowLogFile.absolutePath}
            |long_query_time=2
            |
            |character-set-server=$charset
            |collation-server=$collation
            |max_connections=$maxConnections
            |innodb_buffer_pool_size=${bufferPoolMb}M
            |innodb_redo_log_capacity=33554432
            |innodb_use_native_aio=0
            |innodb_flush_method=fsync
            |innodb_file_per_table=1
            |
            |mysqlx=0
            |skip-name-resolve=1
            |local_infile=0
            |symbolic-links=0
            |""".trimMargin() + "\n"
    }

    fun generateAdminClientDefaultsCnf(
        socketFile: File,
        port: Int,
        rootPassword: String
    ): String = buildString {
        appendLine("[client]")
        appendLine("user=root")
        appendLine("host=127.0.0.1")
        appendLine("port=${port.coerceIn(1024, 65535)}")
        appendLine("socket=${socketFile.absolutePath}")
        appendLine("protocol=socket")
        appendLine("default-character-set=utf8mb4")
        if (rootPassword.isNotEmpty()) {
            appendLine("password=${escapeCnfOptionValue(rootPassword)}")
        }
    }

    fun generateInitFinalizeSql(rootPassword: String?): String = buildString {
        val pw = rootPassword.orEmpty()
        val pwLiteral = MariaDbInputValidator.quoteSqlLiteral(pw)
        appendLine("DELETE FROM mysql.user WHERE User='';")
        appendLine("DROP DATABASE IF EXISTS test;")
        appendLine("DELETE FROM mysql.db WHERE Db='test' OR Db='test\\\\_%';")
        appendLine("ALTER USER 'root'@'localhost' IDENTIFIED BY $pwLiteral;")
        appendLine("CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY $pwLiteral;")
        appendLine("ALTER USER 'root'@'127.0.0.1' IDENTIFIED BY $pwLiteral;")
        appendLine("GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;")
        appendLine("FLUSH PRIVILEGES;")
    }

    fun buildCreateDatabaseSql(
        name: String,
        charset: String = "utf8mb4",
        collation: String = "utf8mb4_0900_ai_ci"
    ): String {
        val validName = MariaDbInputValidator.validateMutableDatabaseName(name)
        val validCharset = MariaDbInputValidator.validateCharset(charset)
        val validCollation = MariaDbInputValidator.validateCollation(collation)
        val quoted = MariaDbInputValidator.quoteIdentifier(validName)
        return "CREATE DATABASE $quoted CHARACTER SET $validCharset COLLATE $validCollation;"
    }

    fun buildDropDatabaseSql(name: String): String {
        val validName = MariaDbInputValidator.validateMutableDatabaseName(name)
        val quoted = MariaDbInputValidator.quoteIdentifier(validName)
        return "DROP DATABASE IF EXISTS $quoted;"
    }

    fun buildListTablesSql(databaseName: String): String {
        val validName = MariaDbInputValidator.validateDatabaseName(databaseName)
        val quoted = MariaDbInputValidator.quoteIdentifier(validName)
        return "SHOW TABLES FROM $quoted;"
    }

    fun buildCreateUserSql(
        username: String,
        host: String,
        password: String
    ): String {
        val validUser = MariaDbInputValidator.validateUsername(username)
        val validHost = MariaDbInputValidator.validateHost(host)
        require(password.length <= 256) { "Password exceeds maximum supported length" }
        val userLit = MariaDbInputValidator.quoteSqlLiteral(validUser)
        val hostLit = MariaDbInputValidator.quoteSqlLiteral(validHost)
        val passLit = MariaDbInputValidator.quoteSqlLiteral(password)
        return "CREATE USER IF NOT EXISTS $userLit@$hostLit IDENTIFIED BY $passLit;"
    }

    fun buildDropUserSql(username: String, host: String): String {
        val validUser = MariaDbInputValidator.validateMutableMySqlUsername(username)
        val validHost = MariaDbInputValidator.validateHost(host)
        val userLit = MariaDbInputValidator.quoteSqlLiteral(validUser)
        val hostLit = MariaDbInputValidator.quoteSqlLiteral(validHost)
        return "DROP USER IF EXISTS $userLit@$hostLit; FLUSH PRIVILEGES;"
    }

    fun buildGrantPrivilegesSql(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ): String {
        val validUser = MariaDbInputValidator.validateUsername(username)
        val validHost = MariaDbInputValidator.validateHost(host)
        val targetClause = if (databaseName == "*") {
            "*.*"
        } else {
            val validDb = MariaDbInputValidator.validateMutableDatabaseName(databaseName)
            "${MariaDbInputValidator.quoteIdentifier(validDb)}.*"
        }
        val userLit = MariaDbInputValidator.quoteSqlLiteral(validUser)
        val hostLit = MariaDbInputValidator.quoteSqlLiteral(validHost)
        return "GRANT ${privilege.sqlClause} ON $targetClause TO $userLit@$hostLit; FLUSH PRIVILEGES;"
    }

    fun buildRevokeAllPrivilegesSql(
        username: String,
        host: String,
        databaseName: String
    ): String {
        val validUser = MariaDbInputValidator.validateMutableMySqlUsername(username)
        val validHost = MariaDbInputValidator.validateHost(host)
        val targetClause = if (databaseName == "*") {
            "*.*"
        } else {
            val validDb = MariaDbInputValidator.validateMutableDatabaseName(databaseName)
            "${MariaDbInputValidator.quoteIdentifier(validDb)}.*"
        }
        val userLit = MariaDbInputValidator.quoteSqlLiteral(validUser)
        val hostLit = MariaDbInputValidator.quoteSqlLiteral(validHost)
        return "REVOKE ALL PRIVILEGES ON $targetClause FROM $userLit@$hostLit; FLUSH PRIVILEGES;"
    }

    fun buildChangeRootPasswordSql(newPassword: String): String {
        require(newPassword.length <= 256) { "Password exceeds maximum supported length" }
        val passLit = MariaDbInputValidator.quoteSqlLiteral(newPassword)
        return buildString {
            append("ALTER USER 'root'@'localhost' IDENTIFIED BY $passLit; ")
            append("CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY $passLit; ")
            append("ALTER USER 'root'@'127.0.0.1' IDENTIFIED BY $passLit; ")
            append("FLUSH PRIVILEGES;")
        }
    }

    private fun escapeCnfOptionValue(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
        return "\"$escaped\""
    }
}
