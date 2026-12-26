package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val BootRed: Color get() = ReikaiRed

private val BootBlue = Color(0xFF8FD8FF)

private fun ease(x: Float): Float { val k = 1f - x; return 1f - k * k * k }
private fun inOut(x: Float): Float = if (x < 0.5f) 4f * x * x * x else { val k = -2f * x + 2f; 1f - k * k * k / 2f }
private fun seg(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

/**
 * Boot animation: the mark is cut into existence. A comet-tailed blade is thrown
 * across the screen along a -35° axis; the Reikai ink circle is revealed in its wake burning white-hot, then cools to its
 * own red while a glint flashes along the cut and a few ink drops fly off. The wordmark wipes in last, then the whole
 * splash zooms slightly and fades into the app (which is already composed underneath).
 *
 * Everything is drawn, not played back: one [Animatable] drives one Canvas, so there is no video or sprite sheet in the
 * APK. It respects "Remove animations" (animator scale 0) by skipping straight to the app, and ignores Back while it plays.
 */
@Composable
fun ReikaiBootSplash(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val logo: ImageBitmap = ImageBitmap.imageResource(com.raman.coverflix.R.drawable.reikai_logo)
    val t = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val zap = remember { Animatable(0f) } // the lightning pass through the name
    val reduced = remember {
        runCatching {
            android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    BackHandler(enabled = true) { }
    LaunchedEffect(Unit) {
        if (reduced) { onFinished(); return@LaunchedEffect }
        t.animateTo(1f, tween(1900, easing = LinearEasing))
        snapshotFlow { zap.value }.first { it >= 1f } // let the lightning finish before leaving
        delay(160)
        exit.animateTo(1f, tween(420, easing = FlixMotion.Standard))
        onFinished()
    }
    // One crisp tick as the blade crosses the centre.
    LaunchedEffect(Unit) {
        snapshotFlow { t.value }.first { it >= 0.27f }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Lightning through the name, once the letters have wiped in.
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        snapshotFlow { t.value }.first { it >= 0.88f }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        zap.animateTo(1f, tween(760, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .scrimClickable { } // swallow touches so the app underneath can't be tapped
            .graphicsLayer {
                val e = exit.value
                val s = 1f + 0.08f * e
                scaleX = s; scaleY = s
                alpha = 1f - e
            }
    ) {
        val logoDp = min(maxWidth.value * 0.52f, 240f).dp
        val logoPx = with(LocalDensity.current) { logoDp.toPx() }

        Canvas(Modifier.fillMaxSize()) {
            val v = t.value
            val c = Offset(size.width / 2f, size.height / 2f - 28.dp.toPx())
            val ang = -35f
            val rad = (ang * PI / 180.0).toFloat()
            val diag = hypot(size.width, size.height)

            fun DrawScope.logoAt(scale: Float, alpha: Float, tint: Color?) {
                val s = (logoPx * scale).roundToInt()
                drawImage(
                    logo,
                    dstOffset = IntOffset((c.x - s / 2f).roundToInt(), (c.y - s / 2f).roundToInt()),
                    dstSize = IntSize(s, s),
                    alpha = alpha.coerceIn(0f, 1f),
                    colorFilter = tint?.let { ColorFilter.tint(it, BlendMode.SrcIn) },
                    filterQuality = FilterQuality.High
                )
            }

            val glowIn = ease(seg(v, 0f, 0.55f))
            val heat = 1f - ease(seg(v, 0.42f, 0.95f)) // 1 = white-hot right after the cut, 0 = settled red

            // ── ambient red glow, brightest while the mark is hot ────────────
            val glowR = logoPx * 1.2f
            drawCircle(
                Brush.radialGradient(listOf(BootRed.copy(alpha = (0.14f + 0.24f * heat) * glowIn), Color.Transparent), c, glowR),
                glowR, c
            )

            // blade head: travels the whole screen along the axis, slow at the ends, fast through the middle
            val head = -diag / 2f + diag * inOut(seg(v, 0.03f, 0.52f))

            // ── the mark, revealed in the blade's wake ──────────────────────
            if (head > -logoPx) {
                val settle = 0.95f + 0.05f * ease(seg(v, 0.10f, 0.85f))
                withTransform({
                    rotate(ang, c)
                    clipRect(c.x - diag, c.y - diag, c.x + head, c.y + diag)
                    rotate(-ang, c)
                }) {
                    if (heat > 0.02f) {
                        logoAt(settle * 1.14f, 0.10f * heat, BootRed)
                        logoAt(settle * 1.07f, 0.20f * heat, BootRed)
                    }
                    logoAt(settle, 1f, null)
                    if (heat > 0.02f) logoAt(settle, 0.85f * heat, Color.White)
                }
            }

            // ── the blade: a comet with a white-hot tip and a red afterglow ─
            val bladeA = seg(v, 0.03f, 0.08f) * (1f - seg(v, 0.50f, 0.60f))
            if (bladeA > 0.01f) {
                val len = logoPx * 1.35f
                val w = logoPx * 0.026f
                withTransform({ rotate(ang, c) }) {
                    fun blade(width: Float): Path = Path().apply {
                        moveTo(c.x + head, c.y)
                        lineTo(c.x + head - len * 0.14f, c.y - width)
                        lineTo(c.x + head - len, c.y - width * 0.12f)
                        lineTo(c.x + head - len, c.y + width * 0.12f)
                        lineTo(c.x + head - len * 0.14f, c.y + width)
                        close()
                    }
                    // red afterglow, then the white core on top
                    drawPath(
                        blade(w * 3.4f),
                        Brush.horizontalGradient(listOf(Color.Transparent, BootRed.copy(alpha = 0.40f * bladeA)), c.x + head - len, c.x + head)
                    )
                    drawPath(
                        blade(w),
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = bladeA)), c.x + head - len, c.x + head)
                    )
                }
            }

            // ── impact: a glint along the cut, not a full-screen flash ──────
            val f = 1f - abs(seg(v, 0.20f, 0.36f) * 2f - 1f)
            if (f > 0.01f) {
                val gh = logoPx * 0.12f
                withTransform({ rotate(ang, c) }) {
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xFFFFE6E6).copy(alpha = 0.30f * f * f), Color.Transparent),
                            startY = c.y - gh, endY = c.y + gh
                        ),
                        topLeft = Offset(c.x - diag, c.y - gh), size = Size(2f * diag, 2f * gh)
                    )
                }
            }

            // ── ink drops thrown off the cut ────────────────────────────────
            val burst = seg(v, 0.27f, 0.85f)
            if (burst > 0f && burst < 1f) {
                val a = 1f - burst
                for (i in 0 until 12) {
                    val dir = rad + (i * 30f + (i * 37 % 17)) * (PI.toFloat() / 180f)
                    val far = logoPx * (0.50f + 0.55f * ease(burst)) * (0.65f + 0.35f * ((i * 7) % 5) / 4f)
                    val r = (1.4f + (i % 4) * 0.9f).dp.toPx() * (1f - 0.5f * burst)
                    drawCircle(
                        if (i % 3 == 0) Color.White.copy(alpha = 0.8f * a) else BootRed.copy(alpha = 0.9f * a),
                        r, Offset(c.x + cos(dir) * far, c.y + sin(dir) * far)
                    )
                }
            }
        }

        // ── wordmark: wipes in left→right after the cut, tagline fades in last ──
        val wipe = ease(seg(t.value, 0.55f, 0.95f))
        val wordA = seg(t.value, 0.55f, 0.75f)
        Column(
            Modifier.align(Alignment.Center).offset(y = logoDp / 2 + 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val zv = zap.value
            Text(
                "KIRIN",
                Modifier.padding(start = 9.dp)
                    // Offscreen, so the light below is painted only on the letters themselves.
                    .graphicsLayer {
                        alpha = wordA; translationY = (1f - wipe) * 8.dp.toPx()
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        clipRect(right = size.width * wipe) { this@drawWithContent.drawContent() }
                        if (zv > 0f && zv < 1f) {
                            val band = size.width * 0.36f
                            val x = -band + (size.width + 2f * band) * zv
                            // 1) a bright electric band sweeps across and lights up the letters
                            drawRect(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, BootBlue.copy(alpha = 0.65f), Color.White, BootBlue.copy(alpha = 0.65f), Color.Transparent),
                                    startX = x - band, endX = x + band
                                ),
                                blendMode = BlendMode.SrcAtop
                            )
                            // 2) a forked bolt crackles through the letters at the head of the pass
                            val step = (zv * 18f).toInt()
                            fun noise(i: Int): Float {
                                val v = kotlin.math.sin(i * 12.9898f + step * 78.233f) * 43758.5453f
                                return v - kotlin.math.floor(v)
                            }
                            val flash = (1f - abs(zv * 2f - 1f)).coerceIn(0f, 1f) * (if (step % 2 == 0) 1f else 0.65f)
                            val bolt = Path().apply {
                                for (k in 0..6) {
                                    val px = x + (noise(k) - 0.5f) * size.height * 0.9f
                                    val py = size.height * k / 6f
                                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                                }
                            }
                            drawPath(bolt, BootBlue.copy(alpha = 0.45f * flash), style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                            drawPath(bolt, Color.White.copy(alpha = flash), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
                        }
                    },
                color = Color.White,
                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 9.sp)
            )
            Text(
                "MOVIES · ANIME · MANGA",
                Modifier.padding(top = 10.dp, start = 3.dp).graphicsLayer { alpha = seg(t.value, 0.78f, 1f) },
                color = Color.White.copy(alpha = 0.45f),
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
            )
        }
    }
}
