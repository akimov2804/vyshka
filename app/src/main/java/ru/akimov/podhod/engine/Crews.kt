package ru.akimov.podhod.engine

import kotlin.math.*

/** Особый день: меняет поток и добавляет своё событие. */
enum class Theme(val ru: String, val about: String, val gap: Double, val service: Double = 1.0) {
    NONE("Обычный день", "", 1.0),
    MATCH(
        "День матча",
        "В городе финал, болельщики летят чартерами. Поток плотнее обычного.",
        0.82,
    ),
    DIVERT(
        "Соседи закрыты",
        "Соседний аэропорт закрылся, его борты идут к вам. Прилётов намного больше.",
        0.74,
    ),
    STRIKE(
        "Грузчики не вышли",
        "Багаж носят втрое меньше людей. Борты стоят на перроне дольше, места кончаются.",
        1.1,
        1.65,
    ),
    SHOW(
        "Авиашоу",
        "Пилотажная группа дважды пройдёт над полем. Пока она в воздухе, никто не садится и не взлетает.",
        1.05,
    ),
    NEWYEAR(
        "Новогодняя ночь",
        "Почти пустое небо, салют за забором и один очень опоздавший рейс.",
        1.8,
    ),
    HEART(
        "Сердце на борту",
        "Спасатели везут донорское сердце. От касания до стоянки каждая секунда на счету.",
        1.1,
    ),
    INSPECT(
        "Проверка",
        "За спиной сидит инспектор. Каждая команда, которую нельзя выполнить, идёт к нему в блокнот.",
        1.0,
    );

    companion object {
        /** Не каждый день особый: примерно каждый третий. */
        fun of(day: Int): Theme {
            if (day < 6) return NONE
            val r = kotlin.random.Random(day * 131L + 7)
            return if (r.nextDouble() < 0.36) values().filter { it != NONE }.random(r) else NONE
        }
    }
}

/** Командиры, которых узнаёшь по голосу. */
class Captain(
    val id: String,
    val name: String,
    val habit: String,
    val trait: Char,
    val hello: String,
    val warm: String,
)

object Captains {
    val all =
        listOf(
            Captain(
                "vetrova",
                "Ветрова",
                "Говорит коротко, не ошибается.",
                'c',
                "На связи Ветрова.",
                "Рада слышать вас, вышка.",
            ),
            Captain(
                "budko",
                "Будько",
                "Любит поговорить и занимает эфир.",
                't',
                "Добрый день всем, у нас тут закат, красота необыкновенная.",
                "О, мой любимый диспетчер! Как жена, как дети?",
            ),
            Captain(
                "soln",
                "Солнцев",
                "Всегда торопится.",
                'h',
                "Побыстрее бы, у нас стыковка.",
                "Для вас подожду сколько надо.",
            ),
            Captain(
                "aram",
                "Арамян",
                "Шутит даже в болтанку.",
                'j',
                "Тормоза проверили, двери закрыли, чай остыл.",
                "Вышка, привёз вам абрикосов. Мысленно.",
            ),
            Captain(
                "lind",
                "Линдт",
                "Педант: переспрашивает, зато без ошибок.",
                'c',
                "Прошу подтвердить рабочую полосу.",
                "С вами переспрашивать не приходится.",
            ),
            Captain(
                "orlov",
                "Орлов",
                "Летает тридцать лет, советует как лучше.",
                'c',
                "Помню вашу вышку ещё деревянной.",
                "Молодёжь у вас толковая.",
            ),
            Captain(
                "kim",
                "Ким",
                "Тихий голос, иногда путает цифры.",
                'e',
                "Добрый вечер.",
                "Спасибо, что говорите медленно.",
            ),
            Captain(
                "dara",
                "Дарья Лис",
                "Первый год командиром, волнуется.",
                'e',
                "Мой первый самостоятельный сюда.",
                "С вами уже не страшно.",
            ),
            Captain(
                "grom",
                "Громов",
                "Не любит ждать и ворчит.",
                'h',
                "Долго ещё держать будете?",
                "Ладно, вам можно.",
            ),
            Captain(
                "yus",
                "Юсупов",
                "Просит прогноз и всегда благодарит.",
                't',
                "Как у вас с ветром, коллеги?",
                "Чистого неба вам, коллеги.",
            ),
            Captain(
                "nord",
                "Норд",
                "Северный лётчик, спокоен в любую погоду.",
                'c',
                "У нас минус сорок было, у вас курорт.",
                "Хорошо у вас. Тепло.",
            ),
            Captain(
                "mila",
                "Милана Рой",
                "Возит цветы и рассказывает об этом.",
                'j',
                "На борту четыре тонны роз.",
                "Одну розу оставлю на вышке.",
            ),
        )

    fun get(id: String?) = all.firstOrNull { it.id == id }
}

