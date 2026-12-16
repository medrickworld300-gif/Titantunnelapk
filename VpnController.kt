package com.titan.tunnel.core.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.titan.tunnel.core.model.TrafficStats
import com.titan.tunnel.core.model.TunnelStatus
import kotlinx.coroutines.flow.MutableStateFlow

/** Pont d'état entre le service VPN et l'interface. */
object VpnController {
    val status = MutableStateFlow(TunnelStatus())
    val traffic = MutableStateFlow(TrafficStats())

    fun start(context: Context, profileId: String) {
        val intent = Intent(context, TitanVpnService::class.java)
            .setAction(TitanVpnService.ACTION_START)
            .putExtra(TitanVpnService.EXTRA_PROFILE_ID, profileId)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.startService(
            Intent(context, TitanVpnService::class.java).setAction(TitanVpnService.ACTION_STOP)
        )
    }
}
