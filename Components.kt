package com.titan.tunnel.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titan.tunnel.core.model.TunnelPhase
import com.titan.tunnel.ui.theme.LocalTitanColors

@Composable
fun TitanCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalTitanColors.current
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.outline, shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val c = LocalTitanColors.current
    Text(
        text.uppercase(), modifier = modifier.padding(bottom = 8.dp),
        color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp
    )
}

@Composable
fun StatTile(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    val c = LocalTitanColors.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.18f), c.surface)))
            .border(1.dp, tint.copy(alpha = 0.35f), shape)
            .padding(14.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 12.sp)
        Text(value, color = tint, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun KeyValue(label: String, value: String) {
    val c = LocalTitanColors.current
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
    ) {
        Text(label, color = c.textMuted, fontSize = 14.sp)
        Text(value, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Bouton de connexion central : anneau animé, couleur selon l'état. */
@Composable
fun ConnectButton(phase: TunnelPhase, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalTitanColors.current
    val color by animateColorAsState(
        when (phase) {
            TunnelPhase.CONNECTED -> c.accent
            TunnelPhase.CONNECTING, TunnelPhase.RECONNECTING, TunnelPhase.DISCONNECTING -> c.warning
            TunnelPhase.ERROR -> c.danger
            TunnelPhase.DISCONNECTED -> c.textMuted
        },
        label = "connectColor"
    )
    val busy = phase == TunnelPhase.CONNECTING || phase == TunnelPhase.RECONNECTING ||
        phase == TunnelPhase.DISCONNECTING
    val connected = phase == TunnelPhase.CONNECTED

    val transition = rememberInfiniteTransition(label = "ring")
    val angle by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "angle"
    )
    val pulse by transition.animateFloat(
        0.94f, 1.0f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "pulse"
    )

    Box(
        modifier
            .size(220.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val stroke = 8.dp.toPx()
            drawCircle(color.copy(alpha = 0.10f), radius = if (connected) r * pulse else r)
            drawCircle(color.copy(alpha = 0.18f), radius = r - 22.dp.toPx())
            val inset = 14.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            if (busy) {
                rotateArc(angle, color, Offset(inset, inset), arcSize, stroke)
            } else {
                drawCircle(color, radius = r - inset, style = Stroke(stroke))
            }
        }
        Icon(Icons.Rounded.PowerSettingsNew, null, tint = color, modifier = Modifier.size(84.dp))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.rotateArc(
    angle: Float, color: Color, topLeft: Offset, arcSize: Size, stroke: Float
) {
    androidx.compose.ui.graphics.drawscope.rotate(angle, center) {
        drawArc(
            brush = Brush.sweepGradient(listOf(Color.Transparent, color), center),
            startAngle = 0f, sweepAngle = 270f, useCenter = false,
            topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
}
