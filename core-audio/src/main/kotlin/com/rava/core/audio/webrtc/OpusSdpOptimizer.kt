package com.rava.core.audio.webrtc

/**
 * Configures WebRTC SDP Opus parameters for low-latency mono voice:
 * - Mono voice (stereo=0;sprop-stereo=0)
 * - In-band Forward Error Correction (useinbandfec=1)
 * - Discontinuous Transmission (usedtx=1 when appropriate)
 * - Dynamic bitrate (maxaveragebitrate)
 * - Adaptive 10 ms or 20 ms packetization time (ptime / maxptime)
 */
object OpusSdpOptimizer {

    data class OpusVoiceProfile(
        val frameDurationMs: Int = 20, // 10 or 20
        val targetBitrateBps: Int = 32_000,
        val enableFec: Boolean = true,
        val enableDtx: Boolean = true,
        val maxPlaybackRateHz: Int = 16_000,
    )

    fun optimizeSdp(sdp: String, profile: OpusVoiceProfile): String {
        val lines = sdp.split("\r\n").toMutableList()
        val opusPayloadType = findOpusPayloadType(lines) ?: return sdp

        val fmtpParams = buildString {
            append("minptime=10")
            append(";useinbandfec=").append(if (profile.enableFec) "1" else "0")
            append(";usedtx=").append(if (profile.enableDtx) "1" else "0")
            append(";stereo=0;sprop-stereo=0")
            append(";maxaveragebitrate=").append(profile.targetBitrateBps.coerceIn(12_000, 64_000))
            append(";maxplaybackrate=").append(profile.maxPlaybackRateHz)
        }

        val fmtpPrefix = "a=fmtp:$opusPayloadType "
        val existingIndex = lines.indexOfFirst { it.startsWith(fmtpPrefix) }
        if (existingIndex >= 0) {
            lines[existingIndex] = "$fmtpPrefix$fmtpParams"
        } else {
            val rtpmapIndex = lines.indexOfFirst { it.startsWith("a=rtpmap:$opusPayloadType ") }
            if (rtpmapIndex >= 0) {
                lines.add(rtpmapIndex + 1, "$fmtpPrefix$fmtpParams")
            }
        }

        // Enforce ptime and maxptime inside audio media section
        val ptime = if (profile.frameDurationMs == 10) 10 else 20
        val filtered = lines.filterNot { it.startsWith("a=ptime:") || it.startsWith("a=maxptime:") }.toMutableList()
        val audioMediaIdx = filtered.indexOfFirst { it.startsWith("m=audio ") }
        if (audioMediaIdx >= 0) {
            filtered.add(audioMediaIdx + 1, "a=ptime:$ptime")
            filtered.add(audioMediaIdx + 2, "a=maxptime:${maxOf(ptime, 40)}")
        }

        return filtered.joinToString("\r\n")
    }

    private fun findOpusPayloadType(lines: List<String>): String? {
        val regex = Regex("""^a=rtpmap:(\d+)\s+opus/48000/2""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            val match = regex.find(line)
            if (match != null) return match.groupValues[1]
        }
        return null
    }
}
