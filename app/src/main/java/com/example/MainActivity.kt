package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.data.model.ReleaseReminderDeepLink
import com.example.notifications.ReleaseReminderWorker
import com.example.ui.AfterglowApp

class MainActivity : ComponentActivity() {
    private val pendingDeepLinkState = mutableStateOf<ReleaseReminderDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        pendingDeepLinkState.value = ReleaseReminderWorker.parseDeepLink(intent)
        setContent {
            AfterglowApp(
                pendingReminderDeepLink = pendingDeepLinkState.value,
                onReminderDeepLinkConsumed = {
                    pendingDeepLinkState.value = null
                    intent?.removeExtra(ReleaseReminderWorker.EXTRA_OPEN_REMINDER)
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val deepLink = ReleaseReminderWorker.parseDeepLink(intent)
        if (deepLink != null) {
            pendingDeepLinkState.value = deepLink
        }
    }
}
