package ru.akimov.podhod.view

import kotlin.math.*
import ru.akimov.podhod.engine.*

/** Молнии: когда и где сверкнуло. Один и тот же расчёт для картинки и для грома. */
object Bolt {
    /** Выключают те, кому мешают вспышки. */
    var on = true

    private fun h(i: Int, k: Int) =
        (((i * 7919 + k * 104729) * 2654435761L) ushr 9 and 1023) / 1023f

    /** Время начала разряда с номером i. */
    fun at(i: Int) = i * 11f + h(i, 1) * 7f

    fun index(t: Float) = floor(t / 11f).toInt().let { if (t >= at(it)) it else it - 1 }

    /** Яркость вспышки: удар и слабый повтор. */
    fun flash(t: Float): Float {
        if (!on) return 0f
        val q = t - at(index(t))
        return if (q < 0f || q > 0.6f) 0f
        else if (q < 0.22f) 1 - q / 0.22f else if (q < 0.3f) 0f else 0.45f * (1 - (q - 0.3f) / 0.3f)
    }

    /** Ломаная разряда: азимут в градусах и высота от нуля до единицы. */
    fun shape(t: Float): List<Pair<Float, Float>> {
        val i = index(t)
        val az = h(i, 2) * 360
        var a = az
        return List(11) { k ->
            a += (h(i, 10 + k) - 0.5f) * 5
            a to 1 - k / 10f
        }
    }
}

/**
 * Что видно вокруг самого вида: рамы вышки, кабина, бинокль, капли на стекле. Размеры в точках dp.
 */
object Glass {
    private fun a(c: Int, al: Float) = ((al.coerceIn(0f, 1f) * 255).toLong() shl 24) or c.toLong()

    private fun fr(v: Float) = v - floor(v)

    /** Капли: одни стоят, другие сползают. */
    fun drops(g: Pen, w: Float, h: Float, t: Float, dark: Float) {
        for (i in 0 until 70) {
            val x = fr(i * 0.618f + 0.13f) * w
            val slide = i % 7 == 0
            val y =
                if (slide) fr(i * 0.37f + t * (0.05f + i % 3 * 0.03f)) * h * 1.1f
                else fr(i * 0.7549f) * h
            val r = 1.2f + fr(i * 0.271f) * 2.6f
            if (slide)
                for (k in 1..5) g.circle(
                    x + sin(y * 0.05f + k) * 0.6f,
                    y - k * 5f,
                    r * (1 - k * 0.15f),
                    a(0xDCE8F0, 0.10f),
                )
            g.circle(x, y, r, a(if (dark > 0.5f) 0x4A5D70 else 0xB9CBD8, 0.42f))
            g.circle(x, y + r * 0.28f, r * 0.62f, a(0xFFFFFF, 0.20f))
            g.circle(x - r * 0.3f, y - r * 0.35f, r * 0.26f, a(0xFFFFFF, 0.75f))
        }
    }