/** Эфир на английском для иностранных бортов. */
object Eng {
    val foreign = mapOf("ТХИ" to "Turkish", "ЦСН" to "China Southern")
    private val dict =
        listOf(
                "стоянка ([0-9A-ZА-Я]+), прошу разрешение, [А-Яа-я -]+" to
                    "stand $1, request clearance",
                "разрешение, [А-Яа-я -]+, ВПП ([0-9A-ZА-Я]+), ответчик ([0-9 ]+)" to
                    "cleared to destination, runway $1, squawk $2",
                "[А-Я][а-я -]+, ВПП ([0-9A-ZА-Я]+), ответчик ([0-9 ]+)" to
                    "Cleared to destination, runway $1, squawk $2",
                "попутный ветер" to "tailwind",
                "боковой ветер" to "crosswind",
                "гроза у торца" to "thunderstorm at the threshold",
                "слабое сцепление" to "poor friction",
                "полоса закрыта" to "runway closed",
                "сдвиг ветра" to "windshear",
                "Не успеем затормозить" to "Unable to slow down in time",
                "возьмём следующую" to "taking the next one",
                "топлива на один заход, просим без задержки" to "minimum fuel, request no delay",
                "Повторите" to "Say again",
                "прошёл ([А-Я]+)" to "over $1",
                "прошу заход" to "request approach",
                "короткий заход, ВПП ([0-9A-ZА-Я]+)" to "short approach, runway $1",
                "средний заход, ВПП ([0-9A-ZА-Я]+)" to "standard approach, runway $1",
                "длинный заход, ВПП ([0-9A-ZА-Я]+)" to "long approach, runway $1",
                "Короткий заход" to "Short approach",
                "Средний заход" to "Standard approach",
                "Длинный заход" to "Long approach",
                "выполните вираж" to "make a three sixty",
                "Выполняю вираж" to "Making a three sixty",
                "АРСЕН" to "Arsen",
                "БУРЯК" to "Buryak",
                "ВЕЛЕС" to "Veles",
                "ДУБКИ" to "Dubki",
                "прошу предварительный" to "ready for taxi",
                "полностью готов к взлёту" to "ready for departure",
                "Взлетаю" to "Cleared for takeoff",
                "Посадка разрешена" to "Cleared to land",
                "Занимаю исполнительный, жду" to "Lining up and waiting",
                "Занимаю исполнительный, взлёт разрешён" to "Lining up, cleared for takeoff",
                "пересекайте ВПП ([0-9A-ZА-Я]+)" to "cross runway $1",
                "Пересекаю ВПП ([0-9A-ZА-Я]+)" to "Crossing runway $1",
                "работайте с Подходом, ([0-9]+),([0-9]+)" to "contact Approach, $1 decimal $2",
                "([0-9]+),([0-9]+), до свидания" to "$1 decimal $2, good bye",
                "освобождайте без задержки" to "expedite vacating",
                "Без задержки" to "Expediting",
                "снова на прямой" to "on final again",
                "на прямой" to "on final",
                "стоянка ([0-9A-ZА-Я]+), готов к выталкиванию(?: и запуску)?" to
                    "stand $1, ready for pushback",
                "готов к выталкиванию(?: и запуску)?" to "ready for pushback",
                "выталкивание и запуск разрешаю" to "pushback and start-up approved",
                "Выталкивание и запуск разрешены" to "Pushing back and starting up",
                "к рулению готов, прошу предварительный" to "ready for taxi",
                "предварительный разрешаю, ВПП ([0-9A-ZА-Я]+), по ([A-Z0-9, ]+)" to
                    "taxi to holding point, runway $1, via $2",
                "Предварительный, ВПП ([0-9A-ZА-Я]+), по ([A-Z0-9, ]+)" to
                    "Taxiing to holding point, runway $1, via $2",
                "предварительный разрешаю, ВПП ([0-9A-ZА-Я]+)" to
                    "taxi to holding point, runway $1",
                "Предварительный, ВПП ([0-9A-ZА-Я]+)" to "Taxiing to holding point, runway $1",
                "на предварительном, полностью готов к взлёту" to
                    "holding short, ready for departure",
                "исполнительный, взлёт разрешаю, ВПП ([0-9A-ZА-Я]+)" to
                    "line up, runway $1, cleared for takeoff",
                "Исполнительный, взлетаю, ВПП ([0-9A-ZА-Я]+)" to
                    "Lining up, runway $1, cleared for takeoff",
                "взлёт разрешаю, ВПП ([0-9A-ZА-Я]+)" to "runway $1, cleared for takeoff",
                "Взлетаю, ВПП ([0-9A-ZА-Я]+)" to "Runway $1, cleared for takeoff",
                "на прямой, ВПП ([0-9A-ZА-Я]+)" to "established on final, runway $1",
                "буйный пассажир на борту" to "unruly passenger on board",
                "к посадке готов" to "ready to land",
                "больной на борту, прошу посадку без очереди" to
                    "sick passenger on board, request priority landing",
                "отказ двигателя, " to "engine failure, ",
                "проблемы с шасси" to "landing gear problem",
                "отказ гидросистемы" to "hydraulic failure",
                "запах дыма в салоне" to "smoke smell in the cabin",
                "прошу немедленную посадку" to "request immediate landing",
                "МЭЙДЭЙ" to "MAYDAY",
                "ПАН-ПАН" to "PAN-PAN",
                "санитарный рейс, прошу посадку без очереди" to
                    "medical flight, request priority landing",
                "литерный рейс" to "state flight",
                "пожарные у полосы" to "fire trucks at the runway",
                "врач будет у трапа" to "doctor will meet you",
                "реанимобиль на перроне" to "ambulance on the apron",
                "полиция будет у трапа" to "police will meet you",
                "стоянка ([0-9A-ZА-Я]+), готов, прошу буксировку(?: и запуск)?" to
                    "stand $1, ready, request pushback",
                "стоянка ([0-9A-ZА-Я]+), прошу разрешение, пункт назначения [А-Яа-я]+" to
                    "stand $1, request clearance",
                "буксировку и запуск разрешаю" to "pushback approved",
                "отказ двигателя, возвращаемся" to "engine failure, returning",
                "хлопок в двигателе, тяга падает" to "engine surge, losing thrust",
                "пожара нет, освобождаем полосу" to "no fire, vacating runway",
                "[Оо]свобождаем полосу. Показания в норме, повторим взлёт" to
                    "vacating runway, engines normal, will try again",
                "Прекращаю взлёт сам" to "Rejecting take-off",
                "Принял, взлетаем, (.+), вернёмся" to "Copied, taking off, $1, will return",
                "наблюдаю огонь слева, взлёт на ваше усмотрение" to
                    "fire on the left engine, take-off at your discretion",
                "перед полосой ([0-9A-ZА-Я]+), прошу пересечь" to
                    "holding short of runway $1, request crossing",
                "уточните, объявляете бедствие или срочность" to
                    "confirm, are you declaring emergency or urgency",
                "у нас мало топлива" to "we are low on fuel",
                "на борту больной" to "we have a sick passenger",
                "МЭЙДЭЙ, топливо" to "MAYDAY FUEL",
                "запаса на второй заход нет" to "unable to go around",
                "человек без сознания" to "passenger unconscious",
                "просим посадку первыми" to "request landing number one",
                "топлива на один заход" to "fuel for one approach",
                "состояние тяжёлое" to "condition serious",
                "просим посадку без очереди" to "request priority landing",
                "Нет, минимальный остаток, бедствие не объявляем" to
                    "Negative, minimum fuel, not declaring emergency",
                "Нет, состояние стабильное, нужен врач у трапа" to
                    "Negative, condition stable, request doctor at the stand",
                "(?:Полоса|ВПП) ([0-9A-ZА-Я]+), посадка разрешена" to "Runway $1, cleared to land",
                "(?:полоса|ВПП) ([0-9A-ZА-Я]+), посадку разрешаю" to "runway $1, cleared to land",
                "(?:Полоса|ВПП) ([0-9A-ZА-Я]+), взлетаю" to "Runway $1, cleared for takeoff",
                "(?:полоса|ВПП) ([0-9A-ZА-Я]+), разрешаю взлёт" to "runway $1, cleared for takeoff",
                "(?:Полоса|ВПП) ([0-9A-ZА-Я]+), занимаю исполнительный, взлёт разрешён" to
                    "Runway $1, lining up, cleared for takeoff",
                "(?:Полоса|ВПП) ([0-9A-ZА-Я]+), занимаю исполнительный, жду" to
                    "Line up and wait, runway $1",
                "(?:полоса|ВПП) ([0-9A-ZА-Я]+), занимайте исполнительный и ждите" to
                    "runway $1, line up and wait",
                "Стоянка ([0-9A-ZА-Я]+)" to "Taxi to stand $1",
                "стоянка ([0-9A-ZА-Я]+), готов, прошу выталкивание" to
                    "stand $1, ready, request pushback",
                "стоянка ([0-9A-ZА-Я]+)" to "taxi to stand $1",
                "выталкивание разрешаю" to "pushback approved",
                "Выталкиваемся" to "Pushing back",
                "буксировку разрешаю" to "towing approved",
                "Буксируемся" to "Under tow",
                "пересекайте (?:полосу|ВПП) ([0-9A-ZА-Я]+), доложите освобождение" to
                    "cross runway $1, report vacated",
                "Пересекаю (?:полосу|ВПП) ([0-9A-ZА-Я]+), доложу" to "Crossing runway $1, wilco",
                "Полосу ([0-9A-ZА-Я]+) освободил" to "Runway $1 vacated",
                "[А-Яа-я]+-(?:Вышка|Старт)" to "Tower",
                "на прямой, (?:полоса|ВПП) ([0-9A-ZА-Я]+)" to "established on final, runway $1",
                "снова на прямой" to "on final again",
                "на предварительном, к взлёту готов" to "holding short, ready for departure",
                "на предварительном" to "holding short",
                "Полосу освобождаю" to "Runway vacated",
                "Ухожу на второй круг, нет разрешения" to "Going around, no clearance",
                "Ухожу на второй круг, полоса занята" to "Going around, runway occupied",
                "Ухожу на второй круг" to "Going around",
                "уходите на второй круг" to "go around",
                "ветер ([0-9]+), ([0-9]+)" to "wind $1, $2",
                "ветер ([0-9]+) градусов ([0-9]+) метр[а-я]*" to "wind $1 degrees $2 metres",
                "действует информация ([A-Z])" to "information $1 is current",
                "Информацию ([A-Z]) получил" to "Information $1 received",
                "информация ([A-Z])" to "information $1",
                "прошу руление" to "request taxi",
                "рулите по ([A-Z0-9, ]+), до предварительного, (?:полоса|ВПП) ([0-9A-ZА-Я]+)" to
                    "taxi via $1, holding point, runway $2",
                "Рулю по ([A-Z0-9, ]+), до предварительного, (?:полоса|ВПП) ([0-9A-ZА-Я]+)" to
                    "Taxiing via $1, holding point, runway $2",
                "рулите до предварительного, (?:полоса|ВПП) ([0-9A-ZА-Я]+)" to
                    "taxi to holding point, runway $1",
                "Рулю до предварительного, (?:полоса|ВПП) ([0-9A-ZА-Я]+)" to
                    "Taxiing to holding point, runway $1",
                "рулите по ([A-Z0-9, ]+), " to "taxi via $1, ",
                "Рулю по ([A-Z0-9, ]+), " to "Taxiing via $1, ",
                "рулите до ([A-Z][0-9]?), ждите" to "taxi to $1, hold short",
                "До ([A-Z][0-9]?), жду" to "To $1, holding",
                "Стою перед ([A-Z][0-9]?)" to "Holding short of $1",
                "уступите дорогу ([A-Z0-9]+) (слева|справа|впереди)" to "give way to $1",
                "Уступаю ([A-Z0-9]+)" to "Giving way to $1",
                "Пропустил, продолжаю" to "Traffic passed, continuing",
                "[Тт]орможение хорошее" to "braking action good",
                "предыдущий доложил торможение среднее" to "braking action reported medium",
                "предыдущий доложил торможение плохое" to "braking action reported poor",
                "Торможение среднее" to "Braking medium",
                "Торможение плохое" to "Braking poor",
                ", принял" to ", copied",
                "У нас слот" to "We have a slot",
                "ошибка" to "negative",
                "Исправляюсь" to "Correction",
                "прошу запуск" to "request start-up",
                "запуск разрешаю" to "start-up approved",
                "Запускаемся" to "Starting up",
                "работайте с Подходом, ([0-9]+),([0-9]+), до свидания" to
                    "contact Approach, $1 decimal $2, good bye",
                "Работаю с Подходом, ([0-9]+),([0-9]+), до свидания" to
                    "Approach, $1 decimal $2, good bye",
                "работайте (?:со Стартом|с Вышкой), ([0-9]+),([0-9]+)" to
                    "contact Tower, $1 decimal $2",
                "Работаю (?:со Стартом|с Вышкой), ([0-9]+),([0-9]+)" to "Tower, $1 decimal $2",
                "работайте с Рулением, ([0-9]+),([0-9]+)" to "contact Ground, $1 decimal $2",
                "Работаю с Рулением, ([0-9]+),([0-9]+)" to "Ground, $1 decimal $2",
                "[А-Яа-я]+-Руление" to "Ground",
                "полосу освободил" to "runway vacated",
                "разрешение, пункт назначения [А-Яа-я]+, (?:полоса|ВПП) ([0-9A-ZА-Я]+), ответчик ([0-9 ]+)" to
                    "cleared to destination, runway $1, squawk $2",
                "Пункт назначения [А-Яа-я]+, (?:полоса|ВПП) ([0-9A-ZА-Я]+), ответчик ([0-9 ]+)" to
                    "Cleared to destination, runway $1, squawk $2",
                "Буксировка и запуск разрешены" to "Pushing back",
                "оставайтесь на месте, взлёт запрещаю" to "hold position, cancel take-off",
                "Остаюсь на месте" to "Holding",
                "прекратите взлёт, остановитесь немедленно" to "stop immediately, stop immediately",
                "Прекращаю взлёт" to "Stopping",
                "Остановились" to "Stopped",
                "следуйте в зону ожидания" to "enter the hold",
                "В зону ожидания" to "Entering the hold",
                "выходите на прямую" to "proceed to final",
                "Выхожу на прямую" to "Proceeding to final",
                "уменьшите скорость" to "reduce speed",
                "Уменьшаю" to "Reducing speed",
                "держите максимальную скорость" to "keep high speed",
                "Держу максимальную" to "High speed",
                "всё верно" to "affirm",
                "повторите" to "say again",
                "освобождайте через съезд" to "vacate via exit",
                "Съезд ([0-9]+), постараемся" to "Exit $1, we will try",
                "Съезд" to "Exit",
                "Ухожу на запасной" to "Diverting",
                "следуйте на запасной" to "divert to alternate",
                "остановитесь" to "hold position",
                "продолжайте руление" to "continue taxi",
                "после посадки освобождайте полосу без задержки" to
                    "after landing expedite vacating",
                "Освобожу без задержки" to "Will expedite vacating",
                "заходите перед" to "follow number one, you are ahead of",
                "Захожу перед" to "Number one, ahead of",
                "топлива на один заход, просим без задержки" to "minimum fuel, request no delay",
                "После севшего [A-Z0-9]+ занимаю исполнительный, жду, после севшего [A-Z0-9]+" to
                    "Behind the landing traffic, lining up and waiting, behind",
                "после севшего [A-Z0-9]+ занимайте исполнительный и ждите, после севшего [A-Z0-9]+" to
                    "behind the landing traffic, line up and wait, behind",
                "машину облива отправляю" to "de-icing truck is on the way",
                "готов, прошу облив" to "ready, request de-icing",
                "Облив закончен" to "De-icing complete",
                "Ждём облив" to "Waiting for de-icing",
                "стойте, вас оттянет тягач" to "hold position, tug is coming",
                "Жду тягач" to "Waiting for the tug",
                "Ждём тягач" to "Waiting for the tug",
                "тягач к вам выехал" to "tug is on the way",
                "продолжайте заход, полоса занята, будьте готовы к уходу на второй круг" to
                    "continue approach, runway occupied, be prepared for go-around",
                "Продолжаю заход, жду разрешения" to "Continuing approach, waiting for clearance",
                "это нам была команда\\?" to "was that for us?",
                "пустой, нужно освободить стоянку ([0-9A-ZА-Я]+). Куда перегнать\\?" to
                    "empty, need to vacate stand $1. Where to?",
                "перегон на стоянку" to "towing to stand",
                "разрешаю взлёт" to "cleared for takeoff",
                "буксируемся" to "under tow",
                "освобождаем полосу" to "vacating runway",
                "МЭЙДЭЙ" to "MAYDAY",
                "ПАН-ПАН" to "PAN PAN",
            )
            .plus(
                Nato.pairs
                    .flatMap { (r, e) ->
                        listOf(
                            "освобождение по $r разрешаю" to "vacate via $e",
                            "Освобождение по $r" to "Vacating via $e",
                            "По $r, постараемся" to "Via $e, we will try",
                            "По $r" to "Via $e",
                            "Не успеваем на $r" to "Unable $e",
                            "идём до следующей" to "taking the next one",
                        )
                    }
                    .distinct()
            )
            .map { Regex(it.first) to it.second }

