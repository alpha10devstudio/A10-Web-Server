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
                safTreeUri = "content://com.android.externalstorage.documents/tree/primary%3AProjects%2Fportfolio",
                safDisplayPath = "Internal Storage/Projects/portfolio",
                port = 8080,
                engine = EngineType.NGINX,
                phpEnabled = true,
                lastSyncedAt = 1796820000000L
            )
        )

        val raw = WebsiteRegistryRepository.serializeWebsiteRecordsJson(input)
        val parsed = WebsiteRegistryRepository.parseWebsiteRecordsJson(raw)

        assertEquals(2, parsed.size)
        assertNull(parsed[0].safTreeUri)
        assertEquals(false, parsed[0].phpEnabled)
        assertEquals("My Portfolio", parsed[1].name)
        assertEquals("Internal Storage/Projects/portfolio", parsed[1].safDisplayPath)
        assertEquals(1796820000000L, parsed[1].lastSyncedAt)
        assertEquals(EngineType.NGINX, parsed[1].engine)
        assertEquals(true, parsed[1].phpEnabled)
    }
}
