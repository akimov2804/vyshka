package ru.akimov.podhod.engine

import kotlin.random.Random

enum class Light(val ru: String) {
    DAY("День"),
    NIGHT("Ночь"),
    DUSK("Закат"),
    DAWN("Рассвет"),
}

/** Смена, собранная вручную в редакторе. Хранится строкой, поэтому её можно переслать. */
class Plan(
    var name: String = "Моя смена",
    var airport: String = "oms",
    var density: Int = 3,
    var minutes: Int = 5,
    var light: Light = Light.DAY,
    var wx: Wx? = Wx.CLEAR,
    var wind: Int = 5,
    var events: Boolean = true,
    val rules: MutableSet<Rule> =
        Rule.values().filter { !it.twist && it != Rule.FREQ && it != Rule.STRIPS }.toMutableSet(),
    val twists: MutableSet<Rule> = mutableSetOf(),
) {
    /** Позывные из живого неба, в код смены не входят. */
    var calls: List<String> = emptyList()

    fun code() =
        listOf(
                name.filter { it !in ";,|=\n" },
                airport,
                density,
                minutes,
                light.name,
                wx?.name ?: "-",
                wind,
                if (events) 1 else 0,
                rules.joinToString(",") { it.name },
                twists.joinToString(",") { it.name },
            )
            .joinToString(";")

    /** Код для обмена: та же смена с теми же бортами. */
    fun share(seed: Long): String {
        val x = code().replace("Моя смена", "Смена")
        return "TOWER5:$seed:${x.hashCode()}:$x"
    }

    companion object {
        fun open(s: String?): Pair<Plan, Long>? =
            try {
                val p = s!!.trim().split(":", limit = 4)
                require(
                    p.size == 4 &&
                        (p[0].endsWith("TOWER5") || p[0].endsWith("ВЫШКА5")) &&
                        p[3].hashCode() == p[2].toInt()
                )
                parse(p[3])!! to p[1].toLong()
            } catch (e: Exception) {
                null
            }

        fun parse(s: String): Plan? =
            try {
                val p = s.trim().split(";")
                fun set(x: String) =
                    x.split(",")
                        .mapNotNull { n -> Rule.values().firstOrNull { it.name == n } }
                        .toMutableSet()
                require(
                    p.size == 10 &&
                        (World.airports.any { it.id == p[1] } || p[1] == "own" && World.own != null)
                )
                Plan(
                    p[0].take(24),
                    p[1],
                    p[2].toInt().coerceIn(1, 6),
                    p[3].toInt().coerceIn(2, 15),
                    Light.valueOf(p[4]),
                    if (p[5] == "-") null else Wx.valueOf(p[5]),
                    p[6].toInt().coerceIn(0, 20),
                    p[7] == "1",
                    set(p[8]),
                    set(p[9]),
                )
            } catch (e: Exception) {
                null
            }
    }
}

/** Смена дня: у всех одинаковая, потому что собрана из даты. */
class Daily(val day: Long) {
    private val r = Random(day * 7919)
    val airport = World.airports[(day % World.airports.size).toInt()]
    val density = 2 + r.nextInt(2)
    val light = Light.values().random(r)
    val wx = (if (airport.id == "sev") listOf(Wx.SNOW, Wx.FOG) else Wx.values().toList()).random(r)
    val twists =
        Rule.values()
            .filter {
                it.twist &&
                    (it != Rule.LIGHT && it != Rule.CIRCUIT || !airport.retro) &&
                    (it != Rule.HANGAR || airport.id in Crews.hangars) &&
                    (it != Rule.LAMPS || light == Light.NIGHT)
            }
            .shuffled(r)
            .take(2)
            .toSet()
    val rules = Rule.values().filter { !it.twist && it != Rule.FREQ }.toSet() + twists

    fun sim() =
        Sim(
            airport,
            density,
            240.0,
            day,
            Mods(look = 34.0, extra = true),
            rules = rules,
            weather = wx,
            setup = Setup(twists = twists),
            night = light != Light.DAY,
        )
}

