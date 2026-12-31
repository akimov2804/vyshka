package ru.akimov.podhod.view

import kotlin.math.*
import ru.akimov.podhod.engine.*

/** Мелочь у самолёта: машины, тележки, люди. Одна и та же на карте и в объёме. */
class Thing(
    val kind: Char,
    val x: Float,
    val y: Float,
    val hdg: Float,
    val w: Float,
    val l: Float,
    val h: Float,
    val c: Int,
    val up: Float = 0f,
)

object Crowd {
    /** Пересадка: люди или автобус между двумя бортами. */
    fun link(sim: Sim, a: Plane): List<Thing> {
        val b = a.link?.let { sim.plane(it) } ?: return emptyList()
        if (a.linkAt < 0 || a.st != St.STAND || b.st != St.STAND) return emptyList()
        val q = ((sim.time - a.linkFrom) / (a.linkAt - a.linkFrom)).toFloat().coerceIn(0f, 1f)
        val mx = if (a.p.x < 170) a.p.x.toFloat() + 22 else a.p.x.toFloat() - 22
        val y0 = b.p.y.toFloat()
        val y1 = a.p.y.toFloat()
        return if (a.linkBus)
            listOf(
                Thing(
                    'c',
                    mx,
                    y0 + (y1 - y0) * q,
                    if (y1 > y0) 180f else 0f,
                    3.2f,
                    9f,
                    3f,
                    0xE9EEF0,
                )
            )
        else
            List(min(12, a.linkN)) { i ->
                val k = (q * 1.25f - i * 0.02f).coerceIn(0f, 1f)
                Thing(
                    'm',
                    mx + sin(sim.time.toFloat() * 4 + i) * 0.7f + i % 3,
                    y0 + (y1 - y0) * k + i % 4,
                    0f,
                    1f,
                    1f,
                    2.5f,
                    coats[i % 8],
                )
            }
    }

    private val bags = intArrayOf(0x8A3B32, 0x2F4E6E, 0x3C3F45, 0xB9862F, 0x4F6B4A)

    /** Чем заняты у борта прямо сейчас. */
    fun step(sim: Sim, a: Plane): String {
        val t = 1 - ((a.doneAt - sim.time) / a.serviceT).toFloat()
        val c = a.airline.cargo
        return if (t < 0.12f) "ставят колодки"
        else if (t < 0.4f) (if (c) "разгружают" else "выходят пассажиры")
        else if (t < 0.62f) "заправка и багаж"
        else if (t < 0.88f) (if (c) "загружают" else "посадка пассажиров") else "закрывают двери"
    }

    private val coats =
        intArrayOf(0xc5352c, 0x2b4f7d, 0xe3b341, 0x3f6b4a, 0x8a4f7d, 0x4a5560, 0xd9dcdc, 0x7a5a3c)

