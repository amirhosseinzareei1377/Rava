package com.rava.android.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.rava.android.MainActivity
import com.rava.android.R
import com.rava.android.RavaApplication
import com.rava.core.transport.TransportConnectionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Platform-compliant foreground gateway service with visible persistent notification.
 * Minimizes wake locks and avoids deceptive notifications or hidden persistence.
 */
@AndroidEntryPoint
class RavaGatewayService : LifecycleService() {

    @Inject
    lateinit var coordinator: RavaGatewayCoordinator

    override fun onCreate() {
        super.onCreate()
        promoteToForeground(coordinator.state.value)
        lifecycleScope.launch {
            coordinator.state.collect { state ->
                promoteToForeground(state)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                lifecycleScope.launch {
                    coordinator.stopGateway("notification_stop")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            else -> {
                lifecycleScope.launch {
                    coordinator.startGateway()
                }
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground(state: GatewayRuntimeState) {
        val notification = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(state: GatewayRuntimeState): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val isConnected = state.transportConnectionState == TransportConnectionState.CONNECTED
        val title = if (isConnected) {
            getString(R.string.notif_title_connected)
        } else {
            getString(R.string.notif_title_standby)
        }
        val audioReady = if (state.audioCapabilities?.isBidirectionalCellularAudioSupported == true) {
            state.audioCapabilities.providerName
        } else {
            "Call Control Only"
        }
        val content = getString(R.string.notif_body_template, state.activeTransport.name, audioReady)

        return NotificationCompat.Builder(this, RavaApplication.CHANNEL_GATEWAY_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 7001
        const val ACTION_START = "com.rava.android.ACTION_START_GATEWAY"
        const val ACTION_STOP = "com.rava.android.ACTION_STOP_GATEWAY"

        fun start(context: Context) {
            val intent = Intent(context, RavaGatewayService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RavaGatewayService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
