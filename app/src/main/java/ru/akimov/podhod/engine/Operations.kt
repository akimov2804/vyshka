package ru.akimov.podhod.engine

import kotlin.math.*

/** Частоты аэропорта: полоса, руление, подход, АТИС. Взяты из сборников и открытой базы X-Plane. */
class Freq(val tower: String, val ground: String, val app: String, val atis: String)

object Freqs {
    private val all =
        mapOf(
            "oms" to Freq("119,0", "121,7", "131,2", "126,4"),
            "kzn" to Freq("120,3", "121,7", "119,4", "126,8"),
            "sev" to Freq("124,0", "124,0", "128,5", "127,8"),
            "nsk" to Freq("118,3", "121,7", "124,0", "126,8"),
            "led" to Freq("118,1", "121,7", "125,2", "127,3"),
            "svx" to Freq("120,0", "119,0", "125,9", "127,8"),
            "aer" to Freq("121,2", "119,1", "124,6", "126,2"),
            "vvo" to Freq("119,5", "121,7", "124,0", "127,8"),
            "svo" to Freq("131,5", "121,8", "118,1", "125,12"),
            "vko" to Freq("118,3", "120,45", "126,0", "125,87"),
            "dme" to Freq("118,6", "119,0", "127,7", "128,3"),
        )
    private val old = Freq("118,1", "121,7", "119,4", "126,4")

    fun of(id: String) = all[id] ?: old
}

/**
 * Сколько самолётов в сутки проходит через аэропорт на самом деле. exact — посчитано по расписанию,
 * иначе оценка по числу пассажиров.
 */
object Flow {
    private val day =
        mapOf(
            "svo" to 690,
            "led" to 450,
            "vko" to 340,
            "dme" to 300,
            "aer" to 240,
            "svx" to 200,
            "kzn" to 130,
            "vvo" to 80,
            "oms" to 40,
            "nsk" to 19,
            "sev" to 2,
        )
    private val exact = setOf("svo", "led")
    /** Ночь, утро, день, вечер. */
    val hours = listOf("Ночь", "Утро", "День", "Вечер")
    private val part = listOf(0.35, 1.2, 1.0, 1.15)

    fun of(a: Airport) = day[a.id]

    fun text(a: Airport) =
        day[a.id]?.let {
            if (it < 5) "Пара рейсов в сутки, а то и меньше"
            else
                (if (it.toString() == "" || a.id in exact) "Около $it взлётов и посадок в сутки"
                else "Около $it взлётов и посадок в сутки, оценка по числу пассажиров")
        }

    private fun rate(a: Airport, h: Int) = (day[a.id] ?: 0) * part[h]

    /**
     * Плотность 1–6. В самых тихих аэропортах она всё равно единица, а борты идут ещё реже: см.
     * thin.
     */
    fun density(a: Airport, h: Int): Int {
        if (day[a.id] == null) return min(a.maxDensity, 2 + (if (h == 1 || h == 3) 1 else 0))
        return (1 + 5 * ln(max(30.0, rate(a, h)) / 30) / ln(700.0 / 30)).roundToInt().coerceIn(1, 6)
    }

    fun thin(a: Airport, h: Int): Double {
        if (day[a.id] == null) return 1.0
        val r = rate(a, h)
        return if (r >= 30) 1.0 else (30 / r).pow(0.25).coerceIn(1.0, 1.8)
    }
}

/**
 * Отказ или помеха на разбеге: решать надо за секунды. kind: 0 — огонь видно с вышки, 1 — впереди
 * на полосе машина, 2 — экипаж доложил о двигателе.
 */
class Fail(val a: Plane, val kind: Int, val at: Double) {
    var born = -1.0
    /** 0 — ещё не решили, 1 — остановили, 2 — отпустили. */
    var done = 0
    var past = false
}

/**
 * Восьмая версия: полный вылет, занятая полоса, рабочие места, отказ на разбеге, расписание,
 * прогноз и риск.
 */
