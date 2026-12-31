package ru.akimov.podhod.engine

import kotlin.math.*

/** Рабочие места. Игрок берёт любой набор, остальные ведут коллеги. */
enum class Seat(val ru: String, val about: String) {
    DEL("Деливери", "Разрешения на вылет"),
    GND("Руление", "Перрон, стоянки и дорожки"),
    TWR("Старт", "Полоса: посадка и взлёт"),
    APP("Подход", "Маршруты захода и круг в небе"),
    DEP("Выход", "Набор и передача Контролю");

    val bit
        get() = 1 shl ordinal

    companion object {
        const val ALL = 31
        const val GROUND = 3
        const val TOWER = 4

        fun list(m: Int) = values().filter { m and it.bit != 0 }
    }
}

/** Точка на границе зоны. */
class Door(val name: String, val p: V)

/**
 * Улетевший борт на выходе из зоны. st: 0 — ждёт набора, 1 — набирает, 2 — просит передать
 * Контролю, 3 — ушёл.
 */
class Out(
    val id: Int,
    val call: String,
    val code: String,
    val num: Int,
    val sprite: String,
    val door: Door,
    var p: V,
    var hdg: Double,
) {
    var st = 0
    var askAt = 0.0
    var alt = 600.0
    var hit = false
    val asks
        get() = st == 0 || st == 2
}

/**
 * Девятая версия: рабочие места набором, маршруты захода, выход из зоны. Расстояния в километрах,
 * зона 36 на 54.
 */