class Task(
    val id: String,
    val name: String,
    val text: String,
    val airport: String,
    val limit: Double,
    val rules: Set<Rule>,
    val twists: Set<Rule>,
    val wx: Wx,
    val light: Light,
    val arounds: Int,
    val put: (Sim) -> Unit,
    val goal: (Sim) -> Boolean,
) {
    fun sim() =
        Sim(
                World.airport(airport),
                2,
                1e6,
                id.hashCode().toLong(),
                Mods(look = 34.0, extra = true),
                events = false,
                variant = 0,
                rules = rules + twists,
                weather = wx,
                setup = Setup(quiet = true, twists = twists, wind = 4),
                night = light == Light.NIGHT,
            )
            .also { put(it) }

    /** 0 — идёт, 1 — решена, −1 — провал. */
    fun check(s: Sim) =
        if (
            s.rep.danger + s.rep.serious > 0 ||
                s.rep.goAround > arounds ||
                s.time > limit ||
                s.rep.stopped
        )
            -1
        else if (goal(s)) 1 else 0

    fun why(s: Sim) =
        if (s.time > limit) "Не хватило времени."
        else if (s.rep.danger + s.rep.serious > 0) "Опасное сближение."
        else "Борт ушёл на второй круг."

    fun stars(s: Sim) = if (s.time < limit * 0.62) 3 else if (s.time < limit * 0.8) 2 else 1
}

