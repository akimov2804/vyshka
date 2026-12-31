package ru.akimov.podhod.engine

import kotlin.math.*

/** Кнопка над картой: общее решение для всей смены, а не для одного борта. */
class Act(val text: String, val hot: Boolean, val go: () -> Unit)

/** То, что видно на поле и чего там быть не должно. */
class Haz(
    val id: Int,
    val kind: String,
    var p: V,
    var v: V,
    val born: Double,
    val rw: Runway? = null,
) {
    var handled = false
    var until = 1e12
    var hit = false
    var car: V? = null
    val title
        get() =
            when (kind) {
                "fod" -> "Предмет"
                "moose" -> "Лось"
                "dog" -> "Собака"
                "man" -> "Человек"
                "lamp" -> "Огни погасли"
                else -> "Дрон"
            }
}

class Heli(val id: Int, val pad: V, val from: V, var askAt: Double) {
    var p = from
    var st = 0
    var t = 0.0
    var hdg = heading(from, pad)
    val num = 200 + (-id) % 700
    /**
     * 0 — ждёт у края, 1 — летит к площадке, 2 — стоит, 3 — просит вылет, 4 — улетает, 5 — исчез.
     */
    val asks
        get() = st == 0 || st == 3

    val lift
        get() = if (st == 2 || st == 3) 0.0 else 0.45
}

/** Стажёр объявляет, что сейчас скажет. Есть пара секунд, чтобы отставить. */
class Intent(val a: Plane, val k: Ask, val at: Double, val wrong: Boolean, val why: String)

class Mate(
    val id: String,
    val name: String,
    val about: String,
    val lag: Double,
    val err: Double,
    val exp: Int,
    val price: Double,
    val lines: List<String>,
)

object Mates {
    val all =
        listOf(
            Mate(
                "timur",
                "Тимур",
                "Спокойный и надёжный, но думает долго.",
                7.0,
                0.02,
                0,
                0.2,
                listOf("Перрон на мне.", "Не торопи, я смотрю.", "Кофе потом."),
            ),
            Mate(
                "lena",
                "Лена",
                "Очень быстрая. Иногда ставит борт не туда.",
                2.0,
                0.16,
                300,
                0.3,
                listOf("Уже сделала.", "Дальше кто?", "Быстро, быстро."),
            ),
            Mate(
                "rustam",
                "Рустам",
                "Быстрый и точный, но дорого стоит.",
                3.2,
                0.03,
                1200,
                0.7,
                listOf("Принял.", "Есть стоянка.", "Под контролем."),
            ),
            Mate(
                "vor",
                "Воронцов",
                "Почти не ошибается. Ворчит, когда вы рискуете.",
                5.0,
                0.0,
                700,
                0.4,
                listOf("Вижу.", "Тише едешь.", "Полоса любит одного."),
            ),
        )

    fun get(id: String?) = all.firstOrNull { it.id == id }

    /** Коллега на Рулении, когда игрок сидит на Старте. */
    val ground = Mate("gnd", "Руление", "", 2.4, 0.0, 0, 0.0, listOf("Принял."))
}

/** Настройки смены, которые не зависят от карьеры: режим, люди, что обязательно случится. */
class Setup(
    val endless: Boolean = false,
    val quiet: Boolean = false,
    val mate: Mate? = null,
    val trainee: Boolean = false,
    val twists: Set<Rule>? = null,
    val force: Set<Rule> = emptySet(),
    val wind: Int? = null,
    val own: Airline? = null,
    val tired: Boolean = false,
    val calm: Boolean = false,
    tower: Boolean = false,
    val english: Boolean = false,
    val theme: Theme = Theme.NONE,
    val rel: Map<String, Int> = emptyMap(),
    val calls: List<String> = emptyList(),
    val deals: Set<String> = emptySet(),
    /** Поток подстраивается под ошибки. */
    val adapt: Boolean = false,
    /** Что осталось с прошлой смены и что помнят командиры. */
    val carry: Carry? = null,
    val memo: Map<String, String> = emptyMap(),
    /** Сильный ветер по вводной инструктора. */
    val blow: Boolean = false,
    /** Прилёты приходят от своего Подхода. */
    val fed: Boolean = false,
    /** Полный порядок вылета: разрешение, буксировка с запуском, руление, исполнительный, взлёт. */
    val full: Boolean = false,
    /** Игрок ведёт только полосу, перрон у коллеги. */
    start: Boolean = false,
    /** Во сколько раз реже обычного идут борты. */
    val thin: Double = 1.0,
    /** Считать риск и прерывать смену на пределе. */
    val risk: Boolean = false,
    /** Места игрока, сумма Seat.bit. */
    val seats: Int = if (tower) Seat.GROUND else if (start) Seat.TOWER else Seat.ALL,
) {
    /** Полосу ведёт коллега. */
    val tower = seats and Seat.TWR.bit == 0
    /** Перрон ведёт коллега. */
    val start = seats and Seat.GND.bit == 0
}

/** Всё, что случается на смене сверх посадок и взлётов. */
class Disruptions(private val s: Sim, private val set: Setup) {
    private val rnd
        get() = s.rnd

    private val time
        get() = s.time

    val haz = ArrayList<Haz>()
    val helis = ArrayList<Heli>()
    private var ids = -1000

    private fun rnd(a: Double, b: Double) = rnd.nextDouble(a, b)

    private fun chance(p: Double) = rnd.nextDouble() < p

    private fun once(r: Rule, a: Double, b: Double) =
        if (s.has(r)) s.length.coerceAtMost(420.0) * rnd(a, b) else 1e12

    private fun say(t: String) = s.say(Who.INFO, "", t)