    fun tr(code: String, s: String): String {
        val n = foreign[code] ?: return s
        var r = s.replace("Туркиш", n).replace("Чайна Саузерн", n)
        for ((k, v) in dict) r = k.replace(r, v)
        return r
    }
}

/** То, что появилось в пятой версии: позиции, огни, командиры, особые дни. */
class Crews(private val s: Sim, private val set: Setup) {
    private val time
        get() = s.time

    private fun chance(p: Double) = s.rnd.nextDouble() < p

    private fun once(r: Rule, a: Double, b: Double) =
        if (s.has(r) && !set.quiet) s.length.coerceAtMost(420.0) * s.rnd.nextDouble(a, b) else 1e12

    private var twinAt = once(Rule.TWIN, 0.1, 0.3)
    private var circuitAt = once(Rule.CIRCUIT, 0.08, 0.25)
    private var worksAt = once(Rule.WORKS, 0.3, 0.5)
    private var lampAt = if (s.night) once(Rule.LAMPS, 0.1, 0.3) else 1e12
    private var hangarAt = once(Rule.HANGAR, 0.12, 0.35)
    /** Огни линии ожидания: пока горят, на полосу не выезжают. */
    var bars = s.has(Rule.STOPBAR)
        private set

    private var barsOff = 0.0
    var works: Runway? = null
        private set