class Zone(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private fun chance(p: Double) = s.rnd.nextDouble() < p

    fun seat(q: Seat) = set.seats and q.bit != 0

    private val live =
        !set.quiet &&
            !s.tutorial &&
            !set.calm &&
            !set.fed &&
            !s.airport.retro &&
            s.airport.id != "own"
    /** Маршруты захода ведёт игрок. */
    val routes = live && s.has(Rule.AIRWAY) && seat(Seat.APP)
    /** Выход из зоны ведёт игрок. */
    val leaving = live && s.has(Rule.CLIMB) && seat(Seat.DEP)
    val sky
        get() = routes || leaving

    val doors =
        listOf(
            Door("АРСЕН", V(2.5, 8.0)),
            Door("БУРЯК", V(33.5, 7.0)),
            Door("ВЕЛЕС", V(2.5, 46.0)),
            Door("ДУБКИ", V(33.5, 47.0)),
        )
    val center = V(18.0, 27.0)

    /** Куда садятся: направление по компасу, север вверху. */
    fun dir(r: Runway): V {
        val q = Math.toRadians(r.id.filter { it.isDigit() }.toDouble() * 10)
        return V(sin(q), -cos(q))
    }

    // ---------- Маршруты захода ----------
    private val far = listOf(6.5 to 4.0, 10.5 to 7.0, 14.5 to 10.0)
    private val memo = HashMap<String, List<V>>()

    /** Путь от точки входа до торца: 0 — короткий, 1 — средний, 2 — длинный. */
    fun path(d: Int, leg: Int, r: Runway): List<V> =
        memo.getOrPut("$d $leg ${r.id}") {
            val g = doors[d].p
            val v = dir(r)
            val n = V(-v.y, v.x)
            val q = g - center
            val side = if (q.dot(n) >= 0) 1.0 else -1.0
            val (f, w) = far[leg]
            val p = ArrayList<V>()
            p += g
            // Точка входа впереди полосы: сначала пролёт вдоль неё навстречу, потом разворот.
            if (q.dot(v) > -4) p += center + n * (side * w) + v * 3.0
            p += center - v * f + n * (side * w)
            p += center - v * (f + 0.5)
            p += center - v * 1.2
            var l: List<V> = p
            repeat(3) {
                l =
                    listOf(l.first()) +
                        l.zipWithNext().flatMap { (a, b) ->
                            listOf(a + (b - a) * 0.25, a + (b - a) * 0.75)
                        } +
                        l.last()
            }
            l
        }

    /** Сколько секунд лететь по маршруту от точки входа. */
    fun long(d: Int, leg: Int, r: Runway) =
        (if ((doors[d].p - center).dot(dir(r)) > -4) 36.0 else 28.0) + leg * 9.0

    private fun along(l: List<V>, k: Double): Pair<V, Double> {
        val all = l.zipWithNext { a, b -> (b - a).len() }
        var x = all.sum() * k.coerceIn(0.0, 1.0)
        for ((i, z) in all.withIndex()) {
            if (x <= z || i == all.size - 1) {
                val a = l[i]
                val b = l[i + 1]
                return a + (b - a) * (if (z > 0) (x / z).coerceIn(0.0, 1.0) else 0.0) to
                    Math.toDegrees(atan2(b.x - a.x, -(b.y - a.y)))
            }
            x -= z
        }
        return l.last() to 0.0
    }

    /** Где борт в зоне и куда смотрит. null — не в небе. */
    fun at(a: Plane): Pair<V, Double>? {
        if (a.st != St.FINAL && a.st != St.HOLD && a.st != St.AWAY) return null
        val r = a.rwy
        val v = dir(r)
        if (a.st == St.HOLD) {
            val w = time * 0.42 + a.id * 1.9
            val c = center + V(-v.y, v.x) * 9.0
            return c + V(cos(w), sin(w)) * 2.2 to Math.toDegrees(w) + 180
        }
        if (a.st == St.AWAY)
            return center + v * (1.0 + (time - a.landAt) * 0.4) to Math.toDegrees(atan2(v.x, -v.y))
        if (a.door < 0) return center - v * (1.2 + a.eta * 0.42) to Math.toDegrees(atan2(v.x, -v.y))
        val d = doors[a.door].p
        val t = long(a.door, max(0, a.leg), r)
        val (p, h) =
            if (a.eta > t) {
                val out = (d - center) * (1 / (d - center).len())
                d + out * ((a.eta - t) * 0.45) to Math.toDegrees(atan2(-out.x, out.y))
            } else along(path(a.door, max(0, a.leg), r), 1 - a.eta / t)
        if (time < a.loop) {
            val w = (time - a.loop) / LOOP * 2 * PI
            val n = Math.toRadians(h)
            val c = p + V(cos(n), sin(n)) * 1.6
            return c + V(-cos(n + w), -sin(n + w)) * 1.6 to h + Math.toDegrees(w)
        }
        return p to h
    }

    fun alt(a: Plane) = if (a.st == St.HOLD) 1500.0 else min(2700.0, 100 + a.eta * 62)

    /** Новый борт входит в зону. */
    internal fun enter(a: Plane) {
        a.door =
            doors.indices
                .filter { d -> s.planes.none { it.app && it.door == d && it.leg < 0 } }
                .ifEmpty { doors.indices.toList() }
                .random(s.rnd)
        a.app = true
        a.leg = -1
        a.eta = ENTRY + long(a.door, 0, a.rwy)
        a.rate = 1.0
    }

    fun canRoute(a: Plane) =
        routes && a.app && a.st == St.FINAL && !a.mute && (a.leg < 0 || a.eta > HAND + 4)

    fun canLoop(a: Plane) =
        routes &&
            a.app &&
            a.st == St.FINAL &&
            !a.mute &&
            a.leg >= 0 &&
            a.eta > HAND + 3 &&
            a.eta <= long(a.door, a.leg, a.rwy) &&
            time >= a.loop

    /** Когда сядет, если дать ему этот маршрут. */
    fun eta(a: Plane, leg: Int): Double {
        val t = long(a.door, leg, a.rwy)
        val o = long(a.door, max(0, a.leg), a.rwy)
        return if (a.eta > o) a.eta - o + t else a.eta / o * t
    }

    /** Запас до соседей по очереди: меньше нуля — сойдутся на прямой. */
    fun gap(a: Plane, leg: Int): Double {
        val t = eta(a, leg) + max(0.0, a.loop - time)
        return s.planes
            .filter {
                it !== a &&
                    it.st == St.FINAL &&
                    (!it.app || it.leg >= 0) &&
                    it.rwy.group == a.rwy.group
            }
            .minOfOrNull { o ->
                val e = o.eta / o.rate + max(0.0, o.loop - time)
                if (e <= t) t - e - max(8.0, s.trail(o.size, a.size))
                else e - t - max(8.0, s.trail(a.size, o.size))
            } ?: 99.0
    }

    /** Самый короткий маршрут, на котором борт никому не помешает. */
    fun best(a: Plane): Int =
        (0..2).firstOrNull { gap(a, it) >= 0 } ?: (0..2).maxByOrNull { gap(a, it) }!!

    fun route(a: Plane, leg: Int): Boolean {
        if (!canRoute(a) || leg == a.leg || leg !in 0..2) return false
        return s.radio { if (canRoute(a)) give(a, leg) }
    }

    internal fun give(a: Plane, leg: Int) {
        a.ask = Ask.NONE
        val n = LEGS[leg]
        s.order(
            a,
            "$n заход, ВПП ${a.rwy.id}",
            "${n.replaceFirstChar { it.uppercase() }} заход",
            null,
        ) {
            if (a.app && a.st == St.FINAL) {
                a.eta = eta(a, leg)
                a.leg = leg
                s.placeFinal(a)
            }
        }
    }

    fun loop(a: Plane): Boolean {
        if (!canLoop(a)) return false
        return s.radio {
            if (canLoop(a))
                s.order(a, "выполните вираж", "Выполняю вираж", null) {
                    if (a.app) a.loop = time + LOOP
                }
        }
    }

    /** Дальше борт ведёт тот, у кого полоса. */
    private fun hand(a: Plane) {
        a.app = false
        s.colleague {
            s.pilot(
                a,
                "${a.call}, на прямой${s.v.hello(a)}, ${if ((a.flag?.rank ?: 0) in 1..3) a.flag!!.req else "к посадке готов"}.",
            )
        }
        if (!a.cleared) s.ask(a, Ask.LAND)
    }

    // ---------- Выход из зоны ----------
    val outs = ArrayList<Out>()
    val control = "13${2 + s.airport.id.length % 4},${1 + s.airport.name.length % 8}"

    internal fun left(a: Plane) {
        if (!leaving || a.type.sprite == "ga") return
        val v = dir(a.rwy)
        val d = doors.filter { (it.p - center).dot(v) > -4 }.ifEmpty { doors }.random(s.rnd)
        val o =
            Out(
                a.id,
                a.call,
                a.code,
                a.num,
                "${a.type.sprite}|${a.airline.code}",
                d,
                center + v * 2.5,
                Math.toDegrees(atan2(v.x, -v.y)),
            )
        o.askAt = time
        outs += o
        s.say(Who.PILOT, o.call, "${o.call}, взлёт произвёл, 600.")
    }

    fun go(id: Int): Boolean {
        val o = outs.firstOrNull { it.id == id && it.asks } ?: return false
        if (s.v.lostCall()) return false
        s.rep.react
            .getOrPut(Ask.BYE) { DoubleArray(2) }
            .let {
                it[0] += time - o.askAt
                it[1] += 1.0
            }
        if (o.st == 0) {
            o.st = 1
            s.say(Who.ATC, s.airport.call, "${o.call}, набирайте 3000, на ${o.door.name}")
            s.after(1.6) { s.say(Who.PILOT, o.call, "Набираю 3000, на ${o.door.name}, ${o.num}.") }
        } else {
            o.st = 3
            s.rep.bonus += if (outs.size % 3 == 0) 1 else 0
            s.say(Who.ATC, s.airport.call, "${o.call}, работайте с Контролем, $control")
            s.after(1.6) { s.say(Who.PILOT, o.call, "$control, до свидания, ${o.num}.") }
        }
        s.talk(1.0)
        return true
    }

    private fun fly(o: Out, dt: Double) {
        val v = 0.5 * dt
        if (o.st == 0) {
            val q = Math.toRadians(o.hdg)
            o.p = o.p + V(sin(q), -cos(q)) * v
            o.alt = min(900.0, o.alt + 30 * dt)
            if (time - o.askAt > 20) {
                o.st = 1
                s.note("${o.call} дошёл до края зоны на 900: набор ему не дали.", -3)
            }
        } else {
            val g = o.door.p - o.p
            val h = Math.toDegrees(atan2(g.x, -g.y))
            o.hdg += (((h - o.hdg + 540) % 360) - 180).coerceIn(-22 * dt, 22 * dt)
            val q = Math.toRadians(o.hdg)
            o.p = o.p + V(sin(q), -cos(q)) * v
            o.alt = min(3000.0, o.alt + 95 * dt)
            if (o.st == 1 && g.len() < 7) {
                o.st = 2
                o.askAt = time
                s.say(Who.PILOT, o.call, "${o.call}, подхожу к ${o.door.name}.")
            }
            if (g.len() < 1.0) {
                if (o.st < 3) s.note("${o.call} вышел из зоны без передачи Контролю.", -2)
                o.st = 9
            }
        }
        // Вылет набирает сквозь поток прилёта: смотреть, кто на пути.
        if (!o.hit)
            for (a in s.planes) if (a.st == St.FINAL || a.st == St.HOLD) {
                val p = at(a)?.first ?: continue
                if ((p - o.p).len() < 1.8 && abs(alt(a) - o.alt) < 280) {
                    o.hit = true
                    s.newAlert++
                    s.say(Who.ALERT, "", "Сближение в зоне: ${o.code} и ${a.code}!")
                    s.note(
                        "${o.call} набирал высоту через ${a.call}: надо было подождать, пока разойдутся.",
                        -5,
                    )
                    break
                }
            }
    }

    /** Кто мешает набору прямо сейчас: путь к точке выхода проходит рядом с прилетающим. */
    fun cross(o: Out): Plane? =
        if (o.st != 0) null
        else
            s.planes.firstOrNull { a ->
                if (a.st != St.FINAL && a.st != St.HOLD) return@firstOrNull false
                (1..5).any { k ->
                    val t = k * 3.0
                    val g = o.door.p - o.p
                    val p = o.p + g * (min(1.0, t * 0.5 / max(0.1, g.len())))
                    val h = min(3000.0, o.alt + 95 * t)
                    val e = a.eta - t
                    e > 0 &&
                        a.st == St.FINAL &&
                        a.door >= 0 &&
                        a.leg >= 0 &&
                        e < long(a.door, a.leg, a.rwy) &&
                        (along(path(a.door, a.leg, a.rwy), 1 - e / long(a.door, a.leg, a.rwy))
                                .first - p)
                            .len() < 2.4 &&
                        abs(min(2700.0, 100 + e * 62) - h) < 380
                }
            }

    // ---------- Шаг ----------
    internal fun step(dt: Double) {
        if (routes)
            for (a in s.planes.toList()) if (a.app) {
                if (a.st != St.FINAL) {
                    a.app = false
                    a.door = -1
                    continue
                }
                if (a.leg < 0 && a.eta <= long(a.door, 0, a.rwy)) {
                    a.eta = long(a.door, 1, a.rwy)
                    a.leg = 1
                    a.ask = Ask.NONE
                    s.note("${a.call} не дождался маршрута и пошёл средним заходом.", -2)
                }
                if (a.leg >= 0 && a.eta <= HAND) hand(a)
            }
        for (o in outs) fly(o, dt)
        outs.removeAll { it.st == 9 }
        // Деливери у коллеги: разрешения он выдаёт сам.
        if (set.full && !seat(Seat.DEL) && time >= delAt)
            s.planes
                .firstOrNull {
                    it.ask == Ask.CLEAR && time - it.askAt > 1.6 && time >= it.silentUntil
                }
                ?.let { a ->
                    delAt = time + 2.2
                    s.colleague { s.act(a) }
                }
    }

    private var delAt = 0.0

    companion object {
        const val ENTRY = 9.0
        const val HAND = 17.0
        const val LOOP = 12.0
        val LEGS = listOf("короткий", "средний", "длинный")
    }
}