    // ---------- Что уже запланировано на смену ----------
    private var heliAt = once(Rule.HELI, 0.12, 0.3)
    private var gaAt = once(Rule.LIGHT, 0.05, 0.25)
    private var muteAt = once(Rule.LAMP, 0.15, 0.5)
    private var fuelAt = once(Rule.FUEL, 0.1, 0.35)
    private var brokeAt = once(Rule.BROKE, 0.2, 0.5)
    private var lostAt = once(Rule.LOST, 0.15, 0.4)
    private var ferryAt = once(Rule.FERRY, 0.1, 0.35)
    private var hazAt = once(Rule.FIELD, 0.12, 0.35)
    private var vipAt = once(Rule.VIP, 0.35, 0.55)
    private var failAt = once(Rule.FAIL, 0.25, 0.55)
    private var gustAt = once(Rule.GUST, 0.15, 0.35)
    private var shearAt = once(Rule.SHEAR, 0.2, 0.55)
    private var guestAt =
        if (!s.tutorial && !set.quiet && chance(0.3)) s.length.coerceAtMost(420.0) * rnd(0.2, 0.6)
        else 1e12
    var gustUntil = 0.0
        private set

    val gust
        get() = time < gustUntil

    var shearUntil = 0.0
        private set

    var shearTold = false
        private set

    val shear
        get() = time < shearUntil

    var blindUntil = 0.0
        private set

    val blind
        get() = s.airport.id == "o57" || time < blindUntil || s.airport.retro

    var dark = false
        private set

    private var lampsAt = 1e12
    var vipFrom = 1e12
        private set

    private var vipId = -1
    private var vipBad = false
    val vipSoon
        get() = vipFrom < 1e11

    var grip = 0.6
        private set

    var stormP: V? = null
        private set

    var stormR = 0.0
        private set

    private var stormV = V(0.0, 0.0)
    val intents = ArrayList<Intent>()
    private var traineeAt = 6.0
    val trucks = max(1, (s.density + 2) / 2)
    var pace = 1.0
        private set

    init {
        if (s.wx == Wx.STORM) {
            stormR = 95.0
            val left = chance(0.5)
            stormP = V(if (left) -60.0 else s.field.w + 60, rnd(60.0, 540.0))
            stormV = V(if (left) rnd(1.6, 2.6) else -rnd(1.6, 2.6), rnd(-1.2, 1.2))
        }
        if (s.wx == Wx.RAIN || s.wx == Wx.STORM) grip = 0.5
        if (s.wx == Wx.SNOW) grip = 0.44
        s.repair?.let {
            s.brief +=
                "Закрыта рулёжка ${it.first.ifEmpty { "у перрона" }}, ремонт. Барьеры видно на карте."
        }
        if (s.wx == Wx.STORM)
            s.brief +=
                "Идёт гроза. Под облаком ни сесть, ни взлететь: держите борты в зоне ожидания."
        if (s.has(Rule.ICE) && s.wx == Wx.SNOW)
            s.brief +=
                "Мороз: перед выталкиванием каждый борт обливают. Жидкости хватает на две минуты."
        if (s.has(Rule.TRUCKS)) s.brief += "Заправщиков сегодня: $trucks. Решайте, кому первому."
        if (s.has(Rule.VIP)) s.brief += "Ждём спецрейс. Перед ним небо должно быть пустым."
        if (s.has(Rule.GUST)) s.brief += "Обещают порывы сбоку. Малым бортам в порыв нельзя."
        set.mate?.let { s.brief += "На перроне и рулении сегодня ${it.name}. ${it.about}" }
        if (set.trainee)
            s.brief +=
                "С вами стажёр Аня. Посадки и взлёты объявляет она, вы вовремя говорите «Отставить»."
        if (s.airport.retro) s.brief += "Локатора нет. Сколько осталось до полосы, не подскажут."
    }

    // ---------- Кнопки над картой ----------
    fun acts(): List<Act> {
        val r = ArrayList<Act>(s.u.acts())
        r += s.z.acts()
        r += s.w.acts()
        r += s.v.acts()
        for (i in intents) r +=
            Act(
                "Аня: ${if (i.k == Ask.LAND) "посадка" else "взлёт"} ${i.a.code}, ${i.why}. Отставить!",
                true,
            ) {
                stop(i)
            }
        if (dark && lampsAt > 1e11)
            r +=
                Act("Огни полосы погасли. Включить резерв", true) {
                    lampsAt = time + 5
                    say("Энергетики: переходим на резерв, пять секунд.")
                }
        if (shear && !shearTold)
            r +=
                Act("Сдвиг ветра на прямой. Предупредить борты", true) {
                    shearTold = true
                    s.say(
                        Who.ATC,
                        s.airport.call,
                        "Всем бортам: сдвиг ветра на прямой, будьте готовы уйти",
                    )
                    s.talk(1.2)
                }
        if (grip < 0.36 && s.cars.none { it.plow || it.kind == "Чистка" } && s.has(Rule.GRIP))
            r +=
                Act("Сцепление ${dec(grip)}. Вызвать чистку", grip < 0.32) {
                    s.callCar(false, "Чистка")
                }
        return r
    }

    private fun dec(v: Double) = "%.2f".format(v).replace('.', ',')

    /** Одна строка о том, что сейчас мешает работать. */
    fun state(): String? =
        when {
            dark -> "Огни полосы не горят"
            vipSoon ->
                if (time < vipFrom)
                    "Спецрейс через ${ceil(vipFrom - time).toInt()} с, освободите небо"
                else "Идёт спецрейс"
            gust -> "Порыв сбоку, малым нельзя, ещё ${ceil(gustUntil - time).toInt()} с"
            shear -> if (shearTold) "Сдвиг ветра, борты предупреждены" else "Сдвиг ветра"
            time < blindUntil -> "Локатор не работает"
            s.has(Rule.GRIP) && s.wx != Wx.CLEAR && s.wx != Wx.FOG ->
                "${s.wx.ru.replaceFirstChar { it.uppercase() }}, сцепление ${dec(grip)}"
            else -> null
        }

