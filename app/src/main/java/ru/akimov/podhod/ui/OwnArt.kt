package ru.akimov.podhod.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min
import ru.akimov.podhod.engine.*

/** Рисует аэродром, собранный игроком: трава готовая, остальное по схеме. */
object OwnArt {
    fun paint(ctx: Context, a: Airport, name: String): ImageBitmap {
        val f = a.build(0)
        val thumb = name.endsWith("_t")
        val night = name.endsWith("_n")
        val snow = name.endsWith("_s")
        val k = 3f
        val w = (f.w * k).toInt()
        val h = (f.h * k).toInt()
        val im = ImageBitmap(w, h)
        val c = Canvas(im)
        val p = Paint().also { it.isAntiAlias = true }
        val g = Art.get(ctx, "ground")
        c.drawImageRect(
            g,
            IntOffset.Zero,
            IntSize(g.width, g.height),
            IntOffset.Zero,
            IntSize(w, h),
            Paint(),
        )
        fun col(v: Long, al: Float = 1f) {
            p.color = Color(v).copy(alpha = al)
            p.style = PaintingStyle.Fill
        }
        fun box(
            x: Double,
            y: Double,
            x2: Double,
            y2: Double,
            v: Long,
            al: Float = 1f,
            r: Float = 0f,
        ) {
            col(v, al)
            val q =
                Rect(
                    (min(x, x2) * k).toFloat(),
                    (min(y, y2) * k).toFloat(),
                    (max(x, x2) * k).toFloat(),
                    (max(y, y2) * k).toFloat(),
                )
            c.drawRoundRect(q.left, q.top, q.right, q.bottom, r * k, r * k, p)
        }
        fun line(a: V, b: V, wd: Double, v: Long, al: Float = 1f) {
            p.color = Color(v).copy(alpha = al)
            p.strokeWidth = (wd * k).toFloat()
            p.strokeCap = StrokeCap.Round
            c.drawLine(
                Offset((a.x * k).toFloat(), (a.y * k).toFloat()),
                Offset((b.x * k).toFloat(), (b.y * k).toFloat()),
                p,
            )
        }
        if (snow) box(0.0, 0.0, f.w, f.h, 0xFFF1F5F8, 0.72f)
        val sg = if (f.stands[0].p.x > f.runways[0].a.x) 1 else -1
        val lane = f.stands[0].lane.x
        val ys = f.stands.map { it.p.y }
        val top = ys.min() - 32
        val bot = ys.max() + 32
        // Перрон плитами
        box(lane - 16 * sg, top, lane + 72 * sg, bot, 0xFFA9ACA8)
        var x = min(lane - 16 * sg, lane + 72 * sg)
        while (x < max(lane - 16 * sg, lane + 72 * sg)) {
            line(V(x, top), V(x, bot), 0.4, 0xFF8F928F, 0.7f)
            x += 11
        }
        var y = top
        while (y < bot) {
            line(V(lane - 16 * sg, y), V(lane + 72 * sg, y), 0.4, 0xFF8F928F, 0.7f)
            y += 11
        }
        for (e in f.edges) line(e.a, e.b, 14.5, 0xFFDAD6BC, 0.75f)
        val exits = f.exits.map { it.hold to f.runways[0].at(it.s) } + (f.hold to f.lineup)
        for ((q, r) in exits) line(q, r, 13.0, 0xFF6B6F70)
        for (e in f.edges) line(e.a, e.b, 12.0, 0xFF6B6F70)
        for (e in f.edges) line(e.a, e.b, 0.9, 0xFFE3B93A)
        for ((q, r) in exits) line(q, r, 0.9, 0xFFE3B93A)
        // Полоса
        val r = f.runways[0]
        val rt = min(r.a.y, r.b.y) - 12
        val rb = max(r.a.y, r.b.y) + 12
        val rx = r.a.x
        box(rx - 9.5, rt - 2, rx + 9.5, rb + 2, 0xFFCFD2CF, 0.7f)
        box(rx - 8.0, rt, rx + 8.0, rb, 0xFF3E4246)
        y = rt + 34
        while (y < rb - 34) {
            box(rx - 0.5, y, rx + 0.5, y + 7, 0xFFF2F2EE)
            y += 13
        }
        for (q in listOf(rt + 9, rb - 17)) for (i in -3..3) if (i != 0)
            box(rx + i * 2.0 - 0.6, q, rx + i * 2.0 + 0.6, q + 9, 0xFFF2F2EE)
        for (s in listOf(-1, 1)) box(rx + s * 7.2 - 0.3, rt, rx + s * 7.2 + 0.3, rb, 0xFFF2F2EE)
        for ((q, z) in exits) {
            val d = if (z.x > q.x) 1 else -1
            for (t in listOf(0.0, 1.8)) box(
                q.x + d * (7 + t),
                q.y - 6,
                q.x + d * (7.7 + t),
                q.y + 6,
                0xFFF0C43A,
            )
        }
        for (s in f.stands) {
            line(s.lane, s.p, 0.8, 0xFFE3B93A)
            val z = if (s.big) 20 else 15
            line(
                s.p + V(-10.0 * sg, -z.toDouble()),
                s.p + V(16.0 * sg, -z.toDouble()),
                0.7,
                0xFFD2564B,
                0.8f,
            )
            line(
                s.p + V(-10.0 * sg, z.toDouble()),
                s.p + V(16.0 * sg, z.toDouble()),
                0.7,
                0xFFD2564B,
                0.8f,
            )
        }
        // Терминал и склад с тенью
        val pass = f.stands.filter { !it.cargo }
        val t0 = pass.minOf { it.p.y } - 14
        val t1 = pass.maxOf { it.p.y } + 14
        val bx = lane + 72 * sg
        box(bx + 5 * sg, t0 + 6, bx + 38 * sg, t1 + 8, 0xFF000000, 0.3f, 2f)
        box(bx, t0, bx + 32 * sg, t1, 0xFFE4EAEC, 1f, 2f)
        y = t0 + 4
        var i = 0
        while (y < t1 - 8) {
            box(bx + 3 * sg, y, bx + 29 * sg, y + 6, if (i % 3 == 2) 0xFFF6F8F8 else 0xFF8DBACB)
            y += 9
            i++
        }
        box(bx, t0, bx + 2.0 * sg, t1, 0xFF2F6D8D)
        for (s in pass) if (s.bridge) {
            line(V(bx, s.p.y - 9), s.p + V(9.0 * sg, -7.0), 4.4, 0xFF000000, 0.25f)
            line(V(bx, s.p.y - 10), s.p + V(9.0 * sg, -8.0), 4.0, 0xFFF3F5F5)
        }
        f.stands
            .firstOrNull { it.cargo }
            ?.let { s ->
                box(bx + 4 * sg, s.p.y - 12, bx + 33 * sg, s.p.y + 20, 0xFF000000, 0.3f, 2f)
                box(bx, s.p.y - 16, bx + 28 * sg, s.p.y + 14, 0xFFC9B392, 1f, 1f)
                for (q in 0..3) box(
                    bx + (4 + q * 6) * sg,
                    s.p.y - 12,
                    bx + (7 + q * 6) * sg,
                    s.p.y - 8,
                    0xFFEDE6D6,
                )
            }
        // Вышка
        val tx = lane + 40 * sg
        val ty = min(bot + 24, 582.0)
        box(tx + 2, ty + 2, tx + 34, ty + 12, 0xFF000000, 0.25f, 5f)
        col(0xFFEEF1F1)
        c.drawCircle(Offset((tx * k).toFloat(), (ty * k).toFloat()), 8f * k, p)
        col(0xFF2F6D8D)
        c.drawCircle(Offset((tx * k).toFloat(), (ty * k).toFloat()), 6f * k, p)
        col(0xFFF7F9F9)
        c.drawCircle(Offset((tx * k).toFloat(), (ty * k).toFloat()), 4f * k, p)
        if (night) {
            box(0.0, 0.0, f.w, f.h, 0xFF07111C, 0.66f)
            fun glow(q: V, rr: Double, v: Long, al: Float) {
                p.shader =
                    RadialGradientShader(
                        Offset((q.x * k).toFloat(), (q.y * k).toFloat()),
                        (rr * k).toFloat(),
                        listOf(Color(v).copy(alpha = al), Color(v).copy(alpha = 0f)),
                    )
                c.drawCircle(
                    Offset((q.x * k).toFloat(), (q.y * k).toFloat()),
                    (rr * k).toFloat(),
                    p,
                )
                p.shader = null
            }
            for (s in f.stands) glow(s.p, 34.0, 0xFFFFDFA0, 0.42f)
            y = t0
            while (y < t1) {
                glow(V(bx + 14 * sg, y), 20.0, 0xFFFFE7B8, 0.4f)
                y += 16
            }
            y = rt
            while (y <= rb) {
                for (s in listOf(-1, 1)) {
                    glow(V(rx + s * 9, y), 4.0, 0xFFFFF3D0, 0.9f)
                }
                glow(V(rx, y), 2.4, 0xFFFFFFFF, 0.9f)
                y += 15
            }
            for (e in f.edges) {
                val n = max(1, ((e.b - e.a).len() / 13).toInt())
                for (j in 0..n) glow(e.a + (e.b - e.a) * (j / n.toDouble()), 3.0, 0xFF5BE08A, 0.9f)
            }
        }
        if (!thumb) return im
        // Для списка: вырезаем середину в размер карточки.
        val o = ImageBitmap(720, 360)
        Canvas(o)
            .drawImageRect(
                im,
                IntOffset(0, h / 2 - w / 4),
                IntSize(w, w / 2),
                IntOffset.Zero,
                IntSize(720, 360),
                Paint(),
            )
        return o
    }
}