object Tasks {
    private val base = setOf(Rule.WAKE)
    val all =
        listOf(
            Task(
                "gap",
                "Окно",
                "Двое на прямой, один ждёт у полосы. Выпустите его между посадками.",
                "kzn",
                58.0,
                base,
                emptySet(),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.putFinal("A320", 12.0)
                    s.putHold("SU95")
                    s.putFinal("B738", 40.0)
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "three",
                "Трое подряд",
                "Три посадки с коротким интервалом. Разведите их по стоянкам, чтобы никто не закрыл выход с полосы.",
                "kzn",
                75.0,
                base,
                emptySet(),
                Wx.CLEAR,
                Light.DUSK,
                0,
                { s ->
                    s.putFinal("AT76", 10.0, false)
                    s.putFinal("A333", 20.0, false)
                    s.putFinal("A321", 32.0, false)
                },
                { s -> s.planes.count { it.st == St.STAND } == 3 },
            ),
            Task(
                "fuel",
                "Последние литры",
                "У второго борта топлива на один заход, и ждать очереди он не может. Пропустите его вперёд.",
                "led",
                62.0,
                base + Rule.HOLD,
                setOf(Rule.FUEL),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.putFinal("A320", 17.0)
                    s.putFinal("SU95", 27.0).fuel = 21.0
                },
                { it.rep.landed == 2 },
            ),
            Task(
                "storm",
                "Облако у торца",
                "Гроза стоит над торцом полосы. Отправьте борты кружить и примите, когда она уйдёт.",
                "kzn",
                105.0,
                base + Rule.HOLD + Rule.STORM,
                emptySet(),
                Wx.STORM,
                Light.DAY,
                0,
                { s ->
                    s.x.storm(V(70.0, 560.0), V(4.2, 1.2), 88.0)
                    s.putFinal("A320", 14.0)
                    s.putFinal("B738", 26.0)
                },
                { it.rep.landed == 2 },
            ),
            Task(
                "lamp",
                "Молчание",
                "Борт на прямой не отвечает. Посадите его прожектором.",
                "sev",
                45.0,
                base,
                setOf(Rule.LAMP),
                Wx.CLEAR,
                Light.NIGHT,
                0,
                { s -> s.putFinal("SU95", 16.0).mute = true },
                { it.rep.landed == 1 },
            ),
            Task(
                "moose",
                "Лось",
                "Кто-то идёт к полосе, а борт уже на прямой.",
                "sev",
                55.0,
                base,
                setOf(Rule.FIELD),
                Wx.SNOW,
                Light.DAY,
                0,
                { s ->
                    s.x.put("moose")
                    s.putFinal("AT76", 24.0)
                },
                { it.rep.landed == 1 && it.x.haz.isEmpty() },
            ),
            Task(
                "ice",
                "Две минуты",
                "Мороз. Облейте борт, выведите его к полосе и успейте в слот, пока держится жидкость.",
                "kzn",
                105.0,
                base + Rule.ICE,
                setOf(Rule.SLOTS).filter { it.twist }.toSet(),
                Wx.SNOW,
                Light.DAY,
                0,
                { s ->
                    s.putStand("SU95", 1.0).let {
                        it.slotFrom = 1.0
                        it.slotTo = 100.0
                    }
                    s.putFinal("A320", 58.0)
                },
                { it.rep.departed == 1 && it.rep.slotLate == 0 && it.rep.landed == 1 },
            ),
            Task(
                "cross",
                "Через полосу",
                "Севшим нужно к дальнему терминалу, а на пересекаемой полосе взлетают. Проведите всех.",
                "svo",
                92.0,
                base,
                emptySet(),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.putHold("A320")
                    for (e in listOf(12.0, 26.0)) s.putFinal("B738", e, false).let { a ->
                        a.stand = s.stands.first { x -> x.p.x < 200 && s.fits(a, x) && s.free(x) }
                    }
                },
                { s -> s.rep.departed == 1 && s.planes.count { it.st == St.STAND } == 2 },
            ),
            Task(
                "shear",
                "Сдвиг",
                "Вылетевший борт сообщил о сдвиге ветра. Предупредите тех, кто садится.",
                "aer",
                60.0,
                base,
                setOf(Rule.SHEAR),
                Wx.CLEAR,
                Light.DAWN,
                1,
                { s ->
                    s.x.startShear()
                    s.putFinal("A320", 14.0)
                    s.putFinal("A321", 28.0)
                },
                { it.rep.landed == 2 },
            ),
            Task(
                "heli",
                "Вертолёт",
                "Вертолёту нужно на площадку через вашу полосу. Найдите ему окно.",
                "kzn",
                60.0,
                base,
                setOf(Rule.HELI),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.x.startHeli()
                    s.putFinal("B738", 10.0)
                    s.putFinal("A320", 38.0)
                },
                { s -> s.rep.landed == 2 && s.x.helis.any { it.st >= 2 } },
            ),
            Task(
                "vip",
                "Спецрейс",
                "Через полминуты важный борт. К его заходу перед ним должно быть пусто.",
                "led",
                95.0,
                base + Rule.HOLD,
                setOf(Rule.VIP),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.x.startVip()
                    s.putFinal("A320", 12.0)
                    s.putFinal("SU95", 38.0)
                },
                { it.rep.landed == 3 },
            ),
            Task(
                "dark",
                "Темнота",
                "Ночь, на прямой двое, и вдруг гаснут огни полосы.",
                "vvo",
                60.0,
                base,
                setOf(Rule.FAIL),
                Wx.CLEAR,
                Light.NIGHT,
                0,
                { s ->
                    s.x.startDark()
                    s.putFinal("B738", 16.0)
                    s.putFinal("A333", 30.0)
                },
                { it.rep.landed == 2 },
            ),
        )
}

/** Вопросы на допуск к новому аэродрому. Первый ответ верный, на экране порядок перемешан. */
class Question(val text: String, val answers: List<String>, val why: String)

