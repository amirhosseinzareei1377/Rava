package com.rava.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import com.rava.core.telecom.EmergencyNumberGuard

/**
 * Satisfies Android RoleManager ROLE_DIALER activity intent requirements.
 * Immediately redirects emergency numbers to the system's native emergency calling UI.
 */
class DialerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val number = intent?.data?.schemeSpecificPart.orEmpty()
        val guard = EmergencyNumberGuard.forAndroidContext(this)

        if (guard.isEmergencyNumber(number)) {
            val emergencyIntent = Intent(TelecomManager.ACTION_SHOW_CALL_SETTINGS).apply {
                // Direct native emergency dial intent — never mediated by RAVA Link bridge
                action = "android.intent.action.CALL_EMERGENCY"
                data = Uri.fromParts("tel", number, null)
            }
            runCatching { startActivity(emergencyIntent) }
                .onFailure {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
                }
            finish()
            return
        }

        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