    fun at(sim: Sim, a: Plane): List<Thing> {
        if (a.st != St.STAND || sim.time >= a.doneAt) return emptyList()
        val r = ArrayList<Thing>()
        val h = Math.toRadians(a.hdg)
        val fx = sin(h).toFloat()
        val fy = -cos(h).toFloat()
        val rx = -fy
        val ry = fx
        val k = a.size.len.toFloat()
        val px = a.p.x.toFloat()
        val py = a.p.y.toFloat()
        val s = a.stand
        val t = 1 - ((a.doneAt - sim.time) / a.serviceT).toFloat()
        val T = sim.time.toFloat()
        fun put(
            kind: Char,
            al: Float,
            sd: Float,
            w: Float,
            l: Float,
            z: Float,
            c: Int,
            turn: Float = 0f,
            up: Float = 0f,
        ) {
            r +=
                Thing(
                    kind,
                    px + fx * al * k + rx * sd * k,
                    py + fy * al * k + ry * sd * k,
                    a.hdg.toFloat() + turn,
                    w,
                    l,
                    z,
                    c,
                    up,
                )
        }
        val cargo = a.airline.cargo
        // Заправщик подъезжает, стоит у крыла и уезжает.
        if (t < 0.6f && !a.fuelWait) {
            val d = if (t < 0.06f) (0.06f - t) * 14 else if (t > 0.54f) (t - 0.54f) * 14 else 0f
            put('c', -0.12f - d, -0.34f, 3.2f, 7.2f, 2.8f, 0xF2EBD3)
        }
        // Поезд багажных тележек.
        if (t in 0.08f..0.84f) {
            val d = if (t < 0.16f) (0.16f - t) * 11 else if (t > 0.76f) (t - 0.76f) * 11 else 0f
            put('c', 0.2f + d, 0.3f, 1.9f, 2.6f, 1.7f, 0xE8B32C)
            for (i in 1..3) put(
                'c',
                0.2f + d - i * 0.105f,
                0.3f,
                1.8f,
                2.4f,
                1.6f,
                if (i % 2 == 0) 0x5C86B5 else 0x7D8990,
            )
        }
        // Погрузчик у багажника: сначала чемоданы едут вниз, потом вверх.
        if (t in 0.1f..0.82f && a.type.sprite != "ga") {
            put('b', 0.13f, 0.17f, 1.6f, 7f, 3f, 0xE8B32C, 90f)
            val down = t < 0.42f
            for (i in 0..3) {
                val q = (T * 0.22f + i * 0.25f) % 1f
                val z = if (down) q else 1 - q
                val o = (z * 7.2f - 3.2f) / k
                put(
                    'g',
                    0.13f,
                    0.17f + o,
                    0.9f,
                    1.2f,
                    0.8f,
                    bags[(i + (T * 0.22f + i * 0.25f).toInt()) % 5],
                    90f,
                    4.2f - z * 3.3f,
                )
            }
            put('m', 0.18f, 0.25f, 1f, 1f, 2.5f, 0xE0662B)
        }
        if (t in 0.05f..0.86f) put('e', 0.44f, -0.12f, 1.8f, 2.8f, 1.8f, 0x3F7F5A)
        if (t > 0.45f && !cargo) {
            val d = if (t > 0.86f) (t - 0.86f) * 9 else 0f
            put('c', -0.26f, 0.3f + d, 3.2f, 7.4f, 3f, 0xF4F6F6, 90f)
        }
        if (a.once.contains("amb")) put('c', 0.42f, 0.26f, 3f, 6f, 2.8f, 0xE5484D)
        if (t > 0.88f) put('c', 0.6f, 0f, 2.8f, 3.6f, 1.7f, 0xE8B32C)
        // Спецборт встречают три чёрные машины.
        if (a.airline.code == "ГОС")
            for (i in 0..2) put('c', 0.34f - i * 0.2f, -0.44f, 2.2f, 4.6f, 1.6f, 0x14181B)
        // Пассажиры: без телетрапа идут цепочкой к вокзалу, перед вылетом обратно.
        if (!cargo && s != null && !s.bridge && a.type.sprite != "ga") {
            put('s', 0.24f, -0.15f, 1.8f, 6f, 3.2f, 0xDDE2E4, 90f)
            val out = t < 0.4f
            val on = t > 0.62f && t < 0.9f
            val n = if (a.size == Size.S) 9 else 14
            if (out || on)
                for (i in 0 until n) {
                    val q =
                        if (out) (t / 0.4f) * 1.7f - i * 0.055f
                        else 1 - ((t - 0.62f) / 0.28f * 1.7f - i * 0.055f)
                    if (q in 0f..1f) {
                        val w = sin(T * 5 + i * 1.7f) * 0.5f
                        val gx = if (px < 170) 96f else 220f
                        val x0 = px + fx * 0.24f * k + -rx * 0.2f * k
                        val y0 = py + fy * 0.24f * k - ry * 0.2f * k
                        val y1 = y0 - 12
                        r +=
                            Thing(
                                'm',
                                x0 + (gx - x0) * q + w * 0.4f,
                                y0 + (y1 - y0) * min(1f, q * 1.6f) + w,
                                0f,
                                1f,
                                1f,
                                2.5f,
                                coats[(i * 5 + a.id) % 8],
                            )
                    }
                }
        }
        // Техник в жилете и встречающий с палками.
        put('m', 0.1f, 0.2f, 1f, 1f, 2.5f, 0xE0662B)
        if (t < 0.12f || t > 0.8f) put('m', 0.68f, 0.05f, 1f, 1f, 2.5f, 0xD7E04A)
        if (sim.time < a.iceUntil)
            for (q in listOf(-1f, 1f)) put('c', 0.1f, q * 0.62f, 3.2f, 7f, 3.6f, 0xF2F2EE)
        return r
    }
}

/** Собирает кадр объёмного вида из того, что происходит на поле. */
class Stage(val geo: Geo) {
    private val items = ArrayList<Item>()
    private var d = FloatArray(9 * 900)
    private var dn = 0

    private fun dot(
        x: Float,
        y: Float,
        z: Float,
        s: Float,
        c: Int,
        a: Float,
        smoke: Boolean = false,
    ) {
        if ((dn + 1) * 9 > d.size) d = d.copyOf(d.size * 2)
        val i = dn * 9
        dn++
        d[i] = x
        d[i + 1] = y
        d[i + 2] = z
        d[i + 3] = s
        d[i + 4] = (c shr 16 and 255) / 255f
        d[i + 5] = (c shr 8 and 255) / 255f
        d[i + 6] = (c and 255) / 255f
        d[i + 7] = a
        d[i + 8] = if (smoke) 1f else 0f
    }

    private fun pt(m: FloatArray, x: Float, y: Float, z: Float) =
        floatArrayOf(
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
        )

    private class Puff(
        val x: Float,
        val y: Float,
        val z: Float,
        val vx: Float,
        val vz: Float,
        val s: Float,
        val c: Int,
        val a: Float,
        val life: Float,
        val t0: Float,
    )

    private val puffs = ArrayList<Puff>()
    private val landed = HashSet<Int>()
    private var lastT = -1f
    private var sprayAt = 0f

    /** Яркость огней: зажигаются друг за другом вдоль поля. */
    private fun lamp(i: Int, n: Int, dark: Float) =
        ((dark - 0.26f - 0.26f * i / n) / 0.05f).coerceIn(0f, 1f)

