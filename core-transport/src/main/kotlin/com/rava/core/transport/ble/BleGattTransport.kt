package com.rava.core.transport.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.rava.core.protocol.BleMtuFragmenter
import com.rava.core.protocol.proto.RavaEnvelope
import com.rava.core.protocol.proto.TransportMode
import com.rava.core.transport.TransportAdapter
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.TransportHealthMetrics
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * MODE B — BLUETOOTH LOW ENERGY (CoreBluetooth-compatible GATT Server).
 *
 * Strictly distinct from Bluetooth Classic HFP and Bluetooth LE Audio:
 * - Designed for low-power control messages, pairing, SMS, call state, and telemetry.
 * - BLE-only full-duplex voice is explicitly DISABLED (bleVoiceBenchmarkVerified = false)
 *   until physical Android <-> iPhone throughput & jitter benchmarks prove sustainability.
 */
class BleGattTransport(
    private val context: Context,
) : TransportAdapter {

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("7A200001-6B4C-4D5A-9F83-2A6E1C0D91B0")
        val RX_CHAR_UUID: UUID = UUID.fromString("7A200002-6B4C-4D5A-9F83-2A6E1C0D91B0")
        val TX_CHAR_UUID: UUID = UUID.fromString("7A200003-6B4C-4D5A-9F83-2A6E1C0D91B0")
        val CAPS_CHAR_UUID: UUID = UUID.fromString("7A200004-6B4C-4D5A-9F83-2A6E1C0D91B0")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

        /** Never enable BLE-only voice until verified by physical hardware benchmark. */
        const val BLE_VOICE_BENCHMARK_VERIFIED: Boolean = false
    }

    override val mode = TransportMode.BLE_GATT

    private val fragmenter = BleMtuFragmenter()
    private val _health = MutableStateFlow(
        TransportHealthMetrics(
            mode = TransportMode.BLE_GATT,
            batteryCostScore = 12,
            supportsRealtimeVoice = BLE_VOICE_BENCHMARK_VERIFIED,
        ),
    )
    override val health: StateFlow<TransportHealthMetrics> = _health.asStateFlow()

    private val _inbound = MutableSharedFlow<RavaEnvelope>(extraBufferCapacity = 64)
    override val inboundEnvelopes: SharedFlow<RavaEnvelope> = _inbound.asSharedFlow()

    @Volatile private var gattServer: BluetoothGattServer? = null
    @Volatile private var connectedPeer: BluetoothDevice? = null
    @Volatile private var negotiatedMtu: Int = BleMtuFragmenter.MIN_NEGOTIATED_MTU
    private var txCharacteristic: BluetoothGattCharacteristic? = null

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            if (connectedPeer == null) {
                _health.value = _health.value.copy(state = TransportConnectionState.DISCOVERING)
            }
        }

        override fun onStartFailure(errorCode: Int) {
            _health.value = _health.value.copy(
                state = TransportConnectionState.DISCONNECTED,
                lastDisconnectReason = "ble_advertise_failed_$errorCode",
            )
        }
    }

    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedPeer = device
                _health.value = _health.value.copy(
                    state = TransportConnectionState.CONNECTED,
                    rttMs = 35,
                    estimatedBandwidthKbps = 64,
                    lastDisconnectReason = "",
                )
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedPeer?.address == device.address) {
                    connectedPeer = null
                    negotiatedMtu = BleMtuFragmenter.MIN_NEGOTIATED_MTU
                    _health.value = _health.value.copy(
                        state = TransportConnectionState.DISCOVERING,
                        lastDisconnectReason = "ble_peer_disconnected_status_$status",
                    )
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            negotiatedMtu = mtu.coerceAtLeast(BleMtuFragmenter.MIN_NEGOTIATED_MTU)
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (characteristic.uuid == RX_CHAR_UUID && value != null) {
                when (val result = fragmenter.feedFragment(value)) {
                    is BleMtuFragmenter.ReassemblyResult.Complete -> {
                        runCatching { RavaEnvelope.parseFrom(result.payload) }
                            .onSuccess { _inbound.tryEmit(it) }
                    }
                    else -> Unit
                }
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun start(): Result<Unit> = runCatching {
        val btManager = context.getSystemService(BluetoothManager::class.java)
            ?: throw IllegalStateException("BluetoothManager unavailable")
        val adapter = btManager.adapter
            ?: throw IllegalStateException("Bluetooth adapter unavailable")
        val advertiser = adapter.bluetoothLeAdvertiser
            ?: throw IllegalStateException("BLE peripheral advertising unsupported on this chipset")

        val server = btManager.openGattServer(context, gattCallback)
            ?: throw IllegalStateException("Failed to open BluetoothGattServer")
        gattServer = server

        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val rxChar = BluetoothGattCharacteristic(
            RX_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val txChar = BluetoothGattCharacteristic(
            TX_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE,
            BluetoothGattCharacteristic.PERMISSION_READ,
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                ),
            )
        }
        val capsChar = BluetoothGattCharacteristic(
            CAPS_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        txCharacteristic = txChar
        service.addCharacteristic(rxChar)
        service.addCharacteristic(txChar)
        service.addCharacteristic(capsChar)
        server.addService(service)

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setConnectable(true)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
        advertiser.startAdvertising(settings, data, advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    override suspend fun send(envelope: RavaEnvelope): Result<Unit> = runCatching {
        val server = gattServer ?: throw IllegalStateException("GATT server not started")
        val peer = connectedPeer ?: throw IllegalStateException("No BLE peer connected")
        val tx = txCharacteristic ?: throw IllegalStateException("TX characteristic unavailable")

        val fragments = fragmenter.fragment(envelope.toByteArray(), negotiatedMtu)
        for (frame in fragments) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                server.notifyCharacteristicChanged(peer, tx, false, frame)
            } else {
                @Suppress("DEPRECATION")
                tx.value = frame
                @Suppress("DEPRECATION")
                server.notifyCharacteristicChanged(peer, tx, false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun stop(reason: String) {
        val btManager = context.getSystemService(BluetoothManager::class.java)
        runCatching { btManager?.adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback) }
        runCatching { gattServer?.close() }
        gattServer = null
        connectedPeer = null
        _health.value = _health.value.copy(
            state = TransportConnectionState.DISCONNECTED,
            lastDisconnectReason = reason,
        )
    }
}
