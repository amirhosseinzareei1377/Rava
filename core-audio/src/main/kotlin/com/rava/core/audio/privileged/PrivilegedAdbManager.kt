package com.rava.core.audio.privileged

import android.content.Context
import android.util.Base64
import android.util.Log
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * مدیریت Wireless Debugging: pair → connect → اجرای دیمون با UID شل.
 * دیمون با CLASSPATH=base.apk و app_process اجرا می‌شود و چون UID=2000 دارد،
 * به CAPTURE_AUDIO_OUTPUT و CALL_AUDIO_INTERCEPTION دسترسی پیدا می‌کند.
 */
class PrivilegedAdbManager(context: Context) {

    companion object {
        private const val TAG = "RavaPrivAdb"
        private const val PREFS = "rava_priv_adb"
        private const val DAEMON_FILE = "/data/local/tmp/rava_audio_daemon.txt"
        private const val DAEMON_ERR = "/data/local/tmp/rava_audio_daemon.err"
        const val DAEMON_CLASS = "com.rava.android.shell.ShellAudioDaemon"
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var adb: Dadb? = null

    suspend fun pair(host: String, pairingPort: Int, pairingCode: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val result = Dadb.pair(
                    Dadb.PairingConfig(
                        pairingCode = pairingCode,
                        pairingHost = host,
                        pairingPort = pairingPort,
                    )
                )
                saveKey(result.keyPair)
                result.connectionPort
            }.onFailure { Log.e(TAG, "pair failed", it) }
        }

    suspend fun connect(host: String, connectionPort: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val key = loadKey() ?: error("ابتدا pair() را صدا بزن")
                adb = Dadb.create(host = host, port = connectionPort, keyPair = key)
            }.onFailure { Log.e(TAG, "connect failed", it) }
        }

    fun isConnected(): Boolean = adb != null

    suspend fun startShellDaemon(): Result<DaemonHandle> = withContext(Dispatchers.IO) {
        runCatching {
            val d = adb ?: error("ADB وصل نیست")
            val apk = d.shell("pm path ${appContext.packageName}")
                .output.lineSequence()
                .firstOrNull { it.startsWith("package:") }
                ?.removePrefix("package:")?.trim()
                ?: error("مسیر APK پیدا نشد")

            d.shell("rm -f $DAEMON_FILE $DAEMON_ERR")
            d.shell(
                "CLASSPATH=$apk app_process /system/bin $DAEMON_CLASS " +
                    "> /dev/null 2> $DAEMON_ERR &"
            )

            var raw: String? = null
            repeat(30) {
                if (raw == null) {
                    val out = d.shell("cat $DAEMON_FILE 2>/dev/null").output.trim()
                    if (out.isNotEmpty()) raw = out else Thread.sleep(150)
                }
            }
            val err = d.shell("cat $DAEMON_ERR 2>/dev/null").output
            val text = raw ?: error("دیمون بالا نیامد. stderr:\n$err")
            val parts = text.split(",")
            DaemonHandle(
                port = parts[0].toInt(),
                uplinkSupported = parts.getOrNull(1) == "1",
            )
        }.onFailure { Log.e(TAG, "daemon start failed", it) }
    }

    suspend fun stopShellDaemon() = withContext(Dispatchers.IO) {
        runCatching {
            adb?.shell("pkill -f $DAEMON_CLASS; rm -f $DAEMON_FILE $DAEMON_ERR")
        }
        Unit
    }

    private fun saveKey(k: KeyPair) {
        prefs.edit()
            .putString("pub", Base64.encodeToString(k.public.encoded, 0))
            .putString("priv", Base64.encodeToString(k.private.encoded, 0))
            .apply()
    }

    private fun loadKey(): KeyPair? {
        val pub = prefs.getString("pub", null) ?: return null
        val priv = prefs.getString("priv", null) ?: return null
        val kf = KeyFactory.getInstance("RSA")
        return KeyPair(
            kf.generatePublic(X509EncodedKeySpec(Base64.decode(pub, 0))),
            kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(priv, 0))),
        )
    }
}

data class DaemonHandle(val port: Int, val uplinkSupported: Boolean)
