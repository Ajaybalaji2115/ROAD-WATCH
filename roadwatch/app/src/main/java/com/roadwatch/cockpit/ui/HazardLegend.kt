package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary

val HazardMinorYellow = Color(0xFFFFD600)
val HazardModerateOrange = Color(0xFFFF8C00)
val HazardSevereRed = Color(0xFFFF3B30)
val HazardUnknownGrey = Color(0xFF90A4AE)

fun hazardSeverityColor(severity: HazardSeverity): Color = when (severity) {
    HazardSeverity.MINOR -> HazardMinorYellow
    HazardSeverity.MODERATE -> HazardModerateOrange
    HazardSeverity.SEVERE -> HazardSevereRed
    HazardSeverity.UNKNOWN -> HazardUnknownGrey
}

@Composable
fun PotholeSymbolBadge(
    severity: HazardSeverity,
    modifier: Modifier = Modifier,
) {
    val accent = hazardSeverityColor(severity)
    Canvas(modifier = modifier) {
        val w = size.width
        val cx = w * 0.5f
        val cy = w * 0.5f

        drawCircle(
            color = accent.copy(alpha = 0.28f),
            radius = w * 0.48f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = accent,
            radius = w * 0.40f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.40f,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.08f),
        )
        drawCircle(
            color = CockpitNavy,
            radius = w * 0.16f,
            center = Offset(cx, cy),
        )
    }
}

@Composable
fun HazardLegend(
    modifier: Modifier = Modifier,
) {
    Surface(
        color = CockpitNavyElevated,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, CockpitBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CockpitNavyElevated)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendEntry(severity = HazardSeverity.MINOR, label = "Minor")
            LegendEntry(severity = HazardSeverity.MODERATE, label = "Moderate")
            LegendEntry(severity = HazardSeverity.SEVERE, label = "Severe")
            LegendEntry(severity = HazardSeverity.UNKNOWN, label = "Unknown")
        }
    }
}

@Composable
private fun LegendEntry(
    severity: HazardSeverity,
    label: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PotholeSymbolBadge(
            severity = severity,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = CockpitTextSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