    var worksFrom = 1e12
        private set

    var worksTo = 0.0
        private set

    var show = -1.0
        private set

    private val shows =
        ArrayList<Double>().also {
            if (set.theme == Theme.SHOW) {
                it += s.length * 0.3
                it += s.length * 0.62
            }
        }
    private var heartAt = if (set.theme == Theme.HEART) s.length * 0.22 else 1e12
    private var lateAt = if (set.theme == Theme.NEWYEAR) s.length * 0.45 else 1e12
    var faults = 0
    val rel = HashMap<String, Int>()
    private var autoAt = 0.0
    private val still = HashMap<Int, Double>()
    val working
        get() = works != null && time in worksFrom..worksTo

    init {
        if (set.theme != Theme.NONE && !set.quiet)
            s.brief.add(0, "${set.theme.ru}. ${set.theme.about}")
        if (bars && !set.quiet)
            s.brief +=
                "Линией ожидания управляете вы: погасите красные огни, чтобы пустить борт на полосу, и зажгите снова."
        if (lvp && !set.quiet)
            s.brief +=
                "Низкая видимость: рулят не больше трёх бортов сразу, взлёт только если на прямой никого ближе двенадцати секунд."
    }

    val lvp
        get() = s.has(Rule.LVP) && s.wx == Wx.FOG

