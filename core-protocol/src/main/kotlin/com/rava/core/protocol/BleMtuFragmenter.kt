package com.rava.core.protocol

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

/**
 * CoreBluetooth-compatible MTU-aware fragmentation and reassembly for BLE GATT control messages.
 *
 * Header layout (6 bytes):
 *   Byte 0:    Flags (bit 0 = FIRST_FRAG, bit 1 = LAST_FRAG)
 *   Byte 1..2: uint16_be transfer_id
 *   Byte 3:    uint8 fragment_index (0..255)
 *   Byte 4:    uint8 fragment_count (1..255)
 *   Byte 5:    uint8 crc8_ccitt over fragment payload
 */
class BleMtuFragmenter(
    private val reassemblyTimeoutMs: Long = 5_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        const val ATT_OVERHEAD_BYTES = 3
        const val HEADER_BYTES = 6
        const val MIN_NEGOTIATED_MTU = 23
        const val FLAG_FIRST = 0x01
        const val FLAG_LAST = 0x02

        fun crc8Ccitt(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
            var crc = 0x00
            for (i in offset until (offset + length)) {
                crc = crc xor (data[i].toInt() and 0xFF)
                repeat(8) {
                    crc = if ((crc and 0x80) != 0) {
                        ((crc shl 1) xor 0x07) and 0xFF
                    } else {
                        (crc shl 1) and 0xFF
                    }
                }
            }
            return crc
        }
    }

    private val nextTransferId = AtomicInteger(0)
    private val activeTransfers = ConcurrentHashMap<Int, TransferBuffer>()

    private data class TransferBuffer(
        val fragmentCount: Int,
        val createdAtMs: Long,
        val chunks: Array<ByteArray?> = arrayOfNulls(fragmentCount),
        var receivedCount: Int = 0,
    )

    sealed class ReassemblyResult {
        data object Incomplete : ReassemblyResult()
        data class Complete(val transferId: Int, val payload: ByteArray) : ReassemblyResult()
        data class Invalid(val reason: String) : ReassemblyResult()
    }

    fun fragment(payload: ByteArray, negotiatedMtu: Int): List<ByteArray> {
        val effectiveMtu = negotiatedMtu.coerceAtLeast(MIN_NEGOTIATED_MTU)
        val maxChunk = effectiveMtu - ATT_OVERHEAD_BYTES - HEADER_BYTES
        require(maxChunk > 0) { "Negotiated MTU too small: $negotiatedMtu" }

        val fragmentCount = if (payload.isEmpty()) 1 else ceil(payload.size.toDouble() / maxChunk).toInt()
        require(fragmentCount <= 255) {
            "Payload too large for BLE GATT framing ($fragmentCount fragments > 255)"
        }

        val transferId = nextTransferId.incrementAndGet() and 0xFFFF
        val frames = ArrayList<ByteArray>(fragmentCount)

        for (index in 0 until fragmentCount) {
            val start = index * maxChunk
            val end = minOf(start + maxChunk, payload.size)
            val sliceLen = end - start
            val frame = ByteArray(HEADER_BYTES + sliceLen)

            var flags = 0
            if (index == 0) flags = flags or FLAG_FIRST
            if (index == fragmentCount - 1) flags = flags or FLAG_LAST

            frame[0] = flags.toByte()
            frame[1] = ((transferId ushr 8) and 0xFF).toByte()
            frame[2] = (transferId and 0xFF).toByte()
            frame[3] = index.toByte()
            frame[4] = fragmentCount.toByte()
            frame[5] = crc8Ccitt(payload, start, sliceLen).toByte()

            if (sliceLen > 0) {
                System.arraycopy(payload, start, frame, HEADER_BYTES, sliceLen)
            }
            frames.add(frame)
        }
        return frames
    }

    fun feedFragment(frame: ByteArray): ReassemblyResult {
        purgeExpired()
        if (frame.size < HEADER_BYTES) {
            return ReassemblyResult.Invalid("Fragment shorter than 6-byte header")
        }

        val transferId = ((frame[1].toInt() and 0xFF) shl 8) or (frame[2].toInt() and 0xFF)
        val fragIndex = frame[3].toInt() and 0xFF
        val fragCount = frame[4].toInt() and 0xFF
        val expectedCrc = frame[5].toInt() and 0xFF

        if (fragCount <= 0 || fragIndex >= fragCount) {
            return ReassemblyResult.Invalid("Out-of-bounds fragment index $fragIndex/$fragCount")
        }

        val payloadSlice = frame.copyOfRange(HEADER_BYTES, frame.size)
        val actualCrc = crc8Ccitt(payloadSlice)
        if (actualCrc != expectedCrc) {
            activeTransfers.remove(transferId)
            return ReassemblyResult.Invalid("CRC-8 mismatch on transfer $transferId fragment $fragIndex")
        }

        if (fragCount == 1) {
            return ReassemblyResult.Complete(transferId, payloadSlice)
        }

        val buffer = activeTransfers.computeIfAbsent(transferId) {
            TransferBuffer(fragmentCount = fragCount, createdAtMs = clockMs())
        }
        if (buffer.fragmentCount != fragCount) {
            activeTransfers.remove(transferId)
            return ReassemblyResult.Invalid("Inconsistent fragment count for transfer $transferId")
        }

        synchronized(buffer) {
            if (buffer.chunks[fragIndex] == null) {
                buffer.chunks[fragIndex] = payloadSlice
                buffer.receivedCount++
            }
            if (buffer.receivedCount == buffer.fragmentCount) {
                activeTransfers.remove(transferId)
                val totalSize = buffer.chunks.sumOf { it?.size ?: 0 }
                val merged = ByteArray(totalSize)
                var cursor = 0
                for (chunk in buffer.chunks) {
                    val c = chunk ?: continue
                    System.arraycopy(c, 0, merged, cursor, c.size)
                    cursor += c.size
                }
                return ReassemblyResult.Complete(transferId, merged)
            }
        }
        return ReassemblyResult.Incomplete
    }

    fun purgeExpired(): Int {
        val now = clockMs()
        var purged = 0
        val iterator = activeTransfers.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value.createdAtMs > reassemblyTimeoutMs) {
                iterator.remove()
                purged++
            }
        }
        return purged
    }
}
