package com.titan.tunnel.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titan.tunnel.R
import com.titan.tunnel.core.model.TunnelPhase
import com.titan.tunnel.ui.UiState
import com.titan.tunnel.ui.components.ConnectButton
import com.titan.tunnel.ui.components.KeyValue
import com.titan.tunnel.ui.components.SectionTitle
import com.titan.tunnel.ui.components.StatTile
import com.titan.tunnel.ui.components.TitanCard
import com.titan.tunnel.ui.theme.LocalTitanColors
import com.titan.tunnel.util.Format
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(ui: UiState, onToggle: () -> Unit, onOpenProfiles: () -> Unit) {
    val c = LocalTitanColors.current
    val phase = ui.status.phase

    val elapsed by produceState(0L, ui.status.connectedSince, phase) {
        while (true) {
            value = if (phase == TunnelPhase.CONNECTED) (System.currentTimeMillis() - ui.status.connectedSince) / 1000 else 0
            delay(1000)
        }
    }

    val statusRes = when (phase) {
        TunnelPhase.DISCONNECTED -> R.string.state_disconnected
        TunnelPhase.CONNECTING -> R.string.state_connecting
        TunnelPhase.CONNECTED -> R.string.state_connected
        TunnelPhase.RECONNECTING -> R.string.state_reconnecting
        TunnelPhase.DISCONNECTING -> R.string.state_disconnecting
        TunnelPhase.ERROR -> R.string.state_error
    }
    val statusColor = when (phase) {
        TunnelPhase.CONNECTED -> c.accent
        TunnelPhase.ERROR -> c.danger
        TunnelPhase.DISCONNECTED -> c.textMuted
        else -> c.warning
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.app_name), color = c.text, fontSize = 22.sp,
            fontWeight = FontWeight.Black, letterSpacing = 4.sp
        )
        Spacer(Modifier.height(20.dp))

        ConnectButton(phase, onToggle)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(statusRes), color = statusColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            if (phase == TunnelPhase.CONNECTED) Format.duration(elapsed)
            else ui.status.error ?: stringResource(R.string.hint_tap_to_connect),
            color = c.textMuted, fontSize = 14.sp
        )
        Spacer(Modifier.height(20.dp))

        // Profil actif
        TitanCard(Modifier.clickable { onOpenProfiles() }) {
            SectionTitle(stringResource(R.string.active_profile))
            val p = ui.activeProfile
            if (p == null) {
                Text(stringResource(R.string.no_profile), color = c.textMuted)
            } else {
                Text(p.name, color = c.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("${p.protocol.label} · ${p.server}:${p.port}", color = c.textMuted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))

        // Débits
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(stringResource(R.string.download), Format.speed(ui.traffic.downBps), c.accent, Modifier.weight(1f))
            StatTile(stringResource(R.string.upload), Format.speed(ui.traffic.upBps), c.accentAlt, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        TitanCard {
            SectionTitle(stringResource(R.string.session))
            KeyValue(stringResource(R.string.total_down), Format.bytes(ui.traffic.totalDown))
            KeyValue(stringResource(R.string.total_up), Format.bytes(ui.traffic.totalUp))
        }
        Spacer(Modifier.height(12.dp))

        TitanCard {
            SectionTitle(stringResource(R.string.network))
            KeyValue(stringResource(R.string.network_type), ui.net.type)
            KeyValue(stringResource(R.string.local_ip), ui.net.localIp)
            KeyValue(stringResource(R.string.public_ip), ui.net.publicIp)
        }
        Spacer(Modifier.height(24.dp))
    }
}
