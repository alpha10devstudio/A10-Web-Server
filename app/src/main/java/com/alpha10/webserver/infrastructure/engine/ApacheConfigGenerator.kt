package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.ApacheConfigSettings
import java.io.File

data class ApacheVirtualHostSpec(
    val folderName: String,
    val domainName: String,
    val documentRoot: File,
    val phpEnabled: Boolean,
    val isActiveRoot: Boolean
)

object ApacheConfigGenerator {

    fun generateMimeTypes(): String = """
        text/html                             html htm shtml
        text/css                              css
        text/xml                              xml
        image/gif                             gif
        image/jpeg                            jpeg jpg
        application/javascript                js mjs
        application/json                      json
        text/plain                            txt md log
        image/png                             png
        image/svg+xml                         svg svgz
        image/webp                            webp
        image/x-icon                          ico
        font/woff                             woff
        font/woff2                            woff2
        application/wasm                      wasm
        application/zip                       zip
        application/pdf                       pdf
    """.trimIndent() + "\n"

    fun generateVirtualHostConf(
        spec: ApacheVirtualHostSpec,
        httpPort: Int,
        settings: ApacheConfigSettings,
        phpFpmSocket: File?
    ): String {
        val optionsLine = if (settings.directoryListing) {
            "Options Indexes FollowSymLinks"
        } else {
            "Options FollowSymLinks"
        }
        val allowOverride = if (settings.allowHtaccess) "All" else "None"
        val rewriteState = if (settings.enableRewrite) "On" else "Off"
        val directoryIndex = if (spec.phpEnabled) {
            "DirectoryIndex index.php index.html index.htm"
        } else {
            "DirectoryIndex index.html index.htm"
        }
        val aliasLine = if (spec.isActiveRoot) {
            val aliases = listOf("localhost", "127.0.0.1", "*.localhost")
                .filter { it != spec.domainName }
                .joinToString(" ")
            "    ServerAlias $aliases\n"
        } else {
            ""
        }
        val phpBlock = if (spec.phpEnabled && phpFpmSocket != null) {
            """
                <FilesMatch "\.php$">
                    <If "-f %{REQUEST_FILENAME}">
                        SetHandler "proxy:unix:${phpFpmSocket.absolutePath}|fcgi://localhost/"
                    </If>
                </FilesMatch>
            """.trimIndent().prependIndent("    ") + "\n"
        } else {
            ""
        }

        return buildString {
            appendLine("<VirtualHost *:$httpPort>")
            appendLine("    ServerName ${spec.domainName}")
            if (aliasLine.isNotEmpty()) append(aliasLine)
            appendLine("    DocumentRoot \"${spec.documentRoot.absolutePath}\"")
            appendLine("    $directoryIndex")
            appendLine()
            appendLine("    <Directory \"${spec.documentRoot.absolutePath}\">")
            appendLine("        $optionsLine")
            appendLine("        AllowOverride $allowOverride")
            appendLine("        Require all granted")
            appendLine("        <IfModule mod_rewrite.c>")
            appendLine("            RewriteEngine $rewriteState")
            appendLine("        </IfModule>")
            appendLine("    </Directory>")
            if (phpBlock.isNotEmpty()) {
                appendLine()
                append(phpBlock)
            }
            appendLine("</VirtualHost>")
        }
    }