object Exam {
    val bank =
        listOf(
            Question(
                "Садящемуся осталось пять секунд. Борт у полосы просит взлёт. Что делаете?",
                listOf("Держу его у полосы", "Выпускаю быстрее", "Разрешаю занять полосу и ждать"),
                "На полосе всегда один. Меньше восьми секунд до касания — никого не выпускаем.",
            ),
            Question(
                "Взлетел тяжёлый борт, следом готов малый. Сколько ждать?",
                listOf("14 секунд", "5 секунд", "Не нужно"),
                "В жизни это две минуты: столько держится вихрь за тяжёлым бортом. Для среднего так же.",
            ),
            Question(
                "Вы сказали «полоса 29», экипаж ответил «полоса 11, посадка разрешена». Ваши слова?",
                listOf("Ошибка, полоса 29", "Верно", "Ничего, он сам разберётся"),
                "Ошибку в ответе исправляют сразу, иначе экипаж так и сделает.",
            ),
            Question(
                "Ветер развернулся на 180 градусов. Что будет, если не сменить полосу?",
                listOf(
                    "Садиться придётся с попутным ветром",
                    "Ничего, это касается только малых",
                    "Закроется перрон",
                ),
                "С попутным ветром растёт пробег и риск выкатиться.",
            ),
            Question(
                "Борт без связи на прямой, полоса свободна. Какой сигнал?",
                listOf("Зелёный прожектор", "Красный прожектор", "Мигнуть огнями перрона"),
                "Зелёный разрешает посадку, красный отправляет на второй круг.",
            ),
            Question(
                "В снег борт облили две с половиной минуты назад, он у полосы. Что дальше?",
                listOf(
                    "Обливать заново",
                    "Выпускать, пока не замёрз",
                    "Вернуть пассажиров в терминал",
                ),
                "Жидкость держит две минуты, потом лёд нарастает снова.",
            ),
            Question(
                "Сцепление на полосе упало до 0,28. На прямой реактивный борт.",
                listOf(
                    "В зону ожидания и чистить полосу",
                    "Сажать, он устойчивый",
                    "Попросить садиться быстрее",
                ),
                "Ниже 0,3 самолётам с турбинами нельзя ни садиться, ни взлетать.",
            ),
            Question(
                "Гроза закрыла торец взлёта. Борт на полосе ждёт команды.",
                listOf(
                    "Ждём, пока облако уйдёт",
                    "Разрешаю взлёт, обойдёт",
                    "Взлёт с другого конца, там садятся",
                ),
                "Под облаком не взлетают и не садятся.",
            ),
            Question(
                "Что значит «после севшего занимайте исполнительный»?",
                listOf(
                    "Выехать, когда названный борт сел и проехал мимо",
                    "Выехать немедленно",
                    "Взлететь сразу после посадки",
                ),
                "Условная команда даёт место, но не взлёт.",
            ),
            Question(
                "Экипаж говорит «сворачиваю на F», а вы давали G. Что делаете?",
                listOf(
                    "Останавливаю и возвращаю на маршрут",
                    "Пусть едет, дорога та же",
                    "Меняю ему стоянку",
                ),
                "На чужой рулёжке он может встретить другого лоб в лоб.",
            ),
            Question(
                "Борт сообщил минимальный остаток топлива. Чего делать нельзя?",
                listOf(
                    "Отправлять в зону ожидания",
                    "Пропускать вперёд",
                    "Готовить стоянку заранее",
                ),
                "Топлива хватает на один заход.",
            ),
            Question(
                "Вертолёт просит пересечь полосу, на прямой борт в четырёх секундах.",
                listOf("Ждите", "Разрешаю", "Быстрее пролетайте"),
                "Меньше шести секунд до касания — вертолёт ждёт.",
            ),
            Question(
                "Двое готовых бортов, у одного слот кончается через 20 секунд.",
                listOf(
                    "Сначала тот, у кого слот",
                    "Сначала тот, кто раньше попросил",
                    "Сначала тяжёлый",
                ),
                "Потерянный слот — потерянное место в небе.",
            ),
            Question(
                "Порыв сбоку. Кому нельзя садиться?",
                listOf("Малым бортам", "Тяжёлым бортам", "Никому"),
                "Лёгкий самолёт сносит, тяжёлый держится.",
            ),
            Question(
                "В дождь самолёт дольше тормозит. Что из этого следует?",
                listOf(
                    "Полоса будет занята дольше",
                    "Садиться надо быстрее",
                    "Нужны стоянки поменьше",
                ),
                "Интервал между посадками придётся увеличить.",
            ),
            Question(
                "Экипаж просит выталкивание, за хвостом проезжает другой борт.",
                listOf("Подождать, пока проедет", "Разрешить, он объедет", "Остановить обоих"),
                "Вытолкнуть можно только на свободную рулёжку.",
            ),
            Question(
                "На полосе что-то лежит. Никто об этом не сообщал.",
                listOf(
                    "Закрыть полосу и отправить осмотр",
                    "Подождать доклада экипажа",
                    "Выпустить следующего, он посмотрит",
                ),
                "Обломок на разбеге может стоить колеса или двигателя.",
            ),
            Question(
                "Чем опасна встреча двух бортов на одной рулёжке?",
                listOf("Самолёт сам назад не ездит", "Они собьют огни", "Ничем, один подвинется"),
                "Одного придётся оттаскивать тягачом.",
            ),
            Question(
                "Когда можно дать «занимайте исполнительный и ждите»?",
                listOf("Когда на прямой никого рядом", "Всегда, это не взлёт", "Только ночью"),
                "Стоящий на полосе борт закрывает её для посадки.",
            ),
            Question(
                "Двое на прямой друг за другом. Когда разрешить посадку второму?",
                listOf(
                    "Когда первый прошёл торец полосы",
                    "Сразу обоим",
                    "Когда первый встанет на стоянку",
                ),
                "До этого второй не может быть уверен, что полоса его.",
            ),
            Question(
                "Борт бежит по полосе после касания. Нужно назвать ему стоянку.",
                listOf("Подождать, пока сойдёт с полосы", "Сказать сразу", "Повторить дважды"),
                "На разбеге, пробеге и ниже двухсот метров экипаж не вызывают. Исключения — посадка, уход на второй круг и угроза.",
            ),
            Question(
                "Экипаж объявил МЭЙДЭЙ. Что первым делом?",
                listOf("Освободить ему полосу", "Расспросить о причине", "Сообщить пассажирам"),
                "Экипаж занят самолётом. Полоса и тишина в эфире важнее вопросов.",
            ),
        )

