package com.alpha10.webserver.application.installer

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimePackageManifestTest {

    @Test
    fun `parseManifest extracts package metadata and checksum entries`() {
        val raw = """
            {
              "packageId": "nginx-default-web-v1",
              "engine": "nginx",
              "version": "1.26.2",
              "abi": "noarch",
              "packageType": "web_bundle",
              "files": [
                { "path": "index.html", "sha256": "abc123" }
              ]
            }
        """.trimIndent()

        val manifest = RuntimePackageInstaller.parseManifest(raw)
        assertEquals("nginx-default-web-v1", manifest.packageId)
        assertEquals("nginx", manifest.engine)
        assertEquals("1.26.2", manifest.version)
        assertEquals("noarch", manifest.abi)
        assertEquals("web_bundle", manifest.packageType)
        assertEquals(1, manifest.files.size)
        assertEquals("index.html", manifest.files.first().relativePath)
        assertEquals("abc123", manifest.files.first().sha256)
    }
}