    /** Комната вышки: стойки между стёклами, козырёк и пульт. yaw и fov — куда смотрим. */
    fun tower(
        g: Pen,
        w: Float,
        h: Float,
        yaw: Float,
        pitch: Float,
        fov: Float,
        sim: Sim,
        dark: Float,
    ) {
        val f = h / 2 / tan(Math.toRadians(fov / 2.0)).toFloat()
        val frame = if (dark > 0.5f) 0xFF0B1116 else 0xFF1B2329
        val lit = if (dark > 0.5f) 0xFF16212A else 0xFF34424C
        for (k in 0 until 10) {
            val d = ((k * 36f - yaw + 540) % 360 + 360) % 360 - 180
            if (abs(d) > 62) continue
            val x = w / 2 + tan(Math.toRadians(d.toDouble())).toFloat() * f
            val lean = (x - w / 2) * 0.05f
            val q = 7f
            g.poly(floatArrayOf(x - q + lean, 0f, x + q + lean, 0f, x + q, h, x - q, h), frame)
            g.poly(
                floatArrayOf(x - q + lean, 0f, x - q + 2 + lean, 0f, x - q + 2, h, x - q, h),
                lit,
            )
        }
        val up = pitch * 1.6f
        val top = (26f - up).coerceIn(0f, 60f)
        if (top > 0) {
            g.poly(floatArrayOf(0f, 0f, w, 0f, w, top, 0f, top), frame)
            g.line(0f, top, w, top, 1.6f, lit)
        }
        // Пульт: край стола, экран со списком бортов и ветер.
        val y = h - (52f + up * 0.6f).coerceIn(24f, 84f)
        g.poly(floatArrayOf(0f, y + 12, w * 0.5f, y, w, y + 12, w, h, 0f, h), frame)
        g.line(0f, y + 12, w * 0.5f, y, 1.8f, lit)
        g.line(w * 0.5f, y, w, y + 12, 1.8f, lit)
        val l = sim.planes.filter { it.st == St.FINAL }.sortedBy { it.eta }.take(3)
        val sx = w * 0.5f - 74
        val sy = y + 14
        g.box(sx, sy, 148f, 44f, 4f, 0xFF050B0E)
        g.box(sx, sy, 148f, 44f, 4f, 0xFF3B4A54, 1.4f)
        if (l.isEmpty()) g.text("на прямой пусто", w * 0.5f, sy + 14, 10.5f, 0xFF6F9C86)
        else
            l.forEachIndexed { i, p ->
                g.text(
                    "${p.code}  ${p.type.code}  " +
                        if (sim.x.blind) "—" else "${ceil(p.eta / p.rate).toInt()} с",
                    w * 0.5f,
                    sy + 9 + i * 13,
                    10.5f,
                    if (p.cleared) 0xFF7BE0A4 else 0xFFFFD27A,
                )
            }
        dial(g, sx - 34, sy + 16, 15f, sim)
        g.text("${sim.v.speed.roundToInt()} м/с", sx - 34, sy + 38, 9f, 0xFFB9C6CE)
        val rx = sx + 182
        g.circle(rx, sy + 22, 17f, 0xFF06140E)
        g.circle(rx, sy + 22, 17f, 0xFF2D5F48, 1.2f)
        g.circle(rx, sy + 22, 9f, 0xFF1E4433, 0.8f)
        val an = System.nanoTime() / 1e9 * 1.6
        g.line(
            rx,
            sy + 22,
            rx + (cos(an) * 16).toFloat(),
            sy + 22 + (sin(an) * 16).toFloat(),
            1.4f,
            0xAA6FE0A8,
        )
        for (p in sim.planes) if (p.lift > 0.1) {
            val d = p.p - V(sim.field.w / 2, sim.field.h / 2)
            val k = 13f / 520
            g.circle(
                rx + (d.x.toFloat() * k).coerceIn(-14f, 14f),
                sy + 22 + (d.y.toFloat() * k).coerceIn(-14f, 14f),
                1.6f,
                0xFFB7FFD8,
            )
        }
    }

    /** Стрелка ветра относительно полосы. */
    private fun dial(g: Pen, x: Float, y: Float, r: Float, sim: Sim) {
        g.circle(x, y, r, 0xFF050B0E)
        g.circle(x, y, r, 0xFF3B4A54, 1.2f)
        val n = sim.rwLand.id.filter { it.isDigit() }.toInt() * 10
        fun e(d: Int, k: Float): Pair<Float, Float> {
            val q = Math.toRadians(d.toDouble())
            return x + sin(q).toFloat() * r * k to y - cos(q).toFloat() * r * k
        }
        val p = e(n, 0.8f)
        val q = e(n + 180, 0.8f)
        g.line(p.first, p.second, q.first, q.second, 4f, 0xFF44525C)
        val s = e(sim.v.dir, 0.95f)
        val z = e(sim.v.dir, 0.1f)
        g.line(s.first, s.second, z.first, z.second, 2f, 0xFFFFC247)
        g.circle(s.first, s.second, 2.2f, 0xFFFFC247)
    }

    fun binoculars(g: Pen, w: Float, h: Float) {
        val r = min(w, h) * 0.47f
        val t = max(w, h)
        g.circle(w / 2, h / 2, r + t / 2, 0xFF05080A, t)
        g.circle(w / 2, h / 2, r, 0x88000000, 8f)
        g.circle(w / 2, h / 2, r + 1, 0xFF1C262C, 2f)
        for (k in -4..4) if (k != 0)
            g.line(
                w / 2 + k * r * 0.12f,
                h / 2 - 3,
                w / 2 + k * r * 0.12f,
                h / 2 + 3,
                1f,
                0x66000000,
            )
        g.line(w / 2 - r * 0.5f, h / 2, w / 2 + r * 0.5f, h / 2, 1f, 0x44000000)
    }

