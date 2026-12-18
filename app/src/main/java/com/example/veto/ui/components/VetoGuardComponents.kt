package com.example.veto.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.veto.model.AgentStatus
import com.example.veto.model.GuardrailTier
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.Usdc
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

fun triggerHardHaptic(ctx: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (Build.VERSION.SDK_INT >= 29) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(55L)
        }
    }
}

fun triggerTickHaptic(ctx: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (Build.VERSION.SDK_INT >= 29) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }
}

/**
 * Pure polar math mapping a touch offset on the 270° horseshoe gauge (135° bottom-left = 0.0
 * clockwise to 405°/45° bottom-right = 1.0) into a normalized `[0f..1f]` progress value.
 */
internal fun radialTouchToProgress(touch: Offset, center: Offset): Float {
    val angleDeg = ((Math.toDegrees(atan2((touch.y - center.y).toDouble(), (touch.x - center.x).toDouble())) + 360.0) % 360.0).toFloat()
    val rel = (angleDeg - 135f + 360f) % 360f
    return when {
        rel <= 270f -> (rel / 270f).coerceIn(0f, 1f)
        rel < 315f -> 1f // Bottom dead-zone right side clamps smoothly to High Flow
        else -> 0f // Bottom dead-zone left side clamps smoothly to Frozen
    }
}

/**
 * Interactive draggable 5-stop radial Guardrail Posture Gauge:
 * - 270-degree open horseshoe track (135° bottom-left Frozen -> 405° bottom-right High Flow)
 * - Direct touch drag & tap right along the arc with real-time continuous tracking & tick haptics
 * - Warm peach-orange backlit center porcelain disc (turns warm sand-amber when Frozen)
 * - RTL-safe physical coordinate placement and responsive narrow-screen clamping.
 */
