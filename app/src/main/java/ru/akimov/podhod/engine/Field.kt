package ru.akimov.podhod.engine

import kotlin.math.*

data class V(val x: Double, val y: Double) {
    operator fun plus(o: V) = V(x + o.x, y + o.y)

    operator fun minus(o: V) = V(x - o.x, y - o.y)

    operator fun times(k: Double) = V(x * k, y * k)

    fun len() = hypot(x, y)

    fun dot(o: V) = x * o.x + y * o.y
}

/** Курс на экране: 0 — вверх, 90 — вправо. */
fun heading(a: V, b: V) = Math.toDegrees(atan2(b.x - a.x, a.y - b.y))

fun turnTo(a: Double, b: Double): Double {
    var d = (b - a) % 360
    if (d > 180) d -= 360
    if (d < -180) d += 360
    return d
}

enum class Size(val ru: String, val len: Double) {
    S("малый", 24.0),
    M("средний", 30.0),
    H("тяжёлый", 41.0),
}

class Stand(
    val id: String,
    val p: V,
    val nose: Double,
    val lane: V,
    val big: Boolean = false,
    val cargo: Boolean = false,
    val bridge: Boolean = true,
    val extra: Boolean = false,
)

/** Полоса: a — порог, с которого работают при этом ветре, b — дальний конец. */
class Runway(
    val id: String,
    val a: V,
    val b: V,
    val land: Boolean,
    val dep: Boolean,
    val group: Int,
) {
    val len = (b - a).len()
    val d = (b - a) * (1 / len)
    val hdg = heading(a, b)

    fun at(s: Double) = a + d * s
}

/** Выход с полосы: точка схода, место за линией «стоп», дальше — рулёжка. */
class Exit(val rw: Int, val s: Double, val hold: V, val join: V, val side: Int = 0)

/**
 * Поток на рулёжках односторонний, поэтому встречных бортов не бывает. cross — номер полосы,
 * которую ребро пересекает.
 */
class Edge(val a: V, val b: V, val cross: Int = -1)

class Field(
    val w: Double,
    val h: Double,
    val runways: List<Runway>,
    val exits: List<Exit>,
    var edges: List<Edge>,
    val stands: List<Stand>,
    /** Место ожидания перед взлётом и точка на полосе. */
    val hold: V,
    val lineup: V,
    val note: String = "",
) {
    val landing = runways.indexOfFirst { it.land }
    val dep = runways.indexOfFirst { it.dep }

    /** Обычный путь по одностороннему движению. */
    fun route(from: V, to: V) = path(edges, from, to)

    var name: (Edge) -> String = { "" }
    /**
     * Рулёжки, по которым сходят с полосы: буквы снизу вверх, у торца посадки своя буква тоже есть.
     */
    val gates: List<Pair<Exit, Char>> by lazy {
        val r = ArrayList<Pair<Exit, Char>>()
        var n = 0
        for (rw in exits.map { it.rw }.distinct().sortedBy { runways[it].a.x }) {
            val ex = exits.filter { it.rw == rw }
            val rows = ArrayList<Double>()
            for (y in (ex.map { it.hold.y } + runways[rw].a.y).sortedDescending()) if (
                rows.none { abs(it - y) < 14 }
            )
                rows += y
            for (e in ex) r +=
                e to 'A' + (n + rows.indexOfFirst { abs(it - e.hold.y) < 14 }).coerceAtMost(11)
            n += rows.size
        }
        r
    }

    fun letter(e: Exit) = gates.firstOrNull { it.first === e }?.second ?: 'A'
}

/** Кратчайший путь. toll — надбавка за ребро, ею отталкиваемся от уже занятых рулёжек. */
fun path(edges: List<Edge>, from: V, to: V, toll: (Edge) -> Double = { 0.0 }): List<Edge>? {
    val best = HashMap<V, Double>()
    val prev = HashMap<V, Edge>()
    best[from] = 0.0
    val open = ArrayList<V>()
    open += from
    while (open.isNotEmpty()) {
        val u = open.minByOrNull { best[it]!! }!!
        open.remove(u)
        if (u == to) break
        for (e in edges) if (e.a == u) {
            val n = best[u]!! + (e.b - e.a).len() + (if (e.cross >= 0) 80 else 0) + toll(e)
            if (n < (best[e.b] ?: 1e9)) {
                best[e.b] = n
                prev[e.b] = e
                if (e.b !in open) open += e.b
            }
        }
    }
    if (to !in best) return null
    val r = ArrayList<Edge>()
    var c = to
    while (c != from) {
        val e = prev[c]!!
        r.add(0, e)
        c = e.a
    }
    return r
}

/** Чертёж своего аэродрома. */
class Draft(
    var name: String = "Мой",
    var right: Boolean = false,
    var run: Int = 480,
    var exits: Int = 4,
    var links: Int = 3,
    var stands: Int = 6,
    var big: Int = 1,
) {
    fun code() =
        listOf(name.filter { it !in ";,|=\n" }, if (right) 1 else 0, run, exits, links, stands, big)
            .joinToString(";")

    companion object {
        fun parse(s: String?): Draft? =
            try {
                s!!.split(";").let {
                    require(it.size == 7)
                    Draft(
                        it[0].take(16),
                        it[1] == "1",
                        it[2].toInt().coerceIn(400, 520),
                        it[3].toInt().coerceIn(3, 5),
                        it[4].toInt().coerceIn(2, 4),
                        it[5].toInt().coerceIn(4, 8),
                        it[6].toInt().coerceIn(0, 3),
                    )
                }
            } catch (e: Exception) {
                null
            }
    }
}

