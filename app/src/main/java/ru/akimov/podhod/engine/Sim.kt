package ru.akimov.podhod.engine

import kotlin.math.*
import kotlin.random.Random

enum class St {
    HOLD,
    FINAL,
    ROLLOUT,
    TAXI_IN,
    STAND,
    PUSH,
    TAXI_OUT,
    LINEUP,
    TAKEOFF,
    AWAY,
    DONE,
}

/** Чего борт ждёт от диспетчера. */
enum class Ask(val ru: String) {
    NONE(""),
    LAND("Посадка"),
    STAND("Стоянка"),
    PUSH("Вытолкнуть"),
    CROSS("Пересечь"),
    TAKEOFF("Взлёт"),
    STUCK("Растащить"),
    ICE("Облить"),
    TUG("Тягач"),
    MOVE("Перегон"),
    START("Запуск"),
    TAXI("Предварительный"),
    BYE("Передать"),
    HANGAR("В ангар"),
    CLEAR("Разрешение"),
    PASS("Передать"),
    AIRWAY("Маршрут"),
}

enum class Who {
    ATC,
    PILOT,
    INFO,
    ALERT,
}

class Line(val t: Double, val who: Who, val from: String, val text: String)

class Stop(val s: Double, val cross: Int)

class Plane(val id: Int, val airline: Airline, val num: Int, val type: AcType) {
    val code = "${airline.code}$num"
    val call = "${airline.call} $num"
    val size
        get() = type.size

    var st = St.FINAL
    var ask = Ask.NONE
    var askAt = 0.0
    var p = V(0.0, -99.0)
    var hdg = 0.0
    var spd = 0.0
    /** Высота для рисования: 0 — на земле, 1 — высоко. */
    var lift = 0.0
    var eta = 0.0
    var cleared = false
    var s = 0.0
    var path: List<V> = emptyList()
    var len = DoubleArray(0)
    var stops = ArrayList<Stop>()
    var back = false
    var stand: Stand? = null
    var doneAt = 0.0
    var serviceT = 1.0
    var exit: Exit? = null
    var held = false
    var waiting = false
    var rw = -1
    lateinit var fld: Field
    val rwy
        get() = fld.runways[rw]

    var nodes: List<Pair<Double, V>> = emptyList()
    var badRw = false
    var autoGo = false
    var after: Int? = null
    var slotFrom = 0.0
    var slotTo = 0.0
    var rev = -1.0
    var ghost = 0.0
    var jam = 0.0
    var foe: Int? = null
    /** Скольких уже выпустили раньше него вопреки плану. */
    var way = 0
    var trouble: String? = null
    var deadline = 0.0
    var onLate: ((Sim) -> Unit)? = null
    var onSafe: ((Sim) -> Unit)? = null
    var silentUntil = 0.0
    val once = HashSet<String>()
    var arounds = 0
    var landAt = 0.0
    var rate = 1.0
    var fuel = 0.0
    var mute = false
    var guest = false
    var broke = false
    var lost = 0.0
    var ferry = false
    var moveTo: Stand? = null
    var treated = 0.0
    var iceUntil = 0.0
    var fuelled = false
    var fuelWait = false
    var prio = 0.0
    var link: Int? = null
    var trainAt = 0.0
    var fate: String? = null
    /** Стоянка выбрана, но экипажу её ещё не назвали. */
    var later = false
    /** Полоса, которую пересекает: доложит, когда освободит. */
    var crossing: Runway? = null
    var held2 = false
    /** Имена рулёжек на пути и где каждая начинается. */
    var legs: List<Pair<Double, String>> = emptyList()
    /** Граница разрешения: дальше без новой команды нельзя. */
    var limit = -1.0
    var limitAt = ""
    var taxied = false
    /** Кого пропускает. */
    var give: Int? = null
    var giveAt = 0.0
    var giveMin = 1e9
    /** Буква информации, которую экипаж прослушал. */
    var atis: Char? = null
    /** О каком торможении предупредили. */
    var told: String? = null
    var slowTo = 0.0
    var eta0 = 0.0
    /** До какого времени вырабатывает топливо. */
    var burn = 0.0
    var hurry = false
    var cont = false
    var mid: Exit? = null
    var twin: Int? = null
    var circuit = -1
    var pass = false
    var hang = false
    var pauseUntil = 0.0
    var cap: Captain? = null
    var byeBy = 0.0
    /** Что с бортом не так или чем он важен. */
    var flag: Flag? = null
    /** Точка входа в зону, маршрут захода, ведёт ли его Подход и до какого времени он в вираже. */
    var door = -1
    var leg = -1
    var app = false
    var loop = 0.0
    var tale: Tale? = null
    var tale0 = 0.0
    var eta1 = 0.0
    var want: Exit? = null
    var wantOk = true
    /** Редкая раскраска: имя картинки вместо цвета авиакомпании. */
    var skin: String? = null
    var touch = -1.0
    /** Пересадка: сколько людей, когда вышли и когда дойдут. */
    var linkN = 0
    var linkFrom = -1.0
    var linkAt = -1.0
    var linkBus = false
    /** Полный вылет: город, код ответчика, разрешение получено. */
    var city = ""
    var squawk = ""
    var routed = false
    /** На частоте Руления. */
    var gnd = false
    /** Когда по расписанию быть на стоянке. */
    var sta = 0.0
    /** Прекращает взлёт. */
    var halt = false
    val arriving
        get() =
            st == St.HOLD || st == St.FINAL || st == St.ROLLOUT || st == St.TAXI_IN || st == St.AWAY
}

class Mods(
    val look: Double = 26.0,
    val roll: Double = 1.0,
    val service: Double = 1.0,
    val push: Double = 1.0,
    val autoStand: Boolean = false,
    val autoPush: Boolean = false,
    val extra: Boolean = false,
    val guard: Boolean = false,
    val lag: Double = 0.6,
    /** Навыки: речь и память. */
    val speech: Int = 0,
    val memory: Int = 0,
)

class Report {
    var landed = 0
    var departed = 0
    var missed = 0
    var caught = 0
    var tail = 0
    var slotOk = 0
    var slotLate = 0
    var planOk = 0
    var planAll = 0
    var handover = -1
    var goAround = 0
    var danger = 0
    var serious = 0
    var wake = 0
    var bonus = 0
    var expected = 1
    var stopped = false
    var mood = 80
    var diverted = 0
    /** Сколько раз смену перематывали. */
    var rewinds = 0
    var late = 0.0
    var calm = false
    /** Сколько секунд просьбы каждого вида ждали ответа и сколько их было. */
    val react = HashMap<Ask, DoubleArray>()
    val notes = ArrayList<String>()
    val clips = ArrayList<Clip>()
    val handled
        get() = landed + departed

    val safety
        get() =
            (100 - danger * 12 - serious * 30 - wake * 6 - goAround * 5 - missed * 6 - tail * 4)
                .coerceIn(0, 100)

    val flow
        get() = (100.0 * handled / expected - late / 14).roundToInt().coerceIn(0, 100)

    val score: Int
        get() {
            if (calm) return 100
            val t = (safety * 0.55 + flow * 0.45 + bonus).roundToInt().coerceIn(0, 100)
            return if (stopped) min(35, t) else t
        }

    val grade
        get() =
            when {
                calm -> "Спокойная смена"
                stopped -> "Смена прервана"
                score >= 88 && danger == 0 && serious == 0 -> "Отлично"
                score >= 72 -> "Хорошо"
                score >= 50 -> "Удовлетворительно"
                else -> "Неудовлетворительно"
            }
}