    // ---------- Запреты ----------
    private fun under(p: V) = stormP?.let { (it - p).len() < stormR } ?: false

    /** Почему этому борту нельзя взлетать прямо сейчас. */
    fun noTakeoff(a: Plane): String? {
        val r = if (a.st == St.LINEUP) a.rwy else s.rwDep
        return when {
            dark && s.night -> "Огни полосы не горят."
            under(r.b) -> "Впереди по взлёту гроза, ждём."
            gust && a.size == Size.S -> "Порыв сбоку, малый борт не удержать."
            slick(a) -> "Сцепление ${dec(grip)}. Ниже 0,3 не взлетают, вызовите чистку."
            iced(a) -> "Защита ${a.code} от льда кончилась. Нужна машина."
            a.fuelWait -> "Борт ещё не заправлен."
            else -> null
        }
    }

    fun iced(a: Plane) = s.has(Rule.ICE) && s.wx == Wx.SNOW && time > a.treated

    /** Ниже 0,3 самолёты с турбинами не летают. Поршневым можно. */
    fun slick(a: Plane) = s.has(Rule.GRIP) && grip < 0.3 && a.type.sprite != "ga"

    /** Почему садящийся уходит, хотя разрешение есть. */
    fun noLanding(a: Plane): String? {
        val r = a.rwy
        if (a.eta < 4 && under(r.a - r.d * 30.0)) return "гроза у торца"
        if (a.eta < 3 && gust && a.size == Size.S) return "боковой ветер"
        if (a.eta < 4 && dark && s.night) return "не вижу огней"
        if (a.eta < 3 && slick(a)) return "слабое сцепление"
        if (a.eta < 3 && shear && a.once.add("shear")) {
            if (!shearTold) {
                s.note("${a.call} попал в сдвиг ветра без предупреждения.", -4)
                return "сдвиг ветра"
            }
            if (!set.quiet && chance(0.25)) {
                s.rep.goAround--
                return "сдвиг ветра"
            }
        }
        return null
    }

    // ---------- Небо: ожидание, порядок, скорость, запасной ----------
    fun canHold(a: Plane) =
        s.has(Rule.HOLD) && a.st == St.FINAL && a.eta > 7 && a.trouble == null && !a.mute

    internal fun toHold(a: Plane) =
        s.radio {
            if (a.st == St.FINAL && !a.cleared)
                s.order(a, "следуйте в зону ожидания", "В зону ожидания", null) {
                    if (a.st == St.FINAL) {
                        a.st = St.HOLD
                        a.app = false
                        a.door = -1
                        a.cleared = false
                        a.ask = Ask.NONE
                        a.landAt = time
                        a.badRw = false
                    }
                }
        }

    fun hold(a: Plane) {
        if (!canHold(a)) return
        s.radio {
            if (canHold(a))
                s.order(a, "следуйте в зону ожидания", "В зону ожидания", null) {
                    if (a.st == St.FINAL) {
                        a.st = St.HOLD
                        a.app = false
                        a.door = -1
                        a.cleared = false
                        a.ask = Ask.NONE
                        a.landAt = time
                        a.badRw = false
                    }
                }
        }
    }

    fun resume(a: Plane) {
        if (s.v.burning(a)) {
            say("${a.code} ещё тяжёлый: топливо вырабатывает ${ceil(a.burn - time).toInt()} с.")
            return
        }
        if (a.st == St.HOLD)
            s.radio {
                if (a.st == St.HOLD)
                    s.order(a, "выходите на прямую", "Выхожу на прямую", null) {
                        if (a.st == St.HOLD) back(a)
                    }
            }
    }

    internal fun back(a: Plane) {
        a.st = St.FINAL
        a.fld = s.field
        a.rw = s.field.landing
        a.rate = base(a)
        val busy = s.planes.filter { it !== a && it.st == St.FINAL }.map { it.eta }
        var e = 15.0
        val fin = s.planes.filter { it !== a && it.st == St.FINAL }
        while (
            busy.any { abs(it - e) < 8 } ||
                fin.any {
                    val d = e - it.eta
                    if (d >= 0) d < s.trail(it.size, a.size) else -d < s.trail(a.size, it.size)
                }
        ) e += 1.0
        a.eta = e
        s.placeFinal(a)
        s.ask(a, Ask.LAND)
    }

    fun canDivert(a: Plane) =
        s.has(Rule.HOLD) && (a.st == St.HOLD || a.st == St.FINAL && a.eta > 7) && a.trouble == null

    fun divert(a: Plane) {
        if (!canDivert(a)) return
        s.radio {
            if (canDivert(a))
                s.order(a, "следуйте на запасной", "Ухожу на запасной", null) {
                    a.st = St.DONE
                    s.w.sent += a
                    s.rep.diverted++
                    s.note("${a.call} отправлен на запасной аэродром.", -4)
                }
        }
    }

    private fun before(a: Plane) =
        s.planes.filter { it !== a && it.st == St.FINAL && it.eta < a.eta }.maxByOrNull { it.eta }

    fun canAhead(a: Plane) =
        s.has(Rule.HOLD) &&
            !a.app &&
            before(a)?.app != true &&
            a.st == St.FINAL &&
            a.eta > 12 &&
            before(a)?.let { it.eta > 9 && !it.cleared } == true

