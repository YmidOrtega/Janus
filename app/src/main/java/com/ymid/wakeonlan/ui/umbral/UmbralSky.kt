package com.ymid.wakeonlan.ui.umbral

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withSave
import kotlin.math.*

enum class Signal { ONLINE, OFFLINE, WAKING, STOPPING, UNKNOWN }

private const val TAU = 6.2831855f
private const val GREEN = 0xFF58F7C0.toInt()
private const val ROSE = 0xFFFF708D.toInt()
private const val AMBER = 0xFFFFCD73.toInt()
private const val ICE = 0xFFF5FFFE.toInt()
private const val NIGHT = 0xFF060A12.toInt()
private fun smooth(v: Float): Float {
    val t = v.coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}
private fun seed(i: Int): Float {
    val n = sin(i * 37.719 + 12.77) * 43758.5453
    return (n - floor(n)).toFloat()
}

/** All distances are fractions of a 200-unit sky. No device data beyond the signal states. */
internal class UmbralSky {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val seeds = FloatArray(688, ::seed)
    private val radiance = HashMap<Int, RadialGradient>()
    private val dawn = LinearGradient(-90f, 32f, 89f, -38f,
        intArrayOf(0xFF983F68.toInt(), ICE, 0xFFFF9EB6.toInt(), ICE, 0xFFAD536A.toInt()), null, Shader.TileMode.CLAMP)
    private val mint = edge(GREEN, 0xFF2673ED.toInt())
    private val coral = edge(ROSE, 0xFF7946EC.toInt())
    private fun edge(color: Int, shadow: Int) = LinearGradient(0f, -69f, 0f, 69f,
        intArrayOf(ICE, color, shadow, color, ICE), null, Shader.TileMode.CLAMP)