    fun generateHttpdConf(
        serverRoot: File,
        tempDir: File,
        locksDir: File,
        pidFile: File,
        mimeTypesFile: File,
        accessLogFile: File,
        errorLogFile: File,
        listenHost: String,
        port: Int,
        settings: ApacheConfigSettings,
        vhostFilesOrdered: List<File>,
        activeDocumentRoot: File,
        activePhpEnabled: Boolean,
        phpFpmSocket: File?,
        sslCertFile: File?,
        sslKeyFile: File?
    ): String {
        val sslReady = settings.httpsEnabled &&
            sslCertFile != null && sslCertFile.exists() &&
            sslKeyFile != null && sslKeyFile.exists()

        val optionsLine = if (settings.directoryListing) {
            "Options Indexes FollowSymLinks"
        } else {
            "Options FollowSymLinks"
        }
        val allowOverride = if (settings.allowHtaccess) "All" else "None"
        val rewriteState = if (settings.enableRewrite) "On" else "Off"
        val maxWorkers = settings.maxRequestWorkers.coerceIn(4, 64)

        return buildString {
            appendLine("# A10 Web Server — Generated Apache HTTP Server Configuration")
            appendLine("ServerRoot \"${serverRoot.absolutePath}\"")
            appendLine("DefaultRuntimeDir \"${tempDir.absolutePath}\"")
            appendLine("PidFile \"${pidFile.absolutePath}\"")
            appendLine("ScoreBoardFile \"${File(tempDir, "apache_runtime_status").absolutePath}\"")
            appendLine("Mutex fcntl:${locksDir.absolutePath} default")
            appendLine()
            appendLine("Listen $listenHost:$port")
            if (sslReady) {
                appendLine("Listen $listenHost:${settings.httpsPort}")
            }
            appendLine("ServerName localhost:$port")
            appendLine("ServerTokens Prod")
            appendLine("ServerSignature Off")
            appendLine("Timeout 60")
            appendLine("KeepAlive On")
            appendLine("MaxKeepAliveRequests 100")
            appendLine("KeepAliveTimeout 5")
            appendLine()
            appendLine("<IfModule mpm_prefork_module>")
            appendLine("    StartServers             1")
            appendLine("    MinSpareServers          1")
            appendLine("    MaxSpareServers          2")
            appendLine("    MaxRequestWorkers        $maxWorkers")
            appendLine("    MaxConnectionsPerChild   0")
            appendLine("</IfModule>")
            appendLine()
            appendLine("ErrorLog \"${errorLogFile.absolutePath}\"")
            appendLine("LogLevel warn")
            appendLine("LogFormat \"%h %l %u %t \\\"%r\\\" %>s %b \\\"%{Referer}i\\\" \\\"%{User-Agent}i\\\"\" combined")
            appendLine("CustomLog \"${accessLogFile.absolutePath}\" combined")
            appendLine()
            appendLine("<IfModule mod_mime.c>")
            appendLine("    TypesConfig \"${mimeTypesFile.absolutePath}\"")
            appendLine("    AddType application/x-httpd-php .php")
            appendLine("</IfModule>")
            appendLine()
            appendLine("<Directory />")
            appendLine("    AllowOverride none")
            appendLine("    Require all denied")
            appendLine("</Directory>")
            appendLine()
            appendLine("<Files \".ht*\">")
            appendLine("    Require all denied")
            appendLine("</Files>")

            if (settings.enableDeflate) {
                appendLine()
                appendLine("<IfModule mod_deflate.c>")
                appendLine("    AddOutputFilterByType DEFLATE text/html text/plain text/css application/javascript application/json image/svg+xml")
                appendLine("</IfModule>")
            }

            if (settings.enableHeaders) {
                appendLine()
                appendLine("<IfModule mod_headers.c>")
                appendLine("    Header always set X-Content-Type-Options \"nosniff\"")
                appendLine("</IfModule>")
            }

            if (settings.enableStatus) {
                appendLine()
                appendLine("<IfModule mod_status.c>")
                appendLine("    <Location \"/server-status\">")
                appendLine("        SetHandler server-status")
                appendLine("        Require local")
                appendLine("    </Location>")
                appendLine("</IfModule>")
            }

            if (vhostFilesOrdered.isNotEmpty()) {
                appendLine()
                appendLine("# Virtual Hosts (Active site included first as default fallback)")
                vhostFilesOrdered.forEach { vhostFile ->
                    appendLine("Include \"${vhostFile.absolutePath}\"")
                }
            }

            if (sslReady) {
                appendLine()
                appendLine("<IfModule mod_ssl.c>")
                appendLine("    SSLSessionCache \"none\"")
                appendLine("    SSLProtocol all -SSLv3 -TLSv1 -TLSv1.1")
                appendLine("    <VirtualHost *:${settings.httpsPort}>")
                appendLine("        ServerName localhost")
                appendLine("        DocumentRoot \"${activeDocumentRoot.absolutePath}\"")
                appendLine("        DirectoryIndex ${if (activePhpEnabled) "index.php index.html index.htm" else "index.html index.htm"}")
                appendLine("        SSLEngine on")
                appendLine("        SSLCertificateFile \"${sslCertFile!!.absolutePath}\"")
                appendLine("        SSLCertificateKeyFile \"${sslKeyFile!!.absolutePath}\"")
                appendLine("        <Directory \"${activeDocumentRoot.absolutePath}\">")
                appendLine("            $optionsLine")
                appendLine("            AllowOverride $allowOverride")
                appendLine("            Require all granted")
                appendLine("            <IfModule mod_rewrite.c>")
                appendLine("                RewriteEngine $rewriteState")
                appendLine("            </IfModule>")
                appendLine("        </Directory>")
                if (activePhpEnabled && phpFpmSocket != null) {
                    appendLine("        <FilesMatch \"\\.php$\">")
                    appendLine("            <If \"-f %{REQUEST_FILENAME}\">")
                    appendLine("                SetHandler \"proxy:unix:${phpFpmSocket.absolutePath}|fcgi://localhost/\"")
                    appendLine("            </If>")
                    appendLine("        </FilesMatch>")
                }
                appendLine("    </VirtualHost>")
                appendLine("</IfModule>")
            }
        }
    }

    fun generateSelfSignedCertPhpScript(certFile: File, keyFile: File): String = """
        <?php
        ${'$'}config = [
            "digest_alg" => "sha256",
            "private_key_bits" => 2048,
            "private_key_type" => OPENSSL_KEYTYPE_RSA,
        ];
        ${'$'}privkey = openssl_pkey_new(${'$'}config);
        if (!${'$'}privkey) { fwrite(STDERR, "openssl_pkey_new failed\n"); exit(1); }
        ${'$'}dn = [
            "countryName" => "US",
            "organizationName" => "Alpha 10 Dev Studio",
            "commonName" => "localhost",
        ];
        ${'$'}csr = openssl_csr_new(${'$'}dn, ${'$'}privkey, ${'$'}config);
        if (!${'$'}csr) { fwrite(STDERR, "openssl_csr_new failed\n"); exit(1); }
        ${'$'}x509 = openssl_csr_sign(${'$'}csr, null, ${'$'}privkey, 825, ${'$'}config);
        if (!${'$'}x509) { fwrite(STDERR, "openssl_csr_sign failed\n"); exit(1); }
        openssl_x509_export(${'$'}x509, ${'$'}certOut);
        openssl_pkey_export(${'$'}privkey, ${'$'}keyOut);
        file_put_contents('${certFile.absolutePath.replace("'", "\\'")}', ${'$'}certOut);
        file_put_contents('${keyFile.absolutePath.replace("'", "\\'")}', ${'$'}keyOut);
        echo "Generated offline self-signed SSL certificate\n";
    """.trimIndent() + "\n"
}
