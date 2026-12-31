package ru.akimov.podhod.web

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import ru.akimov.podhod.engine.Wx
import ru.akimov.podhod.view.Cam3
import ru.akimov.podhod.view.Pen

private val colors = HashMap<Long, String>()

private fun css(c: Long) =
    colors.getOrPut(c) {
        val v = c.toInt()
        "rgba(${v shr 16 and 255},${v shr 8 and 255},${v and 255},${(v ushr 24) / 255.0})"
    }

/** Common part of both pens: shapes on a 2D canvas in screen pixels. */
abstract class CanvasPen(val d: dynamic) : Pen {
    private val widths = HashMap<String, Double>()

    protected fun paint(c: Long, stroke: Double) {
        if (stroke > 0) {
            d.strokeStyle = css(c)
            d.lineWidth = stroke
            d.stroke()
        } else {
            d.fillStyle = css(c)
            d.fill()
        }
    }

    protected fun segment(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, c: Long) {
        d.beginPath()
        d.lineCap = "round"
        d.moveTo(x1.toDouble(), y1.toDouble())
        d.lineTo(x2.toDouble(), y2.toDouble())
        paint(c, w.toDouble())
    }

    protected fun ring(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long) {
        d.beginPath()
        d.arc(x.toDouble(), y.toDouble(), max(0f, r).toDouble(), -PI / 2, -PI / 2 + 2 * PI * part)
        paint(c, w.toDouble())
    }

    protected fun plate(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float) {
        d.beginPath()
        d.roundRect(x, y, max(0f, w), max(0f, h), max(0f, r))
        paint(c, stroke.toDouble())
    }

    protected fun shape(l: List<FloatArray>, c: Long, stroke: Double) {
        d.beginPath()
        l.forEachIndexed { i, o ->
            if (i == 0) d.moveTo(o[0].toDouble(), o[1].toDouble()) else d.lineTo(o[0].toDouble(), o[1].toDouble())
        }
        d.closePath()
        paint(c, stroke)
    }

    private fun font(px: Int) = "700 ${px}px 'Roboto Condensed', sans-serif"

    protected fun write(s: String, x: Float, y: Float, px: Int, c: Long) {
        d.font = font(px)
        d.textAlign = "center"
        d.textBaseline = "middle"
        d.fillStyle = css(c)
        d.fillText(tr(s), x.toDouble(), y.toDouble() + px * 0.05)
    }

    protected fun width(s: String, px: Int): Float {
        if (widths.size > 1000) widths.clear()
        return widths.getOrPut("$px|$s") {
            d.font = font(px)
            d.measureText(tr(s)).width.unsafeCast<Double>()
        }.toFloat()
    }

    override fun img(
        name: String, x: Float, y: Float, size: Float, rot: Float, alpha: Float, dim: Float, shadow: Boolean, tint: Long,
    ) {}
}

/** Drawing on the glass: the tower, the cockpit, binoculars. */
class FlatPen(d: dynamic) : CanvasPen(d) {
    var k = 1f

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, c: Long, dash: Boolean) =
        segment(x1 * k, y1 * k, x2 * k, y2 * k, w * k, c)

    override fun circle(x: Float, y: Float, r: Float, c: Long, stroke: Float) = ring(x * k, y * k, r * k, 1f, stroke * k, c)

    override fun arc(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long) = ring(x * k, y * k, r * k, part, w * k, c)

    override fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float) =
        plate(x * k, y * k, w * k, h * k, r * k, c, stroke * k)

    override fun poly(p: FloatArray, c: Long) =
        shape(p.indices.step(2).map { floatArrayOf(p[it] * k, p[it + 1] * k) }, c, 0.0)

    override fun text(s: String, x: Float, y: Float, size: Float, c: Long) =
        write(s, x * k, y * k, (size * k).roundToInt(), c)

    override fun textW(s: String, size: Float) = width(s, (size * k).roundToInt()) / k
}

class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun has(px: Float, py: Float, more: Float) = px > x - more && px < x + w + more && py > y - more && py < y + h + more
}