@Composable
fun RadialGuardGauge(
    currentTier: GuardrailTier,
    onSelectTier: (GuardrailTier) -> Unit,
    modifier: Modifier = Modifier,
    frozen: Boolean = false,
    onFreezeClick: (() -> Unit)? = null,
    onDragToStop: ((Int) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val startAngle = 135f
    val totalSweep = 270f

    val committedProgress = if (frozen) 0f else currentTier.progressFraction
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(committedProgress) }
    var lastHapticStop by remember { mutableIntStateOf(if (frozen) 0 else currentTier.stepNumber) }

    val latestFrozen by rememberUpdatedState(frozen)
    val latestOnSelectTier by rememberUpdatedState(onSelectTier)
    val latestOnFreezeClick by rememberUpdatedState(onFreezeClick)
    val latestOnDragToStop by rememberUpdatedState(onDragToStop)
    val latestCommittedProgress by rememberUpdatedState(committedProgress)

    val animatedProgress by animateFloatAsState(
        targetValue = if (isDragging) dragProgress else committedProgress,
        animationSpec = if (reducedMotion || isDragging) {
            tween(0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessLow,
            )
        },
        label = "guardGaugeProgress",
    )

    val visualProgress = if (isDragging) dragProgress else animatedProgress
    val hoveredStop = if (isDragging) progressToGuardrailStop(dragProgress) else if (frozen) 0 else currentTier.stepNumber
    val visualFrozen = hoveredStop == 0
    val visualTier = guardrailStopToTier(hoveredStop) ?: currentTier

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.24f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "guardThumbScale",
    )

    fun commitStop(stop: Int) {
        latestOnDragToStop?.let { handler ->
            handler(stop)
            return
        }
        when (stop) {
            0 -> if (!latestFrozen) latestOnFreezeClick?.invoke()
            else -> {
                val targetTier = guardrailStopToTier(stop) ?: return
                if (latestFrozen) {
                    latestOnFreezeClick?.invoke()
                } else {
                    latestOnSelectTier(targetTier)
                }
            }
        }
    }

    val arcAccent by animateColorAsState(
        targetValue = if (visualFrozen) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
        animationSpec = tween(if (reducedMotion) 0 else 240),
        label = "guardArcColor",
    )
    val glowCore = if (visualFrozen) VetoColors.FrozenAccent.copy(alpha = 0.24f) else VetoColors.OrangeGlowCore
    val glowMid = if (visualFrozen) VetoColors.FrozenAccent.copy(alpha = 0.10f) else VetoColors.OrangeGlowMid
    val discTint = if (visualFrozen) VetoColors.FrozenSoftBg else VetoColors.OrangeDiscTint

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                stateDescription = if (visualFrozen) {
                    "0 of 4 Frozen"
                } else {
                    "${visualTier.stepNumber} of 4 ${visualTier.title}"
                }
            },
    ) {
        val density = LocalDensity.current
        val maxContainerWidth = maxWidth.coerceAtMost(380.dp)
        val isCompact = maxContainerWidth < 330.dp
        val counterScale = if (isCompact) 0.86f else 1f
        val sideLabelMaxWidthPx = with(density) { (maxContainerWidth * 0.30f).roundToPx().coerceAtLeast(1) }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                // 0: Draggable & Tappable Radial Canvas (ring-gated so center disc lets verticalScroll scroll freely,
                // while touching the 270° arc ring captures drag cleanly in any circular direction without scroll conflicts)
                Canvas(
                    modifier = Modifier
                        .size(256.dp)
                        .testTag("radial_guard_canvas")
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val arcRadius = minOf(size.width, size.height) * 0.405f
                                val startDist = (down.position - center).getDistance()
                                if (startDist < arcRadius * 0.45f) {
                                    // Inside center porcelain disc: let parent verticalScroll handle vertical scrolls naturally
                                    return@awaitEachGesture
                                }
                                down.consume()
                                isDragging = true
                                dragProgress = radialTouchToProgress(down.position, center)
                                var currentStopLocal = progressToGuardrailStop(dragProgress)
                                lastHapticStop = currentStopLocal
                                triggerTickHaptic(ctx)

                                var pointerId = down.id
                                var cancelled = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                        ?: event.changes.firstOrNull()
                                    if (change == null) {
                                        cancelled = true
                                        break
                                    }
                                    pointerId = change.id
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    if (change.positionChanged()) {
                                        change.consume()
                                        dragProgress = radialTouchToProgress(change.position, center)
                                        val nextStop = progressToGuardrailStop(dragProgress)
                                        if (nextStop != currentStopLocal) {
                                            currentStopLocal = nextStop
                                            lastHapticStop = nextStop
                                            triggerTickHaptic(ctx)
                                        }
                                    }
                                }

                                if (cancelled) {
                                    isDragging = false
                                    dragProgress = latestCommittedProgress
                                } else {
                                    val finalStop = progressToGuardrailStop(dragProgress)
                                    isDragging = false
                                    dragProgress = finalStop / 4f
                                    triggerHardHaptic(ctx)
                                    commitStop(finalStop)
                                }
                            }
                        },
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val arcRadius = size.minDimension * 0.405f
                    val scaleFactor = (size.minDimension / 256.dp.toPx()).coerceIn(0.65f, 1.05f)
                    val strokeWidthPx = 11.5.dp.toPx() * scaleFactor

                    val glowRadius = arcRadius * 0.96f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White,
                                0.54f to discTint,
                                0.74f to glowCore,
                                0.89f to glowMid,
                                1.00f to Color.Transparent,
                            ),
                            center = center,
                            radius = glowRadius,
                        ),
                        radius = glowRadius,
                        center = center,
                    )

                    val discRadius = arcRadius * 0.75f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White,
                                0.80f to Color(0xFFFFFDFB),
                                1.00f to if (visualFrozen) VetoColors.FrozenSoftBg else Color(0xFFFFF1E8),
                            ),
                            center = center,
                            radius = discRadius,
                        ),
                        radius = discRadius,
                        center = center,
                    )

                    val tickAngles = listOf(135f, 202.5f, 270f, 337.5f, 405f)
                    val tickInner = arcRadius + strokeWidthPx * 0.72f + 4.dp.toPx() * scaleFactor
                    val tickOuter = tickInner + 6.5.dp.toPx() * scaleFactor
                    tickAngles.forEachIndexed { idx, deg ->
                        val rad = deg * (PI / 180.0)
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        val isStopActive = idx == hoveredStop
                        drawLine(
                            color = if (isStopActive) arcAccent else Color(0xFFC8C7C3),
                            start = Offset(center.x + cosA * tickInner, center.y + sinA * tickInner),
                            end = Offset(center.x + cosA * tickOuter, center.y + sinA * tickOuter),
                            strokeWidth = if (isStopActive) 2.2.dp.toPx() else 1.1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                    val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                    drawArc(
                        color = VetoColors.TrackGray,
                        startAngle = startAngle,
                        sweepAngle = totalSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
                    )

                    val activeSweep = (totalSweep * visualProgress).coerceAtLeast(1f)
                    drawArc(
                        color = arcAccent.copy(alpha = 0.20f),
                        startAngle = startAngle,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx + 6.dp.toPx() * scaleFactor, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = arcAccent,
                        startAngle = startAngle,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
                    )

                    val thumbAngleDeg = startAngle + activeSweep
                    val thumbRad = thumbAngleDeg * (PI / 180.0)
                    val thumbCenter = Offset(
                        x = center.x + cos(thumbRad).toFloat() * arcRadius,
                        y = center.y + sin(thumbRad).toFloat() * arcRadius,
                    )
                    if (isDragging) {
                        drawCircle(
                            color = arcAccent.copy(alpha = 0.22f),
                            radius = 15.dp.toPx() * scaleFactor,
                            center = thumbCenter,
                        )
                    }
                    drawCircle(
                        color = Color(0x22000000),
                        radius = 9.5.dp.toPx() * scaleFactor * thumbScale,
                        center = thumbCenter.copy(y = thumbCenter.y + 1.5.dp.toPx() * scaleFactor),
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 8.5.dp.toPx() * scaleFactor * thumbScale,
                        center = thumbCenter,
                    )
                    drawCircle(
                        color = if (visualFrozen) VetoColors.FrozenAccent else VetoColors.InkPrimary,
                        radius = 5.0.dp.toPx() * scaleFactor * thumbScale,
                        center = thumbCenter,
                    )
                }

                // 1: Center Counter ("2/4" + active tier or "0/4 Frozen")
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (visualFrozen) "0/4" else "${visualTier.stepNumber}/4",
                        style = VetoText.GaugeCounter.copy(
                            fontSize = VetoText.GaugeCounter.fontSize * counterScale,
                            lineHeight = VetoText.GaugeCounter.lineHeight * counterScale,
                            color = if (visualFrozen) VetoColors.FrozenAccent else VetoColors.InkPrimary,
                        ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (visualFrozen) "Frozen" else visualTier.title,
                        fontSize = (13.5f * counterScale).sp,
                        fontWeight = if (visualFrozen || isDragging) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (visualFrozen) VetoColors.FrozenAccent else VetoColors.InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isDragging) "Release to set" else "Drag dial",
                        fontSize = (9.5f * counterScale).sp,
                        color = VetoColors.InkSubtle,
                        maxLines = 1,
                    )
                }

                // 2: Bottom-left anchor (0%): Frozen (interactive if callback supplied)
                if (onFreezeClick != null) {
                    TierLabelChip(
                        label = "Frozen",
                        selected = visualFrozen,
                        onClick = onFreezeClick,
                        modifier = Modifier.testTag("tier_label_frozen"),
                    )
                } else {
                    Text(
                        text = "Frozen",
                        fontSize = 10.5.sp,
                        color = if (visualFrozen) VetoColors.FrozenAccent else VetoColors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("tier_label_frozen"),
                    )
                }

                // 3: Upper-left (25%): Strict
                TierLabelChip(
                    label = GuardrailTier.STRICT.title,
                    selected = !visualFrozen && visualTier == GuardrailTier.STRICT,
                    onClick = { onSelectTier(GuardrailTier.STRICT) },
                    modifier = Modifier.testTag("tier_label_strict"),
                )

                // 4: Top-center (50%): Balanced
                TierLabelChip(
                    label = GuardrailTier.BALANCED.title,
                    selected = !visualFrozen && visualTier == GuardrailTier.BALANCED,
                    onClick = { onSelectTier(GuardrailTier.BALANCED) },
                    modifier = Modifier.testTag("tier_label_balanced"),
                )

                // 5: Upper-right (75%): Autonomous
                TierLabelChip(
                    label = GuardrailTier.AUTONOMOUS.title,
                    selected = !visualFrozen && visualTier == GuardrailTier.AUTONOMOUS,
                    onClick = { onSelectTier(GuardrailTier.AUTONOMOUS) },
                    modifier = Modifier.testTag("tier_label_autonomous"),
                )

                // 6: Bottom-right (100%): High Flow
                TierLabelChip(
                    label = GuardrailTier.HIGH_FLOW.title,
                    selected = !visualFrozen && visualTier == GuardrailTier.HIGH_FLOW,
                    onClick = { onSelectTier(GuardrailTier.HIGH_FLOW) },
                    modifier = Modifier.testTag("tier_label_high_flow"),
                )
            },
        ) { measurables, constraints ->
            val totalWidth = constraints.maxWidth
            val edgeMarginPx = 6.dp.roundToPx()
            val labelGapPx = 4.dp.roundToPx()

            val sideConstraints = Constraints(maxWidth = sideLabelMaxWidthPx)
            val topConstraints = Constraints(maxWidth = (totalWidth - edgeMarginPx * 2).coerceAtLeast(1))

            val frozenPlaceable = measurables[2].measure(sideConstraints)
            val strictPlaceable = measurables[3].measure(sideConstraints)
            val balancedPlaceable = measurables[4].measure(topConstraints)
            val autonomousPlaceable = measurables[5].measure(sideConstraints)
            val highFlowPlaceable = measurables[6].measure(sideConstraints)

            val maxSideLabelWidth = maxOf(strictPlaceable.width, autonomousPlaceable.width)
            val idealCanvasPx = 256.dp.roundToPx()
            val availableHalfWidth = (totalWidth / 2f) - edgeMarginPx - maxSideLabelWidth - labelGapPx
            val maxSafeCanvasPx = (availableHalfWidth / 0.462f).roundToInt()
            val canvasPx = minOf(idealCanvasPx, maxSafeCanvasPx)
                .coerceAtLeast(144.dp.roundToPx())
                .coerceAtMost(totalWidth)

            val canvasPlaceable = measurables[0].measure(Constraints.fixed(canvasPx, canvasPx))
            val innerMaxPx = (canvasPx * 0.56f).roundToInt().coerceAtLeast(1)
            val centerPlaceable = measurables[1].measure(Constraints(maxWidth = innerMaxPx))

            val cx = totalWidth / 2f
            val scaleFactor = (canvasPx / 256.dp.toPx()).coerceIn(0.65f, 1.05f)
            val arcRadiusPx = canvasPx * 0.405f
            val strokePx = 11.5.dp.toPx() * scaleFactor
            val tickOuterPx = arcRadiusPx + strokePx * 0.72f + (4f + 6.5f).dp.toPx() * scaleFactor

            val cy = balancedPlaceable.height + labelGapPx + tickOuterPx
            val canvasTop = (cy - canvasPx / 2f).roundToInt()
            val canvasLeft = (cx - canvasPx / 2f).roundToInt()

            fun tickTip(deg: Double): Pair<Float, Float> {
                val rad = deg * (PI / 180.0)
                return Pair(
                    cx + cos(rad).toFloat() * tickOuterPx,
                    cy + sin(rad).toFloat() * tickOuterPx,
                )
            }

            fun clampX(rawX: Int, width: Int): Int {
                val maxX = (totalWidth - width - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                return rawX.coerceIn(edgeMarginPx, maxX)
            }

            val (frozenTipX, frozenTipY) = tickTip(135.0)
            val frozenX = clampX((frozenTipX - frozenPlaceable.width * 0.65f).roundToInt(), frozenPlaceable.width)
            val frozenY = (frozenTipY + labelGapPx).roundToInt()

            val (strictTipX, strictTipY) = tickTip(202.5)
            val strictX = clampX((strictTipX - labelGapPx - strictPlaceable.width).roundToInt(), strictPlaceable.width)
            val strictY = (strictTipY - strictPlaceable.height / 2f).roundToInt().coerceAtLeast(0)

            val balancedX = clampX((cx - balancedPlaceable.width / 2f).roundToInt(), balancedPlaceable.width)
            val balancedY = 0

            val (autoTipX, autoTipY) = tickTip(337.5)
            val autoX = clampX((autoTipX + labelGapPx).roundToInt(), autonomousPlaceable.width)
            val autoY = (autoTipY - autonomousPlaceable.height / 2f).roundToInt().coerceAtLeast(0)

            val (highTipX, highTipY) = tickTip(405.0)
            val highX = clampX((highTipX - highFlowPlaceable.width * 0.35f).roundToInt(), highFlowPlaceable.width)
            val highY = (highTipY + labelGapPx).roundToInt()

            val totalHeight = maxOf(
                canvasTop + canvasPx,
                frozenY + frozenPlaceable.height,
                highY + highFlowPlaceable.height,
            )

            layout(totalWidth, totalHeight) {
                canvasPlaceable.place(canvasLeft, canvasTop)
                centerPlaceable.place(
                    x = (cx - centerPlaceable.width / 2f).roundToInt(),
                    y = (cy - centerPlaceable.height / 2f).roundToInt(),
                )
                frozenPlaceable.place(frozenX, frozenY)
                strictPlaceable.place(strictX, strictY)
                balancedPlaceable.place(balancedX, balancedY)
                autonomousPlaceable.place(autoX, autoY)
                highFlowPlaceable.place(highX, highY)
            }
        }
    }
}

