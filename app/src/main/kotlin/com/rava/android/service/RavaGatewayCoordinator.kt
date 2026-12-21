package com.rava.android.service

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.rava.core.audio.provider.CellularAudioCapabilities
import com.rava.core.audio.provider.CellularAudioProviderRegistry
import com.rava.core.audio.session.AudioSessionConfig
import com.rava.core.audio.session.FullDuplexAudioSessionManager
import com.rava.core.audio.session.FullDuplexSessionSnapshot
import com.rava.core.audio.telemetry.AudioPipelineMetrics
import com.rava.core.audio.telemetry.AudioTelemetryCollector
import com.rava.core.compatibility.CompatibilityClassifier
import com.rava.core.compatibility.DeviceCompatibilityReport
import com.rava.core.compatibility.DeviceHardwareDetector
import com.rava.core.compatibility.WirelessDebuggingInspector
import com.rava.core.compatibility.WirelessDebuggingSnapshot
import com.rava.core.protocol.proto.AudioSdpPayload
import com.rava.core.protocol.proto.CallState
import com.rava.core.data.db.DiagnosticEventEntity
import com.rava.core.data.db.RavaDatabase
import com.rava.core.data.prefs.RavaPreferencesStore
import com.rava.core.messaging.ContactsSyncManager
import com.rava.core.messaging.SmsGatewayManager
import com.rava.core.protocol.RavaEnvelopeFactory
import com.rava.core.protocol.ReliabilityEngine
import com.rava.core.protocol.proto.AudioProviderKind
import com.rava.core.protocol.proto.CapabilitiesPayload
import com.rava.core.protocol.proto.CompatibilityClass
import com.rava.core.protocol.proto.ContactRecord
import com.rava.core.protocol.proto.ContactSyncPayload
import com.rava.core.protocol.proto.ErrorCode
import com.rava.core.protocol.proto.HeartbeatAckPayload
import com.rava.core.protocol.proto.HelloAckPayload
import com.rava.core.protocol.proto.MessageType
import com.rava.core.protocol.proto.RavaEnvelope
import com.rava.core.protocol.proto.SimInfo
import com.rava.core.protocol.proto.SimListPayload
import com.rava.core.protocol.proto.SmsDeliveryStatus
import com.rava.core.protocol.proto.SmsStatusPayload
import com.rava.core.protocol.proto.TransportMode
import com.rava.core.telecom.CallCommandResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import com.rava.core.security.KeystoreIdentityManager
import com.rava.core.security.PairingSessionManager
import com.rava.core.telecom.AuthoritativeCallController
import com.rava.core.telecom.AuthoritativeCallSnapshot
import com.rava.core.telecom.DualSimManager
import com.rava.core.telecom.RavaInCallService
import com.rava.core.telecom.SimSlotSnapshot
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.ble.BleGattTransport
import com.rava.core.transport.internet.InternetWebRtcTransport
import com.rava.core.transport.router.AutomaticTransportRouter
import com.rava.core.transport.wifi.LocalWifiTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class GatewayRuntimeState(
    val gatewayRunning: Boolean = false,
    val connectedIphoneName: String = "",
    val activeTransport: TransportMode = TransportMode.LOCAL_WIFI,
    val transportConnectionState: TransportConnectionState = TransportConnectionState.DISCONNECTED,
    val connectionUptimeMs: Long = 0L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val thermalStatus: String = "NONE",
    val activeAudioRoute: String = "EARPIECE",
    val micMuted: Boolean = false,
    val sims: List<SimSlotSnapshot> = emptyList(),
    val activeCalls: List<AuthoritativeCallSnapshot> = emptyList(),
    val compatibilityReport: DeviceCompatibilityReport? = null,
    val audioCapabilities: CellularAudioCapabilities? = null,
    val audioMetrics: AudioPipelineMetrics = AudioPipelineMetrics(),
    val rttMs: Int = 0,
    val jitterMs: Float = 0f,
    val packetLossPercent: Float = 0f,
    val lastDisconnectReason: String = "",
    val activePairingQrUri: String = "",
    val activePairingTokenId: String = "",
    val activePairingSasCode: String = "",
    val activePairingExpiresAtMs: Long = 0L,
    val fullDuplexAudio: FullDuplexSessionSnapshot = FullDuplexSessionSnapshot(),
    val wirelessDebugging: WirelessDebuggingSnapshot = WirelessDebuggingSnapshot(),
    val validationReport: DeviceValidationReport? = null,
)