    fun flip() {
        bars = !bars
        if (!bars) barsOff = time
        s.say(
            Who.INFO,
            "",
            if (bars) "Огни линии ожидания горят." else "Огни линии ожидания погашены.",
        )
    }

    /** Почему нельзя, если дело в новых правилах. */
    fun deny(a: Plane, k: Ask): String? =
        when (k) {
            Ask.TAKEOFF ->
                if (bars && a.st == St.TAXI_OUT) "Горят огни линии ожидания. Погасите их."
                else if (
                    lvp &&
                        s.planes.any {
                            it.st == St.FINAL && it.rwy.group == s.rwDep.group && it.eta < 12
                        }
                )
                    "Низкая видимость: на прямой борт ближе двенадцати секунд."
                else null
            Ask.PUSH ->
                if (
                    lvp &&
                        s.planes.count {
                            it.st == St.TAXI_IN || it.st == St.TAXI_OUT || it.st == St.PUSH
                        } >= 3
                )
                    "Низкая видимость: рулят уже трое."
                else null
            Ask.START ->
                s.planes
                    .firstOrNull {
                        it !== a && it.st != St.STAND && it.lift == 0.0 && behind(a, it.p) < 34
                    }
                    ?.let { "За хвостом ${it.code}. Запускать нельзя." }
            else -> null
        }

    private fun behind(a: Plane, p: V): Double {
        val h = V(sin(Math.toRadians(a.hdg)), -cos(Math.toRadians(a.hdg)))
        val q = p - a.p
        val d = q.len()
        return if (d > 0.1 && q.dot(h) < -d * 0.86) d else 1e9
    }

    /** Струя тяжёлого борта. */
    internal fun blast(a: Plane) {
        if (a.size != Size.H) return
        val v =
            s.planes.firstOrNull {
                it !== a && it.size == Size.S && it.lift == 0.0 && behind(a, it.p) < 80
            } ?: return
        s.rep.bonus -= 4
        s.alert("${v.code}: нас качнуло струёй от ${a.code}!")
        s.note("${a.call} запускал двигатели, а за хвостом стоял малый ${v.call}.")
        v.pauseUntil = time + 8
    }