@Composable
private fun TierLabelChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        fontSize = if (selected) 11.5.sp else 10.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) VetoColors.InkPrimary else VetoColors.InkSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = 5.dp, vertical = 4.dp),
    )
}

/**
 * Tactile porcelain-styled 24h Dot-Matrix Spend Chart adapted from `web3` `DotMatrixChart`.
 */
@Composable
fun DotMatrixSpendChart(
    values: List<Usdc>,
    modifier: Modifier = Modifier,
    rows: Int = 6,
    litColor: Color = VetoColors.OrangeAccent,
    secondaryLitColor: Color = VetoColors.InkPrimary,
    dimColor: Color = Color(0xFFE5E4E1),
) {
    val safeValues = if (values.isEmpty()) List(16) { Usdc.ZERO } else values
    val maxMicro = (safeValues.maxOfOrNull { it.micro } ?: 1L).coerceAtLeast(1L)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
    ) {
        val colW = size.width / safeValues.size
        val rowH = size.height / rows
        val radius = (minOf(colW, rowH) * 0.31f).coerceAtLeast(1.4f)
        safeValues.forEachIndexed { idx, amount ->
            val litCount = if (amount.micro <= 0L) {
                0
            } else {
                ((amount.micro.toFloat() / maxMicro.toFloat()) * rows)
                    .roundToInt()
                    .coerceIn(1, rows)
            }
            val activeColColor = if (idx >= safeValues.size - 4) litColor else secondaryLitColor
            for (row in 0 until rows) {
                drawCircle(
                    color = if (row < litCount) activeColColor else dimColor,
                    radius = radius,
                    center = Offset(
                        x = colW * idx + colW / 2f,
                        y = size.height - rowH * row - rowH / 2f,
                    ),
                )
            }
        }
    }
}