    private fun ship(
        kind: String,
        liv: String,
        x: Float,
        z: Float,
        alt: Float,
        hdg: Float,
        pitch: Float,
        bank: Float,
        len: Float,
        gear: Boolean,
        flap: Boolean,
        spoil: Boolean,
        spin: Boolean,
        t: Float,
        dark: Float,
        id: Int,
        lights: Boolean,
        bright: Boolean,
        nose: Boolean = true,
    ) {
        val k = len * 1.04f / 100f
        val m =
            Mat.model(x, alt - if (nose) 0f else 0.6f, z, hdg, pitch, bank, k, Models.axis(kind))
        items += Item("p $kind $liv", m, true)
        if (gear) items += Item("gear $kind", m)
        if (flap) items += Item("flap $kind", m)
        if (spoil) items += Item("spoil $kind", m)
        for ((i, p) in Models.props(kind).withIndex()) {
            if (spin) {
                val q = pt(m, p[0], p[1], p[2])
                dot(
                    q[0],
                    q[1],
                    q[2],
                    8.5f * k,
                    if (dark > 0.5f) 0x59636B else 0xDDE4E8,
                    0.42f,
                    true,
                )
            }
            val a = if (spin) t * 1900f + i * 40 else i * 30f
            val c = cos(Math.toRadians(a.toDouble())).toFloat()
            val s = sin(Math.toRadians(a.toDouble())).toFloat()
            items +=
                Item(
                    "blade",
                    Mat.mul(
                        m,
                        floatArrayOf(
                            c,
                            s,
                            0f,
                            0f,
                            -s,
                            c,
                            0f,
                            0f,
                            0f,
                            0f,
                            1f,
                            0f,
                            p[0],
                            p[1],
                            p[2],
                            1f,
                        ),
                    ),
                )
        }
        if (!lights) return
        val w = Models.span(kind)
        val y = Models.axis(kind)
        val l = pt(m, -w, y, 13f)
        val r = pt(m, w, y, 13f)
        val n = 0.35f + dark
        dot(l[0], l[1], l[2], 0.7f, 0xFF4B4B, n)
        dot(r[0], r[1], r[2], 0.7f, 0x4CFF7A, n)
        val q = (t + id * 0.31f) % 1.2f
        if (q < 0.07f || q in 0.14f..0.2f) {
            dot(l[0], l[1], l[2], 2.6f, 0xFFFFFF, 0.5f + dark * 0.5f)
            dot(r[0], r[1], r[2], 2.6f, 0xFFFFFF, 0.5f + dark * 0.5f)
        }
        if ((t + id * 0.17f) % 1.1f < 0.14f) {
            val b = pt(m, 0f, y + 7f, -4f)
            dot(b[0], b[1], b[2], 2.2f, 0xFF5A4A, 0.7f + dark * 0.3f)
        }
        if (!bright && nose && alt < 0.5f && dark > 0.15f) {
            val b = pt(m, 0f, y * 0.55f, -Models.half(kind) * 0.72f)
            dot(b[0], b[1], b[2], 1.1f + dark, 0xFFF6CF, 0.6f * dark + 0.2f)
        }
        if (bright) {
            for (s in listOf(-1f, 1f)) {
                val b = pt(m, s * 7f, y - 2f, -14f)
                dot(b[0], b[1], b[2], 1.8f + 2.6f * dark, 0xFFF6CF, 0.75f + dark * 0.25f)
            }
            if (alt < 26 && dark > 0.3f) {
                val a = Math.toRadians(hdg.toDouble())
                for (i in 1..4) {
                    val f = len * (0.5f + i * 0.42f) + alt * 2
                    dot(
                        x + sin(a).toFloat() * f,
                        0.3f,
                        z - cos(a).toFloat() * f,
                        5f + i * 2.4f,
                        0xFFF0C8,
                        0.16f * dark * (1 - alt / 30),
                    )
                }
            }
        }
    }

    private fun car(
        x: Float,
        z: Float,
        hdg: Float,
        w: Float,
        l: Float,
        h: Float,
        c: Int,
        t: Float,
        blink: Boolean,
    ) {
        items += Item("car $w $l $h $c", Mat.model(x, 0f, z, hdg, 0f, 0f, 1f), true)
        if (blink && t % 0.7f < 0.35f) dot(x, h + 0.7f, z, 1.6f, 0xFFB52E, 0.9f)
    }

    private fun touch(kind: String, x: Float, z: Float, hdg: Float, len: Float, t: Float) {
        val m = Mat.model(x, 0f, z, hdg, 0f, 0f, len * 1.04f / 100f)
        for (p in Models.wheels(kind)) for (i in 0..4) {
            val q = pt(m, p[0], p[1], p[2] + i * 7f)
            puffs +=
                Puff(
                    q[0],
                    0.8f,
                    q[2],
                    ((i * 37) % 7 - 3) * 0.5f,
                    ((i * 53) % 5 - 2) * 0.4f,
                    1.6f + i * 0.4f,
                    0xDCE2E6,
                    0.62f,
                    1.7f + i * 0.12f,
                    t - i * 0.05f,
                )
        }
    }

    private fun spray(
        kind: String,
        x: Float,
        z: Float,
        hdg: Float,
        len: Float,
        t: Float,
        wet: Boolean,
        snow: Boolean,
        rev: Boolean,
    ) {
        if (t < sprayAt) return
        sprayAt = t + 0.05f
        val m = Mat.model(x, 0f, z, hdg, 0f, 0f, len * 1.04f / 100f)
        val a = Math.toRadians(hdg.toDouble())
        val fx = sin(a).toFloat()
        val fz = -cos(a).toFloat()
        if (rev)
            for ((i, p) in Models.engines(kind).withIndex()) {
                val q = pt(m, p[0], p[1] * 0.6f, p[2] - 6)
                val s = if (i % 2 == 0) -1 else 1
                puffs +=
                    Puff(
                        q[0],
                        q[1],
                        q[2],
                        fx * 14 - fz * s * 7,
                        fz * 14 + fx * s * 7,
                        1.4f,
                        if (snow) 0xF4F8FC else 0xD5DCE0,
                        if (wet || snow) 0.5f else 0.16f,
                        0.9f,
                        t,
                    )
            }
        if (wet || snow)
            for (p in Models.wheels(kind)) {
                val q = pt(m, p[0], 0f, p[2] + 6)
                puffs +=
                    Puff(
                        q[0],
                        0.8f,
                        q[2],
                        -fx * 6,
                        -fz * 6,
                        1.7f,
                        if (snow) 0xF6FAFD else 0xC9D6DE,
                        0.42f,
                        1.1f,
                        t,
                    )
            }
    }