    fun noTakeoff(a: Plane): String? {
        val r = if (a.st == St.LINEUP) a.rwy else s.rwDep
        return if (working && works!!.group == r.group)
            "На полосе ${r.id} рабочие, ещё ${ceil(worksTo - time).toInt()} с."
        else if (show >= 0) "Над полем пилотажная группа."
        else if (
            s.planes.any {
                it.circuit >= 0 && it.st == St.AWAY && it.lift < 0.35 && it.rwy.group == r.group
            }
        )
            "Над полосой учебный борт."
        else null
    }

    fun noLanding(a: Plane): String? =
        if (a.eta < 3 && working && works!!.group == a.rwy.group) "на полосе рабочие"
        else if (a.eta < 3.5 && show >= 0) "над полем пилотажная группа" else null

    fun state(): String? =
        when {
            s.z.crash != null ->
                s.z.crash!!.let {
                    if (it.stage < 2)
                        "Борт без передней стойки, садится через ${s.plane(it.a.id)?.eta?.toInt() ?: 0} с"
                    else if (it.stage == 2)
                        "Эвакуация: ${it.out} из ${it.people}, огонь ${(it.fire * 100).toInt()} %"
                    else "Нужен осмотр полосы"
                }
            show >= 0 -> "Над полем пилотажная группа"
            working -> "Работы на полосе ${works!!.id}, ещё ${ceil(worksTo - time).toInt()} с"
            works != null && time < worksFrom ->
                "Работы на полосе ${works!!.id} через ${ceil(worksFrom - time).toInt()} с"
            s.v.state() != null -> s.v.state()
            s.w.state() != null -> s.w.state()
            lvp ->
                "Низкая видимость, рулят ${s.planes.count { it.st == St.TAXI_IN || it.st == St.TAXI_OUT || it.st == St.PUSH }} из 3"
            else -> null
        }

    // ---------- Команды ----------
    fun canHurry(a: Plane) =
        s.has(Rule.QUICK) &&
            a.st == St.FINAL &&
            a.eta > 7 &&
            a.eta < 25 &&
            !a.hurry &&
            !a.mute &&
            !a.pass &&
            a.circuit <= 0

    fun hurry(a: Plane) {
        if (canHurry(a))
            s.radio {
                if (canHurry(a))
                    s.order(a, "освобождайте без задержки", "Без задержки", null) { a.hurry = true }
            }
    }

    fun canCont(a: Plane) =
        (s.has(Rule.QUICK) || s.u.shut(a) != null) &&
            !s.tutorial &&
            a.st == St.FINAL &&
            a.ask == Ask.LAND &&
            a.eta < 12 &&
            !a.cont &&
            !a.mute

    fun cont(a: Plane) {
        if (canCont(a))
            s.radio {
                if (canCont(a))
                    s.order(
                        a,
                        "продолжайте заход, полоса занята, будьте готовы к уходу на второй круг",
                        "Продолжаю заход, жду разрешения",
                        null,
                    ) {
                        a.cont = true
                    }
            }
    }

    /** Перемычка, с которой хватит длины для взлёта. */
    fun mid(a: Plane): Exit? {
        if (
            !s.has(Rule.MIDDLE) ||
                a.st != St.TAXI_OUT ||
                a.ask != Ask.NONE ||
                a.size == Size.H ||
                a.mid != null ||
                a.hang ||
                s.field.runways.size > 1
        )
            return null
        return s.field.exits
            .filter { e ->
                e.s in 50.0..s.rwDep.len * (if (a.size == Size.S) 0.52 else 0.36) &&
                    a.nodes.any { it.second == e.join && it.first > a.s + 14 }
            }
            .minByOrNull { it.s }
    }

    fun goMid(a: Plane) {
        val e = mid(a) ?: return
        s.radio {
            if (mid(a) === e)
                s.order(
                    a,
                    "взлёт от перемычки, до конца ${((s.rwDep.len - e.s) * 6).toInt()} метров",
                    "От перемычки, длины хватает",
                    null,
                ) {
                    s.viaMid(a, e)
                }
        }
    }

    // ---------- Командиры ----------
    internal fun board(a: Plane) {
        if (s.has(Rule.CAPTAIN) && !s.airport.retro && a.airline.code != "РА" && chance(0.35))
            Captains.all
                .filter { c -> s.planes.none { it.cap == c } }
                .randomOrNull(s.rnd)
                ?.let { a.cap = it }
    }

    internal fun greet(a: Plane) {
        val c = a.cap ?: return
        val r = set.rel[c.id] ?: 0
        s.after(1.0) {
            s.say(
                Who.PILOT,
                a.call,
                "${c.name}: " + s.airport.speak(if (r >= 3) c.warm else s.w.recall(c) ?: c.hello),
            )
        }
        if (c.trait == 't') s.talk(1.0)
    }

    internal fun trust(a: Plane) = (set.rel[a.cap?.id ?: ""] ?: 0) >= 3

    internal fun feel(a: Plane, d: Int) {
        a.cap?.let { rel[it.id] = (rel[it.id] ?: 0) + d }
    }

    // ---------- Чужая позиция ----------
    fun canTakeoff(a: Plane): Boolean =
        s.wakeLeft(a) == 0 &&
            !s.busy(s.field.dep, a) &&
            time >= s.closedUntil &&
            s.x.noTakeoff(a) == null &&
            noTakeoff(a) == null &&
            s.v.noTakeoff(a) == null &&
            s.planes.none {
                it.st == St.FINAL &&
                    it.rwy.group == s.rwDep.group &&
                    it.eta < (if (lvp) 12.0 else 9.5)
            }

