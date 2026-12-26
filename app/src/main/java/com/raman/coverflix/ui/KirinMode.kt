package com.raman.coverflix.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

val KirinBlue = Color(0xFF2196FF)
private val Ice = Color(0xFFD6F3FF)
private val Deep = Color(0xFF0A3FA8)

/** The hidden blue theme: hold the mascot at the bottom of Settings for 2 seconds. */
object KirinMode {
    var on by mutableStateOf(false)
        private set
    /** True while the lightning is on screen. */
    var striking by mutableStateOf(false)
        private set
    internal var origin = Offset.Zero
    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("kirin_mode", Context.MODE_PRIVATE)
        on = prefs?.getBoolean("on", false) == true
    }

    internal fun strike() {
        striking = true
    }

    internal fun flip() {
        on = !on
        prefs?.edit()?.putBoolean("on", on)?.apply()
    }

    internal fun done() {
        striking = false
    }

    /** Turns the red artwork (logo, mascot) blue by trading its red and blue channels. */
    val artFilter: ColorFilter?
        get() = if (!on) null else ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 1f, 0f, 0f,
                    0.45f, 0.75f, 0f, 0f, 0f,
                    1f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
}

/** Two seconds of holding, without scrolling away, calls down the lightning. */
fun Modifier.kirinHold(): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    onGloballyPositioned { KirinMode.origin = it.boundsInRoot().center }
        .pointerInput(Unit) {
            detectTapGestures(onPress = {
                // Null means the finger was still down when the time ran out.
                if (withTimeoutOrNull(2_000) { tryAwaitRelease() } == null && !KirinMode.striking) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    KirinMode.strike()
                }
            })
        }
}

/** Sits above the whole app; draws nothing and costs nothing unless a strike is running. It never takes touches. */
@Composable
fun KirinStrikeOverlay() {
    if (!KirinMode.striking) return
    val summoning = remember { !KirinMode.on }
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val total = if (summoning) 3_600 else 1_300
        // The colours change under cover of the first big bolt.
        val swapAt = if (summoning) 0.2f else 0.35f
        try {
            time.animateTo(swapAt, tween((total * swapAt).toInt(), easing = LinearEasing))
            KirinMode.flip()
            time.animateTo(1f, tween((total * (1f - swapAt)).toInt(), easing = LinearEasing))
        } finally {
            KirinMode.done()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        val from = if (KirinMode.origin == Offset.Zero) center else KirinMode.origin
        // New jagged shapes about 18 times a second: it crackles without strobing.
        val seed = (t * (if (summoning) 64 else 23)).toInt()
        if (summoning) {
            val dim = 0.6f * min(1f, min(t / 0.12f, (1f - t) / 0.15f)).coerceAtLeast(0f)
            drawRect(Color(0xFF00040F), alpha = dim)
            charge(from, (t / 0.2f).coerceIn(0f, 1f), 1f - ((t - 0.3f) / 0.15f).coerceIn(0f, 1f), Random(seed))
            strikeFromSky(from, window(t, 0.16f, 0.34f), Random(seed + 7))
            if (t > 0.18f) dragon(from, (t - 0.18f) / 0.82f, t, Random(seed + 13))
        } else {
            charge(from, 1f, 1f - t, Random(seed))
            strikeFromSky(from, window(t, 0.15f, 0.75f), Random(seed + 7))
        }
    }
}

/** 0 outside [a, b], rising to 1 in the middle. */
private fun window(t: Float, a: Float, b: Float) = if (t <= a || t >= b) 0f else sin((t - a) / (b - a) * PI.toFloat())

private fun bolt(a: Offset, b: Offset, jag: Float, rnd: Random, steps: Int = 12): Path {
    val d = b - a
    val len = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(1f)
    val n = Offset(-d.y / len, d.x / len)
    return Path().apply {
        moveTo(a.x, a.y)
        for (i in 1 until steps) {
            val p = a + d * (i / steps.toFloat()) + n * ((rnd.nextFloat() - 0.5f) * jag)
            lineTo(p.x, p.y)
        }
        lineTo(b.x, b.y)
    }
}