    /** Поменять местами с тем, кто заходит перед ним. */
    fun ahead(a: Plane) {
        if (!canAhead(a)) return
        s.radio {
            val b = before(a)
            if (b != null && canAhead(a))
                s.order(a, "заходите перед ${b.code}", "Захожу перед ${b.code}", null) {
                    s.w.order(a, b)
                    val e = a.eta
                    a.eta = b.eta
                    b.eta = max(e, a.eta + s.trail(a.size, b.size))
                    // Остальные отступают, чтобы никто не оказался в следе.
                    var p: Plane = b
                    for (q in
                        s.planes
                            .filter { it !== a && it !== b && it.st == St.FINAL && it.eta >= e }
                            .sortedBy { it.eta }) {
                        q.eta = max(q.eta, p.eta + max(8.0, s.trail(p.size, q.size)))
                        p = q
                    }
                }
        }
    }

    fun canSpeed(a: Plane) =
        s.has(Rule.SPEED) && !(a.app && a.leg < 0) && a.st == St.FINAL && a.eta > 7 && !a.mute

    fun speed(a: Plane, up: Boolean) {
        if (!canSpeed(a)) return
        s.radio {
            if (canSpeed(a))
                s.order(
                    a,
                    if (up) "держите максимальную скорость" else "уменьшите скорость",
                    if (up) "Держу максимальную" else "Уменьшаю",
                    null,
                ) {
                    a.rate = base(a) * (if (up) 1.35 else 0.7)
                }
        }
    }

    private fun base(a: Plane) = if (a.type.sprite == "ga") 0.8 else 1.0

    /** Прожектор: зелёный — садись, красный — уходи. */
    fun lamp(a: Plane, green: Boolean) {
        if (!a.mute || a.st != St.FINAL) return
        s.say(
            Who.ATC,
            s.airport.call,
            "Прожектор: ${if (green) "зелёный" else "красный"}, ${a.code}",
        )
        if (green) {
            a.cleared = true
            a.ask = Ask.NONE
            say("${a.code} покачал крыльями. Увидел.")
        } else {
            s.around(a, "красный сигнал")
            s.rep.goAround--
        }
    }

    internal fun orbit(a: Plane, dt: Double) {
        val c = V(s.field.w * 0.76, 74.0)
        val w = (time * 0.42 + a.id * 1.9)
        val n = V(c.x + cos(w) * 46, c.y + sin(w) * 40)
        a.p = a.p + (n - a.p) * min(1.0, dt * 1.6)
        a.hdg = Math.toDegrees(atan2(-sin(w) * 46, -cos(w) * 40))
        a.lift = 0.72
        if (time - a.landAt > 45 && time > a.burn && !s.v.sky) s.rep.late += dt * 0.5
    }

    // ---------- Перрон ----------
    fun noTruck(a: Plane) = a.fuelWait

    fun first(a: Plane) {
        a.prio = time
        s.say(Who.ATC, s.airport.call, "Заправку сначала борту ${a.code}")
    }

    fun treating() = s.planes.count { time < a(it) }

    private fun a(p: Plane) = p.iceUntil

    internal fun treat(a: Plane) {
        a.iceUntil = time + (if (a.size == Size.H) 16 else 11)
        s.after(if (a.size == Size.H) 16.0 else 11.0) {
            a.treated = time + 125
            if (a.st == St.STAND) {
                s.ask(a, Ask.PUSH)
                if (a.id !in s.plan) s.plan += a.id
            } else if (a.st == St.TAXI_OUT) s.ask(a, Ask.TAKEOFF)
            s.pilot(a, "Облив закончен, ${a.call}.")
        }
    }

    internal fun tug(a: Plane) {
        s.after(6.0) {
            a.broke = false
            a.waiting = false
            val st =
                if (a.st == St.TAXI_OUT)
                    s.stands
                        .filter { s.fits(a, it) && s.free(it) }
                        .minByOrNull { (it.p - a.p).len() }
                else null
            if (st != null && s.retire(a, st)) say("Тягач ведёт ${a.code} на стоянку ${st.id}.")
            else say("${a.code}: починили на месте, поехали.")
        }
    }

    /** Настроение пассажиров зависит от стоянки. */
    internal fun arrived(a: Plane) {
        val st = a.stand ?: return
        if (s.has(Rule.MOOD) && !a.airline.cargo) {
            if (!st.bridge && s.stands.any { it.bridge && s.fits(a, it) && s.free(it) }) {
                s.rep.mood -= 5
                say("${a.code}: пассажиров везут автобусом, хотя телетрап свободен.")
            } else if (st.bridge) s.rep.mood += 1
        }
        if (a.guest) {
            s.guests += a.type.code
            s.note("${a.call}: на перроне редкий гость, ${a.type.name}.", 3)
        }
    }

    // ---------- Касание предметов ----------
    fun tap(id: Int): Boolean {
        haz.firstOrNull { it.id == id }
            ?.let { h ->
                if (h.handled) return false
                h.handled = true
                when (h.kind) {
                    "lamp" -> {
                        h.car = h.p + V(if (h.p.x < s.field.w / 2) -60.0 else 60.0, 20.0)
                        h.until = time + 9
                        s.note("Электрик заменил огни на рулёжке.", 2)
                    }
                    "drone" -> {
                        s.close(12.0, "Дрон над полем")
                        h.until = time + 11
                        h.v = V(if (h.p.x < s.field.w / 2) -34.0 else 34.0, -8.0)
                        s.note("Дрон заметили с вышки, полёты остановили вовремя.", 4)
                    }
                    "fod" -> {
                        h.car = h.p + V(if (h.p.x < s.field.w / 2) -60.0 else 60.0, 20.0)
                        h.until = time + 9
                        s.close(9.0, "Убирают предмет")
                        s.note("Вы первым заметили предмет на полосе.", 5)
                    }
                    else -> {
                        h.car = h.p + V(if (h.p.x < s.field.w / 2) -70.0 else 70.0, 30.0)
                        h.until = time + 8
                        h.v = V(if (h.v.x > 0) -16.0 else 16.0, 4.0)
                        s.note("${h.title} у полосы: охрану вызвали вовремя.", 4)
                    }
                }
                return true
            }
        s.z.hops
            .firstOrNull { it.id == id }
            ?.let {
                return s.z.tapHop(it)
            }
        helis
            .firstOrNull { it.id == id }
            ?.let {
                return fly(it)
            }
        return false
    }