    /**
     * Борты, которые ведёт не игрок: в режиме «Руление» это полоса, в спокойном — всё, до чего не
     * дошли руки.
     */
    private fun auto() {
        if (time < autoAt || s.v.deaf && !set.calm) return
        autoAt = time + 0.8
        val lag = if (set.calm) 9.0 else 1.0
        // Машины и разворот полосы — забота того, кто ведёт полосу.
        s.cars
            .firstOrNull {
                !it.on &&
                    time - it.askAt > max(lag, 4.0) &&
                    s.planes.none { p ->
                        p.st == St.FINAL && p.rwy.group == it.rw.group && p.eta < 15
                    }
            }
            ?.let {
                if (s.clearOf(it.rw)) {
                    s.allow(it)
                    return
                }
            }
        if (s.windTurned && !s.windDone) {
            s.turnField()
            return
        }
        if (set.calm) {
            s.x.acts().firstOrNull()?.let {
                it.go()
                return
            }
            s.x.haz
                .firstOrNull { !it.handled && time - it.born > 1.5 }
                ?.let {
                    s.x.tap(it.id)
                    return
                }
            s.x.helis
                .firstOrNull {
                    it.asks &&
                        time - it.askAt > lag &&
                        s.planes.none { p ->
                            p.st == St.FINAL && p.eta < 8 ||
                                p.st == St.TAKEOFF ||
                                p.st == St.ROLLOUT
                        }
                }
                ?.let {
                    s.x.tap(it.id)
                    return
                }
            // Затор, который сам не рассосётся: борт увозит тягач, без шума и штрафов.
            for (a in s.planes) if (
                a.st == St.ROLLOUT || a.st == St.TAXI_IN || a.st == St.TAXI_OUT
            ) {
                if (a.spd > 0.5) still.remove(a.id)
                else if (
                    time - still.getOrPut(a.id) { time } > (if (a.st == St.ROLLOUT) 25 else 80) &&
                        a.ask != Ask.TAKEOFF
                ) {
                    still.remove(a.id)
                    s.haul(a)
                    return
                }
            }
        }
        // Вылет заждался: ближайший прилёт уходит в зону ожидания, чтобы освободить окно.
        val wait =
            s.planes.any { it.ask == Ask.TAKEOFF && time - it.askAt > 28 && s.wakeLeft(it) == 0 }
        if (wait && !s.k.routes)
            s.planes
                .firstOrNull {
                    it.st == St.FINAL &&
                        !it.cleared &&
                        it.trouble == null &&
                        !it.mute &&
                        it.eta in 7.0..22.0 &&
                        it.rwy.group == s.rwDep.group
                }
                ?.let {
                    s.x.toHold(it)
                    return
                }
        if (!s.k.routes)
            if (!wait || s.planes.any { it.st == St.HOLD && time - it.landAt > 70 })
                if (s.planes.count { it.st == St.FINAL } < 2)
                    s.planes
                        .firstOrNull {
                            it.st == St.HOLD &&
                                time - it.landAt > 12 &&
                                !s.v.burning(it) &&
                                !s.v.sky
                        }
                        ?.let {
                            s.x.resume(it)
                            return
                        }
        for (a in s.planes) {
            if (a.ask == Ask.NONE || time < a.silentUntil) continue
            when (a.ask) {
                Ask.LAND ->
                    if (
                        a.eta < (if (set.calm) 6.5 else 13.0) &&
                            s.lead(a) == null &&
                            s.u.shut(a) == null
                    ) {
                        s.act(a)
                        return
                    }
                Ask.TAKEOFF ->
                    if (time - a.askAt > lag && canTakeoff(a) && time >= a.slotFrom) {
                        if (bars && a.st == St.TAXI_OUT) {
                            flip()
                            return
                        }
                        s.act(a)
                        return
                    }
                Ask.CROSS ->
                    if (set.tower) {
                        if (
                            !s.busy(a.rw, a) &&
                                s.planes.none { l ->
                                    l.st == St.FINAL && l.rwy.group == a.rwy.group && l.eta < 9
                                }
                        ) {
                            s.act(a)
                            return
                        }
                    } else if (
                        time - a.askAt > lag &&
                            !s.busy(a.rw, a) &&
                            s.planes.none { l ->
                                l.st == St.FINAL && l.rwy.group == a.rwy.group && l.eta < 9
                            }
                    ) {
                        s.act(a)
                        return
                    }
                Ask.BYE ->
                    if (time - a.askAt > min(lag, 2.0)) {
                        s.act(a)
                        return
                    }
                else ->
                    if (set.calm && time - a.askAt > lag && a.link == null) {
                        val ok =
                            when (a.ask) {
                                Ask.STAND,
                                Ask.MOVE -> s.options(a).isNotEmpty()
                                Ask.PUSH,
                                Ask.HANGAR -> s.tailFree(a) && deny(a, Ask.PUSH) == null
                                Ask.CROSS ->
                                    !s.busy(a.rw, a) &&
                                        s.planes.none { l ->
                                            l.st == St.FINAL &&
                                                l.rwy.group == a.rwy.group &&
                                                l.eta < 9
                                        }
                                Ask.ICE -> s.x.treating() < 2
                                Ask.START -> deny(a, Ask.START) == null
                                else -> true
                            }
                        if (ok) {
                            s.act(a)
                            return
                        }
                    }
            }
        }
        if (
            set.tower &&
                s.has(Rule.STOPBAR) &&
                !bars &&
                time - barsOff > 6 &&
                s.planes.none { it.ask == Ask.TAKEOFF }
        )
            flip()
    }