    /** Кабина: стойки остекления, козырёк приборов и два экрана. */
    fun cabin(g: Pen, w: Float, h: Float, a: Plane, sim: Sim, dark: Float, pitch: Float) {
        val body = if (dark > 0.5f) 0xFF0A0E12 else 0xFF20272C
        val edge = if (dark > 0.5f) 0xFF18222A else 0xFF3D4A53
        val y = h * 0.70f
        // Верх и стойки: два лобовых стекла и боковые.
        g.poly(
            floatArrayOf(0f, 0f, w, 0f, w, h * 0.055f, w * 0.5f, h * 0.075f, 0f, h * 0.055f),
            body,
        )
        g.line(0f, h * 0.055f, w * 0.5f, h * 0.075f, 2f, edge)
        g.line(w * 0.5f, h * 0.075f, w, h * 0.055f, 2f, edge)
        g.poly(
            floatArrayOf(
                w * 0.488f,
                h * 0.06f,
                w * 0.512f,
                h * 0.06f,
                w * 0.522f,
                y + 8,
                w * 0.478f,
                y + 8,
            ),
            body,
        )
        g.line(w * 0.488f, h * 0.07f, w * 0.478f, y + 4, 1.6f, edge)
        for (s in listOf(-1f, 1f)) {
            val c = w / 2
            g.poly(
                floatArrayOf(
                    c + s * w * 0.40f,
                    h * 0.05f,
                    c + s * w * 0.44f,
                    h * 0.05f,
                    c + s * w * 0.53f,
                    y + 30,
                    c + s * w * 0.47f,
                    y + 20,
                ),
                body,
            )
            g.line(c + s * w * 0.40f, h * 0.05f, c + s * w * 0.47f, y + 20, 1.6f, edge)
        }
        // Козырёк.
        val n = 18
        val pts = FloatArray((n + 3) * 2)
        for (i in 0..n) {
            val q = i / n.toFloat()
            pts[i * 2] = q * w
            pts[i * 2 + 1] = y + 16 * (2 * q - 1).pow(2)
        }
        pts[n * 2 + 2] = w
        pts[n * 2 + 3] = h
        pts[n * 2 + 4] = 0f
        pts[n * 2 + 5] = h
        g.poly(pts, body)
        for (i in 1..n) g.line(
            pts[i * 2 - 2],
            pts[i * 2 - 1],
            pts[i * 2],
            pts[i * 2 + 1],
            2.4f,
            edge,
        )
        val s = min(w * 0.36f, (h - y) * 0.72f)
        val top = y + (h - y - s) / 2 + 6
        val alt = a.lift * 900
        val kt =
            when (a.st) {
                St.FINAL,
                St.AWAY,
                St.HOLD -> 250 + (a.lift * 60).toInt()
                St.TAKEOFF,
                St.ROLLOUT -> min(300, (a.spd * 2.9).toInt())
                else -> (a.spd * 1.2).toInt()
            }
        // Авиагоризонт.
        val x1 = w * 0.23f - s / 2
        g.box(x1, top, s, s, 5f, 0xFF2F7CC0)
        val hz = (s * 0.5f + pitch * s * 0.018f).coerceIn(s * 0.12f, s * 0.88f)
        g.poly(
            floatArrayOf(x1, top + hz, x1 + s, top + hz, x1 + s, top + s, x1, top + s),
            0xFF8A5A2C,
        )
        g.line(x1, top + hz, x1 + s, top + hz, 1.4f, 0xFFFFFFFF)
        for (k in listOf(-2, -1, 1, 2)) {
            val yy = top + hz - k * s * 0.13f
            if (yy > top + 6 && yy < top + s - 6)
                g.line(x1 + s * 0.4f, yy, x1 + s * 0.6f, yy, 1f, 0xCCFFFFFF)
        }
        g.line(x1 + s * 0.28f, top + s / 2, x1 + s * 0.42f, top + s / 2, 3f, 0xFFFFC247)
        g.line(x1 + s * 0.58f, top + s / 2, x1 + s * 0.72f, top + s / 2, 3f, 0xFFFFC247)
        g.circle(x1 + s / 2, top + s / 2, 2f, 0xFFFFC247)
        g.box(x1, top, s * 0.24f, s, 3f, 0xCC10171C)
        g.box(x1 + s * 0.76f, top, s * 0.24f, s, 3f, 0xCC10171C)
        g.text("$kt", x1 + s * 0.12f, top + s / 2, 11f, 0xFFFFFFFF)
        g.text("${(alt / 10).roundToInt() * 10}", x1 + s * 0.88f, top + s / 2, 11f, 0xFFFFFFFF)
        g.text("км/ч", x1 + s * 0.12f, top + s - 8, 8f, 0xFF9FB0BC)
        g.text("м", x1 + s * 0.88f, top + s - 8, 8f, 0xFF9FB0BC)
        g.box(x1, top, s, s, 5f, 0xFF4A5862, 2f)
        // Карта с полосой.
        val x2 = w * 0.60f - s / 2
        g.box(x2, top, s, s, 5f, 0xFF070C10)
        val cx = x2 + s / 2
        val cy = top + s * 0.74f
        for (k in 1..2) g.circle(cx, cy, s * 0.24f * k, 0x443FE08C, 1f)
        val hd = Math.toRadians(a.hdg)
        fun pt(v: V): Pair<Float, Float> {
            val q = v - a.p
            val f = q.x * sin(hd) - q.y * cos(hd)
            val r = q.x * cos(hd) + q.y * sin(hd)
            val m = s * 0.6f / 420
            return (cx + (r * m).toFloat()).coerceIn(x2 + 3, x2 + s - 3) to
                (cy - (f * m).toFloat()).coerceIn(top + 3, top + s - 3)
        }
        for (r in sim.field.runways) {
            val p = pt(r.a)
            val q = pt(r.b)
            g.line(p.first, p.second, q.first, q.second, 3f, 0xFFDDE6EA)
        }
        for (p in sim.planes) if (p !== a && p.st != St.DONE && p.st != St.STAND) {
            val q = pt(p.p)
            g.circle(q.first, q.second, 1.8f, 0xFF6FD3FF)
        }
        g.poly(floatArrayOf(cx, cy - 6, cx + 4, cy + 5, cx - 4, cy + 5), 0xFFFFC247)
        g.text(
            "%03d°"
                .format(
                    (((a.hdg - sim.rwLand.hdg).roundToInt() +
                        sim.rwLand.id.filter { it.isDigit() }.toInt() * 10 +
                        719) % 360) + 1
                ),
            cx,
            top + 9,
            10f,
            0xFF7BE0A4,
        )
        g.box(x2, top, s, s, 5f, 0xFF4A5862, 2f)
        for (k in 0..2) g.circle(
            w * 0.415f,
            top + s * 0.25f + k * s * 0.24f,
            3.4f,
            if (a.st == St.FINAL || a.st == St.ROLLOUT || a.lift < 0.2) 0xFF5FE08A else 0xFF26323A,
        )
    }
}