    private fun fly(h: Heli): Boolean {
        if (!h.asks) return false
        val land = s.planes.filter { it.st == St.FINAL }.minByOrNull { it.eta }
        val roll =
            s.planes.firstOrNull {
                it.st == St.TAKEOFF && it.lift < 0.9 || it.st == St.ROLLOUT && it.spd > 40
            }
        s.say(
            Who.ATC,
            s.airport.call,
            "Вертолёт ${h.num}, ${if (h.st == 0) "посадку на площадку" else "вылет"} разрешаю",
        )
        s.talk(0.8)
        val bad = roll ?: land?.takeIf { it.eta < 6 }
        if (bad != null) {
            s.rep.danger++
            s.alert("Вертолёт ${h.num} прошёл перед ${bad.code}!")
            s.clip(
                "Вертолёт пересёк путь ${bad.code}",
                "Вертолёт летит через полосу. Пускать его можно, когда никто не садится и не разбегается.",
                bad.id,
            )
            if (bad === land) s.around(land!!, "вертолёт впереди")
        } else s.rep.bonus += 1
        h.st++
        h.t = 0.0
        return true
    }

    // ---------- Стажёр ----------
    private fun stop(i: Intent) {
        if (!intents.remove(i)) return
        if (i.wrong) {
            s.rep.caught++
            s.rep.bonus += 2
            s.say(Who.ATC, "Вы", "Аня, отставить: ${i.why}.")
            say("Аня: поняла, спасибо.")
        } else {
            s.rep.bonus -= 1
            say("Аня: а что не так? Всё же свободно.")
        }
        i.a.trainAt = time + if (i.wrong) 7.0 else 4.0
    }

    private fun train() {
        for (i in intents.toList()) if (time >= i.at) {
            intents.remove(i)
            if (i.a.ask == i.k) {
                if (i.wrong) s.note("Аня ошиблась: ${i.why}. Вы не остановили.", -3)
                s.force(i.a, i.k)
            }
        }
        if (time < traineeAt || intents.isNotEmpty()) return
        traineeAt = time + 0.5
        val fin = s.planes.filter { it.st == St.FINAL }.minByOrNull { it.eta }
        if (fin != null && fin.ask == Ask.LAND && fin.eta < 13 && time > fin.trainAt) {
            intents += Intent(fin, Ask.LAND, time + 1.5, false, "полоса свободна")
            return
        }
        val a = s.planes.firstOrNull { it.ask == Ask.TAKEOFF && time > it.trainAt } ?: return
        val e =
            s.planes
                .filter { it.st == St.FINAL && it.rwy.group == s.rwDep.group }
                .minOfOrNull { it.eta } ?: 99.0
        val w = s.wakeLeft(a)
        if (
            s.busy(s.field.dep, a) ||
                noTakeoff(a) != null ||
                s.y.noTakeoff(a) != null ||
                s.v.noTakeoff(a) != null ||
                s.y.deny(a, Ask.TAKEOFF) != null ||
                time < s.closedUntil
        )
            return
        val tight = e < 10.5
        val wake = w > 1
        if ((tight || wake) && !chance(0.12)) return
        intents +=
            Intent(
                a,
                Ask.TAKEOFF,
                time + 3.4,
                tight || wake,
                if (tight) "на прямой борт в ${e.toInt()} с"
                else if (wake) "след ещё $w с" else "всё чисто",
            )
    }

    // ---------- Напарник ----------
    private var mateAt = 3.0

    private fun help(m: Mate) {
        if (time < mateAt) return
        val a =
            s.planes
                .filter {
                    (it.ask in
                        listOf(
                            Ask.PUSH,
                            Ask.STAND,
                            Ask.CROSS,
                            Ask.ICE,
                            Ask.TUG,
                            Ask.STUCK,
                            Ask.MOVE,
                            Ask.START,
                            Ask.TAXI,
                            Ask.HANGAR,
                            Ask.CLEAR,
                        )) &&
                        !(set.start && s.u.mine(it)) &&
                        (set.start || !s.v.deaf) &&
                        time - it.askAt > m.lag * 0.5 &&
                        it.link == null
                }
                .sortedBy { it.askAt }
                .firstOrNull { it2 ->
                    when (it2.ask) {
                        Ask.STAND,
                        Ask.MOVE -> s.options(it2).isNotEmpty()
                        Ask.PUSH,
                        Ask.HANGAR -> s.tailFree(it2) && s.y.deny(it2, Ask.PUSH) == null
                        Ask.START -> s.y.deny(it2, Ask.START) == null
                        Ask.CROSS ->
                            !s.busy(it2.rw, it2) &&
                                s.planes.none { l ->
                                    l.st == St.FINAL && l.rwy.group == it2.rwy.group && l.eta < 8
                                }
                        Ask.ICE -> treating() < 2
                        else -> true
                    }
                } ?: return
        mateAt = time + m.lag * rnd(0.35, 0.7)
        if (chance(m.err) && a.ask == Ask.STAND) {
            s.options(a).randomOrNull(rnd)?.let {
                s.setStand(a, it)
                say("${m.name}: ой, поставила как получилось.")
            }
        } else s.act(a)
        if (m !== Mates.ground && chance(0.1)) say("${m.name}: ${m.lines.random(rnd)}")
    }