/**
 * Signature Screen 3 circular ring badge with 12-o'clock accent dot & live progress arc.
 */
@Composable
fun BudgetRingBadge(
    fraction: Float,
    centerLabel: String,
    modifier: Modifier = Modifier,
    accentColor: Color = VetoColors.OrangeAccent,
    size: Dp = 68.dp,
) {
    val reducedMotion = LocalReducedMotion.current
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessLow),
        label = "budgetRing",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.dp.toPx()
            val dotRadiusPx = 4.2.dp.toPx()
            val insetPx = maxOf(strokePx / 2f, dotRadiusPx)
            val radius = (this.size.minDimension / 2f - insetPx).coerceAtLeast(1f)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            drawCircle(
                color = Color(0xFFE7E6E3),
                radius = radius,
                center = center,
                style = Stroke(width = strokePx),
            )
            if (animated > 0.01f) {
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
            // Signature 12-o'clock dot
            drawCircle(
                color = accentColor,
                radius = dotRadiusPx,
                center = Offset(center.x, center.y - radius),
            )
        }
        Text(
            text = centerLabel,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = VetoColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
        )
    }
}

/**
 * Physical-feel Kill Switch capsule merging `web3` `KillSwitch` with our Screen 2 `MoveToStageBar`.
 * Drag the orange power thumb across to trip `freezeAll()` (or tap for immediate accessibility).
 * When frozen, displays a warm sand-amber porcelain bar to unfreeze the vault.
 */
