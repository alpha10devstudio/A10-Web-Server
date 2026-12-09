package com.alpha10.webserver

import android.app.Application
import android.content.Context
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.application.manager.ServerCoreManager
import com.alpha10.webserver.infrastructure.engine.NginxEngine
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.storage.A10StorageManager

class A10AppContainer(context: Context) {
    val storageManager = A10StorageManager(context)
    val logger = A10Logger(storageManager)
    val nginxEngine = NginxEngine(storageManager, logger)
    val packageInstaller = RuntimePackageInstaller(storageManager, logger)
    val serverCoreManager = ServerCoreManager(
        context = context,
        storageManager = storageManager,
        logger = logger,
        nginxEngine = nginxEngine,
        packageInstaller = packageInstaller
    )
}

class A10Application : Application() {
    lateinit var appContainer: A10AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        appContainer = A10AppContainer(applicationContext)
    }
}