class Airport(
    val id: String,
    val name: String,
    val call: String,
    val about: String,
    val needExp: Int,
    val maxDensity: Int,
    val variants: Int,
    /** Вертолётная площадка. */
    val pad: V = V(250.0, 540.0),
    val types: Set<String>? = null,
    val retro: Boolean = false,
    val build: (Int) -> Field,
) {
    /** Как зовут того, кто ведёт полосу: Старт или Вышка. */
    val role
        get() = if (call.endsWith("Старт")) "Старт" else "Вышка"

    val ground
        get() = call.substringBefore("-") + "-Руление"

    /** В аэропортах, где вышки в позывном нет, экипажи обращаются к Старту. */
    fun speak(t: String) = if (role == "Старт") t.replace("Вышка,", "Старт,") else t

    /** Где снег лежит всегда или кроме лета. */
    fun season(q: Int) = if (id == "sev" || id == "nsk" && q != 0) 3 else q

    val polar
        get() = id == "sev" || id == "nsk"

    /** Имя картинки: у Омска своя на каждый этап стройки. */
    val art
        get() = if (id == "oms" && World.omsk > 0) "oms${World.omsk}" else id

    /** Все рулёжки в обе стороны: для своих маршрутов и смены рабочей полосы. */
    fun both(): List<Edge> {
        val all = (0 until variants).flatMap { build(it).edges }
        return all + all.filter { it.cross < 0 }.map { Edge(it.b, it.a) }
    }
}

private class B {
    val e = ArrayList<Edge>()

    /** Цепочка точек, разбитая так, чтобы все узлы на прямой были соединены по порядку. */
    fun chain(vararg p: V) {
        for (i in 1 until p.size) e += Edge(p[i - 1], p[i])
    }

    fun col(x: Double, ys: List<Double>, down: Boolean) {
        val s = ys.distinct().sorted().let { if (down) it else it.reversed() }
        for (i in 1 until s.size) e += Edge(V(x, s[i - 1]), V(x, s[i]))
    }

    fun row(y: Double, xs: List<Double>) {
        val s = xs.distinct().sorted()
        for (i in 1 until s.size) e += Edge(V(s[i - 1], y), V(s[i], y))
    }
}

/**
 * Схемы сделаны по реальным аэродромам (OpenStreetMap), но сжаты по длине, чтобы всё поместилось на
 * экран телефона.
 */
object World {
    private fun tag(e: Edge, cols: Map<Double, String>, rows: Map<Double, String>) =
        if (e.a.x == e.b.x) cols[e.a.x] ?: "" else if (e.a.y == e.b.y) rows[e.a.y] ?: "" else ""

    private fun kazan(v: Int): Field {
        val up = v == 0
        val rx = 62.0
        val m = 122.0
        val ln = 200.0
        val top = 80.0
        val bot = 520.0
        val rw =
            if (up) Runway("29", V(rx, bot), V(rx, top), true, true, 0)
            else Runway("11", V(rx, top), V(rx, bot), true, true, 0)
        val st =
            listOf(
                Stand("5", V(244.0, 312.0), 90.0, V(ln, 312.0)),
                Stand("6", V(244.0, 347.0), 90.0, V(ln, 347.0)),
                Stand("7", V(244.0, 382.0), 90.0, V(ln, 382.0)),
                Stand("8", V(244.0, 417.0), 90.0, V(ln, 417.0)),
                Stand("9", V(247.0, 458.0), 90.0, V(ln, 458.0), big = true),
                Stand("20", V(161.0, 392.0), 270.0, V(ln, 392.0), bridge = false),
                Stand("21", V(161.0, 428.0), 270.0, V(ln, 428.0), bridge = false),
                Stand(
                    "Г1",
                    V(247.0, 206.0),
                    90.0,
                    V(ln, 206.0),
                    big = true,
                    cargo = true,
                    bridge = false,
                ),
                Stand("Г2", V(244.0, 250.0), 90.0, V(ln, 250.0), cargo = true, bridge = false),
                Stand("22", V(161.0, 300.0), 270.0, V(ln, 300.0), bridge = false, extra = true),
                Stand("23", V(161.0, 230.0), 270.0, V(ln, 230.0), bridge = false, extra = true),
            )
        val links = listOf(180.0, 268.0, 350.0, 492.0)
        val ex = listOf(top, 215.0, 385.0, bot)
        val b = B()
        b.col(m, ex + links, up)
        b.col(ln, links + st.map { it.lane.y }, up)
        val out = if (up) links.last() else links.first()
        for (y in links) if (y == out) b.chain(V(ln, y), V(m, y)) else b.chain(V(m, y), V(ln, y))
        val thr = if (up) bot else top
        val hold = V(88.0, thr)
        b.chain(V(m, thr), hold)
        for (y in ex) b.chain(V(88.0, y).takeIf { y != thr } ?: continue, V(m, y))
        val exits =
            ex.filter { it != thr }
                .map { Exit(0, abs(it - thr), V(88.0, it), V(m, it)) }
                .sortedBy { it.s }
        return Field(360.0, 600.0, listOf(rw), exits, b.e, st, hold, V(rx, thr)).also { f ->
            f.name = { e ->
                tag(
                    e,
                    mapOf(m to "M", ln to "перрон"),
                    mapOf(180.0 to "M4", 268.0 to "M3", 350.0 to "M2", 492.0 to "M1"),
                )
            }
        }
    }

