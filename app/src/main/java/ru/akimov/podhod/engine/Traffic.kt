package ru.akimov.podhod.engine

import kotlin.math.*

/** Рейс, о котором диспетчер знает чуть больше обычного. */
class Tale(
    val id: String,
    val arr: Boolean,
    val med: Boolean,
    val about: String,
    val good: String,
    val bad: String,
)

object Tales {
    val all =
        listOf(
            Tale(
                "medic",
                true,
                true,
                "санитарный рейс, пациента ждёт операционная",
                "Пациента передали врачам вовремя.",
                "Пациента довезли с опозданием, бригада ждала у трапа.",
            ),
            Tale(
                "team",
                true,
                false,
                "детская хоккейная команда, вечером игра",
                "Дети успели на разминку и выиграли в овертайме.",
                "На разминку дети опоздали, играли прямо с дороги.",
            ),
            Tale(
                "last",
                true,
                false,
                "последний рейс командира перед пенсией",
                "Командир сел по расписанию. На перроне его встретили водяной аркой.",
                "Командир сел с задержкой. Сказал, что так и летал всю жизнь.",
            ),
            Tale(
                "first",
                true,
                false,
                "первый рейс второго пилота после училища",
                "Второй пилот сел сам и до вечера улыбался.",
                "Первый рейс вышел длинным. Второй пилот теперь знает, что такое ждать.",
            ),
            Tale(
                "groom",
                true,
                false,
                "жених летит на собственную свадьбу",
                "Жених успел и даже переоделся.",
                "Свадьба началась без жениха, но его дождались.",
            ),
            Tale(
                "band",
                true,
                false,
                "симфонический оркестр, концерт сегодня",
                "Концерт начали вовремя.",
                "Концерт задержали на полчаса, зал не расходился.",
            ),
            Tale(
                "gran",
                true,
                false,
                "бабушке восемьдесят, она летит впервые",
                "Бабушка сказала, что в автобусе трясёт сильнее.",
                "Бабушка увидела город с трёх сторон и попросила билет обратно.",
            ),
            Tale(
                "north",
                false,
                false,
                "лекарства для посёлка, их ждут третий день",
                "Лекарства в посёлке до темноты.",
                "Лекарства ушли поздно, посёлок принял борт уже ночью.",
            ),
            Tale(
                "home",
                false,
                false,
                "вахта летит домой после двух месяцев",
                "Вахта дома к ужину.",
                "Вахта добралась за полночь, такси ждало.",
            ),
            Tale(
                "sea",
                false,
                false,
                "школьный класс летит на море",
                "Класс увидел море в тот же день.",
                "Море класс увидел только утром.",
            ),
            Tale(
                "rose",
                false,
                false,
                "полный трюм цветов",
                "Цветы разобрали к вечеру.",
                "Часть цветов не дождалась, их раздали на перроне.",
            ),
            Tale(
                "mum",
                false,
                false,
                "женщина спешит к дочери в роддом",
                "Она успела. Девочка, три двести.",
                "Внучка родилась, пока борт стоял в очереди.",
            ),
        )
}

/** Что осталось после прошлой смены в этом же аэропорту. */
class Carry(
    val port: String,
    val late: Int,
    val left: Int,
    val back: List<String>,
    val clean: Boolean,
) {
    fun code() = "$port;$late;$left;${back.joinToString(",")};${if (clean) 1 else 0}"

    companion object {
        fun parse(s: String): Carry? =
            s.split(";")
                .takeIf { it.size == 5 }
                ?.let {
                    Carry(
                        it[0],
                        it[1].toIntOrNull() ?: 0,
                        it[2].toIntOrNull() ?: 0,
                        it[3].split(",").filter { x -> x.count { c -> c == ':' } == 2 },
                        it[4] == "1",
                    )
                }
    }
}

/**
 * Экипаж просит помочь, но не говорит насколько всё плохо. level: 2 — бедствие, 1 — срочность, 0 —
 * ни то ни другое.
 */
