package io.arc.agentguard.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.arc.agentguard.core.Usdc
import kotlin.math.roundToInt

/** Hard "clunk" haptic for the kill switch; falls back to a long buzz on old devices. */
fun hardHaptic(ctx: Context) {
    val v = if (Build.VERSION.SDK_INT >= 31)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
    else v.vibrate(VibrationEffect.createOneShot(60, 255))
}

fun tickHaptic(ctx: Context) {
    val v = if (Build.VERSION.SDK_INT >= 31)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
}

/** Dot-matrix bar chart: each column is a stack of round dots, lit from the bottom. */
@Composable
fun DotMatrixChart(
    values: List<Usdc>,
    modifier: Modifier = Modifier,
    rows: Int = 6,
    lit: Color = Ink.Kill,
    dim: Color = Color(0xFF2A2A2A),
) {
    val max = (values.maxOfOrNull { it.micro } ?: 1L).coerceAtLeast(1L)
    Canvas(modifier.fillMaxWidth().height(56.dp)) {
        if (values.isEmpty()) return@Canvas
        val colW = size.width / values.size
        val rowH = size.height / rows
        val r = minOf(colW, rowH) * 0.32f
        values.forEachIndexed { i, v ->
            val on = ((v.micro.toFloat() / max) * rows).roundToInt().coerceIn(if (v.micro > 0) 1 else 0, rows)
            for (row in 0 until rows) {
                drawCircle(
                    color = if (row < on) lit else dim, radius = r,
                    center = Offset(colW * i + colW / 2, size.height - rowH * row - rowH / 2),
                )
            }
        }
    }
}

/** Circular budget ring: spent / daily budget. */
@Composable
fun BudgetRing(fraction: Float, size: Dp = 64.dp, color: Color = Ink.Live, label: String? = null) {
    val c = if (fraction > 0.85f) Ink.Kill else color
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = 7.dp.toPx()
            val inset = s / 2
            val arc = Size(this.size.width - s, this.size.height - s)
            drawArc(Color(0x22888888), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(s))
            drawArc(c, -90f, 360f * fraction, false, Offset(inset, inset), arc, style = Stroke(s, cap = StrokeCap.Round))
        }
        Text(label ?: "${(fraction * 100).roundToInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Mono)
    }
}

/**
 * Vertical physical-style toggle. Drag the thumb to the bottom to trigger [onTrip].
 * Fires a tick midway and a heavy click on trip. When [tripped] it stays down and reads FROZEN.
 */
@Composable
fun KillSwitch(tripped: Boolean, onTrip: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val trackH = 112.dp
    val thumb = 48.dp
    val travel = with(density) { (trackH - thumb - 8.dp).toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    var ticked by remember { mutableStateOf(false) }
    val y = if (tripped) travel else drag

    Box(
        modifier.size(width = 56.dp, height = trackH)
            .clip(RoundedCornerShape(28.dp))
            .background(if (tripped) Ink.Frozen.copy(alpha = .25f) else Color(0xFF1E1E1E)),
    ) {
        Box(
            Modifier.padding(4.dp)
                .offset { IntOffset(0, y.roundToInt()) }
                .size(thumb).clip(CircleShape)
                .background(if (tripped) Ink.Frozen else Ink.Kill)
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = !tripped,
                    state = rememberDraggableState { d ->
                        drag = (drag + d).coerceIn(0f, travel)
                        if (!ticked && drag > travel * .5f) { ticked = true; tickHaptic(ctx) }
                    },
                    onDragStopped = {
                        if (drag > travel * .9f) { hardHaptic(ctx); onTrip() }
                        drag = 0f; ticked = false
                    },
                ),
            contentAlignment = Alignment.Center,
        ) { Text("⏻", fontSize = 18.sp, color = Color.White) }
    }
}

/** Horizontal swipe-to-confirm (used for Approve). */
@Composable
fun SwipeToApprove(label: String, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var x by remember { mutableFloatStateOf(0f) }
    val thumb = with(density) { 44.dp.toPx() }
    val travel = (width - thumb - with(density) { 8.dp.toPx() }).coerceAtLeast(1f)

    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).background(Ink.Live.copy(alpha = .18f))
            .onSizeChanged { width = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, Modifier.fillMaxWidth(), fontFamily = Mono, fontSize = 12.sp, color = Ink.Live,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Box(
            Modifier.offset { IntOffset((x + 4.dp.toPx()).roundToInt(), 0) }.size(44.dp).clip(CircleShape).background(Ink.Live)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> x = (x + d).coerceIn(0f, travel) },
                    onDragStopped = { if (x > travel * .85f) { hardHaptic(ctx); onConfirm() }; x = 0f },
                ),
            contentAlignment = Alignment.Center,
        ) { Text("→", color = Color.Black, fontSize = 18.sp) }
    }
}
