package com.alpha10.webserver.domain.model

import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTypeTest {

    @Test
    fun `all configured default tcp ports are unprivileged for Android`() {
        EngineType.entries.forEach { engine ->
            val port = engine.defaultPort
            if (port != null) {
                assertTrue("Port for ${engine.name} must be >= 1024", port in 1024..65535)
            }
        }
    }
}