/** Уровень: одинаковые для всех условия и оценка от S до D. */
class Level(
    val ap: Airport,
    val n: Int,
    val name: String,
    val about: String,
    val density: Int,
    val length: Double,
    val seats: Int,
    val rules: Set<Rule>,
    val wx: Wx,
    val light: Light,
    val blow: Boolean = false,
) {
    val id = "lv-${ap.id}-$n"

    fun sim() =
        Sim(
            ap,
            density,
            length,
            id.hashCode().toLong(),
            Mods(look = 34.0, extra = true),
            rules = rules,
            weather = wx,
            events = n > 2 && seats and Seat.TOWER != 0,
            setup =
                Setup(
                    full = true,
                    seats = seats,
                    risk = true,
                    twists = rules.filter { it.twist }.toSet(),
                    blow = blow,
                ),
            night = light != Light.DAY,
        )

    /** 5 — S, 4 — A, 3 — B, 2 — C, 1 — D. */
    fun grade(s: Sim): Int {
        val r = s.rep
        val bad = r.danger + r.serious
        val g =
            when {
                r.stopped || r.score < 50 || r.flow < 40 -> 1
                r.score >= 90 && bad == 0 && r.goAround == 0 -> 5
                r.score >= 80 && bad == 0 -> 4
                r.score >= 66 && r.serious == 0 && r.flow >= 55 -> 3
                else -> 2
            }
        return if (r.rewinds > 0) min(4, g) else g
    }

    /** Чего не хватило до следующей оценки. */
    fun next(s: Sim): String {
        val r = s.rep
        return when (grade(s)) {
            5 -> "Лучше уже некуда."
            4 ->
                if (r.rewinds > 0) "S дают только без перемотки."
                else if (r.goAround > 0) "До S: ни одного ухода на второй круг."
                else "До S: 90 баллов, у вас ${r.score}."
            3 ->
                if (r.danger > 0) "До A: ни одного занятия полосы перед садящимся."
                else "До A: 80 баллов, у вас ${r.score}."
            2 ->
                if (r.serious > 0) "До B: ни одного опасного случая."
                else if (r.score < 66) "До B: 66 баллов, у вас ${r.score}."
                else "До B: больше посадок и вылетов."
            else ->
                if (r.stopped) "Смену прервали. До C её нужно доиграть."
                else if (r.score < 50) "До C: 50 баллов, у вас ${r.score}."
                else "До C: больше посадок и вылетов, борты ждали слишком долго."
        }
    }
}

