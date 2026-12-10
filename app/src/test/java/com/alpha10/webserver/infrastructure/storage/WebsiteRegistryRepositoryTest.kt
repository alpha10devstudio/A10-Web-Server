package com.alpha10.webserver.infrastructure.storage

import com.alpha10.webserver.domain.model.EngineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebsiteRegistryRepositoryTest {

    @Test
    fun `website records roundtrip preserves SAF URI and metadata`() {
        val input = listOf(
            PersistedWebsiteRecord(
                id = "default",
                name = "Default Site",
                folderName = "default",
                port = 8080,
                engine = EngineType.NGINX
            ),
            PersistedWebsiteRecord(
                id = "my-portfolio",
                name = "My Portfolio",
                folderName = "my-portfolio",
                domainName = "portfolio.local",
                safTreeUri = "content://com.android.externalstorage.documents/tree/primary%3AProjects%2Fportfolio",
                safDisplayPath = "Internal Storage/Projects/portfolio",
                port = 8080,
                engine = EngineType.APACHE,
                phpEnabled = true,
                httpsEnabled = true,
                lastSyncedAt = 1796820000000L
            )
        )

        val raw = WebsiteRegistryRepository.serializeWebsiteRecordsJson(input)
        val parsed = WebsiteRegistryRepository.parseWebsiteRecordsJson(raw)

        assertEquals(2, parsed.size)
        assertNull(parsed[0].safTreeUri)
        assertEquals("localhost", parsed[0].domainName)
        assertEquals(false, parsed[0].phpEnabled)
        assertEquals(false, parsed[0].httpsEnabled)
        assertEquals("My Portfolio", parsed[1].name)
        assertEquals("portfolio.local", parsed[1].domainName)
        assertEquals("Internal Storage/Projects/portfolio", parsed[1].safDisplayPath)
        assertEquals(1796820000000L, parsed[1].lastSyncedAt)
        assertEquals(EngineType.APACHE, parsed[1].engine)
        assertEquals(true, parsed[1].phpEnabled)
        assertEquals(true, parsed[1].httpsEnabled)
    }
}
