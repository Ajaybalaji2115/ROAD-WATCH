package com.roadwatch.cockpit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SplashScreen(
    onInitializationComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnComplete by rememberUpdatedState(onInitializationComplete)
    val fadeAlpha = remember { Animatable(0f) }
    val initProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // Run smooth fade-in concurrently with the ~3 second initialization progress
        launch {
            fadeAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 750,
                    easing = FastOutSlowInEasing
                )
            )
        }
        initProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 2850,
                easing = LinearEasing
            )
        )
        delay(150.milliseconds)
        latestOnComplete()
    }

    SplashScreenContent(
        fadeAlpha = fadeAlpha.value,
        progress = initProgress.value,
        modifier = modifier
    )
}

@Composable
private fun SplashScreenContent(
    fadeAlpha: Float,
    progress: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy)
    ) {
        // Subtle ambient automotive radial glow behind the center logo
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CockpitCyan.copy(alpha = 0.08f * fadeAlpha),
                            Color.Transparent
                        )
                    )
                )
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .alpha(fadeAlpha)
        ) {
            val isCompactHeight = maxHeight < 560.dp
            val logoSize: Dp = min(maxWidth * 0.48f, if (isCompactHeight) 140.dp else 196.dp)
                .coerceAtLeast(116.dp)
            val titleSize = if (maxWidth < 360.dp) 26.sp else 32.sp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top spacer to keep center group visually balanced
                Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 32.dp))

                // Center brand, logo, and initialization indicator
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutomotiveCockpitLogo(
                        modifier = Modifier.size(logoSize)
                    )

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 18.dp else 28.dp))

                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = CockpitTextPrimary)) {
                                append("ROADWATCH ")
                            }
                            withStyle(SpanStyle(color = CockpitCyan)) {
                                append("2.0")
                            }
                        },
                        fontSize = titleSize,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.5.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Intelligent Automotive Cockpit",
                        color = CockpitTextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 24.dp else 40.dp))

                    InitializationProgressSection(
                        progress = progress,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .fillMaxWidth(0.84f)
                    )
                }

                // Bottom project attribution and version footer
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = "VISTEON SCHOLAR PROJECT",
                        color = CockpitCyan.copy(alpha = 0.85f),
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
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun InitializationProgressSection(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val percent = (clampedProgress * 100).toInt()
    val statusText = when {
        clampedProgress < 0.35f -> "Initializing Cockpit Interface..."
        clampedProgress < 0.75f -> "Preparing Navigation & UI Modules..."
        clampedProgress < 1f -> "Finalizing Startup..."
        else -> "Cockpit Ready"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(CockpitNavySurface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clampedProgress)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                CockpitCyan.copy(alpha = 0.75f),
                                CockpitCyan
                            )
                        )
                    )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "$statusText ($percent%)",
            color = CockpitTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun AutomotiveCockpitLogo(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)
        val strokeThin = w * 0.018f
        val strokeMedium = w * 0.028f
        val strokeBold = w * 0.036f

        // 1. Outer cockpit dial ring and HUD arc accents
        drawCircle(
            color = CockpitCyan.copy(alpha = 0.22f),
            radius = w * 0.46f,
            center = center,
            style = Stroke(width = strokeThin)
        )

        drawArc(
            color = CockpitCyan,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = Stroke(width = strokeMedium, cap = StrokeCap.Round)
        )

        drawArc(
            color = CockpitCyan.copy(alpha = 0.55f),
            startAngle = 25f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = Stroke(width = strokeThin, cap = StrokeCap.Round)
        )

        // 2. Perspective road leading toward the horizon
        val roadLeftTop = Offset(w * 0.42f, h * 0.50f)
        val roadLeftBottom = Offset(w * 0.20f, h * 0.85f)
        val roadRightTop = Offset(w * 0.58f, h * 0.50f)
        val roadRightBottom = Offset(w * 0.80f, h * 0.85f)

        val roadFillPath = Path().apply {
            moveTo(roadLeftTop.x, roadLeftTop.y)
            lineTo(roadRightTop.x, roadRightTop.y)
            lineTo(roadRightBottom.x, roadRightBottom.y)
            lineTo(roadLeftBottom.x, roadLeftBottom.y)
            close()
        }
        drawPath(
            path = roadFillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    CockpitCyan.copy(alpha = 0.04f),
                    CockpitCyan.copy(alpha = 0.16f)
                ),
                startY = h * 0.50f,
                endY = h * 0.85f
            )
        )

        // Road side lines
        drawLine(
            color = CockpitCyan,
            start = roadLeftTop,
            end = roadLeftBottom,
            strokeWidth = strokeMedium,
            cap = StrokeCap.Round
        )
        drawLine(
            color = CockpitCyan,
            start = roadRightTop,
            end = roadRightBottom,
            strokeWidth = strokeMedium,
            cap = StrokeCap.Round
        )

        // Center dashed road markings
        drawLine(
            color = CockpitCyan.copy(alpha = 0.85f),
            start = Offset(w * 0.50f, h * 0.66f),
            end = Offset(w * 0.50f, h * 0.72f),
            strokeWidth = strokeThin,
            cap = StrokeCap.Round
        )
        drawLine(
            color = CockpitCyan,
            start = Offset(w * 0.50f, h * 0.77f),
            end = Offset(w * 0.50f, h * 0.85f),
            strokeWidth = strokeMedium,
            cap = StrokeCap.Round
        )

        // 3. Stylized front-profile automotive car silhouette
        val carBodyPath = Path().apply {
            // Start at bottom-left bumper
            moveTo(w * 0.27f, h * 0.56f)
            // Left fender curve up to hood
            lineTo(w * 0.28f, h * 0.45f)
            lineTo(w * 0.34f, h * 0.42f)
            // Left windshield pillar up to roof
            lineTo(w * 0.40f, h * 0.31f)
            // Roof line
            lineTo(w * 0.60f, h * 0.31f)
            // Right windshield pillar down to hood
            lineTo(w * 0.66f, h * 0.42f)
            lineTo(w * 0.72f, h * 0.45f)
            // Right fender down to bumper
            lineTo(w * 0.73f, h * 0.56f)
            close()
        }

        // Fill car silhouette with dark navy so it sits cleanly over the road
        drawPath(
            path = carBodyPath,
            color = CockpitNavy
        )
        drawPath(
            path = carBodyPath,
            color = CockpitCyan,
            style = Stroke(
                width = strokeBold,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Windshield cutout
        val windshieldPath = Path().apply {
            moveTo(w * 0.37f, h * 0.415f)
            lineTo(w * 0.415f, h * 0.335f)
            lineTo(w * 0.585f, h * 0.335f)
            lineTo(w * 0.63f, h * 0.415f)
            close()
        }
        drawPath(
            path = windshieldPath,
            color = CockpitCyan.copy(alpha = 0.20f)
        )
        drawPath(
            path = windshieldPath,
            color = CockpitCyan.copy(alpha = 0.75f),
            style = Stroke(width = strokeThin, join = StrokeJoin.Round)
        )

        // Left & right tires beneath fenders
        val wheelWidth = w * 0.085f
        val wheelHeight = h * 0.065f
        drawRoundRect(
            color = CockpitCyan,
            topLeft = Offset(w * 0.285f, h * 0.56f),
            size = Size(wheelWidth, wheelHeight),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )
        drawRoundRect(
            color = CockpitCyan,
            topLeft = Offset(w * 0.63f, h * 0.56f),
            size = Size(wheelWidth, wheelHeight),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )

        // Left & right glowing headlights
        drawRoundRect(
            color = CockpitCyan,
            topLeft = Offset(w * 0.31f, h * 0.475f),
            size = Size(w * 0.09f, h * 0.036f),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )
        drawRoundRect(
            color = CockpitCyan,
            topLeft = Offset(w * 0.60f, h * 0.475f),
            size = Size(w * 0.09f, h * 0.036f),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )

        // Front grille accent
        drawLine(
            color = CockpitBorder,
            start = Offset(w * 0.43f, h * 0.50f),
            end = Offset(w * 0.57f, h * 0.50f),
            strokeWidth = strokeMedium,
            cap = StrokeCap.Round
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun SplashScreenPreview() {
    ROADWATCH20Theme {
        SplashScreenContent(
            fadeAlpha = 1f,
            progress = 0.68f
        )
    }
}
