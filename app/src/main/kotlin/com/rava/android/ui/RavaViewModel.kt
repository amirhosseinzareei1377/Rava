package com.rava.android.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rava.android.service.GatewayRuntimeState
import com.rava.android.service.RavaGatewayCoordinator
import com.rava.android.service.RavaGatewayService
import com.rava.core.data.db.DiagnosticEventEntity
import com.rava.core.data.db.PairedDeviceEntity
import com.rava.core.data.db.RavaDatabase
import com.rava.core.data.prefs.RavaPreferencesStore
import com.rava.core.data.prefs.RavaSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RavaViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val coordinator: RavaGatewayCoordinator,
    private val prefsStore: RavaPreferencesStore,
    private val database: RavaDatabase,
) : ViewModel() {

    val runtimeState: StateFlow<GatewayRuntimeState> = coordinator.state

    val settings: StateFlow<RavaSettings> = prefsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RavaSettings(),
    )

    val pairedDevices: StateFlow<List<PairedDeviceEntity>> = database.pairedDeviceDao()
        .observeActiveDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnostics: StateFlow<List<DiagnosticEventEntity>> = database.diagnosticEventDao()
        .observeRecent(80)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    init {
        refreshCompatibility()
    }

    fun startGateway() {
        RavaGatewayService.start(appContext)
    }

    fun toggleGateway() {
        if (runtimeState.value.gatewayRunning) {
            RavaGatewayService.stop(appContext)
        } else {
            RavaGatewayService.start(appContext)
        }
    }

    fun refreshCompatibility() {
        viewModelScope.launch {
            coordinator.runFullCompatibilityProbe()
        }
    }

    fun runFullValidation() {
        viewModelScope.launch {
            coordinator.runFullDeviceValidation()
        }
    }

    fun startPairing() {
        coordinator.startNewPairingSession()
    }

    fun cancelPairing() {
        coordinator.cancelPairingSession()
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            coordinator.revokePairedDevice(deviceId)
            _toastBanner.value = "اتصال دستگاه لغو شد."
        }
    }

    fun revokeAllActiveDevices() {
        viewModelScope.launch {
            val active = pairedDevices.value
            for (d in active) {
                coordinator.revokePairedDevice(d.deviceId)
            }
            if (active.isEmpty()) {
                coordinator.stopGateway("user_unpaired")
            }
            _toastBanner.value = "اتصال لغو شد."
        }
    }

    fun setTransportMode(mode: String) {
        viewModelScope.launch {
            prefsStore.updateTransportMode(mode)
            prefsStore.updateLocalOnlyMode(mode != "INTERNET_WEBRTC")
        }
    }

    fun setAudioQualityTier(tier: String) {
        viewModelScope.launch { prefsStore.updateAudioQualityTier(tier) }
    }

    fun setAudioFrameMs(frameMs: Int) {
        viewModelScope.launch { prefsStore.updateAudioFrameDuration(frameMs) }
    }

    fun updateAudioToggles(aec: Boolean, ns: Boolean, agc: Boolean, dtx: Boolean, fec: Boolean) {
        viewModelScope.launch { prefsStore.updateAudioToggles(aec, ns, agc, dtx, fec) }
    }

    fun updatePrivacy(
        allowOtp: Boolean,
        hideLock: Boolean,
        contacts: Boolean,
        avatars: Boolean,
        appLock: Boolean = settings.value.appLockEnabled,
    ) {
        viewModelScope.launch { prefsStore.updatePrivacy(allowOtp, hideLock, contacts, avatars, appLock) }
    }

    fun setDefaultVoiceSim(subscriptionId: Int) {
        viewModelScope.launch { prefsStore.updateDefaultVoiceSim(subscriptionId) }
    }

    fun setSubscriptionPlan(plan: String) {
        viewModelScope.launch { prefsStore.updateSubscriptionPlan(plan) }
    }

    fun setLanguage(tag: String) {
        viewModelScope.launch { prefsStore.updateLanguage(tag) }
    }

    fun setDarkMode(mode: String) {
        viewModelScope.launch { prefsStore.updateDarkMode(mode) }
    }

    fun runSelfHealReconnect() {
        viewModelScope.launch { _toastBanner.value = coordinator.selfHealReconnect() }
    }

    fun runSelfHealAudio() {
        viewModelScope.launch {
            val provider = coordinator.selfHealRestartAudioPipeline()
            _toastBanner.value = "بررسی صدا انجام شد: $provider"
        }
    }

    fun runSelfHealRollback() {
        viewModelScope.launch { _toastBanner.value = coordinator.selfHealRollbackSafeConfig() }
    }

    fun clearLocalData() {
        viewModelScope.launch {
            database.smsMessageDao().clearAllLocal()
            database.callRecordDao().clearAll()
            _toastBanner.value = "داده‌های محلی پاک شدند."
        }
    }

    fun showNotice(message: String) {
        _toastBanner.value = message
    }

    fun dismissBanner() {
        _toastBanner.value = null
    }
}
