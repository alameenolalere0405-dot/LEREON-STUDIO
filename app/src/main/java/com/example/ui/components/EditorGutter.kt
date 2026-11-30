package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.CopilotSuggestionSeverity
import com.example.ui.theme.LereonIcons
import com.example.util.FoldRegion
import kotlin.math.roundToInt

data class VisibleGutterLine(
    val lineNumber: Int,
    val topPx: Float,
    val bottomPx: Float,
    val blockBottomPx: Float,
    val baselinePx: Float,
    val isFoldable: Boolean,
    val isCollapsed: Boolean,
    val isActiveCursorLine: Boolean,
    val isTargetLine: Boolean,
    val diagnosticSeverity: CopilotSuggestionSeverity?
)

object EditorGutterCalculator {

    fun computeLineStartOffsets(text: String): IntArray {
        var newlineCount = 0
        for (i in 0 until text.length) {
            if (text[i] == '\n') newlineCount++
        }
        val starts = IntArray(newlineCount + 1)
        starts[0] = 0
        var lineIndex = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                starts[lineIndex++] = i + 1
            }
        }
        return starts
    }

    fun lineNumberForOffset(lineStarts: IntArray, offset: Int): Int {
        if (lineStarts.isEmpty() || offset <= 0) return 1
        val found = lineStarts.binarySearch(offset)
        return if (found >= 0) {
            found + 1
        } else {
            (-found - 1).coerceIn(1, lineStarts.size)
        }
    }

    fun columnNumberForOffset(lineStarts: IntArray, offset: Int): Int {
        if (lineStarts.isEmpty()) return 1
        val lineIdx = (lineNumberForOffset(lineStarts, offset) - 1).coerceIn(0, lineStarts.size - 1)
        return (offset - lineStarts[lineIdx]).coerceAtLeast(0) + 1
    }

    fun computeVisibleGutterLines(
        lineCount: Int,
        lineStarts: IntArray,
        textLength: Int,
        transformedLength: Int,
        textLayoutResult: TextLayoutResult?,
        offsetMapping: OffsetMapping,
        hiddenLineSet: Set<Int>,
        foldableLines: Set<Int>,
        collapsedLines: Set<Int>,
        activeCursorLine: Int,
        targetLine: Int?,
        diagnosticsByLine: Map<Int, CopilotSuggestionSeverity>,
        scrollYPx: Float,
        viewportHeightPx: Float,
        topPaddingPx: Float,
        fallbackLineHeightPx: Float,
        fallbackBaselineOffsetPx: Float
    ): List<VisibleGutterLine> {
        if (lineCount <= 0 || lineStarts.isEmpty()) return emptyList()

        val safeViewport = if (viewportHeightPx > 0f) viewportHeightPx else 2400f
        val safeLineHeight = fallbackLineHeightPx.coerceAtLeast(1f)
        val bufferPx = safeLineHeight * 3f
        val visTop = (scrollYPx - topPaddingPx - bufferPx).coerceAtLeast(0f)
        val visBottom = (scrollYPx - topPaddingPx + safeViewport + bufferPx).coerceAtLeast(visTop)

        if (textLayoutResult != null && textLayoutResult.lineCount > 0) {
            val layoutTextLen = textLayoutResult.layoutInput.text.length
            val maxVisual = textLayoutResult.lineCount - 1

            val firstVis = textLayoutResult.getLineForVerticalPosition(visTop).coerceIn(0, maxVisual)
            val lastVis = textLayoutResult.getLineForVerticalPosition(visBottom).coerceIn(firstVis, maxVisual)

            val firstTransOff = textLayoutResult.getLineStart(firstVis).coerceIn(0, transformedLength.coerceAtLeast(0))
            val lastTransOff = textLayoutResult.getLineEnd(lastVis).coerceIn(firstTransOff, transformedLength.coerceAtLeast(0))

            val firstOrigOff = offsetMapping.transformedToOriginal(firstTransOff).coerceIn(0, textLength)
            val lastOrigOff = offsetMapping.transformedToOriginal(lastTransOff).coerceIn(firstOrigOff, textLength)

            val startLine = (lineNumberForOffset(lineStarts, firstOrigOff) - 1).coerceIn(1, lineCount)
            val endLine = (lineNumberForOffset(lineStarts, lastOrigOff) + 1).coerceIn(startLine, lineCount)

            val visibleEntries = ArrayList<VisibleGutterLine>((endLine - startLine + 1).coerceAtLeast(1))
            for (lineNum in startLine..endLine) {
                if (lineNum in hiddenLineSet) continue

                val origStart = lineStarts[(lineNum - 1).coerceIn(0, lineStarts.size - 1)].coerceIn(0, textLength)
                val transStart = offsetMapping.originalToTransformed(origStart).coerceIn(0, layoutTextLen)
                val visualLine = textLayoutResult.getLineForOffset(transStart).coerceIn(0, maxVisual)

                val topPx = textLayoutResult.getLineTop(visualLine)
                val bottomPx = textLayoutResult.getLineBottom(visualLine)
                val baselinePx = textLayoutResult.getLineBaseline(visualLine)

                // Compute end of wrapped visual block for active/target line highlighting
                val origEnd = if (lineNum < lineCount) {
                    (lineStarts[lineNum] - 1).coerceIn(origStart, textLength)
                } else {
                    textLength
                }
                val transEnd = offsetMapping.originalToTransformed(origEnd).coerceIn(transStart, layoutTextLen)
                val endVisualLine = textLayoutResult.getLineForOffset(transEnd).coerceIn(visualLine, maxVisual)
                val blockBottomPx = textLayoutResult.getLineBottom(endVisualLine).coerceAtLeast(bottomPx)

                visibleEntries.add(
                    VisibleGutterLine(
                        lineNumber = lineNum,
                        topPx = topPx,
                        bottomPx = bottomPx,
                        blockBottomPx = blockBottomPx,
                        baselinePx = baselinePx,
                        isFoldable = lineNum in foldableLines,
                        isCollapsed = lineNum in collapsedLines,
                        isActiveCursorLine = lineNum == activeCursorLine,
                        isTargetLine = targetLine == lineNum,
                        diagnosticSeverity = diagnosticsByLine[lineNum]
                    )
                )
            }
            return visibleEntries
        }

        // Pre-layout fallback before BasicTextField fires its first onTextLayout
        val visibleEntries = ArrayList<VisibleGutterLine>()
        var visibleRowIndex = 0
        for (lineNum in 1..lineCount) {
            if (lineNum in hiddenLineSet) continue
            val topPx = visibleRowIndex * safeLineHeight
            val bottomPx = topPx + safeLineHeight
            visibleRowIndex++
            if (bottomPx < visTop) continue
            if (topPx > visBottom) break

            visibleEntries.add(
                VisibleGutterLine(
                    lineNumber = lineNum,
                    topPx = topPx,
                    bottomPx = bottomPx,
                    blockBottomPx = bottomPx,
                    baselinePx = topPx + fallbackBaselineOffsetPx,
                    isFoldable = lineNum in foldableLines,
                    isCollapsed = lineNum in collapsedLines,
                    isActiveCursorLine = lineNum == activeCursorLine,
                    isTargetLine = targetLine == lineNum,
                    diagnosticSeverity = diagnosticsByLine[lineNum]
                )
            )
        }
        return visibleEntries
    }
}

