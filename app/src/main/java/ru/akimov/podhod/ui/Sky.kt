package ru.akimov.podhod.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.*
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Scene

/** Цвета трёх маршрутов захода: на карте и на кнопках. */
val LEGC = listOf(0xFF7BE0A4L, 0xFF6FD3FFL, 0xFFFFC247L)

/** Небо вокруг аэродрома: кто откуда идёт, по какому маршруту и кто улетает. */
@Composable
fun SkyView(
    sim: Sim,
    scene: Scene,
    tick: Int,
    sel: Int?,
    mod: Modifier,
    pick: (Int?) -> Unit,
    out: (Int) -> Unit,
) {
    val tm = rememberTextMeasurer(0)
    val ctx = LocalContext.current
    val pen = remember { ScreenPen(tm, ctx) }
    val bg = remember { Art.get(ctx, "region") }
    val last = remember(sim) { HashMap<Int, V>() }
    val hits = remember(sim) { ArrayList<Triple<Float, Float, Int>>() }
    val now by rememberUpdatedState(sel)
    val W = 36f
    val H = 54f
    Canvas(
        mod.clipToBounds().background(Color(0xFF35593A)).pointerInput(sim) {
            detectTapGestures { o ->
                val k = min(size.width / W, size.height / H)
                val x = (o.x - (size.width - W * k) / 2) / k
                val y = (o.y - (size.height - H * k) / 2) / k
                val near =
                    hits
                        .minByOrNull { hypot(it.first - x, it.second - y) }
                        ?.takeIf { hypot(it.first - x, it.second - y) < 3.2f }
                if (near == null) pick(null)
                else if (near.third < 0) out(-near.third)
                else pick(if (now == near.third) null else near.third)
            }
        }
    ) {
        tick.let {}
        hits.clear()
        val k = min(size.width / W, size.height / H)
        val ox = (size.width - W * k) / 2
        val oy = (size.height - H * k) / 2
        pen.d = this
        pen.k = k
        pen.ox = ox
        pen.oy = oy
        // Края карты тянем до краёв экрана, чтобы не было пустых полос.
        val z = max(size.width / W, size.height / H)
        drawImage(
            bg,
            IntOffset.Zero,
            IntSize(bg.width, bg.height),
            IntOffset(
                ((size.width - W * z) / 2).roundToInt(),
                ((size.height - H * z) / 2).roundToInt(),
            ),
            IntSize((W * z).roundToInt(), (H * z).roundToInt()),
            filterQuality = FilterQuality.Low,
        )
        drawRect(
            if (scene.dark > 0.5f) Color(0xE60B1420)
            else if (sim.wx == Wx.SNOW) Color(0xD9AEB9C0) else Color(0xCC1B2A22),
            Offset.Zero,
            Size(size.width, size.height),
        )
        drawImage(
            bg,
            IntOffset.Zero,
            IntSize(bg.width, bg.height),
            IntOffset(ox.roundToInt(), oy.roundToInt()),
            IntSize((W * k).roundToInt(), (H * k).roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        drawRect(
            if (scene.dark > 0.5f) Color(0x8C0B1420)
            else if (sim.wx == Wx.SNOW) Color(0x80E8EEF2) else Color(0x3D0E161D),
            Offset(ox, oy),
            Size(W * k, H * k),
        )
        val m = 14.dp.toPx() / 12.5f / k
        val s = sim.k
        val r = sim.rwLand
        val v = s.dir(r)
        val c = s.center
        fun line(a: V, b: V, w: Float, col: Long) =
            pen.line(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), w, col)
        // Аэродром в центре: полоса смотрит туда же, куда и на самом деле.
        pen.circle(c.x.toFloat(), c.y.toFloat(), 2.9f, 0xFF4F7D4E)
        for (q in sim.field.runways) {
            val d = s.dir(q)
            val n =
                V(-d.y, d.x) *
                    (if (sim.field.runways.size > 1 && abs(d.dot(v)) > 0.9)
                        (if (q === r) -0.55 else 0.55)
                    else 0.0)
            line(c + n - d * 1.7, c + n + d * 1.7, 0.5f, 0xFF20262B)
            line(c + n - d * 1.4, c + n + d * 1.4, 0.07f, 0xFFFFFFFF)
        }
        // Прямая перед полосой: пунктир.
        var q = 1.8
        while (q < 15) {
            line(c - v * q, c - v * (q + 0.7), 0.13f, 0xB3FFFFFF)
            q += 1.4
        }
        for (d in s.doors) {
            val x = d.p.x.toFloat()
            val y = d.p.y.toFloat()
            pen.circle(x, y, 0.75f, 0xE614202B)
            pen.circle(x, y, 0.75f, 0xFFFFFFFF, 0.13f)
            val w = pen.textW(d.name, 10f * m) + 6 * m
            val tx = x.coerceIn(w / 2 + 0.3f, W - w / 2 - 0.3f)
            val ty = if (y > H / 2) y + 2.1f else y - 2.1f
            pen.box(tx - w / 2, ty - 7 * m, w, 14 * m, 4 * m, 0xB314202B)
            pen.text(d.name, tx, ty, 10f * m, 0xFFFFFFFF)
        }
        val a = sim.plane(sel)
        // Три маршрута для выбранного: где поместится, рисуем ярко.
        if (a != null && a.app && a.st == St.FINAL)
            for (leg in 2 downTo 0) {
                val l = s.path(a.door, leg, a.rwy)
                val on = a.leg == leg
                val col = LEGC[leg]
                for (i in 1 until l.size) {
                    line(
                        l[i - 1],
                        l[i],
                        if (on) 0.42f else 0.26f,
                        if (on || a.leg < 0) col else (col and 0xFFFFFF) or 0x88000000,
                    )
                }
            }
        else if (a != null && a.door >= 0 && a.st == St.FINAL) {
            val l = s.path(a.door, max(0, a.leg), a.rwy)
            for (i in 1 until l.size) line(l[i - 1], l[i], 0.3f, LEGC[max(0, a.leg)])
        }
        // Путь набора улетающих.
        for (o in s.outs) if (o.st < 3) {
            val bad = s.cross(o)
            line(o.p, o.door.p, 0.16f, if (bad != null) Scene.RED else 0x99A9CFE6)
        }
        val s0 = max(2.1f, 34.dp.toPx() / k)
        val put = ArrayList<FloatArray>()
        fun tag(x: Float, y: Float, t: String, sub: String, col: Long, on: Boolean) {
            val ink =
                if (
                    col == Scene.RED ||
                        col == 0xFF6B4BC2L ||
                        col == 0xFFD2601AL ||
                        col == 0xFF9A6A12L
                )
                    0xFFFFFFFF
                else 0xFF14202B
            val w = max(pen.textW(t, 11f * m), pen.textW(sub, 10f * m)) + 9 * m
            val h = 27 * m
            val r0 = s0 * 0.55f
            val p =
                listOf(r0 + w / 2 to 0f, -r0 - w / 2 to 0f, 0f to r0 + h / 2, 0f to -r0 - h / 2)
                    .map { (dx, dy) ->
                        (x + dx).coerceIn(w / 2, W - w / 2) to (y + dy).coerceIn(h / 2, H - h / 2)
                    }
                    .minByOrNull { (cx, cy) ->
                        put.sumOf { b ->
                            (max(0f, (w + b[2]) / 2 - abs(cx - b[0])) *
                                    max(0f, (h + b[3]) / 2 - abs(cy - b[1])))
                                .toDouble()
                        }
                    }!!
            put += floatArrayOf(p.first, p.second, w, h)
            pen.box(p.first - w / 2, p.second - h / 2, w, h, 4 * m, col)
            if (on) pen.box(p.first - w / 2, p.second - h / 2, w, h, 4 * m, 0xFF1D6FE0, 0.22f)
            pen.text(t, p.first, p.second - h * 0.2f, 11f * m, ink)
            pen.text(sub, p.first, p.second + h * 0.24f, 10f * m, ink)
        }
        class Dot(
            val id: Int,
            val p: V,
            val h: Double,
            val t: String,
            val sub: String,
            val col: Long,
            val spr: String,
            val sz: Float,
        )
        val dots = ArrayList<Dot>()
        for (p in sim.planes) {
            val (w0, h) = s.at(p) ?: continue
            // Маршрут сменился: борт на карте плавно переходит на новый.
            val old = last[p.id]
            val pos =
                if (old == null || (w0 - old).len() > 14) w0
                else old + (w0 - old) * (if ((w0 - old).len() > 0.6) 0.07 else 0.5)
            last[p.id] = pos
            val n = ceil(p.eta / p.rate + max(0.0, p.loop - sim.time)).toInt()
            val f = sim.w.tag(p)
            val rank = sim.w.rank(p)
            dots +=
                Dot(
                    p.id,
                    pos,
                    h,
                    p.code + if (f != null) ", ${f.lowercase()}" else "",
                    when {
                        p.st == St.HOLD -> "кружит"
                        p.st == St.AWAY -> "второй круг"
                        p.ask == Ask.AIRWAY -> "ждёт маршрут"
                        sim.time < p.loop -> "вираж, $n с"
                        else -> "посадка через $n с"
                    },
                    if (f != null) ru.akimov.podhod.view.TONE[rank.coerceIn(1, 5)]
                    else if (p.ask == Ask.AIRWAY) Scene.AMBER
                    else if (p.cleared) 0xFFBFE8CFL else 0xFFEAD9A8,
                    "${p.type.sprite}_${marks[p.airline.code] ?: "svr"}",
                    0.72f + p.size.ordinal * 0.16f,
                )
        }
        for (o in s.outs) if (o.st < 9)
            dots +=
                Dot(
                    -o.id,
                    o.p,
                    o.hdg,
                    o.code,
                    if (o.st == 0) "просит набор"
                    else if (o.st == 2) "к Контролю" else "${(o.alt / 100).roundToInt() * 100} м",
                    if (o.asks) 0xFFFFFFFF else 0xFFA9CFE6,
                    o.sprite.split('|').let { (t, l) -> "${t}_${marks[l] ?: "svr"}" },
                    0.85f,
                )
        for (d in dots) pen.img(
            d.spr,
            d.p.x.toFloat() + 0.5f,
            d.p.y.toFloat() + 0.5f,
            s0 * d.sz * 0.95f,
            d.h.toFloat(),
            0.35f,
            1f,
            true,
        )
        for (d in dots) {
            pen.img(d.spr, d.p.x.toFloat(), d.p.y.toFloat(), s0 * d.sz, d.h.toFloat())
            if (d.id == sel)
                pen.circle(d.p.x.toFloat(), d.p.y.toFloat(), s0 * 0.62f, 0xFFFFFFFF, 0.16f)
            hits += Triple(d.p.x.toFloat(), d.p.y.toFloat(), d.id)
        }
        for (d in dots.sortedByDescending { it.id == sel }) tag(
            d.p.x.toFloat(),
            d.p.y.toFloat(),
            d.t,
            d.sub,
            d.col,
            d.id == sel,
        )
    }
}
