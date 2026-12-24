package com.newapi.admin

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.newapi.admin.ui.AppRoot
import com.newapi.admin.ui.RouteRequest
import com.newapi.admin.ui.Routes
import com.newapi.admin.ui.requestHighestRefreshRate
import com.newapi.admin.ui.theme.NewApiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        Graph.init(this)
        // A recreated activity keeps its intent; only the first start should follow it.
        if (savedInstanceState == null) followIntent(intent)
        setContent {
            NewApiTheme {
                AppRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        followIntent(intent)
    }

    private fun followIntent(intent: Intent) {
        // Notifications posted by an older version still carry the boolean.
        val route = intent.getStringExtra(EXTRA_OPEN_ROUTE) ?: if (intent.getBooleanExtra(EXTRA_OPEN_UPSTREAM, false)) Routes.UPSTREAM else return
        // Any app can start this activity, so only the screens that notifications lead to are accepted.
        if (route in listOf(Routes.UPSTREAM, Routes.CHANNELS, Routes.DASHBOARD)) RouteRequest.pending.value = route
    }

    companion object {
        const val EXTRA_OPEN_ROUTE = "open_route"
        private const val EXTRA_OPEN_UPSTREAM = "open_upstream"
    }
}
