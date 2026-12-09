package com.alpha10.webserver.domain.engine

import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType

interface ServerEngine {
    val engineType: EngineType

    suspend fun install(): Result<Unit>
    suspend fun start(): Result<Unit>
    suspend fun stop(): Result<Unit>
    suspend fun restart(): Result<Unit>
    suspend fun getStatus(): EngineStatus
    suspend fun validate(): Result<Unit>
}
