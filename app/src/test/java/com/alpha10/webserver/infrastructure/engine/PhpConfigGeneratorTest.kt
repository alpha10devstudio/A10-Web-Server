package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.PhpIniSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PhpConfigGeneratorTest {

    @Test
    fun `generated php ini configures opcache without jit and uses app-private paths`() {
        val ini = PhpConfigGenerator.generatePhpIni(
            settings = PhpIniSettings(
                memoryLimit = "256M",
                uploadMaxFilesize = "64M",
                postMaxSize = "64M",
                maxExecutionTime = 90,
                maxInputTime = 120,
                displayErrors = true,
                errorReporting = "E_ALL",
                timezone = "Asia/Dhaka",
                opcacheEnabled = true
            ),
            tempDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php"),
            sessionDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/sessions"),
            opcacheDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/opcache"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/php/php-error.log"),
            opcacheSoFile = null
        )

        assertTrue(ini.contains("memory_limit = 256M"))
        assertTrue(ini.contains("upload_max_filesize = 64M"))
        assertTrue(ini.contains("date.timezone = Asia/Dhaka"))
        assertTrue(ini.contains("opcache.enable=1"))
        assertTrue(ini.contains("opcache.jit=0"))
        assertTrue(ini.contains("session.save_path = /data/user/0/com.alpha10.webserver/files/a10/temp/php/sessions"))
    }

    @Test
    fun `generated php-fpm conf uses daemonize no, unix socket, and unprivileged worker config`() {
        val fpmConf = PhpConfigGenerator.generatePhpFpmConf(
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.pid"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/php/php-fpm-error.log"),
            socketFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.sock"),
            poolErrorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/php/php-error.log")
        )

        assertTrue(fpmConf.contains("daemonize = no"))
        assertTrue(fpmConf.contains("listen = /data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.sock"))
        assertTrue(fpmConf.contains("pm = ondemand"))
        assertFalse("Unprivileged Android PHP-FPM must not emit user/group directives", fpmConf.contains("\nuser ="))
    }
}
