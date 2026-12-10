package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.model.PhpIniSettings
import java.io.File

object PhpConfigGenerator {

    fun generatePhpIni(
        settings: PhpIniSettings,
        tempDir: File,
        sessionDir: File,
        opcacheDir: File,
        errorLogFile: File,
        opcacheSoFile: File?
    ): String {
        val displayErrorsVal = if (settings.displayErrors) "On" else "Off"
        val opcacheEnableVal = if (settings.opcacheEnabled) "1" else "0"
        val opcacheDirective = if (opcacheSoFile != null && opcacheSoFile.exists()) {
            "zend_extension=${opcacheSoFile.absolutePath}"
        } else {
            "; opcache shared library not staged separately"
        }

        return """
            [PHP]
            engine = On
            short_open_tag = Off
            expose_php = Off
            max_execution_time = ${settings.maxExecutionTime.coerceIn(5, 3600)}
            max_input_time = ${settings.maxInputTime.coerceIn(5, 3600)}
            memory_limit = ${settings.memoryLimit}
            error_reporting = ${settings.errorReporting}
            display_errors = $displayErrorsVal
            display_startup_errors = $displayErrorsVal
            log_errors = On
            error_log = ${errorLogFile.absolutePath}
            post_max_size = ${settings.postMaxSize}
            upload_max_filesize = ${settings.uploadMaxFilesize}
            sys_temp_dir = ${tempDir.absolutePath}
            upload_tmp_dir = ${tempDir.absolutePath}
            date.timezone = ${settings.timezone}

            [Session]
            session.save_handler = files
            session.save_path = ${sessionDir.absolutePath}
            session.use_strict_mode = 1
            session.cookie_httponly = 1

            [opcache]
            $opcacheDirective
            opcache.enable=$opcacheEnableVal
            opcache.enable_cli=0
            opcache.memory_consumption=32
            opcache.interned_strings_buffer=8
            opcache.max_accelerated_files=4000
            opcache.validate_timestamps=1
            opcache.revalidate_freq=2
            opcache.jit=0
            opcache.protect_memory=0
            opcache.file_cache=${opcacheDir.absolutePath}
        """.trimIndent() + "\n"
    }

    fun generatePhpFpmConf(
        pidFile: File,
        errorLogFile: File,
        socketFile: File,
        poolErrorLogFile: File
    ): String {
        return """
            [global]
            pid = ${pidFile.absolutePath}
            error_log = ${errorLogFile.absolutePath}
            daemonize = no
            log_level = warning

            [www]
            listen = ${socketFile.absolutePath}
            listen.mode = 0660
            pm = ondemand
            pm.max_children = 4
            pm.process_idle_timeout = 10s
            pm.max_requests = 200
            catch_workers_output = yes
            decorate_workers_output = no
            php_admin_value[error_log] = ${poolErrorLogFile.absolutePath}
            php_admin_flag[log_errors] = on
        """.trimIndent() + "\n"
    }

    fun generateSampleInfoPhp(): String = """
        <?php
        phpinfo();
    """.trimIndent() + "\n"
}
