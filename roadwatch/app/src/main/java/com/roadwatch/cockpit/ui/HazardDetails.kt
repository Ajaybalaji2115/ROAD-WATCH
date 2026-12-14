package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HazardDetailsPanel(
    hazard: RoadHazard,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val severityColor = hazardSeverityColor(hazard.severity)
    val timestampText = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
        .format(Date(hazard.detectedAtMillis))
    val coordsText = String.format(Locale.US, "%.5f°, %.5f°", hazard.latitude, hazard.longitude)
    val reportsLabel = if (hazard.reportCount == 1) "1 report" else "${hazard.reportCount} reports"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CockpitNavySurface.copy(alpha = 0.96f), RoundedCornerShape(12.dp))
            .border(1.5.dp, severityColor.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                PotholeSymbolBadge(
                    severity = hazard.severity,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = hazard.type.displayLabel,
                    color = CockpitTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = severityColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, severityColor.copy(alpha = 0.6f)),
                ) {
                    Text(
                        text = hazard.severity.displayLabel.uppercase(Locale.US),
                        color = severityColor,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (hazard.source == HazardSource.DEMO) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Surface(
                        color = CockpitAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = "DEMO DATA",
                            color = CockpitAmber,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Surface(
                color = CockpitNavyElevated,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, CockpitBorder),
                modifier = Modifier.clickable(onClick = onDismiss),
            ) {
                Text(
                    text = "Close",
                    color = CockpitCyan,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CockpitNavy, RoundedCornerShape(8.dp))
                .border(1.dp, CockpitBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                HazardDetailLine(label = "Status", value = hazard.status.displayLabel)
                Spacer(modifier = Modifier.height(2.dp))
                HazardDetailLine(label = "Detected", value = timestampText)
                Spacer(modifier = Modifier.height(2.dp))
                HazardDetailLine(label = "Coords", value = coordsText)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                HazardDetailLine(label = "Source", value = hazard.source.displayLabel)
                Spacer(modifier = Modifier.height(2.dp))
                HazardDetailLine(label = "Reports", value = reportsLabel)
            }
        }
    }
}

@Composable
private fun HazardDetailLine(
    label: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label: ",
            color = CockpitTextMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = value,
            color = CockpitTextSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