    private var flash = 0f

    private fun begin(t: Float) {
        items.clear()
        dn = 0
        if (t < lastT) {
            puffs.clear()
            landed.clear()
            sprayAt = 0f
        }
        lastT = t
    }

    private fun ends(
        t: Float,
        dark: Float,
        snow: Float,
        season: Int,
        wx: Wx,
        off: ClosedFloatingPointRange<Float>?,
        river: Boolean,
    ) {
        val shade = 1 - dark * 0.55f
        fun dim(c: Int): Int =
            ((c shr 16 and 255) * shade).toInt().shl(16) or
                ((c shr 8 and 255) * shade).toInt().shl(8) or
                ((c and 255) * shade).toInt()
        for ((i, l) in geo.lamps.withIndex()) {
            val a = lamp(i, geo.lamps.size, dark)
            if (a <= 0 || off != null && l.first[0] in off) continue
            dot(
                l.first[0],
                0.5f,
                l.first[1],
                0.62f,
                when (l.second) {
                    'g' -> 0x7BFF7B
                    'r' -> 0xFF5A4A
                    'b' -> 0x6FA8FF
                    else -> 0xFFF3C8
                },
                a,
            )
        }
        for ((i, f) in geo.floods.withIndex()) {
            val a = lamp(i * 40, geo.floods.size * 40 + 40, dark)
            if (a > 0) {
                dot(f[0], f[1], f[2], 5.5f, 0xFFF1CF, a * 0.85f)
                dot(f[0], 1f, f[2] + 4, 14f, 0xFFE9C0, a * 0.1f)
            }
        }
        geo.tower?.let {
            if (t % 1.5f < 0.7f && dark > 0.2f) dot(it[0], 42.6f, it[2], 1.8f, 0xFF4A3A, dark)
        }
        val w = geo.w
        val h = geo.h
        fun fr(v: Float) = v - floor(v)
        if (snow > 0.05f)
            for (i in 0 until 26) {
                val y = fr(i * 0.618f) * h
                val x = fr(i * 0.37f + t * (0.035f + i % 4 * 0.007f)) * (w + 60) - 30
                for (j in 0..3) dot(
                    x - j * 5f,
                    0.9f,
                    y + sin(t + i + j) * 1.4f,
                    3.4f + j,
                    dim(0xF7FBFE),
                    0.17f,
                    true,
                )
            }
        if (river && (dark in 0.12f..0.92f || wx == Wx.FOG))
            for (i in 0 until 30) dot(
                fr(i * 0.618f + t * 0.0016f) * (w + 80) - 40,
                2f + i % 3 * 1.6f,
                h - 26 + (i * 13) % 34,
                15f + i % 5 * 3,
                dim(0xE9EFF2),
                if (wx == Wx.FOG) 0.24f else 0.13f,
                true,
            )
        puffs.removeAll { t - it.t0 > it.life }
        for (p in puffs) {
            val q = t - p.t0
            if (q < 0) continue
            val e = 1 - exp(-q * 2.2f)
            dot(
                p.x + p.vx * e,
                p.y + q * 1.6f,
                p.z + p.vz * e,
                p.s + q * 3.6f,
                dim(p.c),
                p.a * (1 - q / p.life),
                true,
            )
        }
    }

    private fun snap(cam: Cam3, t: Float, dark: Float, wx: Wx, snow: Float, season: Int) =
        Snap(
            cam,
            cam.vp,
            cam.inv,
            cam.eye,
            ArrayList(items),
            d.copyOf(dn * 9),
            dn,
            dark,
            if (wx == Wx.SNOW || season == 3) max(0.35f, snow) else snow,
            if (wx == Wx.RAIN || wx == Wx.STORM) 1f else 0f,
            when (wx) {
                Wx.CLEAR -> 0.00042f
                Wx.FOG -> 0.0036f
                Wx.SNOW -> 0.0013f
                Wx.RAIN -> 0.0011f
                Wx.STORM -> 0.0012f
            },
            if (wx == Wx.SNOW) 3 else season,
            if (wx == Wx.CLEAR) 0f else 1f,
            t,
            1.3f / cam.pxH * 2,
            flash,
        )

    /** Как борт стоит в воздухе: тангаж по фазе полёта. */
    private fun pitch(a: Plane) =
        when (a.st) {
            St.FINAL -> if (a.lift < 0.06) 5.5f else 2.5f
            St.TAKEOFF -> (a.lift * 90).toFloat().coerceIn(0f, 13f)
            St.HOLD -> 2f
            St.ROLLOUT -> if (a.touch > 0) max(0f, 5f - (lastT - a.touch).toFloat() * 4) else 0f
            else -> if (a.lift > 0.02) 6f else 0f
        }

    private val vaporAt = HashMap<Int, Float>()