    private fun pulkovo(v: Int): Field {
        val up = v == 0
        val l = 42.0
        val r = 318.0
        val ml = 96.0
        val mr = 264.0
        val y0 = 300.0
        val rl =
            if (up) Runway("28L", V(l, 470.0), V(l, 50.0), true, false, 0)
            else Runway("10R", V(l, 50.0), V(l, 470.0), true, false, 0)
        val rr =
            if (up) Runway("28R", V(r, 540.0), V(r, 120.0), false, true, 1)
            else Runway("10L", V(r, 120.0), V(r, 540.0), false, true, 1)
        val st =
            listOf(129.0, 163.0, 197.0, 231.0).mapIndexed { i, x ->
                Stand("${101 + i}", V(x, 344.0), 180.0, V(x, y0))
            } +
                listOf(
                    Stand("201", V(136.0, 252.0), 0.0, V(136.0, y0), big = true, bridge = false),
                    Stand(
                        "202",
                        V(181.0, 252.0),
                        0.0,
                        V(181.0, y0),
                        big = true,
                        bridge = false,
                        cargo = true,
                    ),
                    Stand("203", V(224.0, 256.0), 0.0, V(224.0, y0), bridge = false),
                )
        val b = B()
        val ex = listOf(50.0, 170.0, 345.0, 470.0)
        b.col(ml, ex.filter { it < y0 } + y0, true)
        b.col(ml, ex.filter { it > y0 } + y0, false)
        b.row(y0, listOf(ml, mr) + st.map { it.lane.x })
        val thrL = if (up) 470.0 else 50.0
        val thrR = if (up) 540.0 else 120.0
        b.chain(V(mr, y0), V(mr, thrR), V(292.0, thrR))
        for (y in ex) if (y != thrL) b.chain(V(68.0, y), V(ml, y))
        val exits =
            ex.filter { it != thrL }
                .map { Exit(0, abs(it - thrL), V(68.0, it), V(ml, it)) }
                .sortedBy { it.s }
        return Field(360.0, 600.0, listOf(rl, rr), exits, b.e, st, V(292.0, thrR), V(r, thrR))
            .also { f ->
                f.name = { e -> tag(e, mapOf(ml to "M", mr to "N"), mapOf(y0 to "перрон")) }
            }
    }

    private fun sochi(): Field {
        val x = 175.0
        val m = 122.0
        val ln = 84.0
        val r06 = Runway("06", V(x, 520.0), V(x, 120.0), true, false, 0)
        val r20 = Runway("20", V(150.0, 48.0), V(318.0, 548.0), false, true, 0)
        val st =
            listOf(Stand("1", V(40.0, 158.0), 270.0, V(ln, 158.0), big = true)) +
                listOf(202.0, 237.0, 272.0, 307.0, 342.0, 377.0).mapIndexed { i, y ->
                    Stand("${i + 2}", V(43.0, y), 270.0, V(ln, y), bridge = i < 4)
                } +
                listOf(
                    Stand("8", V(43.0, 414.0), 270.0, V(ln, 414.0), bridge = false, cargo = true),
                    Stand("9", V(43.0, 451.0), 270.0, V(ln, 451.0), bridge = false, extra = true),
                )
        val ex = listOf(290.0, 215.0, 142.0)
        val links = listOf(325.0, 396.0, 480.0)
        val b = B()
        b.col(m, ex + links, true)
        b.col(ln, links + st.map { it.lane.y } + 84.0, false)
        for (y in links) b.chain(V(m, y), V(ln, y))
        for (y in ex) b.chain(V(149.0, y), V(m, y))
        val hold = V(116.0, 48.0)
        b.chain(V(ln, 84.0), V(92.0, 56.0), hold)
        return Field(
                360.0,
                600.0,
                listOf(r06, r20),
                ex.map { Exit(0, 520 - it, V(149.0, it), V(m, it)) },
                b.e,
                st,
                hold,
                V(150.0, 48.0),
            )
            .also { f ->
                f.name = { e ->
                    tag(
                        e,
                        mapOf(m to "M", ln to "N"),
                        mapOf(325.0 to "M3", 396.0 to "M2", 480.0 to "M1"),
                    )
                }
            }
    }

