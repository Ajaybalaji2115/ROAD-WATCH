package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.voice.VoiceEngineStatus
import com.roadwatch.cockpit.voice.VoiceUiState

/**
 * Compact automotive speaker toggle for muting/unmuting road hazard voice alerts.
 */
@Composable
fun VoiceControlButton(
    voiceUiState: VoiceUiState,
    onToggleMuteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEnabled = voiceUiState.isVoiceEnabled
    val isUnavailable = voiceUiState.engineStatus == VoiceEngineStatus.UNAVAILABLE ||
        voiceUiState.engineStatus == VoiceEngineStatus.LANGUAGE_MISSING

    val tintColor = when {
        !isEnabled -> CockpitTextMuted
        isUnavailable -> CockpitAmber
        else -> CockpitCyan
    }
    val borderColor = when {
        !isEnabled -> CockpitBorder
        isUnavailable -> CockpitAmber.copy(alpha = 0.6f)
        else -> CockpitCyan.copy(alpha = 0.65f)
    }
    val labelText = when {
        !isEnabled -> "Muted"
        isUnavailable -> "No TTS"
        else -> "Voice"
    }
    val cdText = if (isEnabled) "Mute hazard voice alerts" else "Unmute hazard voice alerts"

    Surface(
        color = tintColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .semantics { contentDescription = cdText }
            .clickable(onClick = onToggleMuteClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            SpeakerIcon(
                isMuted = !isEnabled || isUnavailable,
                tint = tintColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = labelText,
                color = tintColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun SpeakerIcon(
    isMuted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Speaker cone body
        val speakerPath = Path().apply {
            moveTo(w * 0.12f, h * 0.36f)
            lineTo(w * 0.30f, h * 0.36f)
            lineTo(w * 0.54f, h * 0.16f)
            lineTo(w * 0.54f, h * 0.84f)
            lineTo(w * 0.30f, h * 0.64f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(path = speakerPath, color = tint)

        val strokeWidth = w * 0.10f
        if (isMuted) {
            // Diagonal mute slash across sound area
            drawLine(
                color = tint,
                start = Offset(w * 0.64f, h * 0.28f),
                end = Offset(w * 0.92f, h * 0.72f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.92f, h * 0.28f),
                end = Offset(w * 0.64f, h * 0.72f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        } else {
            // Inner & outer acoustic arcs
            val innerArc = Path().apply {
                moveTo(w * 0.65f, h * 0.34f)
                quadraticTo(w * 0.78f, h * 0.50f, w * 0.65f, h * 0.66f)
            }
            val outerArc = Path().apply {
                moveTo(w * 0.77f, h * 0.20f)
                quadraticTo(w * 0.96f, h * 0.50f, w * 0.77f, h * 0.80f)
            }
            drawPath(
                path = innerArc,
                color = tint,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = outerArc,
                color = tint,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
