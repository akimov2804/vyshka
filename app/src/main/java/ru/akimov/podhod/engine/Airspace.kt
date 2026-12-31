package ru.akimov.podhod.engine

import kotlin.math.*

/**
 * То, что появилось в седьмой версии: маршруты руления, АТИС, пределы по ветру, соседние службы и
 * отказы связи.
 */
class Airspace(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private val live = !set.quiet && !s.tutorial

    private fun chance(p: Double) = s.rnd.nextDouble() < p

    private fun once(r: Rule, a: Double, b: Double) =
        if (s.has(r) && live) s.length.coerceAtMost(420.0) * s.rnd.nextDouble(a, b) else 1e12

    private fun say(t: String) = s.say(Who.INFO, "", t)

    // ---------- Ветер ----------
    private val limits = s.has(Rule.WINDLIM) && live
    /** Смена с сильным боковым: бывает не всегда. */
    val strong = limits && (set.blow || chance(0.4))
    // Сильный боковой ставим с той стороны, где он не станет попутным для полосы вылета.
    private val turn =
        if (live)
            (if (strong && num(s.rwDep) != num(s.rwLand))
                (if ((num(s.rwDep) - num(s.rwLand) + 540) % 360 - 180 > 0) 1 else -1)
            else if (chance(0.5)) 1 else -1) *
                (if (strong) s.rnd.nextInt(55, 81) else s.rnd.nextInt(5, 36))
        else 0
    private val spin = if (chance(0.5)) 1 else -1
    /** Каким ветер станет после разворота: слабым он полосу не закроет. */
    private val later = max(6.8, s.wind + 1.0)
    /** 0 — ещё не поворачивал, 1 — развернулся совсем. Идёт полминуты, посередине почти штиль. */
    val swing: Double
        get() = if (s.windAt > 1e9) 0.0 else ((time - s.windAt + 20) / 30).coerceIn(0.0, 1.0)

    private val exact
        get() = dir0 + spin * 180.0 * swing

    private fun num(r: Runway) = r.id.filter { it.isDigit() }.toInt() * 10

    /**
     * Полосы смотрят в разные стороны, как в Сочи: ветер посередине, иначе на одну из них он всегда
     * попутный.
     */
    private val apart =
        ((num(s.rwDep) - num(s.rwLand) + 540) % 360 - 180).let {
            if (abs(it) > 60 && !strong) it / 2 else null
        }
    private val dir0 = num(s.rwLand) + (apart ?: turn)
    /** Откуда дует, в градусах. */
    val dir: Int
        get() = (((exact / 10.0).roundToInt() * 10 + 3599) % 360) + 1

    val speed: Double
        get() {
            val q =
                if (strong) 7.5 + 4.2 * sin(time / 15 + turn)
                else max(1.0, s.wind + (if (limits) sin(time / 19) else 0.0))
            return max(0.5, (q + (max(q, later) - q) * swing) * (1 - 0.7 * sin(PI * swing)))
        }

    private fun word(n: Int) =
        if (n % 100 in 11..14) "метров"
        else
            when (n % 10) {
                1 -> "метр"
                in 2..4 -> "метра"
                else -> "метров"
            }

    val wind: String
        get() {
            val n = speed.roundToInt()
            return "ветер ${(dir / 10.0).roundToInt() * 10} градусов $n ${word(n)}"
        }

    /** Что добавляется перед разрешением на посадку и взлёт. */
    val pre: String
        get() =
            if (s.has(Rule.ATIS) && live && speed >= 6)
                "ветер ${(dir / 10.0).roundToInt() * 10}, ${speed.roundToInt()}, "
            else ""

    private fun part(r: Runway) = Math.toRadians(exact - num(r))

    fun cross(r: Runway) = abs(sin(part(r))) * speed

    fun tail(r: Runway) = max(0.0, -cos(part(r)) * speed)

    /** Встречный — больше нуля, попутный — меньше. */
    fun head(r: Runway) = cos(part(r)) * speed

    /** Разбег и пробег: встречный ветер укорачивает, попутный удлиняет. */
    fun roll(r: Runway) =
        if (!live) 1.0 else (1 - head(r) * (if (head(r) > 0) 0.012 else 0.03)).coerceIn(0.84, 1.2)

    /** Откуда дует относительно посадочного курса: 0 — прямо навстречу. */
    val angle: Float
        get() = (((exact - num(s.rwLand)) % 360 + 540) % 360 - 180).toFloat()

    fun against(a: Plane, r: Runway) = live && a.trouble == null && tail(r) > tailMax(a)

    fun crossMax(a: Plane) =
        if (a.type.sprite == "ga") 7.0
        else
            when (a.size) {
                Size.S -> 9.0
                Size.M -> 13.0
                Size.H -> 16.0
            }

    fun tailMax(a: Plane) = if (a.type.sprite == "ga") 3.0 else 5.0

    /** Боковой больше, чем разрешает руководство этого самолёта. */
    fun gusty(a: Plane, r: Runway) = limits && cross(r) > crossMax(a)

    /** Слабый попутный в пределах самолёта — не ошибка. */
    fun tailBad(a: Plane, r: Runway) = tail(r) > tailMax(a)

    // ---------- АТИС ----------
    var letter = 'C'
        private set

    private fun shot() = "${s.rwLand.id} ${s.windTurned} ${if (wet) brake() else ""}"

    private var taped = ""
    private var staleAt = -1.0
    private var scolded = false
    val atis
        get() = s.has(Rule.ATIS) && live && !set.tower

    internal fun hello(a: Plane): String {
        if (!atis) return ""
        val old = time > 20 && a.trouble == null && chance(0.16)
        a.atis = if (old) letter - 1 else letter
        return if (old) ", информация ${a.atis}" else ""
    }

    private fun tape() {
        letter = if (letter == 'K') 'C' else letter + 1
        taped = shot()
        staleAt = -1.0
        scolded = false
        s.say(
            Who.ATC,
            s.airport.call,
            "Всем бортам: действует информация $letter, $wind, полоса ${s.rwLand.id}",
        )
        s.talk(1.4)
        for (a in s.planes) if (a.atis != null) a.atis = letter
    }

    private fun old() =
        s.planes
            .filter {
                it.st == St.FINAL &&
                    it.eta > 7 &&
                    it.atis != null &&
                    it.atis != letter &&
                    !it.mute &&
                    time >= it.silentUntil
            }
            .minByOrNull { it.eta }

    // ---------- Торможение ----------
    private val wet
        get() = s.wx == Wx.RAIN || s.wx == Wx.SNOW || s.wx == Wx.STORM

    fun brake() = if (s.x.grip >= 0.4) "хорошее" else if (s.x.grip >= 0.3) "среднее" else "плохое"

    private var braked: String? = null

    internal fun vacated(a: Plane) {
        if (!s.has(Rule.BRAKE) || !live || !wet) return
        val b = brake()
        s.after(1.3) { if (a.st == St.TAXI_IN) s.pilot(a, "Торможение $b, ${a.call}.") }
        braked = b.takeIf { it != "хорошее" }
    }

    private fun next() =
        if (braked == null) null
        else
            s.planes
                .filter { it.st == St.FINAL && it.eta > 4 && it.trouble == null && !it.mute }
                .minByOrNull { it.eta }
                ?.takeIf { it.told != braked }

    internal fun landed(a: Plane) {
        if (braked != null && a.told != braked && a.trouble == null && !a.mute)
            s.note(
                "${a.call} сел, не зная, что торможение $braked.",
                if (braked == "плохое") -3 else -1,
            )
        if (atis && a.atis != null && a.atis != letter) {
            s.note("${a.call} сел со старой информацией ${a.atis}.", -1)
            a.atis = letter
        }
        if (sky && a.trouble == null && a.eta0 > 12) s.note("${a.call} сел при закрытом небе.", -4)
    }

    // ---------- Подход ----------
    private var gapAt = 0.0

    fun canGap(a: Plane) =
        s.has(Rule.APPGAP) &&
            live &&
            !set.fed &&
            !set.tower &&
            a.ask == Ask.TAKEOFF &&
            time >= gapAt &&
            !sky

    /** Просим соседей раздвинуть прилёт под вылет. */
    fun gap(a: Plane) {
        if (!canGap(a)) return
        s.radio {
            if (canGap(a)) {
                gapAt = time + 45
                s.say(Who.ATC, s.airport.call, "Подход, увеличьте интервал, нужно окно на вылет")
                s.talk(0.9)
                s.after(2.4) {
                    if (chance(0.72)) {
                        s.say(Who.PILOT, "Подход", "${s.airport.role}, принял, увеличиваю интервал")
                        s.calmFlow(14.0)
                        for (p in s.planes) if (
                            p.st == St.FINAL &&
                                p.eta > 13 &&
                                !p.cleared &&
                                p.trouble == null &&
                                p.fuel == 0.0
                        )
                            p.slowTo = time + 16
                    } else
                        s.say(Who.PILOT, "Подход", "${s.airport.role}, не могу, за ними ещё двое")
                }
            }
        }
    }

    // ---------- Закрытое небо ----------
    private var skyAt = once(Rule.SKY, 0.3, 0.5)
    var skyUntil = 0.0
        private set

    val sky
        get() = time < skyUntil

    private fun shutSky() {
        skyAt = 1e12
        skyUntil = time + 48
        s.newAlert++
        say("Небо закрыто. Вылета нет, прилёт с дальней прямой отправляйте в зону ожидания.")
        s.calmFlow(50.0)
        for (a in s.planes) {
            a.eta0 = if (a.st == St.FINAL) a.eta else 0.0
            if (a.slotTo > 0) {
                a.slotFrom += 48
                a.slotTo += 48
            }
        }
    }

    private fun far() =
        s.planes.filter {
            it.st == St.FINAL &&
                it.eta > 10 &&
                it.eta0 > 12 &&
                it.trouble == null &&
                !it.mute &&
                it.fuel == 0.0 &&
                time >= it.silentUntil
        }

    private fun parkAll() {
        for (a in far()) {
            a.cleared = false
            s.x.toHold(a)
        }
    }

    // ---------- Срочность ----------
    private var panAt = once(Rule.PAN, 0.12, 0.45)
    private var pan: Plane? = null
    private var panBy = 0.0

    private fun startPan() {
        val a =
            s.planes
                .filter {
                    it.st == St.FINAL &&
                        it.eta in 12.0..40.0 &&
                        it.trouble == null &&
                        !it.mute &&
                        it.fuel == 0.0 &&
                        it.circuit < 0 &&
                        !it.pass &&
                        time >= it.silentUntil
                }
                .maxByOrNull { it.eta } ?: return
        panAt = 1e12
        pan = a
        panBy = time + 12
        a.trouble = "pan"
        a.deadline = time + a.eta + 50
        a.onSafe = { it.note("${a.call}: срочный борт принят без задержек.", 5) }
        a.onLate = { it.note("${a.call} просил о срочности, но ждал слишком долго.", -6) }
        s.newAlert++
        s.pilot(
            a,
            "ПАН-ПАН, ПАН-ПАН, ПАН-ПАН, ${a.call}, ${listOf("отказ одной гидросистемы", "запах дыма на кухне, источник нашли", "не убираются закрылки", "треснуло стекло кабины").random(s.rnd)}, просим посадку без очереди.",
        )
    }

    // ---------- Возврат с полными баками ----------
    private var dumpAt = once(Rule.DUMP, 0.1, 0.35)

    fun burning(a: Plane) = time < a.burn

    internal fun gone(a: Plane) {
        if (
            time < dumpAt ||
                a.size == Size.S ||
                a.trouble != null ||
                a.airline.code == "РА" ||
                s.length - time < 100
        )
            return
        val b = s.comeback(a) ?: return
        dumpAt = 1e12
        b.burn = time + 45
        s.newAlert++
        s.pilot(
            b,
            "${s.airport.call}, ${b.call}, отказ кондиционирования, возвращаемся. Для посадки тяжёлые, вырабатываем топливо в зоне.",
        )
        s.after(45.0) {
            if (b.st == St.HOLD) s.pilot(b, "Топливо выработали, ${b.call}, готовы заходить.")
        }
    }

    // ---------- Аварийная частота ----------
    private var guardAt = once(Rule.GUARD, 0.12, 0.5)
    private var guard: Plane? = null

    private fun startGuard() {
        val a =
            s.planes
                .filter {
                    it.st == St.FINAL &&
                        it.ask == Ask.LAND &&
                        it.eta > 14 &&
                        it.trouble == null &&
                        !it.mute &&
                        it.fuel == 0.0 &&
                        time >= it.silentUntil
                }
                .maxByOrNull { it.eta } ?: return
        guardAt = 1e12
        a.silentUntil = 1e12
        s.after(1.5) {
            if (a.st == St.FINAL) {
                guard = a
                s.newAlert++
                s.say(
                    Who.PILOT,
                    a.call,
                    "На 121,5: ${s.airport.call}, ${a.call}, потеряли вашу частоту.",
                )
            } else a.silentUntil = 0.0
        }
    }

    private fun answer() {
        val a = guard ?: return
        guard = null
        s.say(
            Who.ATC,
            s.airport.call,
            "${a.call}, слышу вас на 121,5, работайте на ${s.u.freq.tower}",
        )
        s.talk(0.8)
        s.after(1.6) {
            a.silentUntil = 0.0
            s.pilot(a, "Перешёл на ${s.u.freq.tower}, ${a.call}, на прямой.")
            s.rep.bonus += 2
        }
    }

    // ---------- Отказ радиостанции ----------
    private var deafAt = once(Rule.DEAF, 0.2, 0.6)
    var deaf = false
        private set

    private var spareAt = 1e12
    private var moan = -9.0

    /** Команда ушла в пустоту. */
    internal fun lostCall(): Boolean {
        if (!deaf) return false
        if (time - moan > 2) {
            moan = time
            say("Вас не слышат: основная радиостанция молчит.")
        }
        return true
    }

    // ---------- Осмотр полосы ----------
    private var due =
        if (
            s.has(Rule.INSPECT) && live && !set.tower && !set.calm && !set.endless && s.length > 150
        )
            s.length * s.rnd.nextDouble(0.55, 0.75)
        else 1e12
    private var checked = false

    init {
        taped = "?"
        if (due < 1e11)
            s.brief +=
                "Плановый осмотр полосы проведите в первые ${due.toInt() / 60}:${"%02d".format(due.toInt() % 60)} смены. Окно выбираете сами."
        if (atis) s.brief += "АТИС: действует информация $letter, $wind."
        if (strong) s.brief += "Сильный боковой ветер. Лёгкие борты смогут садиться не всегда."
    }

    private fun quiet() =
        s.clearOf(s.rwLand) &&
            s.planes.none { it.st == St.FINAL && it.rwy.group == s.rwLand.group && it.eta < 22 } &&
            s.planes.none { it.ask == Ask.TAKEOFF }

    private fun inspect() {
        if (s.sweep()) {
            checked = true
            due = 1e12
            s.note("Полосу осмотрели по плану.", 3)
        }
    }

    // ---------- Руление ----------
    /** Имена рулёжек по порядку, для фразы. */
    fun via(names: List<String>) =
        names
            .filter { it.isNotEmpty() && it[0].isUpperCase() }
            .fold(ArrayList<String>()) { l, x ->
                if (l.lastOrNull() != x) l += x
                l
            }
            .take(4)
            .joinToString(", ")

    private fun rolls(a: Plane) =
        (a.st == St.TAXI_IN || a.st == St.TAXI_OUT) &&
            a.ask == Ask.NONE &&
            !a.waiting &&
            !a.broke &&
            !a.hang &&
            a.rev < 0 &&
            a.lost == 0.0

    /** Ближайшая рулёжка, перед которой можно остановиться: имя и место на пути. */
    fun bound(a: Plane): Pair<String, Double>? {
        if (!s.has(Rule.LIMIT) || !rolls(a) || a.limit >= 0) return null
        val now = a.legs.lastOrNull { it.first <= a.s + 1 }?.second
        val gap = a.size.len / 2 + 9
        return a.legs
            .firstOrNull {
                it.first - gap > a.s + 18 &&
                    it.second.isNotEmpty() &&
                    it.second[0].isUpperCase() &&
                    it.second != now
            }
            ?.let { it.second to it.first - gap }
    }

    fun limit(a: Plane) {
        val b = bound(a) ?: return
        s.radio {
            if (bound(a) != null)
                s.order(a, "рулите до ${b.first}, ждите", "До ${b.first}, жду", null) {
                    val c = bound(a)
                    if (c != null && c.first == b.first) {
                        a.limit = c.second
                        a.limitAt = c.first
                    }
                }
        }
    }

    fun rival(a: Plane): Plane? =
        if (!s.has(Rule.LIMIT) || !rolls(a) || a.give != null) null
        else
            s.planes
                .filter {
                    it !== a &&
                        (it.st == St.TAXI_IN || it.st == St.TAXI_OUT) &&
                        it.spd > 3 &&
                        it.give == null &&
                        (it.p - a.p).len() in 30.0..130.0
                }
                .minByOrNull { (it.p - a.p).len() }

    fun yieldTo(a: Plane) {
        val b = rival(a) ?: return
        val h = Math.toRadians(a.hdg)
        val q = b.p - a.p
        val fw = q.x * sin(h) - q.y * cos(h)
        val rt = q.x * cos(h) + q.y * sin(h)
        val at = if (abs(rt) < fw * 0.5) "впереди" else if (rt > 0) "справа" else "слева"
        s.radio {
            if (rolls(a))
                s.order(a, "уступите дорогу ${b.type.code} $at", "Уступаю ${b.type.code}", null) {
                    a.give = b.id
                    a.giveAt = time
                    a.giveMin = 1e9
                }
        }
    }

    /** Борт ещё пропускает другого. */
    internal fun holds(a: Plane): Boolean {
        val b = s.plane(a.give ?: return false)
        val d = if (b == null) 1e9 else (b.p - a.p).len()
        a.giveMin = min(a.giveMin, d)
        val t = time - a.giveAt
        if (
            b == null ||
                b.st != St.TAXI_IN && b.st != St.TAXI_OUT ||
                t > 24 ||
                t > 1.5 && d > a.giveMin + 20 ||
                t > 9 && b.spd < 0.3
        ) {
            a.give = null
            s.pilot(a, "Пропустил, продолжаю, ${a.call}.")
            return false
        }
        return true
    }

    // ---------- Запреты ----------
    fun noTakeoff(a: Plane): String? {
        val r = if (a.st == St.LINEUP) a.rwy else s.rwDep
        return if (sky) "Небо закрыто, ещё ${ceil(skyUntil - time).toInt()} с."
        else if (against(a, r))
            "Попутный ветер ${tail(r).roundToInt()} м/с, у ${a.code} предел ${tailMax(a).toInt()}." +
                (if (s.windTurned && !s.windDone) " Смените полосу." else "")
        else if (gusty(a, r))
            "Боковой ветер ${cross(r).roundToInt()} м/с, у ${a.code} предел ${crossMax(a).toInt()}."
        else null
    }

    fun noLanding(a: Plane): String? =
        if (a.eta < 3.5 && a.trouble == null && gusty(a, a.rwy)) "боковой ветер"
        else if (a.eta < 3.5 && against(a, a.rwy)) "попутный ветер" else null

    // ---------- Кнопки ----------
    fun acts(): List<Act> {
        if (!live) return emptyList()
        val r = ArrayList<Act>()
        if (deaf && spareAt > 1e11)
            r +=
                Act("Радиостанция молчит. Перейти на резервную", true) {
                    spareAt = time + 3
                    say("Переходим на резервную радиостанцию, три секунды.")
                }
        guard?.let { r += Act("121,5: ответить борту ${it.code}", true) { answer() } }
        pan?.let { a ->
            r +=
                Act("ПАН-ПАН ${a.code}: подтвердить", true) {
                    pan = null
                    s.say(Who.ATC, s.airport.call, "${a.call}, ПАН-ПАН принял, заходите первым")
                    s.rep.bonus += 1
                }
        }
        if (sky && !set.tower && far().isNotEmpty())
            r += Act("Небо закрыто. Дальних в зону ожидания", true) { parkAll() }
        if (atis && !set.tower) {
            if (staleAt >= 0)
                r +=
                    Act(
                        "Обстановка другая. Записать АТИС ${if (letter == 'K') 'C' else letter + 1}",
                        time - staleAt > 14,
                    ) {
                        tape()
                    }
            else
                old()?.let { a ->
                    r +=
                        Act(
                            "У ${a.code} старая информация ${a.atis}. Передать $letter",
                            a.eta < 14,
                        ) {
                            s.radio {
                                if (a.st == St.FINAL)
                                    s.order(
                                        a,
                                        "действует информация $letter, $wind",
                                        "Информацию $letter получил",
                                        null,
                                    ) {
                                        a.atis = letter
                                    }
                            }
                        }
                }
        }
        if (!set.tower)
            next()?.let { a ->
                r +=
                    Act("Передать ${a.code}: торможение $braked", braked == "плохое") {
                        val b = braked
                        s.radio {
                            if (a.st == St.FINAL && b != null)
                                s.order(
                                    a,
                                    "предыдущий доложил торможение $b",
                                    "Торможение $b, принял",
                                    null,
                                ) {
                                    a.told = b
                                    s.rep.bonus += 1
                                }
                        }
                    }
            }
        if (due < 1e11 && !set.tower && (quiet() && time > 15 || due - time < 25))
            r +=
                Act(
                    "Осмотр полосы по плану, ещё ${max(0, (due - time).toInt()) / 60}:${"%02d".format(max(0, (due - time).toInt()) % 60)}",
                    due - time < 25,
                ) {
                    inspect()
                }
        return r
    }

    fun state(): String? =
        if (live && s.windTurned && !s.windDone && tail(s.rwLand) > 5)
            "Полоса ${s.rwLand.id} закрыта ветром: попутный ${tail(s.rwLand).roundToInt()} м/с"
        else if (live && swing > 0 && swing < 1)
            "Ветер поворачивает, сейчас ${speed.roundToInt()} м/с"
        else if (deaf) "Радиостанция молчит"
        else if (sky) "Небо закрыто, ещё ${ceil(skyUntil - time).toInt()} с"
        else if (strong && cross(s.rwLand) > 7) "Боковой ветер ${cross(s.rwLand).roundToInt()} м/с"
        else null

    // ---------- Шаг ----------
    fun step(dt: Double) {
        if (!live) return
        if (atis) {
            if (taped == "?") taped = shot()
            if (taped != shot()) {
                if (staleAt < 0) staleAt = time
                if (time - staleAt > 34 && !scolded) {
                    scolded = true
                    s.note("АТИС вовремя не переписали.", -2)
                }
            } else staleAt = -1.0
        }
        if (time >= skyAt && s.length - time > 80) shutSky()
        if (skyUntil > 0 && time >= skyUntil) {
            skyUntil = 0.0
            say("Небо открыто. Вылет и прилёт разрешены.")
        }
        if (time >= panAt && s.length - time > 60) startPan()
        pan?.let {
            if (time > panBy) {
                pan = null
                s.note("${it.call} объявил ПАН-ПАН, а вы не ответили.", -3)
            }
        }
        if (time >= guardAt && s.length - time > 50) startGuard()
        guard?.let {
            if (it.st != St.FINAL) {
                it.silentUntil = 0.0
                guard = null
            }
        }
        if (time >= deafAt) {
            deafAt = 1e12
            deaf = true
            s.newAlert++
            say("Основная радиостанция отказала. Экипажи вас не слышат.")
        }
        if (deaf && time >= spareAt) {
            deaf = false
            spareAt = 1e12
            say("Резервная радиостанция работает. Экипажи вас слышат.")
        }
        if (due < 1e11 && time > due && !checked) {
            due = 1e12
            s.note("Плановый осмотр полосы не провели.", -4)
        }
    }
}