    private fun sheremetyevo(v: Int): Field {
        val up = v == 0
        val l = 152.0
        val r = 210.0
        val la = 98.0
        val ra = 266.0
        val top = 60.0
        val bot = 520.0
        val rl =
            if (up) Runway("24L", V(l, bot), V(l, top), false, true, 0)
            else Runway("06R", V(l, top), V(l, bot), false, true, 0)
        val rr =
            if (up) Runway("24C", V(r, bot), V(r, top), true, false, 1)
            else Runway("06C", V(r, top), V(r, bot), true, false, 1)
        val st =
            listOf(130.0, 165.0, 200.0).mapIndexed { i, y ->
                Stand("${41 + i}", V(56.0, y), 270.0, V(la, y))
            } +
                listOf(
                    Stand("44", V(53.0, 243.0), 270.0, V(la, 243.0), big = true),
                    Stand("45", V(53.0, 288.0), 270.0, V(la, 288.0), big = true),
                ) +
                listOf(330.0, 365.0, 400.0).mapIndexed { i, y ->
                    Stand("${46 + i}", V(56.0, y), 270.0, V(la, y), extra = i == 2)
                } +
                listOf(150.0, 185.0, 220.0).mapIndexed { i, y ->
                    Stand("${11 + i}", V(308.0, y), 90.0, V(ra, y))
                } +
                listOf(Stand("14", V(311.0, 262.0), 90.0, V(ra, 262.0), big = true)) +
                listOf(304.0, 339.0, 374.0).mapIndexed { i, y ->
                    Stand("${15 + i}", V(308.0, y), 90.0, V(ra, y))
                } +
                listOf(
                    Stand(
                        "Г7",
                        V(311.0, 430.0),
                        90.0,
                        V(ra, 430.0),
                        big = true,
                        cargo = true,
                        bridge = false,
                    )
                )
        val ex = if (up) listOf(300.0, 180.0, top) else listOf(280.0, 400.0, bot)
        val thr = if (up) bot else top
        val b = B()
        b.col(ra, ex + st.filter { it.p.x > 200 }.map { it.lane.y } + thr, up)
        b.col(la, ex + st.filter { it.p.x < 200 }.map { it.lane.y } + thr, up)
        val exits = ArrayList<Exit>()
        for (y in ex) {
            b.chain(V(235.0, y), V(ra, y))
            exits += Exit(1, abs(y - thr), V(235.0, y), V(ra, y), 1)
            b.e += Edge(V(181.0, y), V(127.0, y), 0)
            b.chain(V(127.0, y), V(la, y))
            exits += Exit(1, abs(y - thr), V(181.0, y), V(181.0, y), -1)
        }
        val hold = V(127.0, thr)
        b.chain(V(la, thr), hold)
        b.chain(V(ra, thr), V(235.0, thr))
        b.e += Edge(V(235.0, thr), V(181.0, thr), 1)
        return Field(
                400.0,
                600.0,
                listOf(rl, rr),
                exits.sortedBy { it.s },
                b.e,
                st,
                hold,
                V(l, thr),
            )
            .also { f ->
                f.name = { e ->
                    if (e.cross >= 0) "через полосу"
                    else tag(e, mapOf(la to "S", ra to "N"), emptyMap())
                }
            }
    }

    /**
     * Одна полоса, вдоль неё рулёжка M, дальше перрон с перемычками. Если полоса справа, всё
     * зеркально.
     */
    private fun comb(
        v: Int,
        ids: Pair<String, String>,
        rx: Double,
        m: Double,
        ln: Double,
        top: Double,
        bot: Double,
        ex: List<Double>,
        links: List<Double>,
        st: List<Stand>,
    ): Field {
        val up = v == 0
        val sg = if (m > rx) 1 else -1
        val hx = rx + 26 * sg
        val rw =
            if (up) Runway(ids.first, V(rx, bot), V(rx, top), true, true, 0)
            else Runway(ids.second, V(rx, top), V(rx, bot), true, true, 0)
        val b = B()
        b.col(m, ex + links, up)
        b.col(ln, links + st.map { it.lane.y }, up)
        val out = if (up) links.last() else links.first()
        for (y in links) if (y == out) b.chain(V(ln, y), V(m, y)) else b.chain(V(m, y), V(ln, y))
        val thr = if (up) bot else top
        val hold = V(hx, thr)
        b.chain(V(m, thr), hold)
        for (y in ex) if (y != thr) b.chain(V(hx, y), V(m, y))
        val exits =
            ex.filter { it != thr }
                .map { Exit(0, abs(it - thr), V(hx, it), V(m, it)) }
                .sortedBy { it.s }
        return Field(360.0, 600.0, listOf(rw), exits, b.e, st, hold, V(rx, thr)).also { f ->
            f.name = { e ->
                tag(
                    e,
                    mapOf(m to "M", ln to "перрон"),
                    links.mapIndexed { i, y -> y to "M${links.size - i}" }.toMap(),
                )
            }
        }
    }

    /**
     * Омск-Центральный: асфальтовая 07/25 и рядом старая грунтовая, на которую никто не садится.
     */
    /** Что построили в Омске: 1 — скоростной съезд, 2 — новые стоянки, 3 — второй терминал. */
    var omsk = 0

    private fun omsk(v: Int): Field {
        val ln = 160.0
        val z = omsk
        fun s(id: String, y: Double, big: Boolean = false, br: Boolean = true) =
            Stand(id, V(if (big) 113.0 else 116.0, y), 270.0, V(ln, y), big, false, br, false)
        return comb(
            v,
            "25" to "07",
            296.0,
            236.0,
            ln,
            100.0,
            500.0,
            if (z > 0) listOf(100.0, 232.0, 302.0, 372.0, 500.0)
            else listOf(100.0, 232.0, 372.0, 500.0),
            listOf(130.0, 291.0, 456.0),
            listOf(
                s("1", 200.0),
                s("2", 236.0),
                s("3", 272.0),
                s("4", 314.0, true),
                s("5", 361.0, true),
                s("6", 403.0),
                s("7", 439.0, br = false),
                Stand("Г1", V(113.0, 158.0), 270.0, V(ln, 158.0), true, true, false),
                Stand("8", V(198.0, 214.0), 90.0, V(ln, 214.0), bridge = z > 2),
                Stand("9", V(198.0, 336.0), 90.0, V(ln, 336.0), bridge = z > 2),
                Stand("10", V(198.0, 412.0), 90.0, V(ln, 412.0), bridge = z > 2, extra = z < 2),
            ) +
                if (z < 2) emptyList()
                else
                    listOf(
                        Stand("11", V(198.0, 252.0), 90.0, V(ln, 252.0), bridge = z > 2),
                        Stand("12", V(198.0, 374.0), 90.0, V(ln, 374.0), bridge = z > 2),
                    ),
        )
    }