/** Зал вылета: табло, окна на перрон, очередь к выходам. Всё берётся из настоящих бортов смены. */
object Hall {
    const val W = 360f
    const val H = 430f
    private val cities =
        listOf(
            "Самара",
            "Уфа",
            "Пермь",
            "Томск",
            "Тюмень",
            "Сургут",
            "Иркутск",
            "Калининград",
            "Волгоград",
            "Мурманск",
            "Чита",
            "Норильск",
            "Саратов",
            "Анапа",
            "Барнаул",
            "Якутск",
        )
    private val coats =
        longArrayOf(
            0xFFC5352C,
            0xFF2B4F7D,
            0xFFE3B341,
            0xFF3F6B4A,
            0xFF8A4F7D,
            0xFF4A5560,
            0xFFD9DCDC,
            0xFF7A5A3C,
            0xFFE08A6A,
            0xFF5C86B5,
        )
    private val hair = longArrayOf(0xFF3A2A20, 0xFF6B4A2C, 0xFF1C1A1A, 0xFFB98B55, 0xFF8C8C8C)

    private fun h(i: Int, k: Int) =
        (((i * 7919 + k * 104729 + 31) * 2654435761L) ushr 9 and 1023) / 1023f

    private fun part(sim: Sim, a: Plane) = (1 - (a.doneAt - sim.time) / a.serviceT).toFloat()

    private fun state(sim: Sim, a: Plane): Pair<String, Long>? =
        when (a.st) {
            St.FINAL -> "Подлетает" to 0xFFFFD27A
            St.HOLD,
            St.AWAY -> "Задержан" to 0xFFFF8A6A
            St.ROLLOUT,
            St.TAXI_IN -> "Приземлился" to 0xFF7BE0A4
            St.STAND -> {
                val t = part(sim, a)
                if (t < 0.4f) "Выход людей" to 0xFF7BE0A4
                else if (t < 0.62f) "Готовится" to 0xFFB9C6CE
                else if (t < 0.9f) "Посадка" to 0xFF7BE0A4 else "Выход закрыт" to 0xFFFF8A6A
            }
            St.PUSH,
            St.TAXI_OUT,
            St.LINEUP -> "Отправлен" to 0xFFB9C6CE
            St.TAKEOFF -> "Вылетел" to 0xFFB9C6CE
            else -> null
        }