class Claim(val a: Plane, val fuel: Boolean, val level: Int, val at: Double, val second: Boolean) {
    var asked = false
    var known = false
    var down = -1.0
}

/**
 * Седьмая с половиной версия: волны прилёта, порядок очереди, рейсы с историей и память между
 * сменами.
 */
class Traffic(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private val live = !set.quiet && !s.tutorial && !set.calm && !set.tower

    private fun chance(p: Double) = s.rnd.nextDouble() < p

    private fun say(t: String) = s.say(Who.INFO, "", t)

    private val old = set.carry?.takeIf { it.port == s.airport.id }

    // ---------- Волна прилёта ----------
    val waves = live && s.has(Rule.WAVE) && !set.endless && !set.fed && s.length in 170.0..1200.0
    private val top = if (waves) s.rnd.nextDouble(0.46, 0.64) else 0.5
    private val amp =
        if (!waves) 0.0
        else
            (if (s.density <= 3) 1.0 else 0.65) *
                (if (s.wx == Wx.FOG || s.wx == Wx.SNOW) 0.7 else 1.0) +
                (if (old == null) 0.0 else if (old.clean) -0.15 else min(2, old.late) * 0.12)

    /** Плотность потока в эту долю смены: 1 — обычная. В среднем за смену получается единица. */
    fun flow(x: Double) = 1 - 0.3 * amp + amp * exp(-((x - top) / 0.17).pow(2))

    val pace
        get() = if (waves) 1 / flow(time / s.length) else 1.0

    /** Для графика при приёме смены. */
    val chart: List<Float> =
        if (waves) (0 until 16).map { flow((it + 0.5) / 16).toFloat() } else emptyList()
    private var told = 0

    private fun clock(t: Double) = "${t.toInt() / 60}:${"%02d".format(t.toInt() % 60)}"

    // ---------- Особые борты ----------
    /** Кто следующим придёт с особой просьбой и сколько их ещё будет за смену. */
    private var soon: Flag? = null
    private var flags =
        if (live && s.events && !s.airport.retro) (if (s.length > 400) 4 else 2) else 0

    /** Вместо окна с разговором: следующий прилетающий сам скажет, что у него случилось. */
    internal fun raise(): Boolean {
        if (flags <= 0 || soon != null || s.planes.any { it.arriving && rank(it) > 1 }) return false
        val l = Flags.all.filter { it.density <= s.density && it.id !in s.seenEvents }
        val f =
            (l.filter { it.id !in s.skipEvents }.ifEmpty { l }).randomOrNull(s.rnd) ?: return false
        soon = f
        s.seenEvents += f.id
        return true
    }

    /** Ставит борту особую метку перед первым вызовом. */
    internal fun flagged(a: Plane): Flag? {
        if (a.airline.code == "СПС") {
            a.flag = Flags.rescue
            return a.flag
        }
        if (a.airline.code == "ГОС") {
            a.flag = Flags.of("state")
            return a.flag
        }
        val f = soon ?: return null
        if (a.type.sprite == "ga" || a.trouble != null || a.airline.cargo && f.rank < 4) return null
        soon = null
        flags--
        put(a, f)
        return f
    }

    internal fun put(a: Plane, f: Flag) {
        a.flag = f
        s.newAlert++
        if (f.rank < 2) return
        a.deadline =
            time +
                a.eta / a.rate +
                (when (f.rank) {
                    5 -> 22
                    4 -> 28
                    else -> 40
                })
        if (f.rank > 2) a.trouble = "flag"
        a.onSafe = { it.note("${a.call}: ${f.ok}", if (f.rank > 3) 5 else 4) }
        a.onLate = {
            it.note(
                "${a.call} ${if (f.rank == 2) "задержали, а рейс литерный." else f.bad}",
                if (f.rank > 3) -8 else -5,
            )
        }
    }

    /** Старшинство борта в очереди. */
    fun rank(a: Plane): Int =
        max(
            a.flag?.rank ?: 0,
            when {
                claims.any { it.a === a && it.known && it.level == 2 } -> 5
                a.trouble == null -> if (a.tale?.med == true) 3 else 0
                a.trouble in listOf("fuel", "шасси", "prio") -> 5
                a.trouble in listOf("pan", "back", "bird") -> 4
                a.trouble == "vip" -> 2
                else -> 3
            },
        )

    /** Короткая метка для плашки и карточки: что с бортом. */
    fun tag(a: Plane): String? =
        if (a.st == St.STAND || a.st == St.TAXI_OUT || a.st == St.TAKEOFF) null
        else
            a.flag?.short
                ?: when (a.trouble) {
                    null -> if (a.tale?.med == true) "Санитарный" else null
                    "vip" -> "Литерный"
                    "шасси" -> "Шасси"
                    "pan" -> "Срочность"
                    "back" -> "Возврат"
                    "bird" -> "Птица"
                    "fuel" -> "Топливо"
                    else ->
                        claims
                            .firstOrNull { it.a === a }
                            ?.let { if (it.fuel) "Топливо" else "Больной" } ?: "Срочно"
                }

    /** Кого пропустили вперёд кого. */
    internal fun order(first: Plane, second: Plane) {
        val f = rank(first)
        val r = rank(second)
        if (f > r) {
            s.rep.bonus += 2
            s.note("${first.call} пропустили вперёд ${second.call} по приоритету.", 0)
        } else if (f < r)
            s.note("${first.call} поставили перед ${second.call}, а приоритет у второго.", -3)
    }

    // ---------- Порядок очереди ----------
    private var claimAt =
        if (live && s.has(Rule.PRIO) && s.length > 150 && (set.endless || chance(0.6)))
            s.length.coerceAtMost(420.0) * s.rnd.nextDouble(0.25, 0.6)
        else 1e12
    val claims = ArrayList<Claim>()

    private fun fit(a: Plane) =
        a.st == St.FINAL &&
            a.eta > 14 &&
            a.trouble == null &&
            !a.mute &&
            a.fuel == 0.0 &&
            a.circuit < 0 &&
            !a.pass &&
            a.type.sprite != "ga" &&
            time >= a.silentUntil &&
            a.tale?.med != true

    private fun startClaims() {
        if (s.planes.any { it.trouble != null || it.mute || it.fuel > 0 } || s.v.sky || s.v.deaf)
            return
        val l = s.planes.filter { fit(it) }.sortedBy { it.eta }
        if (l.isEmpty()) return
        claimAt = 1e12
        if (l.size == 1) {
            claim(l[0], chance(0.5), if (chance(0.6)) 2 else 0, false)
            return
        }
        val worse = if (chance(0.6)) 1 else 0
        val fuel = chance(0.5)
        for (i in 0..1) {
            val f = (i == worse) == fuel
            val lv = if (i == worse) (if (f) 2 else 1) else 0
            if (i == 0) claim(l[0], f, lv, false)
            else s.after(3.0) { if (fit(l[1])) claim(l[1], f, lv, true) }
        }
    }

    internal fun claim(a: Plane, fuel: Boolean, level: Int, second: Boolean) {
        val c = Claim(a, fuel, if (fuel) level else max(1, level), time, second)
        claims += c
        s.newAlert++
        // О больном экипаж говорит сразу и прямо, переспрашивать нужно только про топливо.
        if (!fuel) {
            answer(c)
            return
        }
        s.pilot(a, "${s.airport.call}, ${a.call}, у нас мало топлива.")
    }

    private fun ask(c: Claim) {
        if (c.asked) return
        s.radio {
            if (!c.known && c.a in s.planes) {
                c.asked = true
                s.atc2(c.a, "уточните, объявляете бедствие или срочность?")
                s.talk(0.9)
                s.after(2.0) { if (c.a in s.planes) answer(c) }
            }
        }
    }

    private fun answer(c: Claim) {
        if (c.known) return
        c.known = true
        val a = c.a
        s.pilot(
            a,
            when {
                c.level == 2 && c.fuel -> "МЭЙДЭЙ, топливо, ${a.call}, запаса на второй заход нет."
                c.level == 2 -> "МЭЙДЭЙ, ${a.call}, человек без сознания, просим посадку первыми."
                c.level == 1 && c.fuel -> "ПАН-ПАН, ${a.call}, топлива на один заход."
                c.level == 1 -> "ПАН-ПАН, ${a.call}, состояние тяжёлое, просим посадку без очереди."
                else -> "Нет, минимальный остаток, бедствие не объявляем, ${a.call}."
            },
        )
        if (c.level > 0 && a.st in listOf(St.FINAL, St.HOLD, St.AWAY)) {
            if (a.st == St.HOLD) s.x.back(a)
            a.trouble = "prio"
            a.deadline =
                time +
                    (if (a.st == St.FINAL) a.eta / a.rate else 30.0) +
                    if (c.level == 2) 18 else 30
            a.onSafe = { it.note("${a.call}: помощь оказали вовремя.", 4) }
            a.onLate = {
                it.note("${a.call} просил о помощи, но сел слишком поздно.", -8)
                if (set.quiet) it.rep.danger++
            }
        }
        if (c.asked) s.rep.bonus += 1
    }

    private fun claims() {
        if (time >= claimAt && s.length - time > 60) startClaims()
        for (c in claims) {
            val a = c.a
            if (!c.known && !c.asked && time - c.at > 17) {
                s.note("${a.call} сказал про топливо, а вы не переспросили.", -3)
                if (c.level > 0) answer(c) else c.known = true
            }
            // Минимальный остаток приоритета не даёт, но и кружить с ним нельзя.
            if (c.fuel && c.level == 0 && a.st == St.HOLD && a.trouble == null) {
                if (c.down < 0) c.down = time
                else if (time - c.down > 26) {
                    c.down = 1e12
                    s.pilot(a, "МЭЙДЭЙ, топливо, ${a.call}, запаса на второй заход нет.")
                    s.note("${a.call} держали в зоне с минимальным остатком.", -5)
                    s.x.back(a)
                    a.trouble = "prio"
                    a.deadline = time + a.eta + 22
                }
            }
        }
    }

    internal fun landed(a: Plane) {
        // Помощь считается оказанной с касанием, а не на стоянке.
        if (a.flag?.rank == 1) {
            s.note("${a.call}: ${a.flag!!.ok}", 1)
        }
        val h =
            s.planes.firstOrNull {
                it.st == St.HOLD && rank(it) > max(1, rank(a)) && time - it.landAt > 25
            }
        if (h != null) s.note("${a.call} сел раньше ${h.call}, а приоритет у второго.", -3)
        if (
            (a.trouble == "prio" || a.trouble == "flag" || a.flag?.id == "state") && a.deadline > 0
        ) {
            a.deadline = 0.0
            a.trouble = null
            a.onSafe?.invoke(s)
        }
        val c = claims.firstOrNull { it.a === a }
        val o =
            claims.firstOrNull {
                it.a !== a &&
                    it.a.touch < 0 &&
                    it.a.arriving &&
                    it.a.st != St.TAXI_IN &&
                    it.a.st != St.ROLLOUT
            }
        if (c != null && o != null && c.level != o.level) {
            if (c.level > o.level && c.second)
                s.note("${a.call} сел раньше ${o.a.call}: очередь расставили верно.", 4)
            else if (c.level < o.level && c.second)
                s.note("${o.a.call} нуждался в помощи сильнее, а первым сел ${a.call}.", -3)
        }
        if (a.tale?.arr == true)
            end(a, time - a.tale0 - a.eta1 <= (if (a.tale!!.med) 10.0 else 14.0) && a.arounds == 0)
        a.cap?.let { memo[it.id] = if (a.arounds > 0) "g" else "k" }
    }

    // ---------- Рейсы с историей ----------
    private var left =
        if (live && s.has(Rule.TALE) && !s.airport.retro) (if (s.length > 400) 3 else 2) else 0
    private val used = HashSet<String>()
    /** Чем кончились рейсы: строка для итога и удалось ли. */
    val ends = ArrayList<Pair<String, Boolean>>()

    internal fun came(a: Plane) {
        if (
            left > 0 &&
                a.flag == null &&
                time > 12 &&
                s.length - time > 60 &&
                a.trouble == null &&
                !a.airline.cargo &&
                a.airline.code !in listOf("РА", "ГОС", "СПС") &&
                chance(0.24)
        )
            give(a, true)
    }

    private fun give(a: Plane, arr: Boolean) {
        val t =
            Tales.all
                .filter {
                    it.arr == arr &&
                        it.id !in used &&
                        (!it.med || s.has(Rule.HOLD)) &&
                        (it.id != "rose" || a.size != Size.S)
                }
                .randomOrNull(s.rnd) ?: return
        left--
        used += t.id
        a.tale = t
        a.tale0 = time
        a.eta1 = a.eta / a.rate
        s.after(3.0) { if (a in s.planes) say("${a.code}: ${t.about}.") }
    }

    private fun end(a: Plane, ok: Boolean) {
        val t = a.tale ?: return
        a.tale = null
        ends += "${a.code}, ${t.about}. ${if (ok) t.good else t.bad}" to ok
        if (t.med)
            s.note(
                if (ok) "${a.call}: санитарный рейс принят без задержки."
                else "${a.call}: санитарный рейс задержали.",
                if (ok) 4 else -5,
            )
    }

    // ---------- Память командиров ----------
    val memo = HashMap<String, String>()

    /** Что командир помнит о прошлой встрече. */
    internal fun recall(c: Captain): String? =
        when (set.memo[c.id]) {
            "g" -> "Надеюсь, сегодня без второго круга."
            "w" -> "В прошлый раз долго стояли у полосы."
            else -> null
        }

    // ---------- На завтра ----------
    internal val sent = ArrayList<Plane>()
    private var due = ArrayList(old?.back.orEmpty().take(2))
    private var dueAt = 24.0

    private fun returns() {
        if (due.isEmpty() || time < dueAt) return
        dueAt = time + 20
        val (al, n, ty) = due[0].split(":")
        val line = (Fleet.airlines + listOfNotNull(set.own)).firstOrNull { it.code == al }
        val t = Fleet.types[ty]
        if (line == null || t == null || n.toIntOrNull() == null) {
            due.removeAt(0)
            return
        }
        if (s.planes.count { it.st == St.FINAL } > 3) return
        if (s.rejoin(line, n.toInt(), t)) {
            due.removeAt(0)
            s.rep.expected++
        }
    }

    fun carry(): Carry =
        Carry(
            s.airport.id,
            late(),
            s.planes.count { it.st != St.STAND && it.st != St.FINAL },
            sent
                .filter { !it.airline.cargo }
                .takeLast(2)
                .map { "${it.airline.code}:${it.num}:${it.type.code}" },
            late() == 0 &&
                sent.isEmpty() &&
                s.rep.danger + s.rep.serious == 0 &&
                s.rep.goAround <= 1 &&
                s.rep.flow >= 80,
        )

    private fun late() = (s.rep.late / 120).toInt().coerceAtMost(3) + s.rep.slotLate.coerceAtMost(1)

    /** Что эта смена оставит следующей. */
    fun tomorrow(): List<String> {
        val c = carry()
        val r = ArrayList<String>()
        if (c.back.isNotEmpty())
            r +=
                "С запасного вернутся: ${c.back.joinToString(", ") { it.split(":").let { q -> q[0] + q[1] } }}."
        if (c.late > 0) r += "Сегодняшние задержки сдвинут расписание, волна прилёта будет плотнее."
        if (c.left >= FULL) r += "Следующая смена начнётся с полным перроном."
        if (r.isEmpty())
            r +=
                if (c.clean) "Всё ушло вовремя, следующая смена начнётся спокойно."
                else "Долгов нет, следующая смена обычная."
        return r
    }

    init {
        if (waves)
            s.brief +=
                "Прилёт волной: спокойное начало, пик около ${clock(top * s.length)}, потом тише. Перрон лучше разгрузить заранее."
        if (old != null && live) {
            if (due.isNotEmpty())
                s.brief +=
                    "С запасного возвращаются вчерашние борты: ${due.joinToString(", ") { it.split(":").let { q -> q[0] + q[1] } }}."
            if (old.left >= FULL)
                s.brief += "Перрон с прошлой смены разгрузить не успели, бортов на нём больше."
            if (old.late > 0)
                s.brief += "Вчерашние задержки сдвинули расписание, волна будет плотнее обычной."
            if (old.clean) s.brief += "Прошлая смена всё выпустила вовремя."
        }
    }

    private fun need(c: Claim) = !c.known && !c.asked && c.a.arriving && c.a in s.planes

    fun acts(): List<Act> =
        claims
            .filter { need(it) }
            .map { c -> Act("${c.a.code}, мало топлива: уточнить, бедствие?", true) { ask(c) } }

    /** Подпись к борту в карточке. */
    fun mark(a: Plane): String? {
        if (a.st != St.STAND && a.st != St.TAXI_OUT)
            a.flag?.let {
                return "${it.about.replaceFirstChar { c -> c.uppercase() }}. ${Flags.NAMES[it.rank]}"
            }
        claims
            .firstOrNull { it.a === a && it.known && a.arriving && a.st != St.TAXI_IN }
            ?.let {
                return if (it.level == 2) "Бедствие: садится первым"
                else if (it.level == 1) "Срочность: садится вслед за бедствием"
                else "Минимальный остаток: очередь обычная, но кружить нельзя"
            }
        return a.tale?.let {
            it.about.replaceFirstChar { c -> c.uppercase() } +
                if (it.med) ". Впереди литерных и обычных" else ". Очередь обычная"
        }
    }

    fun state(): String? =
        if (waves && time / s.length in top - 0.13..top + 0.11)
            "Волна прилёта, спадёт через ${max(1, ((top + 0.11) * s.length - time).toInt())} с"
        else null

    // ---------- Нагрузка на тренажёре ----------
    val slips
        get() = s.rep.danger + s.rep.serious + s.rep.goAround + s.rep.wake + s.rep.missed

    companion object {
        const val FULL = 6
    }

    fun step(dt: Double) {
        if (set.quiet) claims()
        if (!live) return
        if (waves) {
            val x = time / s.length
            if (told == 0 && x > top - 0.24) {
                told = 1
                s.say(
                    Who.PILOT,
                    "Подход",
                    "${s.airport.role}, дальше пойдёт плотно, готовьте стоянки",
                )
                s.talk(0.8)
            }
            if (told == 1 && x > top + 0.14) {
                told = 2
                s.say(Who.PILOT, "Подход", "${s.airport.role}, волна прошла, дальше по одному")
                s.talk(0.8)
            }
        }
        claims()
        returns()
        if (left > 0)
            s.planes
                .firstOrNull {
                    it.st == St.STAND &&
                        it.ask == Ask.PUSH &&
                        it.tale == null &&
                        it.once.add("tale") &&
                        it.trouble == null &&
                        !it.airline.cargo &&
                        !it.hang &&
                        s.length - time > 110 &&
                        time > 8 &&
                        chance(0.2)
                }
                ?.let { give(it, false) }
        for (a in s.planes) if (a.tale?.arr == false && a.st == St.TAKEOFF && a.lift > 0.4)
            end(a, time - a.tale0 <= 80)
        else if (a.cap != null && a.ask == Ask.TAKEOFF && time - a.askAt > 40)
            memo[a.cap!!.id] = "w"
    }
}