    // ---------- Шаг ----------
    fun step(dt: Double) {
        val left = s.length - time
        if (set.tower) s.colleague { auto() } else if (set.calm) auto()
        if (time >= twinAt && left > 60)
            s.planes
                .firstOrNull {
                    (it.st == St.FINAL || it.st == St.STAND) &&
                        it.twin == null &&
                        it.airline.code != "РА"
                }
                ?.let { p ->
                    s.twin(p)?.let {
                        twinAt = 1e12
                        s.say(Who.INFO, "", "Внимание, похожие позывные: ${p.call} и ${it.call}.")
                        s.newAlert++
                    }
                }
        if (time >= circuitAt && left > 90) {
            circuitAt = 1e12
            s.spawnType("C172", "Борт")?.let {
                it.circuit = 2
                s.pilot(it, "${it.call}, учебный, прошу два касания с уходом и посадку.")
            }
        }
        if (time >= worksAt && left > 60) {
            worksAt = 1e12
            works = s.field.runways.random(s.rnd)
            worksFrom = time + 25
            worksTo = worksFrom + 26
            s.newAlert++
            s.say(
                Who.INFO,
                "",
                "Аэродромная служба: через 25 секунд занимаем полосу ${works!!.id} на 26 секунд, плановые работы.",
            )
        }
        // На занятую полосу рабочие не выедут: ждут, пока освободится.
        works?.let { w ->
            if (time >= worksFrom && time < worksFrom + dt * 1.5 && !s.clearOf(w)) {
                worksFrom += 1.5
                worksTo += 1.5
            }
        }
        if (works != null && time > worksTo) {
            s.say(Who.INFO, "", "Работы на полосе ${works!!.id} закончены.")
            works = null
        }
        if (time >= lampAt && left > 30) {
            lampAt = time + s.rnd.nextDouble(60.0, 100.0)
            val e = s.field.edges.filter { it.cross < 0 }.random(s.rnd)
            s.x.lamp(e.a + (e.b - e.a) * 0.5)
        }
        if (time >= hangarAt && hangar != null)
            s.planes
                .firstOrNull {
                    it.st == St.STAND &&
                        it.ask == Ask.NONE &&
                        it.doneAt - time < 14 &&
                        !it.ferry &&
                        it.link == null
                }
                ?.let {
                    hangarAt = 1e12
                    it.hang = true
                }
        if (time >= heartAt)
            s.spawnType("BE20", "Спасатель")?.let { a ->
                heartAt = 1e12
                s.pilot(
                    a,
                    "${a.call}, на борту донорское сердце, реанимация ждёт у стоянки. Просим без задержек.",
                )
                s.newAlert++
                Radio.urgent(
                    a,
                    "heart",
                    s,
                    a.eta + 42,
                    "Сердце довезли вовремя. В больнице уже ждала операционная.",
                    9,
                    "Сердце везли слишком долго. Операцию перенесли.",
                    -9,
                )
            } ?: run { if (time > heartAt + 40) heartAt = 1e12 }
        if (time >= lateAt && s.stands.any { x -> s.free(x) && !x.cargo }) {
            lateAt = 1e12
            val a = s.spawn { it.size == Size.M }
            a.once += "newyear"
            s.pilot(
                a,
                "${a.call}, с наступающим! Опоздали на пять часов, на борту сто сорок человек и один Дед Мороз.",
            )
        }
        // Пилотажная группа: предупреждение, потом проход.
        if (show >= 0) {
            show += dt
            if (show > 15) show = -1.0
        } else if (shows.isNotEmpty() && time >= shows[0]) {
            shows.removeAt(0)
            show = 0.0
            s.newAlert++
        } else if (shows.isNotEmpty() && shows[0] - time in 15.0..15.0 + dt)
            s.say(Who.INFO, "", "Пилотажная группа: проход через 15 секунд.")
        // Огни погашены, и у полосы кто-то ждёт: рано или поздно он решит, что это ему.
        if (s.has(Rule.STOPBAR) && !bars && time - barsOff > 9 && !set.calm && !set.tower)
            s.planes
                .firstOrNull { it.st == St.TAXI_OUT && it.ask == Ask.TAKEOFF }
                ?.let {
                    if (chance(0.03 * dt)) {
                        barsOff = time + 20
                        s.pilot(it, "${it.call}, огни погасли, занимаю полосу.")
                        s.note(
                            "${it.call} выехал на полосу без команды: огни линии ожидания остались погашены.",
                            -3,
                        )
                        s.creep(it)
                    }
                }
    }

    internal fun worksNow() {
        works = s.field.runways[0]
        worksFrom = 25.0
        worksTo = 51.0
    }

    /** Инспектор подводит итог. */
    fun end() {
        if (set.theme == Theme.INSPECT) {
            if (faults <= 2) s.note("Инспектор закрыл блокнот: «Замечаний нет».", 6)
            else s.note("Инспектор записал невыполнимых команд: $faults.", -6)
        }
    }

    val hangar: V?
        get() = hangars[s.airport.id]

    companion object {
        val hangars =
            mapOf(
                "oms" to V(126.0, 92.0),
                "kzn" to V(168.0, 172.0),
                "svx" to V(262.0, 82.0),
                "vko" to V(306.0, 540.0),
                "nsk" to V(112.0, 452.0),
                "sev" to V(228.0, 420.0),
                "bkv" to V(153.0, 472.0),
                "dme" to V(155.0, 512.0),
            )
    }
}
