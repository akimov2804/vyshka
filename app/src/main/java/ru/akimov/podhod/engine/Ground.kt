package ru.akimov.podhod.engine

import kotlin.math.*

/** Что надо было сделать иначе и в какую секунду смены. */
class Why(val t: Double, val text: String)

/** Борт на грунтовой полосе Омска: Ан-2 местных линий или лайнер, которому больше некуда. */
class Hop(val id: Int, val name: String, val sprite: String, val len: Float, var askAt: Double) {
    var p = V(0.0, 0.0)
    var hdg = 0.0
    var lift = 1.0
    var st = 0
    var t = 0.0
    var spd = 0.0
    var rough = false
    /**
     * 0 просит посадку, 1 садится, 2 бежит, 3 стоит, 4 просит взлёт, 5 взлетает, 6 улетел, 7
     * остался на грунте.
     */
    val asks
        get() = st == 0 || st == 4
}

/** Крупная авария: борт без передней стойки, пожарные, эвакуация, осмотр полосы. */
class Crash(val a: Plane, val people: Int) {
    var stage = 0
    var at = 0.0
    var ready = false
    var trucksAt = 1e12
    var out = 0
    var fire = 1.0
    var p = V(0.0, 0.0)
    var hdg = 0.0
    var outAt = 1e12
    var lookAt = 1e12
    val sprite = "${a.type.sprite}|${a.airline.code}"
    val len = a.size.len.toFloat()
    val trucks = ArrayList<V>()
    var stopped = 0.0
}

/**
 * Добавки шестой версии: съезды, маршрут пальцем, грунтовая полоса, крупная авария, подстройка
 * потока.
 */
