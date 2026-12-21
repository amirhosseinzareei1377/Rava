package com.rava.android.di

import android.content.Context
import androidx.room.Room
import com.rava.android.service.RavaValidationDiagnosticsRunner
import com.rava.core.audio.provider.AndroidCellularAudioCapabilitiesAuditor
import com.rava.core.audio.provider.BluetoothHfpBridgeProvider
import com.rava.core.audio.provider.CellularAudioProviderRegistry
import com.rava.core.audio.provider.SystemTelephonyAudioProvider
import com.rava.core.audio.provider.UsbAudioBridgeProvider
import com.rava.core.audio.session.FullDuplexAudioSessionManager
import com.rava.core.audio.telemetry.AudioTelemetryCollector
import com.rava.core.compatibility.CompatibilityClassifier
import com.rava.core.compatibility.DeviceHardwareDetector
import com.rava.core.compatibility.WirelessDebuggingInspector
import com.rava.core.data.db.RavaDatabase
import com.rava.core.data.prefs.RavaPreferencesStore
import com.rava.core.messaging.ContactsSyncManager
import com.rava.core.messaging.SmsGatewayManager
import com.rava.core.protocol.RavaEnvelopeFactory
import com.rava.core.protocol.ReliabilityEngine
import com.rava.core.security.KeystoreIdentityManager
import com.rava.core.security.PairingSessionManager
import com.rava.core.telecom.AuthoritativeCallController
import com.rava.core.telecom.DualSimManager
import com.rava.core.telecom.EmergencyNumberGuard
import com.rava.core.telecom.RavaInCallBridge
import com.rava.core.telecom.RavaInCallService
import com.rava.core.transport.ble.BleGattTransport
import com.rava.core.transport.internet.InternetTransportConfig
import com.rava.core.transport.internet.InternetWebRtcTransport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.rava.core.transport.router.AutomaticTransportRouter
import com.rava.core.transport.wifi.LocalWifiTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RavaAppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): RavaDatabase =
        Room.databaseBuilder(context, RavaDatabase::class.java, RavaDatabase.DATABASE_NAME)
            .addMigrations(RavaDatabase.MIGRATION_1_2)
            .build()

    @Provides
    @Singleton
    fun providePreferencesStore(@ApplicationContext context: Context): RavaPreferencesStore =
        RavaPreferencesStore(context)

    @Provides
    @Singleton
    fun provideIdentityManager(): KeystoreIdentityManager = KeystoreIdentityManager()

    @Provides
    @Singleton
    fun providePairingSessionManager(): PairingSessionManager = PairingSessionManager()

    @Provides
    @Singleton
    fun provideEnvelopeFactory(@ApplicationContext context: Context): RavaEnvelopeFactory {
        val prefs = context.getSharedPreferences("rava_device_id", Context.MODE_PRIVATE)
        val deviceId = prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("id", it).apply()
        }
        return RavaEnvelopeFactory(deviceId)
    }

    @Provides
    @Singleton
    fun provideReliabilityEngine(): ReliabilityEngine = ReliabilityEngine()

    @Provides
    @Singleton
    fun provideHardwareDetector(@ApplicationContext context: Context): DeviceHardwareDetector =
        DeviceHardwareDetector(context)

    @Provides
    @Singleton
    fun provideCompatibilityClassifier(): CompatibilityClassifier = CompatibilityClassifier()

    @Provides
    @Singleton
    fun provideAudioProviderRegistry(@ApplicationContext context: Context): CellularAudioProviderRegistry =
        CellularAudioProviderRegistry(
            providers = listOf(
                SystemTelephonyAudioProvider(context),
                UsbAudioBridgeProvider(context),
                BluetoothHfpBridgeProvider(context),
            ),
        )

    @Provides
    @Singleton
    fun provideAudioTelemetryCollector(): AudioTelemetryCollector = AudioTelemetryCollector()

    @Provides
    @Singleton
    fun provideAudioCapabilitiesAuditor(@ApplicationContext context: Context): AndroidCellularAudioCapabilitiesAuditor =
        AndroidCellularAudioCapabilitiesAuditor(context)

    @Provides
    @Singleton
    fun provideWirelessDebuggingInspector(@ApplicationContext context: Context): WirelessDebuggingInspector =
        WirelessDebuggingInspector(context)

    @Provides
    @Singleton
    fun provideFullDuplexAudioSessionManager(
        @ApplicationContext context: Context,
        providerRegistry: CellularAudioProviderRegistry,
        telemetry: AudioTelemetryCollector,
    ): FullDuplexAudioSessionManager = FullDuplexAudioSessionManager(context, providerRegistry, telemetry)

    @Provides
    @Singleton
    fun provideValidationDiagnosticsRunner(
        @ApplicationContext context: Context,
        audioAuditor: AndroidCellularAudioCapabilitiesAuditor,
        wirelessDebuggingInspector: WirelessDebuggingInspector,
    ): RavaValidationDiagnosticsRunner = RavaValidationDiagnosticsRunner(context, audioAuditor, wirelessDebuggingInspector)

    @Provides
    @Singleton
    fun provideDualSimManager(@ApplicationContext context: Context): DualSimManager = DualSimManager(context)

    @Provides
    @Singleton
    fun provideAuthoritativeCallController(
        @ApplicationContext context: Context,
        dualSimManager: DualSimManager,
    ): AuthoritativeCallController {
        val executor = object : AuthoritativeCallController.TelecomActionExecutor {
            override fun placeOutgoingCall(destinationNumber: String, subscriptionId: Int): Boolean =
                dualSimManager.placeCallWithSim(destinationNumber, subscriptionId)

            override fun answerCall(callId: String): Boolean = RavaInCallService.activeInstance?.answer(callId) == true
            override fun rejectCall(callId: String, reason: String): Boolean = RavaInCallService.activeInstance?.reject(callId, reason) == true
            override fun endCall(callId: String): Boolean = RavaInCallService.activeInstance?.disconnect(callId) == true
            override fun holdCall(callId: String): Boolean = RavaInCallService.activeInstance?.hold(callId) == true
            override fun resumeCall(callId: String): Boolean = RavaInCallService.activeInstance?.unhold(callId) == true
            override fun setMuted(muted: Boolean): Boolean = RavaInCallService.activeInstance?.toggleMute(muted) == true
            override fun sendDtmf(callId: String, digit: Char): Boolean = RavaInCallService.activeInstance?.playDtmf(callId, digit) == true
        }
        val controller = AuthoritativeCallController(
            emergencyGuard = EmergencyNumberGuard.forAndroidContext(context),
            telecomExecutor = executor,
        )
        RavaInCallBridge.controller = controller
        return controller
    }

    @Provides
    @Singleton
    fun provideLocalWifiTransport(@ApplicationContext context: Context): LocalWifiTransport =
        LocalWifiTransport(context)

    @Provides
    @Singleton
    fun provideBleGattTransport(@ApplicationContext context: Context): BleGattTransport =
        BleGattTransport(context)

    @Provides
    @Singleton
    fun provideInternetWebRtcTransport(
        prefsStore: RavaPreferencesStore,
    ): InternetWebRtcTransport = InternetWebRtcTransport(
        configProvider = {
            val settings = runBlocking { prefsStore.settingsFlow.first() }
            if (settings.localOnlyMode || settings.signalingEndpointUrl.isBlank()) {
                null
            } else {
                InternetTransportConfig(
                    signalingWssUrl = settings.signalingEndpointUrl,
                    sessionToken = "",
                    turnUrls = if (settings.turnServerUrl.isNotBlank()) listOf(settings.turnServerUrl) else emptyList(),
                )
            }
        },
    )

    @Provides
    @Singleton
    fun provideAutomaticTransportRouter(): AutomaticTransportRouter = AutomaticTransportRouter()

    @Provides
    @Singleton
    fun provideSmsGatewayManager(@ApplicationContext context: Context): SmsGatewayManager =
        SmsGatewayManager(context)

    @Provides
    @Singleton
    fun provideContactsSyncManager(@ApplicationContext context: Context): ContactsSyncManager =
        ContactsSyncManager(context)
}
