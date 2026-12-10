package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.ApacheConfigSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ApacheConfigGeneratorTest {

    @Test
    fun `generated httpd conf uses unprivileged android paths and fcntl mutex`() {
        val tempDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/apache")
        val locksDir = File("/data/user/0/com.alpha10.webserver/files/a10/temp/apache/locks")
        val conf = ApacheConfigGenerator.generateHttpdConf(
            serverRoot = File("/data/user/0/com.alpha10.webserver/files/a10/config/apache"),
            tempDir = tempDir,
            locksDir = locksDir,
            pidFile = File(tempDir, "httpd.pid"),
            mimeTypesFile = File("/data/user/0/com.alpha10.webserver/files/a10/config/apache/mime.types"),
            accessLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/apache/access.log"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/apache/error.log"),
            listenHost = "127.0.0.1",
            port = 8080,
            settings = ApacheConfigSettings(),
            vhostFilesOrdered = listOf(
                File("/data/user/0/com.alpha10.webserver/files/a10/config/apache/vhosts/default.conf"),
                File("/data/user/0/com.alpha10.webserver/files/a10/config/apache/vhosts/blog.conf")
            ),
            activeDocumentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/default"),
            activePhpEnabled = true,
            phpFpmSocket = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.sock"),
            sslCertFile = null,
            sslKeyFile = null
        )

        assertTrue(conf.contains("Mutex fcntl:${locksDir.absolutePath} default"))
        assertTrue(conf.contains("Listen 127.0.0.1:8080"))
        assertTrue(conf.contains("DefaultRuntimeDir \"${tempDir.absolutePath}\""))
        assertTrue(conf.contains("Include \"/data/user/0/com.alpha10.webserver/files/a10/config/apache/vhosts/default.conf\""))
        assertTrue(conf.contains("Include \"/data/user/0/com.alpha10.webserver/files/a10/config/apache/vhosts/blog.conf\""))
        assertFalse("Unprivileged Android Apache must not emit User directive", conf.contains("\nUser "))
        assertFalse("Unprivileged Android Apache must not emit Group directive", conf.contains("\nGroup "))
    }

    @Test
    fun `generated virtual host respects directory listing, htaccess, rewrite, and php-fpm proxy`() {
        val socket = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.sock")
        val vhostWithFeatures = ApacheConfigGenerator.generateVirtualHostConf(
            spec = ApacheVirtualHostSpec(
                folderName = "portfolio",
                domainName = "portfolio.localhost",
                documentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/portfolio"),
                phpEnabled = true,
                isActiveRoot = true
            ),
            httpPort = 8080,
            settings = ApacheConfigSettings(
                directoryListing = true,
                allowHtaccess = true,
                enableRewrite = true
            ),
            phpFpmSocket = socket
        )

        assertTrue(vhostWithFeatures.contains("ServerName portfolio.localhost"))
        assertTrue(vhostWithFeatures.contains("ServerAlias localhost 127.0.0.1 *.localhost"))
        assertTrue(vhostWithFeatures.contains("Options Indexes FollowSymLinks"))
        assertTrue(vhostWithFeatures.contains("AllowOverride All"))
        assertTrue(vhostWithFeatures.contains("RewriteEngine On"))
        assertTrue(vhostWithFeatures.contains("SetHandler \"proxy:unix:${socket.absolutePath}|fcgi://localhost/\""))
        assertTrue(vhostWithFeatures.contains("DirectoryIndex index.php index.html index.htm"))

        val vhostStatic = ApacheConfigGenerator.generateVirtualHostConf(
            spec = ApacheVirtualHostSpec(
                folderName = "docs",
                domainName = "docs.localhost",
                documentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/docs"),
                phpEnabled = false,
                isActiveRoot = false
            ),
            httpPort = 8080,
            settings = ApacheConfigSettings(
                directoryListing = false,
                allowHtaccess = false,
                enableRewrite = false
            ),
            phpFpmSocket = socket
        )

        assertFalse(vhostStatic.contains("ServerAlias"))
        assertTrue(vhostStatic.contains("Options FollowSymLinks"))
        assertTrue(vhostStatic.contains("AllowOverride None"))
        assertTrue(vhostStatic.contains("RewriteEngine Off"))
        assertFalse(vhostStatic.contains("proxy:unix:"))
        assertTrue(vhostStatic.contains("DirectoryIndex index.html index.htm"))
    }

    @Test
    fun `generated self-signed ssl php script targets provided cert and key files`() {
        val cert = File("/data/user/0/com.alpha10.webserver/files/a10/config/apache/ssl/server.crt")
        val key = File("/data/user/0/com.alpha10.webserver/files/a10/config/apache/ssl/server.key")
        val script = ApacheConfigGenerator.generateSelfSignedCertPhpScript(cert, key)
        assertTrue(script.contains("openssl_csr_sign"))
        assertTrue(script.contains(cert.absolutePath))
        assertTrue(script.contains(key.absolutePath))
    }
}