    private fun man(
        g: Pen,
        x: Float,
        y: Float,
        k: Float,
        i: Int,
        walk: Float,
        bag: Boolean,
        sit: Boolean = false,
        face: Int = 1,
    ) {
        val c = coats[((h(i, 3) * 97).toInt()) % coats.size]
        val s = if (walk > 0) sin(walk) * 2.6f * k else 0f
        val leg = 0xFF27323AL
        g.circle(x, y + 0.5f * k, 4.4f * k, 0x30000000)
        if (sit) {
            g.line(x - 1.4f * k, y - 7 * k, x + face * 4 * k, y - 6.6f * k, 2.6f * k, leg)
            g.line(x + face * 4 * k, y - 6.6f * k, x + face * 4 * k, y, 2.4f * k, leg)
        } else {
            g.line(x - 1.2f * k, y - 8 * k, x - 1.2f * k - s, y, 2.5f * k, leg)
            g.line(x + 1.2f * k, y - 8 * k, x + 1.2f * k + s, y, 2.5f * k, leg)
        }
        g.box(x - 3.2f * k, y - 17 * k, 6.4f * k, 10.4f * k, 2.4f * k, c)
        g.line(x - 3f * k, y - 15 * k, x - 3.6f * k + s * 0.7f, y - 9 * k, 1.8f * k, c)
        g.line(x + 3f * k, y - 15 * k, x + 3.6f * k - s * 0.7f, y - 9 * k, 1.8f * k, c)
        g.circle(x, y - 20 * k, 2.9f * k, 0xFFE8C6A2)
        g.circle(x, y - 21 * k, 2.7f * k, hair[i % hair.size])
        if (bag) {
            val b = x - face * 7 * k
            g.box(
                b - 2.4f * k,
                y - 7.5f * k,
                4.8f * k,
                7 * k,
                1.2f * k,
                coats[(i * 3 + 4) % coats.size],
            )
            g.line(b, y - 7.5f * k, x - face * 3.4f * k, y - 10 * k, 0.8f * k, 0xFF3A444C)
        }
    }

    /** Борт за окном, вид сбоку. */
    private fun jet(
        g: Pen,
        x: Float,
        y: Float,
        k: Float,
        a: Plane,
        col: Pair<Long, Long>,
        dark: Float,
    ) {
        val l =
            58f *
                k *
                when (a.size) {
                    Size.S -> 0.62f
                    Size.M -> 0.85f
                    Size.H -> 1.12f
                }
        val r = l * 0.085f
        val w = if (dark > 0.5f) 0xFF9AA8B5 else 0xFFF4F6F8
        g.line(x - l * 0.42f, y, x + l * 0.42f, y, r * 2, w)
        g.poly(
            floatArrayOf(
                x + l * 0.36f,
                y - r * 0.8f,
                x + l * 0.52f,
                y - r * 0.5f,
                x + l * 0.52f,
                y - r * 0.1f,
                x + l * 0.3f,
                y + r * 0.7f,
            ),
            w,
        )
        g.poly(
            floatArrayOf(
                x + l * 0.33f,
                y - r * 0.4f,
                x + l * 0.44f,
                y - l * 0.26f,
                x + l * 0.52f,
                y - l * 0.26f,
                x + l * 0.5f,
                y - r * 0.4f,
            ),
            col.first,
        )
        g.line(x - l * 0.4f, y + r * 0.35f, x + l * 0.4f, y + r * 0.35f, r * 0.35f, col.second)
        for (i in 0 until 9) g.circle(
            x - l * 0.3f + i * l * 0.07f,
            y - r * 0.25f,
            r * 0.17f,
            if (dark > 0.4f) 0xFFFFDFA0 else 0xFF25313A,
        )
        g.poly(
            floatArrayOf(
                x - l * 0.47f,
                y - r * 0.5f,
                x - l * 0.41f,
                y - r * 0.75f,
                x - l * 0.39f,
                y - r * 0.2f,
                x - l * 0.47f,
                y - r * 0.15f,
            ),
            0xFF25313A,
        )
        g.poly(
            floatArrayOf(
                x - l * 0.06f,
                y + r * 0.3f,
                x + l * 0.1f,
                y + r * 0.3f,
                x + l * 0.22f,
                y + r * 1.5f,
                x + l * 0.14f,
                y + r * 1.5f,
            ),
            0xFFB9C3CB,
        )
        g.line(x - l * 0.02f, y + r * 1.35f, x + l * 0.09f, y + r * 1.35f, r * 0.9f, 0xFFD5DCE1)
        for (q in listOf(-0.32f, 0.08f)) {
            g.line(x + l * q, y + r, x + l * q, y + r * 1.9f, r * 0.2f, 0xFF59646C)
            g.circle(x + l * q, y + r * 2f, r * 0.36f, 0xFF15191C)
        }
    }

