package com.rava.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.rava.android.ui.RavaAppRoot
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val debugStartRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (BuildConfig.DEBUG) {
            debugStartRoute.value = intent?.getStringExtra(EXTRA_DEBUG_ROUTE)
        }
        setContent {
            RavaAppRoot(debugRouteOverride = debugStartRoute.value)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (BuildConfig.DEBUG) {
            debugStartRoute.value = intent.getStringExtra(EXTRA_DEBUG_ROUTE)
        }
    }

    companion object {
        const val EXTRA_DEBUG_ROUTE = "rava_debug_route"
    }
}
