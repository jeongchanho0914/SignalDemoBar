package com.chanho.signaldemobar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.chanho.signaldemobar.engine.SystemReadyStatus
import com.chanho.signaldemobar.engine.SystemStatusHelper
import com.chanho.signaldemobar.ui.MainScreen
import com.chanho.signaldemobar.ui.SignalDemoBarTheme

class MainActivity : ComponentActivity() {

    private val statusState = mutableStateOf(
        SystemReadyStatus(
            isAccessibilityEnabled = false,
            hasWriteSecureSettings = false,
            isBatteryUnrestricted = false
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshStatus()

        setContent {
            SignalDemoBarTheme {
                MainScreen(
                    systemStatus = statusState.value,
                    onRefreshStatus = ::refreshStatus
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        statusState.value = SystemStatusHelper.checkStatus(this)
    }
}