    /** skip — борт, из кабины которого смотрим: его самого не рисуем. */
    fun live(sim: Sim, sc: Scene, cam: Cam3, dt: Float, skip: Int = -1): Snap {
        val t = sim.time.toFloat()
        begin(t)
        val dark = sc.dark
        val wall = (System.nanoTime() / 1e9 % 10000).toFloat()
        val wet = sim.wx == Wx.RAIN || sim.wx == Wx.STORM
        val snow = sim.snow > 0.12
        for (a in sim.planes) {
            if (a.st == St.DONE || a.id == skip) continue
            val kind = a.type.sprite
            val x = a.p.x.toFloat()
            val z = a.p.y.toFloat()
            val len = a.size.len.toFloat()
            val alt = (a.lift * 75).toFloat()
            val hdg = a.hdg.toFloat()
            if (a.st == St.ROLLOUT && landed.add(a.id)) touch(kind, x, z, hdg, len, t)
            if (a.st == St.ROLLOUT && a.spd > 30)
                spray(kind, x, z, hdg, len, t, wet, snow, a.spd > 38)
            else if (a.st == St.TAKEOFF && a.lift < 0.02 && a.spd > 25)
                spray(kind, x, z, hdg, len, t, wet, snow, false)
            val run = a.st != St.STAND
            val liv = sc.livery(a)
            ship(
                kind,
                liv,
                x,
                z,
                alt,
                hdg,
                pitch(a),
                if (a.st == St.HOLD) 22f else 0f,
                len,
                a.lift < 0.62 && !(a.st == St.TAKEOFF && a.lift > 0.22),
                a.st == St.FINAL || a.st == St.ROLLOUT || a.st == St.TAKEOFF,
                a.st == St.ROLLOUT && a.spd > 18,
                run && a.st != St.PUSH,
                wall,
                dark,
                a.id,
                run || dark > 0.5f,
                a.st == St.FINAL || a.st == St.ROLLOUT || a.st == St.TAKEOFF || a.st == St.LINEUP,
            )
            if (a.st == St.PUSH) {
                val h = Math.toRadians(a.hdg)
                car(
                    x + sin(h).toFloat() * len * 0.62f,
                    z - cos(h).toFloat() * len * 0.62f,
                    hdg,
                    2.8f,
                    4.4f,
                    1.7f,
                    0xE8B32C,
                    wall,
                    true,
                )
            }
            for (q in Crowd.at(sim, a) + Crowd.link(sim, a)) when (q.kind) {
                'm' -> items += Item("man ${q.c}", Mat.model(q.x, 0f, q.y, q.hdg, 0f, 0f, 1f))
                'b' -> items += Item("belt", Mat.model(q.x, 0f, q.y, q.hdg + 180, 0f, 0f, 1f), true)
                's' -> items += Item("stairs", Mat.model(q.x, 0f, q.y, q.hdg, 0f, 0f, 1f), true)
                'e' -> items += Item("gun", Mat.model(q.x, 0f, q.y, q.hdg, 0f, 0f, 1f), true)
                'g' -> items += Item("bag ${q.c}", Mat.model(q.x, q.up, q.y, q.hdg, 0f, 0f, 1f))
                else -> car(q.x, q.y, q.hdg, q.w, q.l, q.h, q.c, wall, false)
            }
            // В сырую погоду с законцовок тянутся белые шнуры.
            if (
                (wet || sim.wx == Wx.FOG || sim.wx == Wx.SNOW) &&
                    a.lift in 0.015..0.55 &&
                    (a.st == St.FINAL || a.st == St.TAKEOFF || a.st == St.AWAY) &&
                    t >= (vaporAt[a.id] ?: 0f)
            ) {
                vaporAt[a.id] = t + 0.05f
                val m =
                    Mat.model(x, alt, z, hdg, pitch(a), 0f, len * 1.04f / 100f, Models.axis(kind))
                val w = Models.span(kind)
                for (q in listOf(-w, w)) {
                    val p = pt(m, q, Models.axis(kind) + 1, 16f)
                    puffs += Puff(p[0], p[1], p[2], 0f, 0f, 0.7f, 0xF2F6F9, 0.42f, 1.1f, t)
                }
            }
            if (sim.time < a.iceUntil)
                for (i in 0..5) dot(
                    x + (i % 2 * 2 - 1) * (6f + i),
                    6f,
                    z - 8 + (wall * 5 + i * 3) % 16,
                    4f,
                    0xFFB46A,
                    0.25f,
                    true,
                )
            if (a.broke)
                for (i in 0..3) {
                    val q = (wall * 0.7f + i * 0.25f) % 1f
                    dot(x - 3, 5f + q * 14, z + 3, 2f + q * 5, 0x8A9094, 0.4f * (1 - q), true)
                }
        }
        for (c in sim.cars) {
            val h = Math.toRadians(c.hdg)
            if (c.plow)
                for (k in -1..1) items +=
                    Item(
                        "plow",
                        Mat.model(
                            c.p.x.toFloat() + cos(h).toFloat() * k * 6 -
                                sin(h).toFloat() * (k + 1) * 4,
                            0f,
                            c.p.y.toFloat() +
                                sin(h).toFloat() * k * 6 +
                                cos(h).toFloat() * (k + 1) * 4,
                            c.hdg.toFloat(),
                            0f,
                            0f,
                            1f,
                        ),
                        true,
                    )
            else
                car(
                    c.p.x.toFloat(),
                    c.p.y.toFloat(),
                    c.hdg.toFloat(),
                    3.4f,
                    6.4f,
                    2.6f,
                    0xFFA62B,
                    wall,
                    true,
                )
        }
        for (h in sim.x.helis) {
            val m =
                Mat.model(
                    h.p.x.toFloat(),
                    h.lift.toFloat() * 34,
                    h.p.y.toFloat(),
                    h.hdg.toFloat(),
                    0f,
                    0f,
                    1.1f,
                )
            items += Item("heli", m, true)
            val a = if (h.st == 2) 0.4f else wall * 26
            val c = cos(a)
            val s = sin(a)
            if (h.st != 2) dot(m[12], m[13] + 7.8f, m[14], 13f, 0xDCE4E8, 0.12f, true)
            items +=
                Item(
                    "rotor",
                    Mat.mul(
                        m,
                        floatArrayOf(c, 0f, s, 0f, s, 0f, -c, 0f, 0f, 1f, 0f, 0f, 0f, 7f, 0f, 1f),
                    ),
                )
            val q = pt(m, 0f, 7.6f, 0f)
            if (wall % 1f < 0.2f) dot(q[0], q[1], q[2], 1.8f, 0xFF5A4A, 1f)
        }
        for (h in sim.x.haz) {
            val x = h.p.x.toFloat()
            val z = h.p.y.toFloat()
            when (h.kind) {
                "moose",
                "dog" ->
                    items +=
                        Item(
                            h.kind,
                            Mat.model(
                                x,
                                0f,
                                z,
                                if (h.v.len() > 0.01) heading(V(0.0, 0.0), h.v).toFloat() else 0f,
                                0f,
                                0f,
                                1f,
                            ),
                            true,
                        )
                "man" -> items += Item("man 14706219", Mat.model(x, 0f, z, 0f, 0f, 0f, 1.2f), true)
                "fod" ->
                    items += Item("car 1.6 2.2 0.7 1382684", Mat.model(x, 0f, z, 30f, 0f, 0f, 1f))
                "drone" -> {
                    items +=
                        Item(
                            "car 2.6 2.6 0.8 2106922",
                            Mat.model(x, 15f, z, wall * 40, 0f, 0f, 1f),
                            true,
                        )
                    if (wall % 0.8f < 0.3f) dot(x, 15.6f, z, 1.4f, 0xFF4A3A, 1f)
                }
            }
            h.car?.let { c ->
                car(
                    c.x.toFloat(),
                    c.y.toFloat(),
                    heading(c, h.p).toFloat(),
                    3.4f,
                    6.4f,
                    2.6f,
                    0xFFA62B,
                    wall,
                    true,
                )
            }
        }
        for (h in sim.z.hops) {
            val (k, l) = h.sprite.split('|')
            val x = h.p.x.toFloat()
            val z = h.p.y.toFloat()
            if (h.st == 2 && landed.add(h.id)) touch(k, x, z, h.hdg.toFloat(), h.len, t)
            if (h.st == 2 && h.spd > 8)
                puffs +=
                    Puff(
                        x,
                        1f,
                        z,
                        0f,
                        0f,
                        2.5f,
                        if (sim.snow > 0.1) 0xF4F8FC else 0xB9A67A,
                        0.3f,
                        1.6f,
                        t,
                    )
            ship(
                k,
                sc.liv(l),
                x,
                z,
                (h.lift * 75).toFloat(),
                h.hdg.toFloat(),
                if (h.st == 5 && h.lift > 0) 9f else if (h.rough && h.st == 7) -2f else 1f,
                if (h.st == 0) -18f else 0f,
                h.len,
                h.lift < 0.5,
                h.st in 1..2 || h.st == 5,
                false,
                h.st != 3 && h.st != 7,
                wall,
                dark,
                -h.id,
                h.st != 3,
                h.st == 1 || h.st == 5,
            )
        }
        sim.z.smoke?.let { c ->
            val (k, l) = c.sprite.split('|')
            val x = c.p.x.toFloat()
            val z = c.p.y.toFloat()
            ship(
                k,
                sc.liv(l),
                x,
                z,
                0f,
                c.hdg.toFloat(),
                -4.5f,
                0f,
                c.len,
                true,
                true,
                false,
                false,
                wall,
                dark,
                7,
                true,
                false,
                false,
            )
            val h = Math.toRadians(c.hdg)
            val fx = sin(h).toFloat()
            val fz = -cos(h).toFloat()
            val nx = x + fx * c.len * 0.42f
            val nz = z + fz * c.len * 0.42f
            if (c.stopped > 4)
                for (i in 0..8) {
                    val q = (wall * 3 + i * 0.11f) % 1f
                    dot(
                        nx - fx * q * 12 + (i % 3 - 1) * q * 3,
                        0.6f + q * 2,
                        nz - fz * q * 12,
                        0.9f,
                        0xFFC24A,
                        1 - q,
                    )
                }
            if (c.fire > 0)
                for (i in 0..11) {
                    val q = (wall * 0.5f + i * 0.083f) % 1f
                    dot(
                        nx + sin(i * 2f) * 2 + q * 9,
                        3f + q * 30,
                        nz + q * 6,
                        2.5f + q * 9,
                        0x33383B,
                        0.5f * (1 - q) * c.fire.toFloat(),
                        true,
                    )
                    if (i < 5)
                        dot(
                            nx + sin(wall * 9 + i) * 1.5f,
                            2.4f + i * 0.7f,
                            nz + cos(wall * 7 + i),
                            2.6f,
                            0xFF8A2B,
                            0.8f * c.fire.toFloat(),
                        )
                }
            for (p in c.trucks) {
                val g = heading(p, c.p).toFloat()
                car(p.x.toFloat(), p.y.toFloat(), g, 3.6f, 8.4f, 3.2f, 0xD02E24, wall, true)
                if ((p - c.p).len() < 32 && c.fire > 0)
                    for (i in 0..7) {
                        val q = (wall * 1.6f + i * 0.125f) % 1f
                        val a = Math.toRadians(g.toDouble())
                        dot(
                            p.x.toFloat() + sin(a).toFloat() * q * 24,
                            3.4f + sin(q * 3.1f) * 5,
                            p.y.toFloat() - cos(a).toFloat() * q * 24,
                            0.9f + q * 2.2f,
                            0xEAF3F8,
                            0.6f,
                            true,
                        )
                    }
            }
            if (c.outAt < 1e11) {
                for (s in listOf(-1, 1)) for (o in listOf(0.16f, -0.12f)) {
                    val sx = x + fx * c.len * o - fz * s * 2.4f
                    val sz = z + fz * c.len * o + fx * s * 2.4f
                    items +=
                        Item(
                            "slide",
                            Mat.model(
                                sx,
                                0f,
                                sz,
                                c.hdg.toFloat() + if (s > 0) 0f else 180f,
                                0f,
                                0f,
                                1f,
                            ),
                        )
                }
                for (i in 0 until min(46, c.out / 3)) {
                    val a = i * 2.4f
                    val r = 9f + i * 0.55f
                    val sd = if (i % 2 == 0) 1 else -1
                    items +=
                        Item(
                            "man ${intArrayOf(0xc5352c, 0x2b4f7d, 0xe3b341, 0x3f6b4a, 0x4a5560)[i % 5]}",
                            Mat.model(
                                x - fz * sd * r + sin(a) * 3,
                                0f,
                                z + fx * sd * r + cos(a) * 5,
                                i * 50f,
                                0f,
                                0f,
                                1f,
                            ),
                        )
                }
            }
        }
        // Ветроуказатель у торца.
        sim.rwLand.let { r ->
            val s = if (r.a.x < sim.field.w / 2) -1 else 1
            val q =
                r.at(46.0) + V(-r.d.y, r.d.x) * (if (V(-r.d.y, r.d.x).x * s > 0) 19.0 else -19.0)
            val real = r.id.filter { it.isDigit() }.toInt() * 10
            val to = r.hdg.toFloat() + (sim.v.dir - real)
            items +=
                Item(
                    "sock ${sim.v.speed.toInt().coerceIn(0, 12)}",
                    Mat.model(
                        q.x.toFloat(),
                        0f,
                        q.y.toFloat(),
                        to + 2f * sin(wall * 2.3f),
                        0f,
                        0f,
                        1f,
                    ),
                    true,
                )
        }
        if (sim.wx == Wx.STORM) {
            flash = Bolt.flash(wall)
            if (flash > 0.05f) {
                val b = Bolt.shape(wall)
                for (i in 1 until b.size) for (k in 0..7) {
                    val u = k / 8f
                    val az =
                        Math.toRadians(
                            (b[i - 1].first + (b[i].first - b[i - 1].first) * u).toDouble()
                        )
                    val hh = b[i - 1].second + (b[i].second - b[i - 1].second) * u
                    dot(
                        cam.eye[0] + sin(az).toFloat() * 2300,
                        40 + hh * 760,
                        cam.eye[2] - cos(az).toFloat() * 2300,
                        11f,
                        0xE6ECFF,
                        flash,
                    )
                }
            }
        } else flash = 0f
        // Огни отражаются в мокром бетоне полосой к зрителю.
        if (wet && dark > 0.2f) {
            val e = cam.eye
            val n = dn
            for (i in 0 until n) {
                val o = i * 9
                val h = d[o + 1]
                if (d[o + 8] > 0.5f || h > 30f || h < 0.2f || d[o + 7] < 0.2f) continue
                val x = d[o]
                val z = d[o + 2]
                val q = h / (h + max(2f, e[1]))
                val dx = e[0] - x
                val dz = e[2] - z
                val l = hypot(dx, dz).coerceAtLeast(1f)
                if (l > 700) continue
                val c =
                    ((d[o + 4] * 255).toInt() shl 16) or
                        ((d[o + 5] * 255).toInt() shl 8) or
                        (d[o + 6] * 255).toInt()
                val a = d[o + 7]
                val s = d[o + 3]
                for (k in 0..2) {
                    val m = q * l + (k - 0.6f) * (0.8f + h * 0.35f)
                    dot(
                        x + dx / l * m,
                        0.35f,
                        z + dz / l * m,
                        s * (0.9f + k * 0.25f),
                        c,
                        a * dark * (0.42f - k * 0.1f),
                    )
                }
            }
        }
        if (sim.has(Rule.STOPBAR)) {
            val f = sim.field
            val h = f.hold
            f.edges
                .lastOrNull { it.b == h }
                ?.let { e ->
                    val q = (e.b - e.a).let { it * (1 / it.len()) }
                    for (k in -4..4) if (sim.y.bars)
                        dot(
                            (h.x - q.y * k * 2.1).toFloat(),
                            0.4f,
                            (h.y + q.x * k * 2.1).toFloat(),
                            0.9f,
                            0xFF3B30,
                            0.95f,
                        )
                }
        }
        ends(
            t,
            dark,
            sim.snow.toFloat(),
            sc.season,
            sim.wx,
            if (sim.x.dark) sim.rwLand.a.x.toFloat().let { it - 14..it + 14 } else null,
            sim.airport.id == "oms" || sim.airport.id == "o57",
        )
        return snap(cam, wall, dark, sim.wx, sim.snow.toFloat(), sc.season)
    }

