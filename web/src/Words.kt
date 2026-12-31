package ru.akimov.podhod.web

/** The game speaks Russian. In English there are the menu, the buttons and the labels over aircraft; the radio stays Russian. */
var english = false

private val words =
    mapOf(
        "Посадка" to "Land",
        "Стоянка" to "Stand",
        "Вытолкнуть" to "Push back",
        "Пересечь" to "Cross",
        "Взлёт" to "Take off",
        "Растащить" to "Untangle",
        "Облить" to "De-ice",
        "Тягач" to "Tug",
        "Перегон" to "Move",
        "Запуск" to "Start up",
        "Взлёт с ходу" to "Rolling take-off",
        "Предварительный" to "Taxi to holding point",
        "Разрешение" to "Departure clearance",
        "Отменить взлёт" to "Cancel take-off",
        "Прекратить взлёт" to "Stop take-off",
        "Передать" to "Hand over",
        "В ангар" to "To hangar",
        "Садится" to "Landing",
        "На полосу" to "Onto runway",
        "На площадку" to "Onto pad",
        "Вылет" to "Departure",
        "Без связи" to "No radio",
        "Зелёный" to "Green light",
        "Красный" to "Red light",
        "Ближайшая" to "Nearest stand",
        "Исполнительный" to "Line up",
        "После севшего" to "After landing",
        "Прямо" to "Straight",
        "На грунтовую" to "Onto grass",
        "Освободить быстрее" to "Vacate faster",
        "Продолжайте заход" to "Continue",
        "От перемычки" to "From intersection",
        "Просить окно" to "Ask for a gap",
        "На прямую" to "To final",
        "Заправить первым" to "Refuel first",
        "Вперёд соседа" to "Go first",
        "Быстрее" to "Faster",
        "Медленнее" to "Slower",
        "Пусть кружит" to "Hold",
        "Второй круг" to "Go around",
        "На запасной" to "Divert",
        "Ехать" to "Go",
        "Стоп" to "Stop",
        "Омск" to "Omsk",
        "Казань" to "Kazan",
        "Тикси" to "Tiksi",
        "Норильск" to "Norilsk",
        "Санкт-Петербург" to "Saint Petersburg",
        "Екатеринбург" to "Yekaterinburg",
        "Сочи" to "Sochi",
        "Владивосток" to "Vladivostok",
        "Шереметьево" to "Moscow Sheremetyevo",
        "Внуково" to "Moscow Vnukovo",
        "Домодедово" to "Moscow Domodedovo",
        "Быково, 1979" to "Bykovo, 1979",
        "Омск, 1957" to "Omsk, 1957",
        "Отлично" to "Excellent",
        "Хорошо" to "Good",
        "Удовлетворительно" to "Fair",
        "Неудовлетворительно" to "Poor",
        "Смена прервана" to "Shift stopped",
    )
private val starts =
    mapOf("Вытолкнуть " to "Push back ", "Показать " to "Show ", "Пропустить " to "Give way to ", "Граница " to "Limit ", "По " to "Via ", "Через " to "Via ")

private val letters =
    mapOf(
        "Альфа" to "Alfa",
        "Браво" to "Bravo",
        "Чарли" to "Charlie",
        "Дельта" to "Delta",
        "Эхо" to "Echo",
        "Фокстрот" to "Foxtrot",
        "Гольф" to "Golf",
        "Хотэл" to "Hotel",
        "Индия" to "India",
        "Джульетт" to "Juliett",
        "Кило" to "Kilo",
        "Лима" to "Lima",
    )

private fun spelled(s: String) = letters.entries.fold(s) { t, (a, b) -> t.replace(a, b) }

fun tr(s: String): String {
    if (!english) return s
    words[s]?.let { return it }
    for ((a, b) in starts) if (s.startsWith(a)) return b + spelled(s.drop(a.length))
    return s
}

fun say(ru: String, en: String) = if (english) en else ru