    fun of(airport: Airport): List<Question> =
        bank.shuffled(Random(airport.id.hashCode() + System.nanoTime())).take(5)
}

/** Короткие разговоры в комнате отдыха, по одному в день. */
object Chats {
    private fun b(w: String, t: String) = Beat(w, t)

    private fun Career.t(d: Int) {
        team = (team + d).coerceIn(0, 100)
    }

    private fun s(id: String, title: String, beats: List<Beat>, vararg r: Reply) =
        Scene("chat_$id", title, 0, { beats }, r.toList())

    val all =
        listOf(
            s(
                "kettle",
                "Чайник",
                listOf(
                    b("Лена", "Кто опять выключил чайник из розетки?"),
                    b("Тимур", "Он гудит на той же ноте, что и частота Руления."),
                ),
                Reply(
                    "Принести новый",
                    listOf(b("Лена", "Ты официально мой любимый сменщик.")),
                    "Коллектив +4, бюджет −0,1 млн",
                ) {
                    it.t(4)
                    it.money = maxOf(0.0, it.money - 0.1)
                },
                Reply(
                    "Послушать, похоже ли",
                    listOf(b("Тимур", "Слышишь? Вот. Я десять минут отвечал чайнику.")),
                    "Усталость −4",
                ) {
                    it.fatigue = maxOf(0, it.fatigue - 4)
                },
            ),
            s(
                "anya",
                "Аня и график",
                listOf(
                    b(
                        "Аня",
                        "Мне поставили первую самостоятельную на пятницу. Я не сплю с понедельника.",
                    )
                ),
                Reply(
                    "Рассказать о своей первой смене",
                    listOf(
                        b(
                            "Аня",
                            "То есть у вас тоже руки дрожали? Почему никто этого не говорит вслух?",
                        )
                    ),
                    "Коллектив +5",
                ) {
                    it.t(5)
                    it.flags += "anya"
                },
                Reply(
                    "Дать разобрать три записи",
                    listOf(b("Аня", "Нашла две ошибки. Одну вашу.")),
                    "Опыт +15",
                ) {
                    it.exp += 15
                    it.flags += "anya"
                },
            ),
            s(
                "chess",
                "Партия",
                listOf(
                    b(
                        "Рустам",
                        "Воронцов оставил доску с недоигранной партией. Ход чёрных уже третий месяц.",
                    )
                ),
                Reply(
                    "Сделать ход",
                    listOf(b("Рустам", "Смело. Теперь он точно придёт.")),
                    "Коллектив +3",
                ) {
                    it.t(3)
                },
                Reply(
                    "Не трогать",
                    listOf(b("Рустам", "И правильно. Пусть стоит.")),
                    "Усталость −3",
                ) {
                    it.fatigue = maxOf(0, it.fatigue - 3)
                },
            ),
            s(
                "fight1",
                "Тишина за пультами",
                listOf(
                    b("Тимур", "Скажи Лене, что я с ней не разговариваю."),
                    b("Лена", "Скажи Тимуру, что я заметила."),
                ),
                Reply(
                    "Спросить, что случилось",
                    listOf(
                        b("Тимур", "Она поставила тяжёлый на малую стоянку. При всех."),
                        b("Лена", "Один раз. В марте."),
                    ),
                    "Коллектив +4, усталость +3",
                ) {
                    it.t(4)
                    it.fatigue = minOf(100, it.fatigue + 3)
                },
                Reply(
                    "Посадить их на разные смены",
                    listOf(b("Лена", "Мудро. Скучно, но мудро.")),
                    "Коллектив −2, руководство +3",
                ) {
                    it.t(-2)
                    it.boss = minOf(100, it.boss + 3)
                },
            ),
            s(
                "fight2",
                "Чья ошибка",
                listOf(
                    b("Рустам", "Борт встал, потому что руление дало занятую дорогу."),
                    b("Тимур", "Дорога была свободна, пока вышка не добавила второго."),
                    b("", "Оба смотрят на вас."),
                ),
                Reply(
                    "«Моя. Я не предупредил»",
                    listOf(b("Рустам", "Тогда и спорить не о чем. Чай?")),
                    "Коллектив +6, руководство −2",
                ) {
                    it.t(6)
                    it.boss = maxOf(0, it.boss - 2)
                },
                Reply(
                    "Включить запись",
                    listOf(b("Тимур", "Ладно. Семь секунд. Семь секунд я думал.")),
                    "Опыт +15, коллектив −2",
                ) {
                    it.exp += 15
                    it.t(-2)
                },
            ),
            s(
                "fight3",
                "Отпуск в июле",
                listOf(
                    b("Лена", "В июле отпуск могут взять двое. Нас четверо."),
                    b("Рустам", "Я уже купил билеты."),
                ),
                Reply(
                    "Уступить свой",
                    listOf(b("Лена", "Запомним. Всерьёз.")),
                    "Коллектив +9, усталость +8",
                ) {
                    it.t(9)
                    it.fatigue = minOf(100, it.fatigue + 8)
                },
                Reply(
                    "Тянуть спички",
                    listOf(b("Рустам", "Билеты сдал. Море подождёт.")),
                    "Коллектив −3",
                ) {
                    it.t(-3)
                },
            ),
            s(
                "cat",
                "Кот на крыше",
                listOf(
                    b(
                        "Тимур",
                        "На козырьке вышки живёт кот. Он встаёт за минуту до каждой посадки.",
                    ),
                    b("Лена", "Он просто слышит двигатели."),
                ),
                Reply(
                    "Назвать его Глиссада",
                    listOf(b("Тимур", "Записал в журнал как внештатного.")),
                    "Коллектив +5",
                ) {
                    it.t(5)
                    it.flags += "cat"
                },
                Reply(
                    "Проверить по секундомеру",
                    listOf(b("Лена", "Пятьдесят восемь секунд. Точнее локатора.")),
                    "Опыт +10",
                ) {
                    it.exp += 10
                    it.flags += "cat"
                },
            ),
            s(
                "pilot",
                "Гость",
                listOf(
                    b(
                        "Ветрова",
                        "Командир Ветрова, рейс на Казань. Хотела посмотреть на того, кто нас сажал в туман.",
                    ),
                    b("Ветрова", "Отсюда самолёты такие маленькие."),
                ),
                Reply(
                    "Показать пульт",
                    listOf(b("Ветрова", "Теперь понимаю, почему вы молчите, когда я болтаю.")),
                    "Коллектив +3, руководство +2",
                ) {
                    it.t(3)
                    it.boss = minOf(100, it.boss + 2)
                },
                Reply(
                    "Спросить, как видно нас",
                    listOf(b("Ветрова", "Никак. Слышно. Этого хватает.")),
                    "Усталость −6",
                ) {
                    it.fatigue = maxOf(0, it.fatigue - 6)
                },
            ),
            s(
                "exam",
                "Билеты",
                listOf(b("Лена", "Гоняю Аню по билетам. Она говорит, ветер у земли не меняется.")),
                Reply(
                    "Рассказать про сдвиг ветра",
                    listOf(b("Аня", "А можно было так объяснить сразу?")),
                    "Опыт +12",
                ) {
                    it.exp += 12
                },
                Reply("Пусть Лена добьёт", listOf(b("Лена", "С удовольствием.")), "Коллектив +2") {
                    it.t(2)
                },
            ),
            s(
                "night",
                "Четыре утра",
                listOf(
                    b("Тимур", "Самое странное время. Уже не вчера, ещё не сегодня."),
                    b("Тимур", "Знаешь, о чём я думаю? О супе."),
                ),
                Reply(
                    "Поделиться бутербродом",
                    listOf(b("Тимур", "Это не суп. Но это дружба.")),
                    "Коллектив +5",
                ) {
                    it.t(5)
                },
                Reply(
                    "Открыть окно",
                    listOf(b("Тимур", "Холодно. Зато проснулся.")),
                    "Усталость −6",
                ) {
                    it.fatigue = maxOf(0, it.fatigue - 6)
                },
            ),
            s(
                "son",
                "Рисунок",
                listOf(b("Рустам", "Сын нарисовал мою работу. Вышка, а вместо меня большое ухо.")),
                Reply(
                    "Повесить у пульта",
                    listOf(b("Рустам", "Он спросит, висит ли. Каждый день.")),
                    "Коллектив +4",
                ) {
                    it.t(4)
                },
                Reply(
                    "Попросить такой же про себя",
                    listOf(b("Рустам", "Тебе он нарисует два уха. Ты начальник смены.")),
                    "Коллектив +3, усталость −2",
                ) {
                    it.t(3)
                    it.fatigue = maxOf(0, it.fatigue - 2)
                },
            ),
            s(
                "boss",
                "Визит Грошева",
                listOf(
                    b("Грошев", "А вы тут, значит, отдыхаете."),
                    b("Лена", "По нормам. Два часа работы, двадцать минут перерыв."),
                ),
                Reply(
                    "Показать приказ о перерывах",
                    listOf(b("Грошев", "Знаю этот приказ. Сам подписывал. Чай есть?")),
                    "Коллектив +3",
                ) {
                    it.t(3)
                },
                Reply(
                    "Предложить ему сесть к пульту",
                    listOf(b("Грошев", "Нет уж. Я смотрел, у меня давление.")),
                    "Руководство +3",
                ) {
                    it.boss = minOf(100, it.boss + 3)
                },
            ),
            s(
                "fog",
                "Туман",
                listOf(
                    b("Аня", "Как вы сажаете, если ничего не видно?"),
                    b("Тимур", "Представляешь поле в голове и двигаешь самолёты там."),
                ),
                Reply(
                    "«Со временем поле остаётся там навсегда»",
                    listOf(b("Аня", "Мне вчера снились стоянки.")),
                    "Коллектив +2, опыт +8",
                ) {
                    it.t(2)
                    it.exp += 8
                },
                Reply(
                    "«Поэтому и важно слушать ответы»",
                    listOf(b("Тимур", "Воронцов так говорил. Слово в слово.")),
                    "Опыт +12",
                ) {
                    it.exp += 12
                },
            ),
            s(
                "radio",
                "Старый приёмник",
                listOf(
                    b("Рустам", "Нашёл в кладовке приёмник семидесятых. Ловит Быково."),
                    b("Лена", "Быково закрыто."),
                ),
                Reply(
                    "Послушать",
                    listOf(b("Рустам", "Помехи. Но какие-то вежливые.")),
                    "Усталость −5",
                ) {
                    it.fatigue = maxOf(0, it.fatigue - 5)
                },
                Reply(
                    "Отдать в музей аэропорта",
                    listOf(b("Лена", "Табличку подпишем: «Служил молча».")),
                    "Руководство +3",
                ) {
                    it.boss = minOf(100, it.boss + 3)
                },
            ),
            s(
                "plan",
                "Отпуск",
                listOf(
                    b("Лена", "Куда поедешь в отпуск?"),
                    b("Тимур", "Туда, где нет самолётов."),
                    b("Лена", "Туда не долететь."),
                ),
                Reply(
                    "«Тогда поездом»",
                    listOf(b("Тимур", "Машинист тоже кого-то слушает по рации. Нет, пешком.")),
                    "Коллектив +3, усталость −3",
                ) {
                    it.t(3)
                    it.fatigue = maxOf(0, it.fatigue - 3)
                },
                Reply(
                    "Обменяться сменами с Тимуром",
                    listOf(b("Тимур", "Правда? Я тебе должен две ночи.")),
                    "Коллектив +7, усталость +6",
                ) {
                    it.t(7)
                    it.fatigue = minOf(100, it.fatigue + 6)
                },
            ),
        )