    // ---------- Шаг ----------
    fun step(dt: Double) {
        if (set.endless) pace = max(0.42, 1 - time / 620)
        val left = s.length - time
        if (time >= gaAt && left > 60) {
            gaAt = time + rnd(70.0, 110.0)
            s.spawnType("C172", "Борт")?.let { it.rate = 0.8 }
        }
        if (time >= guestAt && left > 60) {
            val t = listOf("A124", "IL76", "BE20").random(rnd)
            val g = s.spawnType(t, null)
            guestAt = if (g == null) time + 20 else 1e12
            g?.let {
                it.guest = true
                say("На подходе редкий гость: ${it.type.name}.")
            }
        }
        if (time >= muteAt)
            s.planes
                .firstOrNull {
                    it.st == St.FINAL && it.ask == Ask.LAND && it.eta > 10 && it.trouble == null
                }
                ?.let {
                    muteAt = 1e12
                    it.mute = true
                    say("${it.code} на вызовы не отвечает. Прожектор наготове.")
                    s.newAlert++
                }
        if (time >= fuelAt && !set.calm)
            s.planes
                .firstOrNull {
                    it.st == St.FINAL && it.fuel == 0.0 && it.trouble == null && it.eta > 12
                }
                ?.let {
                    fuelAt = time + rnd(80.0, 140.0)
                    it.fuel = time + it.eta + rnd(16.0, 30.0)
                    s.pilot(it, "${it.call}, топлива на один заход, просим без задержки.")
                }
        for (a in s.planes) if (a.fuel > 0) {
            if (a.st == St.TAXI_IN || a.st == St.ROLLOUT) a.fuel = 0.0
            else if (time > a.fuel) {
                a.fuel = 0.0
                a.trouble = "fuel"
                s.rep.danger++
                s.alert("${a.code}: МЭЙДЭЙ, МЭЙДЭЙ, МЭЙДЭЙ, топливо на нуле!")
                s.note("${a.call} дождался аварийного остатка топлива.", -5)
                if (a.st != St.FINAL) back(a)
                a.eta = min(a.eta, 14.0)
                a.cleared = true
                a.ask = Ask.NONE
            }
        }
        heli(dt)
        hazards(dt)
        weather(dt)
        apron(dt)
        vip()
        fail()
        if (set.trainee) train()
        if (set.start) s.colleague { help(Mates.ground) } else s.mate?.let { help(it) }
        // Двое сошлись на прямой: задний уходит.
        val f = s.planes.filter { it.st == St.FINAL }.sortedBy { it.eta }
        for (i in 1 until f.size) if (
            f[i].eta - f[i - 1].eta < 2.4 && f[i].eta < 16 && f[i].trouble == null
        ) {
            s.around(f[i], "догнал ${f[i - 1].code}")
            s.note("${f[i].call} догнал ${f[i - 1].call} на прямой.", -3)
            break
        }
    }

    private fun heli(dt: Double) {
        if (time >= heliAt && s.length - time > 50) {
            heliAt = time + rnd(80.0, 120.0)
            if (helis.isEmpty()) {
                val pad = s.airport.pad
                val rx = s.rwLand.a.x
                val from =
                    V(if (pad.x > rx) 14.0 else s.field.w - 14, (pad.y - 60).coerceIn(60.0, 540.0))
                val h = Heli(ids--, pad, from, time)
                helis += h
                say("Вертолёт ${h.num}: прошу посадку на площадку.")
                s.newAlert++
            }
        }
        for (h in helis) {
            h.t += dt
            val out = V(if (h.from.x < h.pad.x) -40.0 else s.field.w + 40, h.from.y)
            val goal =
                when (h.st) {
                    1 -> h.pad
                    4 -> out
                    else -> null
                }
            if (goal != null) {
                val d = goal - h.p
                val l = d.len()
                if (l < 3) {
                    h.st++
                    h.t = 0.0
                    h.askAt = time
                    if (h.st == 2) h.p = h.pad
                } else {
                    h.p = h.p + d * (min(l, 40 * dt) / l)
                    h.hdg = heading(h.p, goal)
                }
            }
            if (h.st == 0) h.p = V(h.from.x, h.from.y + sin(time * 1.3) * 3)
            if (h.st == 2 && h.t > 32) {
                h.st = 3
                h.askAt = time
                say("Вертолёт ${h.num}: готов, прошу вылет.")
            }
        }
        helis.removeAll { it.st >= 5 }
    }

    private fun hazards(dt: Double) {
        if (
            time >= hazAt &&
                s.length - time > 30 &&
                !(set.calm &&
                    s.planes.any {
                        it.st == St.ROLLOUT ||
                            it.st == St.TAKEOFF ||
                            it.st == St.LINEUP ||
                            it.st == St.AWAY ||
                            it.st == St.FINAL && it.eta < 12
                    })
        ) {
            hazAt = time + rnd(65.0, 110.0)
            val r = s.field.runways.random(rnd)
            val at = r.at(r.len * rnd(0.25, 0.75))
            val k =
                listOf("fod", "drone", if (s.airport.polar) "moose" else "dog", "moose", "man")
                    .random(rnd)
            haz +=
                when (k) {
                    "fod" -> Haz(ids--, k, at + V(rnd(-4.0, 4.0), 0.0), V(0.0, 0.0), time, r)
                    "drone" ->
                        Haz(
                            ids--,
                            k,
                            V(if (at.x < s.field.w / 2) s.field.w - 20 else 20.0, at.y),
                            V(if (at.x < s.field.w / 2) -9.0 else 9.0, rnd(-3.0, 3.0)),
                            time,
                        )
                    else -> {
                        val sd = if (at.x < s.field.w / 2) -1 else 1
                        Haz(ids--, k, at + V(sd * 52.0, 0.0), V(-sd * 3.4, 0.6), time, r)
                    }
                }
        }
        for (h in haz) {
            h.p = h.p + h.v * dt
            h.car?.let { c ->
                val d = h.p - c
                if (d.len() > 8) h.car = c + d * (min(1.0, 42 * dt / d.len()))
            }
            if (h.handled) continue
            if (h.kind == "lamp") {
                if (time - h.born > 70) {
                    h.until = time
                    s.note("Погасшие огни на рулёжке никто не заметил.", -2)
                }
                continue
            }
            val near =
                s.planes.firstOrNull {
                    it.lift < 0.35 &&
                        (it.st == St.ROLLOUT || it.st == St.TAKEOFF) &&
                        (it.p - h.p).len() < 15 ||
                        h.kind == "drone" &&
                            it.st in listOf(St.TAKEOFF, St.ROLLOUT, St.AWAY) &&
                            (it.p - h.p).len() < 24
                }
            if (near != null && !h.hit) {
                h.hit = true
                h.handled = true
                h.until = time + 1
                s.rep.danger++
                s.alert(
                    if (h.kind == "fod") "${near.code} наехал на предмет!"
                    else "${near.code} чуть не столкнулся: ${h.title.lowercase()}!"
                )
                s.clip(
                    "${h.title} и ${near.code}",
                    "Это было видно на поле. Коснитесь того, чего там быть не должно, и туда выедут.",
                    near.id,
                )
                s.note("${h.title} на полосе заметили слишком поздно.", -6)
            }
            if (h.kind != "fod" && time - h.born > 44) h.until = time
        }
        haz.removeAll { time >= it.until || it.p.x < -30 || it.p.x > s.field.w + 30 }
    }

