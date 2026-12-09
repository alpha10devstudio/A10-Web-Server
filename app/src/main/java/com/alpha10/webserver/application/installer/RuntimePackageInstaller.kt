package com.alpha10.webserver.application.installer

import com.alpha10.webserver.domain.model.RuntimeFileEntry
import com.alpha10.webserver.domain.model.RuntimePackageManifest
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class RuntimeInstallResult(
    val packageId: String,
    val engine: String,
    val version: String,
    val installedFilesCount: Int
)

class RuntimePackageInstaller(
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) {

    suspend fun installFromZipStream(inputStream: InputStream): Result<RuntimeInstallResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()

                val stagingDir = File(storageManager.tempDir, "pkg_stage_${System.currentTimeMillis()}")
                if (!stagingDir.mkdirs()) {
                    error("Unable to create package staging directory")
                }

                try {
                    extractSafely(inputStream, stagingDir)

                    val manifestFile = File(stagingDir, "manifest.json")
                    require(manifestFile.exists()) {
                        "Invalid runtime package: missing manifest.json"
                    }

                    val manifest = parseManifest(manifestFile.readText())
                    require(manifest.abi == "arm64-v8a" || manifest.abi == "noarch") {
                        "Unsupported ABI '${manifest.abi}'. Required: arm64-v8a or noarch."
                    }
                    require(manifest.packageType in setOf("config", "web_bundle", "runtime_assets")) {
                        "Unsupported packageType '${manifest.packageType}'. On Android targetSdk 34, executable binaries must be packaged in APK jniLibs; ZIP packages support config, web_bundle, and runtime_assets."
                    }

                    // Verify SHA-256 of every declared file before committing
                    for (entry in manifest.files) {
                        val stagedFile = resolveSafeChild(stagingDir, entry.relativePath)
                        require(stagedFile.exists() && stagedFile.isFile) {
                            "Missing file declared in manifest: ${entry.relativePath}"
                        }
                        val actualHash = storageManager.computeSha256(stagedFile)
                        require(actualHash.equals(entry.sha256, ignoreCase = true)) {
                            "Checksum mismatch for ${entry.relativePath}: expected ${entry.sha256}, got $actualHash"
                        }
                    }

                    val destinationRoot = when (manifest.packageType) {
                        "web_bundle" -> File(storageManager.websitesDir, manifest.engine.lowercase())
                        else -> File(storageManager.runtimeDir, manifest.engine.lowercase())
                    }
                    if (!destinationRoot.exists()) destinationRoot.mkdirs()

                    for (entry in manifest.files) {
                        val src = resolveSafeChild(stagingDir, entry.relativePath)
                        val dst = resolveSafeChild(destinationRoot, entry.relativePath)
                        dst.parentFile?.mkdirs()
                        src.copyTo(dst, overwrite = true)
                    }

                    val metadataOut = File(
                        storageManager.metadataDir,
                        "${manifest.engine.lowercase()}_${manifest.packageType}.json"
                    )
                    manifestFile.copyTo(metadataOut, overwrite = true)

                    logger.info(
                        "installer",
                        "Installed offline package ${manifest.packageId} (${manifest.engine} ${manifest.version}, ${manifest.files.size} files verified)"
                    )

                    RuntimeInstallResult(
                        packageId = manifest.packageId,
                        engine = manifest.engine,
                        version = manifest.version,
                        installedFilesCount = manifest.files.size
                    )
                } finally {
                    stagingDir.deleteRecursively()
                }
            }.onFailure { err ->
                logger.error("installer", "Offline runtime package install failed: ${err.message}")
            }
        }

    private fun extractSafely(inputStream: InputStream, destinationDir: File) {
        ZipInputStream(inputStream.buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = resolveSafeChild(destinationDir, entry.name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out ->
                        zis.copyTo(out)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun resolveSafeChild(baseDir: File, relativePath: String): File {
        val target = File(baseDir, relativePath)
        val canonicalBase = baseDir.canonicalPath
        val canonicalTarget = target.canonicalPath
        if (canonicalTarget != canonicalBase && !canonicalTarget.startsWith(canonicalBase + File.separator)) {
            throw SecurityException("Zip Slip path traversal blocked: $relativePath")
        }
        return target
    }

    companion object {
        fun parseManifest(rawJson: String): RuntimePackageManifest {
            val json = JSONObject(rawJson)
            val filesArr = json.getJSONArray("files")
            val files = buildList {
                for (i in 0 until filesArr.length()) {
                    val obj = filesArr.getJSONObject(i)
                    add(
                        RuntimeFileEntry(
                            relativePath = obj.getString("path"),
                            sha256 = obj.getString("sha256")
                        )
                    )
                }
            }
            return RuntimePackageManifest(
                packageId = json.getString("packageId"),
                engine = json.getString("engine"),
                version = json.getString("version"),
                abi = json.optString("abi", "noarch"),
                packageType = json.optString("packageType", "runtime_assets"),
                files = files
            )
        }
    }
}
