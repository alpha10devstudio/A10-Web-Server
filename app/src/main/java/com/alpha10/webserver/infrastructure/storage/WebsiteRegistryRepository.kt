package com.alpha10.webserver.infrastructure.storage

import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalFileEntry
import com.alpha10.webserver.domain.model.MariaDbSettings
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.PhpIniSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class PersistedWebsiteRecord(
    val id: String,
    val name: String,
    val folderName: String,
    val domainName: String = if (folderName == "default") "localhost" else "$folderName.localhost",
    val safTreeUri: String? = null,
    val safDisplayPath: String? = null,
    val port: Int = 8080,
    val engine: EngineType = EngineType.NGINX,
    val phpEnabled: Boolean = false,
    val httpsEnabled: Boolean = false,
    val lastSyncedAt: Long? = null
)

data class AppUserSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val activeWebEngine: EngineType = EngineType.NGINX,
    val nginxPort: Int = 8080,
    val allowLan: Boolean = false,
    val activeSiteFolder: String = "default",
    val confirmDestructiveActions: Boolean = true,
    val debugLogging: Boolean = false
)

class WebsiteRegistryRepository(
    private val storageManager: A10StorageManager
) {
    private val registryFile: File
        get() = File(storageManager.metadataDir, "websites.json")

    private val settingsFile: File
        get() = File(storageManager.metadataDir, "app_settings.json")

    private val phpSettingsFile: File
        get() = File(storageManager.metadataDir, "php_settings.json")

    private val apacheSettingsFile: File
        get() = File(storageManager.metadataDir, "apache_settings.json")

    private val mariadbSettingsFile: File
        get() = File(storageManager.metadataDir, "mariadb_settings.json")

    private val mysqlSettingsFile: File
        get() = File(storageManager.metadataDir, "mysql_settings.json")

    fun loadWebsiteRecords(): List<PersistedWebsiteRecord> {
        storageManager.ensureDirectoryLayout()
        if (!registryFile.exists()) {
            val defaults = scanExistingFoldersForInitialRecords()
            saveWebsiteRecords(defaults)
            return defaults
        }
        return runCatching {
            val parsed = parseWebsiteRecordsJson(registryFile.readText())
            if (parsed.none { it.folderName == "default" }) {
                listOf(defaultRecord()) + parsed
            } else {
                parsed
            }
        }.getOrElse {
            scanExistingFoldersForInitialRecords()
        }
    }

    fun saveWebsiteRecords(records: List<PersistedWebsiteRecord>) {
        storageManager.ensureDirectoryLayout()
        registryFile.writeText(serializeWebsiteRecordsJson(records))
    }

    fun loadSettings(): AppUserSettings {
        storageManager.ensureDirectoryLayout()
        if (!settingsFile.exists()) return AppUserSettings()
        return runCatching {
            val obj = JSONObject(settingsFile.readText())
            val themeName = obj.optString("themeMode", AppThemeMode.DARK.name)
            val langName = obj.optString("language", AppLanguage.ENGLISH.name)
            val webEngineName = obj.optString("activeWebEngine", EngineType.NGINX.name)
            val parsedWebEngine = EngineType.entries.firstOrNull {
                it.name == webEngineName && (it == EngineType.NGINX || it == EngineType.APACHE)
            } ?: EngineType.NGINX
            AppUserSettings(
                themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName } ?: AppThemeMode.DARK,
                language = AppLanguage.entries.firstOrNull { it.name == langName } ?: AppLanguage.ENGLISH,
                activeWebEngine = parsedWebEngine,
                nginxPort = obj.optInt("nginxPort", 8080).coerceIn(1024, 65535),
                allowLan = obj.optBoolean("allowLan", false),
                activeSiteFolder = obj.optString("activeSiteFolder", "default").ifBlank { "default" },
                confirmDestructiveActions = obj.optBoolean("confirmDestructiveActions", true),
                debugLogging = obj.optBoolean("debugLogging", false)
            )
        }.getOrDefault(AppUserSettings())
    }

    fun saveSettings(settings: AppUserSettings) {
        storageManager.ensureDirectoryLayout()
        val obj = JSONObject().apply {
            put("themeMode", settings.themeMode.name)
            put("language", settings.language.name)
            put("activeWebEngine", settings.activeWebEngine.name)
            put("nginxPort", settings.nginxPort)
            put("allowLan", settings.allowLan)
            put("activeSiteFolder", settings.activeSiteFolder)
            put("confirmDestructiveActions", settings.confirmDestructiveActions)
            put("debugLogging", settings.debugLogging)
        }
        settingsFile.writeText(obj.toString(2))
    }

    fun resetAppSettingsOnly(): AppUserSettings {
        val defaults = AppUserSettings()
        saveSettings(defaults)
        return defaults
    }

    fun loadPhpIniSettings(): PhpIniSettings {
        storageManager.ensureDirectoryLayout()
        if (!phpSettingsFile.exists()) return PhpIniSettings()
        return runCatching {
            val obj = JSONObject(phpSettingsFile.readText())
            PhpIniSettings(
                memoryLimit = obj.optString("memoryLimit", "128M").ifBlank { "128M" },
                uploadMaxFilesize = obj.optString("uploadMaxFilesize", "32M").ifBlank { "32M" },
                postMaxSize = obj.optString("postMaxSize", "32M").ifBlank { "32M" },
                maxExecutionTime = obj.optInt("maxExecutionTime", 60).coerceIn(5, 3600),
                maxInputTime = obj.optInt("maxInputTime", 60).coerceIn(5, 3600),
                displayErrors = obj.optBoolean("displayErrors", true),
                errorReporting = obj.optString("errorReporting", "E_ALL").ifBlank { "E_ALL" },
                timezone = obj.optString("timezone", "UTC").ifBlank { "UTC" },
                opcacheEnabled = obj.optBoolean("opcacheEnabled", true)
            )
        }.getOrDefault(PhpIniSettings())
    }

    fun savePhpIniSettings(settings: PhpIniSettings) {
        storageManager.ensureDirectoryLayout()
        val obj = JSONObject().apply {
            put("memoryLimit", settings.memoryLimit)
            put("uploadMaxFilesize", settings.uploadMaxFilesize)
            put("postMaxSize", settings.postMaxSize)
            put("maxExecutionTime", settings.maxExecutionTime)
            put("maxInputTime", settings.maxInputTime)
            put("displayErrors", settings.displayErrors)
            put("errorReporting", settings.errorReporting)
            put("timezone", settings.timezone)
            put("opcacheEnabled", settings.opcacheEnabled)
        }
        phpSettingsFile.writeText(obj.toString(2))
    }

    fun loadApacheSettings(): ApacheConfigSettings {
        storageManager.ensureDirectoryLayout()
        if (!apacheSettingsFile.exists()) return ApacheConfigSettings()
        return runCatching {
            val obj = JSONObject(apacheSettingsFile.readText())
            ApacheConfigSettings(
                httpsEnabled = obj.optBoolean("httpsEnabled", false),
                httpsPort = obj.optInt("httpsPort", 8443).coerceIn(1024, 65535),
                directoryListing = obj.optBoolean("directoryListing", false),
                allowHtaccess = obj.optBoolean("allowHtaccess", true),
                enableRewrite = obj.optBoolean("enableRewrite", true),
                enableHeaders = obj.optBoolean("enableHeaders", true),
                enableDeflate = obj.optBoolean("enableDeflate", true),
                enableStatus = obj.optBoolean("enableStatus", true),
                maxRequestWorkers = obj.optInt("maxRequestWorkers", 16).coerceIn(4, 64)
            )
        }.getOrDefault(ApacheConfigSettings())
    }

    fun saveApacheSettings(settings: ApacheConfigSettings) {
        storageManager.ensureDirectoryLayout()
        val obj = JSONObject().apply {
            put("httpsEnabled", settings.httpsEnabled)
            put("httpsPort", settings.httpsPort)
            put("directoryListing", settings.directoryListing)
            put("allowHtaccess", settings.allowHtaccess)
            put("enableRewrite", settings.enableRewrite)
            put("enableHeaders", settings.enableHeaders)
            put("enableDeflate", settings.enableDeflate)
            put("enableStatus", settings.enableStatus)
            put("maxRequestWorkers", settings.maxRequestWorkers)
        }
        apacheSettingsFile.writeText(obj.toString(2))
    }

    fun loadMariaDbSettings(): MariaDbSettings {
        storageManager.ensureDirectoryLayout()
        if (!mariadbSettingsFile.exists()) return MariaDbSettings()
        return runCatching {
            val obj = JSONObject(mariadbSettingsFile.readText())
            MariaDbSettings(
                port = obj.optInt("port", 3306).coerceIn(1024, 65535),
                allowLan = obj.optBoolean("allowLan", false),
                charset = obj.optString("charset", "utf8mb4").ifBlank { "utf8mb4" },
                collation = obj.optString("collation", "utf8mb4_unicode_ci").ifBlank { "utf8mb4_unicode_ci" },
                innodbBufferPoolSizeMb = obj.optInt("innodbBufferPoolSizeMb", 64).coerceIn(16, 512),
                maxConnections = obj.optInt("maxConnections", 50).coerceIn(10, 200),
                hasRootPassword = obj.optBoolean("hasRootPassword", false)
            )
        }.getOrDefault(MariaDbSettings())
    }

    fun saveMariaDbSettings(settings: MariaDbSettings) {
        storageManager.ensureDirectoryLayout()
        val obj = JSONObject().apply {
            put("port", settings.port)
            put("allowLan", settings.allowLan)
            put("charset", settings.charset)
            put("collation", settings.collation)
            put("innodbBufferPoolSizeMb", settings.innodbBufferPoolSizeMb)
            put("maxConnections", settings.maxConnections)
            put("hasRootPassword", settings.hasRootPassword)
        }
        mariadbSettingsFile.writeText(obj.toString(2))
    }

    fun loadMySqlSettings(): MySqlSettings {
        storageManager.ensureDirectoryLayout()
        if (!mysqlSettingsFile.exists()) return MySqlSettings()
        return runCatching {
            val obj = JSONObject(mysqlSettingsFile.readText())
            MySqlSettings(
                port = obj.optInt("port", 3307).coerceIn(1024, 65535),
                allowLan = obj.optBoolean("allowLan", false),
                charset = obj.optString("charset", "utf8mb4").ifBlank { "utf8mb4" },
                collation = obj.optString("collation", "utf8mb4_0900_ai_ci").ifBlank { "utf8mb4_0900_ai_ci" },
                innodbBufferPoolSizeMb = obj.optInt("innodbBufferPoolSizeMb", 64).coerceIn(16, 512),
                maxConnections = obj.optInt("maxConnections", 50).coerceIn(10, 200),
                hasRootPassword = obj.optBoolean("hasRootPassword", false)
            )
        }.getOrDefault(MySqlSettings())
    }

    fun saveMySqlSettings(settings: MySqlSettings) {
        storageManager.ensureDirectoryLayout()
        val obj = JSONObject().apply {
            put("port", settings.port)
            put("allowLan", settings.allowLan)
            put("charset", settings.charset)
            put("collation", settings.collation)
            put("innodbBufferPoolSizeMb", settings.innodbBufferPoolSizeMb)
            put("maxConnections", settings.maxConnections)
            put("hasRootPassword", settings.hasRootPassword)
        }
        mysqlSettingsFile.writeText(obj.toString(2))
    }

    fun listDirectory(dir: File): Result<List<LocalFileEntry>> = runCatching {
        ensureInsideAllowedSandbox(dir)
        require(dir.exists() && dir.isDirectory) { "Directory does not exist: ${dir.name}" }
        dir.listFiles()
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map { file ->
                LocalFileEntry(
                    name = file.name,
                    absolutePath = file.absolutePath,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModifiedMillis = file.lastModified()
                )
            }
            .orEmpty()
    }

    fun createFile(parentDir: File, fileName: String, initialContent: String = ""): Result<File> = runCatching {
        ensureInsideAllowedSandbox(parentDir)
        val clean = sanitizeEntryName(fileName)
        val target = File(parentDir, clean)
        ensureInsideAllowedSandbox(target)
        require(!target.exists()) { "'$clean' already exists" }
        target.writeText(initialContent)
        target
    }

    fun createFolder(parentDir: File, folderName: String): Result<File> = runCatching {
        ensureInsideAllowedSandbox(parentDir)
        val clean = sanitizeEntryName(folderName)
        val target = File(parentDir, clean)
        ensureInsideAllowedSandbox(target)
        require(!target.exists()) { "'$clean' already exists" }
        if (!target.mkdirs()) error("Failed to create folder '$clean'")
        target
    }

    fun renameEntry(target: File, newName: String): Result<File> = runCatching {
        ensureInsideAllowedSandbox(target)
        val clean = sanitizeEntryName(newName)
        val parent = target.parentFile ?: error("Missing parent directory")
        val dest = File(parent, clean)
        ensureInsideAllowedSandbox(dest)
        require(!dest.exists()) { "'$clean' already exists" }
        if (!target.renameTo(dest)) error("Failed to rename '${target.name}'")
        dest
    }

    fun deleteEntry(target: File): Result<Unit> = runCatching {
        ensureInsideAllowedSandbox(target)
        require(target.canonicalPath != storageManager.websitesDir.canonicalPath) {
            "Cannot delete websites root directory"
        }
        require(target.canonicalPath != storageManager.defaultWebsiteDir.canonicalPath) {
            "Cannot delete default website root directory"
        }
        if (!target.deleteRecursively()) {
            error("Failed to delete '${target.name}'")
        }
    }

    fun readTextFile(file: File): Result<String> = runCatching {
        ensureInsideAllowedSandbox(file)
        require(file.exists() && file.isFile) { "File not found: ${file.name}" }
        require(file.length() <= 2 * 1024 * 1024) { "File exceeds 2 MB editor safety limit" }
        file.readText()
    }

    fun writeTextFile(file: File, content: String): Result<Unit> = runCatching {
        ensureInsideAllowedSandbox(file)
        file.writeText(content)
    }

    fun exportBackupZip(outputStream: OutputStream): Result<Int> = runCatching {
        var count = 0
        ZipOutputStream(outputStream).use { zip ->
            listOf(
                "websites" to storageManager.websitesDir,
                "config" to storageManager.configDir,
                "metadata" to storageManager.metadataDir
            ).forEach { (prefix, dir) ->
                if (dir.exists()) {
                    count += addDirectoryToZip(zip, dir, prefix)
                }
            }
        }
        count
    }

    fun computeDirectorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun addDirectoryToZip(zip: ZipOutputStream, root: File, prefix: String): Int {
        var count = 0
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(root).path.replace(File.separatorChar, '/')
            zip.putNextEntry(ZipEntry("$prefix/$rel"))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            count++
        }
        return count
    }

    private fun ensureInsideAllowedSandbox(target: File) {
        val canonical = target.canonicalPath
        val allowedRoots = listOf(
            storageManager.websitesDir.canonicalPath,
            storageManager.configDir.canonicalPath,
            storageManager.mariadbConfigDir.canonicalPath,
            storageManager.mysqlConfigDir.canonicalPath
        )
        require(allowedRoots.any { root -> canonical == root || canonical.startsWith("$root${File.separator}") }) {
            "Access outside app websites/config sandbox is blocked"
        }
        require(target.name != ".a10_client.cnf" && target.name != ".a10_mysql_client.cnf") {
            "Protected credential file cannot be edited directly"
        }
    }

    private fun sanitizeEntryName(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Name cannot be empty" }
        require(!trimmed.contains('/') && !trimmed.contains('\\') && !trimmed.contains("..")) {
            "Invalid name characters"
        }
        return trimmed
    }

    private fun scanExistingFoldersForInitialRecords(): List<PersistedWebsiteRecord> {
        val dirs = storageManager.websitesDir.listFiles()?.filter { it.isDirectory }.orEmpty()
        val mapped = dirs.map { dir ->
            if (dir.name == "default") {
                defaultRecord()
            } else {
                PersistedWebsiteRecord(
                    id = dir.name,
                    name = dir.name.split('-').joinToString(" ") { part ->
                        part.replaceFirstChar { it.uppercase() }
                    },
                    folderName = dir.name
                )
            }
        }
        return if (mapped.any { it.folderName == "default" }) mapped else listOf(defaultRecord()) + mapped
    }

    private fun defaultRecord(): PersistedWebsiteRecord = PersistedWebsiteRecord(
        id = "default",
        name = "Default Site",
        folderName = "default",
        port = 8080,
        engine = EngineType.NGINX
    )

    companion object {
        fun parseWebsiteRecordsJson(raw: String): List<PersistedWebsiteRecord> {
            val array = JSONArray(raw)
            val result = mutableListOf<PersistedWebsiteRecord>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val folderName = item.getString("folderName")
                val defaultDomain = if (folderName == "default") "localhost" else "$folderName.localhost"
                val engineName = item.optString("engine", EngineType.NGINX.name)
                result.add(
                    PersistedWebsiteRecord(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        folderName = folderName,
                        domainName = item.optString("domainName", defaultDomain).ifBlank { defaultDomain },
                        safTreeUri = item.optString("safTreeUri", "").ifBlank { null },
                        safDisplayPath = item.optString("safDisplayPath", "").ifBlank { null },
                        port = item.optInt("port", 8080),
                        engine = EngineType.entries.firstOrNull { it.name == engineName } ?: EngineType.NGINX,
                        phpEnabled = item.optBoolean("phpEnabled", false),
                        httpsEnabled = item.optBoolean("httpsEnabled", false),
                        lastSyncedAt = if (item.has("lastSyncedAt") && !item.isNull("lastSyncedAt")) {
                            item.getLong("lastSyncedAt")
                        } else null
                    )
                )
            }
            return result
        }

        fun serializeWebsiteRecordsJson(records: List<PersistedWebsiteRecord>): String {
            val array = JSONArray()
            records.forEach { rec ->
                val obj = JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("folderName", rec.folderName)
                    put("domainName", rec.domainName)
                    put("safTreeUri", rec.safTreeUri ?: JSONObject.NULL)
                    put("safDisplayPath", rec.safDisplayPath ?: JSONObject.NULL)
                    put("port", rec.port)
                    put("engine", rec.engine.name)
                    put("phpEnabled", rec.phpEnabled)
                    put("httpsEnabled", rec.httpsEnabled)
                    put("lastSyncedAt", rec.lastSyncedAt ?: JSONObject.NULL)
                }
                array.put(obj)
            }
            return array.toString(2)
        }
    }
}
