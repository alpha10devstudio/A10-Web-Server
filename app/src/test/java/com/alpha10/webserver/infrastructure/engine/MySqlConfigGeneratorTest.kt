package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.MySqlSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MySqlConfigGeneratorTest {

    @Test
    fun `generated mysql my cnf enforces isolated paths localhost default and bionic flags`() {
        val cnf = MySqlConfigGenerator.generateMyCnf(
            baseDir = File("/data/user/0/com.alpha10.webserver/files/a10/runtime/mysql"),
            dataDir = File("/data/user/0/com.alpha10.webserver/files/a10/database/mysql/data"),
            tempDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mysql"),
            shareDir = File("/data/user/0/com.alpha10.webserver/files/a10/runtime/mysql/share"),
            socketFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mysql/mysql.sock"),
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/mysql/mysqld.pid"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/database/mysql/logs/mysql-error.log"),
            slowLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/database/mysql/logs/mysql-slow.log"),
            settings = MySqlSettings()
        )

        assertTrue(cnf.contains("port=3307"))
        assertTrue(cnf.contains("bind-address=127.0.0.1"))
        assertTrue(cnf.contains("datadir=/data/user/0/com.alpha10.webserver/files/a10/database/mysql/data"))
        assertTrue(cnf.contains("lc-messages-dir=/data/user/0/com.alpha10.webserver/files/a10/runtime/mysql/share"))
        assertTrue(cnf.contains("innodb_use_native_aio=0"))
        assertTrue(cnf.contains("innodb_flush_method=fsync"))
        assertTrue(cnf.contains("innodb_redo_log_capacity=33554432"))
        assertFalse("MySQL is built with -DWITH_MYSQLX=OFF so my.cnf must not emit mysqlx=0", cnf.contains("mysqlx="))
        assertTrue(cnf.contains("local_infile=0"))
        assertTrue(cnf.contains("symbolic-links=0"))
        assertFalse("MySQL config must never overlap with MariaDB storage", cnf.contains("database/mariadb"))
    }

    @Test
    fun `init and password statements use MySQL 8 ALTER USER syntax instead of deprecated PASSWORD function`() {
        val initSql = MySqlConfigGenerator.generateInitFinalizeSql("top'secret")
        assertTrue(initSql.contains("ALTER USER 'root'@'localhost' IDENTIFIED BY 'top\\'secret';"))
        assertTrue(initSql.contains("CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY 'top\\'secret';"))
        assertFalse(initSql.contains("PASSWORD("))

        val changePwSql = MySqlConfigGenerator.buildChangeRootPasswordSql("new\"pw\\123")
        assertTrue(changePwSql.contains("ALTER USER 'root'@'localhost' IDENTIFIED BY 'new\"pw\\\\123';"))
        assertTrue(changePwSql.contains("FLUSH PRIVILEGES;"))
        assertFalse(changePwSql.contains("SET PASSWORD"))
    }

    @Test
    fun `protected MySQL 8 internal accounts cannot be dropped or revoked`() {
        listOf("root", "mysql.sys", "mysql.session", "mysql.infoschema").forEach { account ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateMutableMySqlUsername(account)
            }
            assertThrows(IllegalArgumentException::class.java) {
                MySqlConfigGenerator.buildDropUserSql(account, "localhost")
            }
        }
    }

    @Test
    fun `sql builders and admin client cnf safely quote and escape inputs`() {
        val clientCnf = MySqlConfigGenerator.generateAdminClientDefaultsCnf(
            socketFile = File("/tmp/mysql.sock"),
            port = 3307,
            rootPassword = "a\"b\\c\nd"
        )
        assertTrue(clientCnf.contains("port=3307"))
        assertTrue(clientCnf.contains("protocol=socket"))
        assertTrue(clientCnf.contains("password=\"a\\\"b\\\\c\\nd\""))

        val grant = MySqlConfigGenerator.buildGrantPrivilegesSql(
            username = "dev_user",
            host = "127.0.0.1",
            databaseName = "exp_app",
            privilege = DatabasePrivilege.READ_ONLY
        )
        assertTrue(grant.contains("GRANT SELECT ON `exp_app`.* TO 'dev_user'@'127.0.0.1';"))
    }
}