    /** Омск 1957 года: та же полоса, перрон у вокзала со шпилем. */
    private fun omsk57(v: Int): Field {
        val ln = 160.0
        fun s(id: String, y: Double) =
            Stand(id, V(116.0, y), 270.0, V(ln, y), false, false, false, false)
        return comb(
            v,
            "25" to "07",
            296.0,
            236.0,
            ln,
            110.0,
            490.0,
            listOf(110.0, 300.0, 390.0, 490.0),
            listOf(196.0, 420.0),
            listOf(
                s("1", 230.0),
                s("2", 268.0),
                s("3", 306.0),
                s("4", 344.0),
                s("5", 382.0),
                Stand("6", V(198.0, 262.0), 90.0, V(ln, 262.0), bridge = false),
                Stand("7", V(198.0, 356.0), 90.0, V(ln, 356.0), bridge = false),
            ),
        )
    }

    private fun vladivostok(v: Int): Field {
        val ln = 160.0
        fun s(
            id: String,
            y: Double,
            big: Boolean = false,
            cargo: Boolean = false,
            br: Boolean = true,
            ex: Boolean = false,
        ) = Stand(id, V(if (big) 113.0 else 116.0, y), 270.0, V(ln, y), big, cargo, br, ex)
        return comb(
            v,
            "25L" to "07R",
            298.0,
            238.0,
            ln,
            70.0,
            530.0,
            listOf(70.0, 200.0, 395.0, 530.0),
            listOf(130.0, 262.0, 356.0, 490.0),
            listOf(
                s("1", 206.0),
                s("2", 241.0),
                s("3", 284.0, true),
                s("4", 329.0, true),
                s("5", 372.0),
                s("6", 407.0),
                s("7", 442.0, br = false),
                s("Г1", 150.0, true, true, false),
                Stand("8", V(199.0, 226.0), 90.0, V(ln, 226.0), bridge = false),
                Stand("9", V(199.0, 308.0), 90.0, V(ln, 308.0), bridge = false),
                Stand("10", V(199.0, 424.0), 90.0, V(ln, 424.0), bridge = false, extra = true),
            ),
        )
    }

    private fun tiksi(v: Int): Field {
        val ln = 204.0
        return comb(
            v,
            "03" to "21",
            96.0,
            150.0,
            ln,
            60.0,
            540.0,
            listOf(60.0, 215.0, 385.0, 540.0),
            listOf(215.0, 300.0, 385.0),
            listOf(245.0, 279.0, 321.0, 355.0).mapIndexed { i, y ->
                Stand("${i + 1}", V(248.0, y), 90.0, V(ln, y), bridge = false)
            } +
                Stand(
                    "Г",
                    V(250.0, 418.0),
                    90.0,
                    V(ln, 372.0),
                    big = true,
                    cargo = true,
                    bridge = false,
                ),
        )
    }

    /** Норильск: одна полоса 01/19, перрон у вокзала. */
    private fun norilsk(v: Int): Field {
        val ln = 150.0
        fun s(id: String, y: Double, big: Boolean = false, cargo: Boolean = false) =
            Stand(id, V(if (big) 103.0 else 106.0, y), 270.0, V(ln, y), big, cargo, false)
        return comb(
            v,
            "01" to "19",
            268.0,
            214.0,
            ln,
            74.0,
            526.0,
            listOf(74.0, 215.0, 385.0, 526.0),
            listOf(160.0, 293.0, 436.0),
            listOf(
                s("1", 192.0),
                s("2", 228.0),
                s("3", 264.0),
                s("4", 322.0, true),
                s("5", 364.0),
                s("Г", 404.0, true, true),
            ),
        )
    }

    private fun bykovo(v: Int): Field {
        val ln = 176.0
        return comb(
            v,
            "30" to "12",
            288.0,
            232.0,
            ln,
            90.0,
            510.0,
            listOf(90.0, 220.0, 370.0, 510.0),
            listOf(195.0, 300.0, 430.0),
            listOf(228.0, 262.0, 330.0, 364.0, 398.0).mapIndexed { i, y ->
                Stand("${i + 1}", V(132.0, y), 270.0, V(ln, y), bridge = false)
            } +
                listOf(
                    Stand(
                        "Г",
                        V(130.0, 176.0),
                        270.0,
                        V(ln, 210.0),
                        big = true,
                        cargo = true,
                        bridge = false,
                    )
                ),
        )
    }

