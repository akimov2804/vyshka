package ru.akimov.podhod.view

import kotlin.math.*
import ru.akimov.podhod.engine.*

/**
 * Чем рисуем. На телефоне это Compose, в проверках — обычная картинка. Координаты — единицы карты.
 */
interface Pen {
    fun img(
        name: String,
        x: Float,
        y: Float,
        size: Float,
        rot: Float,
        alpha: Float = 1f,
        dim: Float = 1f,
        shadow: Boolean = false,
        tint: Long = 0L,
    )

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, c: Long, dash: Boolean = false)

    fun circle(x: Float, y: Float, r: Float, c: Long, stroke: Float = 0f)

    fun arc(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long)

    fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float = 0f)

    fun text(s: String, x: Float, y: Float, size: Float, c: Long)

    fun textW(s: String, size: Float): Float

    /** Залитый многоугольник: x, y по очереди. */
    fun poly(p: FloatArray, c: Long) {}

    /** Для вида из окна: высота над землёй и привязка плашки к точке, чтобы она не искажалась. */
    var up: Float
        get() = 0f
        set(_) {}

    val window: Boolean
        get() = false

    /** Карта повёрнута набок: телефон лежит горизонтально. */
    val turned: Boolean
        get() = false

    fun pin(x: Float, y: Float, id: Int) {}

    fun unpin() {}
}

/** Номер варианта маршрута — цвет на карте и в кнопке. */
/** Цвета особых бортов по старшинству: плашка на поле и карточка внизу. */
val TONE = listOf(0xFFFFFFFFL, 0xFF9A6A12L, 0xFF6B4BC2L, 0xFFD2601AL, 0xFFE5484DL, 0xFFE5484DL)
val SOFT = listOf(0xFFF1E4BDL, 0xFFE2C36BL, 0xFFCDBDF2L, 0xFFFFB98AL, 0xFFFF9C8CL, 0xFFFF8577L)
val WAYS = listOf(0xFFFFFFFFL, 0xFF6FD3FFL, 0xFFFFC247L)

