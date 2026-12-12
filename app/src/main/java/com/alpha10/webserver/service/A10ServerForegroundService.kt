package com.alpha10.webserver.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.alpha10.webserver.A10Application
import com.alpha10.webserver.R
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.presentation.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class A10ServerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) {
            val coreManager = (application as A10Application).appContainer.serverCoreManager
            serviceScope.launch {
                coreManager.stopAllEngines()
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val coreManager = (application as A10Application).appContainer.serverCoreManager
        val statuses = coreManager.engineStatuses.value
        val activeEngine = coreManager.activeWebEngine.value
        val runningWebEngine = listOf(
            com.alpha10.webserver.domain.model.EngineType.NGINX,
            com.alpha10.webserver.domain.model.EngineType.APACHE
        ).firstOrNull { statuses[it]?.state == EngineState.RUNNING }
        val mariaDbRunning = statuses[com.alpha10.webserver.domain.model.EngineType.MARIADB]?.state == EngineState.RUNNING
        val mariaDbPort = coreManager.mariadbSettings.value.port
        val mysqlRunning = statuses[com.alpha10.webserver.domain.model.EngineType.MYSQL]?.state == EngineState.RUNNING
        val mysqlPort = coreManager.mysqlSettings.value.port
        val runningCount = statuses.values.count { it.state == EngineState.RUNNING }
        val port = coreManager.nginxPort.value
        val notification = buildNotification(
            contentText = when {
                runningWebEngine != null && (mariaDbRunning || mysqlRunning) -> {
                    val dbs = buildList {
                        if (mariaDbRunning) add("MariaDB :$mariaDbPort")
                        if (mysqlRunning) add("MySQL :$mysqlPort")
                    }.joinToString(" & ")
                    "${runningWebEngine.displayName} (:$port) & $dbs running"
                }
                runningWebEngine != null -> "${runningWebEngine.displayName} running on http://127.0.0.1:$port"
                mariaDbRunning && mysqlRunning -> "MariaDB (:$mariaDbPort) & MySQL (:$mysqlPort) running"
                mariaDbRunning -> "MariaDB running on 127.0.0.1:$mariaDbPort"
                mysqlRunning -> "MySQL (Exp.) running on 127.0.0.1:$mysqlPort"
                runningCount > 0 -> "${activeEngine.displayName} stack active ($runningCount running)"
                else -> "A10 Server Supervisor active"
            }
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        return START_STICKY
    }

    override fun onDestroy() {
        val coreManager = (application as A10Application).appContainer.serverCoreManager
        serviceScope.launch(Dispatchers.IO) {
            coreManager.stopAllEngines()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, A10ServerForegroundService::class.java).apply { action = ACTION_STOP_ALL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_server_notification)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .addAction(0, "Stop All", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "a10_server_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP_ALL = "com.alpha10.webserver.ACTION_STOP_ALL"
    }
}
