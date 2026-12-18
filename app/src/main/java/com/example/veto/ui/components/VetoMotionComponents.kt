package com.example.veto.ui.components

import android.content.Intent
import android.database.ContentObserver
import androidx.core.net.toUri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.veto.model.ApprovalProgressState
import com.example.veto.model.ApprovalStep
import com.example.veto.model.DailyRunwayMetrics
import com.example.veto.model.DailySpendDay
import com.example.veto.model.GuardrailTier
import com.example.veto.ui.icons.VetoIcons
import com.example.veto.ui.theme.VetoColors
import com.example.veto.ui.theme.VetoText
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.Usdc
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Provides reduced-motion preference across the Veto UI hierarchy (honoring Android's
 * system Animator Duration Scale == 0 as well as test overrides).
 */
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val ctx = LocalContext.current
    fun readScale(): Boolean = runCatching {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    var reduced by remember(ctx) { mutableStateOf(readScale()) }
    DisposableEffect(ctx) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readScale()
            }
        }
        runCatching {
            ctx.contentResolver.registerContentObserver(uri, false, observer)
        }
        reduced = readScale()
        onDispose {
            runCatching { ctx.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return reduced
}

/**
 * Signature Veto brand emblem matching the adaptive launcher icon:
 * obsidian squircle/circle, crisp porcelain geometric V-Shield monogram, and persimmon veto accent.
 */
@Composable
fun VetoBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.30f))
            .background(VetoColors.InkPrimary)
            .semantics { contentDescription = "Veto logo" },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            // Subtle warm persimmon radial ambient top-right glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x44FD581A), Color.Transparent),
                    center = Offset(w * 0.78f, h * 0.24f),
                    radius = w * 0.66f,
                ),
                radius = w * 0.66f,
                center = Offset(w * 0.78f, h * 0.24f),
            )

            // Precision subtle inner border ring
            drawRoundRect(
                color = Color.White.copy(alpha = 0.12f),
                topLeft = Offset(w * 0.04f, h * 0.04f),
                size = Size(w * 0.92f, h * 0.92f),
                cornerRadius = CornerRadius(w * 0.27f, h * 0.27f),
                style = Stroke(width = w * 0.025f),
            )

            // Crisp porcelain white left/base V-Shield stroke: vertex V=(0.48, 0.74), top-right R=(0.75, 0.27)
            // Collinear split point M at t=0.34 along (R - V) = (0.48 + 0.0918, 0.74 - 0.1598) = (0.5718, 0.5802)
            val vPath = Path().apply {
                moveTo(w * 0.25f, h * 0.30f)
                lineTo(w * 0.48f, h * 0.74f)
                lineTo(w * 0.5718f, h * 0.5802f)
            }
            drawPath(
                path = vPath,
                color = Color.White,
                style = Stroke(
                    width = w * 0.125f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Signature persimmon-orange veto/verify crest collinearly continuing M -> R
            val accentPath = Path().apply {
                moveTo(w * 0.5718f, h * 0.5802f)
                lineTo(w * 0.75f, h * 0.27f)
            }
            drawPath(
                path = accentPath,
                brush = Brush.linearGradient(
                    colors = listOf(VetoColors.OrangeAccent, VetoColors.OrangeBright),
                    start = Offset(w * 0.5718f, h * 0.5802f),
                    end = Offset(w * 0.75f, h * 0.27f),
                ),
                style = Stroke(
                    width = w * 0.125f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

/**
 * Gently pulsing status dot for live telemetry indicators. Falls back to static dot under reduced motion.
 */
@Composable
fun PulsingLiveDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 7.dp,
) {
    val reducedMotion = LocalReducedMotion.current
    if (!active || reducedMotion) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
        return
    }
    val infinite = rememberInfiniteTransition(label = "liveDotPulse")
    val haloScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 2.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "haloScale",
    )
    val haloAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "haloAlpha",
    )

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size * 1.6f)) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = haloAlpha
                }
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}

// ============================================================================================
// 1. Inline-Loading Fixed-Width Submit Button (Double-Click Guard + Failure Retry + A11y)
// ============================================================================================

sealed interface VetoSubmitState {
    data object Idle : VetoSubmitState
    data class Pending(val label: String) : VetoSubmitState
    data class Success(val announcement: String, val buttonLabel: String = "Done") : VetoSubmitState
    data class Error(val message: String, val retryLabel: String = "Retry") : VetoSubmitState
}

/**
 * Fixed-width submit CTA that:
 * - Shows an inline loading spinner + pending label while pending
 * - Preserves exact button width across Idle, Pending, Success, and Error/Retry states
 * - Guards synchronously against repeat/double-click submissions so only ONE request starts
 * - Announces pending, completion, and failure via Polite liveRegion for accessibility
 * - Supports full keyboard focus + Enter/Space activation with high-contrast focus outline
 * - Respects [LocalReducedMotion]
 */