    /** Садятся на дальнюю полосу, взлетают с ближней: каждый севший пересекает её. */
    private fun koltsovo(v: Int): Field {
        val up = v == 0
        val l = 54.0
        val r = 112.0
        val m = 168.0
        val ln = 236.0
        val top = 60.0
        val bot = 530.0
        val rl =
            if (up) Runway("26R", V(l, bot), V(l, top), true, false, 0)
            else Runway("08L", V(l, top), V(l, bot), true, false, 0)
        val rr =
            if (up) Runway("26L", V(r, bot), V(r, top), false, true, 1)
            else Runway("08R", V(r, top), V(r, bot), false, true, 1)
        val st =
            listOf(170.0, 205.0, 240.0).mapIndexed { i, y ->
                Stand("${i + 1}", V(280.0, y), 90.0, V(ln, y))
            } +
                listOf(
                    Stand("4", V(283.0, 282.0), 90.0, V(ln, 282.0), big = true),
                    Stand("5", V(283.0, 327.0), 90.0, V(ln, 327.0), big = true),
                ) +
                listOf(369.0, 404.0, 439.0).mapIndexed { i, y ->
                    Stand("${i + 6}", V(280.0, y), 90.0, V(ln, y), extra = i == 2)
                } +
                listOf(
                    Stand(
                        "Г3",
                        V(283.0, 126.0),
                        90.0,
                        V(ln, 126.0),
                        big = true,
                        cargo = true,
                        bridge = false,
                    )
                )
        val links = listOf(104.0, 222.0, 345.0, 470.0)
        val thr = if (up) bot else top
        val ex = if (up) listOf(300.0, 170.0, top) else listOf(290.0, 420.0, bot)
        val b = B()
        b.col(m, ex + links + thr, up)
        b.col(ln, links + st.map { it.lane.y }, up)
        val out = if (up) links.last() else links.first()
        for (y in links) if (y == out) b.chain(V(ln, y), V(m, y)) else b.chain(V(m, y), V(ln, y))
        val exits =
            ex.map { y ->
                b.e += Edge(V(83.0, y), V(141.0, y), 1)
                b.chain(V(141.0, y), V(m, y))
                Exit(0, abs(y - thr), V(83.0, y), V(83.0, y))
            }
        val hold = V(141.0, thr)
        b.chain(V(m, thr), hold)
        return Field(
                360.0,
                600.0,
                listOf(rl, rr),
                exits.sortedBy { it.s },
                b.e,
                st,
                hold,
                V(r, thr),
            )
            .also { f ->
                f.name = { e ->
                    if (e.cross >= 0) "через полосу"
                    else
                        tag(
                            e,
                            mapOf(m to "M", ln to "перрон"),
                            mapOf(104.0 to "M4", 222.0 to "M3", 345.0 to "M2", 470.0 to "M1"),
                        )
                }
            }
    }

    /** Две полосы по краям, терминал посередине, движение по кругу. */
    private fun domodedovo(v: Int): Field {
        val up = v == 0
        fun y(k: Double) = if (up) k else 600 - k
        val l = 40.0
        val r = 360.0
        val a = 92.0
        val b0 = 308.0
        val l1 = 128.0
        val l2 = 272.0
        val rl = Runway(if (up) "32L" else "14R", V(l, y(540.0)), V(l, y(60.0)), true, false, 0)
        val rr = Runway(if (up) "32R" else "14L", V(r, y(540.0)), V(r, y(60.0)), false, true, 1)
        val st =
            listOf(150.0, 185.0).mapIndexed { i, q ->
                Stand("${i + 1}", V(172.0, q), 90.0, V(l1, q))
            } +
                listOf(
                    Stand("3", V(169.0, 228.0), 90.0, V(l1, 228.0), big = true),
                    Stand("4", V(169.0, 274.0), 90.0, V(l1, 274.0), big = true),
                ) +
                listOf(320.0, 355.0, 390.0).mapIndexed { i, q ->
                    Stand("${i + 5}", V(172.0, q), 90.0, V(l1, q), extra = i == 2)
                } +
                listOf(150.0, 185.0, 220.0).mapIndexed { i, q ->
                    Stand("${i + 11}", V(228.0, q), 270.0, V(l2, q))
                } +
                listOf(Stand("14", V(231.0, 262.0), 270.0, V(l2, 262.0), big = true)) +
                listOf(304.0, 339.0).mapIndexed { i, q ->
                    Stand("${i + 15}", V(228.0, q), 270.0, V(l2, q))
                } +
                listOf(
                    Stand(
                        "Г5",
                        V(231.0, 386.0),
                        270.0,
                        V(l2, 386.0),
                        big = true,
                        cargo = true,
                        bridge = false,
                    )
                )
        val ex = listOf(330.0, 200.0, 60.0)
        val lo = 470.0
        val hi = 100.0
        val b = B()
        b.col(a, ex.map { y(it) } + y(lo), up)
        b.col(l1, listOf(y(lo), y(hi)) + st.filter { it.p.x < 200 }.map { it.lane.y }, !up)
        b.col(l2, listOf(y(lo), y(hi)) + st.filter { it.p.x > 200 }.map { it.lane.y }, !up)
        b.row(y(lo), listOf(a, l1, l2))
        b.row(y(hi), listOf(l1, l2, b0))
        b.chain(V(b0, y(hi)), V(b0, y(540.0)), V(334.0, y(540.0)))
        for (q in ex) b.chain(V(66.0, y(q)), V(a, y(q)))
        return Field(
                400.0,
                600.0,
                listOf(rl, rr),
                ex.map { Exit(0, 540 - it, V(66.0, y(it)), V(a, y(it))) },
                b.e,
                st,
                V(334.0, y(540.0)),
                V(r, y(540.0)),
            )
            .also { f ->
                f.name = { e ->
                    tag(
                        e,
                        mapOf(a to "M", l1 to "запад", l2 to "восток", b0 to "N"),
                        mapOf(lo to "K", hi to "L"),
                    )
                }
            }
    }