object Levels {
    const val LETTERS = "-DCBAS"
    private val calm = setOf(Rule.WAKE, Rule.LINEUP, Rule.TAXI)
    private val work =
        calm + setOf(Rule.READBACK, Rule.HOLD, Rule.SPEED, Rule.EXIT, Rule.CARS, Rule.HANDOFF)
    val ports
        get() = World.airports.filter { !it.retro && it.id != "own" }

    fun of(a: Airport): List<Level> {
        val d = a.maxDensity
        val hard =
            when {
                a.polar -> Wx.SNOW
                a.id == "aer" -> Wx.RAIN
                a.id == "vvo" -> Wx.FOG
                a.id == "led" || a.id == "svx" -> Wx.RAIN
                else -> Wx.FOG
            }
        return listOf(
            Level(
                a,
                1,
                "Знакомство",
                "Все места ваши, бортов мало.",
                1,
                150.0,
                Seat.ALL,
                calm,
                Wx.CLEAR,
                Light.DAY,
            ),
            Level(
                a,
                2,
                "Перрон",
                "Деливери и Руление. Полосу ведёт коллега.",
                min(3, d),
                180.0,
                Seat.GROUND,
                work - Rule.HANDOFF,
                Wx.CLEAR,
                Light.DAWN,
            ),
            Level(
                a,
                3,
                "Полоса",
                "Только посадка и взлёт. ${hard.ru.replaceFirstChar { it.uppercase() }}.",
                min(3, d),
                180.0,
                Seat.TOWER,
                work,
                hard,
                Light.DAY,
            ),
            Level(
                a,
                4,
                "Небо",
                "Подход, Старт и Выход: сами выстраиваете очередь.",
                min(3, d),
                210.0,
                Seat.TOWER or Seat.APP.bit or Seat.DEP.bit,
                work + Rule.AIRWAY + Rule.CLIMB,
                Wx.CLEAR,
                Light.DUSK,
            ),
            Level(
                a,
                5,
                "Час пик",
                "Все места сразу, полный поток, ветер развернётся.",
                max(2, d - 1),
                270.0,
                Seat.ALL,
                work + setOf(Rule.AIRWAY, Rule.CLIMB, Rule.WIND, Rule.ATIS, Rule.WAVE, Rule.PRIO),
                Wx.CLEAR,
                Light.NIGHT,
            ),
        )
    }

    fun find(id: String): Level? = ports.flatMap { of(it) }.firstOrNull { it.id == id }

    /** Следующий уровень открывает оценка C. */
    fun open(c: Career, l: Level) = l.n == 1 || (c.stars["lv-${l.ap.id}-${l.n - 1}"] ?: 0) >= 2
}