class Bubble(val id: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/** Всё, что движется поверх нарисованного аэродрома. */
class Scene(val sim: Sim, val light: Light) {
    /** Время записи, когда смотрим повтор. */
    var clock: Double? = null
    private val now
        get() = clock ?: sim.time

    /** Насколько темно: 0 — день, 1 — ночь. На закате и рассвете меняется по ходу смены. */
    val dark: Float
        get() {
            val t =
                ((now / min(sim.length, 420.0) - 0.1) / 0.75)
                    .coerceIn(0.0, 1.0)
                    .let { it * it * (3 - 2 * it) }
                    .toFloat()
            return when (light) {
                Light.DAY -> late * 0.34f
                Light.NIGHT -> 1 - late * 0.4f
                Light.DUSK -> t
                Light.DAWN -> 1 - t
            }
        }

    /** Последняя четверть смены: день клонится к вечеру, ночь светлеет. */
    private val late: Float
        get() =
            ((now / sim.length - 0.72) / 0.28).coerceIn(0.0, 1.0).let {
                if (sim.length > 5000) 0f else (it * it * (3 - 2 * it)).toFloat()
            }

    /** 0 лето, 1 осень, 2 весна, 3 зима. */
    var season = 0
    val night: Boolean
        get() = dark > 0.5f

    private val f
        get() = sim.field

    private var wayAt = -1.0
    private var wayId = -1
    var ways: List<Way> = emptyList()
        private set

    /** Варианты пути выбранного борта, пересчитываем пару раз в секунду. */
    fun refresh(a: Plane?) {
        if (a == null) {
            ways = emptyList()
            wayId = -1
        } else if (a.id != wayId || sim.time - wayAt > 0.4) {
            wayId = a.id
            wayAt = sim.time
            ways = sim.ways(a)
        }
    }

    val bubbles = ArrayList<Bubble>()
    private val sprite =
        mapOf(
            "АФЛ" to "svr",
            "СБИ" to "vlg",
            "СВР" to "zar",
            "СДМ" to "mrd",
            "ПБД" to "ynt",
            "ЮТА" to "tga",
            "ЛЛМ" to "yml",
            "АЗО" to "azm",
            "АУЛ" to "aul",
            "ВАС" to "kur",
            "ТХИ" to "ant",
            "ЦСН" to "lng",
            "РА" to "ra",
            "СПС" to "sps",
            "ВДА" to "grz",
            "ГОС" to "gos",
            "ССР" to "ssr",
            "РЕТ" to "ret",
            "ГОЛ" to "gld",
            "ЗОО" to "zoo",
            "НГД" to "nyr",
            "ret" to "ret",
            "gld" to "gld",
            "zoo" to "zoo",
            "nyr" to "nyr",
        )

    fun liv(code: String) =
        sprite[code] ?: "${paint.first and 0xFFFFFF},${paint.second and 0xFFFFFF}"

    /** Два цвета авиакомпании: хвост и полоса. */
    fun colors(a: Plane): Pair<Long, Long> = Models.tint(livery(a))

    fun livery(a: Plane) = liv(a.skin ?: a.airline.code)

    private fun ask(a: Plane): Long {
        val t = sim.time - a.askAt
        val q = sim.w.rank(a)
        return if (q in 1..3 && sim.w.tag(a) != null && !(a.ask == Ask.LAND && a.eta < 7)) TONE[q]
        else if (a.trouble != null || a.fuel > 0) RED
        else if (a.link != null) WHITE
        else if (a.ask == Ask.LAND) (if (a.eta < 7) RED else if (a.eta < 13) AMBER else WHITE)
        else if (t > 24) RED else if (t > 13) AMBER else WHITE
    }

    /** m — размер подписей: при отдалении карты они не должны мельчать. */
    fun draw(g: Pen, sel: Int?, m: Float) {
        val picked = sim.plane(sel)
        if (sim.snow > 0.05)
            for (r in f.runways) {
                val c = ((sim.snow * 0.75 * 255).toLong() shl 24) or 0xF4F8FC
                g.line(r.a.x.toFloat(), r.a.y.toFloat(), r.b.x.toFloat(), r.b.y.toFloat(), 15f, c)
            }
        if (sim.time < sim.closedUntil) closed(g, m)
        sim.repair?.second?.let { (a, b) ->
            for (k in listOf(0.25, 0.5, 0.75)) {
                val p = a + (b - a) * k
                val x = p.x.toFloat()
                val y = p.y.toFloat()
                g.line(x - 7, y - 7, x + 7, y + 7, 3f, 0xFFFF8A2B)
                g.line(x - 7, y + 7, x + 7, y - 7, 3f, 0xFFFFF4E0)
            }
        }
        if (sim.x.dark && night)
            for (r in f.runways) g.line(
                r.a.x.toFloat(),
                r.a.y.toFloat(),
                r.b.x.toFloat(),
                r.b.y.toFloat(),
                21f,
                0xD0070D14,
            )
        sim.shut?.let { s ->
            val x = s.p.x.toFloat()
            val y = s.p.y.toFloat()
            g.box(x - 15, y - 15, 30f, 30f, 4f, 0x66E5484D)
            g.line(x - 9, y - 9, x + 9, y + 9, 3f, RED)
            g.line(x - 9, y + 9, x + 9, y - 9, 3f, RED)
        }
        if (picked != null) {
            stands(g, picked, m)
            if (ways.isEmpty()) route(g, picked)
            else
                for ((i, w) in ways.withIndex().reversed()) {
                    val o = (i - 1) * 2.2f
                    for (k in 1 until w.pts.size) {
                        val a = w.pts[k - 1]
                        val b = w.pts[k]
                        g.line(
                            a.x.toFloat() + o,
                            a.y.toFloat() + o,
                            b.x.toFloat() + o,
                            b.y.toFloat() + o,
                            2.8f,
                            WAYS[i],
                        )
                    }
                }
        }
        site(g)
        wet(g)
        tracks(g)
        ground5(g, m)
        for (c in sim.cars) car(g, c.p.x.toFloat(), c.p.y.toFloat(), c.hdg.toFloat(), c.plow)
        hazards(g)
        val order = sim.planes.filter { it.st != St.DONE }.sortedBy { it.lift }
        for (a in order) if (a.st == St.STAND) service(g, a)
        for (a in order) shade(g, a)
        for (a in order) plane(g, a, a.id == sel)
        for (h in sim.x.helis) heli(g, h)
        hops(g)
        crash(g)
        lights(g)
        weather(g)
        river(g)
        sky5(g, m)
        exits(g, picked, m)
        labels(g, order, sel, m)
    }

    /** Поверх объёмного вида: только то, чего нет в самой модели. */
    fun overlay(
        g: Pen,
        sel: Int?,
        m: Float,
        ring: Boolean = true,
        /** Борт, в котором сидим. */
        me: Int = -1,
    ) {
        val picked = sim.plane(sel)
        if (sim.time < sim.closedUntil && sim.z.smoke == null) closed(g, m)
        sim.repair?.second?.let { (a, b) ->
            for (k in listOf(0.25, 0.5, 0.75)) {
                val p = a + (b - a) * k
                val x = p.x.toFloat()
                val y = p.y.toFloat()
                g.line(x - 7, y - 7, x + 7, y + 7, 3f, 0xFFFF8A2B)
                g.line(x - 7, y + 7, x + 7, y - 7, 3f, 0xFFFFF4E0)
            }
        }
        sim.shut?.let { s ->
            val x = s.p.x.toFloat()
            val y = s.p.y.toFloat()
            g.line(x - 9, y - 9, x + 9, y + 9, 3f, RED)
            g.line(x - 9, y + 9, x + 9, y - 9, 3f, RED)
        }
        if (picked != null) {
            stands(g, picked, m)
            if (ways.isEmpty()) route(g, picked)
            else
                for ((i, w) in ways.withIndex().reversed()) {
                    val o = (i - 1) * 2.2f
                    for (k in 1 until w.pts.size) {
                        val a = w.pts[k - 1]
                        val b = w.pts[k]
                        g.line(
                            a.x.toFloat() + o,
                            a.y.toFloat() + o,
                            b.x.toFloat() + o,
                            b.y.toFloat() + o,
                            2.2f,
                            WAYS[i],
                        )
                    }
                }
            if (ring) {
                g.up = (picked.lift * 75).toFloat() + 3
                g.circle(
                    picked.p.x.toFloat(),
                    picked.p.y.toFloat(),
                    size(picked) * 0.6f,
                    0xFFFFFFFF,
                    0.8f,
                )
                g.up = 0f
            }
        }
        for (h in sim.x.haz) if (h.handled)
            g.circle(h.p.x.toFloat(), h.p.y.toFloat(), 11f, 0xFF6BE59C, 1.2f)
        else g.circle(h.p.x.toFloat(), h.p.y.toFloat(), 9f, AMBER, 1f)
        exits(g, picked, m)
        labels(
            g,
            sim.planes.filter { it.st != St.DONE && it.id != me }.sortedBy { it.lift },
            sel,
            m,
        )
    }

    // ---------- Земля и погода ----------
    var geo: Geo? = null
    private val puddles by lazy {
        val r = java.util.Random(7)
        val e = f.edges
        List(26) {
            val q = e[r.nextInt(e.size)]
            val p = q.a + (q.b - q.a) * r.nextDouble()
            floatArrayOf(
                p.x.toFloat() + r.nextInt(15) - 7,
                p.y.toFloat() + r.nextInt(15) - 7,
                2.2f + r.nextFloat() * 3.6f,
                r.nextFloat(),
            )
        } +
            List(9) {
                val w = f.runways[r.nextInt(f.runways.size)]
                val p = w.at(w.len * r.nextDouble())
                floatArrayOf(
                    p.x.toFloat() + r.nextInt(11) - 5,
                    p.y.toFloat(),
                    2f + r.nextFloat() * 2.4f,
                    r.nextFloat(),
                )
            }
    }

    private fun wet(g: Pen) {
        if (sim.wx != Wx.RAIN && sim.wx != Wx.STORM) return
        val a = min(1.0, sim.time / 25).toFloat()
        val t = (System.nanoTime() / 1e9 % 1000).toFloat()
        for ((i, p) in puddles.withIndex()) {
            val c =
                ((a * if (night) 44 else 62).toLong() shl 24) or if (night) 0x7C93AAL else 0xC9DAE4L
            for (k in 0..2) g.circle(
                p[0] + (k - 1) * p[2] * 0.8f,
                p[1] + (k % 2) * p[2] * 0.35f,
                p[2] * (1 - 0.18f * abs(k - 1)),
                c,
            )
            if (night) {
                g.line(
                    p[0] + 0.6f,
                    p[1] - p[2] * 0.6f,
                    p[0] + 0.6f,
                    p[1] + p[2] * 0.7f,
                    0.8f,
                    0x55FFE2A8,
                )
            } else
                g.circle(
                    p[0] - p[2] * 0.3f,
                    p[1] - p[2] * 0.25f,
                    p[2] * 0.4f,
                    ((a * 70).toLong() shl 24) or 0xFFFFFF,
                )
            val q = (t * 1.4f + p[3] * 5) % 1f
            g.circle(
                p[0],
                p[1],
                q * p[2] * 0.9f,
                (((1 - q) * if (night) 50 else 100).toLong() shl 24) or 0xFFFFFF,
                0.35f,
            )
        }
    }

    /** Колеи на снегу: где проехали, там темнее. */
    private val trail = ArrayDeque<FloatArray>()
    private val lastAt = HashMap<Int, V>()

    private fun tracks(g: Pen) {
        if (sim.snow < 0.1 && sim.wx != Wx.SNOW) {
            if (trail.isNotEmpty()) {
                trail.clear()
                lastAt.clear()
            }
            return
        }
        for (a in sim.planes) if (
            a.lift < 0.01 &&
                (a.st == St.TAXI_IN ||
                    a.st == St.TAXI_OUT ||
                    a.st == St.ROLLOUT ||
                    a.st == St.TAKEOFF ||
                    a.st == St.PUSH)
        ) {
            val l = lastAt[a.id]
            if (l == null) lastAt[a.id] = a.p
            else if ((a.p - l).len() > 6) {
                if ((a.p - l).len() < 40)
                    trail.addLast(
                        floatArrayOf(
                            l.x.toFloat(),
                            l.y.toFloat(),
                            a.p.x.toFloat(),
                            a.p.y.toFloat(),
                            (a.size.len * 0.085).toFloat(),
                            sim.time.toFloat(),
                        )
                    )
                lastAt[a.id] = a.p
            }
        }
        while (trail.size > 420) trail.removeFirst()
        for (q in trail) {
            val dx = q[2] - q[0]
            val dy = q[3] - q[1]
            val l = hypot(dx, dy)
            val nx = -dy / l * q[4]
            val ny = dx / l * q[4]
            val al = (0.55f * (1 - (sim.time.toFloat() - q[5]) / 160f)).coerceIn(0f, 0.55f)
            if (al <= 0.02f) continue
            val c = ((al * 255).toLong() shl 24) or 0x6F7A84
            g.line(q[0] + nx, q[1] + ny, q[2] + nx, q[3] + ny, 1.1f, c)
            g.line(q[0] - nx, q[1] - ny, q[2] - nx, q[3] - ny, 1.1f, c)
            g.line(q[0], q[1], q[2], q[3], 0.8f, c)
        }
        val t = (System.nanoTime() / 1e9 % 1000).toFloat()
        val w = f.w.toFloat()
        val h = f.h.toFloat()
        fun fr(v: Float) = v - floor(v)
        for (i in 0 until 22) {
            val y = fr(i * 0.618f) * h
            val x = fr(i * 0.37f + t * (0.04f + i % 4 * 0.008f)) * (w + 80) - 40
            for (j in 0..2) {
                val x0 = x - j * 11
                g.line(
                    x0,
                    y + sin(t + i + j) * 1.6f,
                    x0 + 11,
                    y + sin(t + i + j - 1) * 1.6f,
                    1.8f - j * 0.4f,
                    ((70 - j * 18).toLong() shl 24) or 0xFFFFFF,
                )
            }
        }
    }

    /** Огни поля: на закате загораются один за другим, на рассвете так же гаснут. */
    private fun lights(g: Pen) {
        val l = geo?.lamps ?: return
        val d = dark
        if (d < 0.2f || d > 0.86f) return
        val fade = if (d > 0.7f) 1 - (d - 0.7f) / 0.16f else 1f
        for ((i, q) in l.withIndex()) {
            val a = ((d - 0.24f - 0.3f * i / l.size) / 0.03f).coerceIn(0f, 1f) * fade
            if (a <= 0.02f || sim.x.dark) continue
            val c =
                when (q.second) {
                    'g' -> 0x7BFF7BL
                    'r' -> 0xFF5A4AL
                    'b' -> 0x6FA8FFL
                    else -> 0xFFF3C8L
                }
            g.circle(q.first[0], q.first[1], 2.6f, ((a * 70).toLong() shl 24) or c)
            g.circle(q.first[0], q.first[1], 0.9f, ((a * 255).toLong() shl 24) or c)
        }
    }

    private fun river(g: Pen) {
        if (
            sim.airport.id != "oms" && sim.airport.id != "o57" ||
                dark !in 0.12f..0.92f && sim.wx != Wx.FOG
        )
            return
        val t = (System.nanoTime() / 1e9 % 10000).toFloat()
        val w = f.w.toFloat()
        for (i in 0 until 7) {
            val x = (i * 0.31f + t * 0.004f).let { it - floor(it) } * (w + 160) - 80
            g.img("fog", x, f.h.toFloat() - 18 + i % 3 * 9, 110f + i % 3 * 30, i * 50f, 0.5f)
        }
    }

    // ---------- Грунтовая полоса и авария ----------
    private fun hops(g: Pen) {
        for (h in sim.z.hops) {
            val (k, l) = h.sprite.split('|')
            val n = "${k}_${sprite[l] ?: "own"}"
            val s = h.len * (1 + h.lift.toFloat() * 0.55f) * 1.04f
            val x = h.p.x.toFloat()
            val y = h.p.y.toFloat()
            val d = 1.6f + h.lift.toFloat() * 70
            g.img(n, x + d, y + d * 0.8f, s, h.hdg.toFloat(), 0.32f, 1f, true)
            if (h.st == 2 || h.st == 5 && h.lift < 0.05) {
                val a = Math.toRadians(h.hdg)
                for (i in 1..5) g.circle(
                    x - sin(a).toFloat() * i * 7,
                    y + cos(a).toFloat() * i * 7,
                    2.5f + i,
                    ((80 - i * 12).toLong() shl 24) or if (sim.snow > 0.1) 0xF4F8FC else 0xB9A67A,
                )
            }
            g.img(n, x, y, s, h.hdg.toFloat(), 1f, if (night) 0.8f else 1f)
        }
    }

    private fun crash(g: Pen) {
        val c = sim.z.smoke ?: return
        val (k, l) = c.sprite.split('|')
        val x = c.p.x.toFloat()
        val y = c.p.y.toFloat()
        val t = (System.nanoTime() / 1e9 % 1000).toFloat()
        val a = Math.toRadians(c.hdg)
        val fx = sin(a).toFloat()
        val fy = -cos(a).toFloat()
        g.line(x - fx * 60, y - fy * 60, x, y, 2.4f, 0x885A4A3A)
        g.img(
            "${k}_${sprite[l] ?: "own"}",
            x,
            y,
            c.len * 1.04f,
            c.hdg.toFloat(),
            1f,
            if (night) 0.8f else 1f,
        )
        val nx = x + fx * c.len * 0.42f
        val ny = y + fy * c.len * 0.42f
        if (c.outAt < 1e11) {
            for (s in listOf(-1, 1)) for (o in listOf(0.16f, -0.12f)) {
                val sx = x + fx * c.len * o
                val sy = y + fy * c.len * o
                g.line(
                    sx - fy * s * 2.5f,
                    sy + fx * s * 2.5f,
                    sx - fy * s * 8.5f,
                    sy + fx * s * 8.5f,
                    1.8f,
                    0xFFE8B32C,
                )
            }
            for (i in 0 until min(60, c.out / 3)) {
                val q = i * 2.4f
                val r = 10f + i * 0.45f
                val sd = if (i % 2 == 0) 1 else -1
                g.circle(
                    x - fy * sd * r + sin(q) * 3,
                    y + fx * sd * r + cos(q) * 5,
                    0.95f,
                    listOf(0xFFC5352C, 0xFF2B4F7D, 0xFFE3B341, 0xFF3F6B4A, 0xFFD9DCDC)[i % 5],
                )
            }
        }
        val f0 = c.fire.toFloat()
        if (f0 > 0) {
            for (i in 0..8) {
                val q = (t * 0.5f + i * 0.111f) % 1f
                g.circle(
                    nx + q * 26 + sin(i * 2f) * 3,
                    ny + q * 18,
                    3f + q * 11,
                    (((1 - q) * 130 * f0).toLong() shl 24) or 0x2B3033,
                )
            }
            for (i in 0..4) g.circle(
                nx + sin(t * 9 + i) * 2.4f,
                ny + cos(t * 7 + i) * 2.4f,
                2.6f,
                ((210 * f0).toLong() shl 24) or if (i % 2 == 0) 0xFF8A2B else 0xFFD24D,
            )
        }
        for (p in c.trucks) {
            val px = p.x.toFloat()
            val py = p.y.toFloat()
            val h = heading(p, c.p)
            val q = Math.toRadians(h)
            val dx = sin(q).toFloat()
            val dy = -cos(q).toFloat()
            g.line(px - dx * 4, py - dy * 4, px + dx * 4, py + dy * 4, 4.4f, 0xFFD02E24)
            g.line(px + dx * 2.4f, py + dy * 2.4f, px + dx * 3.6f, py + dy * 3.6f, 3.4f, 0xFFF4F6F6)
            if (t % 0.5f < 0.25f) g.circle(px, py, 1.6f, 0xFF8FC7FF)
            if ((p - c.p).len() < 32 && f0 > 0)
                for (i in 1..6) g.circle(
                    px + dx * (4 + i * 3.4f),
                    py + dy * (4 + i * 3.4f),
                    0.8f + i * 0.3f,
                    0xAAEAF3F8,
                )
        }
    }

    /** Съезды для выбранного садящегося: зелёный — успеет, жёлтый — на пределе, красный — нет. */
    private fun exits(g: Pen, a: Plane?, m: Float) {
        // Буквы рулёжек видны всегда, как таблички у настоящей полосы.
        val busy = a != null && sim.z.exits(a).isNotEmpty()
        if (!busy)
            for ((e, c) in f.gates) {
                val x = e.hold.x.toFloat()
                val y = e.hold.y.toFloat() - 11f
                val w = 11f * m
                g.pin(e.hold.x.toFloat(), e.hold.y.toFloat(), -9)
                g.box(x - w / 2, y - w / 2, w, w, 2f * m, 0xE0151A1E)
                g.text("$c", x, y, 9f * m, 0xFFFFD23F)
                g.unpin()
            }
        if (a == null) return
        for ((e, k) in sim.z.exits(a)) {
            val r = a.rwy
            val p = r.at(e.s)
            val x = p.x.toFloat()
            val y = p.y.toFloat()
            val c =
                when (k) {
                    0 -> GOOD
                    1 -> AMBER
                    else -> RED
                }
            val on = a.want === e
            g.line(
                x,
                y,
                e.hold.x.toFloat(),
                e.hold.y.toFloat(),
                if (on) 5f else 3f,
                (c and 0xFFFFFF) or if (on) 0xFF000000 else 0xAA000000,
            )
            val t = sim.z.letter(a, e)
            val z = 9f * m
            val hx = e.hold.x.toFloat()
            val hy = e.hold.y.toFloat()
            g.pin(hx, hy, a.id)
            g.circle(hx, hy, z, c)
            if (on) g.circle(hx, hy, z, 0xFFFFFFFF, 1.6f * m)
            g.text(t, hx, hy, 12f * m, if (c == AMBER) 0xFF14202B else 0xFFFFFFFF)
            g.unpin()
        }
    }

    fun hitExit(a: Plane, x: Float, y: Float, reach: Float) =
        sim.z
            .exits(a)
            .map { it.first to hypot(it.first.hold.x - x, it.first.hold.y - y) }
            .filter { it.second < reach }
            .minByOrNull { it.second }
            ?.first

    /** Стройка нового терминала в Казани: растёт от смены к смене. */
    private fun site(g: Pen) {
        if (sim.airport.id != "kzn" || build <= 0f) return
        val x = 146f
        val y = 545f
        val b = build.coerceAtMost(1f)
        g.box(x - 4, y - 4, 66f, 48f, 2f, if (b < 1) 0xFFB79C6E else 0xFFB9BFC1)
        if (b < 1) {
            for (i in 0..5) {
                val q = (i / 5f)
                if (q <= b * 1.6f)
                    for (k in 0..2) g.box(
                        x + 2 + i * 10.4f,
                        y + 3 + k * 16,
                        2.6f,
                        2.6f,
                        0f,
                        0xFF6E7478,
                    )
            }
        }
        val w = 58f * ((b - 0.25f) / 0.75f).coerceIn(0f, 1f)
        if (w > 2) {
            g.box(x + 3, y + 5, w, 38f, 2f, 0x55000000)
            g.box(x, y, w, 38f, 2f, 0xFFDDE5E8)
            var i = 0
            while (i * 8f + 4 < w) {
                g.box(x + i * 8f + 1, y + 3, 4f, 32f, 0f, 0xFF7FB2C8)
                i++
            }
        }
        if (b < 1) {
            val a = (System.nanoTime() / 1e9 * 0.18).toFloat()
            val cx = x + 48
            val cy = y + 40
            val dx = cos(a) * 34
            val dy = sin(a) * 34
            g.line(
                cx - dx * 0.3f + 6,
                cy - dy * 0.3f + 6,
                cx + dx + 6,
                cy + dy + 6,
                2.4f,
                0x44000000,
            )
            g.line(cx - dx * 0.3f, cy - dy * 0.3f, cx + dx, cy + dy, 2.2f, 0xFFE9B22F)
            g.circle(cx, cy, 2.6f, 0xFFB9831A)
        } else g.text("НОВЫЙ", x + 29, y + 19, 8f, 0xFF2C5A78)
    }

    /** Огни линии ожидания, плановые работы на полосе. */
    private fun ground5(g: Pen, m: Float) {
        val y5 = sim.y
        if (sim.has(Rule.STOPBAR)) {
            val h = f.hold
            val e = f.edges.lastOrNull { it.b == h }
            if (e != null) {
                val d = (e.b - e.a).let { it * (1 / it.len()) }
                for (k in -4..4) {
                    val x = (h.x - d.y * k * 2.1).toFloat()
                    val y = (h.y + d.x * k * 2.1).toFloat()
                    if (y5.bars) g.circle(x, y, 2.4f, (RED and 0xFFFFFF) or 0x55000000)
                    g.circle(x, y, 1.15f, if (y5.bars) RED else 0xFF4A5357)
                }
            }
        }
        val w = y5.works ?: return
        if (y5.working) {
            g.line(
                w.a.x.toFloat(),
                w.a.y.toFloat(),
                w.b.x.toFloat(),
                w.b.y.toFloat(),
                17f,
                0x44FF8A2B,
            )
            for (k in listOf(0.22, 0.5, 0.78)) {
                val p = w.at(w.len * k)
                car(g, p.x.toFloat() - 3, p.y.toFloat(), heading(w.a, w.b).toFloat(), false)
                g.circle(p.x.toFloat() + 4, p.y.toFloat() + 5, 1.5f, 0xFFE0662B)
                g.circle(p.x.toFloat() + 4, p.y.toFloat() - 6, 1.5f, 0xFFE0662B)
            }
        } else {
            val p = w.at(w.len * 0.5)
            val s = "работы через ${ceil(y5.worksFrom - sim.time).toInt()} с"
            val z = g.textW(s, 11f * m) + 10 * m
            g.pin(p.x.toFloat(), p.y.toFloat(), 0)
            g.box(p.x.toFloat() - z / 2, p.y.toFloat() - 8 * m, z, 16 * m, 5 * m, AMBER)
            g.text(s, p.x.toFloat(), p.y.toFloat(), 11f * m, 0xFF14202B)
            g.unpin()
        }
    }

    /** Пилотажная группа и салют. */
    private fun sky5(g: Pen, m: Float) {
        val s = sim.y.show
        if (s >= 0) {
            val k = (s / 11).toFloat()
            val bx = f.w.toFloat() * (-0.35f + 1.7f * k)
            val by = f.h.toFloat() * (0.92f - 0.72f * k)
            val dx = 0.55f
            val dy = -0.835f * 0.8f
            g.up = 40f
            for ((i, c) in
                listOf(
                        0 to 0xFFFFFFFF,
                        1 to 0xFF3B7DD8,
                        2 to 0xFFE5484D,
                        3 to 0xFF3B7DD8,
                        4 to 0xFFE5484D,
                    )
                    .withIndex()) {
                val row = (i + 1) / 2
                val sd = if (i % 2 == 0) 1 else -1
                val x = bx - dx * row * 24 + dy * sd * row * 20
                val y = by - dy * row * 24 - dx * sd * row * 20
                for (q in 1..16) g.circle(
                    x - dx * q * 13,
                    y - dy * q * 13,
                    2.2f + q * 0.55f,
                    ((150 - q * 8).toLong() shl 24) or (c.second and 0xFFFFFF),
                )
                g.img("jet_own", x + 9, y + 12, 25f, 41f, 0.3f, 1f, true)
                g.img("jet_own", x, y, 25f, 41f)
                g.img("jet_own2", x, y, 25f, 41f, 1f, 1f, false, 0xFFD33B32)
            }
            g.up = 0f
        }
        if (sim.setup.theme == Theme.NEWYEAR) {
            val t = System.nanoTime() / 1e9
            for (i in 0..3) {
                val p = (t * 0.45 + i * 0.27) % 1.0
                val n = (t * 0.45 + i * 0.27).toInt() * 7 + i * 13
                val x = f.w.toFloat() * (0.12f + (n * 37 % 76) / 100f)
                val y = f.h.toFloat() * (0.05f + (n * 53 % 22) / 100f)
                val c = listOf(0xFFFFD24D, 0xFFFF6B6B, 0xFF7BE0A4, 0xFF8FC7FF)[n % 4]
                val r = (sqrt(p) * 34).toFloat()
                val al = ((1 - p) * 230).toLong() shl 24
                g.up = 30f
                for (k in 0 until 14) {
                    val a = k * 0.4488f
                    g.circle(
                        x + cos(a) * r,
                        y + sin(a) * r + (p * p * 10).toFloat(),
                        1.7f,
                        al or (c and 0xFFFFFF),
                    )
                    g.circle(x + cos(a) * r * 0.6f, y + sin(a) * r * 0.6f, 1.1f, al or 0xFFFFFF)
                }
                g.up = 0f
            }
        }
    }

    fun car(g: Pen, x: Float, y: Float, hdg: Float, plow: Boolean) {
        val h = Math.toRadians(hdg.toDouble())
        val fx = sin(h).toFloat()
        val fy = -cos(h).toFloat()
        val rx = -fy
        val ry = fx
        for (k in if (plow) listOf(-1, 0, 1) else listOf(0)) {
            val cx = x + rx * k * 6 - fx * (k + 1) * 4
            val cy = y + ry * k * 6 - fy * (k + 1) * 4
            g.line(cx - fx * 3.5f, cy - fy * 3.5f, cx + fx * 3.5f, cy + fy * 3.5f, 4.6f, 0xFF9C5A12)
            g.line(cx - fx * 3.4f, cy - fy * 3.4f, cx + fx * 3.4f, cy + fy * 3.4f, 3.8f, 0xFFFFA62B)
            if (plow)
                g.line(
                    cx + fx * 5.5f - rx * 3.4f,
                    cy + fy * 5.5f - ry * 3.4f,
                    cx + fx * 5.5f + rx * 3.4f,
                    cy + fy * 5.5f + ry * 3.4f,
                    1.8f,
                    0xFFE4E9EC,
                )
            if ((System.nanoTime() / 1_000_000 + k * 200) % 700 < 350)
                g.circle(cx, cy, 1.8f, 0xFFFFF3B0)
        }
    }

    private fun hazards(g: Pen) {
        val t = System.nanoTime() / 1e9
        for (h in sim.x.haz) {
            val x = h.p.x.toFloat()
            val y = h.p.y.toFloat()
            val s = sin(t * 7).toFloat()
            val d = if (h.v.x > 0) 1 else -1
            when (h.kind) {
                "fod" -> {
                    g.line(x - 2.4f, y + 1.4f, x + 2.6f, y - 1f, 2.6f, 0xFF15191C)
                    g.line(x - 2f, y + 1f, x + 1.4f, y - 1f, 1.2f, 0xFFB9A37A)
                }
                "lamp" ->
                    if (night) {
                        g.circle(x, y, 17f, 0x55050B12)
                        g.circle(x, y, 12f, 0xB0050B12)
                        if (t % 1.6 < 0.16) g.circle(x, y, 1.6f, 0xFFFFD27A)
                    }
                "drone" -> {
                    g.up = 14f
                    for (a in -1..1 step 2) for (b in -1..1 step 2) {
                        g.line(x, y, x + a * 4f, y + b * 4f, 1f, 0xFF20262A)
                        g.circle(x + a * 4f, y + b * 4f, 2.4f, 0x99D9E2E6)
                    }
                    g.circle(x, y, 2f, 0xFF20262A)
                    if (t % 0.8 < 0.3) g.circle(x, y, 1.1f, RED)
                    g.up = 0f
                }
                "man" -> {
                    g.line(x, y - 1.6f, x, y + 1.6f, 2.6f, 0xFFE0662B)
                    g.circle(x, y - 3.4f, 1.5f, 0xFFE8C6A2)
                    g.line(x, y + 1.6f, x + s * 1.4f, y + 4.4f, 1.1f, 0xFF27323A)
                    g.line(x, y + 1.6f, x - s * 1.4f, y + 4.4f, 1.1f, 0xFF27323A)
                }
                else -> {
                    val m = if (h.kind == "moose") 1.45f else 0.85f
                    val c = if (h.kind == "moose") 0xFF5A3D27 else 0xFFB98B55
                    g.line(x - 3.2f * m, y, x + 3.2f * m, y, 3f * m, c)
                    g.line(
                        x + d * 3.4f * m,
                        y - 1f * m,
                        x + d * 5.6f * m,
                        y - 2.6f * m,
                        1.9f * m,
                        c,
                    )
                    for (k in listOf(-2.6f, 2.6f)) {
                        g.line(
                            x + k * m,
                            y + 1f * m,
                            x + (k + s * 0.8f) * m,
                            y + 4.2f * m,
                            0.9f * m,
                            c,
                        )
                    }
                    if (h.kind == "moose") {
                        g.line(
                            x + d * 5.4f * m,
                            y - 3f * m,
                            x + d * 3f * m,
                            y - 6f * m,
                            1f,
                            0xFFD9C49A,
                        )
                        g.line(
                            x + d * 5.4f * m,
                            y - 3f * m,
                            x + d * 7.8f * m,
                            y - 6f * m,
                            1f,
                            0xFFD9C49A,
                        )
                    }
                }
            }
            h.car?.let { c ->
                car(g, c.x.toFloat(), c.y.toFloat(), heading(c, h.p).toFloat(), false)
            }
            if (h.handled) g.circle(x, y, 11f, 0xFF6BE59C, 1.6f)
        }
    }

    private fun heli(g: Pen, h: Heli) {
        val x = h.p.x.toFloat()
        val y = h.p.y.toFloat()
        val z = h.lift.toFloat()
        val a = Math.toRadians(h.hdg)
        val fx = sin(a).toFloat()
        val fy = -cos(a).toFloat()
        val rx = -fy
        val ry = fx
        val o = 2 + z * 18
        g.line(x + o - fx * 7, y + o - fy * 7, x + o + fx * 5, y + o + fy * 5, 5f, 0x55000000)
        g.up = z * 30
        g.line(x, y, x - fx * 12, y - fy * 12, 1.7f, 0xFFB03A2C)
        g.line(
            x - fx * 12 - rx * 2.6f,
            y - fy * 12 - ry * 2.6f,
            x - fx * 12 + rx * 2.6f,
            y - fy * 12 + ry * 2.6f,
            1f,
            0xFF2B3338,
        )
        g.line(x - fx * 3, y - fy * 3, x + fx * 4, y + fy * 4, 6.2f, 0xFF8E2C20)
        g.line(x - fx * 3, y - fy * 3, x + fx * 4, y + fy * 4, 5f, 0xFFD9493A)
        g.line(x + fx * 4, y + fy * 4, x + fx * 5.2f, y + fy * 5.2f, 3.4f, 0xFF1F2F3A)
        val w = if (h.st == 2) 0.4 else System.nanoTime() / 2.4e7
        if (h.st != 2) g.circle(x, y, 13f, 0x33DCE6EA)
        for (k in 0..1) {
            val q = w + k * PI / 2
            val dx = (cos(q) * 13).toFloat()
            val dy = (sin(q) * 13).toFloat()
            g.line(x - dx, y - dy, x + dx, y + dy, 0.9f, 0xAA1B2328)
        }
        g.up = 0f
    }

    private fun weather(g: Pen) {
        val t = (System.nanoTime() / 1e9 % 1000).toFloat()
        val w = f.w.toFloat()
        val h = f.h.toFloat()
        fun fr(v: Float) = v - floor(v)
        when (sim.wx) {
            Wx.SNOW ->
                for (i in 0 until 90) {
                    val sp = 0.05f + (i % 7) * 0.012f
                    g.circle(
                        fr(i * 0.618f + 0.02f * sin(t + i)) * w,
                        fr(i * 0.371f + t * sp) * h,
                        0.9f + (i % 3) * 0.45f,
                        0xCCFFFFFF,
                    )
                }
            Wx.RAIN -> {
                g.box(0f, 0f, w, h, 0f, 0x2A101C2A)
                for (i in 0 until 80) {
                    val x = fr(i * 0.618f) * w
                    val y = fr(i * 0.371f + t * (1.1f + (i % 5) * 0.12f)) * h
                    if (g.turned) {
                        val x2 = w - fr(i * 0.371f + t * (1.1f + (i % 5) * 0.12f)) * w
                        val y2 = fr(i * 0.618f) * h
                        g.line(x2, y2, x2 - 9f, y2 - 1.6f, 0.7f, 0x88D6E6F2)
                    } else g.line(x, y, x - 1.6f, y + 9f, 0.7f, 0x88D6E6F2)
                }
            }
            Wx.FOG -> {
                g.box(0f, 0f, w, h, 0f, 0x4CE6EBEE)
                for (i in 0 until 9) g.img(
                    "fog",
                    fr(i * 0.37f + t * 0.006f) * (w + 260) - 130,
                    fr(i * 0.73f) * h,
                    300f + (i % 4) * 60,
                    i * 40f,
                    0.85f,
                )
            }
            else -> {}
        }
        if (sim.wx == Wx.STORM) {
            for (i in 0 until 60) {
                val x = fr(i * 0.618f) * w
                val y = fr(i * 0.371f + t * (1.2f + (i % 5) * 0.12f)) * h
                g.line(x, y, x - 2.4f, y + 9f, 0.7f, 0x66D6E6F2)
            }
        }
        sim.x.stormP?.let { p ->
            val r = sim.x.stormR.toFloat()
            val x = p.x.toFloat()
            val y = p.y.toFloat()
            g.up = 60f
            for (i in 0 until 9) {
                val a = i * 0.7f + t * 0.03f
                val q = if (i == 0) 0f else r * 0.52f
                g.img("fog", x + cos(a) * q, y + sin(a) * q, r * 1.45f, i * 40f, 0.62f, 1f, true)
            }
            g.up = 0f
            g.circle(x, y, r, 0x99B08BD0, 1.4f)
            val z = t % 4.3f
            if (z < 0.22f && z % 0.11f < 0.07f) {
                val s = (t / 4.3f).toInt()
                var lx = x + ((s * 37) % 60 - 30)
                var ly = y - r * 0.5f
                g.circle(lx, ly + 20, r * 0.7f, 0x33FFFFFF)
                for (k in 0 until 6) {
                    val nx = lx + ((s * 13 + k * 29) % 22 - 11)
                    val ny = ly + r * 0.17f
                    g.line(lx, ly, nx, ny, 2f, 0xFFFDF6D8)
                    lx = nx
                    ly = ny
                }
            }
        }
        if (sim.x.gust)
            for (i in 0 until 26) {
                val y = fr(i * 0.618f) * h
                val x = fr(i * 0.37f + t * (0.7f + i % 4 * 0.1f)) * (w + 80) - 40
                g.line(x, y, x + 26 + i % 3 * 8, y - 1.5f, 0.9f, 0x77FFFFFF)
            }
    }

    /** Кадр записи для разбора. */
    fun replay(g: Pen, fr: Frame, who: Set<Int>, m: Float) {
        for (k in fr.marks) if (k.sprite != "car") {
            val (t, al) = k.sprite.split("|")
            val n = "${t}_${sprite[al] ?: "own"}"
            val s = k.len * (1 + k.lift * 0.55f) * 1.04f
            val d = 1.6f + k.lift * 70
            g.img(n, k.x + d, k.y + d * 0.8f, s, k.hdg, 0.35f, 1f, true)
            g.img(n, k.x, k.y, s, k.hdg, 1f, if (night) 0.8f else 1f)
        } else car(g, k.x, k.y, k.hdg, false)
        for (k in fr.marks) {
            val on = k.id in who
            if (on) g.circle(k.x, k.y, k.len * 0.68f, RED, 2.2f)
            val w = g.textW(k.code, 10f * m) + 7 * m
            g.box(k.x - w / 2, k.y + k.len * 0.5f, w, 13 * m, 3 * m, if (on) RED else 0xB014202B)
            g.text(k.code, k.x, k.y + k.len * 0.5f + 6.5f * m, 10f * m, 0xFFFFFFFF)
        }
    }

    private fun closed(g: Pen, m: Float) {
        for (r in f.runways) if (r.land || r.dep) {
            g.line(
                r.a.x.toFloat(),
                r.a.y.toFloat(),
                r.b.x.toFloat(),
                r.b.y.toFloat(),
                17f,
                0x55E5484D,
            )
            for (k in listOf(0.2, 0.5, 0.8)) {
                val p = r.at(r.len * k)
                val x = p.x.toFloat()
                val y = p.y.toFloat()
                g.line(x - 7, y - 7, x + 7, y + 7, 3.4f, RED)
                g.line(x - 7, y + 7, x + 7, y - 7, 3.4f, RED)
            }
        }
    }

    private fun stands(g: Pen, a: Plane, m: Float) {
        val opt = sim.options(a)
        if (opt.isEmpty() || a.stand != null && a.st != St.FINAL && a.st != St.ROLLOUT) return
        val pulse = (0.5 + 0.5 * sin(System.nanoTime() / 2.2e8)).toFloat()
        for (s in opt) {
            val r = if (s.big) 20f else 15.5f
            val x = s.p.x.toFloat()
            val y = s.p.y.toFloat()
            val on = a.stand === s
            g.box(
                x - r,
                y - r,
                2 * r,
                2 * r,
                5f,
                if (on) (GOOD and 0xFFFFFF) or 0xCC000000 else (GOOD and 0xFFFFFF) or 0x88000000,
            )
            g.box(
                x - r,
                y - r,
                2 * r,
                2 * r,
                5f,
                if (pulse > 0.5f) 0xFFD6FFE4 else 0xFF6BE59C,
                1.6f,
            )
            g.text(s.id, x, y, 11f * m, 0xFFFFFFFF)
        }
    }

    private fun route(g: Pen, a: Plane) {
        if (a.st != St.TAXI_IN && a.st != St.TAXI_OUT || a.path.size < 2) return
        var last: V? = null
        for (i in a.path.indices) if (a.len[i] > a.s + 10) {
            val p = a.path[i]
            last?.let {
                g.line(
                    it.x.toFloat(),
                    it.y.toFloat(),
                    p.x.toFloat(),
                    p.y.toFloat(),
                    2.6f,
                    0xDDFFFFFF,
                )
            }
            last = p
        }
        last?.let { g.circle(it.x.toFloat(), it.y.toFloat(), 4f, 0xFFFFFFFF) }
    }

    private fun size(a: Plane) = (a.size.len * (1 + a.lift * 0.55) * 1.04).toFloat()

    private fun service(g: Pen, a: Plane) {
        if (sim.time >= a.doneAt) thing(g, Crowd.link(sim, a))
        if (sim.time < a.iceUntil) {
            val q = (System.nanoTime() / 1e9 * 1.2 % 1).toFloat()
            for (k in listOf(-1, 1)) {
                val x = a.p.x.toFloat() + k * 17
                val y = a.p.y.toFloat() + 9 - 18 * q
                g.line(x, y, x - k * 9, y - 1, 1.2f, 0xFFE8B32C)
                g.line(x, y - 4, x, y + 4, 4f, 0xFFF2F2EE)
                g.circle(x - k * 11, y - 1, 5f, 0x88FF9A3C)
            }
        }
        thing(g, Crowd.at(sim, a))
    }

    private fun thing(g: Pen, l: List<Thing>) {
        for (q in l) {
            if (q.kind == 'm') {
                g.circle(q.x + 0.5f, q.y + 0.5f, 1f, 0x55000000)
                g.circle(q.x, q.y, 1f, 0xFF000000 or q.c.toLong())
                g.circle(q.x, q.y - 0.3f, 0.45f, 0xFFE8C6A2)
            } else {
                val h = Math.toRadians(q.hdg.toDouble())
                val fx = sin(h).toFloat()
                val fy = -cos(h).toFloat()
                val l = q.l / 2 - q.w / 2
                val w = q.w
                g.line(
                    q.x - fx * l + 0.8f,
                    q.y - fy * l + 0.8f,
                    q.x + fx * l + 0.8f,
                    q.y + fy * l + 0.8f,
                    w + 0.2f,
                    0x55000000,
                )
                g.line(
                    q.x - fx * l,
                    q.y - fy * l,
                    q.x + fx * l,
                    q.y + fy * l,
                    w,
                    0xFF000000 or q.c.toLong(),
                )
                g.line(
                    q.x + fx * (l - 0.2f),
                    q.y + fy * (l - 0.2f),
                    q.x + fx * (l + 0.5f),
                    q.y + fy * (l + 0.5f),
                    w * 0.8f,
                    0xFF22313B,
                )
            }
        }
    }

    private fun name(a: Plane) = "${a.type.sprite}_${sprite[a.skin ?: a.airline.code] ?: "own"}"

    private fun own(a: Plane) = (a.skin ?: a.airline.code) !in sprite

    private fun shade(g: Pen, a: Plane) {
        val d = 2.8f + (a.lift * 70).toFloat()
        g.img(
            name(a),
            a.p.x.toFloat() + d,
            a.p.y.toFloat() + d * 0.8f,
            size(a) * (1 - 0.15f * a.lift.toFloat()),
            a.hdg.toFloat(),
            (0.38 - a.lift * 0.2).toFloat(),
            1f,
            true,
        )
    }

    private fun plane(g: Pen, a: Plane, on: Boolean) {
        val x = a.p.x.toFloat()
        val y = a.p.y.toFloat()
        val s = size(a)
        if (on) {
            g.circle(x, y, s * 0.62f, 0x33FFFFFF)
            g.circle(x, y, s * 0.62f, 0xFFFFFFFF, 1.4f)
        }
        if (a.trouble != null || sim.w.tag(a) != null)
            g.circle(x, y, s * 0.6f, sim.w.rank(a).let { if (it in 1..3) TONE[it] else RED }, 1.8f)
        g.up = (a.lift * 70).toFloat()
        val dm = if (night) 0.8f else 1f
        g.img(name(a), x, y, s, a.hdg.toFloat(), 1f, dm)
        if (own(a)) {
            g.img(name(a) + "1", x, y, s, a.hdg.toFloat(), 1f, dm, false, paint.first)
            g.img(name(a) + "2", x, y, s, a.hdg.toFloat(), 1f, dm, false, paint.second)
        }
        val h = Math.toRadians(a.hdg)
        val fx = sin(h).toFloat()
        val fy = -cos(h).toFloat()
        val rx = -fy
        val ry = fx
        if (a.st == St.PUSH) {
            val q = s * 0.62f
            g.line(
                x + fx * (q - 2.5f),
                y + fy * (q - 2.5f),
                x + fx * (q + 2.5f),
                y + fy * (q + 2.5f),
                4f,
                0xFFE8B32C,
            )
        }
        val blink = (System.nanoTime() / 1_000_000 + a.id * 311L) % 1200
        if (night || a.lift > 0.05) {
            g.circle(x + rx * s * 0.47f, y + ry * s * 0.47f + fy * -2, 1.2f, 0xFF4CFF7A)
            g.circle(x - rx * s * 0.47f, y - ry * s * 0.47f + fy * -2, 1.2f, 0xFFFF4B4B)
            if (a.st == St.FINAL || a.st == St.ROLLOUT || a.st == St.TAKEOFF) {
                g.circle(x + fx * s * 0.5f, y + fy * s * 0.5f, 6f, 0x44FFF6CF)
                g.circle(x + fx * s * 0.46f, y + fy * s * 0.46f, 2f, 0xFFFFFBE6)
            }
        }
        if (a.st != St.STAND && blink < 130) {
            g.circle(x, y, 3.6f, 0x66FF5A4A)
            g.circle(x, y, 1.6f, 0xFFFF6A5A)
        }
        if (a.broke) {
            g.circle(x, y, s * 0.6f, AMBER, 1.8f)
            for (k in 0..2) g.circle(
                x - fx * s * 0.3f + k * 2,
                y - fy * s * 0.3f - k * 4,
                3f + k,
                0x33E8E8E8,
            )
        }
        g.up = 0f
    }

    /** Цвета своей авиакомпании. */
    var paint = 0xFF1F4F9CL to 0xFFF2B632L

    private fun labels(g: Pen, list: List<Plane>, sel: Int?, m: Float) {
        bubbles.clear()
        val taken = ArrayList<Bubble>()
        // Борты на прямой ещё за краем карты: их плашки висят у торца полосы.
        val fin = list.filter { it.st == St.FINAL }.sortedBy { it.eta }
        for ((i, a) in fin.withIndex()) if (i < 3) {
            val r = a.rwy
            val up = r.d.y < 0
            val txt =
                if (a.mute) "Без связи"
                else
                    (if (a.ask == Ask.AIRWAY) "Маршрут"
                    else if (a.app) "В зоне"
                    else if (a.ask == Ask.LAND && sim.u.mine(a)) "Посадка" else "Садится") +
                        (sim.w.tag(a)?.let { ": ${it.lowercase()}" } ?: "")
            val sub =
                if (a.fuel > 0) "топливо ${max(0, ceil(a.fuel - sim.time).toInt())} с"
                else if (sim.x.blind) a.code else "${a.code}  ${ceil(a.eta / a.rate).toInt()} с"
            val w0 = max(g.textW(txt, 12.5f * m), g.textW(sub, 10f * m)) + 14 * m
            val h0 = 29 * m
            val w = if (g.turned) h0 else w0
            val h = if (g.turned) w0 else h0
            val x =
                (r.a.x.toFloat() + 6 + i * (w + 5))
                    .coerceIn(w / 2 + 3, f.w.toFloat() - w / 2 - 3)
                    .let {
                        if (i > 0) max(it, taken[i - 1].x + taken[i - 1].w / 2 + w / 2 + 4) else it
                    }
            val y = if (up) f.h.toFloat() - h / 2 - 4 else h / 2 + 4
            if (g.window && !up) {
                g.up = i * 32f * m
                chip(g, a, r.a.x.toFloat(), y, w0, h0, txt, sub, m, taken, a.id == sel, 1)
                g.up = 0f
            } else chip(g, a, x, y, w0, h0, txt, sub, m, taken, a.id == sel, if (up) -1 else 1)
        }
        carChips(g, m, taken)
        for (h in sim.x.haz) if (!h.handled)
            bubbles += Bubble(h.id, h.p.x.toFloat(), h.p.y.toFloat(), 24f, 24f)
        for (h in sim.x.helis) if (h.asks) {
            val late = sim.time - h.askAt
            small(
                g,
                h.id,
                h.p.x.toFloat(),
                h.p.y.toFloat() - 26 * m,
                if (h.st == 0) "На площадку" else "Вылет",
                "вертолёт ${h.num}",
                m,
                taken,
                if (late > 45) RED else if (late > 22) AMBER else 0xFFD9ECFF,
            )
        }
        for (h in sim.z.hops) {
            val x = h.p.x.toFloat()
            val y = h.p.y.toFloat()
            if (h.asks) {
                val late = sim.time - h.askAt
                g.up = (h.lift * 75).toFloat()
                small(
                    g,
                    h.id,
                    x,
                    y.coerceIn(30f, f.h.toFloat() - 30f),
                    if (h.st == 0) "На грунт" else "Взлёт",
                    h.name,
                    m,
                    taken,
                    if (late > 40) RED else if (late > 20) AMBER else 0xFFF1E4BD,
                )
                g.up = 0f
            } else if (h.st != 6 && h.st != 3) {
                val w = g.textW(h.name, 9f * m) + 6 * m
                g.pin(x, y, h.id)
                g.box(x - w / 2, y + 12, w, 11 * m, 3 * m, 0xB014202B)
                g.text(h.name, x, y + 12 + 5.5f * m, 9f * m, 0xFFFFFFFF)
                g.unpin()
            }
        }
        for (a in list.sortedBy { if (it.ask != Ask.NONE) 1 else 0 }) {
            if (a.st == St.FINAL) continue
            val x = a.p.x.toFloat()
            val y = a.p.y.toFloat()
            val r = size(a) / 2
            if (a.st == St.STAND && a.ask == Ask.NONE && (a.fuelWait || sim.time < a.iceUntil)) {
                val t =
                    if (a.fuelWait) "ждёт заправку"
                    else "облив ${ceil(a.iceUntil - sim.time).toInt()} с"
                val w = g.textW(t, 10f * m) + 8 * m
                g.pin(x, y, a.id)
                g.box(x - w / 2, y - 7 * m, w, 14 * m, 4 * m, if (a.fuelWait) AMBER else 0xFFBFE3F5)
                g.text(t, x, y, 10f * m, 0xFF14202B)
                g.unpin()
                continue
            }
            if (a.st == St.STAND && a.ask == Ask.NONE) {
                val k = 1 - ((a.doneAt - sim.time) / a.serviceT).toFloat().coerceIn(0f, 1f)
                g.pin(x, y, a.id)
                g.circle(x, y, 7f * m, 0xCC14202B)
                g.arc(x, y, 5.2f * m, 1f, 2.4f * m, 0x55FFFFFF)
                g.arc(x, y, 5.2f * m, k, 2.4f * m, 0xFF7BE0A4)
                g.unpin()
                continue
            }
            if (a.ask != Ask.NONE && sim.u.mine(a)) {
                val wake = if (a.ask == Ask.TAKEOFF) sim.wakeLeft(a) else 0
                val sub =
                    if (wake > 0) "след $wake с"
                    else if (a.link != null)
                        (if (a.linkAt > 0)
                            "пересадка ${max(0, ceil(a.linkAt - sim.time).toInt())} с"
                        else "ждёт пересадку")
                    else if (
                        a.ask == Ask.TAKEOFF &&
                            a.treated in sim.time..1e8 &&
                            a.treated - sim.time < 60
                    )
                        "лёд через ${(a.treated - sim.time).toInt()} с"
                    else if (a.slotTo > 0) slot(a) else a.code
                val w0 = max(g.textW(a.ask.ru, 12.5f * m), g.textW(sub, 10f * m)) + 13 * m
                val h0 = 28 * m
                val w = if (g.turned) h0 else w0
                val h = if (g.turned) w0 else h0
                val c =
                    listOf(
                        0f to -(r * 0.55f + h / 2),
                        0f to (r * 0.55f + h / 2),
                        0f to -(r + h * 1.15f),
                        0f to (r + h * 1.15f),
                        -(w * 0.75f) to 0f,
                        (w * 0.75f) to 0f,
                    )
                val q =
                    c.map { (dx, dy) ->
                            (x + dx).coerceIn(w / 2 + 2, f.w.toFloat() - w / 2 - 2) to
                                (y + dy).coerceIn(h / 2 + 2, f.h.toFloat() - h / 2 - 2)
                        }
                        .minByOrNull { (cx, cy) ->
                            taken.sumOf { t ->
                                (max(0f, (w + t.w) / 2 + 1 - abs(cx - t.x)) *
                                        max(0f, (h + t.h) / 2 + 1 - abs(cy - t.y)))
                                    .toDouble()
                            } + (abs(cx - x) + abs(cy - y)) * 0.02
                        }!!
                g.line(x, y, q.first, q.second, 1.6f, 0xCCFFFFFF)
                chip(g, a, q.first, q.second, w0, h0, a.ask.ru, sub, m, taken, a.id == sel, 0)
            } else if (a.st != St.TAKEOFF || a.lift < 0.5) {
                val t =
                    if (a.st == St.HOLD)
                        (if (sim.v.burning(a))
                            "${a.code} жжёт топливо ${ceil(a.burn - sim.time).toInt()} с"
                        else "${a.code} кружит")
                    else if (a.waiting) "${a.code} стоит"
                    else if (a.give != null) "${a.code} пропускает"
                    else if (a.limit >= 0) "${a.code} до ${a.limitAt}"
                    else if (a.st == St.LINEUP) "${a.code} занимает"
                    else if (a.after != null) "${a.code} после севшего"
                    else if (a.skin != null) "${a.code} ★" else a.code
                val w = g.textW(t, 10f * m) + 6 * m
                g.pin(x, y, a.id)
                g.box(
                    x - w / 2,
                    y + r * 0.72f,
                    w,
                    12 * m,
                    3 * m,
                    if (a.guest) 0xE0B98B1F else 0xB014202B,
                )
                g.text(t, x, y + r * 0.72f + 6 * m, 10f * m, 0xFFFFFFFF)
                g.unpin()
            }
        }
    }

    /** Слот по часам смены: сколько осталось до конца смены, как в верхней строке. */
    fun slot(a: Plane): String {
        fun c(t: Double): String {
            val l = max(0.0, sim.length - t).toInt()
            return "${l / 60}:${"%02d".format(l % 60)}"
        }
        return if (sim.time < a.slotFrom) "слот с ${c(a.slotFrom)}" else "слот до ${c(a.slotTo)}"
    }

    private fun carChips(g: Pen, m: Float, taken: ArrayList<Bubble>) {
        for (c in sim.cars) if (!c.on) {
            val late = sim.time - c.askAt
            val col = if (late > 55) RED else if (late > 28) AMBER else 0xFFFFE2B8
            val ink = if (col == RED) 0xFFFFFFFF else 0xFF14202B
            val w = max(g.textW("На полосу", 12.5f * m), g.textW(c.kind, 10f * m)) + 13 * m
            val h = 28 * m
            val x = c.p.x.toFloat().coerceIn(w / 2 + 2, f.w.toFloat() - w / 2 - 2)
            val y = c.p.y.toFloat() - h * 0.9f
            g.pin(x, y, c.id)
            g.box(x - w / 2 + 1, y - h / 2 + 2, w, h, 7 * m, 0x55000000)
            g.box(x - w / 2, y - h / 2, w, h, 7 * m, col)
            g.text("На полосу", x, y - h * 0.18f, 12.5f * m, ink)
            g.text(c.kind, x, y + h * 0.26f, 10f * m, ink)
            g.unpin()
            val b = if (g.turned) Bubble(c.id, x, y, h, w) else Bubble(c.id, x, y, w, h)
            taken += b
            bubbles += b
        }
    }

    private fun small(
        g: Pen,
        id: Int,
        x0: Float,
        y0: Float,
        a: String,
        b: String,
        m: Float,
        taken: ArrayList<Bubble>,
        col: Long,
    ) {
        val w = max(g.textW(a, 12.5f * m), g.textW(b, 10f * m)) + 13 * m
        val h = 28 * m
        val ink = if (col == RED) 0xFFFFFFFF else 0xFF14202B
        val x = x0.coerceIn(w / 2 + 2, f.w.toFloat() - w / 2 - 2)
        val y = y0.coerceIn(h / 2 + 2, f.h.toFloat() - h / 2 - 2)
        g.pin(x, y, id)
        g.box(x - w / 2, y - h / 2, w, h, 7 * m, col)
        g.text(a, x, y - h * 0.18f, 12.5f * m, ink)
        g.text(b, x, y + h * 0.26f, 10f * m, ink)
        g.unpin()
        val q = if (g.turned) Bubble(id, x, y, h, w) else Bubble(id, x, y, w, h)
        taken += q
        bubbles += q
    }

    /** Машина, вертолёт или чужой на поле под пальцем. */
    fun hitThing(x: Float, y: Float) =
        bubbles
            .firstOrNull {
                it.id < 0 && abs(it.x - x) < it.w / 2 + 4 && abs(it.y - y) < it.h / 2 + 4
            }
            ?.id

    private fun chip(
        g: Pen,
        a: Plane,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        s: String,
        sub: String,
        m: Float,
        taken: ArrayList<Bubble>,
        on: Boolean,
        arrow: Int,
    ) {
        val need = a.ask != Ask.NONE
        val c = if (need) ask(a) else GOOD
        val ink = if (c == WHITE || c == AMBER) 0xFF14202B else 0xFFFFFFFF
        g.pin(x, y, a.id)
        g.box(x - w / 2 + 1, y - h / 2 + 2, w, h, 7 * m, 0x55000000)
        g.box(x - w / 2, y - h / 2, w, h, 7 * m, c)
        if (on) g.box(x - w / 2, y - h / 2, w, h, 7 * m, 0xFF1D6FE0, 2f)
        g.text(s, x, y - h * 0.18f, 12.5f * m, ink)
        g.text(sub, x, y + h * 0.26f, 10f * m, if (ink == 0xFFFFFFFF) 0xEEFFFFFF else 0xFF46525C)
        g.unpin()
        val b = if (g.turned) Bubble(a.id, x, y, h, w) else Bubble(a.id, x, y, w, h)
        taken += b
        bubbles += b
    }

    fun hit(x: Float, y: Float, reach: Float): Plane? {
        bubbles
            .filter { it.id > 0 && abs(it.x - x) < it.w / 2 + 3 && abs(it.y - y) < it.h / 2 + 3 }
            .minByOrNull { abs(it.x - x) + abs(it.y - y) }
            ?.let {
                return sim.plane(it.id)
            }
        return sim.planes
            .filter { (it.lift < 0.9 || it.st == St.HOLD) }
            .map { it to hypot(it.p.x - x, it.p.y - y) }
            .filter { it.second < reach }
            .minByOrNull { it.second }
            ?.first
    }

    fun hitStand(a: Plane, x: Float, y: Float) =
        sim.options(a)
            .map { it to hypot(it.p.x - x, it.p.y - y) }
            .filter { it.second < 24 }
            .minByOrNull { it.second }
            ?.first

    companion object {
        var RED = 0xFFE5484DL
        var AMBER = 0xFFFFC247L
        const val WHITE = 0xFFFFFFFFL
        var GOOD = 0xFF2E9E63L

        /** Палитра для дальтоников: оранжевый и синий вместо красного и зелёного. */
        fun palette(blind: Boolean) {
            RED = if (blind) 0xFFC2410CL else 0xFFE5484DL
            AMBER = if (blind) 0xFFFFD84DL else 0xFFFFC247L
            GOOD = if (blind) 0xFF1666B8L else 0xFF2E9E63L
        }

        /** Насколько выросла стройка: 0 — нет, 1 — терминал открыт. */
        var build = 0f
    }
}