    /** Две полосы крестом, терминал справа. */
    private fun vnukovo(): Field {
        val x = 178.0
        val m = 234.0
        val ln = 276.0
        val r24 = Runway("24", V(x, 536.0), V(x, 110.0), true, false, 0)
        val r19 = Runway("19", V(204.0, 44.0), V(48.0, 552.0), false, true, 0)
        val st =
            listOf(150.0, 185.0, 220.0).mapIndexed { i, y ->
                Stand("${i + 1}", V(319.0, y), 90.0, V(ln, y))
            } +
                listOf(Stand("4", V(322.0, 262.0), 90.0, V(ln, 262.0), big = true)) +
                listOf(304.0, 339.0, 374.0).mapIndexed { i, y ->
                    Stand("${i + 5}", V(319.0, y), 90.0, V(ln, y), extra = i == 2)
                } +
                listOf(
                    Stand("А1", V(319.0, 416.0), 90.0, V(ln, 416.0), bridge = false),
                    Stand(
                        "Г9",
                        V(322.0, 458.0),
                        90.0,
                        V(ln, 458.0),
                        big = true,
                        cargo = true,
                        bridge = false,
                    ),
                )
        val ex = listOf(300.0, 212.0, 130.0)
        val links = listOf(320.0, 400.0, 490.0)
        val b = B()
        b.col(m, ex + links, true)
        b.col(ln, links + st.map { it.lane.y } + 84.0, false)
        for (y in links) b.chain(V(m, y), V(ln, y))
        for (y in ex) b.chain(V(206.0, y), V(m, y))
        val hold = V(240.0, 44.0)
        b.chain(V(ln, 84.0), V(268.0, 52.0), hold)
        return Field(
                360.0,
                600.0,
                listOf(r24, r19),
                ex.map { Exit(0, 536 - it, V(206.0, it), V(m, it)) },
                b.e,
                st,
                hold,
                V(204.0, 44.0),
            )
            .also { f ->
                f.name = { e ->
                    tag(
                        e,
                        mapOf(m to "M", ln to "перрон"),
                        mapOf(320.0 to "M3", 400.0 to "M2", 490.0 to "M1"),
                    )
                }
            }
    }

    /** Второе место ожидания в Шереметьеве: между полосами. */
    /** Аэродром, который игрок собрал сам. */
    var own: Airport? = null
    val midHold = 181.0

    val airports =
        listOf(
            Airport(
                "oms",
                "Омск",
                "Омск-Старт",
                "Одна полоса, свой терминал и Иртыш за торцом. Отсюда все начинают.",
                0,
                4,
                2,
                V(196.0, 534.0),
            ) {
                omsk(it)
            },
            Airport(
                "kzn",
                "Казань",
                "Казань-Вышка",
                "Полоса одна, а рейсов уже больше.",
                120,
                4,
                2,
                V(232.0, 548.0),
            ) {
                kazan(it)
            },
            Airport(
                "sev",
                "Тикси",
                "Тикси-Вышка",
                "Берег моря Лаптевых. Полоса три километра, а рейсов почти нет. Снег, полярная ночь и звери на рулёжке.",
                250,
                3,
                2,
                V(250.0, 520.0),
                setOf("SU95", "AT76", "L410", "C172"),
            ) {
                tiksi(it)
            },
            Airport(
                "nsk",
                "Норильск",
                "Норильск-Старт",
                "Тундра, скала рядом с полосой и метель по полгода. Рейсов немного, но возить сюда больше не на чем.",
                650,
                3,
                2,
                V(112.0, 552.0),
                setOf("B738", "A320", "A321", "SU95", "AT76", "L410", "C172"),
            ) {
                norilsk(it)
            },
            Airport(
                "led",
                "Санкт-Петербург",
                "Пулково-Вышка",
                "Одна полоса принимает, другая выпускает, между ними перрон.",
                450,
                5,
                2,
                V(222.0, 128.0),
            ) {
                pulkovo(it)
            },
            Airport(
                "svx",
                "Екатеринбург",
                "Кольцово-Вышка",
                "Садятся на дальнюю полосу, и каждый севший пересекает ту, с которой взлетают.",
                800,
                4,
                2,
                V(250.0, 560.0),
            ) {
                koltsovo(it)
            },
            Airport(
                "aer",
                "Сочи",
                "Сочи-Вышка",
                "Садятся с моря, взлетают в море, полосы пересекаются.",
                1100,
                5,
                1,
                V(246.0, 450.0),
            ) {
                sochi()
            },
            Airport(
                "vvo",
                "Владивосток",
                "Кневичи-Вышка",
                "Одна полоса и много тяжёлых бортов из Азии. Туман с моря.",
                1500,
                5,
                2,
                V(60.0, 540.0),
            ) {
                vladivostok(it)
            },
            Airport(
                "svo",
                "Шереметьево",
                "Шереметьево-Вышка",
                "Две близкие полосы: чтобы попасть к другому терминалу, их надо пересечь.",
                2100,
                6,
                2,
                V(320.0, 520.0),
            ) {
                sheremetyevo(it)
            },
            Airport(
                "vko",
                "Внуково",
                "Внуково-Вышка",
                "Полосы крестом: садятся через точку, где взлетают.",
                2600,
                5,
                1,
                V(300.0, 540.0),
            ) {
                vnukovo()
            },
            Airport(
                "dme",
                "Домодедово",
                "Домодедово-Вышка",
                "Две далёкие полосы, терминал посередине, движение по кругу.",
                3200,
                6,
                2,
                V(200.0, 560.0),
            ) {
                domodedovo(it)
            },
            Airport(
                "bkv",
                "Быково, 1979",
                "Быково-Вышка",
                "Старая техника, бумажные полоски, локатора нет.",
                1300,
                3,
                2,
                V(120.0, 520.0),
                setOf("YK40", "AN24", "T134", "IL18"),
                true,
            ) {
                bykovo(it)
            },
            Airport(
                "o57",
                "Омск, 1957",
                "Омск-Старт",
                "Новый вокзал со шпилем, поршневые моторы и грунт рядом. Локатора нет.",
                600,
                3,
                2,
                V(196.0, 534.0),
                setOf("IL14", "LI2", "IL18"),
                true,
            ) {
                omsk57(it)
            },
        )