@Composable
fun KillSwitchSlideBar(
    frozen: Boolean,
    onTripKillSwitch: () -> Unit,
    onUnfreeze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var ticked by remember { mutableStateOf(false) }

    val thumbSize = 48.dp
    val padPx = with(density) { 14.dp.toPx() }
    val thumbPx = with(density) { thumbSize.toPx() }
    val maxTravel = (trackWidthPx - thumbPx - padPx).coerceAtLeast(1f)
    val animatedDragPx by animateFloatAsState(
        targetValue = if (frozen) 0f else dragPx,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "killSwitchThumb",
    )
    val visualDragPx = if (isDragging) dragPx else animatedDragPx

    val containerBg by animateColorAsState(
        targetValue = if (frozen) VetoColors.FrozenSoftBg else VetoColors.MoveBarBg,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "killBg",
    )

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(containerBg)
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .draggable(
                orientation = Orientation.Horizontal,
                reverseDirection = isRtl,
                enabled = !frozen,
                state = rememberDraggableState { delta ->
                    isDragging = true
                    dragPx = (dragPx + delta).coerceIn(0f, maxTravel)
                    if (!ticked && dragPx > maxTravel * 0.45f) {
                        ticked = true
                        triggerTickHaptic(ctx)
                    }
                },
                onDragStopped = {
                    if (dragPx > maxTravel * 0.68f) {
                        triggerHardHaptic(ctx)
                        onTripKillSwitch()
                    }
                    isDragging = false
                    dragPx = 0f
                    ticked = false
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                triggerHardHaptic(ctx)
                if (frozen) onUnfreeze() else onTripKillSwitch()
            }
            .padding(horizontal = 7.dp, vertical = 7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 58.dp, end = 54.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (frozen) "Vault Frozen · Tap to Unfreeze" else "Slide to Freeze All Agents",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (frozen) VetoColors.FrozenAccent else VetoColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (frozen) "Owner verification restores fleet" else "Instant emergency stop · funds stay safe",
                    fontSize = 11.sp,
                    color = VetoColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Right chevron indicator
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(44.dp)
                .clip(CircleShape)
                .background(if (frozen) VetoColors.FrozenAccent else VetoColors.InkPrimary),
        ) {
            Icon(
                imageVector = if (frozen) VetoIcons.Snowflake else VetoIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        // Visual sliding thumb (driven by stationary track draggable — zero coordinate-space jitter)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset { IntOffset(visualDragPx.roundToInt(), 0) }
                .size(thumbSize)
                .shadow(
                    elevation = 4.dp,
                    shape = CircleShape,
                    ambientColor = Color(0x33FD581A),
                    spotColor = Color(0x33FD581A),
                )
                .clip(CircleShape)
                .background(if (frozen) VetoColors.CardSurface else VetoColors.OrangeAccent),
        ) {
            Icon(
                imageVector = if (frozen) VetoIcons.Snowflake else VetoIcons.PowerKill,
                contentDescription = null,
                tint = if (frozen) VetoColors.FrozenAccent else Color.White,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * Swipe-to-approve capsule for pending Guardrail Alerts, styled in our warm porcelain/green system.
 * Supports smooth horizontal drag (LTR & RTL) on the stationary track plus direct tap fallback.
 */
@Composable
fun SwipeToApprovePill(
    label: String,
    onApprove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var trackW by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val thumbSize = 40.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    val padPx = with(density) { 8.dp.toPx() }
    val travel = (trackW - thumbPx - padPx).coerceAtLeast(1f)
    val animatedDragX by animateFloatAsState(
        targetValue = dragX,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "approveThumb",
    )
    val visualDragX = if (isDragging) dragX else animatedDragX

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(VetoColors.SuccessSoftBg)
            .onSizeChanged { trackW = it.width.toFloat() }
            .draggable(
                orientation = Orientation.Horizontal,
                reverseDirection = isRtl,
                state = rememberDraggableState { d ->
                    isDragging = true
                    dragX = (dragX + d).coerceIn(0f, travel)
                },
                onDragStopped = {
                    if (dragX > travel * 0.62f) {
                        triggerHardHaptic(ctx)
                        onApprove()
                    }
                    isDragging = false
                    dragX = 0f
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                triggerHardHaptic(ctx)
                onApprove()
            }
            .padding(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = VetoColors.SuccessGreen,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 42.dp, end = 12.dp),
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset { IntOffset(visualDragX.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(VetoColors.SuccessGreen),
        ) {
            Icon(
                imageVector = VetoIcons.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun StatusBadgePill(
    status: AgentStatus,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = when (status) {
        AgentStatus.LIVE -> VetoColors.SuccessSoftBg to VetoColors.SuccessGreen
        AgentStatus.PAUSED -> VetoColors.InStockBg to VetoColors.InStockText
        AgentStatus.FROZEN -> VetoColors.FrozenSoftBg to VetoColors.FrozenAccent
        AgentStatus.LIMIT_HIT -> VetoColors.DangerSoftBg to VetoColors.DangerRed
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = status.label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun QuickActionCircleItem(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    selected: Boolean,
    circleSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val bgColor by animateColorAsState(
        targetValue = if (selected) VetoColors.CardSurface else VetoColors.ActionCircleBg,
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "quickActionBg",
    )
    val elevation by animateDpAsState(
        targetValue = if (selected) 6.dp else 0.dp,
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "quickActionElev",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.93f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "quickActionScale",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = label
                stateDescription = if (selected) "Active" else "Inactive"
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(circleSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = elevation,
                    shape = CircleShape,
                    ambientColor = Color(0x18000000),
                    spotColor = Color(0x14000000),
                )
                .clip(CircleShape)
                .background(bgColor),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) VetoColors.InkPrimary else VetoColors.InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VetoTogglePill(
    checked: Boolean,
    onToggle: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    activeColor: Color = VetoColors.OrangeAccent,
) {
    val reducedMotion = LocalReducedMotion.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else VetoColors.TrackGray,
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "toggleTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "toggleThumb",
    )

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .width(46.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = onToggle,
            )
            .semantics {
                this.contentDescription = contentDescription
                stateDescription = if (checked) "On" else "Off"
            },
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(24.dp)
                .shadow(2.dp, CircleShape, ambientColor = Color(0x22000000))
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * Renders a crisp, scannable ZXing QR code matrix in charcoal ink on porcelain white.
 */
@Composable
fun QrCodeMatrixView(
    content: String,
    modifier: Modifier = Modifier,
    size: Dp = 110.dp,
) {
    val matrix = remember(content) {
        runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 29, 29, hints)
        }.getOrNull()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(8.dp),
    ) {
        if (matrix != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cols = matrix.width
                val rows = matrix.height
                val cellW = this.size.width / cols
                val cellH = this.size.height / rows
                val corner = CornerRadius(cellW * 0.22f, cellH * 0.22f)
                for (y in 0 until rows) {
                    for (x in 0 until cols) {
                        if (matrix.get(x, y)) {
                            drawRoundRect(
                                color = VetoColors.InkPrimary,
                                topLeft = Offset(x * cellW, y * cellH),
                                size = Size(cellW * 0.96f, cellH * 0.96f),
                                cornerRadius = corner,
                            )
                        }
                    }
                }
            }
        }
    }
}
