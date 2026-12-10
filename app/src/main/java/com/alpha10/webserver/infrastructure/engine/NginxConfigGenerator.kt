package com.alpha10.webserver.infrastructure.engine

import java.io.File

object NginxConfigGenerator {

    fun generateMimeTypes(): String = """
        types {
            text/html                             html htm shtml;
            text/css                              css;
            text/xml                              xml;
            image/gif                             gif;
            image/jpeg                            jpeg jpg;
            application/javascript                js mjs;
            application/json                      json;
            text/plain                            txt md log;
            image/png                             png;
            image/svg+xml                         svg svgz;
            image/webp                            webp;
            image/x-icon                          ico;
            font/woff                             woff;
            font/woff2                            woff2;
            application/wasm                      wasm;
            application/zip                       zip;
            application/pdf                       pdf;
        }
    """.trimIndent() + "\n"

    fun generateDefaultIndexHtml(): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="UTF-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <title>A10 Web Server</title>
            <style>
                body {
                    margin: 0;
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                    background: #0f172a;
                    color: #f8fafc;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    min-height: 100vh;
                    padding: 24px;
                    box-sizing: border-box;
                }
                .card {
                    max-width: 540px;
                    width: 100%;
                    background: #1e293b;
                    border: 1px solid #334155;
                    border-radius: 12px;
                    padding: 28px;
                }
                .badge {
                    display: inline-block;
                    padding: 4px 10px;
                    border-radius: 6px;
                    background: rgba(37, 99, 235, 0.2);
                    color: #60a5fa;
                    font-size: 12px;
                    font-weight: 600;
                    margin-bottom: 12px;
                }
                h1 { margin: 0 0 8px 0; font-size: 24px; }
                p { color: #cbd5e1; line-height: 1.6; margin: 0 0 14px 0; }
                code {
                    background: #0f172a;
                    padding: 2px 6px;
                    border-radius: 4px;
                    color: #93c5fd;
                }
                .footer { font-size: 12px; color: #94a3b8; margin-top: 20px; border-top: 1px solid #334155; padding-top: 12px; }
            </style>
        </head>
        <body>
            <div class="card">
                <div class="badge">NGINX LOCAL RUNTIME ONLINE</div>
                <h1>A10 Web Server</h1>
                <p>Your Android. Your Server. Nginx is serving this page directly from your device without requiring an Internet connection.</p>
                <p>Document Root: <code>files/a10/websites/default/</code></p>
                <div class="footer">Alpha 10 Dev Studio &bull; Offline-First Android Web Server</div>
            </div>
        </body>
        </html>
    """.trimIndent() + "\n"

    fun generateProjectIndexHtml(projectName: String, folderName: String): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="UTF-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <title>$projectName — A10 Web Server</title>
            <style>
                body {
                    margin: 0;
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                    background: #090e1a;
                    color: #f8fafc;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    min-height: 100vh;
                    padding: 24px;
                    box-sizing: border-box;
                }
                .card {
                    max-width: 540px;
                    width: 100%;
                    background: #131c30;
                    border: 1px solid #22304d;
                    border-radius: 14px;
                    padding: 28px;
                }
                h1 { margin: 0 0 10px 0; font-size: 22px; }
                p { color: #cbd5e1; line-height: 1.6; }
                code { background: #090e1a; padding: 2px 6px; border-radius: 4px; color: #60a5fa; }
            </style>
        </head>
        <body>
            <div class="card">
                <h1>$projectName</h1>
                <p>Served locally by Nginx on A10 Web Server (offline-first).</p>
                <p>Document Root: <code>files/a10/websites/$folderName/</code></p>
            </div>
        </body>
        </html>
    """.trimIndent() + "\n"

    fun generateFastCgiParams(): String = """
        fastcgi_param  QUERY_STRING       ${'$'}query_string;
        fastcgi_param  REQUEST_METHOD     ${'$'}request_method;
        fastcgi_param  CONTENT_TYPE       ${'$'}content_type;
        fastcgi_param  CONTENT_LENGTH     ${'$'}content_length;

        fastcgi_param  SCRIPT_NAME        ${'$'}fastcgi_script_name;
        fastcgi_param  REQUEST_URI        ${'$'}request_uri;
        fastcgi_param  DOCUMENT_URI       ${'$'}document_uri;
        fastcgi_param  DOCUMENT_ROOT      ${'$'}document_root;
        fastcgi_param  SERVER_PROTOCOL    ${'$'}server_protocol;
        fastcgi_param  REQUEST_SCHEME     ${'$'}scheme;
        fastcgi_param  HTTPS              ${'$'}https if_not_empty;

        fastcgi_param  GATEWAY_INTERFACE  CGI/1.1;
        fastcgi_param  SERVER_SOFTWARE    nginx/${'$'}nginx_version;

        fastcgi_param  REMOTE_ADDR        ${'$'}remote_addr;
        fastcgi_param  REMOTE_PORT        ${'$'}remote_port;
        fastcgi_param  SERVER_ADDR        ${'$'}server_addr;
        fastcgi_param  SERVER_PORT        ${'$'}server_port;
        fastcgi_param  SERVER_NAME        ${'$'}server_name;

        fastcgi_param  REDIRECT_STATUS    200;
    """.trimIndent() + "\n"

    fun generateNginxConf(
        listenHost: String,
        port: Int,
        documentRoot: File,
        mimeTypesFile: File,
        pidFile: File,
        accessLogFile: File,
        errorLogFile: File,
        tempRoot: File,
        phpFpmSocket: File? = null,
        fastcgiParamsFile: File? = null
    ): String {
        val phpEnabled = phpFpmSocket != null && fastcgiParamsFile != null
        val indexLine = if (phpEnabled) {
            "index  index.php index.html index.htm;"
        } else {
            "index  index.html index.htm;"
        }
        val phpLocationBlock = if (phpEnabled) {
            """

                    location ~ \.php${'$'} {
                        try_files ${'$'}uri =404;
                        fastcgi_pass   unix:${phpFpmSocket!!.absolutePath};
                        fastcgi_index  index.php;
                        fastcgi_param  SCRIPT_FILENAME ${'$'}document_root${'$'}fastcgi_script_name;
                        include        ${fastcgiParamsFile!!.absolutePath};
                    }
            """.trimEnd()
        } else {
            ""
        }

        return """
            worker_processes  1;
            daemon            off;
            pid               ${pidFile.absolutePath};
            error_log         ${errorLogFile.absolutePath} info;

            events {
                worker_connections  1024;
            }

            http {
                include       ${mimeTypesFile.absolutePath};
                default_type  application/octet-stream;

                sendfile        on;
                keepalive_timeout  65;
                server_tokens   off;

                access_log  ${accessLogFile.absolutePath};

                client_body_temp_path  ${File(tempRoot, "client_body").absolutePath};
                proxy_temp_path        ${File(tempRoot, "proxy").absolutePath};
                fastcgi_temp_path      ${File(tempRoot, "fastcgi").absolutePath};
                uwsgi_temp_path        ${File(tempRoot, "uwsgi").absolutePath};
                scgi_temp_path         ${File(tempRoot, "scgi").absolutePath};

                server {
                    listen       $listenHost:$port;
                    server_name  localhost;

                    root   ${documentRoot.absolutePath};
                    $indexLine

                    location / {
                        try_files ${'$'}uri ${'$'}uri/ =404;
                    }$phpLocationBlock
                }
            }
        """.trimIndent() + "\n"
    }
}