    fun draw(g: Pen, sim: Sim, sc: Scene) {
        val t = sim.time.toFloat()
        val d = sc.dark
        val on = sim.planes.filter { it.st != St.DONE && !it.hang }
        fun mix(a: Int, b: Int): Long {
            fun c(s: Int): Long {
                return ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * d)
                    .toInt()
                    .toLong()
            }
            return 0xFF000000 or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        g.box(0f, 0f, W, H, 0f, 0xFFC9CFD2)
        // Окна во всю стену.
        val y0 = 96f
        val y1 = 226f
        for (i in 0 until 13) g.box(
            0f,
            y0 + i * 6f,
            W,
            6.6f,
            0f,
            mix(
                listOf(
                    0x6FA6D8,
                    0x7FB1DD,
                    0x8FBCE2,
                    0x9FC6E6,
                    0xAFD0EA,
                    0xBDD8ED,
                    0xC9DFF0,
                    0xD3E5F2,
                    0xDCE9F3,
                    0xE2ECF3,
                    0xE6EEF3,
                    0xEAF0F3,
                    0xECF1F3,
                )[i],
                listOf(
                    0x070D1C,
                    0x080F20,
                    0x0A1224,
                    0x0C1529,
                    0x0E182E,
                    0x111C33,
                    0x142038,
                    0x17243D,
                    0x1B2942,
                    0x1F2D46,
                    0x23324A,
                    0x27364E,
                    0x2B3A52,
                )[i],
            ),
        )
        g.box(0f, y0 + 76, W, y1 - y0 - 76, 0f, mix(0x9BA3A8, 0x2A3138))
        g.box(0f, y0 + 72, W, 5f, 0f, mix(0x6F8F5A, 0x1C2A22))
        if (sim.wx == Wx.SNOW) g.box(0f, y0 + 76, W, 14f, 0f, mix(0xE8EEF3, 0x55606C))
        if (Bolt.on && sim.wx == Wx.STORM) {
            val f = Bolt.flash((System.nanoTime() / 1e9 % 10000).toFloat())
            if (f > 0) g.box(0f, y0, W, 78f, 0f, ((f * 110).toLong() shl 24) or 0xE8EEFF)
        }
        val bays =
            on.filter { it.st == St.STAND }
                .sortedWith(compareBy({ !(it.stand?.bridge ?: false) }, { it.stand?.id }))
                .take(3)
                .sortedBy { it.stand?.id }
        // По рулёжке за окном едут те, кто в движении.
        for (a in on) if (a.st == St.TAXI_IN || a.st == St.TAXI_OUT)
            jet(g, (a.p.y / sim.field.h * W).toFloat(), y0 + 84, 0.6f, a, sc.colors(a), d)
        val bx = floatArrayOf(62f, 180f, 298f)
        bays.forEachIndexed { i, a -> jet(g, bx[i], y0 + 104, 1.5f, a, sc.colors(a), d) }
        if (sim.wx == Wx.RAIN || sim.wx == Wx.STORM)
            for (i in 0 until 46) {
                val x = (i * 0.618f % 1f) * W
                val y = y0 + ((i * 0.371f + t * 0.9f) % 1f) * (y1 - y0)
                g.line(x, y, x - 1f, y + 6, 0.6f, 0x66D6E6F2)
            }
        for (i in 0..6) g.box(i * 60f - 1.6f, y0, 3.2f, y1 - y0, 0f, 0xFF7E8A92)
        g.box(0f, y0 + 34, W, 1.6f, 0f, 0xFF7E8A92)
        g.box(0f, y0 - 6, W, 7f, 0f, 0xFFE9ECED)
        g.box(0f, y1 - 4, W, 8f, 0f, 0xFFAEB7BC)
        // Табло.
        g.box(8f, 6f, W - 16, 82f, 5f, 0xFF0C1216)
        g.box(8f, 6f, W - 16, 82f, 5f, 0xFF39464F, 1.4f)
        g.text("Рейс", 40f, 15f, 8f, 0xFF7F909B)
        g.text("Город", 128f, 15f, 8f, 0xFF7F909B)
        g.text("Выход", 218f, 15f, 8f, 0xFF7F909B)
        g.text("Состояние", 296f, 15f, 8f, 0xFF7F909B)
        val rows =
            on.filter { !it.airline.cargo && it.type.sprite != "ga" }
                .sortedBy {
                    when (it.st) {
                        St.STAND -> 0
                        St.TAXI_IN,
                        St.ROLLOUT -> 1
                        St.FINAL -> 2
                        else -> 3
                    }
                }
                .mapNotNull { a -> state(sim, a)?.let { a to it } }
                .take(5)
        rows.forEachIndexed { i, (a, s) ->
            val y = 28f + i * 12.4f
            if (i % 2 == 0) g.box(10f, y - 6, W - 20, 12.4f, 0f, 0xFF131C22)
            g.text(a.code, 40f, y, 9.5f, 0xFFFFD27A)
            g.text(cities[(a.num * 7 + a.id) % cities.size], 128f, y, 9.5f, 0xFFF2F5F6)
            g.text(a.stand?.id ?: "—", 218f, y, 9.5f, 0xFFF2F5F6)
            g.text(s.first, 296f, y, 9.5f, s.second)
        }
        if (rows.isEmpty()) g.text("Рейсов пока нет", W / 2, 48f, 10f, 0xFF7F909B)
        // Пол с отражением окон.
        for (i in 0 until 12) {
            val a0 = y1 + 4 + (i / 12f).pow(1.5f) * (H - y1)
            val a1 = y1 + 4 + ((i + 1) / 12f).pow(1.5f) * (H - y1)
            g.box(0f, a0, W, a1 - a0 + 0.5f, 0f, if (i % 2 == 0) 0xFFD3D6D4 else 0xFFC8CCCB)
        }
        for (i in -8..8) g.line(W / 2 + i * 26f, y1 + 4, W / 2 + i * 74f, H, 0.8f, 0x30FFFFFF)
        for (i in 0 until 6) g.box(
            i * 60f + 8,
            y1 + 6,
            44f,
            40f,
            0f,
            ((0x38L) shl 24) or (mix(0xCFE4F4, 0x223047) and 0xFFFFFF),
        )
        // Выходы: дверь, стойка и номер.
        val folk = ArrayList<Pair<Float, () -> Unit>>()
        for (i in 0..2) {
            val a = bays.getOrNull(i)
            val x = bx[i]
            val tt = if (a != null) part(sim, a) else -1f
            val open = a != null && (tt < 0.4f || tt in 0.62f..0.9f)
            g.box(x + 22, y1 - 46, 24f, 50f, 2f, 0xFF4A5660)
            g.box(x + 24, y1 - 44, 20f, 48f, 1f, if (open) 0xFF1D262C else 0xFF8FA0AB)
            g.box(x - 40, y1 - 58, 60f, 15f, 3f, if (open) 0xFF2E9E63 else 0xFF2A353D)
            g.text(
                if (a != null) "Выход ${a.stand!!.id}" else "Выход",
                x - 10,
                y1 - 50.5f,
                9f,
                0xFFFFFFFF,
            )
            folk +=
                y1 + 18 to
                    {
                        g.box(x - 8, y1 - 2, 26f, 20f, 2f, 0xFF2F6D8D)
                        g.box(x - 9, y1 - 4, 28f, 4f, 1f, 0xFFE9ECED)
                        man(g, x + 4, y1 + 2, 0.9f, 500 + i, 0f, false)
                    }
            if (a == null) continue
            val cargo = a.airline.cargo
            val n =
                if (cargo) 0
                else
                    when (a.size) {
                        Size.S -> 8
                        Size.M -> 13
                        Size.H -> 17
                    }
            for (j in 0 until n) {
                val id = a.id * 40 + j
                val hx = x + 34
                val hy = y1 + 6
                if (tt < 0.4f) {
                    val q = tt / 0.4f * 1.6f - j * 0.05f
                    if (q in 0f..1f) {
                        val ex = if (i < 2) -14f else W + 14
                        val px = hx + (ex - hx) * q
                        val py = hy + 60 + h(id, 1) * 70
                        val yy = hy + (py - hy) * min(1f, q * 2.4f)
                        folk +=
                            yy to
                                {
                                    man(
                                        g,
                                        px,
                                        yy,
                                        0.8f + (yy - y1) * 0.0028f,
                                        id,
                                        t * 9 + j,
                                        j % 3 != 0,
                                        face = if (ex < hx) -1 else 1,
                                    )
                                }
                    }
                } else {
                    val go = ((tt - 0.62f) / 0.28f * (n + 2) - j) / 1.6f
                    if (go >= 1f) continue
                    val sx = x - 44 + (j % 6) * 15f + (if (j >= 6) 6 else 0)
                    val sy = y1 + 66 + (j / 6) * 34f
                    val qx = hx - 4 + (j % 2) * 5f
                    val qy = hy + 18 + min(j, 8) * 6f
                    if (tt < 0.56f) {
                        val ar = ((tt - 0.4f) / 0.16f * 2.2f - j * 0.09f).coerceIn(0f, 1f)
                        if (ar <= 0f) continue
                        val px = -14f + (sx + 14) * ar
                        if (ar < 1f)
                            folk += sy + 6 to { man(g, px, sy + 6, 1f, id, t * 9 + j, j % 2 == 0) }
                        else
                            folk +=
                                sy to
                                    {
                                        man(
                                            g,
                                            sx,
                                            sy,
                                            0.98f,
                                            id,
                                            0f,
                                            j % 2 == 0,
                                            true,
                                            if (j % 2 == 0) 1 else -1,
                                        )
                                    }
                    } else {
                        val up = ((tt - 0.56f) / 0.06f - j * 0.05f).coerceIn(0f, 1f)
                        val px: Float
                        val py: Float
                        if (go > 0f) {
                            px = qx + (hx - qx) * go
                            py = qy + (hy - qy) * go
                        } else {
                            px = sx + (qx - sx) * up
                            py = sy + (qy - sy) * up
                        }
                        folk +=
                            py to
                                {
                                    man(
                                        g,
                                        px,
                                        py,
                                        0.82f + (py - y1) * 0.0026f,
                                        id,
                                        if (go > 0f || up in 0.01f..0.99f) t * 9 + j else 0f,
                                        j % 2 == 0,
                                    )
                                }
                    }
                }
            }
        }
        // Кресла и те, кто просто идёт мимо.
        for (i in 0..2) for (r in 0..1) {
            val y = y1 + 64 + r * 34f
            folk +=
                y - 1 to
                    {
                        for (j in 0..5) {
                            val x = bx[i] - 44 + j * 15f
                            g.box(x - 6, y - 14, 12f, 9f, 2f, 0xFF3F5A6B)
                            g.box(x - 6, y - 7, 12f, 4f, 1.5f, 0xFF4F7086)
                        }
                        g.line(bx[i] - 50, y - 2, bx[i] + 38, y - 2, 1.4f, 0xFF7E8A92)
                    }
        }
        for (j in 0 until 9) {
            val v = 10f + h(j, 5) * 9
            val r = j % 2 == 0
            val x = ((h(j, 6) * 440 + t * v) % 440f).let { if (r) it - 40 else 400 - it }
            val y = H - 74 + h(j, 7) * 62
            folk +=
                y to
                    {
                        man(
                            g,
                            x,
                            y,
                            1.25f + (y - H + 74) * 0.004f,
                            900 + j,
                            t * 7 + j,
                            j % 3 != 1,
                            face = if (r) 1 else -1,
                        )
                    }
        }
        folk.sortedBy { it.first }.forEach { it.second() }
    }
}