    fun airport(id: String) =
        if (id == "own") own ?: airports.first() else airports.first { it.id == id }

    fun draft(d: Draft): Airport =
        Airport(
            "own",
            d.name.ifBlank { "Мой аэродром" },
            "${d.name.ifBlank { "Моя" }}-Вышка",
            "Построен вами.",
            0,
            if (d.stands > 5) 4 else 3,
            2,
            V(if (d.right) 330.0 else 30.0, 560.0),
        ) { v ->
            val rx = if (d.right) 292.0 else 68.0
            val sg = if (d.right) -1 else 1
            val m = rx + 58 * sg
            val ln = m + 56 * sg
            val nose = if (sg > 0) 90.0 else 270.0
            val hs = List(d.big) { 47.0 } + List(d.stands - d.big) { 36.0 } + listOf(47.0)
            val sum = hs.sum()
            var y = 300 - sum / 2
            val st =
                hs.mapIndexed { i, h ->
                    val c = y + h / 2
                    y += h
                    val big = i < d.big || i == hs.size - 1
                    Stand(
                        if (i == hs.size - 1) "Г1" else "${i + 1}",
                        V(ln + (if (big) 47 else 44) * sg, c),
                        nose,
                        V(ln, c),
                        big,
                        i == hs.size - 1,
                        i != hs.size - 1,
                    )
                }
            val half = d.run / 2.0
            val top = 300 - half
            val bot = 300 + half
            val lt = max(top + 10, 300 - sum / 2 - 16)
            val lb = min(bot - 10, 300 + sum / 2 + 16)
            val links =
                (0 until d.links)
                    .map { i ->
                        var q = lt + (lb - lt) * i / (d.links - 1)
                        if (i in 1 until d.links - 1)
                            while (st.any { abs(it.lane.y - q) < 13 }) q += 3.0
                        q
                    }
                    .distinct()
            comb(
                v,
                "18" to "36",
                rx,
                m,
                ln,
                top,
                bot,
                (0 until d.exits).map { top + (bot - top) * it / (d.exits - 1) },
                links,
                st,
            )
        }
}

class AcType(val code: String, val size: Size, val sprite: String, val name: String = code)

class Airline(
    val code: String,
    val call: String,
    val types: List<String>,
    val cargo: Boolean = false,
)

/** Кто летает. Чтобы поставить другие авиакомпании, достаточно поменять этот список. */
object Fleet {
    val types =
        listOf(
                AcType("A320", Size.M, "narrow"),
                AcType("B738", Size.M, "narrow"),
                AcType("A321", Size.M, "narrow"),
                AcType("SU95", Size.M, "jet"),
                AcType("MC21", Size.M, "narrow"),
                AcType("AT76", Size.S, "prop"),
                AcType("L410", Size.S, "prop"),
                AcType("A333", Size.H, "wide"),
                AcType("B77W", Size.H, "wide"),
                AcType("IL96", Size.H, "quad"),
                AcType("C172", Size.S, "ga", "лёгкий одномоторный"),
                AcType("A124", Size.H, "ruslan", "Ан-124 «Руслан»"),
                AcType("IL76", Size.H, "ilyushin", "Ил-76"),
                AcType("BE20", Size.M, "amphib", "амфибия Бе-200"),
                AcType("YK40", Size.S, "yak", "Як-40"),
                AcType("AN24", Size.S, "prop", "Ан-24"),
                AcType("T134", Size.M, "tu", "Ту-134"),
                AcType("IL18", Size.M, "il18", "Ил-18"),
                AcType("IL14", Size.S, "il14", "Ил-14"),
                AcType("LI2", Size.S, "li2", "Ли-2"),
            )
            .associateBy { it.code }
    /** Позывные настоящие, раскраски выдуманные: чужих логотипов в игре нет. */
    val airlines =
        listOf(
            Airline("АФЛ", "Аэрофлот", listOf("A320", "A321", "B738", "A333", "SU95")),
            Airline("АФЛ", "Аэрофлот", listOf("A320", "A321", "B738", "B77W")),
            Airline("СБИ", "Сибирь", listOf("A320", "A321", "B738")),
            Airline("СВР", "Свердловский", listOf("A320", "A321")),
            Airline("СДМ", "Россия", listOf("B77W", "A333", "A320", "B738")),
            Airline("ПБД", "Победа", listOf("B738")),
            Airline("ЮТА", "ЮТэйр", listOf("AT76", "B738", "AT76")),
            Airline("ЛЛМ", "Ямал", listOf("SU95", "A320")),
            Airline("АЗО", "Азимут", listOf("SU95")),
            Airline("АУЛ", "Смартавиа", listOf("B738", "A320")),
            Airline("ВАС", "Атран", listOf("B738"), true),
            Airline("ТХИ", "Туркиш", listOf("B738", "A321", "A333")),
            Airline("ЦСН", "Чайна Саузерн", listOf("A333", "B77W")),
        )
    /** Не ходят по расписанию: частники, гости и борты старых лет. */
    val special =
        listOf(
            Airline("РА", "Борт", listOf("C172")),
            Airline("СПС", "Спасатель", listOf("BE20")),
            Airline("ВДА", "Волга-Днепр", listOf("A124", "IL76"), true),
            Airline("ГОС", "Спецборт", listOf("IL96")),
        )
    val retro =
        listOf(
            Airline(
                "ССР",
                "Союз",
                listOf("YK40", "AN24", "T134", "IL18", "YK40", "T134", "IL14", "IL14", "LI2", "LI2"),
            )
        )
}
