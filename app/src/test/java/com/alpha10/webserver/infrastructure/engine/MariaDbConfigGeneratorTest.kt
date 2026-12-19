package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.MariaDbSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MariaDbConfigGeneratorTest {

    @Test
    fun `generated my cnf enforces localhost default isolated mariadb paths and android innodb flags`() {
        val cnf = MariaDbConfigGenerator.generateMyCnf(
            baseDir = File("/data/user/0/com.alpha10.webserver/files/a10/database/mariadb"),
            dataDir = File("/data/user/0/com.alpha10.webserver/files/a10/database/mariadb/data"),
            tempDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mariadb"),
            shareDir = File("/data/user/0/com.alpha10.webserver/files/a10/database/mariadb/share"),
            socketFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mariadb/mariadb.sock"),
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mariadb/mariadbd.pid"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/mariadb/error.log"),
            slowLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/mariadb/slow.log"),
            settings = MariaDbSettings()
        )

        assertTrue(cnf.contains("port=3306"))
        assertTrue(cnf.contains("bind-address=127.0.0.1"))
        assertTrue(cnf.contains("datadir=/data/user/0/com.alpha10.webserver/files/a10/database/mariadb/data"))
        assertTrue(cnf.contains("lc-messages-dir=/data/user/0/com.alpha10.webserver/files/a10/database/mariadb/share"))
        assertTrue(cnf.contains("innodb_use_native_aio=0"))
        assertTrue(cnf.contains("innodb_flush_method=fsync"))
        assertTrue(cnf.contains("local_infile=0"))
        assertTrue(cnf.contains("symbolic-links=0"))
        assertTrue(cnf.contains("loose-simple-password-check=OFF"))
        assertFalse("MariaDB config must never overlap with MySQL storage", cnf.contains("database/mysql"))
    }

    @Test
    fun `generated my cnf respects allowLan and clamps unsafe tuning bounds`() {
        val cnf = MariaDbConfigGenerator.generateMyCnf(
            baseDir = File("/tmp/mariadb"),
            dataDir = File("/tmp/mariadb/data"),
            tempDir = File("/tmp/mariadb/tmp"),
            shareDir = File("/tmp/mariadb/share"),
            socketFile = File("/tmp/mariadb/tmp/mariadb.sock"),
            pidFile = File("/tmp/mariadb/tmp/mariadbd.pid"),
            errorLogFile = File("/tmp/mariadb/error.log"),
            slowLogFile = File("/tmp/mariadb/slow.log"),
            settings = MariaDbSettings(
                port = 3308,
                allowLan = true,
                innodbBufferPoolSizeMb = 4096,
                maxConnections = 999
            )
        )

        assertTrue(cnf.contains("port=3308"))
        assertTrue(cnf.contains("bind-address=0.0.0.0"))
        assertTrue(cnf.contains("innodb_buffer_pool_size=512M"))
        assertTrue(cnf.contains("max_connections=200"))
    }

    @Test
    fun `admin client cnf escapes special characters in root password`() {
        val cnf = MariaDbConfigGenerator.generateAdminClientDefaultsCnf(
            socketFile = File("/tmp/mariadb.sock"),
            port = 3306,
            rootPassword = "s3\"c\\ret\npass"
        )

        assertTrue(cnf.contains("[client]"))
        assertTrue(cnf.contains("user=root"))
        assertTrue(cnf.contains("protocol=socket"))
        assertTrue(cnf.contains("password=\"s3\\\"c\\\\ret\\npass\""))
    }

    @Test
    fun `sql builders safely quote identifiers and escape literals`() {
        val createDb = MariaDbConfigGenerator.buildCreateDatabaseSql("shop_db")
        assertTrue(createDb.contains("CREATE DATABASE `shop_db`"))

        val createUser = MariaDbConfigGenerator.buildCreateUserSql("app_user", "127.0.0.1", "p'ass\\word")
        assertTrue(createUser.contains("'app_user'@'127.0.0.1'"))
        assertTrue(createUser.contains("'p\\'ass\\\\word'"))

        val grant = MariaDbConfigGenerator.buildGrantPrivilegesSql(
            username = "app_user",
            host = "localhost",
            databaseName = "shop_db",
            privilege = DatabasePrivilege.READ_WRITE_DATA
        )
        assertTrue(grant.contains("GRANT SELECT, INSERT, UPDATE, DELETE ON `shop_db`.* TO 'app_user'@'localhost'"))
    }
}