@Composable
fun VetoSubmitButton(
    idleLabel: String,
    state: VetoSubmitState,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fixedWidth: Dp? = null,
    containerColor: Color = VetoColors.InkPrimary,
    buttonTestTag: String = "veto_submit_button",
    statusTestTag: String = "veto_submit_status",
) {
    val reducedMotion = LocalReducedMotion.current
    val syncGuard = remember { AtomicBoolean(false) }
    var submitEpoch by remember { mutableIntStateOf(0) }
    var isFocused by remember { mutableStateOf(false) }

    // Release synchronous double-click guard after each committed composition whenever state is not Pending
    // (including repeated identical synchronous errors or early returns, preventing permanent deadlock).
    LaunchedEffect(state, submitEpoch) {
        if (state !is VetoSubmitState.Pending) {
            syncGuard.set(false)
        }
    }

    val isPending = state is VetoSubmitState.Pending
    val isSuccess = state is VetoSubmitState.Success
    val isError = state is VetoSubmitState.Error
    val canClick = enabled && !isPending

    fun trySubmit() {
        if (!canClick) return
        if (!syncGuard.compareAndSet(false, true)) return
        submitEpoch++
        onSubmit()
    }

    val targetBg = when {
        isSuccess -> VetoColors.MorphSuccess
        !enabled && !isPending -> VetoColors.DisabledButtonBg
        else -> containerColor
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220),
        label = "submitBg",
    )

    val displayedLabel = when (state) {
        VetoSubmitState.Idle -> idleLabel
        is VetoSubmitState.Pending -> state.label
        is VetoSubmitState.Success -> state.buttonLabel
        is VetoSubmitState.Error -> state.retryLabel
    }

    val liveAnnouncement = when (state) {
        VetoSubmitState.Idle -> ""
        is VetoSubmitState.Pending -> ""
        is VetoSubmitState.Success -> state.announcement
        is VetoSubmitState.Error -> state.message
    }

    val widthMod = if (fixedWidth != null) {
        Modifier.width(fixedWidth)
    } else {
        Modifier.fillMaxWidth()
    }

    Column(modifier = modifier.then(widthMod)) {
        val shape = RoundedCornerShape(26.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = widthMod
                .heightIn(min = 50.dp)
                .clip(shape)
                .background(bgColor)
                .then(
                    if (isFocused) {
                        Modifier.border(2.5.dp, VetoColors.OrangeAccent, shape)
                    } else {
                        Modifier
                    }
                )
                .onFocusChanged { isFocused = it.isFocused }
                .focusable(enabled = canClick)
                .onPreviewKeyEvent { ev ->
                    if (canClick && ev.type == KeyEventType.KeyDown &&
                        (ev.key == Key.Enter || ev.key == Key.Spacebar || ev.key == Key.NumPadEnter)
                    ) {
                        trySubmit()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    enabled = canClick,
                    role = Role.Button,
                    onClick = ::trySubmit,
                )
                .semantics {
                    if (isPending) {
                        liveRegion = LiveRegionMode.Polite
                    }
                    stateDescription = when (state) {
                        VetoSubmitState.Idle -> "Ready"
                        is VetoSubmitState.Pending -> "Pending: ${state.label}"
                        is VetoSubmitState.Success -> "Completed: ${state.announcement}"
                        is VetoSubmitState.Error -> "Failed: ${state.message}"
                    }
                }
                .padding(horizontal = 16.dp, vertical = 13.dp)
                .testTag(buttonTestTag),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                when (state) {
                    is VetoSubmitState.Pending -> {
                        if (reducedMotion) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, Color.White, CircleShape)
                                    .testTag("${buttonTestTag}_spinner"),
                            )
                        } else {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("${buttonTestTag}_spinner"),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    is VetoSubmitState.Success -> {
                        Icon(
                            imageVector = VetoIcons.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    is VetoSubmitState.Error -> {
                        Icon(
                            imageVector = VetoIcons.RefreshSync,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    VetoSubmitState.Idle -> Unit
                }
                Text(
                    text = displayedLabel,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // High-contrast WCAG AA live-region announcement for completion or error (no hover required)
        if (liveAnnouncement.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val (bannerBg, bannerFg) = when {
                isError -> VetoColors.DangerSoftBg to VetoColors.DangerInkAA
                isSuccess -> VetoColors.SuccessSoftBg to VetoColors.SuccessInkAA
                else -> VetoColors.SoftChipBg to VetoColors.InkMuted
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bannerBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(statusTestTag),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(bannerFg),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = liveAnnouncement,
                    color = bannerFg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ============================================================================================
// 2. Persimmon-to-Sage 0.6s Morphing Button (Standard Button -> Small Circle with Checkmark)
// ============================================================================================

/**
 * Morphing button transitioning from a standard button into a compact 48dp circle with a white
 * checkmark on click, using Veto's Persimmon Orange -> Sage Green transition over 600ms (`0.6s`).
 * Animates width, height, corner radius, background color, and smooth content swap.
 */
@Composable
fun VetoMorphingActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    resetAfterMs: Long = 2_100L,
    completedAnnouncement: String = "Completed",
    testTagName: String = "veto_morph_button",
) {
    val reducedMotion = LocalReducedMotion.current
    val durationMs = if (reducedMotion) 0 else 600
    var morphed by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    val clickGuard = remember { AtomicBoolean(false) }

    LaunchedEffect(morphed) {
        if (morphed && resetAfterMs > 0L) {
            delay(resetAfterMs)
            morphed = false
            clickGuard.set(false)
        } else if (!morphed) {
            clickGuard.set(false)
        }
    }

    fun triggerMorph() {
        if (!enabled || morphed) return
        if (!clickGuard.compareAndSet(false, true)) return
        morphed = true
        onClick()
    }

    val morphSpecDp = tween<Dp>(durationMillis = durationMs, easing = FastOutSlowInEasing)
    val morphSpecColor = tween<Color>(durationMillis = durationMs, easing = FastOutSlowInEasing)

    val containerColor by animateColorAsState(
        targetValue = if (morphed) VetoColors.MorphSuccess else VetoColors.MorphStart,
        animationSpec = morphSpecColor,
        label = "morphColor",
    )
    val height by animateDpAsState(
        targetValue = if (morphed) 48.dp else 54.dp,
        animationSpec = morphSpecDp,
        label = "morphHeight",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (morphed) 24.dp else 16.dp,
        animationSpec = morphSpecDp,
        label = "morphRadius",
    )

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp),
    ) {
        val fullWidth = maxWidth.coerceAtLeast(48.dp)
        val animatedWidth by animateDpAsState(
            targetValue = if (morphed) 48.dp else fullWidth,
            animationSpec = morphSpecDp,
            label = "morphWidth",
        )
        val shape = RoundedCornerShape(cornerRadius)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(animatedWidth)
                .height(height)
                .shadow(
                    elevation = if (morphed) 6.dp else 3.dp,
                    shape = shape,
                    ambientColor = containerColor.copy(alpha = 0.28f),
                    spotColor = containerColor.copy(alpha = 0.25f),
                )
                .clip(shape)
                .background(if (enabled || morphed) containerColor else VetoColors.DisabledButtonBg)
                .then(
                    if (isFocused) Modifier.border(2.5.dp, VetoColors.OrangeAccent, shape) else Modifier
                )
                .onFocusChanged { isFocused = it.isFocused }
                .focusable(enabled = enabled && !morphed)
                .onPreviewKeyEvent { ev ->
                    if (enabled && !morphed && ev.type == KeyEventType.KeyDown &&
                        (ev.key == Key.Enter || ev.key == Key.Spacebar || ev.key == Key.NumPadEnter)
                    ) {
                        triggerMorph()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    enabled = enabled && !morphed,
                    role = Role.Button,
                    onClick = ::triggerMorph,
                )
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = if (morphed) completedAnnouncement else label
                    contentDescription = if (morphed) completedAnnouncement else label
                }
                .testTag(testTagName),
        ) {
            AnimatedContent(
                targetState = morphed,
                transitionSpec = {
                    val swapMs = if (reducedMotion) 0 else 260
                    (fadeIn(tween(swapMs, delayMillis = if (reducedMotion) 0 else 120)) +
                        scaleIn(initialScale = 0.72f, animationSpec = tween(swapMs)))
                        .togetherWith(
                            fadeOut(tween(if (reducedMotion) 0 else 180)) +
                                scaleOut(targetScale = 0.78f, animationSpec = tween(if (reducedMotion) 0 else 180))
                        )
                },
                label = "morphContentSwap",
            ) { isDone ->
                if (isDone) {
                    Icon(
                        imageVector = VetoIcons.Check,
                        contentDescription = completedAnnouncement,
                        tint = Color.White,
                        modifier = Modifier
                            .size(22.dp)
                            .testTag("${testTagName}_check"),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        if (leadingIcon != null) {
                            Icon(
                                imageVector = leadingIcon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================================
// 3. Three-Concentric-Ring Radial Gauge Chart for Daily Runway (Persimmon / Amber / Sage)
// ============================================================================================

/**
 * Radial gauge chart with 3 concentric rings in Veto's warm minimalist palette
 * (Persimmon Orange, Warm Amber, Sage Green) over subtle warm porcelain tracks,
 * rounded stroke caps, smooth ease-out fill animation, average score in the center,
 * and a clear side legend with tactile percentage chips.
 */
@Composable
fun DailyRunwayConcentricGauge(
    metrics: DailyRunwayMetrics,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    var revealed by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        revealed = true
    }

    val animDuration = if (reducedMotion) 0 else 900
    val animSpec = tween<Float>(durationMillis = animDuration, easing = LinearOutSlowInEasing)

    val outerFill by animateFloatAsState(
        targetValue = if (revealed) metrics.budgetRemainingFraction.coerceIn(0f, 1f) else 0f,
        animationSpec = animSpec,
        label = "runwayOuterOrange",
    )
    val middleFill by animateFloatAsState(
        targetValue = if (revealed) metrics.vaultLiquidityFraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 1020, easing = LinearOutSlowInEasing),
        label = "runwayMiddleAmber",
    )
    val innerFill by animateFloatAsState(
        targetValue = if (revealed) metrics.safetyScoreFraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 1140, easing = LinearOutSlowInEasing),
        label = "runwayInnerSage",
    )

    val avgScore = metrics.averageScorePercent
    val displayedAvgScore by animateIntAsState(
        targetValue = if (revealed) avgScore else 0,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 900, easing = LinearOutSlowInEasing),
        label = "runwayAvgScore",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Daily Runway average score $avgScore percent. " +
                    "Budget left ${metrics.budgetRemainingPercent} percent, " +
                    "Vault reserve ${metrics.vaultLiquidityPercent} percent, " +
                    "Safety score ${metrics.safetyScorePercent} percent."
            }
            .testTag("daily_runway_concentric_gauge"),
    ) {
        val compact = maxWidth < 290.dp
        val gaugeSize = if (compact) 118.dp else 138.dp

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(gaugeSize),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = if (compact) 7.5.dp.toPx() else 9.dp.toPx()
                    val ringGapPx = if (compact) 3.5.dp.toPx() else 4.5.dp.toPx()
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // Subtle warm porcelain ambient core behind rings
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(VetoColors.OrangeDiscTint, Color.Transparent),
                            center = center,
                            radius = size.minDimension * 0.48f,
                        ),
                        radius = size.minDimension * 0.48f,
                        center = center,
                    )

                    val radii = listOf(
                        size.minDimension / 2f - strokePx / 2f,
                        size.minDimension / 2f - strokePx * 1.5f - ringGapPx,
                        size.minDimension / 2f - strokePx * 2.5f - ringGapPx * 2f,
                    )
                    val fills = listOf(outerFill, middleFill, innerFill)
                    val ringBrushes = listOf(
                        Brush.sweepGradient(
                            0.0f to VetoColors.OrangeAccent,
                            0.45f to VetoColors.OrangeBright,
                            0.85f to VetoColors.OrangeDeep,
                            1.0f to VetoColors.OrangeAccent,
                            center = center,
                        ),
                        Brush.sweepGradient(
                            0.0f to VetoColors.RingAmber,
                            0.45f to VetoColors.WarmAmberLight,
                            0.85f to VetoColors.InStockText,
                            1.0f to VetoColors.RingAmber,
                            center = center,
                        ),
                        Brush.sweepGradient(
                            0.0f to VetoColors.RingSage,
                            0.45f to VetoColors.ProgressGreenEnd,
                            0.85f to VetoColors.SuccessInkAA,
                            1.0f to VetoColors.RingSage,
                            center = center,
                        ),
                    )
                    val glowColors = listOf(
                        VetoColors.RingOrange.copy(alpha = 0.18f),
                        VetoColors.RingAmber.copy(alpha = 0.14f),
                        VetoColors.RingSage.copy(alpha = 0.14f),
                    )

                    // Rotate -90 deg so sweepGradient 0.0f aligns seamlessly with 12 o'clock arc origin
                    rotate(degrees = -90f, pivot = center) {
                        for (i in 0..2) {
                            val r = radii[i].coerceAtLeast(4f)
                            val topLeft = Offset(center.x - r, center.y - r)
                            val arcSize = Size(r * 2f, r * 2f)

                            // Warm porcelain background track
                            drawCircle(
                                color = VetoColors.RingTrack,
                                radius = r,
                                center = center,
                                style = Stroke(width = strokePx),
                            )

                            // Rounded-cap ease-out filled ring with soft warm halo
                            val sweep = (360f * fills[i]).coerceAtLeast(0f)
                            if (sweep > 0.5f) {
                                drawArc(
                                    color = glowColors[i],
                                    startAngle = 0f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx + 3.5.dp.toPx(), cap = StrokeCap.Round),
                                )
                                drawArc(
                                    brush = ringBrushes[i],
                                    startAngle = 0f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$displayedAvgScore",
                        fontSize = if (compact) 19.sp else 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.InkPrimary,
                        style = VetoText.DisplayAmount.copy(fontFeatureSettings = VetoText.Tabular),
                        maxLines = 1,
                        modifier = Modifier.testTag("daily_runway_avg_score"),
                    )
                    Text(
                        text = "score",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Side legend with crisp warm tint pills
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                RunwayLegendRow(
                    dotColor = VetoColors.RingOrange,
                    pillBg = VetoColors.AlertTintBg,
                    label = "Budget Left",
                    percent = metrics.budgetRemainingPercent,
                )
                RunwayLegendRow(
                    dotColor = VetoColors.RingAmber,
                    pillBg = VetoColors.InStockBg,
                    label = "Vault Reserve",
                    percent = metrics.vaultLiquidityPercent,
                )
                RunwayLegendRow(
                    dotColor = VetoColors.RingSage,
                    pillBg = VetoColors.SuccessSoftBg,
                    label = "Safety Score",
                    percent = metrics.safetyScorePercent,
                )
            }
        }
    }
}

@Composable
private fun RunwayLegendRow(
    dotColor: Color,
    pillBg: Color,
    label: String,
    percent: Int,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = VetoColors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                text = "$percent%",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = VetoColors.InkPrimary,
                style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                maxLines = 1,
            )
        }
    }
}

// ============================================================================================
// 4. Multi-Step Animated Settlement Progress Card (shown after Approve)
// ============================================================================================

@Composable
fun ApprovalMultiStepProgressCard(
    progress: ApprovalProgressState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val steps = ApprovalStep.entries
    val completed = progress.isComplete
    val hasError = progress.failedMessage != null

    val borderCol by animateColorAsState(
        targetValue = when {
            hasError -> VetoColors.DangerRed.copy(alpha = 0.35f)
            completed -> VetoColors.SuccessGreen.copy(alpha = 0.38f)
            else -> VetoColors.AlertBorder
        },
        animationSpec = tween(if (reducedMotion) 0 else 300),
        label = "approvalBorder",
    )

    VetoCardSurface(
        cornerRadius = 26.dp,
        containerColor = VetoColors.CardSurface,
        borderColor = borderCol,
        elevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(if (reducedMotion) 0 else 220))
            .testTag("approval_multistep_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                ) {
                    PulsingLiveDot(
                        color = when {
                            hasError -> VetoColors.DangerRed
                            completed -> VetoColors.SuccessGreen
                            else -> VetoColors.OrangeAccent
                        },
                        active = !completed && !hasError,
                        size = 7.dp,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = when {
                            hasError -> "Approval Interrupted"
                            completed -> "Payment Settled"
                            else -> "Settling Payment…"
                        },
                        style = VetoText.CardTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("approval_multistep_title"),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${progress.amount.format()} USDC",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (completed) VetoColors.SuccessGreen else VetoColors.InkPrimary,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    CircleIconActionButton(
                        icon = VetoIcons.CancelCircle,
                        contentDescription = "Dismiss settlement progress",
                        onClick = onDismiss,
                        size = 28.dp,
                        iconSize = 15.dp,
                        containerColor = VetoColors.SoftChipBg,
                        iconTint = VetoColors.InkMuted,
                        elevation = 0.dp,
                        modifier = Modifier.testTag("approval_multistep_dismiss"),
                    )
                }
            }

            Spacer(Modifier.height(3.dp))
            Text(
                text = "${progress.agentName} → ${progress.host}",
                style = VetoText.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(14.dp))

            // 4-Step Animated Progress Rail
            val clampedStepIndex = progress.currentStepIndex.coerceIn(0, steps.size)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                steps.forEachIndexed { idx, step ->
                    val isDone = clampedStepIndex > idx
                    val isFailedStep = hasError && clampedStepIndex.coerceAtMost(steps.lastIndex) == idx
                    val isActive = !hasError && clampedStepIndex == idx

                    val nodeBg by animateColorAsState(
                        targetValue = when {
                            isFailedStep -> VetoColors.DangerInkAA
                            isDone -> VetoColors.SuccessGreen
                            isActive -> VetoColors.OrangeAccent
                            else -> VetoColors.TrackGray
                        },
                        animationSpec = tween(if (reducedMotion) 0 else 280),
                        label = "stepNodeBg_$idx",
                    )

                    val nodeScale by animateFloatAsState(
                        targetValue = if (isActive && !reducedMotion) 1.12f else 1f,
                        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMediumLow),
                        label = "stepNodeScale_$idx",
                    )

                    val nodeIconState = when {
                        isFailedStep -> 2
                        isDone -> 1
                        else -> 0
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer {
                                scaleX = nodeScale
                                scaleY = nodeScale
                            }
                            .clip(CircleShape)
                            .background(nodeBg)
                            .testTag("approval_step_node_$idx"),
                    ) {
                        AnimatedContent(
                            targetState = nodeIconState,
                            transitionSpec = {
                                fadeIn(tween(if (reducedMotion) 0 else 200)) togetherWith
                                    fadeOut(tween(if (reducedMotion) 0 else 150))
                            },
                            label = "stepIcon_$idx",
                        ) { stateCode ->
                            when (stateCode) {
                                1 -> Icon(
                                    imageVector = VetoIcons.Check,
                                    contentDescription = "${step.shortLabel} done",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                2 -> Icon(
                                    imageVector = VetoIcons.CancelCircle,
                                    contentDescription = "${step.shortLabel} failed",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                else -> Text(
                                    text = "${idx + 1}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isActive) Color.White else VetoColors.InkMuted,
                                )
                            }
                        }
                    }

                    if (idx < steps.lastIndex) {
                        val lineFill by animateFloatAsState(
                            targetValue = when {
                                clampedStepIndex > idx -> 1f
                                !hasError && clampedStepIndex == idx -> 0.45f
                                else -> 0f
                            },
                            animationSpec = tween(
                                durationMillis = if (reducedMotion) 0 else 360,
                                easing = FastOutSlowInEasing,
                            ),
                            label = "stepConnector_$idx",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(VetoColors.TrackGray),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(lineFill)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            hasError && clampedStepIndex == idx + 1 -> VetoColors.DangerInkAA
                                            clampedStepIndex > idx -> VetoColors.SuccessGreen
                                            else -> VetoColors.OrangeAccent
                                        }
                                    ),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(7.dp))

            // Step Labels Row
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                steps.forEachIndexed { idx, step ->
                    val isFailedStep = hasError && clampedStepIndex.coerceAtMost(steps.lastIndex) == idx
                    val highlighted = clampedStepIndex >= idx
                    Text(
                        text = step.shortLabel,
                        fontSize = 10.5.sp,
                        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isFailedStep -> VetoColors.DangerInkAA
                            clampedStepIndex > idx -> VetoColors.SuccessInkAA
                            !hasError && clampedStepIndex == idx -> VetoColors.OrangeAccent
                            else -> VetoColors.InkSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = when (idx) {
                            0 -> TextAlign.Start
                            steps.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val footerText = when {
                hasError -> progress.failedMessage.orEmpty()
                completed -> buildString {
                    append("Settled in ${progress.finalityMs} ms")
                    progress.txHash?.takeIf { it.isNotBlank() }?.let {
                        append(" · ${ArcConfig.shortenAddress(it, 6, 4)}")
                    }
                }
                else -> steps.getOrElse(progress.currentStepIndex) { steps.last() }.detail
            }

            val context = LocalContext.current
            val validTxHash = progress.txHash?.takeIf { it.startsWith("0x") && it.length >= 18 }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            hasError -> VetoColors.DangerSoftBg
                            completed -> VetoColors.SuccessSoftBg
                            else -> VetoColors.SoftChipBg
                        }
                    )
                    .then(
                        if (completed && validTxHash != null && validTxHash.length >= 64) {
                            Modifier.clickable {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, ArcConfig.txUrl(validTxHash).toUri()).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 11.dp, vertical = 7.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("approval_multistep_status"),
            ) {
                Text(
                    text = footerText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = when {
                        hasError -> VetoColors.DangerInkAA
                        completed -> VetoColors.SuccessInkAA
                        else -> VetoColors.InkMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (completed && validTxHash != null && validTxHash.length >= 64) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(VetoColors.CardSurface)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "ArcScan",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.OrangeAccent,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(3.dp))
                        Icon(
                            imageVector = VetoIcons.ArrowUpRight,
                            contentDescription = "Open transaction on ArcScan",
                            tint = VetoColors.OrangeAccent,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================================
// 5. Activity Calendar Dot Grid (28-day History showing how much & when)
// ============================================================================================

/**
 * Interactive 28-day Activity Calendar Dot Grid showing daily spend intensity and call counts.
 * Tapping or keyboard-selecting any date updates the always-visible summary strip below the grid.
 */
@Composable
fun ActivityCalendarDotGridCard(
    days: List<DailySpendDay>,
    modifier: Modifier = Modifier,
    title: String = "Spend Calendar",
    subtitle: String = "28-day activity dot grid",
    testTagPrefix: String = "calendar_grid",
) {
    if (days.isEmpty()) return
    val reducedMotion = LocalReducedMotion.current
    var selectedKey by remember(days.lastOrNull()?.dayKey) {
        mutableStateOf(days.lastOrNull { it.isToday }?.dayKey ?: days.last().dayKey)
    }
    val selectedDay = days.firstOrNull { it.dayKey == selectedKey } ?: days.last()
    val maxMicro = (days.maxOfOrNull { it.spent.micro } ?: 1L).coerceAtLeast(1L)
    val periodTotal = remember(days) { days.fold(Usdc.ZERO) { acc, d -> acc + d.spent } }
    val weeks = remember(days) { days.chunked(7) }

    VetoCardSurface(
        cornerRadius = 26.dp,
        elevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = VetoText.CardTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = VetoText.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(VetoColors.SoftChipBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = VetoIcons.Calendar,
                        contentDescription = null,
                        tint = VetoColors.OrangeAccent,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = periodTotal.format(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VetoColors.InkPrimary,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Weekday column labels aligned with the last week's weekdays
            val headerLabels = remember(weeks) {
                weeks.firstOrNull()?.map { it.weekdayShort.take(1) } ?: listOf("M", "T", "W", "T", "F", "S", "S")
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            ) {
                headerLabels.forEach { ch ->
                    Text(
                        text = ch,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VetoColors.InkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // 4x7 Calendar Dot Grid (with arrow-key & Enter/Space keyboard access and aligned trailing rows)
            val dayIndexByKey = remember(days) {
                days.withIndex().associate { (i, d) -> d.dayKey to i }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                weeks.forEach { week ->
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        week.forEach { day ->
                            val isSelected = day.dayKey == selectedDay.dayKey
                            val intensityColor = dotIntensityColor(day.spent.micro, maxMicro)
                            val isLightDot = intensityColor == VetoColors.HeatDot0 || intensityColor == VetoColors.HeatDot1
                            val dotSize by animateDpAsState(
                                targetValue = when {
                                    isSelected -> 20.dp
                                    day.spent.micro == 0L -> 12.dp
                                    else -> 16.dp
                                },
                                animationSpec = if (reducedMotion) {
                                    tween(0)
                                } else {
                                    spring(stiffness = Spring.StiffnessMediumLow)
                                },
                                label = "calDotSize_${day.dayKey}",
                            )
                            var cellFocused by remember { mutableStateOf(false) }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        when {
                                            cellFocused -> Modifier.border(2.dp, VetoColors.OrangeAccent, RoundedCornerShape(10.dp))
                                            isSelected -> Modifier.background(VetoColors.AlertTintBg)
                                            else -> Modifier
                                        }
                                    )
                                    .onFocusChanged { cellFocused = it.isFocused }
                                    .focusable()
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        val curIdx = dayIndexByKey[selectedDay.dayKey] ?: days.lastIndex
                                        when (ev.key) {
                                            Key.Enter, Key.Spacebar, Key.NumPadEnter -> {
                                                selectedKey = day.dayKey
                                                true
                                            }
                                            Key.DirectionLeft -> {
                                                selectedKey = days[(curIdx - 1).coerceAtLeast(0)].dayKey
                                                true
                                            }
                                            Key.DirectionRight -> {
                                                selectedKey = days[(curIdx + 1).coerceAtMost(days.lastIndex)].dayKey
                                                true
                                            }
                                            Key.DirectionUp -> {
                                                selectedKey = days[(curIdx - 7).coerceAtLeast(0)].dayKey
                                                true
                                            }
                                            Key.DirectionDown -> {
                                                selectedKey = days[(curIdx + 7).coerceAtMost(days.lastIndex)].dayKey
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                    ) { selectedKey = day.dayKey }
                                    .semantics {
                                        this.selected = isSelected
                                        contentDescription =
                                            "${day.weekdayShort} ${day.monthShort} ${day.dayOfMonth}: ${day.spent.format()} USDC, ${day.calls} calls"
                                    }
                                    .testTag("${testTagPrefix}_day_${day.dayKey}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(dotSize)
                                        .clip(CircleShape)
                                        .background(intensityColor)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.dp, VetoColors.InkPrimary, CircleShape)
                                            } else if (day.isToday) {
                                                Modifier.border(1.5.dp, VetoColors.OrangeAccent, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        ),
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(if (isLightDot) VetoColors.InkPrimary else Color.White),
                                        )
                                    }
                                }
                            }
                        }
                        if (week.size < 7) {
                            repeat(7 - week.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Always-visible Selected Day Detail Strip (essential info available without hover)
            AnimatedContent(
                targetState = selectedDay,
                transitionSpec = {
                    val ms = if (reducedMotion) 0 else 180
                    fadeIn(tween(ms)) togetherWith fadeOut(tween(ms))
                },
                label = "calendarSelectedDetail",
            ) { day ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(VetoColors.SoftChipBg)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("${testTagPrefix}_selected_summary"),
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (day.isToday) {
                                "Today · ${day.monthShort} ${day.dayOfMonth}"
                            } else {
                                "${day.weekdayShort}, ${day.monthShort} ${day.dayOfMonth}"
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VetoColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${day.calls} payment${if (day.calls == 1) "" else "s"} · ${day.topHost}",
                            style = VetoText.Micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "${day.spent.format()} USDC",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (day.spent.micro > 0L) VetoColors.OrangeAccent else VetoColors.InkSecondary,
                        style = VetoText.BodyMedium.copy(fontFeatureSettings = VetoText.Tabular),
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(9.dp))

            // Intensity legend
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Less", style = VetoText.Micro)
                Spacer(Modifier.width(6.dp))
                listOf(
                    VetoColors.HeatDot0,
                    VetoColors.HeatDot1,
                    VetoColors.HeatDot2,
                    VetoColors.HeatDot3,
                    VetoColors.HeatDot4,
                ).forEach { col ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(col),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text("More", style = VetoText.Micro)
            }
        }
    }
}

private fun dotIntensityColor(micro: Long, maxMicro: Long): Color {
    if (micro <= 0L) return VetoColors.HeatDot0
    val ratio = (micro.toFloat() / maxMicro.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    return when {
        ratio < 0.25f -> VetoColors.HeatDot1
        ratio < 0.55f -> VetoColors.HeatDot2
        ratio < 0.85f -> VetoColors.HeatDot3
        else -> VetoColors.HeatDot4
    }
}

// ============================================================================================
// 6. Interactive 5-Stop Horizontal Guardrail Posture Slider (Frozen .. High Flow)
// ============================================================================================

/**
 * Pure helper converting normalized slider position (0f..1f) into one of the 5 Guardrail stops:
 * 0 = Frozen, 1 = Strict, 2 = Balanced, 3 = Autonomous, 4 = High Flow.
 */
internal fun progressToGuardrailStop(progress: Float): Int =
    (progress.coerceIn(0f, 1f) * 4f).roundToInt().coerceIn(0, 4)

internal fun guardrailStopToTier(stop: Int): GuardrailTier? = when (stop) {
    1 -> GuardrailTier.STRICT
    2 -> GuardrailTier.BALANCED
    3 -> GuardrailTier.AUTONOMOUS
    4 -> GuardrailTier.HIGH_FLOW
    else -> null
}

/**
 * Smooth draggable & tappable 5-stop horizontal slider synced directly with the 270° radial dial
 * so users can effortlessly slide between Frozen, Strict, Balanced, Autonomous, and High Flow.
 */
@Composable
fun GuardrailPostureSlider(
    currentStop: Int,
    onSelectStop: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stops = listOf("Frozen", "Strict", "Balanced", "Auto", "Max")

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(currentStop / 4f) }
    var lastHapticStop by remember { mutableIntStateOf(currentStop) }
    var sliderFocused by remember { mutableStateOf(false) }

    val latestCurrentStop by rememberUpdatedState(currentStop)
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)

    LaunchedEffect(currentStop) {
        if (!isDragging) {
            dragFraction = (currentStop.coerceIn(0, 4)) / 4f
            lastHapticStop = currentStop
        }
    }

    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else (currentStop.coerceIn(0, 4)) / 4f,
        animationSpec = if (reducedMotion || isDragging) {
            tween(0)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        },
        label = "postureSliderFrac",
    )
    val visualFraction = if (isDragging) dragFraction else animatedFraction
    val activeStop = progressToGuardrailStop(visualFraction)
    val accentColor by animateColorAsState(
        targetValue = if (activeStop == 0) VetoColors.FrozenAccent else VetoColors.OrangeAccent,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "postureSliderColor",
    )

    val density = LocalDensity.current
    val thumbDp = 28.dp
    val thumbPx = with(density) { thumbDp.toPx() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (sliderFocused) {
                    Modifier.border(2.dp, VetoColors.OrangeAccent, RoundedCornerShape(14.dp)).padding(4.dp)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { sliderFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> {
                        val target = (latestCurrentStop - 1).coerceIn(0, 4)
                        if (target != latestCurrentStop) {
                            triggerHardHaptic(ctx)
                            latestOnSelectStop(target)
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        val target = (latestCurrentStop + 1).coerceIn(0, 4)
                        if (target != latestCurrentStop) {
                            triggerHardHaptic(ctx)
                            latestOnSelectStop(target)
                        }
                        true
                    }
                    else -> false
                }
            }
            .semantics {
                stateDescription = stops.getOrElse(activeStop) { "Balanced" }
            }
            .testTag("rules_posture_slider"),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(isRtl) {
                    detectTapGestures { pos ->
                        val usable = (trackWidthPx - thumbPx).coerceAtLeast(1f)
                        val rawX = if (isRtl) trackWidthPx - pos.x else pos.x
                        val frac = ((rawX - thumbPx / 2f) / usable).coerceIn(0f, 1f)
                        val nextStop = progressToGuardrailStop(frac)
                        triggerHardHaptic(ctx)
                        latestOnSelectStop(nextStop)
                    }
                }
                .pointerInput(isRtl) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val usable = (trackWidthPx - thumbPx).coerceAtLeast(1f)
                            val rawX = if (isRtl) trackWidthPx - startOffset.x else startOffset.x
                            dragFraction = ((rawX - thumbPx / 2f) / usable).coerceIn(0f, 1f)
                            lastHapticStop = progressToGuardrailStop(dragFraction)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val usable = (trackWidthPx - thumbPx).coerceAtLeast(1f)
                            val signedDelta = if (isRtl) -dragAmount else dragAmount
                            dragFraction = (dragFraction + signedDelta / usable).coerceIn(0f, 1f)
                            val hovered = progressToGuardrailStop(dragFraction)
                            if (hovered != lastHapticStop) {
                                lastHapticStop = hovered
                                triggerTickHaptic(ctx)
                            }
                        },
                        onDragEnd = {
                            val snapped = progressToGuardrailStop(dragFraction)
                            isDragging = false
                            dragFraction = snapped / 4f
                            triggerHardHaptic(ctx)
                            latestOnSelectStop(snapped)
                        },
                        onDragCancel = {
                            isDragging = false
                            dragFraction = latestCurrentStop / 4f
                        },
                    )
                },
        ) {
            // Background track + filled rail + 5 stop notches
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbDp / 2)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(VetoColors.TrackGray),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(visualFraction.coerceIn(0.02f, 1f))
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }

            // 5 stop markers
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbDp / 2 - 3.dp),
            ) {
                repeat(5) { i ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (i <= activeStop) Color.White.copy(alpha = 0.85f) else VetoColors.InkSubtle),
                    )
                }
            }

            // Draggable tactile thumb
            val travelPx = (trackWidthPx - thumbPx).coerceAtLeast(0f)
            val thumbOffsetPx = (visualFraction * travelPx).roundToInt()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx, 0) }
                    .size(thumbDp)
                    .shadow(
                        elevation = if (isDragging) 8.dp else 4.dp,
                        shape = CircleShape,
                        ambientColor = accentColor.copy(alpha = 0.35f),
                    )
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(2.5.dp, accentColor, CircleShape)
                    .testTag("rules_posture_slider_thumb"),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
        }

        Spacer(Modifier.height(2.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            stops.forEachIndexed { idx, label ->
                val isSel = idx == activeStop
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isSel && idx == 0 -> VetoColors.FrozenAccent
                        isSel -> VetoColors.InkPrimary
                        else -> VetoColors.InkSecondary
                    },
                    textAlign = when (idx) {
                        0 -> TextAlign.Start
                        stops.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            triggerHardHaptic(ctx)
                            onSelectStop(idx)
                        }
                        .padding(vertical = 2.dp)
                        .testTag("rules_slider_stop_$idx"),
                )
            }
        }
    }
}