    fun today(c: Career): Scene? =
        if (c.shifts < 1 || c.chatDay == c.day) null else all[(c.day * 5 + c.shifts) % all.size]
}

/** Разбор серьёзного нарушения. */
class Inquiry(sim: Sim) {
    val clip = sim.rep.clips.lastOrNull()
    val what =
        listOf(
                (clip?.title ?: "Дважды занял полосу перед садящимся") + ", решение было моё" to
                    true,
                "Экипаж не выполнил мою команду" to false,
                "Был отказ связи" to false,
            )
            .shuffled()
    val fix =
        listOf(
                (clip?.lesson ?: "Полосу занимают, когда у садящегося есть запас по времени.") to
                    true,
                "Нужно говорить быстрее." to false,
                "Следить должен помощник, а не я." to false,
            )
            .shuffled()

    fun end(c: Career, honest: Boolean, right: Boolean): String {
        if (!honest) {
            c.boss = maxOf(0, c.boss - 10)
            c.money = maxOf(0.0, c.money - 2.5)
            c.flags += "liar"
            c.day++
            return "Комиссия прослушала запись. Там всё иначе. День отстранения, руководство −10, бюджет −2,5 млн ₽."
        }
        c.flags += "honest"
        return if (right) {
            c.team = minOf(100, c.team + 3)
            c.exp += 15
            "Причина названа верно. Замечание без последствий, коллектив +3, опыт +15."
        } else {
            c.money = maxOf(0.0, c.money - 0.8)
            "Честно, но причину вы не поняли. Назначен тренажёр, бюджет −0,8 млн ₽."
        }
    }
}