/** A wide soft stroke under a thin white one reads as glow, without an expensive blur. */
private fun DrawScope.glow(path: Path, width: Float, alpha: Float) {
    drawPath(path, KirinBlue, alpha = 0.18f * alpha, style = Stroke(width * 5f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    drawPath(path, KirinBlue, alpha = 0.7f * alpha, style = Stroke(width * 2f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    drawPath(path, Ice, alpha = alpha, style = Stroke(width * 0.7f, cap = StrokeCap.Round))
}

private fun DrawScope.charge(at: Offset, grow: Float, alpha: Float, rnd: Random) {
    if (alpha <= 0f || grow <= 0f) return
    val r = size.width * (0.08f + 0.22f * grow)
    drawCircle(Brush.radialGradient(listOf(KirinBlue.copy(alpha = 0.55f * alpha), Color.Transparent), at, r), r, at)
    repeat(11) {
        val a = rnd.nextFloat() * 2f * PI.toFloat()
        val dir = Offset(cos(a), sin(a))
        glow(bolt(at + dir * (r * 0.15f), at + dir * (r * (0.6f + rnd.nextFloat() * 0.6f)), r * 0.35f, rnd, 7), 2.dp.toPx(), alpha)
    }
}

private fun DrawScope.strikeFromSky(at: Offset, alpha: Float, rnd: Random) {
    if (alpha <= 0f) return
    drawRect(KirinBlue, alpha = 0.16f * alpha)
    val top = Offset(size.width * 0.62f, 0f)
    glow(bolt(top, at, size.width * 0.22f, rnd, 18), 5.dp.toPx(), alpha)
    repeat(4) {
        val start = top + (at - top) * (0.2f + 0.18f * it)
        val end = start + Offset((rnd.nextFloat() - 0.5f) * size.width * 0.6f, rnd.nextFloat() * size.height * 0.16f)
        glow(bolt(start, end, size.width * 0.09f, rnd, 8), 2.dp.toPx(), alpha * 0.8f)
    }
}

/** The flight route: a smooth curve through the points, starting at the mascot and leaving off the top. */
private fun DrawScope.route(from: Offset, u: Float): Offset {
    val w = size.width
    val h = size.height
    val p = listOf(
        from, Offset(w * 0.86f, h * 0.66f), Offset(w * 0.8f, h * 0.26f), Offset(w * 0.34f, h * 0.15f),
        Offset(w * 0.14f, h * 0.38f), Offset(w * 0.42f, h * 0.56f), Offset(w * 0.72f, h * 0.44f),
        Offset(w * 0.52f, h * 0.24f), Offset(w * 0.46f, -h * 0.15f), Offset(w * 0.42f, -h * 0.6f), Offset(w * 0.4f, -h)
    )
    val x = (u.coerceIn(0f, 1f) * (p.size - 1)).coerceAtMost(p.size - 1.001f)
    val i = x.toInt()
    val f = x - i
    val a = p[(i - 1).coerceAtLeast(0)]
    val b = p[i]
    val c = p[i + 1]
    val d = p[(i + 2).coerceAtMost(p.size - 1)]
    fun spline(a: Float, b: Float, c: Float, d: Float) =
        0.5f * (2 * b + (c - a) * f + (2 * a - 5 * b + 4 * c - d) * f * f + (3 * b - a - 3 * c + d) * f * f * f)
    return Offset(spline(a.x, b.x, c.x, d.x), spline(a.y, b.y, c.y, d.y))
}

private fun unit(o: Offset): Offset {
    val l = sqrt(o.x * o.x + o.y * o.y)
    return if (l < 0.001f) Offset(0f, -1f) else o / l
}

/** A lightning serpent: its spine follows the route with a wave running down it, so the whole body swims. */
private fun DrawScope.dragon(from: Offset, progress: Float, t: Float, rnd: Random) {
    val count = 56
    val head = progress * 1.45f
    val thick = size.width * 0.075f
    val wavePhase = t * 2f * PI.toFloat() * 7f
    val spine = ArrayList<Offset>(count)
    val normals = ArrayList<Offset>(count)
    for (i in 0 until count) {
        val u = head - i * 0.0078f
        if (u < 0f) break
        val p = route(from, u)
        val dir = unit(route(from, u + 0.004f) - route(from, u - 0.004f))
        val n = Offset(-dir.y, dir.x)
        val swim = sin(wavePhase - i * 0.33f) * thick * 0.75f * (i / count.toFloat()).coerceAtMost(0.8f)
        spine.add(p + n * swim)
        normals.add(n)
    }
    if (spine.size < 4) return
    fun half(i: Int) = thick * 0.5f * (1f - 0.88f * i / count) * (if (i < 4) 0.7f + i * 0.08f else 1f)

    // body: aura, filled hide, bright belly line
    val spineLine = Path().apply { moveTo(spine[0].x, spine[0].y); spine.drop(1).forEach { lineTo(it.x, it.y) } }
    drawPath(spineLine, KirinBlue, alpha = 0.22f, style = Stroke(thick * 2.4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    val hide = Path().apply {
        moveTo(spine[0].x + normals[0].x * half(0), spine[0].y + normals[0].y * half(0))
        for (i in 1 until spine.size) { val p = spine[i] + normals[i] * half(i); lineTo(p.x, p.y) }
        for (i in spine.size - 1 downTo 0) { val p = spine[i] - normals[i] * half(i); lineTo(p.x, p.y) }
        close()
    }
    drawPath(hide, Brush.linearGradient(listOf(Ice, KirinBlue, Deep), spine.first(), spine.last()))
    drawPath(hide, Ice, style = Stroke(1.5.dp.toPx()))
    drawPath(spineLine, Color.White, alpha = 0.75f, style = Stroke(thick * 0.14f, cap = StrokeCap.Round))

    // scales and the mane of spikes along the back
    for (i in 3 until spine.size - 2 step 3) {
        val n = normals[i]
        val back = unit(spine[i + 2] - spine[i])
        val h = half(i)
        val scale = Path().apply {
            val a = spine[i] + n * h * 0.8f
            val m = spine[i] + back * h * 0.9f
            val b = spine[i] - n * h * 0.8f
            moveTo(a.x, a.y); quadraticTo(m.x, m.y, b.x, b.y)
        }
        drawPath(scale, Deep, alpha = 0.7f, style = Stroke(1.5.dp.toPx()))
        val flick = 1f + 0.3f * sin(wavePhase * 1.7f - i)
        val spike = Path().apply {
            val base1 = spine[i - 1] + normals[i - 1] * h
            val tip = spine[i] + n * h * 2.1f * flick + back * h * 1.4f
            val base2 = spine[i + 1] + normals[i + 1] * h
            moveTo(base1.x, base1.y); lineTo(tip.x, tip.y); lineTo(base2.x, base2.y); close()
        }
        drawPath(spike, Ice, alpha = 0.85f)
    }

    // four legs that paddle, two near the neck and two further back
    listOf(9 to 1f, 12 to -1f, 30 to 1f, 33 to -1f).forEachIndexed { leg, (i, side) ->
        if (i + 2 >= spine.size) return@forEachIndexed
        val n = normals[i] * side
        val back = unit(spine[i + 2] - spine[i])
        val swing = sin(wavePhase * 0.8f + leg * 1.6f)
        val knee = spine[i] + n * thick * 1.0f + back * thick * (0.3f + 0.5f * swing)
        val foot = knee + n * thick * 0.45f - back * thick * (0.55f - 0.4f * swing)
        val limb = Path().apply { moveTo(spine[i].x, spine[i].y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y) }
        glow(limb, thick * 0.11f, 1f)
        for (claw in -1..1) {
            val tip = foot + unit(n - back + Offset(-n.y, n.x) * (claw * 0.7f)) * thick * 0.42f
            drawLine(Ice, foot, tip, 2.dp.toPx(), StrokeCap.Round)
        }
    }

    // head, drawn in its own forward / side directions
    val f = unit(spine[0] - spine[3])
    val s = Offset(-f.y, f.x)
    fun at(forward: Float, side: Float) = spine[0] + f * (forward * thick) + s * (side * thick)
    fun shape(vararg pts: Pair<Float, Float>) = Path().apply {
        pts.forEachIndexed { k, (a, b) -> val p = at(a, b); if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }
    val roar = window(progress, 0.3f, 0.62f)
    val jaw = 0.1f + 0.45f * roar + 0.05f * sin(wavePhase)
    drawCircle(Brush.radialGradient(listOf(KirinBlue.copy(alpha = 0.65f), Color.Transparent), at(0.8f, 0f), thick * 2.6f), thick * 2.6f, at(0.8f, 0f))
    for (side in listOf(1f, -1f)) {
        // upper and lower jaw halves swing apart as it roars
        val j = shape(0f to side * 0.55f, 0.9f to side * (0.45f + jaw * 0.3f), 2.1f to side * (0.12f + jaw * 0.75f), 1.5f to side * (0.06f + jaw * 0.35f), 0.7f to side * 0.04f, 0f to side * 0.05f)
        drawPath(j, Brush.linearGradient(listOf(KirinBlue, Ice), at(0f, 0f), at(2.1f, 0f)))
        drawPath(j, Color.White, style = Stroke(1.5.dp.toPx()))
        for (k in 0..2) {
            val x = 1.1f + k * 0.3f
            drawPath(shape(x to side * (0.07f + jaw * 0.3f), x + 0.1f to side * 0.02f, x + 0.2f to side * (0.08f + jaw * 0.35f)), Color.White)
        }
        // horns, mane, whiskers, eye
        drawPath(shape(0.3f to side * 0.45f, -1.5f to side * 1.25f, -0.9f to side * 0.75f, -0.1f to side * 0.3f), Ice)
        for (m in 0..2) {
            val wag = sin(wavePhase - m * 1.3f) * 0.18f
            drawPath(shape(0.2f - m * 0.3f to side * 0.5f, -0.9f - m * 0.35f to side * (1.0f + m * 0.15f + wag), -0.3f - m * 0.3f to side * 0.4f), KirinBlue, alpha = 0.85f)
        }
        val whisker = Path().apply {
            val a = at(1.7f, side * 0.3f); moveTo(a.x, a.y)
            val c1 = at(1.6f, side * (1.4f + 0.3f * sin(wavePhase * 0.9f)))
            val c2 = at(-0.2f, side * (1.0f + 0.5f * sin(wavePhase * 0.9f - 1.5f)))
            val e = at(-1.6f, side * (1.7f + 0.4f * sin(wavePhase * 0.9f - 3f)))
            cubicTo(c1.x, c1.y, c2.x, c2.y, e.x, e.y)
        }
        glow(whisker, 1.6.dp.toPx(), 0.9f)
        drawCircle(Color.White, thick * 0.15f, at(0.75f, side * 0.3f))
        drawCircle(KirinBlue, thick * 0.3f, at(0.75f, side * 0.3f), alpha = 0.5f, blendMode = BlendMode.Plus)
    }
    if (roar > 0.5f) repeat(3) { glow(bolt(at(2.1f, 0f), at(4f + rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f), thick, rnd, 7), 2.dp.toPx(), roar) }

    // electricity jumping off the body
    repeat(9) {
        val i = rnd.nextInt(spine.size - 3)
        val side = if (rnd.nextBoolean()) 1f else -1f
        val a = spine[i] + normals[i] * half(i) * side
        val b = spine[i + 3] + normals[i + 3] * side * thick * (0.8f + rnd.nextFloat())
        glow(bolt(a, b, thick * 0.6f, rnd, 6), 1.2.dp.toPx(), 0.9f)
    }
}
