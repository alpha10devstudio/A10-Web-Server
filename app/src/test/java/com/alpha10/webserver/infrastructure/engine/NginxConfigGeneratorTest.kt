package com.alpha10.webserver.infrastructure.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NginxConfigGeneratorTest {

    @Test
    fun `generated nginx conf uses daemon off and unprivileged paths`() {
        val conf = NginxConfigGenerator.generateNginxConf(
            listenHost = "127.0.0.1",
            port = 8080,
            documentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/default"),
            mimeTypesFile = File("/data/user/0/com.alpha10.webserver/files/a10/config/nginx/mime.types"),
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx/nginx.pid"),
            accessLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/access.log"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/error.log"),
            tempRoot = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx")
        )

        assertTrue(conf.contains("daemon            off;"))
        assertTrue(conf.contains("listen       127.0.0.1:8080;"))
        assertTrue(conf.contains("client_body_temp_path  /data/user/0/com.alpha10.webserver/files/a10/temp/nginx/client_body;"))
        assertFalse("Unprivileged Android Nginx must not emit root-only user directive", conf.contains("\nuser "))
    }

    @Test
    fun `generated nginx conf omits fastcgi block when php socket is null`() {
        val conf = NginxConfigGenerator.generateNginxConf(
            listenHost = "127.0.0.1",
            port = 8080,
            documentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/default"),
            mimeTypesFile = File("/data/user/0/com.alpha10.webserver/files/a10/config/nginx/mime.types"),
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx/nginx.pid"),
            accessLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/access.log"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/error.log"),
            tempRoot = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx")
        )
        assertFalse(conf.contains("fastcgi_pass"))
        assertTrue(conf.contains("index  index.html index.htm;"))
    }

    @Test
    fun `generated nginx conf includes php-fpm unix socket fastcgi block when php is enabled`() {
        val socket = File("/data/user/0/com.alpha10.webserver/files/a10/temp/php/php-fpm.sock")
        val fastcgiParams = File("/data/user/0/com.alpha10.webserver/files/a10/config/nginx/fastcgi_params")
        val conf = NginxConfigGenerator.generateNginxConf(
            listenHost = "127.0.0.1",
            port = 8080,
            documentRoot = File("/data/user/0/com.alpha10.webserver/files/a10/websites/php-site"),
            mimeTypesFile = File("/data/user/0/com.alpha10.webserver/files/a10/config/nginx/mime.types"),
            pidFile = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx/nginx.pid"),
            accessLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/access.log"),
            errorLogFile = File("/data/user/0/com.alpha10.webserver/files/a10/logs/nginx/error.log"),
            tempRoot = File("/data/user/0/com.alpha10.webserver/files/a10/temp/nginx"),
            phpFpmSocket = socket,
            fastcgiParamsFile = fastcgiParams
        )

        assertTrue(conf.contains("index  index.php index.html index.htm;"))
        assertTrue(conf.contains("fastcgi_pass   unix:${socket.absolutePath};"))
        assertTrue(conf.contains("include        ${fastcgiParams.absolutePath};"))
        assertTrue(NginxConfigGenerator.generateFastCgiParams().contains("SCRIPT_NAME"))
    }

    @Test
    fun `default offline page contains no external network references`() {
        val html = NginxConfigGenerator.generateDefaultIndexHtml()
        assertTrue(html.contains("A10 Web Server"))
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
    }
}