class Operations(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private val live = !set.quiet && !s.tutorial

    private fun chance(p: Double) = s.rnd.nextDouble() < p

    private fun say(t: String) = s.say(Who.INFO, "", t)

    val freq = Freqs.of(s.airport.id)
    val full = set.full

    /** 0 — все места, 1 — Руление, 2 — Старт. */
    /**
     * 0 — и перрон, и полоса у игрока, 1 — только перрон, 2 — только полоса, 3 — ни то ни другое.
     */
    val post = if (set.tower && set.start) 3 else if (set.tower) 1 else if (set.start) 2 else 0
    /** Полоса у игрока. */
    val runway = !set.tower

    // ---------- Рабочие места ----------
    /** Борт на вашей частоте? */
    fun mine(a: Plane): Boolean {
        if (set.seats == Seat.ALL) return true
        fun has(q: Seat) = set.seats and q.bit != 0
        if (a.ask == Ask.CLEAR) return has(Seat.DEL)
        if (a.app) return has(Seat.APP)
        if (a.st == St.HOLD) return has(Seat.APP) || has(Seat.TWR)
        if (post == 0) return true
        if (post == 3) return false
        val ground =
            a.st == St.STAND ||
                a.st == St.PUSH ||
                (a.st == St.TAXI_IN || a.st == St.TAXI_OUT) && a.gnd && a.ask != Ask.CROSS
        return ground == (post == 1)
    }

    private val role
        get() = s.airport.role

    private val withRole
        get() = if (role == "Старт") "со Стартом" else "с Вышкой"

    fun where(a: Plane) =
        if (mine(a)) ""
        else if (a.ask == Ask.CLEAR) "${a.code} ведёт Деливери."
        else if (a.app) "${a.code} ещё ведёт Подход."
        else if (post == 3) "${a.code} ведёт коллега: полоса и перрон не ваши."
        else if (post == 1)
            "${a.code} уже на частоте ${if (role == "Старт") "Старта" else "Вышки"}."
        else "${a.code} ведёт Руление, частота ${freq.ground}."

    /** Просьба передать борт соседнему месту. */
    internal fun pass(a: Plane) {
        val out = a.st == St.TAXI_OUT
        val f = if (out) freq.tower else freq.ground
        val o = if (out) freq.ground else freq.tower
        val w = if (out) withRole else "с Рулением"
        s.order(
            a,
            "работайте $w, $f",
            "$f",
            if (o == f) null
            else
                o to
                    {
                        a.pauseUntil = time + 9
                        a.gnd = !out
                    },
        ) {
            a.pauseUntil = 0.0
            a.gnd = !out
        }
    }

    // ---------- Занятая полоса ----------
    /**
     * Почему посадку сейчас не разрешить: полоса не освободится к касанию. null — препятствий нет.
     */
    fun shut(a: Plane): String? {
        if (a.st != St.FINAL) return null
        val t = a.eta / a.rate
        val g = a.rwy.group
        if (s.closedUntil - time > t - 0.3) return "полоса закрыта"
        s.y.works?.let {
            if (it.group == g && time + t in s.y.worksFrom - 1..s.y.worksTo)
                return "на полосе работы"
        }
        s.cars
            .firstOrNull { it.on && it.rw.group == g }
            ?.let {
                if ((if (it.plow) 14.0 else 11.0) - it.t > t - 1)
                    return "на полосе машина, ${it.kind.lowercase()}"
            }
        for (b in s.planes) if (b !== a && s.onGroup(b, g))
            when (b.st) {
                St.LINEUP -> return "на полосе ${b.code}, взлёт ему не разрешён"
                St.TAKEOFF -> if (b.halt) return "${b.code} прекращает взлёт"
                St.ROLLOUT ->
                    if (Coach.plug(s, b) != null) return "${b.code} не может сойти с полосы"
                else ->
                    if (
                        b.broke ||
                            b.waiting ||
                            b.st == St.TAXI_OUT && b.once.contains("aborted") && t < 9
                    )
                        return "на полосе стоит ${b.code}"
            }
        return null
    }

    // ---------- Полный вылет ----------
    private val towns =
        listOf(
            "Москва",
            "Петербург",
            "Казань",
            "Сочи",
            "Екатеринбург",
            "Новосибирск",
            "Владивосток",
            "Мурманск",
            "Калининград",
            "Краснодар",
            "Оренбург",
            "Астана",
            "Ташкент",
            "Стамбул",
        )
    private val home =
        mapOf(
            "svo" to "Москва",
            "vko" to "Москва",
            "dme" to "Москва",
            "bkv" to "Москва",
            "led" to "Петербург",
            "kzn" to "Казань",
            "aer" to "Сочи",
            "svx" to "Екатеринбург",
            "vvo" to "Владивосток",
        )[s.airport.id]
    private val near = setOf("AT76", "L410", "C172", "YK40", "AN24", "IL14", "LI2")

    private fun code() =
        "${s.rnd.nextInt(1, 7)}${s.rnd.nextInt(1, 8)} ${s.rnd.nextInt(1, 7)}${s.rnd.nextInt(1, 8)}"

    internal fun request(a: Plane) {
        if (a.city.isEmpty()) {
            a.city =
                towns
                    .filter {
                        it != home &&
                            (a.type.code !in near ||
                                it !in listOf("Стамбул", "Ташкент", "Владивосток"))
                    }
                    .random(s.rnd)
            a.squawk = code()
        }
        s.ask(a, Ask.CLEAR)
        s.pilot(a, "${a.call}, стоянка ${a.stand!!.id}, прошу разрешение, ${a.city}.")
    }

    internal fun clear(a: Plane) {
        val r = s.rwDep.id
        val bad = code().takeIf { it != a.squawk }
        s.order(
            a,
            "разрешение, ${a.city}, ВПП $r, ответчик ${a.squawk}",
            "${a.city}, ВПП $r, ответчик ${a.squawk}",
            bad?.let { q ->
                "${a.city}, ВПП $r, ответчик $q" to
                    {
                        a.routed = true
                        a.once += "squawk"
                    }
            },
        ) {
            a.routed = true
            a.once -= "squawk"
        }
    }

    /**
     * Дойдя до этой строки, борт уже не путают с соседом: неверный ответчик всплывёт после взлёта.
     */
    internal fun airborne(a: Plane) {
        if (a.once.remove("squawk"))
            s.note("${a.call} улетел с чужим кодом ответчика, Подход его искал.", -2)
    }

    // ---------- Отказ на разбеге ----------
    var fail: Fail? = null
        private set

    private var failAt =
        if (live && runway && s.has(Rule.ABORT) && !set.calm)
            s.length.coerceAtMost(420.0) * s.rnd.nextDouble(0.15, 0.55)
        else 1e12

    private fun lead(a: Plane) = (s.lineAt(a) - a.path[0]).len()

    /** Сколько борт уже пробежал по полосе. */
    fun run(a: Plane) = max(0.0, a.s - lead(a))

    private fun base(a: Plane) = a.mid?.s ?: 0.0

    private fun speed(q: Double) = sqrt(24.0 * 24 + 50 * q)

    /** Место, после которого до конца полосы уже не затормозить. */
    fun v1(a: Plane): Double {
        val end = a.rwy.len - base(a) - 8
        var q = 0.0
        while (q < end && q + speed(q).pow(2) / (2 * brake()) < end) q += 2.0
        return min(q, a.rwy.len * (if (a.size == Size.H) 0.60 else 0.47))
    }

    private fun brake() = if (s.x.grip < 0.36) 20.0 else 26.0

    fun rolling(a: Plane) = a.st == St.TAKEOFF && !a.halt && a.lift == 0.0 && a.s >= lead(a) + 8

    /** Взлёт разрешён, но разбег ещё не начат. */
    fun canCancel(a: Plane) = a.st == St.TAKEOFF && !a.halt && a.s < lead(a) + 8 && runway

    fun canStop(a: Plane) = rolling(a) && runway

    fun cancel(a: Plane) {
        if (!canCancel(a)) return
        s.atc2(a, "оставайтесь на месте, взлёт запрещаю")
        s.talk(0.6)
        s.pilot(a, "Остаюсь на месте, ${a.call}.")
        a.st = St.LINEUP
        a.ask = Ask.NONE
        a.pauseUntil = time + 2
        s.unroll()
    }

    fun stop(a: Plane) {
        if (!canStop(a)) return
        val q = run(a)
        val v = v1(a)
        val f = fail?.takeIf { it.a === a }
        s.atc2(a, "прекратите взлёт, остановитесь немедленно")
        s.talk(0.8)
        a.halt = true
        a.spd = max(a.spd, 20.0)
        s.after(0.3) { s.pilot(a, "Прекращаю взлёт, ${a.call}.") }
        if (f != null) {
            f.done = 1
            a.once += "bad${f.kind}"
            if (q <= v) s.note("${a.call}: взлёт остановили вовремя, до скорости решения.", 6)
            else {
                s.note(
                    "${a.call} останавливали после скорости решения. Там уже безопаснее взлететь и вернуться.",
                    -4,
                )
            }
        } else s.note("${a.call}: взлёт прекратили, хотя помех не было.", -3)
        if (s.plan.none { it == a.id } && !s.airport.retro) s.unroll()
    }

    /** Пусть взлетает: разбираться будем в воздухе. */
    fun let(a: Plane) {
        val f = fail?.takeIf { it.a === a && it.done == 0 } ?: return
        f.done = 2
        val q = run(a)
        if (f.kind == 0) {
            s.atc2(a, "наблюдаю огонь слева, взлёт на ваше усмотрение")
            s.after(0.5) { s.pilot(a, "Принял, взлетаем, ${a.call}, вернёмся.") }
        }
        if (q < v1(a) - 12) {
            s.note(
                if (f.kind == 1)
                    "${a.call} прошёл над самой машиной: его ещё можно было остановить."
                else
                    "${a.call} взлетел с неисправностью, хотя скорость ещё позволяла остановиться.",
                -4,
            )
            if (f.kind == 1) {
                s.rep.danger++
                s.alert("${a.code} оторвался перед самой машиной!")
            }
        } else s.note("${a.call}: после скорости решения вы дали ему взлететь. Это верно.", 5)
    }

    /** Останавливается: вызывается вместо обычного разбега. */
    internal fun halting(a: Plane, dt: Double) {
        val r = a.rwy
        val l = lead(a)
        a.spd = max(0.0, a.spd - brake() * dt)
        a.s += a.spd * dt
        a.hdg = r.hdg
        val run = a.s - l
        a.p = r.at(base(a) + run)
        a.lift = 0.0
        if (base(a) + run > r.len + 6) {
            a.halt = false
            s.rep.danger++
            s.alert("${a.code} выкатился за торец полосы!")
            s.clip(
                "${a.code} выкатился за полосу",
                "Взлёт прекратили после скорости решения: остановиться было уже негде. После неё борт отпускают в воздух и возвращают.",
                a.id,
            )
            s.close(38.0, "Борт за торцом полосы")
            a.st = St.DONE
            say("Пожарные и аэродромная служба у ${a.code}. Люди целы, борт увезёт тягач.")
            return
        }
        if (a.spd <= 0.0) {
            a.halt = false
            val sick = a.once.remove("bad0") or a.once.remove("bad2")
            a.once -= "bad1"
            a.once += "aborted"
            if (sick && s.offRunway(a, base(a) + run)) {
                s.pilot(a, "Остановились, ${a.call}, пожара нет, освобождаем полосу.")
                return
            }
            s.abort(a)
            s.pilot(
                a,
                "Остановились, ${a.call}, освобождаем полосу." +
                    if (sick) " Показания в норме, повторим взлёт." else "",
            )
        }
    }

    /** Выбрать, кому не повезёт: вызывается в начале разбега. */
    internal fun roll(a: Plane) {
        if (
            time < failAt ||
                fail != null ||
                a.airline.code == "РА" ||
                a.trouble != null ||
                !s.airport.retro && a.type.sprite == "ga" ||
                s.length - time < 45
        )
            return
        failAt = 1e12
        val v = v1(a)
        val late = chance(0.3)
        val f =
            Fail(
                a,
                s.rnd.nextInt(3),
                if (late) v * s.rnd.nextDouble(1.0, 1.04) else v * s.rnd.nextDouble(0.2, 0.55),
            )
        fail = f
    }

    /** Идёт счёт на секунды: время в игре замедляется. */
    val slow
        get() = fail?.let { it.born >= 0 && it.done == 0 && rolling(it.a) } == true

    private fun about(f: Fail) =
        when (f.kind) {
            0 -> "огонь из левого двигателя"
            1 -> "впереди на полосе машина"
            else -> "хлопок в двигателе"
        }

    private fun fails() {
        val f = fail ?: return
        val a = f.a
        if (f.born < 0) {
            if (!rolling(a)) {
                if (a.st != St.TAKEOFF) fail = null
                return
            }
            if (run(a) >= f.at) {
                f.born = time
                s.newAlert++
                when (f.kind) {
                    0 -> s.alert("Из левого двигателя ${a.code} идёт пламя. Экипаж этого не видит.")
                    1 -> s.alert("Впереди ${a.code} на полосу выехала машина!")
                    else -> s.pilot(a, "${a.call}, хлопок в двигателе, тяга падает!")
                }
            }
            return
        }
        val v = v1(a)
        if (!f.past && run(a) > v) f.past = true
        // Молчать нельзя: после скорости решения экипаж решает сам.
        if (
            f.done == 0 &&
                (a.lift > 0 || run(a) > v + 62 || f.kind != 0 && !f.past && run(a) > v - 6)
        ) {
            if (f.kind != 0 && !f.past) {
                f.done = 1
                a.halt = true
                a.once += "bad${f.kind}"
                s.pilot(a, "Прекращаю взлёт сам, ${a.call}!")
                s.note("${a.call}: решения с вышки не дождались, экипаж остановился сам.", -2)
            } else {
                f.done = 2
                if (f.kind == 0)
                    s.note("${a.call} взлетел с горящим двигателем, и вы ему не сказали.", -4)
                else s.note("${a.call} взлетел, решение экипаж принял сам.", -1)
            }
        }
        if (a.st == St.DONE || a.st == St.TAXI_IN || a.st == St.TAXI_OUT) {
            if (f.done != 2 || f.kind == 1) fail = null
        }
    }

    /** Улетевший с отказом возвращается без очереди. true — вернулся. */
    internal fun gone(a: Plane): Boolean {
        airborne(a)
        val f = fail?.takeIf { it.a === a } ?: return false
        fail = null
        if (f.done != 2 || f.kind == 1) return false
        val b = s.comeback(a) ?: return false
        s.x.back(b)
        b.eta = max(b.eta, 18.0)
        b.trouble = "back"
        b.deadline = time + b.eta + 24
        s.newAlert++
        b.onSafe = { it.note("${b.call} вернулся и сел: с отказом справились.", 6) }
        b.onLate = { it.note("${b.call} с отказом двигателя ждал полосу слишком долго.", -7) }
        s.pilot(
            b,
            "МЭЙДЭЙ, МЭЙДЭЙ, МЭЙДЭЙ, ${b.call}, отказ двигателя, возвращаемся, просим посадку первыми.",
        )
        s.calmFlow(12.0)
        return true
    }

    /** Посадка с лишним весом: можно не ждать выработки топлива. */
    private fun heavy() = s.planes.firstOrNull { it.st == St.HOLD && s.v.burning(it) }

    internal fun landed(a: Plane) {
        if (a.trouble == "back" && a.deadline > 0) {
            a.deadline = 0.0
            a.trouble = null
            a.onSafe?.invoke(s)
        }
        if (a.once.remove("heavy"))
            s.after(5.0) {
                s.close(10.0, "Осмотр полосы")
                say("${a.code} сел тяжёлым. Смотрим полосу и его тормоза, десять секунд.")
            }
    }

    // ---------- Кнопки над картой ----------
    fun acts(): List<Act> {
        val r = ArrayList<Act>()
        fail?.let { f ->
            if (f.born >= 0 && f.done == 0 && rolling(f.a)) {
                val a = f.a
                val left = 1 - run(a) / v1(a)
                r +=
                    Act(
                        "${a.code}, ${about(f)}. Прекратить взлёт" +
                            if (left > 0) "" else ": скорость решения пройдена",
                        left > 0,
                    ) {
                        stop(a)
                    }
                r +=
                    Act(
                        "${a.code}: пусть взлетает" +
                            (if (f.kind == 1) "" else " и возвращается") +
                            if (left > 0) ", до скорости решения ${(left * 100).toInt()} %" else "",
                        left <= 0,
                    ) {
                        let(a)
                    }
            }
        }
        if (post != 1)
            heavy()?.let { a ->
                r +=
                    Act("${a.code}: сажать тяжёлым, не вырабатывая топливо", false) {
                        a.burn = 0.0
                        a.once += "heavy"
                        s.x.resume(a)
                    }
            }
        return r
    }

    // ---------- Расписание ----------
    var due = 0
        private set

    var inTime = 0
        private set

    private val lane =
        s.field.exits.let { e ->
            val l =
                s.stands.mapNotNull { q ->
                    e.mapNotNull { x -> s.field.route(x.hold, q.lane) }
                        .minOfOrNull { r -> r.sumOf { (it.b - it.a).len() } }
                }
            if (l.isEmpty()) 260.0 else l.average()
        }
    val timed = live && !set.calm && !set.endless

    internal fun came(a: Plane) {
        if (timed && a.trouble == null && a.circuit < 0)
            a.sta = time + a.eta / a.rate + 24 + lane / 19
    }

    internal fun parked(a: Plane) {
        if (a.sta <= 0) return
        due++
        if (time <= a.sta) inTime++
        a.sta = 0.0
    }

    /** Строка для карточки: успевает ли к своему времени. */
    fun clock(a: Plane): String? {
        if (a.sta <= 0) return null
        val d = (a.sta - time).toInt()
        return if (d >= 0) "по расписанию на стоянке через $d с" else "опаздывает на ${-d} с"
    }

    // ---------- Прогноз ----------
    /** Что будет с погодой в ближайшие полторы минуты: через сколько секунд и что. */
    fun forecast(): List<Pair<Int, String>> {
        if (!live) return emptyList()
        val r = ArrayList<Pair<Int, String>>()
        fun put(t: Double, w: String) {
            val d = t - time
            if (d in 1.0..90.0) r += (ceil(d / 10) * 10).toInt() to w
        }
        if (!s.windDone) put(s.windAt, "ветер развернётся и усилится, полоса ${s.newRunway}")
        for ((t, w) in s.x.soon()) put(t, w)
        if (s.wx == Wx.SNOW && s.snow in 0.05..0.99)
            put(time + (1 - s.snow) * 115, "полосу занесёт")
        return r.sortedBy { it.first }
    }

    fun outlook(): String? =
        forecast().firstOrNull()?.let { "Прогноз: через ${it.first} с ${it.second}" }

    // ---------- Риск ----------
    /** 0–100: копится от ошибок и медленно спадает. На сотне смену прерывают. */
    var risk = 0.0
        private set

    private val seen = IntArray(6)
    val risky = live && !set.calm && !set.endless && set.risk

    private fun risks(dt: Double) {
        val r = s.rep
        val now = intArrayOf(r.danger, r.serious, r.goAround, r.wake, r.missed, r.tail)
        val w = intArrayOf(35, 55, 8, 14, 7, 12)
        for (i in now.indices) {
            if (now[i] > seen[i]) risk += w[i] * (now[i] - seen[i])
            seen[i] = now[i]
        }
        if (risk >= 100) {
            risk = 100.0
            r.stopped = true
            r.notes += "Риск дошёл до предела. Руководитель полётов снял вас с места."
            s.finish()
        } else risk = max(0.0, risk - dt * 0.22)
    }

    init {
        if (live) {
            if (set.seats != Seat.ALL) {
                val l = Seat.list(set.seats).map { if (it == Seat.TWR) role else it.ru }
                s.brief.add(
                    0,
                    (if (l.size == 1) "Ваше место: ${l[0]}."
                    else "Ваши места: ${l.joinToString(", ")}.") +
                        " Остальное ведут коллеги." +
                        if (post == 1)
                            " У предварительного старта передавайте борт на ${freq.tower}."
                        else if (post == 2)
                            " Сошедшего с полосы передавайте Рулению, ${freq.ground}."
                        else "",
                )
            }
            if (s.airport.id == "oms") {
                s.brief += "НОТАМ: грунтовая 15/33 за восточным торцом и стоянки 24–34 закрыты."
                s.brief += "НОТАМ: возможна потеря спутниковой навигации, экипажи предупреждены."
            }
        }
    }

    fun step(dt: Double) {
        if (!live) return
        fails()
        if (risky) risks(dt)
    }
}