    private fun weather(dt: Double) {
        stormP?.let { stormP = it + stormV * dt }
        if (time >= gustAt) {
            gustAt = time + rnd(70.0, 110.0)
            gustUntil = time + rnd(20.0, 30.0)
            say("Метео: порывы сбоку до ${rnd.nextInt(14, 19)} м/с.")
            s.newAlert++
        }
        if (time >= shearAt) {
            shearAt = time + rnd(110.0, 170.0)
            shearUntil = time + 38
            shearTold = false
            s.newAlert++
            say("Экипаж вылетевшего борта сообщил о сдвиге ветра.")
        }
        if (s.wx == Wx.RAIN || s.wx == Wx.STORM) grip = max(0.2, grip - dt * 0.0014)
        if (s.wx == Wx.SNOW) grip = max(0.16, grip - dt * 0.0018)
    }

    /** Что погода готовит дальше: время и чем это кончится. */
    internal fun soon(): List<Pair<Double, String>> {
        val r = ArrayList<Pair<Double, String>>()
        if (gustAt < 1e11) r += gustAt to "порывы сбоку"
        if (gust) r += gustUntil to "порывы стихнут"
        if (shearAt < 1e11) r += shearAt to "возможен сдвиг ветра"
        stormP?.let { p ->
            val q = s.rwLand.a
            fun near(t: Double): Boolean {
                return stormR > (p + stormV * t - q).len()
            }
            val now = near(0.0)
            (1..9)
                .firstOrNull { near(it * 10.0) != now }
                ?.let {
                    r +=
                        (time + it * 10.0) to
                            (if (now) "гроза уйдёт от торца" else "гроза накроет торец")
                }
        }
        if (s.has(Rule.GRIP) && s.wx in listOf(Wx.RAIN, Wx.STORM, Wx.SNOW) && grip > 0.31)
            r +=
                (time + (grip - 0.3) / (if (s.wx == Wx.SNOW) 0.0018 else 0.0014)) to
                    "сцепление упадёт ниже 0,3"
        return r
    }

    internal fun cleaned() {
        grip = min(0.55, grip + 0.24)
    }

    private fun apron(dt: Double) {
        // Заправка: машин меньше, чем бортов, остальные стоят и ждут.
        if (s.has(Rule.TRUCKS)) {
            val need =
                s.planes
                    .filter {
                        it.st == St.STAND && it.ask == Ask.NONE && time < it.doneAt && !it.fuelled
                    }
                    .sortedWith(compareBy({ -it.prio }, { it.doneAt }))
            need.forEachIndexed { i, a ->
                val p = 1 - (a.doneAt - time) / a.serviceT
                if (i < trucks) {
                    a.fuelWait = false
                    if (p > 0.62) a.fuelled = true
                } else {
                    a.fuelWait = true
                    if (p > 0.2) a.doneAt += dt
                }
            }
            for (a in s.planes) if (a.fuelled || a.st != St.STAND) a.fuelWait = false
        }
        for (a in s.planes) {
            val b = a.link?.let { s.plane(it) }
            if (b != null && b.st == St.STAND && a.st == St.STAND && a.linkAt < 0) {
                a.linkFrom = time
                a.linkAt = time + 7 + (b.p - a.p).len() * 0.07
                say("Перрон: ${b.code} на стоянке, ${a.linkN} человек идут к ${a.code}.")
            }
            if (b != null && b.st == St.STAND && a.linkAt > time) continue
            if (a.link != null && (b == null || b.st == St.STAND || b.st == St.DONE)) {
                a.link = null
                if (b?.st == St.STAND) {
                    a.askAt = time
                    if (a.st == St.STAND) {
                        s.rep.mood += 4
                        s.pilot(a, "Пересадка на борту, ${a.call}, готов.")
                    }
                } else s.rep.mood -= 4
            }
        }
        if (time >= brokeAt)
            s.planes
                .firstOrNull {
                    (it.st == St.TAXI_IN || it.st == St.TAXI_OUT) &&
                        it.ask == Ask.NONE &&
                        it.spd > 12 &&
                        it.stops.isEmpty() &&
                        s.field.runways.indices.none { i -> s.onRunway(it, i) } &&
                        it.s < it.len.last() - 40
                }
                ?.let {
                    brokeAt = 1e12
                    it.broke = true
                    s.ask(it, Ask.TUG)
                    s.pilot(it, "${it.call}, отказ управления колесом, стою. Нужен тягач.")
                    s.newAlert++
                }
        if (time >= lostAt)
            for (a in s.planes) if (
                (a.st == St.TAXI_IN || a.st == St.TAXI_OUT) &&
                    a.ask == Ask.NONE &&
                    a.lost == 0.0 &&
                    a.s > 6
            ) {
                val w = s.alts(a)
                if (w.size > 1) {
                    lostAt = time + rnd(90.0, 150.0)
                    a.lost = time
                    s.follow2(a, w.last())
                    s.pilot(
                        a,
                        "${a.call}, сворачиваю на ${w.last().name.substringAfter("→ ").substringBefore(" →")}.",
                    )
                    break
                }
            }
        for (a in s.planes) if (a.lost > 0 && time - a.lost > 13) {
            a.lost = 0.0
            s.rep.bonus -= 3
            s.note("${a.call} свернул не туда, и никто не заметил.")
        }
        if (time >= ferryAt)
            s.planes
                .firstOrNull {
                    it.st == St.STAND &&
                        it.ask == Ask.NONE &&
                        it.doneAt - time < 14 &&
                        it.moveTo == null &&
                        s.stands.any { x -> s.fits(it, x) && s.free(x) }
                }
                ?.let {
                    ferryAt = 1e12
                    it.ferry = true
                }
    }