    /** Кадр записи: между соседними снимками положение плавно меняется. */
    fun film(clip: Clip, u: Double, sc: Scene, cam: Cam3, wx: Wx, snow: Double): Snap {
        val f = clip.frames
        val i = f.indexOfLast { it.t <= u }.coerceIn(0, max(0, f.size - 2))
        val a = f[i]
        val b = f.getOrElse(i + 1) { a }
        val k = if (b.t > a.t) ((u - a.t) / (b.t - a.t)).toFloat().coerceIn(0f, 1f) else 0f
        val t = u.toFloat()
        begin(t)
        val dark = sc.dark
        val wet = wx == Wx.RAIN || wx == Wx.STORM
        for (m in a.marks) {
            val n = b.marks.firstOrNull { it.id == m.id && it.code == m.code } ?: m
            val far = hypot(n.x - m.x, n.y - m.y) > 90
            val x = if (far) m.x else m.x + (n.x - m.x) * k
            val z = if (far) m.y else m.y + (n.y - m.y) * k
            val lift = m.lift + (n.lift - m.lift) * k
            val dh = ((n.hdg - m.hdg + 540) % 360) - 180
            val hdg = m.hdg + dh * k
            val v = hypot(n.x - m.x, n.y - m.y) / 0.6f
            if (m.sprite == "car") {
                car(x, z, hdg, 3.4f, 6.4f, 2.6f, 0xFFA62B, t, true)
                continue
            }
            val (kind, al) = m.sprite.split('|')
            val down = n.lift < m.lift - 0.002f
            val up = n.lift > m.lift + 0.002f
            val main = m.id in clip.who
            val roll = main && lift < 0.01f && v > 12
            if (main && lift < 0.012f && v > 24 && landed.add(m.id))
                touch(kind, x, z, hdg, m.len, t)
            if (roll && landed.contains(m.id))
                spray(kind, x, z, hdg, m.len, t, wet, snow > 0.12, v > 24)
            ship(
                kind,
                sc.liv(al),
                x,
                z,
                lift * 75,
                hdg,
                if (down) (if (lift < 0.07f) 5.5f else 2.5f) else if (up) 9f else 0f,
                0f,
                m.len,
                lift < 0.62f,
                lift > 0.01f || roll,
                roll,
                v > 0.5f,
                t,
                dark,
                m.id,
                v > 0.5f || dark > 0.5f,
                main || lift > 0,
            )
        }
        ends(
            t,
            dark,
            snow.toFloat(),
            sc.season,
            wx,
            null,
            sc.sim.airport.id == "oms" || sc.sim.airport.id == "o57",
        )
        return snap(cam, t, dark, wx, snow.toFloat(), sc.season)
    }

