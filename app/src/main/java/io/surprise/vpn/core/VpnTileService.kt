package io.surprise.vpn.core

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.surprise.vpn.MainActivity
import io.surprise.vpn.data.AppRepository
import io.surprise.vpn.data.model.ConnectionStatus

class VpnTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        syncAlwaysOnState()
        val snapshot = TunnelState.state.value
        if (snapshot.isAlwaysOn) {
            openVpnSettings()
            return
        }
        val status = snapshot.status
        if (status == ConnectionStatus.DISCONNECTING) return
        if (status == ConnectionStatus.CONNECTED || status == ConnectionStatus.CONNECTING) {
            V2TunVpnService.stop(this)
            updateTile()
            return
        }

        val repository = AppRepository.get(this)
        if (repository.selectedProfile.value == null || VpnService.prepare(this) != null) {
            openApp()
            return
        }
        runCatching { V2TunVpnService.start(this) }
            .onFailure { TunnelLogs.app("Quick Settings could not start the tunnel: ${it.message}", "WARN") }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        syncAlwaysOnState()
        val snapshot = TunnelState.state.value
        val status = snapshot.status
        tile.state = if (snapshot.isAlwaysOn) Tile.STATE_ACTIVE else when (status) {
            ConnectionStatus.CONNECTED -> Tile.STATE_ACTIVE
            ConnectionStatus.CONNECTING, ConnectionStatus.DISCONNECTING -> Tile.STATE_UNAVAILABLE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = "V2-TUN"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                snapshot.isAlwaysOn -> "Managed by Android"
                status == ConnectionStatus.CONNECTED -> snapshot.networkLabel.ifBlank { "Protected" }
                status == ConnectionStatus.CONNECTING -> "Connecting"
                status == ConnectionStatus.DISCONNECTING -> "Disconnecting"
                else -> "Tap to connect"
            }
        }
        tile.updateTile()
    }

    private fun syncAlwaysOnState() {
        val isAlwaysOn = AppRepository.get(this).isAlwaysOnVpnEnabled()
        TunnelState.update { it.copy(isAlwaysOn = isAlwaysOn) }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openVpnSettings() {
        val intent = Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(
                        this,
                        1,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }.onFailure { openApp() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
