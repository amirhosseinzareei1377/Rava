package com.rava.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class RavaApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val gatewayChannel = NotificationChannel(
            CHANNEL_GATEWAY_STATUS,
            getString(R.string.notif_channel_gateway),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_gateway_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(gatewayChannel)
    }

    companion object {
        const val CHANNEL_GATEWAY_STATUS = "rava_gateway_status"
    }
}
