package com.alpha10.webserver

import android.app.Application
import android.content.Context
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.application.manager.ServerCoreManager
import com.alpha10.webserver.infrastructure.engine.ApacheEngine
import com.alpha10.webserver.infrastructure.engine.MariaDbEngine
import com.alpha10.webserver.infrastructure.engine.MySqlEngine
import com.alpha10.webserver.infrastructure.engine.NginxEngine
import com.alpha10.webserver.infrastructure.engine.PhpCliEngine
import com.alpha10.webserver.infrastructure.engine.PhpFpmEngine
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import com.alpha10.webserver.infrastructure.storage.WebsiteRegistryRepository

class A10AppContainer(context: Context) {
    val storageManager = A10StorageManager(context)
    val logger = A10Logger(storageManager)
    val nginxEngine = NginxEngine(storageManager, logger)
    val apacheEngine = ApacheEngine(storageManager, logger)
    val phpCliEngine = PhpCliEngine(storageManager, logger)
    val phpFpmEngine = PhpFpmEngine(storageManager, logger)
    val mariaDbEngine = MariaDbEngine(context, storageManager, logger)
    val mySqlEngine = MySqlEngine(context, storageManager, logger)
    val packageInstaller = RuntimePackageInstaller(storageManager, logger)
    val websiteRegistry = WebsiteRegistryRepository(storageManager)
    val serverCoreManager = ServerCoreManager(
        context = context,
        storageManager = storageManager,
        logger = logger,
        nginxEngine = nginxEngine,
        apacheEngine = apacheEngine,
        phpCliEngine = phpCliEngine,
        phpFpmEngine = phpFpmEngine,
        mariaDbEngine = mariaDbEngine,
        mySqlEngine = mySqlEngine,
        packageInstaller = packageInstaller,
        websiteRegistry = websiteRegistry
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