class Sim(
    val airport: Airport,
    val density: Int,
    val length: Double,
    seed: Long,
    val mods: Mods = Mods(),
    val events: Boolean = true,
    val tutorial: Boolean = false,
    val skipEvents: Set<String> = emptySet(),
    variant: Int? = null,
    val rules: Set<Rule> = emptySet(),
    weather: Wx? = null,
    val setup: Setup = Setup(),
    val night: Boolean = false,
) {
    val seed = seed
    val rnd = Random(seed)
    var mate: Mate? = setup.mate
        private set

    private var given = false

    /** Отдать перрон помощнику или забрать обратно посреди смены. */
    fun share() {
        if (mate == null) {
            mate = setup.mate ?: Mates.all[0]
            if (!given && setup.mate == null) {
                given = true
                rep.bonus -= 4
            }
            say(Who.INFO, "", "${mate!!.name}: перрон и руление беру.")
        } else {
            say(Who.INFO, "", "${mate!!.name}: перрон снова ваш.")
            mate = null
        }
    }

    /** Вся смена кадрами, для просмотра после. */
    val film = ArrayList<Frame>()
    private var reel = 0
    var variant = variant ?: rnd.nextInt(airport.variants)
        private set

    /** Закрытая рулёжка: имя и её концы. */
    var repair: Pair<String, Pair<V, V>>? = null
        private set

    private fun make(v: Int) =
        airport.build(v).also { f ->
            repair?.second?.let { (a, b) ->
                f.edges = f.edges.filterNot { it.a == a && it.b == b || it.a == b && it.b == a }
            }
        }

    var field = airport.build(this.variant)
        private set

    private var both = airport.both()
    /** Что из «случается не всегда» выпало на эту смену. */
    val live: Set<Rule> =
        if (tutorial) emptySet()
        else
            setup.twists
                ?: rules
                    .filter {
                        it.twist &&
                            it !in setup.force &&
                            (it != Rule.HANGAR || airport.id in Crews.hangars) &&
                            (it != Rule.LAMPS || night) &&
                            (it != Rule.GRASS || airport.id == "oms" || airport.id == "o57") &&
                            (it != Rule.CRASH || !airport.retro && !setup.tower && !setup.calm) &&
                            (it != Rule.LIGHT && it != Rule.CIRCUIT || !airport.retro)
                    }
                    .shuffled(rnd)
                    .take(
                        (1 + density / 2).coerceAtMost(3) -
                            setup.force.count { it.twist }.coerceAtMost(1)
                    )
                    .toSet() + setup.force.filter { it.twist }

    fun has(r: Rule) =
        r in rules && (!r.twist || r in live) ||
            setup.full && (r == Rule.TAXI || r == Rule.LINEUP || r == Rule.START)

    val guests = ArrayList<String>()
    val wx =
        weather
            ?: if (!has(Rule.WEATHER) || tutorial) Wx.CLEAR
            else
                (if (airport.polar) listOf(Wx.CLEAR, Wx.FOG, Wx.SNOW, Wx.SNOW, Wx.SNOW)
                    else
                        listOf(
                            Wx.CLEAR,
                            Wx.CLEAR,
                            Wx.RAIN,
                            Wx.FOG,
                            Wx.SNOW,
                            Wx.SNOW,
                            if (Rule.STORM in rules) Wx.STORM else Wx.RAIN,
                        ))
                    .random(rnd)
    private val open = field.stands.filter { !it.extra || mods.extra }
    /** Закрытая на ремонт стоянка. */
    val shut: Stand? =
        if (has(Rule.BRIEF) && !tutorial && rnd.nextDouble() < 0.6)
            open.filter { !it.big && !it.cargo }.random(rnd)
        else null
    val stands = open.filter { it !== shut }
    var snow = 0.0
    val cars = ArrayList<Car>()
    val readbacks = ArrayList<Readback>()
    var airUntil = 0.0
    private val airQueue = ArrayList<() -> Unit>()
    val queued
        get() = airQueue.size

    /** План вылетов: номера бортов в порядке, который расставил диспетчер. */
    val plan = ArrayList<Int>()
    var windAt =
        if (
            has(Rule.WIND) &&
                !tutorial &&
                airport.variants > 1 &&
                length > 170 &&
                rnd.nextDouble() < 0.8
        )
            length * rnd.nextDouble(0.35, 0.6)
        else 1e12
    val windTurned
        get() = time >= windAt

    var windDone = false
        private set

    val newRunway: String
        get() = airport.build(1 - variant).let { it.runways[it.landing].id }

    private val rec = ArrayDeque<Frame>()
    private var recAt = 0.0
    private var carAt = 1e12
    private var carId = -1
    val brief = ArrayList<String>()
    val wind = setup.wind ?: rnd.nextInt(2, 9)
    var time = 0.0
        private set

    val planes = ArrayList<Plane>()
    val log = ArrayList<Line>()
    /** Всё сказанное за смену, для журнала. */
    val tape = ArrayList<Line>()
    val rep = Report()
    var over = false
        private set

    var dialog: Dialog? = null
    val seenEvents = ArrayList<String>()
    var closedUntil = 0.0
    var closedWhy = ""
    var newAlert = 0
        internal set

    private var nextId = 1
    private var nextArr = 6.0
    private val eventAt = ArrayList<Double>()
    private val later = ArrayList<Pair<Double, () -> Unit>>()
    private var lastSize: Size? = null
    private var lastDep = -99.0
    private val gap =
        doubleArrayOf(0.0, 40.0, 31.0, 25.0, 21.0, 18.0, 15.5)[density.coerceIn(1, 6)] *
            (if (field.runways.size == 1) 1.2 else 1.0) *
            (if (wx == Wx.FOG) 1.25 else if (wx == Wx.SNOW) 1.15 else 1.0) *
            (if (has(Rule.FREQ)) 1.12 else 1.0) *
            setup.theme.gap *
            setup.thin
    private val space = if (wx == Wx.FOG) 12.0 else 9.0
    private val sight
        get() = if (wx == Wx.FOG) mods.look * 0.62 else mods.look

    private val radar = ArrayDeque(setup.calls)
    val x: Disruptions
    val y: Crews
    val z: Ground
    val v: Airspace
    val w: Traffic
    val u: Operations
    /** Девятая версия: рабочие места набором, небо и выход из зоны. */
    val k: Zone
    /** Запись команд: по ней смену можно продолжить после выхода. */
    val ink = Replay(this)
    /** Борт ушёл за край карты после взлёта. */
    var onGone: ((Plane) -> Unit)? = null

    internal fun graph() = both

    internal fun atc2(a: Plane, t: String) = atc(a, t)

    val rwLand
        get() = field.runways[field.landing]

    val rwDep
        get() = field.runways[field.dep]

    init {
        if (has(Rule.REPAIR)) shutTaxiway()
        say(Who.INFO, "", "Ветер $wind м/с. Посадка на ${rwLand.id}, взлёт с ${rwDep.id}.")
        if (!tutorial) {
            val n =
                min(
                    2 +
                        density / 2 +
                        (if (
                            setup.carry?.let { it.port == airport.id && it.left >= Traffic.FULL } ==
                                true
                        )
                            1
                        else 0),
                    stands.size - 3,
                )
            stands
                .filter { !it.cargo }
                .shuffled(rnd)
                .take(n)
                .forEachIndexed { i, s ->
                    val a = make { it.size != Size.H || s.big }
                    a.fld = field
                    a.st = St.STAND
                    a.stand = s
                    a.p = s.p
                    a.hdg = s.nose
                    a.serviceT = 55.0
                    a.doneAt = 5.0 + i * gap * 0.9
                    planes += a
                }
            rep.expected =
                max(
                    2,
                    n +
                        ((length - 40) / gap).toInt() +
                        ((length - 150) / gap).toInt().coerceAtLeast(0),
                )
            if (events) {
                eventAt += length * rnd.nextDouble(0.2, 0.42)
                if (density >= 2 && length > 200) eventAt += length * rnd.nextDouble(0.55, 0.75)
            }
            if (has(Rule.CARS) || wx == Wx.SNOW)
                carAt = if (wx == Wx.SNOW) 40.0 else length * rnd.nextDouble(0.15, 0.4)
            brief +=
                "Ветер $wind м/с, ${wx.ru}. Работаем с полосы ${rwLand.id}" +
                    if (rwDep.id != rwLand.id) ", взлёт с ${rwDep.id}." else "."
            if (windAt < 1e9)
                brief += "К середине смены обещают разворот ветра. Готовьтесь к полосе $newRunway."
            if (wx == Wx.SNOW) brief += "Полосу заносит. Технике понадобится окно."
            if (wx == Wx.FOG) brief += "Видимость плохая, борты на прямой увидите поздно."
            shut?.let { brief += "Стоянка ${it.id} закрыта, ремонтируют покрытие." }
            brief += "На перроне бортов: $n. Первый запросит выталкивание сразу."
        } else nextArr = 1e12
        if (setup.fed) nextArr = 1e12
        if (setup.quiet) {
            nextArr = 1e12
            planes.clear()
            eventAt.clear()
            carAt = 1e12
            windAt = 1e12
            rep.expected = 1
            brief.clear()
        }
        if (setup.endless) windAt = 1e12
        x = Disruptions(this, setup)
        y = Crews(this, setup)
        z = Ground(this, setup)
        v = Airspace(this, setup)
        w = Traffic(this, setup)
        u = Operations(this, setup)
        k = Zone(this, setup)
        rep.calm = setup.calm
        if (setup.quiet) brief.clear()
    }

    /**
     * Закрываем одну рулёжку так, чтобы от любого выхода и до любой стоянки всё равно можно было
     * доехать.
     */
    private fun shutTaxiway() {
        val vs = (0 until airport.variants).map { airport.build(it) }
        val all =
            vs.flatMap { it.edges }
                .filter { it.cross < 0 && (it.b - it.a).len() > 28 }
                .distinctBy { setOf(it.a, it.b) }
                .shuffled(rnd)
        for (e in all) {
            fun cut(l: List<Edge>) =
                l.filterNot { it.a == e.a && it.b == e.b || it.a == e.b && it.b == e.a }
            val ok =
                vs.all { f ->
                    val g = cut(f.edges)
                    val mid = V(World.midHold, f.hold.y)
                    stands.all { s ->
                        (path(g, s.lane, f.hold) ?: path(g, s.lane, mid)) != null &&
                            f.exits.any { x -> path(g, x.hold, s.lane) != null }
                    } && f.exits.all { x -> stands.count { path(g, x.hold, it.lane) != null } > 1 }
                }
            if (ok) {
                repair = field.name(e) to (e.a to e.b)
                field = make(variant)
                both = cut(both)
                return
            }
        }
    }

    // ---------- Эфир ----------
    internal fun talk(sec: Double) {
        airUntil = max(airUntil, time) + sec * (1 - 0.1 * mods.speech)
    }

    /** Команда идёт в эфир сразу или ждёт, пока частота освободится. */
    /** Сколько звучит фраза в сжатом времени игры. */
    private fun said(t: String) = min(1.9, 0.35 + t.length * 0.03) * (1 - 0.1 * mods.speech)

    internal fun radio(f: () -> Unit): Boolean {
        // Соседнее рабочее место говорит на своей частоте.
        if (aside) {
            f()
            return true
        }
        @Suppress("SENSELESS_COMPARISON") if (v != null && v.lostCall()) return false
        if (has(Rule.FREQ) && time < airUntil) {
            if (airQueue.size >= 5) {
                say(Who.INFO, "", "Эфир забит, команда не прошла.")
                return false
            }
            airQueue += f
            return true
        }
        f()
        return true
    }

    /** Команда и ответ экипажа. Если ответ с ошибкой, вместо ok выполняется bad. */
    internal fun order(
        a: Plane,
        text: String,
        back: String,
        bad: Pair<String, () -> Unit>?,
        pre: String = "",
        ok: () -> Unit,
    ) {
        if (!u.mine(a)) {
            ok()
            return
        }
        atc(a, pre + text)
        // Новая команда отменяет разбор прежнего ответа. Экипаж отвечает, когда вы договорили.
        for (b in readbacks) if (b.plane === a) b.closed = true
        val d = said("${a.call}, $pre$text")
        talk(d)
        // Похожий позывной: отвечает не тот, кому сказали.
        val tw = if (has(Rule.READBACK)) plane(a.twin) else null
        if (tw != null && tw.st != St.DONE && rnd.nextDouble() < 0.4) {
            var fixed = false
            a.pauseUntil = max(a.pauseUntil, time + d + 7.6)
            after(d) {
                pilot(tw, "$back, ${tw.call}.")
                talk(0.8)
            }
            readbacks +=
                Readback(
                    a,
                    tr(a, text),
                    tr(a, "$back, ${tw.code}"),
                    true,
                    time + d + 7.0,
                    time + d,
                ) {
                    if (!fixed) {
                        fixed = true
                        a.pauseUntil = 0.0
                        ok()
                    }
                }
            after(d + 7.4) {
                if (!fixed) {
                    fixed = true
                    if (a.ask == Ask.NONE) again(a)
                }
            }
            while (readbacks.size > 6) readbacks.removeAt(0)
            return
        }
        val err =
            bad != null &&
                has(Rule.READBACK) &&
                !y.trust(a) &&
                rnd.nextDouble() <
                    (if (a.type.sprite == "ga") 0.33
                    else if (a.cap?.trait == 'e') 0.24
                    else if (a.cap?.trait == 'c') 0.03 else 0.13) * (1 - 0.2 * mods.speech)
        val heard = if (err) bad!!.first else back
        // Ошибочный ответ сразу ничего не меняет: борт едет как сказано, пока его ещё можно
        // поправить.
        ok()
        // В ответе хватает номера: кто говорит, уже ясно. Полный позывной нужен, когда рядом
        // похожий.
        val me = if (a.twin != null) a.call else "${a.num}"
        if (!has(Rule.READBACK)) {
            pilot(a, "$heard, $me.")
            return
        }
        after(d) {
            pilot(a, "$heard, $me.")
            talk(0.7)
        }
        readbacks +=
            Readback(
                a,
                tr(a, text),
                tr(a, heard),
                err,
                time + d + (if (setup.tired) 6.0 else 8.0) + 0.6 * mods.memory,
                time + d,
                bad?.second?.takeIf { err },
            ) {
                ok()
            }
        while (readbacks.size > 6) readbacks.removeAt(0)
    }

    private fun tr(a: Plane, t: String) = if (setup.english) Eng.tr(a.airline.code, t) else t

    /** Борт не услышал своей команды и спрашивает снова. */
    private fun again(a: Plane) {
        val k =
            when (a.st) {
                St.FINAL -> if (a.cleared) return else Ask.LAND
                St.STAND -> Ask.PUSH
                St.LINEUP -> Ask.TAKEOFF
                St.TAXI_IN -> if (a.stand == null) Ask.STAND else return
                St.TAXI_OUT ->
                    if (a.byHold()) Ask.TAKEOFF
                    else if (has(Rule.TAXI) && !a.taxied) Ask.TAXI else return
                else -> return
            }
        ask(a, k)
        pilot(a, "${a.call}, это нам была команда? Повторите.")
    }

    private fun Plane.byHold() = path.isNotEmpty() && s >= len.last() - 0.4

    /** Диспетчер услышал ошибку в ответе (или решил, что услышал). */
    fun reject(b: Readback) {
        if (b.closed || over) return
        b.closed = true
        if (b.wrong) {
            rep.caught++
            rep.bonus += 1
            atc(b.plane, "ошибка, ${b.said}")
            after(0.5) { pilot(b.plane, "Исправляюсь: ${b.said}, ${b.plane.call}.") }
            b.fix()
        } else {
            atc(b.plane, "повторите")
            after(0.6) { pilot(b.plane, "${b.heard}, всё верно, ${b.plane.call}.") }
            talk(1.6)
        }
    }

    val freshReadbacks
        get() = readbacks.filter { !it.closed && time < it.until && time >= it.at }

    // ---------- Запись нарушений ----------
    fun clip(title: String, lesson: String, vararg who: Int) {
        if (rep.clips.size >= 6) return
        rep.clips += Clip(title, lesson, time, who.toSet()).also { it.frames += rec.takeLast(50) }
    }

    private fun record() {
        if (time < recAt) return
        recAt = time + 0.2
        val f =
            Frame(
                time,
                planes
                    .filter { it.p.y in -70.0..field.h + 70 || it.st == St.FINAL && it.eta < 11 }
                    .map { a ->
                        Mark(
                            a.id,
                            "${a.type.sprite}|${a.skin ?: a.airline.code}",
                            a.code,
                            a.p.x.toFloat(),
                            a.p.y.toFloat(),
                            a.hdg.toFloat(),
                            a.lift.toFloat(),
                            a.size.len.toFloat(),
                            0f,
                            0f,
                        )
                    } +
                    cars
                        .filter { it.on }
                        .map {
                            Mark(
                                it.id,
                                "car",
                                it.kind,
                                it.p.x.toFloat(),
                                it.p.y.toFloat(),
                                it.hdg.toFloat(),
                                0f,
                                12f,
                                0f,
                                0f,
                            )
                        },
            )
        if (reel++ % 3 == 0 && film.size < 1600) film += f
        rec.addLast(f)
        while (rec.size > 95) rec.removeFirst()
        for (c in rep.clips) if (time - c.at < 4.2) c.frames += f
    }

    internal fun reel(from: Double) = rec.filter { it.t >= from }

    fun say(w: Who, from: String, text: String) {
        val l = Line(time, w, from, text)
        log += l
        if (log.size > 160) log.removeAt(0)
        if (tape.size < 3000 && length < 5000) tape += l
    }

    fun alert(text: String) {
        newAlert++
        say(Who.ALERT, "", text)
    }

    fun after(sec: Double, f: () -> Unit) {
        later += (time + sec) to f
    }

    fun note(s: String, pts: Int = 0) {
        rep.notes += s
        rep.bonus += pts
    }

    fun plane(id: Int?) = planes.firstOrNull { it.id == id }

    /** Командует не игрок, а коллега с другого места. */
    private var aside = false

    internal fun <T> colleague(f: () -> T): T {
        val o = aside
        aside = setup.seats != Seat.ALL
        try {
            return f()
        } finally {
            aside = o
        }
    }

    private fun heard(a: Plane): Boolean {
        @Suppress("SENSELESS_COMPARISON")
        return u == null || u.mine(a)
    }

    private fun atc(a: Plane, s: String) =
        if (!heard(a)) Unit else say(Who.ATC, airport.call, tr(a, "${a.call}, $s"))

    internal fun pilot(a: Plane, s: String) =
        if (!heard(a)) Unit else say(Who.PILOT, a.call, tr(a, s))

    internal fun ask(a: Plane, k: Ask) {
        if (a.ask != k) {
            a.ask = k
            a.askAt = time
        }
    }

    private fun make(ok: (AcType) -> Boolean = { true }): Plane =
        make0(ok).also { y0 { board(it) } }

    private fun y0(f: Crews.() -> Unit) {
        @Suppress("SENSELESS_COMPARISON") if (y != null) y.f()
    }

    private fun make0(ok: (AcType) -> Boolean): Plane {
        // Настоящие позывные бортов, которые сейчас в воздухе рядом с аэропортом.
        while (radar.isNotEmpty()) {
            val c = radar.removeFirst()
            val m = Regex("([A-Z]{3})0*([0-9]{1,4})[A-Z]?").matchEntire(c) ?: continue
            val ty =
                Fleet.types.getValue(listOf("A320", "B738", "A321", "SU95", "A333").random(rnd))
            if (
                !ok(ty) ||
                    planes.any { it.code == m.groupValues[1] + m.groupValues[2] } ||
                    ty.size == Size.H && stands.none { it.big && !it.cargo && free(it) }
            )
                continue
            return Plane(
                nextId++,
                Airline(m.groupValues[1], m.groupValues[1], listOf(ty.code)),
                m.groupValues[2].toInt(),
                ty,
            )
        }
        while (true) {
            val al =
                (if (airport.retro) Fleet.retro
                    else
                        Fleet.airlines +
                            listOfNotNull(setup.own) +
                            Fleet.airlines
                                .filter { it.code in setup.deals }
                                .flatMap { listOf(it, it) })
                    .random(rnd)
            val ty = Fleet.types.getValue(al.types.random(rnd))
            val n = rnd.nextInt(100, 999)
            if (airport.types != null && ty.code !in airport.types) continue
            if (!ok(ty) || planes.any { it.num % 100 == n % 100 }) continue
            if (
                al.cargo &&
                    (rnd.nextDouble() < 0.4 ||
                        planes.any { it.airline.cargo } ||
                        stands.none { it.cargo })
            )
                continue
            if (
                ty.size == Size.H &&
                    planes.count { it.size == Size.H } >= stands.count { it.big && !it.cargo }
            )
                continue
            return Plane(nextId++, al, n, ty).also {
                if (
                    !airport.retro &&
                        !al.cargo &&
                        ty.sprite in listOf("narrow", "wide", "jet") &&
                        rnd.nextDouble() < 0.05
                )
                    it.skin = listOf("ret", "gld", "zoo", "nyr").random(rnd)
            }
        }
    }

    /** Борт заданного типа вне расписания. null — принять его негде. */
    fun spawnType(type: String, call: String?, vip: Boolean = false): Plane? {
        val ty = Fleet.types.getValue(type)
        val al =
            (Fleet.special + Fleet.airlines).first {
                (call == null || it.call == call) && type in it.types
            }
        val a = Plane(nextId++, al, rnd.nextInt(100, 999), ty)
        if (!vip && !room(a)) return null
        return arrive(a)
    }

    fun spawn(ok: (AcType) -> Boolean = { true }): Plane {
        return arrive(make(ok), true)
    }

    private fun arrive(a: Plane, way: Boolean = false): Plane {
        a.eta = sight
        a.fld = field
        a.rw = field.landing
        val air = way && k.routes && a.type.sprite != "ga"
        if (air) k.enter(a) else behind(a)
        if (a.type.sprite == "ga") a.rate = 0.8
        planes += a
        placeFinal(a)
        val f = w.flagged(a)
        if (air) {
            pilot(
                a,
                if (f != null && f.rank >= 4)
                    "${f.req}, ${a.call}, ${k.doors[a.door].name}, прошу немедленную посадку."
                else
                    "${a.call}, прошёл ${k.doors[a.door].name}, " +
                        (f?.takeIf { it.rank > 1 }?.req ?: "прошу заход") +
                        ".",
            )
            ask(a, Ask.AIRWAY)
            y.greet(a)
            w.came(a)
            u.came(a)
            return a
        }
        pilot(
            a,
            if (f != null && f.rank >= 4) "${f.req}, ${a.call}, прошу немедленную посадку."
            else "${a.call}, на прямой${v.hello(a)}, " + (f?.req ?: "к посадке готов") + ".",
        )
        ask(a, Ask.LAND)
        y.greet(a)
        w.came(a)
        u.came(a)
        return a
    }

    /**
     * Интервал на прямой: за тяжёлым и за средним след держится дольше. Две и три минуты в сжатом
     * времени.
     */
    fun trail(lead: Size, next: Size) =
        if (next == Size.S && lead != Size.S) 21.0
        else if (next == Size.M && lead == Size.H) 14.0 else 0.0

    /** Ставит борт последним на прямую с положенным интервалом. */
    private fun behind(a: Plane) {
        planes
            .filter { it.st == St.FINAL && it !== a }
            .maxByOrNull { it.eta / it.rate }
            ?.let { a.eta = max(a.eta, it.eta / it.rate + max(space, trail(it.size, a.size))) }
    }

    /** Кто садится перед ним и ещё не прошёл торец: пока он там, второму посадку не разрешают. */
    fun lead(a: Plane): Plane? =
        planes
            .filter {
                it !== a &&
                    it.st == St.FINAL &&
                    it.rwy.group == a.rwy.group &&
                    it.eta / it.rate < a.eta / a.rate
            }
            .minByOrNull { it.eta / it.rate }

    /**
     * Сколько секунд не хватает до безопасного следа за тем, кто садится прямо перед ним или только
     * что сел.
     */
    fun tight(a: Plane): Double {
        if (a.st != St.FINAL || a.trouble != null || a.pass) return 0.0
        val l =
            planes
                .filter {
                    it !== a &&
                        it.st == St.FINAL &&
                        !it.pass &&
                        it.rwy.group == a.rwy.group &&
                        it.eta / it.rate < a.eta / a.rate
                }
                .maxByOrNull { it.eta / it.rate }
        return if (l != null) trail(l.size, a.size) - (a.eta / a.rate - l.eta / l.rate)
        else if (landGroup == a.rwy.group)
            (landSize?.let { trail(it, a.size) } ?: 0.0) - (time + a.eta / a.rate - landAt)
        else 0.0
    }

    private var landAt = -99.0
    private var landSize: Size? = null
    private var landGroup = -1

    /**
     * Во время касания, пробега, разбега и ниже двухсот метров экипаж не вызывают, кроме посадки,
     * ухода и угрозы.
     */
    fun hush(a: Plane) =
        a.st == St.FINAL && a.eta < 7 || a.st == St.ROLLOUT || a.st == St.TAKEOFF && a.lift < 0.3

    /** Борт пришёл от своего же Подхода: тот же номер, до касания осталось eta секунд. */
    fun join(al: Airline, num: Int, ty: AcType, eta: Double): Plane {
        val a = Plane(nextId++, al, num, ty)
        a.eta = eta
        a.fld = field
        a.rw = field.landing
        planes += a
        placeFinal(a)
        pilot(a, "${a.call}, на прямой${v.hello(a)}, к посадке готов.")
        ask(a, Ask.LAND)
        y.greet(a)
        u.came(a)
        return a
    }

    /** Соседи раздвинули прилёт. */
    /** Борт с известным номером возвращается с запасного. */
    internal fun rejoin(al: Airline, num: Int, ty: AcType): Boolean {
        val a = Plane(nextId++, al, num, ty)
        if (!room(a) || planes.any { it.num % 100 == num % 100 }) return false
        arrive(a)
        return true
    }

    internal fun calmFlow(sec: Double) {
        nextArr = max(nextArr, time) + sec
    }

    /** Только что улетевший возвращается: кружит, пока не станет легче. */
    internal fun comeback(o: Plane): Plane? {
        val a = Plane(nextId++, o.airline, o.num, o.type)
        a.skin = o.skin
        a.fld = field
        a.rw = field.landing
        if (!room(a)) return null
        a.st = St.HOLD
        a.landAt = time
        a.p = V(field.w * 0.76, -40.0)
        a.lift = 0.72
        planes += a
        return a
    }

    /** Плановый осмотр: машина уже ждала у полосы. */
    internal fun sweep(): Boolean {
        if (!clearOf(rwLand)) return refuse("Полоса занята.")
        if (v.deaf) return refuse("Без радиостанции машину не пустить.")
        callCar(false, "Осмотр полосы")
        return allow(cars.last())
    }

    /** Второй борт той же компании с переставленными цифрами номера. */
    internal fun twin(p: Plane): Plane? {
        val d = "${p.num}".padStart(3, '1')
        val n =
            listOf(
                    "${d[0]}${d[2]}${d[1]}",
                    "${d[1]}${d[0]}${d[2]}",
                    "${d[0]}${d[1]}${(d[2] - '0' + 1) % 10}",
                )
                .map { it.toInt() }
                .firstOrNull { q -> q >= 100 && planes.none { it.num == q } } ?: return null
        val a = Plane(nextId++, p.airline, n, p.type)
        if (!room(a)) return null
        a.twin = p.id
        p.twin = a.id
        return arrive(a)
    }

    // ---------- Команды ----------
    fun fits(a: Plane, s: Stand) = (a.size != Size.H || s.big) && s.cargo == a.airline.cargo

    fun free(s: Stand) = planes.none { it.stand === s || it.moveTo === s }

    /**
     * Своих стоянок нет: груз встаёт на пассажирскую, рейс — на грузовую, лишь бы хватило места.
     */
    private fun squeeze(a: Plane, l: List<Stand>) =
        l.ifEmpty { stands.filter { (a.size != Size.H || it.big) && (free(it) || it === a.stand) } }

    /**
     * Хватит ли места ещё одному, если посчитать и тех, кто летит к тем же стоянкам, но пока их не
     * занял.
     */
    fun room(a: Plane): Boolean {
        val l = stands.filter { fits(a, it) && free(it) }
        return l.size >
            planes.count { p -> p !== a && p.arriving && p.stand == null && l.any { fits(p, it) } }
    }

    /** Кто раньше всех освободит место для этого борта. */
    fun holder(a: Plane): Plane? =
        planes
            .filter { p ->
                p !== a &&
                    p.st == St.STAND &&
                    p.stand != null &&
                    (a.size != Size.H || p.stand!!.big) &&
                    (a.st != St.TAXI_IN ||
                        a.exit == null ||
                        field.route(a.exit!!.hold, p.stand!!.lane) != null)
            }
            .minByOrNull {
                (if (it.ask == Ask.PUSH) 0.0 else 1000.0 + it.doneAt) +
                    if (it.stand!!.cargo == a.airline.cargo) 0.0 else 1.0
            }

    fun options(a: Plane): List<Stand> {
        if (a.ask == Ask.MOVE) return stands.filter { fits(a, it) && free(it) }
        if (u.post == 2 && (a.ask != Ask.STAND || !aside)) return emptyList()
        if (a.st != St.FINAL && a.st != St.ROLLOUT && (a.st != St.TAXI_IN || a.stand != null))
            return emptyList()
        val all = squeeze(a, stands.filter { fits(a, it) && (free(it) || it === a.stand) })
        if (a.st != St.TAXI_IN) return all
        val from = a.exit!!.hold
        val near =
            all.filter { field.route(from, it.lane) != null }
                .ifEmpty { squeeze(a, emptyList()).filter { field.route(from, it.lane) != null } }
        // Против движения отправляем, только если иначе никак: например, после смены полосы.
        return near.ifEmpty {
            if (a.fld !== field) all.filter { path(both, from, it.lane) != null } else emptyList()
        }
    }

    fun bestStand(a: Plane) =
        options(a).minByOrNull { s ->
            (if (s.big && a.size != Size.H) 400 else 0) +
                (if (s.bridge) 0 else 60) +
                abs(s.lane.y - 300) * 0.2 +
                rnd.nextDouble(5.0)
        }

    fun setStand(a: Plane, s: Stand) {
        if (s !in options(a)) return
        if (a.ask == Ask.MOVE) {
            radio {
                if (a.ask == Ask.MOVE && s in options(a)) {
                    a.ask = Ask.NONE
                    a.ferry = false
                    order(
                        a,
                        "перегон на стоянку ${s.id}, буксировку разрешаю",
                        "На стоянку ${s.id}, буксируемся",
                        null,
                    ) {
                        a.moveTo = s
                        push(a)
                    }
                }
            }
            return
        }
        // Экипажу сейчас не до стоянки: место держим за ним, а скажем, когда он сойдёт с полосы.
        if (hush(a)) {
            a.stand = s
            a.later = true
            say(Who.INFO, "", "Стоянка ${s.id} записана. Назовём экипажу, когда сойдёт с полосы.")
            return
        }
        radio {
            if (s !in options(a) || a.st != St.FINAL && a.st != St.ROLLOUT && a.st != St.TAXI_IN)
                return@radio
            val other =
                options(a).filter { it !== s && !(it.big && a.size != Size.H) }.randomOrNull(rnd)
            fun to(x: Stand) {
                a.later = false
                if (
                    a.stand === x &&
                        a.st == St.TAXI_IN &&
                        a.path.isNotEmpty() &&
                        (a.path.last() - x.p).len() < 1
                )
                    return
                a.stand = x
                if (a.st == St.TAXI_IN) {
                    if ((a.p - a.exit!!.hold).len() < 2) goIn(a)
                    else if (
                        a.path.isNotEmpty() && a.s > 1 && (a.path.last() - a.exit!!.hold).len() > 2
                    )
                        replan(a, x.lane, x.p)
                }
            }
            // Сошедшему с полосы называем весь маршрут, на прямой — только место.
            val r =
                if (a.st == St.TAXI_IN && has(Rule.TAXI))
                    (a.exit?.hold?.let { h -> field.route(h, s.lane) ?: path(both, h, s.lane) })
                        ?.let { v.via(it.map { e -> field.name(e) }) }
                        .orEmpty()
                else ""
            val by = if (r.isEmpty()) "" else "по $r, "
            order(
                a,
                if (by.isEmpty()) "стоянка ${s.id}" else "рулите ${by}стоянка ${s.id}",
                "Стоянка ${s.id}",
                other?.let { o ->
                    "Стоянка ${o.id}" to
                        {
                            if (
                                (a.st == St.FINAL || a.st == St.ROLLOUT || a.st == St.TAXI_IN) &&
                                    o in options(a)
                            )
                                to(o)
                        }
                },
            ) {
                to(s)
            }
        }
    }

    /** Сколько ещё ждать, пока рассеется спутный след. */
    fun wakeLeft(a: Plane): Int {
        val need =
            if (lastSize == Size.H && a.size != Size.H || lastSize == Size.M && a.size == Size.S)
                14.0
            else 0.0
        return ceil(max(0.0, lastDep + need - time)).toInt()
    }

    /**
     * Главное действие для борта: то, о чём он просит. false — сейчас нельзя, причина уже в эфире.
     */
    fun act(a: Plane): Boolean {
        if (over || a.ask == Ask.NONE) return false
        if (!aside && !u.mine(a)) return refuse(u.where(a))
        if (time < a.silentUntil) {
            say(Who.INFO, "", "${a.call} не отвечает.")
            return false
        }
        if (a.mute && a.ask == Ask.LAND) {
            x.lamp(a, true)
            return true
        }
        val k = a.ask
        if (!allowed(a, k)) return false
        if (
            has(Rule.REFUSE) &&
                (k == Ask.PUSH || k == Ask.TAKEOFF && a.st == St.TAXI_OUT) &&
                a.once.add("ref$k") &&
                !y.trust(a) &&
                rnd.nextDouble() < 0.2
        ) {
            a.ask = Ask.NONE
            a.pauseUntil = time + 8
            atc(
                a,
                if (k == Ask.PUSH) "выталкивание разрешаю" else "взлёт разрешаю, ВПП ${rwDep.id}",
            )
            talk(0.8)
            pilot(
                a,
                listOf(
                        "Минуту, ${a.call}, пассажир не пристёгнут.",
                        "Не готовы, ${a.call}, проверяем показания двигателя.",
                        "Ждём, ${a.call}, салон ещё не доложил.",
                    )
                    .random(rnd),
            )
            return true
        }
        val asked = if (k == Ask.LAND) max(a.askAt, landAt) else a.askAt
        return radio {
            if (a.ask == k && allowed(a, k)) {
                rep.react
                    .getOrPut(k) { DoubleArray(2) }
                    .let {
                        it[0] += time - asked
                        it[1] += 1.0
                    }
                perform(a, k)
            }
        }
    }

    private fun refuse(s: String): Boolean {
        y.faults++
        say(Who.INFO, "", s)
        return false
    }

    private fun allowed(a: Plane, k: Ask): Boolean =
        y.deny(a, k)?.let { refuse(it) }
            ?: when (k) {
                Ask.HANGAR -> tailFree(a) || refuse("За хвостом ${a.code} занято, подождите.")
                Ask.STAND -> options(a).isNotEmpty() || refuse("Подходящих свободных стоянок нет.")
                Ask.MOVE ->
                    options(a).isNotEmpty() && tailFree(a) || refuse("Перегонять пока некуда.")
                Ask.ICE -> x.treating() < 2 || refuse("Обе машины облива заняты.")
                Ask.PUSH -> tailFree(a) || refuse("За хвостом ${a.code} занято, подождите.")
                Ask.CROSS -> !busy(a.rw, a) || refuse("Полоса ${a.rwy.id} занята.")
                Ask.LAND ->
                    lead(a)?.let {
                        refuse(
                            "Перед ${a.code} садится ${it.code}. Второму посадку разрешают, когда первый прошёл торец."
                        )
                    } ?: u.shut(a)?.let { refuse("Посадку ${a.code} не разрешить: $it.") } ?: true
                Ask.TAKEOFF -> {
                    val l =
                        planes
                            .filter { it.st == St.FINAL && it.rwy.group == rwDep.group }
                            .minByOrNull { it.eta }
                    if (time < closedUntil) refuse("Полоса закрыта.")
                    else if (busy(field.dep, a))
                        refuse(
                            "Полоса ${rwDep.id} занята." +
                                if (has(Rule.LINEUP) && a.st == St.TAXI_OUT)
                                    " Можно занять её и ждать."
                                else ""
                        )
                    else
                        y.noTakeoff(a)?.let { refuse(it) }
                            ?: x.noTakeoff(a)?.let {
                                if (x.iced(a)) {
                                    a.ask = Ask.NONE
                                    ask(a, Ask.ICE)
                                    if (a.once.add("reice"))
                                        note(
                                            "${a.call}: защита от льда кончилась у полосы, обливали заново.",
                                            -2,
                                        )
                                }
                                refuse(it)
                            }
                            ?: v.noTakeoff(a)?.let { refuse(it) }
                            ?: if (mods.guard && a.st != St.LINEUP && l != null && l.eta < 9)
                                refuse("Стоп-огни: ${l.code} в ${l.eta.toInt()} с от полосы.")
                            else true
                }
                else -> true
            }

    fun tailFree(a: Plane) =
        planes.none {
            it !== a &&
                it.st in listOf(St.TAXI_IN, St.TAXI_OUT, St.PUSH) &&
                (it.p - a.stand!!.lane).len() < 44
        }

    /** Команду отдаёт стажёр: без проверок, кроме очевидных. */
    internal fun force(a: Plane, k: Ask) {
        if (a.ask == k && !(k == Ask.TAKEOFF && (busy(field.dep, a) || time < closedUntil)))
            radio { if (a.ask == k) perform(a, k) }
    }

    private fun perform(a: Plane, k: Ask) {
        when (k) {
            Ask.AIRWAY -> if (a.app) this.k.give(a, this.k.best(a)) else a.ask = Ask.NONE
            Ask.CLEAR -> {
                a.ask = Ask.NONE
                u.clear(a)
            }
            Ask.PASS -> {
                a.ask = Ask.NONE
                u.pass(a)
            }
            Ask.START -> {
                a.ask = Ask.NONE
                order(a, "запуск разрешаю", "Запускаемся", null) {
                    a.pauseUntil = time + 3
                    y.blast(a)
                    if (has(Rule.TAXI)) after(3.2) { taxi(a) }
                }
            }
            Ask.TAXI -> {
                a.ask = Ask.NONE
                val by =
                    v.via(a.legs.map { it.second }).let { if (it.isEmpty()) "" else ", по $it" }
                a.taxied = true
                order(
                    a,
                    "предварительный разрешаю, ВПП ${rwDep.id}$by",
                    "Предварительный, ВПП ${rwDep.id}",
                    null,
                ) {}
            }
            Ask.BYE -> {
                a.ask = Ask.NONE
                order(
                    a,
                    "работайте с Подходом, ${u.freq.app}",
                    "${u.freq.app}, до свидания",
                    null,
                ) {
                    a.byeBy = -1.0
                    rep.bonus += 0
                }
            }
            Ask.HANGAR -> {
                a.ask = Ask.NONE
                order(a, "в ангар, буксировку разрешаю", "В ангар, буксируемся", null) { push(a) }
            }
            Ask.ICE -> {
                a.ask = Ask.NONE
                order(a, "машину облива отправляю", "Ждём облив", null) { x.treat(a) }
            }
            Ask.TUG -> {
                a.ask = Ask.NONE
                order(a, "тягач к вам выехал", "Ждём тягач", null) { x.tug(a) }
            }
            Ask.MOVE -> bestStand(a)?.let { setStand(a, it) }
            Ask.LAND -> {
                val id = a.rwy.id
                // Перепутать можно только другую полосу. Где полоса одна, такой ошибки не бывает.
                val wrong = a.fld.runways.firstOrNull { it.id != id }?.id?.takeIf { a.eta > 9 }
                a.ask = Ask.NONE
                order(
                    a,
                    "ВПП $id, посадку разрешаю" + (a.flag?.help?.let { ", $it" } ?: ""),
                    if (a.fld.runways.size > 1) "ВПП $id, посадка разрешена"
                    else "Посадка разрешена",
                    wrong?.let { w ->
                        "ВПП $w, посадка разрешена" to
                            {
                                a.cleared = true
                                a.badRw = true
                            }
                    },
                    v.pre,
                ) {
                    a.cleared = true
                    a.badRw = false
                }
            }
            Ask.STAND -> bestStand(a)?.let { setStand(a, it) }
            Ask.PUSH -> {
                a.ask = Ask.NONE
                if (a.link != null) {
                    a.link = null
                    rep.mood -= 12
                    note("${a.call} ушёл без пересадочных пассажиров.", -2)
                }
                if (u.full && a.size != Size.H)
                    order(a, "выталкивание и запуск разрешаю", "Выталкиваемся", null) { push(a) }
                else order(a, "выталкивание разрешаю", "Выталкиваемся", null) { push(a) }
            }
            Ask.CROSS -> {
                val r = a.rwy
                a.ask = Ask.NONE
                order(a, "пересекайте ВПП ${r.id}", "Пересекаю ВПП ${r.id}", null) {
                    if (a.stops.isNotEmpty()) a.stops.removeAt(0)
                    a.crossing = r
                    a.held = true
                    if (r.land) scare(a.code, r, 6.0, a.id)
                }
            }
            Ask.TAKEOFF -> {
                val r = if (a.st == St.LINEUP) a.rwy else rwDep
                a.ask = Ask.NONE
                if (a.st == St.LINEUP)
                    order(a, "взлёт разрешаю, ВПП ${r.id}", "Взлетаю", null, v.pre) { roll(a) }
                else
                    order(
                        a,
                        "исполнительный, взлёт разрешаю, ВПП ${r.id}",
                        "Взлетаю",
                        null,
                        v.pre,
                    ) {
                        roll(a)
                    }
            }
            Ask.STUCK -> {
                a.ask = Ask.NONE
                order(a, "стойте, вас оттянет тягач", "Жду тягач", null) { tow(a) }
            }
            Ask.NONE -> {}
        }
    }

    private fun roll(a: Plane) {
        val w = wakeLeft(a)
        if (w > 0) {
            rep.wake++
            alert("${a.code} взлетает в спутном следе, нужно было ещё $w с.")
            clip(
                "${a.code} взлетел в спутном следе",
                "До безопасного интервала оставалось $w с. Счётчик виден на плашке у полосы.",
                a.id,
            )
        }
        if (a.st != St.LINEUP) {
            toRunway(a)
            scare(a.code, a.rwy, 8.0, a.id)
        }
        if (a.slotTo > 0) {
            if (time <= a.slotTo && time >= a.slotFrom) rep.slotOk++
            else {
                rep.slotLate++
                note(
                    "${a.call} ${if (time < a.slotFrom) "выпущен раньше слота" else "потерял слот"}.",
                    -3,
                )
            }
        }
        if (has(Rule.STRIPS)) {
            val q =
                plan.filter { id ->
                    plane(id)?.let { it.st == St.TAXI_OUT || it.st == St.LINEUP } == true
                }
            if (q.size > 1) {
                rep.planAll++
                if (q.first() == a.id) rep.planOk++
            }
        }
        if (windTurned && !windDone && time > windAt + 25 && v.tailBad(a, a.rwy)) tailwind(a)
        plan.remove(a.id)
        x.onRoll(a)
        u.roll(a)
        oldSize = lastSize
        oldDep = lastDep
        a.st = St.TAKEOFF
        a.landAt = time
        lastSize = a.size
        lastDep = time + 5
    }

    private var oldSize: Size? = null
    private var oldDep = -99.0

    /** Взлёт не состоялся: следа за ним нет. */
    internal fun unroll() {
        lastSize = oldSize
        lastDep = oldDep
    }

    internal fun lineAt(a: Plane) = lineOf(a)

    /** После прерванного взлёта с отказом борт сходит с полосы и едет на стоянку. */
    internal fun offRunway(a: Plane, run: Double): Boolean {
        val e =
            a.fld.exits
                .filter {
                    it.rw == a.rw &&
                        it.s > run + 16 &&
                        stands.any { q -> field.route(it.hold, q.lane) != null }
                }
                .minByOrNull { it.s } ?: return false
        if (a.fld !== field) return false
        a.st = St.ROLLOUT
        a.s = run
        a.spd = 0.0
        a.exit = e
        a.stand = null
        a.want = null
        a.gnd = false
        a.nodes = emptyList()
        a.mid = null
        a.after = null
        a.ask = Ask.NONE
        a.routed = false
        a.city = ""
        a.taxied = false
        a.touch = -1.0
        a.slotTo = 0.0
        a.byeBy = 0.0
        a.once -= "bye"
        a.once += "sick"
        plan.remove(a.id)
        return true
    }

    private fun toRunway(a: Plane) {
        a.fld = field
        a.rw = field.dep
        val r = rwDep
        val l = lineOf(a)
        setPath(a, listOf(a.p, l, l + r.d * 60.0))
    }

    /** Точка, с которой борт начинает разбег. */
    private fun lineOf(a: Plane) = a.mid?.let { a.fld.runways[a.fld.dep].at(it.s) } ?: a.fld.lineup

    internal fun viaMid(a: Plane, e: Exit) {
        val n = turnOff(a) ?: return
        val r = path(field.edges, n, e.join) ?: return
        a.mid = e
        follow(a, r, listOf(a.p, n), e.hold)
        a.nodes = a.nodes + (a.len.last() to e.hold)
    }

    internal fun creep(a: Plane) {
        if (a.st == St.TAXI_OUT) {
            a.ask = Ask.NONE
            enter(a)
        }
    }

    fun clearOf(r: Runway) =
        planes.none { onGroup(it, r.group) } && cars.none { it.on && it.rw.group == r.group }

    private fun tailwind(a: Plane) {
        rep.tail++
        alert("${a.code} работает с попутным ветром!")
    }

    fun canLineup(a: Plane) =
        has(Rule.LINEUP) && a.st == St.TAXI_OUT && a.ask == Ask.TAKEOFF && time >= closedUntil

    /** «Занимайте исполнительный и ждите». */
    fun lineup(a: Plane): Boolean {
        if (!canLineup(a)) return false
        if (y.bars) return refuse("Горят огни линии ожидания. Погасите их.")
        if (
            planes.any { it !== a && it.st == St.LINEUP } ||
                cars.any { it.on && it.rw.group == rwDep.group }
        )
            return refuse("На полосе уже ждут.")
        return radio {
            if (!canLineup(a)) return@radio
            val id = rwDep.id
            a.ask = Ask.NONE
            order(
                a,
                "ВПП $id, занимайте исполнительный и ждите",
                "Занимаю исполнительный, жду",
                "Занимаю исполнительный, взлёт разрешён" to
                    {
                        if (a.st == St.LINEUP) a.autoGo = true
                    },
            ) {
                if (a.st == St.TAXI_OUT) enter(a)
                a.autoGo = false
            }
        }
    }

    private fun enter(a: Plane) {
        toRunway(a)
        a.st = St.LINEUP
        a.after = null
        scare(a.code, a.rwy, 8.0, a.id)
    }

    /** За кем можно занять полосу по условию. */
    fun leader(a: Plane) =
        if (!has(Rule.COND) || a.st != St.TAXI_OUT || a.ask != Ask.TAKEOFF || a.after != null) null
        else
            planes
                .filter { it.st == St.FINAL && it.rwy.group == rwDep.group && it.cleared }
                .minByOrNull { it.eta }

    fun conditional(a: Plane): Boolean {
        val l = leader(a) ?: return false
        if (y.bars) return refuse("Горят огни линии ожидания. Погасите их.")
        return radio {
            if (l.st == St.FINAL && a.ask == Ask.TAKEOFF)
                order(
                    a,
                    "после севшего ${l.type.code} занимайте исполнительный и ждите, после севшего ${l.type.code}",
                    "После севшего ${l.type.code} занимаю исполнительный, жду, после севшего ${l.type.code}",
                    null,
                ) {
                    a.after = l.id
                    a.ask = Ask.NONE
                }
        }
    }

    // ---------- Машины ----------
    fun allow(c: Car): Boolean {
        if (c.on) return false
        val g = c.rw.group
        if (planes.any { onGroup(it, g) } || cars.any { it.on && it.rw.group == g })
            return refuse("Полоса занята.")
        return radio {
            if (!c.on) {
                say(Who.ATC, airport.call, "${c.kind}, полосу ${c.rw.id} занимайте")
                say(Who.INFO, "", "${c.kind}: выезжаю на полосу.")
                talk(1.0)
                c.on = true
                c.t = 0.0
                scare(c.kind, c.rw, 9.0, c.id)
            }
        }
    }

    internal fun callCar(plow: Boolean, name: String? = null) {
        val i = if (plow || rnd.nextBoolean()) field.landing else field.dep
        val r = field.runways[i]
        val n = V(-r.d.y, r.d.x)
        val side = r.at(r.len * 0.5) + n * (if (r.a.x < field.w / 2) -26.0 else 26.0)
        val c =
            Car(
                carId--,
                name
                    ?: if (plow) "Снегоуборка"
                    else listOf("Осмотр полосы", "Орнитолог").random(rnd),
                r,
                side,
                time,
                plow,
            )
        cars += c
        say(
            Who.INFO,
            "",
            "${c.kind}: прошу занять полосу ${r.id}, около ${if (plow) 14 else 11} секунд.",
        )
        talk(0.6)
    }

    private fun moveCars(dt: Double) {
        if (time >= carAt) {
            if (cars.isEmpty() && time < length - 30) callCar(wx == Wx.SNOW && snow > 0.3)
            carAt = time + if (wx == Wx.SNOW) 22.0 else rnd.nextDouble(80.0, 130.0)
        }
        for (c in cars) {
            if (!c.on) {
                if (!c.plow && time - c.askAt > 80) {
                    c.done = true
                    note("${c.kind}: на полосу так и не пустили.", -3)
                }
                continue
            }
            c.t += dt
            val dur = if (c.plow) 14.0 else 11.0
            val q = c.p
            c.p =
                when {
                    c.t < 1.5 -> c.side + (c.rw.at(12.0) - c.side) * (c.t / 1.5)
                    c.t < dur - 1.5 -> c.rw.at(12 + (c.rw.len - 24) * (c.t - 1.5) / (dur - 3))
                    else ->
                        c.rw.at(c.rw.len - 12) +
                            V(-c.rw.d.y, c.rw.d.x) *
                                ((c.t - dur + 1.5) / 1.5 *
                                    if (c.rw.a.x < field.w / 2) -26.0 else 26.0)
                }
            if ((c.p - q).len() > 0.01) c.hdg = heading(q, c.p)
            if (c.t >= dur) {
                c.done = true
                say(Who.INFO, "", "${c.kind}: полоса ${c.rw.id} свободна.")
                rep.bonus += 1
                if (c.plow || c.kind != "Орнитолог") x.cleaned()
                if (c.plow) {
                    snow = 0.0
                    if (closedWhy == SNOWED) closedUntil = 0.0
                }
            }
        }
        cars.removeAll { it.done }
        if (wx == Wx.SNOW) {
            snow = min(1.0, snow + dt / 115)
            if (snow >= 1 && time >= closedUntil - 1) {
                if (closedWhy != SNOWED) alert("Полосу занесло. Закрыта, пока не почистят.")
                close(1e6, SNOWED)
            }
        }
    }

    // ---------- Смена рабочей полосы ----------
    fun turnField() {
        if (!windTurned || windDone) return
        windDone = true
        variant = 1 - variant
        field = make(variant)
        say(Who.ATC, airport.call, "Всем бортам: рабочая полоса ${rwLand.id}")
        talk(1.5)
        var k = 0
        for (a in planes) when (a.st) {
            St.FINAL ->
                if (!(a.cleared && a.eta < 9)) {
                    a.fld = field
                    a.rw = field.landing
                    if (a.app) {
                        a.eta =
                            if (a.leg < 0) this.k.long(a.door, 0, a.rwy) + 5
                            else this.k.long(a.door, a.leg, a.rwy)
                        placeFinal(a)
                        continue
                    }
                    a.door = -1
                    a.eta = max(sight, a.eta) + 6 + space * k++
                    behind(a)
                    a.cleared = false
                    a.badRw = false
                    a.ask = Ask.NONE
                    ask(a, Ask.LAND)
                    placeFinal(a)
                }
            St.TAXI_OUT -> {
                a.ask = Ask.NONE
                a.after = null
                a.mid = null
                if (!a.hang) out(a)
            }
            else -> {}
        }
        nextArr += 10
    }

    /** Полосу заняли перед самым носом у садящегося. */
    private fun scare(who: String, r: Runway, sec: Double, id: Int) {
        val l =
            planes
                .filter { it.st == St.FINAL && it.rwy.group == r.group && it.eta < sec }
                .minByOrNull { it.eta } ?: return
        if (setup.calm) {
            around(l, "полоса занята")
            return
        }
        val t = l.eta.toInt()
        if (l.eta < 3.5) {
            rep.serious++
            rep.notes += "$who занял полосу за $t с до касания ${l.call}."
        } else rep.danger++
        z.why(
            "$who занял полосу за $t с до касания ${l.code}. Ждать надо было, пока он сядет, или занимать на ${(sec - l.eta).toInt() + 1} с раньше."
        )
        alert("${l.code} уходит на второй круг: полосу занял $who!")
        clip(
            "$who занял полосу перед ${l.code}",
            "До касания оставалось $t с. Полосу занимают, когда у садящегося в запасе не меньше ${sec.toInt()} с.",
            id,
            l.id,
        )
        around(l, "полоса занята")
        if (rep.serious >= 2) {
            rep.stopped = true
            rep.notes += "Второй опасный случай за смену. Вас сняли с вышки."
            finish()
        }
    }

    fun goAround(a: Plane) {
        if (a.st == St.FINAL && a.eta > 1.0 && !v.lostCall()) {
            atc(a, "уходите на второй круг")
            around(a, null)
        }
    }

    internal fun around(a: Plane, why: String?) {
        if (a.st != St.FINAL) return
        z.around(a, why)
        a.want = null
        a.app = false
        a.door = -1
        if (!setup.calm) rep.goAround++
        y.feel(a, -1)
        a.arounds++
        a.st = St.AWAY
        a.cleared = false
        a.cont = false
        a.ask = Ask.NONE
        a.landAt = time
        pilot(
            a,
            if (why == null) "Ухожу на второй круг, ${a.call}."
            else "Ухожу на второй круг, $why, ${a.call}.",
        )
    }

    fun toggleHold(a: Plane) {
        if (v.lostCall()) return
        if (a.lost > 0 && !a.waiting) {
            atc(a, "стойте, вы свернули не туда")
            x.caught(a)
            return
        }
        if (a.st == St.TAXI_IN || a.st == St.TAXI_OUT) {
            a.waiting = !a.waiting
            atc(a, if (a.waiting) "остановитесь" else "продолжайте руление")
        }
    }

    fun close(sec: Double, why: String = "Полоса закрыта") {
        if (closedWhy == SNOWED && time < closedUntil && why != SNOWED) return
        closedUntil = max(closedUntil, time + sec)
        closedWhy = why
    }

    fun busy(i: Int, me: Plane?): Boolean {
        val g = field.runways[i].group
        return planes.any { it !== me && onGroup(it, g) } || cars.any { it.on && it.rw.group == g }
    }

    fun onRunway(a: Plane, i: Int) = onGroup(a, field.runways[i].group)

    fun onGroup(a: Plane, g: Int): Boolean =
        when (a.st) {
            St.ROLLOUT,
            St.TAKEOFF,
            St.LINEUP -> a.lift < 0.25 && a.rwy.group == g
            St.TAXI_IN,
            St.TAXI_OUT ->
                field.runways.any { r ->
                    if (r.group != g) return@any false
                    val q = a.p - r.a
                    val s = q.dot(r.d)
                    s in -12.0..r.len + 12 && abs(q.x * r.d.y - q.y * r.d.x) < 8 + a.size.len * 0.36
                }
            else -> false
        }

    // ---------- Маршруты ----------
    private fun setPath(a: Plane, raw: List<V>) {
        val pts = ArrayList<V>()
        val src =
            raw.fold(ArrayList<V>()) { l, v ->
                if (l.isEmpty() || (l.last() - v).len() > 0.5) l += v
                l
            }
        for (i in src.indices) {
            if (i == 0 || i == src.size - 1) {
                pts += src[i]
                continue
            }
            val u = src[i - 1] - src[i]
            val w = src[i + 1] - src[i]
            val r = min(16.0, min(u.len(), w.len()) * 0.48)
            val p0 = src[i] + u * (r / u.len())
            val p1 = src[i] + w * (r / w.len())
            for (k in 0..6) {
                val t = k / 6.0
                pts += p0 * ((1 - t) * (1 - t)) + src[i] * (2 * t * (1 - t)) + p1 * (t * t)
            }
        }
        a.path = pts
        a.len = DoubleArray(pts.size)
        for (i in 1 until pts.size) a.len[i] = a.len[i - 1] + (pts[i] - pts[i - 1]).len()
        a.s = 0.0
        a.stops = ArrayList()
        a.back = false
        a.legs = emptyList()
        a.limit = -1.0
    }

    private fun sOf(a: Plane, v: V): Double {
        val i = a.path.indices.minByOrNull { (a.path[it] - v).len() }!!
        return a.len[i]
    }

    private fun pointAt(a: Plane, s: Double): V {
        val l = a.len
        if (s <= 0) return a.path[0]
        if (s >= l.last()) return a.path.last()
        var i = l.binarySearch(s)
        if (i < 0) i = -i - 1
        val k = (s - l[i - 1]) / max(1e-6, l[i] - l[i - 1])
        return a.path[i - 1] + (a.path[i] - a.path[i - 1]) * k
    }

    private fun place(a: Plane) {
        a.p = pointAt(a, a.s)
        val e = 3.0
        val q0 = pointAt(a, a.s - e)
        val q1 = pointAt(a, a.s + e)
        if ((q1 - q0).len() > 0.1) a.hdg = heading(q0, q1) + if (a.back) 180 else 0
    }

    private fun follow(a: Plane, r: List<Edge>, first: List<V>, last: V?) {
        val back = a.nodes
        setPath(a, first + r.map { it.b } + listOfNotNull(last))
        a.nodes = r.map { sOf(a, it.b) to it.b }
        a.legs = r.map { sOf(a, it.a) to field.name(it) }
        for (e in r) if (e.cross >= 0) a.stops += Stop(max(0.0, sOf(a, e.a) - 0.1), e.cross)
        if (back.isEmpty()) a.jam = 0.0
    }

    private fun goIn(a: Plane) {
        val s = a.stand!!
        val h = a.exit!!.hold
        val r = field.route(h, s.lane) ?: path(both, h, s.lane)
        if (r == null) {
            a.stand = null
            ask(a, Ask.STAND)
            return
        }
        a.ask = Ask.NONE
        follow(a, r, listOf(a.p), s.p)
    }

    /** Ближайший узел впереди: с него можно свернуть на другой путь. */
    internal fun turnOff(a: Plane) = a.nodes.firstOrNull { it.first > a.s + 14 }?.second

    private fun replan(a: Plane, goal: V, last: V?) {
        val n = turnOff(a) ?: return
        val r = path(both, n, goal, against(a)) ?: return
        follow(a, r, listOf(a.p, n), last)
    }

    /** Не разворачиваем самолёт на месте: путь назад по той же рулёжке дорогой. */
    internal fun against(a: Plane): (Edge) -> Double {
        val h = V(sin(Math.toRadians(a.hdg)), -cos(Math.toRadians(a.hdg)))
        val n = turnOff(a)
        return { e ->
            if (e.a == n && (e.b - e.a).dot(h) < -1) 5000.0
            else if (field.edges.any { it.a == e.a && it.b == e.b }) 0.0 else 40.0
        }
    }

    /** Варианты маршрута для рулящего борта. */
    fun ways(a: Plane): List<Way> {
        return if (has(Rule.ROUTE)) alts(a) else emptyList()
    }

    internal fun follow2(a: Plane, w: Way) {
        val n = turnOff(a)
        if (n != null && w.pts.size > 1 && w.pts[1] == n)
            follow(a, w.edges, listOf(a.p, n), if (a.st == St.TAXI_IN) a.stand?.p else null)
    }

    /** Возвращаем вылетающий борт на стоянку. */
    internal fun retire(a: Plane, s: Stand): Boolean {
        val n = turnOff(a) ?: a.nodes.lastOrNull()?.second ?: return false
        val r = path(both, n, s.lane, against(a)) ?: return false
        plan.remove(a.id)
        a.stand = s
        a.st = St.TAXI_IN
        a.gnd = true
        a.exit = a.exit ?: field.exits.first()
        a.after = null
        a.slotTo = 0.0
        follow(a, r, listOf(a.p, n), s.p)
        return true
    }

    internal fun alts(a: Plane): List<Way> {
        if (
            a.ask != Ask.NONE ||
                a.rev >= 0 ||
                a.broke ||
                a.hang ||
                a.mid != null ||
                a.st != St.TAXI_IN && a.st != St.TAXI_OUT
        )
            return emptyList()
        val n = turnOff(a) ?: return emptyList()
        val goal = goalOf(a) ?: return emptyList()
        val base = against(a)
        val used = HashSet<Pair<V, V>>()
        val res = ArrayList<Way>()
        for (k in 0..4) {
            val r =
                path(
                    both,
                    n,
                    goal,
                    { e ->
                        (if (base(e) > 1000) 5000.0 else 0.0) +
                            if ((e.a to e.b) in used) 90.0 * k else 0.0
                    },
                ) ?: break
            if (r.any { base(it) > 1000 }) break
            r.forEach { used += it.a to it.b }
            val name =
                r.map { field.name(it) }
                    .filter { it.isNotEmpty() }
                    .fold(ArrayList<String>()) { l, x ->
                        if (l.lastOrNull() != x) l += x
                        l
                    }
                    .joinToString(" → ")
                    .ifEmpty { "прямо" }
            if (res.none { it.name == name })
                res +=
                    Way(
                        name,
                        listOf(a.p, n) +
                            r.map { it.b } +
                            listOfNotNull(if (a.st == St.TAXI_IN) a.stand?.p else null),
                        r,
                    )
        }
        return if (res.size > 1) res.take(3) else emptyList()
    }

    internal fun goalOf(a: Plane): V? {
        if (a.st == St.TAXI_IN) return a.stand?.lane
        val n = turnOff(a) ?: return null
        return if (airport.id != "svo" || path(both, n, field.hold) != null && a.p.x < 180)
            field.hold
        else V(World.midHold, field.hold.y)
    }

    fun take(a: Plane, w: Way) {
        radio {
            val n = turnOff(a)
            if (n != null && w.pts.size > 1 && w.pts[1] == n)
                order(a, "рулите ${w.name}", "Рулю ${w.name}", null) {
                    follow(a, w.edges, listOf(a.p, n), if (a.st == St.TAXI_IN) a.stand?.p else null)
                }
        }
    }

    /** Тягач оттаскивает борт назад до развилки, оттуда он едет другим путём. */
    internal fun haul(a: Plane) {
        val inb = a.st != St.TAXI_OUT
        a.st = St.DONE
        if (inb) rep.landed++ else rep.departed++
        say(Who.INFO, "", "${a.code}: тягач увёз на дальнюю стоянку.")
    }

    private fun tow(a: Plane) {
        val back = a.nodes.lastOrNull { it.first < a.s - 34 }?.first
        a.rev = max(0.0, back ?: (a.s - 40))
        a.jam = 0.0
        rep.bonus -= 1
    }

    private fun push(a: Plane) {
        if (a.st != St.STAND || a.stand == null) return
        val s = a.stand!!
        val nxt =
            field.edges.first { it.a == s.lane }.let { (it.b - it.a) * (1 / (it.b - it.a).len()) }
        a.st = St.PUSH
        a.gnd = true
        setPath(a, listOf(s.p, s.lane, s.lane - nxt * 20.0))
        a.back = true
    }

    private fun goOut(a: Plane) {
        a.moveTo?.let { to ->
            val from = a.stand!!.lane
            val r = field.route(from, to.lane) ?: path(both, from, to.lane)
            a.moveTo = null
            if (r != null) {
                a.stand = to
                a.st = St.TAXI_IN
                a.fld = field
                a.exit = a.exit ?: field.exits.first()
                a.nodes = emptyList()
                a.once += "ferry"
                follow(a, r, listOf(a.p), to.p)
                return
            }
        }
        val s = a.stand!!
        a.stand = null
        a.st = St.TAXI_OUT
        a.fld = field
        if (a.hang) {
            val h = y.hangar!!
            val far =
                both
                    .flatMap { listOf(it.a, it.b) }
                    .distinct()
                    .sortedBy { (it - h).len() }
                    .firstNotNullOfOrNull { n -> path(both.filter { it.cross < 0 }, s.lane, n) }
            if (far != null) {
                plan.remove(a.id)
                a.nodes = emptyList()
                follow(a, far, listOf(a.p), h)
                return
            }
            a.hang = false
        }
        val mid = V(World.midHold, field.hold.y)
        val r =
            field.route(s.lane, field.hold)
                ?: field.route(s.lane, mid)
                ?: path(both, s.lane, field.hold)!!
        a.nodes = emptyList()
        follow(a, r, listOf(a.p), null)
        if (has(Rule.START) && !(u.full && a.size != Size.H)) {
            ask(a, Ask.START)
            pilot(a, "${a.call}, прошу запуск.")
        } else if (has(Rule.TAXI)) {
            if (u.full) {
                a.pauseUntil = time + 2.5
                after(2.6) { taxi(a) }
            } else taxi(a)
        }
    }

    private fun taxi(a: Plane) {
        if (a.st == St.TAXI_OUT && a.ask == Ask.NONE && !a.taxied && !a.hang) {
            ask(a, Ask.TAXI)
            pilot(a, "${a.call}, прошу предварительный.")
        }
    }

    /** Из ангара борт возвращается на свободную стоянку. */
    private fun unhang(o: Plane) {
        val a = Plane(nextId++, o.airline, o.num, o.type)
        val st =
            stands.filter { fits(a, it) && free(it) }.randomOrNull(rnd)
                ?: run {
                    after(12.0) { unhang(o) }
                    return
                }
        val h = y.hangar!!
        val g = both.filter { it.cross < 0 }
        val n =
            g.flatMap { listOf(it.a, it.b) }
                .distinct()
                .sortedBy { (it - h).len() }
                .first { path(g, it, st.lane) != null }
        a.fld = field
        a.st = St.TAXI_IN
        a.gnd = true
        a.stand = st
        a.exit = field.exits.first()
        a.once += "ferry"
        planes += a
        follow(a, path(g, n, st.lane)!!, listOf(h, n), st.p)
        place(a)
        say(Who.INFO, "", "${a.code} вышел из ангара, едет на стоянку ${st.id}.")
    }

    /** Новый путь к полосе после смены рабочего направления. */
    private fun out(a: Plane) {
        a.fld = field
        val from = turnOff(a) ?: a.nodes.lastOrNull()?.second ?: return
        val mid = V(World.midHold, field.hold.y)
        val r =
            path(both, from, field.hold, against(a)) ?: path(both, from, mid, against(a)) ?: return
        follow(a, r, listOf(a.p, from), null)
    }

    // ---------- Шаг ----------
    fun step(dt: Double) {
        if (over || dialog != null) return
        time += dt
        ink.steps++
        if (time >= nextArr && time < length - 14) {
            if (
                planes.count { it.st == St.FINAL || it.st == St.HOLD || it.st == St.AWAY } < 6 &&
                    planes.count { it.arriving } +
                        planes.count { it.stand != null && !it.arriving } < stands.size + 1 &&
                    (!setup.calm ||
                        planes.count {
                            it.st == St.TAXI_OUT || it.st == St.PUSH || it.st == St.HOLD
                        } < 5)
            )
                spawn()
            nextArr = time + gap * x.pace * z.ease * w.pace * rnd.nextDouble(0.75, 1.25)
        }
        if (eventAt.isNotEmpty() && eventAt[0] <= time) {
            eventAt.removeAt(0)
            if (!Radio.start(this) && time < length * 0.85) eventAt.add(0, time + 5)
        }
        if (later.isNotEmpty()) {
            val due = later.filter { it.first <= time }
            if (due.isNotEmpty()) {
                later.removeAll(due.toSet())
                due.forEach { it.second() }
            }
        }
        if (airQueue.isNotEmpty() && time >= airUntil) airQueue.removeAt(0)()
        for (b in readbacks) if (!b.closed && time >= b.until) {
            b.closed = true
            b.bad?.invoke()
            if (b.wrong) {
                rep.missed++
                note(
                    "Пропустили ошибку: ${b.plane.call} ответил «${b.heard}», а вы давали «${b.said}».",
                    -2,
                )
                clip(
                    "Ошибка ${b.plane.code} в ответе",
                    "Вы сказали: ${b.said}. Экипаж ответил: ${b.heard}. Надо было нажать «Неверно».",
                    b.plane.id,
                )
            }
        }
        if (windAt < 1e9 && !windDone) {
            if (time > windAt - 20 && time < windAt && !warned) {
                warned = true
                say(
                    Who.INFO,
                    "",
                    "Метео: через 20 секунд ветер развернётся и усилится. Готовьте полосу $newRunway.",
                )
                newAlert++
            }
        }
        x.step(dt)
        y.step(dt)
        z.step(dt)
        v.step(dt)
        w.step(dt)
        u.step(dt)
        k.step(dt)
        if (over) return
        for (a in planes.toList()) move(a, dt)
        if (setup.endless && (rep.danger + rep.serious > 1 || w.slips >= 3)) {
            rep.expected = max(1, rep.handled)
            finish()
        }
        planes.removeAll { it.st == St.DONE }
        moveCars(dt)
        record()
        for (a in planes) {
            if (
                a.ask != Ask.NONE &&
                    a.ask != Ask.LAND &&
                    a.link == null &&
                    time - a.askAt > 24 &&
                    !(v.sky && a.ask == Ask.TAKEOFF)
            )
                rep.late += dt
            if (a.deadline > 0 && time > a.deadline) {
                a.deadline = 0.0
                a.trouble = null
                a.onLate?.invoke(this)
            }
        }
        val urgent = planes.any { it.deadline > 0 }
        if (!tutorial && time >= length && (!urgent || time > length + 60)) finish()
    }

    private var warned = false

    fun finish() {
        if (over) return
        over = true
        y.end()
        val l = planes.count { it.st != St.STAND }
        if (l > 0 && !rep.stopped) rep.notes += "Передано сменщику бортов: $l."
    }

    internal fun placeFinal(a: Plane) {
        val r = a.rwy
        a.hdg = r.hdg
        a.p = r.a - r.d * (a.eta * 46.0)
        a.lift = min(1.0, a.eta / 9)
    }

    private fun move(a: Plane, dt: Double) {
        when (a.st) {
            St.FINAL -> {
                a.eta -=
                    dt *
                        a.rate *
                        (if (time < a.slowTo && a.eta > 7) 0.62 else 1.0) *
                        (if (time < a.loop) 0.0 else 1.0)
                placeFinal(a)
                (x.noLanding(a) ?: y.noLanding(a) ?: v.noLanding(a))?.let {
                    around(a, it)
                    return
                }
                if (mods.autoStand && u.post != 2 && a.stand == null && a.eta < 18)
                    bestStand(a)?.let { a.stand = it }
                if (a.eta < (if (a.cont) 0.9 else 2.2) && !a.cleared) {
                    around(a, "нет разрешения")
                    return
                }
                if (a.eta < 3 && a.badRw) {
                    a.badRw = false
                    clip(
                        "${a.code} заходил не на ту полосу",
                        "Ошибка была в ответе экипажа, её надо было поправить.",
                        a.id,
                    )
                    around(a, "перепутали полосу")
                    return
                }
                if (a.eta < (if (a.cont) 0.9 else 1.8) && (busy(a.rw, a) || time < closedUntil)) {
                    around(a, if (time < closedUntil) "полоса закрыта" else "полоса занята")
                    return
                }
                if (a.eta <= 0 && (a.pass || a.circuit > 0)) {
                    // Низкий проход или касание с уходом: полосу не занимает, идёт на новый круг.
                    a.st = St.AWAY
                    a.landAt = time
                    a.cleared = false
                    a.ask = Ask.NONE
                    a.lift = if (a.pass) 0.16 else 0.0
                    if (a.pass) {
                        a.pass = false
                        after(4.0) {
                            say(Who.ATC, airport.call, "${a.call}, вижу три стойки, все вышли")
                            pilot(a, "Спасибо, ${a.call}, заходим ещё раз на посадку.")
                        }
                    } else {
                        a.circuit--
                        rep.bonus += 1
                        pilot(
                            a,
                            "Касание, ухожу на круг, ${a.call}. " +
                                if (a.circuit > 0) "Ещё одно." else "Следующая — посадка.",
                        )
                    }
                    return
                }
                if (a.eta <= 0) {
                    a.st = St.ROLLOUT
                    if (a.arounds == 0) y.feel(a, 1)
                    if (landGroup == a.rwy.group && landSize != null && a.trouble == null) {
                        val w = trail(landSize!!, a.size) - (time - landAt)
                        if (w > 1.5) {
                            val n = ceil(w).toInt()
                            rep.wake++
                            alert("${a.code} сел в спутном следе, не хватило $n с.")
                            clip(
                                "${a.code} сел в спутном следе",
                                "За тяжёлым среднему нужно 14 с, малому за средним или тяжёлым — 21. Второго заранее просят уменьшить скорость или отправляют кружить.",
                                a.id,
                            )
                        }
                    }
                    landAt = time
                    landSize = a.size
                    landGroup = a.rwy.group
                    a.rate = 1.0
                    if (a.mute) {
                        a.mute = false
                        say(
                            Who.INFO,
                            "",
                            "${a.code} сел по прожектору, дальше его ведёт машина сопровождения.",
                        )
                    }
                    a.lift = 0.0
                    a.s = 0.0
                    a.spd = 76.0
                    a.landAt = time
                    a.exit = null
                    v.landed(a)
                    w.landed(a)
                    u.landed(a)
                    if (windTurned && time > windAt + 25 && !windDone && v.tailBad(a, a.rwy))
                        tailwind(a)
                }
            }
            St.HOLD -> x.orbit(a, dt)
            St.AWAY -> {
                val t = time - a.landAt
                val r = a.rwy
                a.p = a.p + r.d * (60.0 * dt)
                a.lift = min(1.0, a.lift + dt * (if (a.lift < 0.3 && t < 3) 0.05 else 0.25))
                if (t > 18) {
                    a.st = St.FINAL
                    a.fld = field
                    a.rw = field.landing
                    a.eta = sight
                    behind(a)
                    a.hurry = false
                    placeFinal(a)
                    ask(a, Ask.LAND)
                    pilot(a, "${a.call}, снова на прямой.")
                }
            }
            St.ROLLOUT -> {
                val r = a.rwy
                val need = z.need(a)
                if (a.touch < 0) a.touch = time
                val w = a.want
                if (w != null && a.wantOk && w.s > a.s + 14) a.exit = w
                else if (w != null) {
                    if (!a.wantOk)
                        pilot(a, "Не успеваем на ${z.name(a, w)}, ${a.call}, идём до следующей.")
                    a.want = null
                    if (!a.wantOk)
                        a.exit =
                            a.fld.exits
                                .filter {
                                    it.rw == a.rw &&
                                        it.s > w.s + 5 &&
                                        it.s >= need &&
                                        (it.side == 0 || it.side == w.side) &&
                                        leads(a, it)
                                }
                                .minByOrNull { it.s }
                }
                if (a.want == null)
                    if (a.exit == null || a.exit!!.s - a.s > 26) {
                        val side = a.stand?.let { if (it.p.x < r.a.x) -1 else 1 } ?: 1
                        val ex =
                            a.fld.exits.filter {
                                it.rw == a.rw &&
                                    it.s >= need &&
                                    it.s > a.s + 14 &&
                                    (it.side == 0 || it.side == side) &&
                                    leads(a, it)
                            }
                        a.exit =
                            ex.firstOrNull { e ->
                                planes.none {
                                    it !== a && it.st == St.TAXI_IN && (it.p - e.hold).len() < 32
                                }
                            }
                                ?: ex.lastOrNull()
                                ?: a.fld.exits.last {
                                    it.rw == a.rw && (it.side == 0 || it.side == side)
                                }
                    }
                val e = a.exit!!
                val left = e.s - a.s
                // Рулёжку называем сами, если её не назначили заранее и эфир свободен.
                if (
                    a.want == null &&
                        left < 105 &&
                        a.once.add("gate") &&
                        airQueue.isEmpty() &&
                        !a.once.contains("sick") &&
                        !a.mute
                ) {
                    atc(a, "освобождение по ${z.name(a, e)} разрешаю")
                    talk(0.8)
                }
                val block =
                    planes.any { it !== a && it.st == St.TAXI_IN && (it.p - e.hold).len() < 30 }
                val target =
                    sqrt(max(0.0, 2 * 9.5 * (left - (if (block) 26 else 0)))) +
                        if (block) 0.0 else if (a.hurry) 38.0 else 24.0
                a.spd =
                    if (a.spd > target) max(target, a.spd - 26 * dt)
                    else if (a.spd < 30 && !block)
                        min(max(34.0, target.coerceAtMost(40.0)), a.spd + 12 * dt)
                    else a.spd
                a.s += a.spd * dt
                a.p = r.at(min(a.s, e.s))
                a.hdg = r.hdg
                if (a.s >= e.s - 15) {
                    val sp = a.spd
                    a.st = St.TAXI_IN
                    if (!a.once.remove("sick")) rep.landed++
                    a.nodes = emptyList()
                    setPath(a, listOf(a.p, r.at(e.s), e.hold))
                    a.spd = min(sp, 30 / mods.roll)
                    if (a.stand == null && mods.autoStand && u.post != 2) a.stand = bestStand(a)
                    pilot(a, "По ${z.name(a, e)}, ${a.num}.")
                    v.vacated(a)
                    if (u.post == 1) {
                        a.gnd = true
                        after(1.2) {
                            if (a.st == St.TAXI_IN)
                                pilot(a, "${airport.ground}, ${a.call}, полосу освободил.")
                        }
                    } else if (u.post == 2) ask(a, Ask.PASS)
                    if (a.later)
                        a.stand?.let { q ->
                            a.later = false
                            setStand(a, q)
                        }
                }
            }
            St.TAXI_IN -> {
                drive(a, dt)
                if (a.s >= a.len.last() - 0.3) {
                    // Доехал, но не до стоянки: либо ждёт её у полосы, либо маршрут сменили на
                    // ходу.
                    val st = a.stand
                    if (st == null) {
                        if (u.post == 2 && !a.gnd) {
                            if (time >= a.pauseUntil) ask(a, Ask.PASS)
                        } else if (time >= a.pauseUntil) ask(a, Ask.STAND)
                    } else if ((a.p - st.p).len() > 4) goIn(a)
                    else {
                        a.st = St.STAND
                        a.gnd = true
                        a.routed = false
                        a.city = ""
                        a.taxied = false
                        a.once -= "aborted"
                        u.parked(a)
                        a.spd = 0.0
                        a.hdg = a.stand!!.nose
                        a.p = a.stand!!.p
                        a.serviceT =
                            (when (a.size) {
                                Size.S -> 34.0
                                Size.M -> 44.0
                                Size.H -> 60.0
                            }) *
                                mods.service *
                                setup.theme.service *
                                (if (a.stand!!.cargo != a.airline.cargo) 1.25 else 1.0) *
                                rnd.nextDouble(0.9, 1.15)
                        a.doneAt = time + a.serviceT
                        if (a.once.remove("ferry")) {
                            a.serviceT = 12.0
                            a.doneAt = time + 12
                            rep.bonus += 2
                        } else {
                            a.fuelled = false
                            a.treated = 0.0
                            x.arrived(a)
                        }
                        if (a.once.remove("newyear"))
                            note(
                                "Новогодний рейс дома. На перроне обнимались прямо под салютом.",
                                5,
                            )
                        if (a.deadline > 0) {
                            a.deadline = 0.0
                            a.onSafe?.invoke(this)
                        }
                        a.trouble = null
                    }
                }
            }
            St.STAND ->
                if (
                    u.full &&
                        !a.routed &&
                        !a.hang &&
                        !a.ferry &&
                        !a.airline.code.startsWith("РА") &&
                        time >= a.doneAt - 12
                ) {
                    if (a.ask == Ask.NONE && time >= a.iceUntil && time >= a.pauseUntil && time > 1)
                        u.request(a)
                    if (mods.autoPush && time - a.askAt > 2 && a.ask == Ask.CLEAR) act(a)
                } else if (time >= a.doneAt && !(tutorial && a.once.contains("stay"))) {
                    if (a.ask == Ask.NONE && time >= a.iceUntil && time >= a.pauseUntil) {
                        if (a.hang) {
                            ask(a, Ask.HANGAR)
                            pilot(a, "${a.call}, плановый осмотр, прошу в ангар.")
                            return
                        }
                        if (a.ferry) {
                            ask(a, Ask.MOVE)
                            pilot(
                                a,
                                "${a.call}, пустой, нужно освободить стоянку ${a.stand!!.id}. Куда перегнать?",
                            )
                            return
                        }
                        if (has(Rule.ICE) && x.iced(a)) {
                            ask(a, Ask.ICE)
                            pilot(a, "${a.call}, готов, прошу облив.")
                            return
                        }
                        ask(a, Ask.PUSH)
                        if (
                            has(Rule.LINK) &&
                                !a.airline.cargo &&
                                !a.once.contains("link") &&
                                rnd.nextDouble() < 0.4
                        )
                            planes
                                .firstOrNull {
                                    it !== a &&
                                        it.arriving &&
                                        !it.airline.cargo &&
                                        it.trouble == null &&
                                        planes.none { q -> q.link == it.id }
                                }
                                ?.let { b ->
                                    a.once += "link"
                                    a.link = b.id
                                    a.linkN = rnd.nextInt(6, 24)
                                    pilot(
                                        a,
                                        "${a.call}, готов, но ждём ${a.linkN} пассажиров с ${b.call}.",
                                    )
                                    plan += a.id
                                    return
                                }
                        if (a.id !in plan) plan += a.id
                        if (
                            has(Rule.SLOTS) &&
                                a.slotTo == 0.0 &&
                                rnd.nextDouble() < 0.45 &&
                                time < length - 70
                        ) {
                            a.slotFrom = time + 38
                            a.slotTo = time + 78
                        }
                        pilot(
                            a,
                            "${a.call}, ${if (u.full) "" else "стоянка ${a.stand!!.id}, "}готов к выталкиванию${if (u.full && a.size != Size.H) " и запуску" else ""}." +
                                if (a.slotTo > 0) " У нас слот." else "",
                        )
                    }
                    if (
                        mods.autoPush &&
                            time - a.askAt > 2 &&
                            a.ask == Ask.PUSH &&
                            a.link == null &&
                            tailFree(a)
                    )
                        act(a)
                }
            St.PUSH -> {
                a.s += 9.0 * mods.push * dt
                place(a)
                if (a.s >= a.len.last()) {
                    val h = a.hdg
                    goOut(a)
                    a.hdg = h
                    a.spd = 0.0
                }
            }
            St.TAXI_OUT -> {
                drive(a, dt)
                if (a.hang) {
                    if (a.s >= a.len.last() - 0.5) {
                        a.st = St.DONE
                        rep.bonus += 2
                        say(Who.INFO, "", "${a.code} в ангаре.")
                        after(48.0) { unhang(a) }
                    }
                    return
                }
                if (
                    a.rev < 0 &&
                        a.s >= a.len.last() - 0.3 &&
                        a.ask != Ask.TAKEOFF &&
                        a.ask != Ask.ICE &&
                        time >= a.iceUntil &&
                        time >= a.pauseUntil &&
                        a.after == null &&
                        !a.waiting &&
                        ((a.p - field.hold).len() < 3 ||
                            a.mid?.let { (a.p - it.hold).len() < 3 } == true ||
                            (a.p - V(World.midHold, field.hold.y)).len() < 3)
                ) {
                    if (u.post == 1 && a.gnd) {
                        if (a.ask != Ask.PASS) {
                            ask(a, Ask.PASS)
                            pilot(a, "${a.call}, на предварительном.")
                        }
                    } else {
                        a.gnd = false
                        ask(a, Ask.TAKEOFF)
                        pilot(
                            a,
                            "${if (u.post == 2) airport.call + ", " else ""}${a.call}, полностью готов к взлёту.",
                        )
                    }
                }
                a.after?.let { id ->
                    val l = plane(id)
                    if (l == null || l.st == St.AWAY || l.st == St.TAXI_IN) {
                        a.after = null
                        if (l?.st == St.TAXI_IN) {
                            a.ask = Ask.NONE
                            enter(a)
                        }
                    } else if (
                        l.st == St.ROLLOUT && (l.p - lineOf(a)).dot(rwDep.d) > 55 ||
                            l.st == St.ROLLOUT && rwDep !== l.rwy && l.s > 120
                    ) {
                        a.ask = Ask.NONE
                        enter(a)
                    }
                }
            }
            St.LINEUP -> {
                val lead = (lineOf(a) - a.path[0]).len() + 8
                if (a.s < lead) {
                    a.spd = min(22.0, a.spd + 16 * dt)
                    a.s = min(lead, a.s + a.spd * dt)
                    place(a)
                } else {
                    a.spd = 0.0
                    a.hdg = a.rwy.hdg
                    if (a.autoGo) {
                        a.autoGo = false
                        if (busy(a.rw, a)) {
                            rep.danger++
                            alert("${a.code} начал разбег без разрешения!")
                        }
                        clip(
                            "${a.code} взлетел без разрешения",
                            "Вы дали «занимайте исполнительный», экипаж ответил «взлёт разрешён».",
                            a.id,
                        )
                        a.ask = Ask.NONE
                        roll(a)
                    } else if (a.ask != Ask.TAKEOFF && time >= a.pauseUntil) ask(a, Ask.TAKEOFF)
                }
            }
            St.TAKEOFF -> {
                val r = a.rwy
                val base = a.mid?.s ?: 0.0
                val lead = (lineOf(a) - a.path[0]).len()
                if (a.s < lead + 8) {
                    a.spd = min(24.0, a.spd + 16 * dt)
                    a.s += a.spd * dt
                    place(a)
                } else if (a.halt) u.halting(a, dt)
                else {
                    x.onRun(a)
                    if (dialog != null || a.st != St.TAKEOFF) return
                    a.spd += 25 * dt
                    a.s += a.spd * dt
                    a.hdg = r.hdg
                    val run = a.s - lead
                    a.p = r.at(base + run)
                    val rot = r.len * (if (a.size == Size.H) 0.66 else 0.52) * v.roll(r)
                    a.lift = ((run - rot) / 260).coerceIn(0.0, 1.0)
                    if (
                        a.p.y < -60 || a.p.y > field.h + 60 || a.p.x < -60 || a.p.x > field.w + 60
                    ) {
                        // Ушёл за край карты: ждёт, пока его передадут соседям.
                        if (has(Rule.HANDOFF) && a.byeBy >= 0) {
                            if (a.byeBy == 0.0) a.byeBy = time + 14
                            if (time < a.byeBy) {
                                a.p =
                                    V(
                                        a.p.x.coerceIn(-58.0, field.w + 58),
                                        a.p.y.coerceIn(-58.0, field.h + 58),
                                    )
                                a.s = lead + run
                                a.spd = 0.1
                                a.p = r.at(base + run)
                                return
                            }
                            a.ask = Ask.NONE
                            note("${a.call} улетел, не дождавшись передачи Подходу.", -2)
                        }
                        a.st = St.DONE
                        onGone?.invoke(a)
                        rep.departed++
                        k.left(a)
                        if (!u.gone(a) && onGone == null) v.gone(a)
                        if (a.arounds == 0) y.feel(a, 1)
                        if (a.trouble != null) a.trouble = null
                    } else if (
                        has(Rule.HANDOFF) &&
                            a.lift > 0.45 &&
                            a.byeBy == 0.0 &&
                            a.ask == Ask.NONE &&
                            a.once.add("bye")
                    ) {
                        ask(a, Ask.BYE)
                    }
                }
            }
            St.DONE -> {}
        }
    }

    /** Можно ли с этого схода доехать до стоянки (движение одностороннее). */
    internal fun leads(a: Plane, e: Exit) =
        a.fld !== field ||
            (a.stand?.let { field.route(e.hold, it.lane) != null }
                ?: (stands.count {
                    fits(a, it) && free(it) && field.route(e.hold, it.lane) != null
                } > 1))

    /** Кто кого пропускает: выше в плане вылетов или раньше появился. */
    private fun first(a: Plane, b: Plane): Boolean {
        val i = plan.indexOf(a.id)
        val j = plan.indexOf(b.id)
        return if (has(Rule.STRIPS) && i >= 0 && j >= 0) i < j else a.id < b.id
    }

    /** Руление: держим дистанцию до впереди идущего и останавливаемся у линий «стоп». */
    private fun drive(a: Plane, dt: Double) {
        if (a.rev >= 0) {
            a.s = max(a.rev, a.s - 9 * dt)
            place(a)
            a.spd = 0.0
            if (a.s <= a.rev + 0.1) {
                a.rev = -1.0
                val foe = plane(a.foe)
                val goal = goalOf2(a)
                val n = a.nodes.lastOrNull { it.first <= a.s + 1 }?.second ?: turnOff(a)
                val r =
                    if (n == null || goal == null) null
                    else
                        path(
                            both,
                            n,
                            goal,
                            { e ->
                                if (
                                    foe != null &&
                                        foe.nodes.any { it.second == e.a || it.second == e.b }
                                )
                                    400.0
                                else 0.0
                            },
                        )
                if (r != null && n != null) {
                    val h = a.hdg
                    follow(a, r, listOf(a.p, n), if (a.st == St.TAXI_IN) a.stand?.p else null)
                    a.hdg = h
                }
                a.ghost = time + 14
            }
            return
        }
        val end = a.len.last()
        val stop = a.stops.firstOrNull()
        var lim = (end - a.s)
        if (stop != null) {
            lim = stop.s - a.s
            if (lim < 0.6) {
                a.fld = field
                a.rw = stop.cross
                if (a.ask != Ask.CROSS) {
                    ask(a, Ask.CROSS)
                    pilot(
                        a,
                        "${a.call}, перед полосой ${field.runways[stop.cross].id}, прошу пересечь.",
                    )
                }
            }
        }
        val fwd = V(sin(Math.toRadians(a.hdg)), -cos(Math.toRadians(a.hdg)))
        var ahead = 1e9
        var head: Plane? = null
        for (b in planes) {
            if (
                b === a ||
                    b.st in
                        listOf(
                            St.HOLD,
                            St.FINAL,
                            St.AWAY,
                            St.STAND,
                            St.ROLLOUT,
                            St.TAKEOFF,
                            St.LINEUP,
                            St.DONE,
                        ) ||
                    time < a.ghost ||
                    time < b.ghost
            )
                continue
            val q = b.p - a.p
            val d = q.len()
            val g = (a.size.len + b.size.len) / 2 + 5
            if (d > g + 14 || q.dot(fwd) < d * 0.5) continue
            val f2 = V(sin(Math.toRadians(b.hdg)), -cos(Math.toRadians(b.hdg)))
            val face = fwd.dot(f2) < -0.75
            if (!face && b.st != St.PUSH && q.dot(f2) < -d * 0.5 && first(a, b)) continue
            if (d - g < ahead) {
                ahead = d - g
                head = b
            }
        }
        lim = min(lim, ahead)
        if (a.limit >= 0) {
            lim = min(lim, a.limit - a.s)
            if (a.limit - a.s < 1.2) {
                a.limit = -1.0
                a.waiting = true
                pilot(a, "Стою перед ${a.limitAt}, ${a.call}.")
            }
        }
        if (a.give != null && v.holds(a)) lim = 0.0
        if (mods.autoPush && a.ask == Ask.TAXI && time - a.askAt > 2 && !v.deaf) act(a)
        if (a.waiting || a.broke || a.ask == Ask.START || a.ask == Ask.TAXI || time < a.pauseUntil)
            lim = 0.0
        val v =
            if (lim <= 0.3) 0.0
            else min(if (wx == Wx.FOG || wx == Wx.SNOW) 22.0 else 27.0, sqrt(2 * 16 * lim) + 1.5)
        a.spd = if (v < a.spd) max(v, a.spd - 40 * dt) else min(v, a.spd + 14 * dt)
        a.s = min(a.s + a.spd * dt, if (stop != null) stop.s else end)
        if (a.spd > 0.2) place(a)
        a.crossing?.let { r ->
            val o = (a.p - r.a)
            val side = abs(o.x * r.d.y - o.y * r.d.x)
            if (side < 12) a.held2 = true
            else if (a.held2 && side > 26) {
                a.held2 = false
                a.crossing = null
                pilot(a, "Полосу ${r.id} освободил, ${a.call}.")
            }
        }
        // Лоб в лоб или долгая пробка: без тягача не разъехаться.
        val h = head
        if (
            h != null &&
                a.spd < 0.2 &&
                !a.waiting &&
                !h.broke &&
                a.ask == Ask.NONE &&
                time >= a.pauseUntil
        ) {
            val face = fwd.dot(V(sin(Math.toRadians(h.hdg)), -cos(Math.toRadians(h.hdg)))) < -0.75
            a.jam += dt
            if (a.jam > 40) {
                a.ghost = time + 10
                a.jam = 0.0
            } // застряли намертво: пропускаем, чтобы смена не встала
            if (
                a.jam > (if (face) 3.0 else 28.0) &&
                    h.ask != Ask.STUCK &&
                    h.rev < 0 &&
                    (face && !first(a, h) ||
                        !face && h.ask == Ask.NONE && h.spd < 0.2 && !h.waiting)
            ) {
                a.foe = h.id
                ask(a, Ask.STUCK)
                pilot(a, "${a.call}, перед нами ${h.code}, не разъехаться.")
                if (face) {
                    note("${a.code} и ${h.code} упёрлись лбами на рулёжке.", -2)
                    clip(
                        "${a.code} и ${h.code} не разъехались",
                        "Встречные борты на одной рулёжке. Одного надо было придержать или пустить другим путём.",
                        a.id,
                        h.id,
                    )
                }
            }
        } else if (a.ask != Ask.STUCK) a.jam = 0.0
        if (a.ask == Ask.STUCK && head == null) {
            a.ask = Ask.NONE
            a.jam = 0.0
        }
    }

    private fun goalOf2(a: Plane): V? =
        if (a.st == St.TAXI_IN) a.stand?.lane else a.nodes.lastOrNull()?.second

    fun movePlan(id: Int, d: Int) {
        val i = plan.indexOf(id)
        val j = i + d
        if (i >= 0 && j in plan.indices) {
            plan[i] = plan[j]
            plan[j] = id
        }
    }

    /** Утверждения для сдачи смены: текст и правда ли это. */
    fun facts(): List<Pair<String, Boolean>> {
        val fin = planes.count { it.st == St.FINAL || it.st == St.HOLD || it.st == St.AWAY }
        val r = ArrayList<Pair<String, Boolean>>()
        val other =
            airport.build((variant + 1) % airport.variants).let { it.runways[it.landing].id }
        r +=
            if (rnd.nextBoolean() || other == rwLand.id) "Посадка на полосу ${rwLand.id}" to true
            else "Посадка на полосу $other" to false
        r +=
            (if (rnd.nextBoolean()) fin else fin + 1).let {
                "Бортов на подходе: $it" to (it == fin)
            }
        val fake = stands.filter { it !== shut }.random(rnd)
        r +=
            if (shut != null && rnd.nextDouble() < 0.6) "Стоянка ${shut.id} закрыта" to true
            else "Стоянка ${fake.id} закрыта" to false
        val w = if (rnd.nextBoolean()) wx else Wx.values().random(rnd)
        r += "Погода: ${w.ru}" to (w == wx)
        val go = planes.count { it.st == St.TAXI_OUT || it.st == St.LINEUP || it.st == St.PUSH }
        r += (if (rnd.nextBoolean()) go else go + 1).let { "На вылет рулят: $it" to (it == go) }
        // Память подсказывает: неправды в списке меньше.
        repeat(mods.memory) { r.firstOrNull { !it.second }?.let { r.remove(it) } }
        return r.shuffled(rnd)
    }

    // ---------- Заготовки для коротких задач ----------
    private fun pass(type: String): Plane {
        if (type in listOf("C172", "BE20") || Fleet.airlines.none { type in it.types })
            return Plane(
                nextId++,
                (Fleet.special + Fleet.retro).first { type in it.types },
                rnd.nextInt(100, 999),
                Fleet.types.getValue(type),
            )
        while (true) {
            val a = make { it.code == type }
            if (!a.airline.cargo) return a
        }
    }

    fun putFinal(type: String, eta: Double, stand: Boolean = true): Plane {
        val a = pass(type)
        a.eta = eta
        a.fld = field
        a.rw = field.landing
        planes += a
        placeFinal(a)
        ask(a, Ask.LAND)
        if (stand) a.stand = bestStand(a)
        return a
    }

    fun putStand(type: String, ready: Double): Plane {
        val a = pass(type)
        val s = stands.first { fits(a, it) && free(it) }
        a.fld = field
        a.st = St.STAND
        a.stand = s
        a.p = s.p
        a.hdg = s.nose
        a.serviceT = 30.0
        a.doneAt = time + ready
        a.fuelled = true
        planes += a
        return a
    }

    fun putHold(type: String, slot: Double = 0.0): Plane {
        val a = pass(type)
        a.fld = field
        a.st = St.TAXI_OUT
        val from = field.edges.last { it.b == field.hold }.a
        a.treated = 1e9
        follow(a, field.edges.filter { it.a == from && it.b == field.hold }, listOf(from), null)
        a.s = a.len.last() - 2
        place(a)
        if (slot > 0) a.slotTo = slot
        planes += a
        plan += a.id
        return a
    }

    /** Прерванный взлёт: по полосе назад, к месту ожидания. */
    internal fun abort(a: Plane) {
        a.st = St.TAXI_OUT
        a.gnd = false
        a.halt = false
        a.spd = 0.0
        a.nodes = emptyList()
        a.lift = 0.0
        rep.bonus += 0
        setPath(a, listOf(a.p, field.lineup + rwDep.d * 6.0, field.hold))
        a.nodes = listOf(a.len.last() to field.hold)
        a.waiting = true
        a.ghost = time + 70
        after(7.0) { a.waiting = false }
        if (a.id !in plan) plan += a.id
    }

    /** Вылетевший борт возвращается. */
    internal fun comeBack(a: Plane) {
        a.st = St.AWAY
        a.landAt = time
        a.cleared = false
        a.ask = Ask.NONE
    }

    companion object {
        const val SNOWED = "Полоса под снегом"
    }
}