    fun caught(a: Plane) {
        a.lost = 0.0
        a.waiting = false
        s.rep.caught++
        s.rep.bonus += 2
        s.alts(a).firstOrNull()?.let { w -> s.follow2(a, w) }
        s.pilot(a, "Виноват, возвращаюсь на маршрут, ${a.call}.")
    }

    private fun vip() {
        if (time >= vipAt && s.length - time > 70) {
            vipAt = 1e12
            vipFrom = time + 26
            say(
                "Через 26 секунд литерный рейс. До его посадки никто не садится перед ним и не взлетает."
            )
            s.newAlert++
        }
        if (!vipSoon) return
        if (time >= vipFrom && vipId < 0) {
            val v = s.spawnType("IL96", "Спецборт", true)
            if (v == null) {
                vipFrom = 1e12
                return
            }
            vipId = v.id
            v.trouble = "vip"
            v.eta = 17.0
            v.cleared = true
            v.ask = Ask.NONE
            s.placeFinal(v)
            for (o in s.planes) if (o !== v && o.st == St.FINAL && o.eta > 15) o.eta += 14
        }
        if (vipId >= 0) {
            val v = s.plane(vipId)
            if (v == null || v.st != St.FINAL) {
                val clean = v != null && v.st == St.ROLLOUT && !vipBad
                s.note(
                    if (clean) "Литерный рейс принят без единой помехи."
                    else "Литерному рейсу помешали на прямой.",
                    if (clean) 7 else -7,
                )
                v?.trouble = null
                vipFrom = 1e12
                vipId = -2
            } else if (
                v.eta < 12 &&
                    s.planes.any {
                        it !== v &&
                            (it.st == St.FINAL && it.eta < v.eta ||
                                it.st == St.TAKEOFF && it.lift < 0.3)
                    }
            )
                vipBad = true
        }
    }

    private fun fail() {
        if (time >= failAt) {
            failAt = 1e12
            s.newAlert++
            if (s.night && chance(0.6)) {
                dark = true
                say("Погасли огни полосы!")
            } else {
                blindUntil = time + 42
                say("Обзорный локатор завис. Смотрите в окно, сорок секунд.")
            }
        }
        if (dark && time >= lampsAt) {
            dark = false
            lampsAt = 1e12
            s.note("Огни полосы вернули от резерва.", 3)
        }
    }

    // ---------- Отказ на разбеге и птицы после взлёта ----------
    internal fun onRoll(a: Plane) {
        if (s.events && !s.tutorial && !set.quiet) {
            if (!s.has(Rule.ABORT) && chance(0.045) && "abort" !in s.seenEvents) a.fate = "abort"
            else if (chance(0.045) && "strike" !in s.seenEvents) a.fate = "strike"
        }
    }

    internal fun onRun(a: Plane) {
        val f = a.fate ?: return
        if (f == "abort" && a.spd > 52 && a.lift == 0.0 || f == "strike" && a.lift > 0.25) {
            a.fate = null
            if (s.dialog == null) Radio.all.first { it.id == f }.let { Radio.open(s, it, a) }
        }
    }

    internal fun lamp(p: V) {
        haz += Haz(ids--, "lamp", p, V(0.0, 0.0), time)
    }

    // ---------- Для коротких задач ----------
    fun storm(p: V, v: V, r: Double) {
        stormP = p
        stormV = v
        stormR = r
    }

    fun startShear() {
        shearAt = 1.0
    }

    fun startHeli() {
        heliAt = 1.0
    }

    fun startVip() {
        vipAt = 1.0
    }

    fun startDark() {
        failAt = 1e12
        dark = true
        lampsAt = 1e12
    }

    fun put(kind: String) {
        val r = s.field.runways[0]
        val at = r.at(r.len * 0.6)
        val sd = if (at.x < s.field.w / 2) -1 else 1
        haz += Haz(ids--, kind, at + V(sd * 62.0, 0.0), V(-sd * 3.4, 0.4), 0.0, r)
    }

    /** Расписание неожиданностей выключено: в задаче всё расставлено вручную. */
    private fun mute() {
        heliAt = 1e12
        gaAt = 1e12
        muteAt = 1e12
        fuelAt = 1e12
        brokeAt = 1e12
        lostAt = 1e12
        ferryAt = 1e12
        hazAt = 1e12
        vipAt = 1e12
        failAt = 1e12
        gustAt = 1e12
        shearAt = 1e12
        guestAt = 1e12
    }

    init {
        if (set.quiet) mute()
    }

    companion object {
        val twisty = Rule.values().filter { it.twist }
    }
}