/** Откуда смотрим: из кабины или из-за стекла вышки. */
object Views {
    /** Наклон носа, как в Stage. */
    fun pitch(a: Plane, t: Double) =
        when (a.st) {
            St.FINAL -> if (a.lift < 0.06) 5.5f else 2.5f
            St.TAKEOFF -> (a.lift * 90).toFloat().coerceIn(0f, 13f)
            St.ROLLOUT -> if (a.touch > 0) max(0f, 5f - (t - a.touch).toFloat() * 4) else 0f
            else -> 0f
        }

    /** side — куда повернута голова, в градусах. hdg — сглаженный курс. */
    fun cabin(c: Cam3, a: Plane, hdg: Float, pitch: Float, side: Float, look: Float) {
        val len = a.size.len.toFloat()
        val k = len * 1.04f / 100f
        val h = Math.toRadians(hdg.toDouble())
        val fx = sin(h).toFloat()
        val fz = -cos(h).toFloat()
        val f = Models.half(a.type.sprite) * k * 0.86f
        val y =
            (a.lift * 75).toFloat() +
                (Models.axis(a.type.sprite) + 2.4f) * k +
                sin(Math.toRadians(pitch.toDouble())).toFloat() * f
        val x = a.p.x.toFloat() + fx * f
        val z = a.p.y.toFloat() + fz * f
        val g = Math.toRadians((hdg + side).toDouble())
        val down =
            tan(
                    Math.toRadians(
                        (look - pitch * 0.55f + if (a.st == St.FINAL) 7f else 3f).toDouble()
                    )
                )
                .toFloat()
        val r = 100f
        c.from(x, y, z, x + sin(g).toFloat() * r, y - down * r, z - cos(g).toFloat() * r, 58f)
    }

    fun tower(c: Cam3, geo: Geo, yaw: Float, pitch: Float, fov: Float) {
        val t = geo.tower ?: floatArrayOf(geo.w - 24, 34f, geo.h * 0.56f)
        val a = Math.toRadians(yaw.toDouble())
        val sx = sin(a).toFloat()
        val sz = -cos(a).toFloat()
        val x = t[0] + sx * 8
        val z = t[2] + sz * 8
        val r = 200f
        c.from(
            x,
            31f,
            z,
            x + sx * r,
            31f - tan(Math.toRadians(pitch.toDouble())).toFloat() * r,
            z + sz * r,
            fov,
        )
    }

    /** Куда повернуться, чтобы увидеть точку. */
    fun aim(geo: Geo, x: Float, y: Float, z: Float): Pair<Float, Float> {
        val t = geo.tower ?: floatArrayOf(geo.w - 24, 34f, geo.h * 0.56f)
        val dx = x - t[0]
        val dz = z - t[2]
        return Math.toDegrees(atan2(dx, -dz).toDouble()).toFloat() to
            Math.toDegrees(atan2(31f - y, hypot(dx, dz)).toDouble()).toFloat()
    }
}
