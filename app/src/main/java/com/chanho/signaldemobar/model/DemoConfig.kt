package com.chanho.signaldemobar.model

import android.content.Context

enum class NetworkType(val label: String) {
    FIVE_G("5G"),
    LTE("LTE");

    companion object {
        fun fromName(name: String?): NetworkType =
            entries.firstOrNull { it.name == name } ?: FIVE_G
    }
}

enum class SignalMode(val label: String) {
    FIXED("고정"),
    AUTO("자동 변동");

    companion object {
        fun fromName(name: String?): SignalMode =
            entries.firstOrNull { it.name == name } ?: FIXED
    }
}

enum class AutoRange(val label: String, val minLevel: Int, val maxLevel: Int) {
    HIGH("3~4칸", 3, 4),
    MEDIUM("2~4칸", 2, 4),
    FULL("1~4칸", 1, 4);

    companion object {
        fun fromName(name: String?): AutoRange =
            entries.firstOrNull { it.name == name } ?: HIGH
    }
}

enum class AutoSpeed(val label: String, val minDelayMs: Long, val maxDelayMs: Long) {
    SLOW("느리게", 6000L, 12000L),
    NORMAL("보통", 3000L, 7000L),
    FAST("빠르게", 1200L, 3000L);

    companion object {
        fun fromName(name: String?): AutoSpeed =
            entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

enum class IconTint(val label: String, val color: Int, val dimColor: Int) {
    LIGHT("흰색 (다크 상단바)", 0xFFF2F2F2.toInt(), 0x52F2F2F2),
    DARK("검정 (밝은 상단바)", 0xFF1A1A1A.toInt(), 0x451A1A1A);

    companion object {
        fun fromName(name: String?): IconTint =
            entries.firstOrNull { it.name == name } ?: LIGHT
    }
}

data class SignalConfig(
    val isActive: Boolean = false,
    val networkType: NetworkType = NetworkType.FIVE_G,
    val signalMode: SignalMode = SignalMode.FIXED,
    val fixedLevel: Int = 4,
    val autoRange: AutoRange = AutoRange.HIGH,
    val autoSpeed: AutoSpeed = AutoSpeed.NORMAL,
    val hideOriginalMobileIcon: Boolean = true,
    val iconTint: IconTint = IconTint.LIGHT,
    val offsetRightDp: Int = 0,
    val offsetTopPx: Int = 0
)

object SignalPrefs {
    const val PREF_NAME = "signal_demo_bar_v2_prefs"

    fun load(context: Context): SignalConfig {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return SignalConfig(
            isActive = sp.getBoolean("is_active", false),
            networkType = NetworkType.fromName(sp.getString("network_type", NetworkType.FIVE_G.name)),
            signalMode = SignalMode.fromName(sp.getString("signal_mode", SignalMode.FIXED.name)),
            fixedLevel = sp.getInt("fixed_level", 4).coerceIn(1, 4),
            autoRange = AutoRange.fromName(sp.getString("auto_range", AutoRange.HIGH.name)),
            autoSpeed = AutoSpeed.fromName(sp.getString("auto_speed", AutoSpeed.NORMAL.name)),
            hideOriginalMobileIcon = sp.getBoolean("hide_original_mobile", true),
            iconTint = IconTint.fromName(sp.getString("icon_tint", IconTint.LIGHT.name)),
            offsetRightDp = sp.getInt("fine_offset_right_dp", 0).coerceIn(-30, 40),
            offsetTopPx = sp.getInt("offset_top_px", 0).coerceIn(-20, 40)
        )
    }

    fun save(context: Context, config: SignalConfig) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean("is_active", config.isActive)
            .putString("network_type", config.networkType.name)
            .putString("signal_mode", config.signalMode.name)
            .putInt("fixed_level", config.fixedLevel)
            .putString("auto_range", config.autoRange.name)
            .putString("auto_speed", config.autoSpeed.name)
            .putBoolean("hide_original_mobile", config.hideOriginalMobileIcon)
            .putString("icon_tint", config.iconTint.name)
            .putInt("fine_offset_right_dp", config.offsetRightDp)
            .putInt("offset_top_px", config.offsetTopPx)
            .apply()
    }
}
