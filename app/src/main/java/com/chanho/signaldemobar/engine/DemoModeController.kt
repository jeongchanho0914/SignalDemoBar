package com.chanho.signaldemobar.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.chanho.signaldemobar.overlay.StatusBarOverlayService

data class SystemReadyStatus(
    val isAccessibilityEnabled: Boolean,
    val hasWriteSecureSettings: Boolean,
    val isBatteryUnrestricted: Boolean
)

object SystemStatusHelper {
    private const val KEY_ICON_BLACKLIST = "icon_blacklist"
    private val MANAGED_ICONS = listOf("mobile", "wifi", "mute", "volume", "power_saver")

    fun checkStatus(context: Context): SystemReadyStatus {
        val writeSecure = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryOk = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

        return SystemReadyStatus(
            isAccessibilityEnabled = StatusBarOverlayService.isEnabled(context),
            hasWriteSecureSettings = writeSecure,
            isBatteryUnrestricted = batteryOk
        )
    }

    /**
     * Hides or restores Samsung's native right-side icons (mobile, wifi, mute, volume, power_saver)
     * so our 100% transparent overlay can render the exact native order with 5G/LTE signal
     * immediately to the left of the battery percentage — with zero opaque mask box.
     */
    fun setManagedIconsHidden(context: Context, hide: Boolean): Boolean {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return false

        return try {
            val current = Settings.Secure.getString(context.contentResolver, KEY_ICON_BLACKLIST)
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()

            if (hide) {
                for (icon in MANAGED_ICONS) {
                    if (!current.contains(icon)) current.add(icon)
                }
            } else {
                current.removeAll { it in MANAGED_ICONS }
            }

            Settings.Secure.putString(
                context.contentResolver,
                KEY_ICON_BLACKLIST,
                current.joinToString(",")
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}