    /** Где главный борт записи в этот миг: x, y, высота, курс, длина. */
    fun hero(clip: Clip, u: Double): FloatArray? {
        val f = clip.frames
        val i = f.indexOfLast { it.t <= u }.coerceIn(0, max(0, f.size - 2))
        val a = f.getOrNull(i) ?: return null
        val b = f.getOrElse(i + 1) { a }
        val m = a.marks.firstOrNull { it.id in clip.who && it.sprite != "car" } ?: return null
        val n = b.marks.firstOrNull { it.id == m.id } ?: m
        val k = if (b.t > a.t) ((u - a.t) / (b.t - a.t)).toFloat().coerceIn(0f, 1f) else 0f
        return floatArrayOf(
            m.x + (n.x - m.x) * k,
            m.y + (n.y - m.y) * k,
            (m.lift + (n.lift - m.lift) * k) * 75,
            m.hdg,
            m.len,
        )
    }
}

/** Монтаж: три точки съёмки на одну посадку. */
object Cinema {
    fun shoot(st: Stage, clip: Clip, u: Double, cam: Cam3) {
        val h =
            st.hero(clip, u)
                ?: clip.frames
                    .firstOrNull { f -> f.marks.any { it.id in clip.who } }
                    ?.let { st.hero(clip, it.t) }
                ?: return
        val t = u - clip.at
        val a = Math.toRadians(h[3].toDouble())
        val fx = sin(a).toFloat()
        val fz = -cos(a).toFloat()
        val y = h[2] + h[4] * 0.12f
        val td = st.hero(clip, clip.at) ?: h
        val side = if (td[0] > st.geo.w / 2) -1f else 1f
        val g = st.geo.tower
        if (t < -3.2) {
            val q = ((t + 9) / 6).toFloat()
            val w = h[4] * (1.5f - q * 0.3f)
            cam.from(
                h[0] - fx * w + side * w * (0.75f + q * 0.5f),
                y + h[4] * 0.32f,
                h[1] - fz * w,
                h[0],
                y,
                h[1],
                40f,
            )
        } else if (t < 2.4) {
            val e =
                listOf(
                        side to 50f,
                        side to 90f,
                        side to 15f,
                        side to -30f,
                        -side to 50f,
                        -side to 90f,
                        -side to 15f,
                        -side to -30f,
                    )
                    .minByOrNull { (s, o) ->
                        val x = td[0] + s * (30f + h[4])
                        val z = td[1] + fz * o
                        st.geo.blocked(x, z, td[0], td[1]) * 3 +
                            st.geo.blocked(x, z, td[0], td[1] + fz * 60)
                    }!!
            val ex = td[0] + e.first * (30f + h[4])
            val ez = td[1] + fz * e.second
            cam.from(ex, 7f, ez, h[0], y, h[1], if (t < 0) 34f else 40f)
        } else if (t < 5 || g == null) {
            val w = h[4] * 1.35f
            cam.from(
                h[0] + fx * w * 0.8f + side * w * 0.9f,
                h[4] * 0.42f,
                h[1] + fz * w * 0.8f,
                h[0],
                y,
                h[1],
                42f,
            )
        } else {
            val dx = h[0] - g[0]
            val dz = h[1] - g[2]
            val l = hypot(dx, dz)
            cam.from(
                g[0] + dx / l * 9,
                40f,
                g[2] + dz / l * 9,
                h[0],
                y,
                h[1],
                (58f * h[4] * 1.6f / l).coerceIn(9f, 40f),
            )
        }
    }
}
