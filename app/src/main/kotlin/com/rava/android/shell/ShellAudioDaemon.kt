package com.rava.android.shell

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * با UID شل (۲۰۰۰) از طریق app_process اجرا می‌شود:
 *   CLASSPATH=<base.apk> app_process /system/bin com.rava.android.shell.ShellAudioDaemon
 *
 * خروجی: /data/local/tmp/rava_audio_daemon.txt ← "<port>,<uplink 0|1>"
 * پروتکل سوکت (127.0.0.1:<port>):
 *   - downlink (سرور → اپ): 4 بایت big-endian length + PCM16 mono 16kHz
 *   - uplink   (اپ → سرور): 4 بایت big-endian length + PCM16 mono 16kHz
 */
object ShellAudioDaemon {

    private const val RATE = 16_000
    private const val FRAME_MS = 20
    private const val SAMPLES = RATE * FRAME_MS / 1000

    private val ERR_FILE = File("/data/local/tmp/rava_audio_daemon.err")
    private val PORT_FILE = File("/data/local/tmp/rava_audio_daemon.txt")

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            run()
        } catch (e: Throwable) {
            runCatching { ERR_FILE.writeText(e.stackTraceToString()) }
            throw e
        }
    }

    private fun run() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val uplinkTrack = runCatching { openUplinkTrack() }.getOrNull()
        PORT_FILE.writeText("${server.localPort},${if (uplinkTrack != null) 1 else 0}")

        val client = server.accept()
        val input = DataInputStream(client.getInputStream())
        val output = DataOutputStream(client.getOutputStream())

        // uplink: PCM از اپ → تزریق به مسیر تماس
        thread(name = "rava-uplink", isDaemon = true) {
            runCatching {
                while (true) {
                    val len = input.readInt()
                    val buf = ByteArray(len)
                    input.readFully(buf)
                    val pcm = ShortArray(len / 2) { i ->
                        ((buf[i * 2].toInt() and 0xFF) or
                            (buf[i * 2 + 1].toInt() shl 8)).toShort()
                    }
                    uplinkTrack?.write(pcm, 0, pcm.size)
                }
            }
        }

        // downlink: AudioRecord با منبع VOICE_CALL (UID=2000 مجوز دارد)
        val minBuf = AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLES * 4)
        val record = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_CALL)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .build()
        check(record.state == AudioRecord.STATE_INITIALIZED) {
            "AudioRecord init failed (state=${record.state})"
        }
        record.startRecording()
        val frame = ShortArray(SAMPLES)
        while (true) {
            val n = record.read(frame, 0, frame.size)
            if (n <= 0) continue
            val bytes = ByteArray(n * 2)
            for (i in 0 until n) {
                bytes[i * 2] = (frame[i].toInt() and 0xFF).toByte()
                bytes[i * 2 + 1] = ((frame[i].toInt() shr 8) and 0xFF).toByte()
            }
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    private fun openUplinkTrack(): AudioTrack? {
        if (Build.VERSION.SDK_INT < 33) return null
        val am = runCatching {
            val atClass = Class.forName("android.app.ActivityThread")
            val at = atClass.getMethod("systemMain").invoke(null)
            val ctx = atClass.getMethod("getSystemContext").invoke(at)
                as android.content.Context
            ctx.getSystemService(AudioManager::class.java)
        }.getOrNull() ?: return null
        if (!am.isPstnCallAudioInterceptable) return null
        return am.getCallUplinkInjectionAudioTrack()
    }
}
