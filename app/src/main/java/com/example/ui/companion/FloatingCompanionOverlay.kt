package com.example.ui.companion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserSettings
import kotlin.math.roundToInt

/**
 * Non-blocking overlay rendering the draggable animated AI companion, its compact glassmorphic chat panel,
 * and the subtle right-edge restore tab when hidden.
 */
@Composable
fun FloatingCompanionOverlay(
    state: FloatingCompanionState,
    settings: UserSettings,
    isOnline: Boolean,
    is3DDetected: Boolean,
    onToggleExpanded: () -> Unit,
    onMinimize: () -> Unit,
    onHide: () -> Unit,
    onRestore: () -> Unit,
    onPositionChanged: (Float, Float) -> Unit,
    onSendMessage: (String) -> Unit,
    onToggleContextAccess: (Boolean) -> Unit,
    onSelectContextMode: (CompanionContextMode) -> Unit,
    onClearHistory: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onApplyAction: (messageId: String, actionId: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    // Respect top bar (~64dp), bottom nav bar (~80dp), system bars, and keyboard IME safely
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(top = 62.dp, bottom = 84.dp, start = 10.dp, end = 10.dp)
    ) {
        val density = LocalDensity.current
        val isTablet = maxWidth >= 600.dp
        val avatarSize = if (isTablet) 82.dp else 68.dp
        val panelWidth = if (isTablet) 370.dp else (maxWidth - 16.dp).coerceIn(240.dp, 320.dp)
        val panelHeight = if (isTablet) {
            (maxHeight * 0.56f).coerceIn(280.dp, 430.dp)
        } else {
            (maxHeight * 0.50f).coerceIn(240.dp, 360.dp)
        }

        val safeWidthPx = with(density) { maxWidth.toPx() }
        val safeHeightPx = with(density) { maxHeight.toPx() }
        val avatarPx = with(density) { avatarSize.toPx() }
        val panelWidthPx = with(density) { panelWidth.toPx() }
        val panelHeightPx = with(density) { panelHeight.toPx() }
        val gapPx = with(density) { 8.dp.toPx() }

        val maxDragX = (safeWidthPx - avatarPx).coerceAtLeast(1f)
        val maxDragY = (safeHeightPx - avatarPx).coerceAtLeast(1f)

        var dragFracX by remember(state.offsetXFraction) { mutableFloatStateOf(state.offsetXFraction) }
        var dragFracY by remember(state.offsetYFraction) { mutableFloatStateOf(state.offsetYFraction) }
        val latestOnPosChange by rememberUpdatedState(onPositionChanged)

        val headXPx = (dragFracX * maxDragX).coerceIn(0f, maxDragX)
        val headYPx = (dragFracY * maxDragY).coerceIn(0f, maxDragY)

        // Draggable Animated Companion Head (visible unless hidden)
        AnimatedVisibility(
            visible = !state.isHidden,
            enter = fadeIn() + scaleIn(
                initialScale = 0.72f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ),
            exit = fadeOut() + scaleOut(targetScale = 0.72f),
            modifier = Modifier.offset { IntOffset(headXPx.roundToInt(), headYPx.roundToInt()) }
        ) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .pointerInput(maxDragX, maxDragY) {
                        detectDragGestures(
                            onDragEnd = {
                                val (clampedX, clampedY) = CompanionContextBuilder.clampFractionPosition(dragFracX, dragFracY)
                                dragFracX = clampedX
                                dragFracY = clampedY
                                latestOnPosChange(clampedX, clampedY)
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            val nextX = ((dragFracX * maxDragX) + dragAmount.x).coerceIn(0f, maxDragX)
                            val nextY = ((dragFracY * maxDragY) + dragAmount.y).coerceIn(0f, maxDragY)
                            dragFracX = nextX / maxDragX
                            dragFracY = nextY / maxDragY
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleExpanded
                    )
                    .testTag("floating_companion_avatar")
            ) {
                CompanionAvatarView(
                    avatarSize = avatarSize,
                    isResponding = state.isResponding,
                    isExpanded = state.isExpanded,
                    reactionPulseId = state.reactionPulseId,
                    isAnimationPaused = state.isHidden
                )
            }
        }

        // Compact Translucent Chat Panel positioned cleanly beside (tablet/wide) or above/below (phone) keeping head visible
        AnimatedVisibility(
            visible = !state.isHidden && state.isExpanded,
            enter = fadeIn() + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
            ),
            exit = fadeOut() + scaleOut(targetScale = 0.90f),
            modifier = Modifier.offset {
                val canPlaceSideBySide = (panelWidthPx + avatarPx + gapPx) <= safeWidthPx
                val panelX: Float
                val panelY: Float

                if (canPlaceSideBySide) {
                    val spaceLeft = headXPx - gapPx
                    val spaceRight = safeWidthPx - (headXPx + avatarPx + gapPx)
                    panelX = if (spaceLeft >= panelWidthPx || spaceLeft >= spaceRight) {
                        (headXPx - gapPx - panelWidthPx).coerceIn(0f, (safeWidthPx - panelWidthPx).coerceAtLeast(0f))
                    } else {
                        (headXPx + avatarPx + gapPx).coerceIn(0f, (safeWidthPx - panelWidthPx).coerceAtLeast(0f))
                    }
                    panelY = (headYPx + avatarPx - panelHeightPx)
                        .coerceIn(0f, (safeHeightPx - panelHeightPx).coerceAtLeast(0f))
                } else {
                    panelX = ((headXPx + avatarPx / 2f) - panelWidthPx / 2f)
                        .coerceIn(0f, (safeWidthPx - panelWidthPx).coerceAtLeast(0f))
                    val spaceAbove = headYPx - gapPx
                    val spaceBelow = safeHeightPx - (headYPx + avatarPx + gapPx)
                    panelY = if (spaceAbove >= panelHeightPx || spaceAbove >= spaceBelow) {
                        (headYPx - gapPx - panelHeightPx).coerceIn(0f, (safeHeightPx - panelHeightPx).coerceAtLeast(0f))
                    } else {
                        (headYPx + avatarPx + gapPx).coerceIn(0f, (safeHeightPx - panelHeightPx).coerceAtLeast(0f))
                    }
                }
                IntOffset(panelX.roundToInt(), panelY.roundToInt())
            }
        ) {
            FloatingCompanionChatPanel(
                state = state,
                settings = settings,
                isOnline = isOnline,
                is3DDetected = is3DDetected,
                onSendMessage = onSendMessage,
                onToggleContextAccess = onToggleContextAccess,
                onSelectContextMode = onSelectContextMode,
                onMinimize = onMinimize,
                onHide = onHide,
                onClearHistory = onClearHistory,
                onOpenAiSettings = onOpenAiSettings,
                onApplyAction = onApplyAction,
                modifier = Modifier
                    .width(panelWidth)
                    .height(panelHeight)
            )
        }

        // Subtle Right-Edge Restore Tab when hidden (paired with TopBar icon button)
        AnimatedVisibility(
            visible = state.isHidden,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { it }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 10.dp)
        ) {
            Surface(
                color = Color(0xDE131726),
                shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp),
                border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.55f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .clickable(onClick = onRestore)
                    .padding(vertical = 2.dp)
                    .testTag("companion_edge_restore_tab")
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ai_companion_head),
                        contentDescription = stringResource(R.string.companion_restore_assistant),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}