/** Labels and marks over the 3D view, a copy of SpacePen from ui/Gl.kt. */
class SpacePen(d: dynamic) : CanvasPen(d) {
    var cam = Cam3()
    var kk = 3f
    /** Labels outside the screen are moved inside by this much. */
    var edge = 0f
    /** Height taken by the panels at the top and at the bottom. */
    var above = 0f
    var below = 0f
    val rects = LinkedHashMap<Int, Box>()
    override val window
        get() = true

    override var up = 0f
    private var pin: FloatArray? = null
    private var hide = false
    private var px = 0f
    private var py = 0f
    private var pid = 0

    private fun p(x: Float, y: Float) = cam.at(x, up + 0.4f, y)

    override fun pin(x: Float, y: Float, id: Int) {
        val a = p(x, y)
        px = x
        py = y
        pid = id
        hide = a == null
        pin =
            if (a == null) floatArrayOf(-9999f, -9999f)
            else if (edge > 0)
                floatArrayOf(
                    a[0].coerceIn(edge, max(edge, cam.pxW - edge)),
                    a[1].coerceIn(above + edge * 0.5f, max(above + edge, cam.pxH - below - edge * 0.5f)),
                )
            else a
    }

    override fun unpin() {
        pin = null
        hide = false
    }

    private fun qx(x: Float) = pin!![0] + (x - px) * kk

    private fun qy(y: Float) = pin!![1] + (y - py) * kk

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, c: Long, dash: Boolean) {
        val a = p(x1, y1) ?: return
        val b = p(x2, y2) ?: return
        segment(a[0], a[1], b[0], b[1], (w * (a[2] + b[2]) / 2).coerceIn(2f, 60f), c)
    }

    override fun circle(x: Float, y: Float, r: Float, c: Long, stroke: Float) {
        if (hide) return
        if (pin != null) return ring(qx(x), qy(y), r * kk, 1f, stroke * kk, c)
        val l = (0 until 24).map { i -> (i * PI.toFloat() / 12).let { p(x + cos(it) * r, y + sin(it) * r) } ?: return }
        shape(l, c, if (stroke > 0) (stroke * (p(x, y)?.get(2) ?: 1f)).coerceAtLeast(2f).toDouble() else 0.0)
    }

    override fun arc(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long) {
        if (pin != null && !hide) ring(qx(x), qy(y), r * kk, part, w * kk, c)
    }

    override fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float) {
        if (hide) return
        if (pin != null) {
            plate(qx(x), qy(y), w * kk, h * kk, r * kk, c, stroke * kk)
            if (stroke == 0f) rects[pid] = Box(qx(x), qy(y), w * kk, h * kk)
            return
        }
        val l = listOf(p(x, y) ?: return, p(x + w, y) ?: return, p(x + w, y + h) ?: return, p(x, y + h) ?: return)
        shape(l, c, if (stroke > 0) (stroke * l[0][2]).coerceAtLeast(2f).toDouble() else 0.0)
    }

    override fun text(s: String, x: Float, y: Float, size: Float, c: Long) {
        if (hide) return
        val z = (size * kk).roundToInt().coerceAtLeast(4)
        if (pin != null) write(s, qx(x), qy(y), z, c) else p(x, y)?.let { write(s, it[0], it[1], z, c) }
    }

    override fun textW(s: String, size: Float) = width(s, (size * kk).roundToInt().coerceAtLeast(4)) / kk

    /** Drops and snow in front of the glass. */
    fun fall(wx: Wx, t: Float) {
        val w = cam.pxW
        val h = cam.pxH
        fun fr(v: Float) = v - floor(v)
        if (wx == Wx.RAIN || wx == Wx.STORM)
            for (i in 0 until 90) {
                val x = fr(i * 0.618f) * w
                val y = fr(i * 0.371f + t * (1.6f + i % 5 * 0.25f)) * h
                segment(x, y, x - h * 0.006f, y + h * (0.025f + i % 3 * 0.012f), 1.6f, 0x66D6E6F2)
            }
        else if (wx == Wx.SNOW)
            for (i in 0 until 110) {
                val k = 0.4f + (i * 0.37f % 1f)
                val x = fr(i * 0.618f + 0.05f * sin(t * 0.8f + i) + t * 0.03f * k) * w
                ring(x, fr(i * 0.371f + t * 0.12f * k) * h, h * 0.0035f * k, 1f, 0f, 0xCCFFFFFF)
            }
    }
}
