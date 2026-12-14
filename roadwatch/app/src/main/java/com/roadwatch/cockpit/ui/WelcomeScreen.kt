package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme

@Composable
fun WelcomeScreen(
    onConnectVehicleClick: () -> Unit,
    onDemoModeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
            ) {
                AutomotiveCockpitLogo(
                    modifier = Modifier.size(120.dp)
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = CockpitTextPrimary)) {
                            append("ROADWATCH ")
                        }
                        withStyle(SpanStyle(color = CockpitCyan)) {
                            append("2.0")
                        }
                    },
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Intelligent Automotive Cockpit",
                    color = CockpitTextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Surface(
                    color = CockpitNavySurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CockpitBorder)
                ) {
                    Text(
                        text = "Hardware Status: Not Connected",
                        color = CockpitTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = onConnectVehicleClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCyan,
                        contentColor = CockpitNavy
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Text(
                        text = "Connect Vehicle",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    onClick = onDemoModeClick,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, CockpitCyan),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CockpitNavySurface,
                        contentColor = CockpitCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                ) {
                    Text(
                        text = "Continue in Demo Mode",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
            ) {
                Text(
                    text = "VISTEON SCHOLAR PROJECT",
                    color = CockpitCyan.copy(alpha = 0.75f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Version 1.0",
                    color = CockpitTextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun PlaceholderDestinationScreen(
    title: String,
    badgeText: String,
    description: String,
    hardwareStatusText: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .background(CockpitNavySurface, RoundedCornerShape(18.dp))
                    .border(1.dp, CockpitBorder, RoundedCornerShape(18.dp))
                    .padding(24.dp)
            ) {
                Surface(
                    color = CockpitCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = badgeText,
                        color = CockpitCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = title,
                    color = CockpitTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = description,
                    color = CockpitTextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = hardwareStatusText,
                    color = CockpitTextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                OutlinedButton(
                    onClick = onBackClick,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, CockpitCyan),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = CockpitCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Text(
                        text = "Back to Welcome",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun WelcomeScreenPreview() {
    ROADWATCH20Theme {
        WelcomeScreen(
            onConnectVehicleClick = {},
            onDemoModeClick = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun PlaceholderPreview() {
    ROADWATCH20Theme {
        PlaceholderDestinationScreen(
            title = "Connect Vehicle",
            badgeText = "PLACEHOLDER SCREEN",
            description = "ESP32-S3 BLE GATT connection will be implemented in a later phase.",
            hardwareStatusText = "Hardware Status: Unavailable / Not Connected",
            onBackClick = {}
        )
    }
}
