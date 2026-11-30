package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UserSettings
import kotlinx.coroutines.delay

@Composable
fun FuturisticLoadingScreen(
    settings: UserSettings? = null,
    modifier: Modifier = Modifier
) {
    val accentPrimary = Color(settings?.primaryColor ?: 0xFF00D8FF)
    val accentSecondary = Color(settings?.secondaryColor ?: 0xFF7C4DFF)

    val infiniteTransition = rememberInfiniteTransition(label = "futuristic_boot")
    val outerOrbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_orbit"
    )
    val innerOrbitAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_orbit"
    )
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_glow"
    )
    val sweepProgress by infiniteTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "energy_sweep"
    )
    val scanLineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hud_scanline"
    )
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "boot_cursor"
    )

    val bootPhases = remember {
        listOf(
            "INITIALIZING METALLIC CORE",
            "CALIBRATING AI WORKSPACE",
            "VERIFYING CLOUD SESSION",
            "LOADING LEREON STUDIO"
        )
    }
    var phaseIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1100L)
            phaseIndex = (phaseIndex + 1) % bootPhases.size
        }
    }

    Surface(
        color = LereonMetallicPalette.DeepObsidian,
        modifier = modifier
            .fillMaxSize()
            .testTag("loading_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LereonMetallicPalette.screenBackdropBrush(accentPrimary, accentSecondary))
                .systemBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            // Futuristic holographic grid, brushed metal diagonal sheen, and HUD corner brackets
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Brushed metal diagonal sheen
                val stripeCount = 14
                for (i in 0..stripeCount) {
                    val xStart = (w / stripeCount) * i - w * 0.2f
                    drawLine(
                        color = LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.028f),
                        start = Offset(xStart, 0f),
                        end = Offset(xStart + w * 0.45f, h),
                        strokeWidth = 2f
                    )
                }

                // Subtle blueprint HUD grid
                val gridStep = 64f
                var gx = 0f
                while (gx < w) {
                    drawLine(
                        color = accentPrimary.copy(alpha = 0.035f),
                        start = Offset(gx, 0f),
                        end = Offset(gx, h),
                        strokeWidth = 1f
                    )
                    gx += gridStep
                }
                var gy = 0f
                while (gy < h) {
                    drawLine(
                        color = accentPrimary.copy(alpha = 0.035f),
                        start = Offset(0f, gy),
                        end = Offset(w, gy),
                        strokeWidth = 1f
                    )
                    gy += gridStep
                }

                // Ambient core radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentPrimary.copy(alpha = 0.16f * pulseGlow),
                            accentSecondary.copy(alpha = 0.08f * pulseGlow),
                            Color.Transparent
                        ),
                        center = Offset(w / 2f, h * 0.43f),
                        radius = size.minDimension * 0.45f
                    ),
                    center = Offset(w / 2f, h * 0.43f),
                    radius = size.minDimension * 0.45f
                )

                // Futuristic HUD corner brackets
                val pad = 34f
                val arm = 36f
                val bracketColor = accentPrimary.copy(alpha = 0.45f)
                val bracketWidth = 2.5f
                // Top-left
                drawLine(bracketColor, Offset(pad, pad), Offset(pad + arm, pad), bracketWidth)
                drawLine(bracketColor, Offset(pad, pad), Offset(pad, pad + arm), bracketWidth)
                // Top-right
                drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad - arm, pad), bracketWidth)
                drawLine(bracketColor, Offset(w - pad, pad), Offset(w - pad, pad + arm), bracketWidth)
                // Bottom-left
                drawLine(bracketColor, Offset(pad, h - pad), Offset(pad + arm, h - pad), bracketWidth)
                drawLine(bracketColor, Offset(pad, h - pad), Offset(pad, h - pad - arm), bracketWidth)
                // Bottom-right
                drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad - arm, h - pad), bracketWidth)
                drawLine(bracketColor, Offset(w - pad, h - pad), Offset(w - pad, h - pad - arm), bracketWidth)
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Orbital HUD Emblem around the Lereon Metallic Logo
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(164.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerR = size.minDimension * 0.47f
                        val innerR = size.minDimension * 0.37f

                        // Outer dashed metallic ring
                        rotate(degrees = outerOrbitAngle, pivot = center) {
                            drawCircle(
                                color = LereonMetallicPalette.ChromeMid.copy(alpha = 0.30f),
                                radius = outerR,
                                style = Stroke(
                                    width = 2.5f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                                )
                            )
                            drawArc(
                                color = accentPrimary.copy(alpha = 0.92f),
                                startAngle = 0f,
                                sweepAngle = 72f,
                                useCenter = false,
                                topLeft = Offset(center.x - outerR, center.y - outerR),
                                size = Size(outerR * 2, outerR * 2),
                                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = accentSecondary.copy(alpha = 0.85f),
                                startAngle = 180f,
                                sweepAngle = 62f,
                                useCenter = false,
                                topLeft = Offset(center.x - outerR, center.y - outerR),
                                size = Size(outerR * 2, outerR * 2),
                                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                            )
                        }

                        // Counter-rotating inner chrome-cyan telemetry ring
                        rotate(degrees = innerOrbitAngle, pivot = center) {
                            drawCircle(
                                color = accentPrimary.copy(alpha = 0.18f),
                                radius = innerR,
                                style = Stroke(width = 2f)
                            )
                            drawArc(
                                color = LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.85f),
                                startAngle = 45f,
                                sweepAngle = 48f,
                                useCenter = false,
                                topLeft = Offset(center.x - innerR, center.y - innerR),
                                size = Size(innerR * 2, innerR * 2),
                                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = accentPrimary.copy(alpha = 0.80f),
                                startAngle = 225f,
                                sweepAngle = 52f,
                                useCenter = false,
                                topLeft = Offset(center.x - innerR, center.y - innerR),
                                size = Size(innerR * 2, innerR * 2),
                                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                            )
                        }
                    }

                    // Metallic Core Plate + App Logo + Sweeping Scanner Beam
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(22.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_lereon_app_logo),
                            contentDescription = "Lereon Studio Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("loading_app_logo")
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val y = size.height * scanLineY
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        accentPrimary.copy(alpha = 0.65f),
                                        Color.White.copy(alpha = 0.85f),
                                        accentPrimary.copy(alpha = 0.65f),
                                        Color.Transparent
                                    )
                                ),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 3f
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "LEREON STUDIO",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp,
                    color = Color(0xFFF4F8FF),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "LEREON TECHNOLOGIES • NEURAL IDE",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.6.sp,
                    color = accentPrimary.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                // Brushed Metallic Telemetry Console & Energy Sweep Progress Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(LereonMetallicPalette.metallicCardBrush(isHighlighted = true))
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            LereonMetallicPalette.metallicBorderBrush(accentPrimary, accentSecondary)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(
                                                accentPrimary.copy(alpha = pulseGlow),
                                                CircleShape
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = bootPhases[phaseIndex],
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFE6EEFF),
                                        modifier = Modifier.testTag("loading_status_text")
                                    )
                                    Text(
                                        text = " ▌",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = accentPrimary.copy(alpha = cursorAlpha)
                                    )
                                }
                                Text(
                                    text = "SYS.OK",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LereonMetallicPalette.ChromeMid
                                )
                            }

                            // Futuristic Metallic Energy Sweep Progress Track
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                            ) {
                                val trackCorner = CornerRadius(size.height / 2f, size.height / 2f)
                                drawRoundRect(
                                    color = Color(0xFF070D1D),
                                    cornerRadius = trackCorner
                                )
                                drawRoundRect(
                                    color = LereonMetallicPalette.ChromeMid.copy(alpha = 0.25f),
                                    cornerRadius = trackCorner,
                                    style = Stroke(width = 1.5f)
                                )

                                val beamWidth = size.width * 0.42f
                                val beamStart = (size.width + beamWidth) * sweepProgress - beamWidth
                                val clampedStart = beamStart.coerceIn(0f, size.width)
                                val clampedEnd = (beamStart + beamWidth).coerceIn(0f, size.width)
                                if (clampedEnd > clampedStart) {
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                accentSecondary.copy(alpha = 0.2f),
                                                accentPrimary,
                                                LereonMetallicPalette.ChromeHighlight,
                                                accentPrimary
                                            ),
                                            startX = clampedStart,
                                            endX = clampedEnd
                                        ),
                                        topLeft = Offset(clampedStart, 0f),
                                        size = Size(clampedEnd - clampedStart, size.height),
                                        cornerRadius = trackCorner
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
