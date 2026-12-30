package com.chanho.signaldemobar.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.chanho.signaldemobar.model.SignalMode
import com.chanho.signaldemobar.model.SignalPrefs
import com.chanho.signaldemobar.overlay.StatusBarOverlayService

class DemoModeTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!StatusBarOverlayService.isEnabled(this)) {
            Toast.makeText(this, "접근성에서 '신호바 설정'을 먼저 켜주세요.", Toast.LENGTH_SHORT).show()
            refreshTileState()
            return
        }

        val config = SignalPrefs.load(this)
        val next = config.copy(isActive = !config.isActive)
        SignalPrefs.save(this, next)
        StatusBarOverlayService.requestRefresh(this)
        refreshTileState()
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val enabled = StatusBarOverlayService.isEnabled(this)
        val config = SignalPrefs.load(this)

        tile.state = when {
            !enabled -> Tile.STATE_UNAVAILABLE
            config.isActive -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = if (config.isActive) {
            val modeText = if (config.signalMode == SignalMode.AUTO) "자동" else "${config.fixedLevel}칸"
            "${config.networkType.label} $modeText"
        } else {
            "신호바"
        }
        tile.updateTile()
    }
}