/**
 * Central state & self-healing coordinator for the RAVA Android Gateway.
 * Maintains honest real-time status, zero PII in diagnostics, and automatic recovery routines.
 */
@Singleton
class RavaGatewayCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: RavaDatabase,
    private val prefsStore: RavaPreferencesStore,
    private val identityManager: KeystoreIdentityManager,
    private val pairingManager: PairingSessionManager,
    private val envelopeFactory: RavaEnvelopeFactory,
    private val reliabilityEngine: ReliabilityEngine,
    private val hardwareDetector: DeviceHardwareDetector,
    private val compatibilityClassifier: CompatibilityClassifier,
    private val audioProviderRegistry: CellularAudioProviderRegistry,
    private val audioSessionManager: FullDuplexAudioSessionManager,
    private val audioTelemetry: AudioTelemetryCollector,
    private val wirelessDebuggingInspector: WirelessDebuggingInspector,
    private val validationRunner: RavaValidationDiagnosticsRunner,
    private val dualSimManager: DualSimManager,
    private val callController: AuthoritativeCallController,
    private val localWifiTransport: LocalWifiTransport,
    private val bleGattTransport: BleGattTransport,
    private val internetTransport: InternetWebRtcTransport,
    private val transportRouter: AutomaticTransportRouter,
    private val smsGatewayManager: SmsGatewayManager,
    private val contactsSyncManager: ContactsSyncManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(GatewayRuntimeState())
    val state: StateFlow<GatewayRuntimeState> = _state.asStateFlow()

    @Volatile private var connectedSinceMs: Long = 0L
    @Volatile private var activeSessionId: String = ""

    init {
        scope.launch {
            callController.callsFlow.collect { calls ->
                _state.value = _state.value.copy(activeCalls = calls)
                synchronizeAudioWithCalls(calls)
            }
        }
        scope.launch {
            RavaInCallService.activeAudioRoute.collect { route ->
                _state.value = _state.value.copy(activeAudioRoute = route)
                audioSessionManager.onRouteChanged(route)
            }
        }
        scope.launch {
            audioSessionManager.snapshot.collect { snap ->
                _state.value = _state.value.copy(fullDuplexAudio = snap)
            }
        }
        scope.launch {
            wirelessDebuggingInspector.snapshot.collect { wd ->
                _state.value = _state.value.copy(wirelessDebugging = wd)
            }
        }
        scope.launch {
            audioTelemetry.metrics.collect { m ->
                _state.value = _state.value.copy(audioMetrics = m)
            }
        }
        scope.launch {
            localWifiTransport.health.collect { h ->
                updateTransportSnapshot(h.mode, h.state, h.rttMs, h.jitterMs, h.packetLossPercent, h.lastDisconnectReason)
            }
        }
        scope.launch {
            bleGattTransport.health.collect { h ->
                if (_state.value.activeTransport == TransportMode.BLE_GATT || h.state == TransportConnectionState.CONNECTED) {
                    updateTransportSnapshot(h.mode, h.state, h.rttMs, h.jitterMs, h.packetLossPercent, h.lastDisconnectReason)
                }
            }
        }
        // Live RAVA Link v1 inbound control message loops across all transport adapters
        scope.launch { localWifiTransport.inboundEnvelopes.collect { handleInboundEnvelope(it) } }
        scope.launch { bleGattTransport.inboundEnvelopes.collect { handleInboundEnvelope(it) } }
        scope.launch { internetTransport.inboundEnvelopes.collect { handleInboundEnvelope(it) } }
        // Periodic AutomaticTransportRouter evaluation with hysteresis & make-before-break
        scope.launch {
            while (isActive) {
                delay(2_000L)
                if (_state.value.gatewayRunning) {
                    val settings = prefsStore.settingsFlow.first()
                    val preferred = runCatching { TransportMode.valueOf(settings.preferredTransportMode) }
                        .getOrDefault(TransportMode.AUTOMATIC)
                    val decision = transportRouter.evaluate(
                        candidates = listOf(
                            localWifiTransport.health.value,
                            bleGattTransport.health.value,
                            internetTransport.health.value,
                        ),
                        preferredMode = preferred,
                        voiceActive = _state.value.activeCalls.isNotEmpty(),
                    )
                    if (decision.handoverTriggered) {
                        _state.value = _state.value.copy(activeTransport = decision.activeMode)
                        recordDiagnostic("TRANSPORT", "HANDOVER", "Switched to ${decision.activeMode} (${decision.reason})")
                    }
                }
            }
        }
    }

    private suspend fun sendOnActiveTransport(envelope: RavaEnvelope) {
        when (_state.value.activeTransport) {
            TransportMode.LOCAL_WIFI -> localWifiTransport.send(envelope)
            TransportMode.BLE_GATT -> bleGattTransport.send(envelope)
            TransportMode.INTERNET_WEBRTC -> internetTransport.send(envelope)
            else -> localWifiTransport.send(envelope).onFailure { bleGattTransport.send(envelope) }
        }
    }

    private suspend fun handleInboundEnvelope(envelope: RavaEnvelope) {
        if (!transportRouter.shouldProcessDuringMigration(envelope.messageId)) return
        when (val validation = reliabilityEngine.validateInbound(envelope)) {
            is ReliabilityEngine.ValidationOutcome.Reject -> {
                sendOnActiveTransport(
                    envelopeFactory.buildError(activeSessionId, envelope.messageId, validation.errorCode, validation.detail),
                )
                return
            }
            is ReliabilityEngine.ValidationOutcome.Duplicate -> {
                validation.cachedResponse?.let { sendOnActiveTransport(it) }
                return
            }
            ReliabilityEngine.ValidationOutcome.Accept -> Unit
        }

        val reply: RavaEnvelope? = when (envelope.messageType) {
            MessageType.HELLO -> {
                val negotiated = reliabilityEngine.negotiateVersion(
                    envelope.hello.minSupportedVersion,
                    envelope.hello.maxSupportedVersion,
                )
                if (negotiated == null) {
                    envelopeFactory.buildError(
                        "",
                        envelope.messageId,
                        ErrorCode.ERR_UNSUPPORTED_PROTOCOL_VERSION,
                        "RAVA Link v1 required",
                    )
                } else {
                    activeSessionId = java.util.UUID.randomUUID().toString()
                    reliabilityEngine.resetForSession(activeSessionId)
                    _state.value = _state.value.copy(connectedIphoneName = envelope.hello.deviceName)
                    envelopeFactory.newBuilder(activeSessionId, MessageType.HELLO_ACK, envelope.messageId)
                        .setHelloAck(
                            HelloAckPayload.newBuilder()
                                .setNegotiatedVersion(negotiated)
                                .setSessionId(activeSessionId)
                                .setDeviceName("${Build.MANUFACTURER} ${Build.MODEL}".trim())
                                .setRequiresPairing(false)
                                .build(),
                        ).build()
                }
            }
            MessageType.HEARTBEAT -> {
                envelopeFactory.newBuilder(activeSessionId, MessageType.HEARTBEAT_ACK, envelope.messageId)
                    .setHeartbeatAck(
                        HeartbeatAckPayload.newBuilder()
                            .setEchoedClientMonotonicMs(envelope.heartbeat.clientMonotonicMs)
                            .setGatewayMonotonicMs(android.os.SystemClock.elapsedRealtime())
                            .setActiveTransport(_state.value.activeTransport)
                            .build(),
                    ).build()
            }
            MessageType.CAPABILITIES -> buildCapabilitiesEnvelope(envelope.messageId)
            MessageType.SIM_LIST -> {
                val sims = dualSimManager.listActiveSims()
                val simList = SimListPayload.newBuilder()
                sims.forEach { s ->
                    simList.addSims(
                        SimInfo.newBuilder()
                            .setSubscriptionId(s.subscriptionId)
                            .setSlotIndex(s.slotIndex)
                            .setCarrierName(s.carrierName)
                            .setDisplayName(s.displayName)
                            .setCountryIso(s.countryIso)
                            .setPhoneNumberMasked(s.phoneNumberMasked)
                            .setIsDefaultVoice(s.isDefaultVoice)
                            .setIsDefaultSms(s.isDefaultSms)
                            .setSignalStrengthDbm(s.signalStrengthDbm)
                            .setSignalLevel(s.signalLevel)
                            .build(),
                    )
                }
                envelopeFactory.newBuilder(activeSessionId, MessageType.SIM_LIST, envelope.messageId)
                    .setSimList(simList.build())
                    .build()
            }
            MessageType.CALL_OUTGOING_REQUEST -> {
                val req = envelope.callOutgoingRequest
                mapCallResult(
                    envelope.messageId,
                    callController.requestOutgoingCall(
                        operationId = envelope.messageId,
                        destinationNumber = req.destinationNumber,
                        subscriptionId = req.subscriptionId,
                        explicitUserInitiated = req.explicitUserInitiated,
                    ),
                )
            }
            MessageType.CALL_ANSWER -> mapCallResult(envelope.messageId, callController.answerCall(envelope.messageId, envelope.callAnswer.callId))
            MessageType.CALL_REJECT -> mapCallResult(envelope.messageId, callController.rejectCall(envelope.messageId, envelope.callReject.callId, envelope.callReject.reason))
            MessageType.CALL_END -> mapCallResult(envelope.messageId, callController.endCall(envelope.messageId, envelope.callEnd.callId))
            MessageType.CALL_HOLD -> mapCallResult(envelope.messageId, callController.holdCall(envelope.messageId, envelope.callHold.callId))
            MessageType.CALL_RESUME -> mapCallResult(envelope.messageId, callController.resumeCall(envelope.messageId, envelope.callResume.callId))
            MessageType.CALL_MUTE -> mapCallResult(envelope.messageId, callController.setMuted(envelope.messageId, envelope.callMute.muted))
            MessageType.CALL_DTMF -> {
                val digit = envelope.callDtmf.digit.firstOrNull() ?: '?'
                mapCallResult(envelope.messageId, callController.sendDtmf(envelope.messageId, envelope.callDtmf.callId, digit))
            }
            MessageType.SMS_SEND -> {
                val req = envelope.smsSend
                val sent = smsGatewayManager.sendSms(req.localMessageId, req.recipientNumber, req.body, req.subscriptionId)
                val status = SmsStatusPayload.newBuilder()
                    .setLocalMessageId(req.localMessageId)
                    .setStatus(if (sent.isSuccess) SmsDeliveryStatus.SMS_QUEUED else SmsDeliveryStatus.SMS_FAILED)
                    .setPartCount(sent.getOrNull()?.partCount ?: 0)
                    .setErrorDetail(sent.exceptionOrNull()?.message.orEmpty())
                    .setUpdatedAtEpochMs(System.currentTimeMillis())
                    .build()
                envelopeFactory.newBuilder(activeSessionId, MessageType.SMS_STATUS, envelope.messageId)
                    .setSmsStatus(status)
                    .build()
            }
            MessageType.CONTACT_SYNC -> {
                val settings = prefsStore.settingsFlow.first()
                val res = contactsSyncManager.readContactsIncremental(
                    sinceEpochMs = envelope.contactSync.syncCursor,
                    userConsentGranted = settings.contactsSyncConsent,
                )
                if (res.isFailure) {
                    envelopeFactory.buildError(
                        activeSessionId,
                        envelope.messageId,
                        ErrorCode.ERR_CONTACTS_CONSENT_REQUIRED,
                        res.exceptionOrNull()?.message ?: "Consent required",
                    )
                } else {
                    val records = res.getOrDefault(emptyList())
                    val payload = ContactSyncPayload.newBuilder()
                        .setSyncCursor(records.maxOfOrNull { it.updatedAtEpochMs } ?: envelope.contactSync.syncCursor)
                        .setHasMore(false)
                    records.forEach { c ->
                        payload.addContacts(
                            ContactRecord.newBuilder()
                                .setContactId(c.contactId)
                                .setDisplayName(c.displayName)
                                .addAllPhoneNumbersNormalized(c.normalizedNumbers)
                                .addAllPhoneNumbersRaw(c.rawNumbers)
                                .setUpdatedAtEpochMs(c.updatedAtEpochMs)
                                .build(),
                        )
                    }
                    envelopeFactory.newBuilder(activeSessionId, MessageType.CONTACT_SYNC, envelope.messageId)
                        .setContactSync(payload.build())
                        .build()
                }
            }
            MessageType.AUDIO_OFFER -> {
                // Audio Honesty Rule: NEVER accept cellular audio offer when no authorized bidirectional provider is active
                val settings = prefsStore.settingsFlow.first()
                val offerRes = audioSessionManager.negotiateAuthorizedAudioOffer(
                    remoteSdpOffer = envelope.audioOffer.sdp,
                    config = AudioSessionConfig(
                        qualityTier = settings.audioQualityTier,
                        frameDurationMs = settings.audioFrameDurationMs,
                        enableAec = settings.aecEnabled,
                        enableNs = settings.noiseSuppressionEnabled,
                        enableAgc = settings.agcEnabled,
                        enableFec = settings.fecEnabled,
                        enableDtx = settings.dtxEnabled,
                    ),
                )
                if (offerRes.isFailure) {
                    envelopeFactory.buildError(
                        activeSessionId,
                        envelope.messageId,
                        ErrorCode.ERR_CELLULAR_AUDIO_UNAVAILABLE,
                        offerRes.exceptionOrNull()?.message ?: "No authorized bidirectional cellular audio provider available",
                    )
                } else {
                    envelopeFactory.newBuilder(activeSessionId, MessageType.AUDIO_ANSWER, envelope.messageId)
                        .setAudioAnswer(
                            AudioSdpPayload.newBuilder()
                                .setCallId(envelope.audioOffer.callId)
                                .setSdp(offerRes.getOrThrow())
                                .setPreferredFrameMs(settings.audioFrameDurationMs)
                                .setTargetBitrateBps(com.rava.core.audio.codec.RavaOpusCodecEngine.bitrateForQualityTier(settings.audioQualityTier))
                                .setFecEnabled(settings.fecEnabled)
                                .setDtxEnabled(settings.dtxEnabled)
                                .build(),
                        ).build()
                }
            }
            MessageType.UNPAIR -> {
                revokePairedDevice(envelope.deviceId)
                null
            }
            else -> null
        }

        reliabilityEngine.recordProcessed(envelope.messageId, reply)
        if (reply != null) sendOnActiveTransport(reply)
    }

    private fun buildCapabilitiesEnvelope(correlationId: String): RavaEnvelope {
        val report = _state.value.compatibilityReport
        val audio = _state.value.audioCapabilities
        val compatProto = runCatching {
            CompatibilityClass.valueOf(report?.classification?.name ?: "UNTESTED")
        }.getOrDefault(CompatibilityClass.UNTESTED)
        val audioKind = runCatching {
            AudioProviderKind.valueOf(audio?.providerType?.name ?: "NONE_UNAVAILABLE")
        }.getOrDefault(AudioProviderKind.NONE_UNAVAILABLE)

        return envelopeFactory.newBuilder(activeSessionId, MessageType.CAPABILITIES, correlationId)
            .setCapabilities(
                CapabilitiesPayload.newBuilder()
                    .setCompatibilityClass(compatProto)
                    .setActiveAudioProvider(audioKind)
                    .setCanManageCalls(report?.hardwareProfile?.hasDefaultDialerRole == true)
                    .setCanReadCallState(true)
                    .setCanCaptureCellularDownlink(audio?.canCaptureAuthorizedDownlink == true)
                    .setCanInjectCellularUplink(audio?.canDeliverAuthorizedUplink == true)
                    .setCanSyncSms(report?.hardwareProfile?.hasSmsPermissions == true)
                    .setCanSyncContacts(report?.hardwareProfile?.hasContactsPermission == true)
                    .setBleVoiceVerified(BleGattTransport.BLE_VOICE_BENCHMARK_VERIFIED)
                    .addSupportedTransports(TransportMode.LOCAL_WIFI)
                    .addSupportedTransports(TransportMode.BLE_GATT)
                    .addSupportedAudioFrameMs(10)
                    .addSupportedAudioFrameMs(20)
                    .setAudioLimitationReason(audio?.limitationReason.orEmpty())
                    .setCompatibilityDbVersion(report?.configVersion.orEmpty())
                    .build(),
            ).build()
    }

    private fun mapCallResult(correlationId: String, result: CallCommandResult): RavaEnvelope? = when (result) {
        is CallCommandResult.Rejected -> {
            val code = runCatching { ErrorCode.valueOf(result.code) }.getOrDefault(ErrorCode.ERR_INTERNAL)
            envelopeFactory.buildError(activeSessionId, correlationId, code, result.reason)
        }
        else -> null
    }

    suspend fun runFullCompatibilityProbe(): DeviceCompatibilityReport {
        val hw = hardwareDetector.detect()
        val audioSelection = audioProviderRegistry.evaluateAndSelect()
        val report = compatibilityClassifier.classify(hw, audioSelection.toCompatibilitySummary())
        val sims = dualSimManager.listActiveSims()
        val (battery, charging) = readBatteryStatus()
        val thermal = readThermalStatus()

        _state.value = _state.value.copy(
            compatibilityReport = report,
            audioCapabilities = audioSelection.capabilities,
            sims = sims,
            batteryPercent = battery,
            isCharging = charging,
            thermalStatus = thermal,
            wirelessDebugging = wirelessDebuggingInspector.readSettingsSnapshot(),
        )
        recordDiagnostic("COMPAT", report.classification.name, report.summaryMessage)
        return report
    }

    suspend fun runFullDeviceValidation(): DeviceValidationReport {
        val compat = runFullCompatibilityProbe()
        val audioSelection = audioProviderRegistry.evaluateAndSelect()
        val report = validationRunner.runFullValidation(
            capabilities = audioSelection.capabilities,
            localWifiTransport = localWifiTransport,
            rttMs = _state.value.rttMs,
            packetLossPercent = _state.value.packetLossPercent,
        )
        _state.value = _state.value.copy(
            compatibilityReport = compat,
            audioCapabilities = audioSelection.capabilities,
            wirelessDebugging = report.wirelessDebugging,
            validationReport = report,
        )
        val blockedCount = report.checks.count { it.outcome == ValidationOutcome.BLOCKED }
        recordDiagnostic(
            "VALIDATION",
            if (report.audioAudit.isBidirectionalCellularAudioReady) "AUDIO_READY" else "AUDIO_BLOCKED",
            "Checks=${report.checks.size}, blocked=$blockedCount, provider=${audioSelection.capabilities.providerName}",
        )
        return report
    }

    private suspend fun synchronizeAudioWithCalls(calls: List<AuthoritativeCallSnapshot>) {
        val hasActive = calls.any { it.state == CallState.ACTIVE }
        val hasHeld = calls.any { it.state == CallState.HELD }
        when {
            hasActive -> {
                val snap = audioSessionManager.snapshot.value
                if (snap.state == com.rava.core.audio.session.FullDuplexSessionState.INTERRUPTED) {
                    audioSessionManager.onCallResumed()
                } else if (snap.state != com.rava.core.audio.session.FullDuplexSessionState.ACTIVE) {
                    val settings = prefsStore.settingsFlow.first()
                    val res = audioSessionManager.startForActiveCall(
                        AudioSessionConfig(
                            qualityTier = settings.audioQualityTier,
                            frameDurationMs = settings.audioFrameDurationMs,
                            enableAec = settings.aecEnabled,
                            enableNs = settings.noiseSuppressionEnabled,
                            enableAgc = settings.agcEnabled,
                            enableFec = settings.fecEnabled,
                            enableDtx = settings.dtxEnabled,
                        ),
                    )
                    if (res.isFailure) {
                        recordDiagnostic(
                            "AUDIO",
                            "CELLULAR_AUDIO_UNAVAILABLE",
                            res.exceptionOrNull()?.message ?: "Authorized cellular audio provider unavailable",
                        )
                    }
                }
            }
            hasHeld -> audioSessionManager.onCallHeld()
            else -> audioSessionManager.stopSession()
        }
    }

    suspend fun startGateway(): Result<Unit> = runCatching {
        runCatching { identityManager.ensureIdentityKeyExists() }
        runFullCompatibilityProbe()
        localWifiTransport.start()
        bleGattTransport.start()
        _state.value = _state.value.copy(gatewayRunning = true)
        recordDiagnostic("GATEWAY", "STARTED", "Local Wi-Fi and BLE GATT listeners started.")
    }

    suspend fun stopGateway(reason: String = "user_stopped") {
        audioSessionManager.stopSession()
        localWifiTransport.stop(reason)
        bleGattTransport.stop(reason)
        internetTransport.stop(reason)
        connectedSinceMs = 0L
        _state.value = _state.value.copy(
            gatewayRunning = false,
            transportConnectionState = TransportConnectionState.DISCONNECTED,
            connectionUptimeMs = 0L,
            lastDisconnectReason = reason,
        )
        recordDiagnostic("GATEWAY", "STOPPED", "Gateway stopped: $reason")
    }

    fun startNewPairingSession(): PairingSessionManager.ActivePairingSession {
        val port = localWifiTransport.boundPort.takeIf { it > 0 }
        val session = pairingManager.createPairingSession(
            gatewayDeviceId = Build.MODEL ?: "RAVA-Android",
            gatewayDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            localHintHost = null,
            localHintPort = port,
        )
        // Cryptographically derive live 6-digit SAS code from ephemeral key + nonce (never hardcoded)
        val digest = java.security.MessageDigest.getInstance("SHA-256").apply {
            update(session.ephemeralKeyPair.publicKey)
            update(session.nonce)
        }.digest()
        val sasInt = java.nio.ByteBuffer.wrap(digest, 0, 4).int and 0x7FFFFFFF
        val sas6 = String.format("%06d", sasInt % 1_000_000)

        _state.value = _state.value.copy(
            activePairingQrUri = session.qrPayloadUri,
            activePairingTokenId = session.pairingTokenId,
            activePairingSasCode = sas6,
            activePairingExpiresAtMs = session.expiresAtMs,
        )
        return session
    }

    fun cancelPairingSession() {
        pairingManager.clearPairingSession()
        _state.value = _state.value.copy(
            activePairingQrUri = "",
            activePairingTokenId = "",
            activePairingSasCode = "",
            activePairingExpiresAtMs = 0L,
        )
    }

    suspend fun revokePairedDevice(deviceId: String) {
        database.pairedDeviceDao().revokeDevice(deviceId)
        val unpairEnv = envelopeFactory.newBuilder("", MessageType.UNPAIR).build()
        localWifiTransport.send(unpairEnv)
        bleGattTransport.send(unpairEnv)
        reliabilityEngine.resetForSession("")
        recordDiagnostic("SECURITY", "DEVICE_REVOKED", "Paired device revoked and remote session terminated.")
    }

    // --- Self-Healing Actions ---

    suspend fun selfHealReconnect(): String {
        recordDiagnostic("SELF_HEAL", "RECONNECT", "Resetting stale sessions and restarting transports.")
        reliabilityEngine.resetForSession("")
        localWifiTransport.stop("self_heal_restart")
        bleGattTransport.stop("self_heal_restart")
        localWifiTransport.start()
        bleGattTransport.start()
        runFullCompatibilityProbe()
        return "مسیرهای اتصال بازنشانی و بررسی شدند."
    }

    suspend fun selfHealRestartAudioPipeline(): String {
        audioTelemetry.reset()
        val selection = audioProviderRegistry.evaluateAndSelect()
        selection.selectedProvider.recover()
        _state.value = _state.value.copy(audioCapabilities = selection.capabilities)
        recordDiagnostic("SELF_HEAL", "AUDIO_RESTART", "Re-probed audio provider: ${selection.capabilities.providerName}")
        return selection.capabilities.providerName
    }

    suspend fun selfHealRollbackSafeConfig(): String {
        prefsStore.updateTransportMode("AUTOMATIC")
        prefsStore.updateLocalOnlyMode(true)
        prefsStore.updateAudioFrameDuration(20)
        prefsStore.updateAudioToggles(aec = true, ns = true, agc = true, dtx = true, fec = true)
        recordDiagnostic("SELF_HEAL", "CONFIG_ROLLBACK", "Restored safe default transport and 20ms Opus audio settings.")
        return "تنظیمات امن پیش‌فرض بازگردانی شد."
    }

    private fun updateTransportSnapshot(
        mode: TransportMode,
        connState: TransportConnectionState,
        rttMs: Int,
        jitterMs: Float,
        lossPct: Float,
        lastReason: String,
    ) {
        if (connState == TransportConnectionState.CONNECTED && connectedSinceMs == 0L) {
            connectedSinceMs = System.currentTimeMillis()
        } else if (connState == TransportConnectionState.DISCONNECTED) {
            connectedSinceMs = 0L
        }
        val uptime = if (connectedSinceMs > 0L) System.currentTimeMillis() - connectedSinceMs else 0L
        _state.value = _state.value.copy(
            activeTransport = mode,
            transportConnectionState = connState,
            rttMs = rttMs,
            jitterMs = jitterMs,
            packetLossPercent = lossPct,
            connectionUptimeMs = uptime,
            lastDisconnectReason = lastReason.ifBlank { _state.value.lastDisconnectReason },
        )
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun readThermalStatus(): String {
        val pm = context.getSystemService(PowerManager::class.java) ?: return "NONE"
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
            PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> "CRITICAL"
            else -> "NONE"
        }
    }

    private suspend fun recordDiagnostic(category: String, code: String, summary: String) {
        runCatching {
            database.diagnosticEventDao().insert(
                DiagnosticEventEntity(
                    timestampMs = System.currentTimeMillis(),
                    category = category,
                    code = code,
                    summary = summary,
                ),
            )
        }
    }
}
