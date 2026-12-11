package com.alpha10.webserver.infrastructure.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MariaDbInputValidatorTest {

    @Test
    fun `valid database names pass and trim cleanly`() {
        assertEquals("app_db_01", MariaDbInputValidator.validateDatabaseName("  app_db_01 "))
        assertEquals("ShopData", MariaDbInputValidator.validateMutableDatabaseName("ShopData"))
    }

    @Test
    fun `system databases cannot be mutated or dropped`() {
        listOf("mysql", "information_schema", "performance_schema", "sys", "MYSQL").forEach { sysDb ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateMutableDatabaseName(sysDb)
            }
        }
    }

    @Test
    fun `malicious or invalid database names are rejected`() {
        listOf(
            "",
            "1starts_with_digit",
            "bad-name",
            "db; DROP TABLE users;--",
            "db`test",
            "has space"
        ).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateDatabaseName(invalid)
            }
        }
    }

    @Test
    fun `protected system users cannot be dropped or revoked`() {
        listOf("root", "ROOT", "mariadb.sys", "mysql").forEach { protectedUser ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateMutableUsername(protectedUser)
            }
        }
        assertEquals("dev_user-1.local", MariaDbInputValidator.validateMutableUsername("dev_user-1.local"))
    }

    @Test
    fun `host validation allows localhost loopback wildcard and rejects injection`() {
        assertEquals("localhost", MariaDbInputValidator.validateHost("localhost"))
        assertEquals("127.0.0.1", MariaDbInputValidator.validateHost(" 127.0.0.1 "))
        assertEquals("%", MariaDbInputValidator.validateHost("%"))
        listOf("", "localhost' OR '1'='1", "127.0.0.1; --", "bad host").forEach { invalidHost ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateHost(invalidHost)
            }
        }
    }

    @Test
    fun `sql literal and identifier quoting neutralizes escape attempts`() {
        assertEquals("`my``db`", MariaDbInputValidator.quoteIdentifier("my`db"))
        val tricky = "p'a\\s\u0000s\n\r\u001awd"
        assertEquals("'p\\'a\\\\s\\0s\\n\\r\\Zwd'", MariaDbInputValidator.quoteSqlLiteral(tricky))
    }

    @Test
    fun `backup filename validation blocks path traversal`() {
        assertEquals("backup_2026_01.sql", MariaDbInputValidator.validateBackupFileName("backup_2026_01.sql"))
        listOf(
            "../secret.sql",
            "dir/backup.sql",
            "backup.txt",
            "backup;rm.sql",
            ""
        ).forEach { badName ->
            assertThrows(IllegalArgumentException::class.java) {
                MariaDbInputValidator.validateBackupFileName(badName)
            }
        }
    }
}