class Ground(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private fun once(r: Rule, a: Double, b: Double) =
        if (s.has(r) && !set.quiet) s.length.coerceAtMost(420.0) * s.rnd.nextDouble(a, b) else 1e12

    // ---------- Съезды ----------
    fun need(a: Plane): Double {
        val r = a.rwy
        return r.len *
            when (a.size) {
                Size.S -> 0.3
                Size.M -> 0.42
                Size.H -> 0.58
            } *
            (if (s.mods.roll < 1) 0.85 else 1.0) *
            (if (a.hurry) 0.82 else 1.0) *
            s.v.roll(r) *
            (if (s.wx == Wx.RAIN || s.wx == Wx.STORM) 1.12 else 1.0 + 0.3 * s.snow) *
            (if (s.has(Rule.GRIP) && s.x.grip < 0.35) 1.1 else 1.0)
    }

    /** Съезды для садящегося: 0 — спокойно, 1 — на пределе, 2 — не успеет. */
    fun exits(a: Plane): List<Pair<Exit, Int>> {
        if (!s.has(Rule.EXIT) || a.st != St.FINAL || a.eta < 7 || a.pass || a.circuit > 0 || a.mute)
            return emptyList()
        val n = need(a)
        val r = a.rwy
        val side = a.stand?.let { if (it.p.x < r.a.x) -1 else 1 } ?: 0
        val l =
            a.fld.exits
                .filter {
                    it.rw == a.rw &&
                        (it.side == 0 || side == 0 || it.side == side) &&
                        it.s > n * 0.62 &&
                        (a.st == St.FINAL || it.s > a.s + 40) &&
                        s.leads(a, it)
                }
                .sortedBy { it.s }
        return if (l.size < 2) emptyList()
        else l.map { it to if (it.s >= n) 0 else if (it.s >= n * 0.84) 1 else 2 }
    }

    /** Имя рулёжки, как его говорят в эфире, и буква на карте. */
    fun name(a: Plane, e: Exit) = Nato.say(a.fld.letter(e))

    fun letter(a: Plane, e: Exit) = "${a.fld.letter(e)}"

    fun pick(a: Plane, e: Exit) {
        val k = exits(a).firstOrNull { it.first === e }?.second ?: return
        s.radio {
            if (a.st != St.FINAL) return@radio
            if (k == 2) {
                s.atc2(a, "освобождение по ${name(a, e)} разрешаю")
                s.pilot(a, "Не успеем затормозить, ${a.call}, возьмём следующую.")
                s.talk(0.6)
            } else
                s.order(
                    a,
                    "освобождение по ${name(a, e)} разрешаю",
                    if (k == 1) "По ${name(a, e)}, постараемся"
                    else "Освобождение по ${name(a, e)}",
                    null,
                ) {
                    a.want = e
                    a.wantOk = k == 0 || s.rnd.nextDouble() < 0.62
                }
        }
    }

    // ---------- Маршрут пальцем ----------
    /** Начерченная линия превращается в путь по рулёжкам. null — так проехать нельзя. */
    fun trace(a: Plane, pts: List<V>): Way? {
        if (
            a.st != St.TAXI_IN && a.st != St.TAXI_OUT ||
                a.ask != Ask.NONE ||
                a.rev >= 0 ||
                a.broke ||
                a.hang ||
                a.mid != null ||
                pts.size < 2
        )
            return null
        val all = s.graph()
        val nodes = all.flatMap { listOf(it.a, it.b) }.distinct()
        val from = s.turnOff(a) ?: return null
        val goal = s.goalOf(a) ?: return null
        val via = ArrayList<V>()
        for (q in pts) {
            val n = nodes.minByOrNull { (it - q).len() }!!
            if ((n - q).len() < 20 && via.lastOrNull() != n && n != from) via += n
        }
        if (via.lastOrNull() != goal) via += goal
        val cost = s.against(a)
        val res = ArrayList<Edge>()
        var cur = from
        val seen = HashSet<V>().also { it += from }
        for (n in via.take(24)) {
            if (n == cur || n in seen && n != goal) continue
            val r =
                path(
                    all,
                    cur,
                    n,
                    { e -> (if (res.isEmpty()) cost(e) else if (e.b in seen) 4000.0 else 0.0) },
                ) ?: return null
            if (r.any { e -> res.isEmpty() && cost(e) > 1000 || e.b in seen && e.b != goal }) {
                if (n == goal) return null else continue
            }
            res += r
            r.forEach { seen += it.b }
            cur = n
            if (cur == goal) break
        }
        if (cur != goal || res.isEmpty() || res.sumOf { (it.b - it.a).len() } > 1500) return null
        val name =
            res.map { s.field.name(it) }
                .filter { it.isNotEmpty() }
                .fold(ArrayList<String>()) { l, x ->
                    if (l.lastOrNull() != x) l += x
                    l
                }
                .joinToString(" → ")
                .ifEmpty { "прямо" }
        return Way(
            name,
            listOf(a.p, from) +
                res.map { it.b } +
                listOfNotNull(if (a.st == St.TAXI_IN) a.stand?.p else null),
            res,
        )
    }

    // ---------- Грунтовая полоса ----------
    val hops = ArrayList<Hop>()
    private var ids = -900000
    private var hopAt =
        if (s.airport.id == "oms" || s.airport.id == "o57") once(Rule.GRASS, 0.08, 0.25) else 1e12
    val strip = V(331.0, 522.0) to V(331.0, 86.0)

    private fun up() = s.rwLand.d.y < 0

    private val sa
        get() = if (up()) strip.first else strip.second

    private val sd
        get() = V(0.0, if (up()) -1.0 else 1.0)

    private val shdg
        get() = if (up()) 0.0 else 180.0

    val hasStrip
        get() = s.airport.id == "oms" || s.airport.id == "o57"

    /** Полосы рядом: пока на главной разбег или касание, на грунт не пускают. */
    private fun near() =
        s.planes.firstOrNull {
            it.st == St.TAKEOFF && it.lift < 0.5 ||
                it.st == St.FINAL && it.eta < 5 ||
                it.st == St.ROLLOUT && it.spd > 45
        }

    fun tapHop(h: Hop): Boolean {
        if (!h.asks) return false
        near()?.let {
            s.say(Who.INFO, "", "${it.code} на соседней полосе, грунт пока занят.")
            return false
        }
        if (hops.any { it !== h && it.st in listOf(1, 2, 5) }) {
            s.say(Who.INFO, "", "На грунтовой уже есть борт.")
            return false
        }
        if (h.st == 0) {
            h.st = 1
            h.t = 0.0
            s.say(Who.ATC, s.airport.call, "${h.name}, грунтовая свободна, посадку разрешаю")
        } else {
            h.st = 5
            h.t = 0.0
            h.spd = 0.0
            s.say(Who.ATC, s.airport.call, "${h.name}, с грунтовой разрешаю взлёт")
        }
        s.talk(0.8)
        return true
    }

    fun canGrass(a: Plane) =
        hasStrip &&
            s.airport.id == "oms" &&
            a.st == St.FINAL &&
            a.size != Size.H &&
            a.eta > 5 &&
            time + a.eta < s.closedUntil &&
            hops.none { it.st in listOf(1, 2, 5, 7) }

    /** Главная полоса закрыта: сажаем лайнер на грунт. Дальше он уже не поедет. */
    fun grass(a: Plane) {
        if (canGrass(a))
            s.radio {
                if (canGrass(a))
                    s.order(
                        a,
                        "садитесь на грунтовую, полоса правее",
                        "На грунтовую, готовим салон",
                        null,
                    ) {
                        a.st = St.DONE
                        hops +=
                            Hop(
                                    ids--,
                                    a.call,
                                    "${a.type.sprite}|${a.airline.code}",
                                    a.size.len.toFloat(),
                                    time,
                                )
                                .also {
                                    it.st = 1
                                    it.rough = true
                                    it.p = sa - sd * (a.eta * 40)
                                }
                        s.rep.landed++
                    }
            }
    }

    private fun hop(dt: Double) {
        if (time >= hopAt && s.length - time > 60 && hops.none { it.st < 6 }) {
            hopAt = time + s.rnd.nextDouble(90.0, 140.0)
            hops +=
                Hop(
                        ids--,
                        listOf(
                                "Борт 0${s.rnd.nextInt(1000, 9999)}",
                                "Санитарный ${s.rnd.nextInt(10, 99)}",
                            )
                            .random(s.rnd),
                        "an2|ССР",
                        24f,
                        time,
                    )
                    .also {
                        it.p = sa - sd * 230.0
                        it.hdg = shdg
                    }
            s.say(
                Who.PILOT,
                hops.last().name,
                "${hops.last().name}, Ан-2, прошу посадку на грунтовую.",
            )
            s.newAlert++
        }
        for (h in hops) {
            h.t += dt
            when (h.st) {
                0 -> {
                    h.p = sa - sd * (200.0 + 14 * sin(time * 0.6)) + V(16 * cos(time * 0.6), 0.0)
                    h.hdg = shdg + 90 * cos(time * 0.6)
                    h.lift = 0.55
                    if (time - h.askAt > 55) {
                        h.st = 6
                        s.note("${h.name} не дождался грунтовой полосы и ушёл.", -3)
                    }
                }
                1 -> {
                    val d = (sa - h.p).dot(sd)
                    h.hdg = shdg
                    h.p = h.p + sd * (34 * dt) + V((sa.x - h.p.x) * min(1.0, dt * 1.6), 0.0)
                    h.lift = (d / 220).coerceIn(0.0, 0.6)
                    if (d <= 0) {
                        h.st = 2
                        h.spd = 34.0
                        h.lift = 0.0
                    }
                    clash(h)
                }
                2 -> {
                    h.p = h.p + sd * (h.spd * dt)
                    h.spd = max(0.0, h.spd - (if (h.rough) 5.4 else 6.5) * dt)
                    if (h.spd <= 0) {
                        h.t = 0.0
                        if (h.rough) {
                            h.st = 7
                            s.note("${h.name} сел на грунт. Стойки увязли, люди целы.", 6)
                            s.say(Who.PILOT, h.name, "Стоим. Мягко, но вязко. Спасибо, вышка.")
                        } else {
                            h.st = 3
                            s.rep.bonus += 2
                            s.say(Who.PILOT, h.name, "Сел, выгружаюсь.")
                        }
                    }
                }
                3 -> {
                    val q = V(346.0, h.p.y)
                    if ((h.p - q).len() > 1) h.p = h.p + (q - h.p) * min(1.0, dt * 1.2)
                    if (h.t > 24) {
                        h.st = 4
                        h.askAt = time
                        s.say(Who.PILOT, h.name, "${h.name}, готов, прошу взлёт с грунтовой.")
                        s.newAlert++
                    }
                }
                4 ->
                    if (time - h.askAt > 60) {
                        h.askAt = time
                        s.note("${h.name} долго ждал взлёта с грунтовой.", -2)
                    }
                5 -> {
                    h.hdg = shdg
                    h.spd = min(44.0, h.spd + 9 * dt)
                    h.p = V(h.p.x + (sa.x - h.p.x) * min(1.0, dt * 2), h.p.y) + sd * (h.spd * dt)
                    if (h.spd > 36) h.lift = min(0.9, h.lift + dt * 0.12)
                    if (h.p.y !in -120.0..720.0) {
                        h.st = 6
                        s.rep.bonus += 2
                    }
                    clash(h)
                }
            }
        }
        hops.removeAll { it.st == 6 }
    }

    private fun clash(h: Hop) {
        if (!h.rough && h.t > 1.5 && h.t < 1.5 + 0.03)
            s.planes
                .firstOrNull { it.st == St.TAKEOFF && it.lift < 0.3 }
                ?.let {
                    s.rep.bonus -= 4
                    s.alert("${it.code} взлетает рядом с ${h.name}: полосы слишком близко!")
                }
    }

    // ---------- Крупная авария ----------
    var crash: Crash? = null
        private set

    private var crashAt = if (s.length >= 170) once(Rule.CRASH, 0.22, 0.4) else 1e12

    private fun acts6(): List<Act> {
        val c = crash ?: return emptyList()
        val r = ArrayList<Act>()
        if (!c.ready && c.stage < 2)
            r +=
                Act("Поднять пожарных заранее", true) {
                    c.ready = true
                    s.say(Who.INFO, "", "Пожарные: три расчёта встали у полосы.")
                }
        if (c.stage < 3) {
            val n =
                s.planes.filter {
                    it !== c.a && it.st == St.FINAL && !it.cleared || it.st == St.HOLD
                }
            if (n.isNotEmpty())
                r +=
                    Act("Остальных на запасной: ${n.size}", c.stage == 2) {
                        n.forEach { a ->
                            a.st = St.DONE
                            s.rep.expected = max(1, s.rep.expected - 1)
                        }
                        s.say(
                            Who.ATC,
                            s.airport.call,
                            "Всем на прямой: полоса закрывается, следуйте на запасной",
                        )
                        s.talk(1.5)
                    }
        }
        if (c.stage == 2 && c.outAt > 1e11)
            r +=
                Act("Дать команду на эвакуацию", true) {
                    c.outAt = time
                    s.say(
                        Who.ATC,
                        s.airport.call,
                        "${c.a.call}, пожарные рядом, эвакуацию разрешаю",
                    )
                }
        if (c.stage == 3 && c.lookAt > 1e11)
            r +=
                Act("Осмотреть полосу", true) {
                    c.lookAt = time + 9
                    s.say(Who.INFO, "", "Аэродромная служба: собираем обломки, девять секунд.")
                }
        return r
    }

    fun acts(): List<Act> =
        acts6() +
            s.planes
                .filter { !set.start && it.link != null && it.linkAt > time + 4 && !it.linkBus }
                .map { a ->
                    Act("Автобус для пересадки к ${a.code}, ${a.linkN} чел.", false) {
                        a.linkBus = true
                        a.linkAt = time + (a.linkAt - time) * 0.4
                        s.say(Who.INFO, "", "Перрон: автобус забирает людей к ${a.code}.")
                    }
                }

    private fun crash(dt: Double) {
        if (time >= crashAt && s.length - time > 80) {
            val a =
                s.planes.firstOrNull {
                    it.st == St.FINAL &&
                        it.eta > 14 &&
                        it.size != Size.S &&
                        it.trouble == null &&
                        it.fuel <= 0 &&
                        !it.mute &&
                        it.circuit < 0
                }
            if (a != null) {
                crashAt = 1e12
                crash = Crash(a, s.rnd.nextInt(96, 178)).also { it.at = time }
                a.trouble = "шасси"
                a.eta += 16
                a.once += "crash"
                s.planes
                    .filter { it !== a && it.st == St.FINAL && it.eta > a.eta - 16 }
                    .forEach { it.eta += 20 }
                s.newAlert++
                s.pilot(
                    a,
                    "МЭЙДЭЙ, МЭЙДЭЙ, МЭЙДЭЙ, ${a.call}, передняя стойка не вышла. На борту ${crash!!.people}. Садимся на вашу полосу.",
                )
            } else if (time > crashAt + 60) crashAt = 1e12
        }
        val c = crash ?: return
        when (c.stage) {
            0,
            1 -> {
                if (c.a.st == St.AWAY) {
                    c.stage = 1
                }
                if (c.a.st == St.ROLLOUT) {
                    c.stage = 2
                    c.at = time
                    c.p = c.a.p
                    c.hdg = c.a.hdg
                    c.stopped = 60.0
                    c.a.st = St.DONE
                    s.rep.landed++
                    s.alert("${c.a.code} сел без передней стойки, искры, дым у носа!")
                    s.close(1e5, "Авария на полосе")
                    c.trucksAt = time + if (c.ready) 5.0 else 16.0
                    if (!c.ready)
                        why(
                            "Пожарных надо было поднять, пока ${c.a.code} был на прямой: они приехали на 11 с позже."
                        )
                }
                if (time - c.at > 150) crash = null
            }
            2 -> {
                c.stopped = max(0.0, c.stopped - 14 * dt)
                val r = s.rwLand
                c.p = c.p + r.d * (c.stopped * dt)
                val k = 1 - ((c.trucksAt - time) / (if (c.ready) 5.0 else 16.0)).coerceIn(0.0, 1.0)
                c.trucks.clear()
                for (i in 0..2) {
                    val g =
                        c.p +
                            V(-r.d.y, r.d.x) * (if (i == 1) 26.0 else -24.0) +
                            r.d * (i * 14.0 - 14)
                    c.trucks += s.airport.pad + (g - s.airport.pad) * k
                }
                if (time > c.trucksAt) c.fire = max(0.0, c.fire - dt / 9)
                if (c.outAt < 1e11) c.out = min(c.people, ((time - c.outAt) * 14).toInt())
                if (c.outAt > 1e11 && time - c.at > 22) {
                    c.outAt = time
                    why("Эвакуацию ждали 22 с: командир начал её сам.")
                    s.say(Who.PILOT, c.a.call, "Открываю трапы сам, ждать нельзя!")
                }
                if (c.fire <= 0 && c.out >= c.people) {
                    c.stage = 3
                    val sec = (time - c.at).toInt()
                    s.note(
                        "${c.a.call}: все ${c.people} человек целы. Пожар потушен за $sec с.",
                        if (sec < 26) 12 else if (sec < 36) 7 else 3,
                    )
                    s.say(Who.INFO, "", "Пожарные: огня нет, люди в автобусах. Борт уводим.")
                }
            }
            3 ->
                if (time >= c.lookAt) {
                    s.closedUntil = 0.0
                    s.say(Who.INFO, "", "Полоса чистая, можно работать.")
                    s.newAlert++
                    crash = null
                }
        }
    }

    val smoke
        get() = crash?.takeIf { it.stage == 2 }

    // ---------- Лучшая посадка смены ----------
    /** Музыку итога уже сыграли. */
    var heard = false
    var cine: Clip? = null
        private set

    private var cineBest = 0.0

    private fun film() {
        for (a in s.planes) if (a.touch > 0 && time - a.touch > 8.4 && a.once.add("cine")) {
            val v =
                (when (a.size) {
                    Size.H -> 3.0
                    Size.M -> 2.0
                    Size.S -> 1.0
                }) +
                    (if (a.skin != null) 4 else 0) +
                    (if (a.guest) 4 else 0) +
                    (if (s.night) 1 else 0) +
                    (if (a.trouble != null) 3 else 0) +
                    s.rnd.nextDouble()
            if (v > cineBest) {
                val f = s.reel(a.touch - 9)
                if (f.size > 20) {
                    cineBest = v
                    cine =
                        Clip("Лучшая посадка: ${a.call}, ${a.type.name}", "", a.touch, setOf(a.id))
                            .also { it.frames += f }
                }
            }
        }
    }

    // ---------- Почему ----------
    val whys = ArrayList<Why>()

    fun why(t: String) {
        if (whys.size < 12 && whys.none { it.text == t }) {
            whys += Why(time, t)
            fresh = whys.last()
            freshAt = time
        }
    }

    var fresh: Why? = null
        private set

    var freshAt = -99.0
        private set

    internal fun around(a: Plane, reason: String?) {
        val g = a.rwy.group
        when {
            reason == null -> {}
            "разрешения" in reason && set.fed && time - a.askAt < 9 ->
                why(
                    "${a.code}: с Подхода его передали поздно, на посадку осталось ${(time - a.askAt).toInt()} с. Передавайте на десяти-двенадцати километрах."
                )
            "разрешения" in reason ->
                why(
                    "${a.code}: разрешение на посадку надо было дать раньше. Просьба висела ${(time - a.askAt).toInt()} с."
                )
            "занята" in reason -> {
                val b = s.planes.firstOrNull { it !== a && s.onGroup(it, g) }
                if (b == null)
                    why(
                        "${a.code}: на полосе была машина. Её пускают, когда на прямой никого ближе 13 с."
                    )
                else if (b.st == St.TAKEOFF || b.st == St.LINEUP) {
                    val k = ceil(8 - a.eta).toInt().coerceIn(2, 9)
                    why(
                        "${b.code} занял полосу поздно. Выпускать его надо было на $k с раньше или после посадки ${a.code}."
                    )
                } else if (b.st == St.ROLLOUT)
                    why(
                        "${b.code} не успел освободить полосу перед ${a.code}. Помогли бы ближний съезд, «без задержки» или меньшая скорость второго."
                    )
                else
                    why(
                        "${b.code} пересекал полосу перед ${a.code}. Пересечение дают, когда до касания больше 9 с."
                    )
            }
            "закрыта" in reason ->
                why(
                    "${a.code} шёл на закрытую полосу. Таких отправляют кружить или на запасной сразу, как полосу закрыли."
                )
        }
    }

    // ---------- Подстройка потока и тень ----------
    /** Больше единицы — борты идут реже. */
    var ease = 1.0
        private set

    private var easeAt = 25.0
    private var sins = 0
    /** Сколько бортов обслужено к каждой десятой секунде. */
    val track = ArrayList<Int>()

    fun lead(ghost: List<Int>): Int? {
        val i = (time / 10).toInt()
        return ghost.getOrNull(i.coerceAtMost(ghost.size - 1))?.let { s.rep.handled - it }
    }

    fun step(dt: Double) {
        hop(dt)
        crash(dt)
        film()
        if (time >= track.size * 10.0) track += s.rep.handled
        if (set.adapt && time >= easeAt) {
            easeAt = time + 15
            val n = s.rep.goAround + s.rep.danger * 2 + s.rep.missed
            val wait =
                s.planes.count { it.ask != Ask.NONE && it.ask != Ask.LAND && time - it.askAt > 18 }
            ease =
                if (n > sins || wait > 2) min(1.55, ease + 0.13)
                else if (wait == 0) max(0.76, ease - 0.05) else ease
            sins = n
        }
    }
}

/** Один диспетчер на всё: Подход и Вышка идут вместе, борты переходят с экрана на экран. */
class Solo(
    density: Int,
    length: Double,
    seed: Long,
    wx: Wx,
    setup: Setup,
    rules: Set<Rule>,
    night: Boolean,
) {
    val sim =
        Sim(
            World.airports[0],
            density,
            length,
            seed,
            Mods(look = 34.0, extra = true),
            events = false,
            rules = rules,
            weather = wx,
            setup = setup,
            night = night,
        )
    val app = Approach(density, length - 45, seed, tower = sim.rwLand.id)

    init {
        app.onTower = { f, eta ->
            var e = eta
            while (sim.planes.any { it.st == St.FINAL && kotlin.math.abs(it.eta - e) < 7 }) e += 1.0
            sim.join(f.air, f.num, f.type, e)
        }
        sim.onGone = { a -> app.climb(a.airline, a.num, a.type) }
    }

    /** Сколько бортов ждут команды на каждом экране. */
    fun calls(): Pair<Int, Int> =
        app.list.count { !it.gone && (it.alarm > 0 || app.canTower(it) || !it.turned) } to
            sim.planes.count { it.ask != Ask.NONE }

    val score
        get() = (app.score + sim.rep.score) / 2
}