    private fun brush(ink: Int, opacity: Float, weight: Float = 0f, gradient: Shader? = null): Paint {
        paint.shader = gradient
        paint.color = ink
        paint.alpha = (opacity * 255).roundToInt().coerceIn(0, 255)
        paint.style = if (weight > 0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = weight
        return paint
    }

    private fun Canvas.glow(x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (alpha < 0.002f || r <= 0) return
        val shader = radiance.getOrPut(color) {
            RadialGradient(0f, 0f, 1f, color, color and 0xffffff, Shader.TileMode.CLAMP)
        }
        withSave {
            translate(x, y)
            scale(r, r)
            drawCircle(0f, 0f, 1f, brush(ICE, alpha, gradient = shader))
        }
    }

    private fun Canvas.gleam(x: Float, y: Float, r: Float) {
        glow(x, y, r * 3, ICE, 0.39f)
        val p = brush(ICE, 0.95f, 0.76f)
        drawLine(x - r, y, x + r, y, p)
        drawLine(x, y - r, x, y + r, p)
        drawCircle(x, y, r * 0.29f, brush(ICE, 1f))
    }

    var signals: List<Signal> = emptyList()
    var time = 0f
    var birth = 0f
    var pulse = -5f
    var split = -5f
    var x = 0f
    var y = 0f
    var gazeX = 0f
    var gazeY = 0f
    var held = false
    var slow = false
    var static = false

    private var change = Signal.UNKNOWN
    private var changedAt = -5f

    fun react(signal: Signal, compact: Boolean) {
        change = signal
        changedAt = if (compact) time else max(time, birth + 1.38f)
    }

    fun advance(elapsed: Float) {
        if (static) return
        val dt = elapsed.coerceIn(0f, 0.08f) * if (slow) 0.4f else 1f
        time += dt
        if (held) return
        val a = dt * 4.3f
        val dx = x
        val dy = y
        val fade = exp(-2.15f * dt)
        x = (dx * cos(a) - dy * sin(a)) * fade
        y = (dy * cos(a) + dx * sin(a)) * fade
        gazeX *= fade
        gazeY *= fade
    }

    fun draw(canvas: Canvas, width: Int, height: Int, compact: Boolean) = with(canvas) {
        if (width == 0 || height == 0) return@with
        val z = min(width, height) / 200f
        val w = width / z
        val h = height / z
        val age = if (static) 3f else time - birth
        val echo = if (static) 0f else sin(smooth((time - pulse) / 1.3f) * TAU / 2).pow(2)
        val open = if (static) 0f else sin(smooth((time - split) / 3.6f) * TAU / 2).pow(2)
        val dx = if (static) 0f else x.coerceIn(85f - w / 2, w / 2 - 85f)
        val dy = if (static) 0f else y.coerceIn(85f - h / 2, h / 2 - 85f)
        withSave {
            translate(width / 2f, height / 2f)
            scale(z, z)
            if (compact) {
                scale(1.17f, 1.17f)
                portal(0f, echo, true)
            } else {
                sky(w, h, dx, dy, max(echo, open))
                translate(dx, dy)
                val stretch = if (held && !static) 1.1f else 1f
                scale(stretch, 1f / stretch)
                val form = smooth((age - 0.78f) / 0.93f)
                val flash = smooth((age - 0.78f) / 0.14f) * (1 - smooth((age - 0.94f) / 0.5f))
                particles(age, echo, open)
                if (age < 1.05f) {
                    val k = 1 - smooth((age - 0.74f) / 0.31f)
                    withSave {
                        scale(k, k)
                        origin()
                    }
                }
                if (form > 0.001f) {
                    withSave {
                        val k = form * (1 + 0.05f * echo)
                        scale(k, k)
                        portal(open, echo, false)
                        nodes(echo)
                    }
                }
                glow(0f, 0f, 85f, ICE, flash * 0.8f)
            }
        }
    }

    private fun Canvas.sky(w: Float, h: Float, dx: Float, dy: Float, power: Float) {
        drawColor(NIGHT)
        glow(-55f, -28f, 163f, 0xFF057568.toInt(), 0.22f)
        glow(60f, 18f, 154f, 0xFF693172.toInt(), 0.26f)
        for (i in 0 until 224) {
            val u = seeds[i]
            val sx = (seeds[i + 224] - 0.5f) * w
            val sy = (seeds[i + 448] - 0.5f) * h
            val a = dx - sx
            val b = dy - sy
            val pull = (0.055f + power * 0.24f) * exp(-(a*a + b*b) / 17000f)
            val px = sx + (a - b * 0.74f) * pull
            val py = sy + (b + a * 0.74f) * pull
            if (u > 0.986f) gleam(px, py, 1.8f)
            else drawCircle(px, py, 0.17f + 0.43f * u,
                brush(if (i % 5 == 0) GREEN else ICE, 0.29f + 0.36f * u + 0.18f * sin(time + i)))
        }
        withSave {
            translate(dx * 0.14f, dy * 0.14f)
            rotate(2f * time)
            drawCircle(0f, 0f, 94f, brush(ICE, 0.11f, 0.45f))
            for (i in 0 until 96) {
                val a = TAU * i / 96
                val r = if (i % 12 == 0) 98f else 95.6f
                drawLine(94f * cos(a), 94f * sin(a), r * cos(a), r * sin(a),
                    brush(ICE, if (i % 12 == 0) 0.56f else 0.23f, 0.47f))
            }
        }
    }

    private fun Canvas.particles(age: Float, echo: Float, open: Float) {
        for (i in 0 until 146) {
            val u = seeds[i]
            val v = seeds[i + 146]
            val side = if (i % 2 == 0) -1f else 1f
            val color = if (side < 0) GREEN else ROSE
            val a = TAU * u + time * 0.39f * side
            if (age < 2.05f) {
                val collapse = smooth((age - 0.1f - 0.28f * u) / 0.52f)
                val expand = smooth((age - 0.84f - 0.24f * u) / 0.82f)
                val radius = (8 + (64 + 68 * v) * (1 - collapse)) * (1 - expand)
                val angle = a + collapse * 2.25f + expand * 2.18f
                drawCircle(radius * cos(angle) + side * (6 + abs(cos(a)) * 46) * expand,
                    radius * sin(angle) * 0.8f + 64 * sin(a) * expand, 0.55f + 0.68f * v,
                    brush(color, smooth(age / 0.3f) * (1 - smooth((age - 1.4f) / 0.65f)) * v))
            } else {
                val r = 68 + v * 25 + 4 * sin(a * 3 + time)
                drawCircle(r * cos(a), r * sin(a), 0.22f + u * 0.36f, brush(color, 0.16f + v * 0.38f + echo * 0.33f))
                if (open > 0.01f) {
                    val travel = (u + time * 0.63f) % 1f
                    val px = (travel - 0.5f) * 142f * side
                    drawCircle(px, 48 * (v - 0.5f) * sin(travel * TAU / 2), 0.64f + v * 0.51f,
                        brush(color, open * sin(travel * TAU / 2)))
                }
            }
        }
    }

    // The rose disk shared by the six original forms, with its lensed far edge.
    private fun Canvas.origin() {
        glow(0f, 0f, 83f, ROSE, 0.66f)
        drawCircle(0f, 0f, 45f, brush(0xFF120C13.toInt(), 1f))
        for (i in 0..38) {
            val a = 0.09f + 0.82f * exp(-(i - 18f).pow(2) / 40)
            drawCircle(0f, 0f, 36.5f + i * 0.58f, brush(ICE, a, 1.2f, dawn))
        }
        drawCircle(0f, 0f, 47.5f, brush(ICE, 1f, 2.65f))
        drawCircle(0f, 0f, 34f, brush(ROSE, 0.72f, 0.7f))
        for (j in 0..31) {
            val u = j / 31f
            path.rewind()
            path.moveTo(-97f + 51*u, 34f - 20*u)
            path.cubicTo(-49f+22*u, 1f+4*u, -77f+27*u, -48f+17*u, -13f+8*u, -60f+22*u)
            path.cubicTo(38f-18*u, -70f+26*u, 40f-10*u, -30f+4*u, 96f-51*u, -37f+17*u)
            path.cubicTo(71f-38*u, -9f-5*u, -67f+49*u, 40f-33*u, -97f+51*u, 34f-20*u)
            drawPath(path, brush(ICE, if (j == 21) 0.94f else 0.21f, if (j == 21) 3f else 1.72f, dawn))
        }
        gleam(47.5f * cos(time * 3), 47.5f * sin(time * 3), 4.7f)
    }

    // Pending requests send a wave through the gate. A measured change of
    // connectivity opens the two halves or draws them back towards the core.
    private fun Canvas.portal(open: Float, echo: Float, compact: Boolean) {
        val t = (time - changedAt) / 2.35f
        if (static || change == Signal.UNKNOWN || t !in 0f..1f) {
            gateway(open, echo, compact)
            return
        }
        val rising = change == Signal.ONLINE || change == Signal.WAKING
        val pending = change == Signal.WAKING || change == Signal.STOPPING
        val ink = if (change == Signal.WAKING) AMBER else if (rising) GREEN else ROSE
        val intensity = sin(t * TAU / 2).pow(2)
        val energy = intensity * if (pending) 0.55f else 1f
        val edge = if (rising) 1f else -1f
        withSave {
            rotate(edge * energy * 16)
            scale(1 + energy * edge * (if (rising) 0.27f else 0.48f), 1 - energy * edge * 0.1f)
            gateway(max(open, if (rising) energy * 0.43f else 0f), echo, compact)
        }
        glow(0f, 0f, 66f, ink, 0.54f * intensity)
        for (j in 0..2) {
            val u = (t - j * 0.11f) / 0.78f
            if (u !in 0f..1f) continue
            val k = if (rising) u else 1f - u
            drawCircle(0f, 0f, 8 + k * 74,
                brush(ink, sin(u * TAU / 2) * 0.81f, if (compact) 3.6f else 0.8f))
        }
        for (i in 0 until if (compact) 12 else 58) {
            val u = smooth((t - seeds[i] * 0.31f) / 0.69f)
            val k = if (rising) u else 1 - u
            val a = seeds[160 + i] * TAU + edge * k * 2.3f
            val r = 4 + k * (62 + seeds[320 + i] * 20)
            drawCircle(cos(a) * r, sin(a) * r, if (compact) 3.5f else 1.2f,
                brush(ink, sin(u * TAU / 2)))
        }
    }

    private fun Canvas.gateway(open: Float, echo: Float, compact: Boolean) {
        val look = if (static) 0f else gazeX * 8 + sin(time * 0.81f) * 2
        val tilt = if (static) 0f else gazeY * 7 + sin(time * 1.13f) * 2
        val aperture = 4 + open * 24 + echo * 5 + 1.7f * sin(time * 1.65f)
        val hasOnline = Signal.ONLINE in signals
        val waking = Signal.WAKING in signals
        withSave {
            rotate(-12f + look * 0.67f + open * 24f)
            for (side in -1..1 step 2) {
                val left = side < 0
                val color = if (left) GREEN else ROSE
                val gradient = if (left) mint else coral
                val active = if (left) hasOnline else Signal.OFFLINE in signals
                val angle = time * (if (active) 1.14f else 0.61f) * side
                withSave {
                    translate(side * aperture, 0f)
                    scale(side.toFloat(), 1f)
                    glow(26f, 0f, 65f, color, 0.18f + echo * 0.16f)
                    // Nested meridians open out on opposite sides of a common axis.
                    val lines = if (compact) 5 else 36
                    for (i in 0..lines) {
                        val u = i.toFloat() / lines
                        val sway = sin(angle + u * 4) * (1 - u)
                        val radius = 55 - 43 * u + sway * 5 - open * 13
                        val tip = 64 - u * 7
                        path.rewind()
                        path.moveTo(0f, -tip)
                        path.cubicTo(radius * 1.33f + 11 * sway, -46f, radius * 1.33f - 11 * sway, 46f, 0f, tip)
                        val edge = i == 0 || i == lines
                        val weight = if (compact) 5.2f else if (edge) 1.6f else 0.72f
                        val alpha = if (edge) 1f else 0.16f + 0.56f * (0.5f + 0.5f * cos(7*u + angle)).pow(2)
                        drawPath(path, brush(ICE, alpha, weight, gradient))
                    }
                    val a = 0.5f + 0.48f * sin(angle)
                    val sx = 4 * a * (1 - a) * (41 - open * 13)
                    val sy = (a - 0.5f) * 118
                    glow(sx, sy, 18f, color, 0.88f)
                    if (compact) drawCircle(sx, sy, 5f, brush(ICE, 1f))
                    else gleam(sx, sy, 4.5f)
                }
            }
            translate(look, tilt)
            val core = if (waking) AMBER else if (Signal.STOPPING in signals) ROSE else ICE
            glow(0f, 0f, 20 + echo * 18, core, if (waking) 0.77f else 0.38f)
            val k = if (compact) 7f else 3.4f + echo * 2
            path.rewind()
            path.moveTo(0f, -24f)
            path.lineTo(k, 0f)
            path.lineTo(0f, 24f)
            path.lineTo(-k, 0f)
            path.close()
            drawPath(path, brush(core, 1f))
            if (!compact) gleam(0f, 0f, 8f)
        }
    }

    private fun Canvas.nodes(echo: Float) {
        if (signals.isEmpty()) return
        drawCircle(0f, 0f, 83f, brush(ICE, 0.23f, 0.48f))
        val size = (160f / signals.size).coerceIn(0.8f, 3.25f)
        for (i in signals.indices) {
            val a = i * TAU / signals.size - TAU / 4 + time * 0.15f
            val px = 83 * cos(a)
            val py = 83 * sin(a)
            val state = signals[i]
            val ink = when (state) {
                Signal.ONLINE -> GREEN
                Signal.OFFLINE, Signal.STOPPING -> ROSE
                Signal.WAKING -> AMBER
                Signal.UNKNOWN -> 0xFF9FACC0.toInt()
            }
            val lit = state == Signal.ONLINE || state == Signal.WAKING
            if (lit) glow(px, py, size * (4 + echo), ink, 0.64f)
            drawCircle(px, py, size, brush(ink, 1f, if (lit) 0f else size * 0.42f))
            if (state == Signal.WAKING || state == Signal.STOPPING) {
                val u = if (state == Signal.WAKING) time % 1f else 1 - time % 1f
                drawCircle(px, py, size * (1.7f + 3*u), brush(ink, 1 - u, 0.9f))
            }
        }
    }
}
