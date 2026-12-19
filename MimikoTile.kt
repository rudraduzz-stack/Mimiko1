package com.mimiko.app

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class MimikoTile : TileService() {
    override fun onStartListening() { refresh() }

    private fun refresh() {
        val t = qsTile ?: return
        t.state = if (CallService.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Mimiko"
        t.updateTile()
    }

    override fun onClick() {
        if (CallService.running) startService(Intent(this, CallService::class.java).setAction(CallService.ACT_STOP))
        else try { startForegroundService(Intent(this, CallService::class.java)) }
        catch (e: Exception) {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Handler(Looper.getMainLooper()).postDelayed({ refresh() }, 900)
    }
}
