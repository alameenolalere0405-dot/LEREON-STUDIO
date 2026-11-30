package com.example.ui.companion

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import kotlinx.coroutines.delay

/**
 * Animated transparent-background futuristic AI creature head companion.
 * Automatically pauses infinite animation loops when backgrounded or paused to conserve mobile battery.
 */
@Composable
fun CompanionAvatarView(
    avatarSize: Dp,
    isResponding: Boolean,
    isExpanded: Boolean,
    reactionPulseId: Long,
    isAnimationPaused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAppForeground by remember {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isAppForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isAppForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animateActive = isAppForeground && !isAnimationPaused

    // Gentle float, subtle tilt, cyan glow & ambient pulse (only looped while active & foregrounded)
    val floatY: Float
    val headTiltDeg: Float
    val glowAlpha: Float
    val ambientPulsePhase: Float
    val spinDeg: Float

    if (animateActive) {
        val infinite = rememberInfiniteTransition(label = "companion_idle_loop")
        val bob by infinite.animateFloat(
            initialValue = -3.5f,
            targetValue = 3.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "companion_bob"
        )
        val tilt by infinite.animateFloat(
            initialValue = -2.0f,
            targetValue = 2.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "companion_tilt"
        )
        val glow by infinite.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.62f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "companion_cyan_glow"
        )
        val pulse by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "companion_ambient_pulse"
        )
        val spin by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "companion_loading_arc"
        )
        floatY = bob
        headTiltDeg = tilt
        glowAlpha = glow
        ambientPulsePhase = pulse
        spinDeg = spin
    } else {
        floatY = 0f
        headTiltDeg = 0f
        glowAlpha = 0.25f
        ambientPulsePhase = 0f
        spinDeg = 0f
    }

    // Natural periodic blink over the obsidian visor eyes
    var isBlinking by remember { mutableStateOf(false) }
    LaunchedEffect(animateActive) {
        if (!animateActive) {
            isBlinking = false
            return@LaunchedEffect
        }
        while (true) {
            delay(4300L)
            isBlinking = true
            delay(130L)
            isBlinking = false
        }
    }
    val blinkClosure by animateFloatAsState(
        targetValue = if (isBlinking) 1f else 0f,
        animationSpec = tween(durationMillis = 90),
        label = "companion_blink_closure"
    )

    // Message send/receive subtle reaction bounce + cyan flash
    var isReacting by remember { mutableStateOf(false) }
    LaunchedEffect(reactionPulseId) {
        if (reactionPulseId > 0L && animateActive) {
            isReacting = true
            delay(360L)
            isReacting = false
        }
    }
    val reactionScale by animateFloatAsState(
        targetValue = when {
            isReacting -> 1.11f
            isExpanded -> 1.03f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "companion_reaction_scale"
    )

    Box(
        modifier = modifier
            .size(avatarSize)
            .graphicsLayer {
                translationY = floatY.dp.toPx()
                rotationZ = headTiltDeg
                scaleX = reactionScale
                scaleY = reactionScale
            },
        contentAlignment = Alignment.Center
    ) {
        // Soft cyan aura & occasional subtle light pulse behind the transparent creature head
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.56f
            val boostAlpha = if (isReacting || isResponding) (glowAlpha + 0.28f).coerceAtMost(0.9f) else glowAlpha

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF00E5FF).copy(alpha = boostAlpha * 0.55f),
                        Color(0xFF0091EA).copy(alpha = boostAlpha * 0.22f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                center = center,
                radius = maxR
            )

            // Occasional soft ambient pulse ring (first 38% of each 4.8s cycle)
            if (animateActive && ambientPulsePhase < 0.38f) {
                val p = ambientPulsePhase / 0.38f
                val pulseRadius = size.minDimension * (0.36f + p * 0.20f)
                val ringAlpha = (1f - p) * 0.35f
                drawCircle(
                    color = Color(0xFF00E5FF).copy(alpha = ringAlpha),
                    radius = pulseRadius,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // Active thinking orbit arc when streaming AI reply
            if (isResponding) {
                val inset = size.minDimension * 0.08f
                drawArc(
                    color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                    startAngle = spinDeg,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2f, size.height - inset * 2f),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Exact transparent futuristic AI creature artwork
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(avatarSize * 0.06f),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_ai_companion_head),
                contentDescription = stringResource(R.string.companion_open_assistant),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            // Natural blink eyelids matched to the obsidian black visor eye region
            if (blinkClosure > 0.03f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val eyeWidth = size.width * 0.165f
                    val eyeMaxHeight = size.height * 0.145f * blinkClosure
                    val eyeY = size.height * 0.61f
                    val leftEyeX = size.width * 0.35f
                    val rightEyeX = size.width * 0.65f

                    listOf(leftEyeX, rightEyeX).forEach { cx ->
                        drawRoundRect(
                            color = Color(0xFF04070D).copy(alpha = 0.94f),
                            topLeft = Offset(cx - eyeWidth / 2f, eyeY - eyeMaxHeight / 2f),
                            size = Size(eyeWidth, eyeMaxHeight),
                            cornerRadius = CornerRadius(eyeWidth * 0.45f, eyeWidth * 0.45f)
                        )
                        if (blinkClosure > 0.6f) {
                            drawLine(
                                color = Color(0xFF00E5FF).copy(alpha = 0.75f),
                                start = Offset(cx - eyeWidth * 0.36f, eyeY),
                                end = Offset(cx + eyeWidth * 0.36f, eyeY),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        }
    }
}
