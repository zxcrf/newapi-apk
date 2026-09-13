package com.newapi.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.newapi.admin.ui.AppRoot
import com.newapi.admin.ui.theme.NewApiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Graph.init(this)
        setContent {
            NewApiTheme {
                AppRoot()
            }
        }
    }
}