@Composable
fun EditorGutter(
    lineCount: Int,
    lineStarts: IntArray,
    editorTextLength: Int,
    transformedTextLength: Int,
    offsetMapping: OffsetMapping,
    textLayoutResult: TextLayoutResult?,
    verticalScrollState: ScrollState,
    topPaddingDp: Dp,
    fontSizeSp: Float,
    codeLineHeightSp: Float,
    codeFoldingEnabled: Boolean,
    foldRegionMap: Map<Int, FoldRegion>,
    collapsedLines: Set<Int>,
    onToggleFold: (Int) -> Unit,
    onSelectLine: (Int) -> Unit,
    hiddenLineSet: Set<Int>,
    activeCursorLine: Int,
    targetLine: Int?,
    diagnosticsByLine: Map<Int, CopilotSuggestionSeverity>,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 128)
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }

    val gutterBgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val gutterMutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val gutterFontSizeSp = (fontSizeSp * 0.84f).coerceIn(10f, 15f)
    val normalTextStyle = remember(gutterFontSizeSp, gutterMutedColor) {
        TextStyle(
            fontSize = gutterFontSizeSp.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Normal,
            color = gutterMutedColor
        )
    }
    val activeTextStyle = remember(gutterFontSizeSp, primaryColor) {
        TextStyle(
            fontSize = gutterFontSizeSp.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = primaryColor
        )
    }

    val digitCount = lineCount.coerceAtLeast(1).toString().length.coerceAtLeast(2)
    val numberSlotWidthPx = remember(digitCount, normalTextStyle, textMeasurer) {
        textMeasurer.measure("8".repeat(digitCount), normalTextStyle).size.width.toFloat()
    }
    val numberSlotWidthDp = with(density) { numberSlotWidthPx.toDp() }
    val hasFoldColumn = codeFoldingEnabled && foldRegionMap.isNotEmpty()
    val foldColumnWidthDp = if (hasFoldColumn) 16.dp else 0.dp
    val leftPaddingDp = 8.dp
    val rightPaddingDp = 8.dp
    val gutterWidthDp = (leftPaddingDp + numberSlotWidthDp + foldColumnWidthDp + rightPaddingDp).coerceAtLeast(36.dp)

    val topPaddingPx = with(density) { topPaddingDp.toPx() }
    val fallbackLineHeightPx = with(density) { codeLineHeightSp.sp.toPx() }
    val fallbackBaselineOffsetPx = (fallbackLineHeightPx * 0.76f)
    val rightPaddingPx = with(density) { rightPaddingDp.toPx() }
    val foldColumnWidthPx = with(density) { foldColumnWidthDp.toPx() }
    val accentBarWidthPx = with(density) { 2.5.dp.toPx() }
    val diagnosticDotRadiusPx = with(density) { 2.5.dp.toPx() }
    val diagnosticDotX = with(density) { 4.dp.toPx() }

    val foldableLineSet = remember(foldRegionMap) { foldRegionMap.keys }

    val visibleLines = remember(
        lineCount,
        lineStarts,
        editorTextLength,
        transformedTextLength,
        textLayoutResult,
        offsetMapping,
        hiddenLineSet,
        foldableLineSet,
        collapsedLines,
        activeCursorLine,
        targetLine,
        diagnosticsByLine,
        verticalScrollState.value,
        viewportHeightPx,
        topPaddingPx,
        fallbackLineHeightPx
    ) {
        EditorGutterCalculator.computeVisibleGutterLines(
            lineCount = lineCount,
            lineStarts = lineStarts,
            textLength = editorTextLength,
            transformedLength = transformedTextLength,
            textLayoutResult = textLayoutResult,
            offsetMapping = offsetMapping,
            hiddenLineSet = hiddenLineSet,
            foldableLines = foldableLineSet,
            collapsedLines = collapsedLines,
            activeCursorLine = activeCursorLine,
            targetLine = targetLine,
            diagnosticsByLine = diagnosticsByLine,
            scrollYPx = verticalScrollState.value.toFloat(),
            viewportHeightPx = viewportHeightPx,
            topPaddingPx = topPaddingPx,
            fallbackLineHeightPx = fallbackLineHeightPx,
            fallbackBaselineOffsetPx = fallbackBaselineOffsetPx
        )
    }

    Box(
        modifier = modifier
            .width(gutterWidthDp)
            .fillMaxHeight()
            .background(gutterBgColor)
            .clipToBounds()
            .onSizeChanged { viewportHeightPx = it.height.toFloat() }
            .scrollable(
                state = verticalScrollState,
                orientation = Orientation.Vertical,
                reverseDirection = ScrollableDefaults.reverseDirection(
                    layoutDirection = layoutDirection,
                    orientation = Orientation.Vertical,
                    reverseScrolling = false
                ),
                flingBehavior = ScrollableDefaults.flingBehavior()
            )
            .testTag("editor_gutter")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scrollY = verticalScrollState.value.toFloat()
            val numberRightEdgeX = size.width - rightPaddingPx - foldColumnWidthPx

            for (entry in visibleLines) {
                val screenTop = topPaddingPx + entry.topPx - scrollY
                val screenBlockBottom = topPaddingPx + entry.blockBottomPx - scrollY
                if (screenBlockBottom < 0f || screenTop > size.height) continue

                if (entry.isTargetLine || entry.isActiveCursorLine) {
                    val bandColor = if (entry.isTargetLine) {
                        primaryColor.copy(alpha = 0.22f)
                    } else {
                        primaryColor.copy(alpha = 0.11f)
                    }
                    drawRect(
                        color = bandColor,
                        topLeft = Offset(0f, screenTop),
                        size = Size(size.width, (screenBlockBottom - screenTop).coerceAtLeast(1f))
                    )
                    drawRect(
                        color = primaryColor,
                        topLeft = Offset(0f, screenTop),
                        size = Size(accentBarWidthPx, (screenBlockBottom - screenTop).coerceAtLeast(1f))
                    )
                }

                val severity = entry.diagnosticSeverity
                if (severity != null) {
                    val dotColor = when (severity) {
                        CopilotSuggestionSeverity.ERROR -> Color(0xFFFF5252)
                        CopilotSuggestionSeverity.WARNING -> Color(0xFFFFB74D)
                        CopilotSuggestionSeverity.OPTIMIZATION -> Color(0xFF40C4FF)
                    }
                    val dotY = topPaddingPx + ((entry.topPx + entry.bottomPx) * 0.5f) - scrollY
                    drawCircle(
                        color = dotColor,
                        radius = diagnosticDotRadiusPx,
                        center = Offset(diagnosticDotX, dotY)
                    )
                }

                val style = if (entry.isActiveCursorLine || entry.isTargetLine) activeTextStyle else normalTextStyle
                val measured = textMeasurer.measure(entry.lineNumber.toString(), style)
                val numberX = (numberRightEdgeX - measured.size.width).coerceAtLeast(accentBarWidthPx + 2f)
                val numberY = if (textLayoutResult != null) {
                    topPaddingPx + entry.baselinePx - scrollY - measured.firstBaseline
                } else {
                    topPaddingPx + ((entry.topPx + entry.bottomPx - measured.size.height) * 0.5f) - scrollY
                }

                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(numberX, numberY)
                )
            }
        }

        // Interactive line-select tap targets & visible fold chevrons
        for (entry in visibleLines) {
            val rowHeightDp = with(density) { (entry.bottomPx - entry.topPx).coerceAtLeast(1f).toDp() }
            val showFold = codeFoldingEnabled && entry.isFoldable

            Box(
                modifier = Modifier
                    .width(gutterWidthDp)
                    .height(rowHeightDp)
                    .offset {
                        val y = (topPaddingPx + entry.topPx - verticalScrollState.value.toFloat()).roundToInt()
                        IntOffset(0, y)
                    }
                    .clickable(
                        interactionSource = remember(entry.lineNumber) { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectLine(entry.lineNumber) }
                    )
            ) {
                if (showFold) {
                    val isCollapsed = entry.isCollapsed
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(foldColumnWidthDp + rightPaddingDp)
                            .fillMaxHeight()
                            .clickable { onToggleFold(entry.lineNumber) }
                            .semantics(mergeDescendants = true) {}
                            .testTag("fold_icon_${entry.lineNumber}")
                    ) {
                        Icon(
                            imageVector = if (isCollapsed) LereonIcons.ChevronRight else LereonIcons.ExpandMore,
                            contentDescription = if (isCollapsed) "Expand block" else "Fold block",
                            tint = if (isCollapsed || entry.isTargetLine || entry.isActiveCursorLine) {
                                primaryColor
                            } else {
                                gutterMutedColor
                            },
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
