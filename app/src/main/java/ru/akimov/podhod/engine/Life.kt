package ru.akimov.podhod.engine

/** Навыки: одно очко за каждые 250 опыта. */
class Skill(val id: String, val name: String, val about: String)

object Skills {
    val all =
        listOf(
            Skill(
                "mem",
                "Память",
                "Дольше видите ответ экипажа, при сдаче смены меньше неверных строк.",
            ),
            Skill("eye", "Внимание", "Борты на прямой замечаете раньше."),
            Skill("calm", "Спокойствие", "Меньше устаёте за смену."),
            Skill("talk", "Речь", "Команды короче, экипажи реже ошибаются."),
        )
}

/** Допуски на особые условия. Их сдают и потом подтверждают. */
class Qual(val id: String, val name: String, val about: String, val exp: Int, val ask: List<Int>)

object Quals {
    const val DAYS = 20
    val all =
        listOf(
            Qual(
                "night",
                "Ночные полёты",
                "Опыт за ночные смены +20 %",
                250,
                listOf(4, 5, 12, 16, 18),
            ),
            Qual(
                "bad",
                "Сложная погода",
                "Опыт в туман, снег и грозу +20 %",
                600,
                listOf(5, 6, 7, 14, 1),
            ),
            Qual(
                "emerg",
                "Нештатные ситуации",
                "Опыт +10 % в любой смене",
                1200,
                listOf(19, 10, 13, 16, 2),
            ),
        )

    fun of(q: Qual) = q.ask.map { Exam.bank[it] }.shuffled()
}

/** Награды за дело. */
class Award(val id: String, val name: String, val about: String, val ok: (Career, Sim?) -> Boolean)

object Awards {
    val all =
        listOf(
            Award("first", "Первая смена", "Отработать одну смену", { c, _ -> c.shifts >= 1 }),
            Award("ten", "Втянулся", "Отработать десять смен", { c, _ -> c.shifts >= 10 }),
            Award("fifty", "Старожил", "Отработать пятьдесят смен", { c, _ -> c.shifts >= 50 }),
            Award(
                "clean5",
                "Чистые руки",
                "Пять смен подряд без нарушений",
                { c, _ -> c.clean >= 5 },
            ),
            Award(
                "clean15",
                "Ни одной царапины",
                "Пятнадцать смен подряд без нарушений",
                { c, _ -> c.clean >= 15 },
            ),
            Award(
                "hundred",
                "Сто из ста",
                "Закончить смену с итогом 100",
                { _, s -> s != null && !s.setup.calm && s.rep.score >= 100 && s.rep.handled >= 8 },
            ),
            Award("p100", "Сто посадок", "Посадить сто бортов", { c, _ -> c.totalLanded >= 100 }),
            Award(
                "p500",
                "Пятьсот посадок",
                "Посадить пятьсот бортов",
                { c, _ -> c.totalLanded >= 500 },
            ),
            Award(
                "nogo",
                "С первого раза",
                "Смена от десяти бортов без единого второго круга",
                { _, s -> s != null && !s.setup.calm && s.rep.handled >= 10 && s.rep.goAround == 0 },
            ),
            Award(
                "ears",
                "Острый слух",
                "Поймать пять ошибок в ответах за смену",
                { _, s -> s != null && s.rep.caught >= 5 },
            ),
            Award(
                "storm",
                "Сквозь грозу",
                "Чистая смена в грозу",
                { _, s -> s != null && s.wx == Wx.STORM && clean(s) },
            ),
            Award(
                "fog",
                "Вслепую",
                "Чистая смена в тумане",
                { _, s -> s != null && s.wx == Wx.FOG && clean(s) },
            ),
            Award(
                "snow",
                "Дед Мороз",
                "Чистая смена в снегопад",
                { _, s -> s != null && s.wx == Wx.SNOW && clean(s) },
            ),
            Award(
                "night",
                "Сова",
                "Чистая ночная смена",
                { _, s -> s != null && s.night && clean(s) },
            ),
            Award(
                "heart",
                "Успели",
                "Довезти донорское сердце вовремя",
                { _, s -> s != null && s.rep.notes.any { it.startsWith("Сердце довезли") } },
            ),
            Award(
                "inspect",
                "Замечаний нет",
                "Пройти проверку",
                { _, s -> s != null && s.rep.notes.any { "Замечаний нет" in it } },
            ),
            Award(
                "map",
                "Вся страна",
                "Получить допуск ко всем аэродромам",
                { c, _ -> World.airports.all { it.needExp == 0 || it.id in c.exams } },
            ),
            Award(
                "guest",
                "Редкие гости",
                "Встретить все редкие самолёты",
                { c, _ -> c.album.containsAll(listOf("A124", "IL76", "BE20")) },
            ),
            Award(
                "friend",
                "Свой человек",
                "Заслужить доверие трёх командиров",
                { c, _ -> c.rel.values.count { it >= 3 } >= 3 },
            ),
            Award(
                "tasks",
                "Решебник",
                "Решить все короткие задачи",
                { c, _ -> Tasks.all.all { (c.stars[it.id] ?: 0) > 0 } },
            ),
            Award(
                "cases",
                "Следователь",
                "Пройти все разборы",
                { c, _ -> Cases.all.all { (c.stars[it.id] ?: 0) > 0 } },
            ),
            Award("week", "Неделя", "Семь смен дня подряд", { c, _ -> c.streak >= 7 }),
            Award(
                "endless",
                "Сорок бортов",
                "Обслужить сорок бортов на тренажёре",
                { c, _ -> c.endless >= 40 },
            ),
            Award(
                "jack",
                "На все руки",
                "Поработать на каждом рабочем месте",
                { c, _ -> listOf("taxi", "app", "del", "chief").all { (c.posts[it] ?: 0) > 0 } },
            ),
            Award(
                "build",
                "Архитектор",
                "Построить свой аэродром",
                { c, _ -> c.draft.isNotEmpty() },
            ),
        )

    private fun clean(s: Sim) =
        !s.setup.calm && s.rep.danger + s.rep.serious == 0 && !s.rep.stopped && s.rep.handled >= 6

    fun check(c: Career, s: Sim?): List<Award> =
        all.filter { it.id !in c.awards && it.ok(c, s) }.onEach { c.awards += it.id }
}

/**
 * Договор с авиакомпанией: её рейсов больше, платят за каждую чистую смену, а за срывы разрывают.
 */
object Deals {
    fun pay(a: Airline) = 0.3 + (a.code.hashCode() and 3) * 0.1

    fun offers() = Fleet.airlines.filter { !it.cargo }.distinctBy { it.code }

    fun settle(c: Career, s: Sim): String {
        val out = ArrayList<String>()
        for (code in c.deals.keys.toList()) {
            val a = Fleet.airlines.firstOrNull { it.code == code } ?: continue
            if (s.rep.score >= 72 && !s.rep.stopped) {
                c.money = ((c.money + pay(a)) * 10).toInt() / 10.0
                out += "«${a.call}» заплатила ${"%.1f".format(pay(a)).replace('.', ',')} млн ₽."
            } else {
                val n = (c.deals[code] ?: 0) + 1
                if (n >= 3) {
                    c.deals.remove(code)
                    out += "«${a.call}» разорвала договор: третья плохая смена."
                } else {
                    c.deals[code] = n
                    out += "«${a.call}» недовольна, предупреждение $n из 3."
                }
            }
        }
        return out.joinToString(" ")
    }
}

/** Письма и заметки, которые приходят после смен. */
object Mail {
    private fun has(s: Sim, x: String) = s.rep.notes.firstOrNull { x in it }

    fun after(c: Career, s: Sim): Pair<String, String>? {
        val r = kotlin.random.Random(c.day * 977L + s.rep.handled)
        val ap = s.airport.name
        val l = ArrayList<Pair<String, String>>()
        if (s.rep.serious > 0)
            l +=
                "Газета «Вечерний город»" to
                    "«Самолёты разошлись в последний момент». Пассажир рейса рассказал, как в иллюминаторе вырос чужой хвост. Аэропорт $ap комментариев не дал."
        if (has(s, "Сердце довезли") != null)
            l +=
                "Письмо из больницы" to
                    "«Операция закончилась в половине пятого. Мальчику одиннадцать лет, он спрашивает, кто управляет самолётами. Мы ответили: вы»."
        if (has(s, "Новогодний рейс") != null)
            l +=
                "Открытка" to
                    "«Мы успели к двум часам ночи. Дед Мороз уснул в автобусе. Спасибо, что не забыли про нас. Рейс, который опоздал на пять часов»."
        if (has(s, "скорая встретила") != null)
            l +=
                "Записка от пассажирки" to
                    "«Муж уже дома и ругается на больничную кашу. Значит, всё хорошо. Спасибо тем, кто освободил нам полосу»."
        if (s.setup.theme == Theme.MATCH)
            l +=
                "Спортивная страница" to
                    "«Болельщики добрались вовремя». Одна строчка про аэропорт, зато на первой полосе. Счёт матча вам никто не сказал."
        if (s.setup.theme == Theme.SHOW)
            l +=
                "Рисунок в конверте" to
                    "Детской рукой: пять самолётов с дымом и маленькая вышка. Подпись: «Там сидит дядя, который всех видит»."
        if (s.wx == Wx.FOG && s.rep.danger == 0)
            l +=
                "Заметка на сайте аэропорта" to
                    "«Туман не помешал: $ap принял ${s.rep.landed} рейсов». Фотография серая целиком, но подписана."
        if (s.rep.mood > 85 && s.rep.handled > 10)
            l +=
                "Письмо пассажира" to
                    "«Летаю двадцать лет и впервые сел раньше расписания. Подозреваю, что это не случайно»."
        if (s.rep.goAround >= 4)
            l +=
                "Жалоба" to
                    "«Мы трижды видели аэропорт с разных сторон. Экскурсия хорошая, но я опоздал на совещание»."
        if (l.isEmpty() && r.nextDouble() < 0.35)
            l +=
                listOf(
                        "Письмо от школьника" to
                            "«Здравствуйте, вышка. Я хочу стать диспетчером. Правда, что нельзя моргать?»",
                        "Объявление" to
                            "«Потерян плюшевый заяц, рейс из Сочи, место 14А. Хозяйке четыре года, она очень ждёт». Внизу дописано: «Нашёлся».",
                        "Записка на пульте" to
                            "«Кто брал мою кружку с вертолётом? Верните, я всё вижу. Тимур»",
                        "Газета «Вечерний город»" to
                            "«Жители новостроек просят перенести полосу». Полоса появилась за сорок лет до новостроек.",
                        "Письмо от Ветровой" to
                            "«Сдала на инструктора. Рассказываю стажёрам, что спокойный голос на вышке — это половина посадки».",
                    )
                    .random(r)
        return l.firstOrNull { x ->
            c.mail.none { it.startsWith(x.first + "|") && it.endsWith(x.second) }
        }
    }
}

/** Разборы: случаи посложнее задач, каждый про одну ошибку. Там же история Лены. */
object Cases {
    private val base = setOf(Rule.WAKE)

    private fun Sim.now(k: String) =
        when (k) {
            "works" -> y.worksNow()
            "heart" ->
                planes
                    .first { it.airline.code == "СПС" }
                    .let {
                        Radio.urgent(
                            it,
                            "heart",
                            this,
                            it.eta + 40,
                            "Сердце довезли вовремя. В больнице уже ждала операционная.",
                            9,
                            "Сердце везли слишком долго.",
                            -9,
                        )
                    }
            else -> {}
        }

    val all =
        listOf(
            Task(
                "c1",
                "Ответил другой",
                "2009 год. Два борта с похожими номерами, и на команду отвечает не тот. Слушайте позывной и жмите «Неверно». Посадите обоих.",
                "kzn",
                80.0,
                base + Rule.READBACK,
                setOf(Rule.TWIN),
                Wx.CLEAR,
                Light.DUSK,
                0,
                { s ->
                    val a = s.putFinal("A320", 22.0)
                    s.twin(a)?.let {
                        it.eta = 42.0
                        it.stand = s.bestStand(it)
                    }
                    s.putHold("SU95")
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "c2",
                "Красная линия",
                "Туман. Экипаж принял погасшие огни за разрешение. Огни у полосы ведёте вы: гасите перед каждым взлётом и зажигайте снова.",
                "kzn",
                125.0,
                base + Rule.STOPBAR + Rule.LVP,
                emptySet(),
                Wx.FOG,
                Light.DAWN,
                0,
                { s ->
                    s.putHold("A320")
                    s.putHold("SU95")
                    s.putFinal("B738", 34.0)
                    s.putFinal("A321", 80.0)
                },
                { it.rep.landed == 2 && it.rep.departed == 2 },
            ),
            Task(
                "c3",
                "Девушка на Сессне",
                "Учебный борт ходит по кругу между рейсами. Он медленный и лёгкий, а за ним уже спешат большие.",
                "kzn",
                135.0,
                base + Rule.HOLD,
                setOf(Rule.CIRCUIT),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.putFinal("C172", 14.0).circuit = 1
                    s.putFinal("A320", 27.0)
                    s.putFinal("B738", 78.0)
                },
                { it.rep.landed == 3 },
            ),
            Task(
                "c4",
                "Двадцать шесть секунд",
                "Рабочие займут полосу по плану. Очередь придётся разложить вокруг этого окна.",
                "sev",
                125.0,
                base + Rule.HOLD,
                setOf(Rule.WORKS),
                Wx.CLEAR,
                Light.DAY,
                0,
                { s ->
                    s.putHold("AT76")
                    s.putFinal("SU95", 17.0)
                    s.putFinal("SU95", 38.0)
                    s.now("works")
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "c5",
                "Гроза и остаток",
                "Облако над торцом, один борт с малым остатком топлива. Кружить он не может, садиться под грозой тоже.",
                "led",
                85.0,
                base + Rule.HOLD + Rule.STORM,
                setOf(Rule.FUEL),
                Wx.STORM,
                Light.DUSK,
                0,
                { s ->
                    val r = s.rwLand
                    s.x.storm(r.a - r.d * 20.0 + V(-60.0, 0.0), V(6.0, 0.0), 58.0)
                    s.putFinal("A320", 16.0)
                    s.putFinal("SU95", 33.0).fuel = 58.0
                },
                { it.rep.landed == 2 },
            ),
            Task(
                "c6",
                "Две тишины",
                "Ночь, и два борта подряд молчат. Прожектор один.",
                "sev",
                70.0,
                base,
                setOf(Rule.LAMP),
                Wx.CLEAR,
                Light.NIGHT,
                0,
                { s ->
                    s.putFinal("SU95", 15.0).mute = true
                    s.putFinal("AT76", 32.0).mute = true
                    s.putHold("SU95")
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "c7",
                "Сердце",
                "Спасатели везут сердце, а полоса забита обычными рейсами. От касания до стоянки у них секунды.",
                "kzn",
                90.0,
                base + Rule.HOLD,
                emptySet(),
                Wx.RAIN,
                Light.NIGHT,
                0,
                { s ->
                    s.putFinal("A333", 12.0)
                    s.putFinal("BE20", 30.0)
                    s.putFinal("A320", 42.0)
                    s.now("heart")
                },
                { s -> s.rep.landed == 3 && s.rep.notes.any { it.startsWith("Сердце довезли") } },
            ),
            Task(
                "c8",
                "Белая ночь",
                "Снег, погасшие огни и лось. Всё сразу.",
                "sev",
                95.0,
                base,
                setOf(Rule.FIELD, Rule.FAIL),
                Wx.SNOW,
                Light.NIGHT,
                0,
                { s ->
                    s.x.startDark()
                    s.x.put("moose")
                    s.putFinal("AT76", 26.0)
                    s.putFinal("SU95", 50.0)
                },
                { it.rep.landed == 2 && it.x.haz.isEmpty() },
            ),
            // По мотивам настоящих происшествий: факты из официальных отчётов.
            Task(
                "r1",
                "«Кончается топливо»",
                "Нью-Йорк, 1990 год. Экипаж больше часа кружил и говорил, что топлива мало, но слова «бедствие» не произнёс, а его никто не переспросил. Самолёт не долетел до полосы. Переспросите и посадите его первым.",
                "kzn",
                80.0,
                base + Rule.HOLD + Rule.PRIO,
                emptySet(),
                Wx.RAIN,
                Light.NIGHT,
                0,
                { s ->
                    s.putFinal("B738", 17.0)
                    val a = s.putFinal("A321", 29.0)
                    s.putFinal("A320", 48.0)
                    s.after(1.0) { s.w.claim(a, true, 2, true) }
                },
                { it.rep.landed == 3 },
            ),
            Task(
                "r2",
                "Планёр на триста человек",
                "Азорские острова, 2001 год. Над океаном вытекло топливо, оба двигателя встали, и лайнер девятнадцать минут планировал до острова. Сели все 306 человек. Второго захода у него нет: освободите полосу к его касанию.",
                "led",
                75.0,
                base + Rule.HOLD,
                emptySet(),
                Wx.CLEAR,
                Light.DAWN,
                0,
                { s ->
                    s.putFinal("A320", 13.0)
                    s.putHold("B738")
                    s.putHold("SU95")
                    val a = s.putFinal("A333", 38.0)
                    a.rate = 1.1
                    a.trouble = "prio"
                    a.deadline = a.eta + 6
                    a.onSafe = { it.note("Планёр сел.", 0) }
                    a.onLate = { it.rep.danger++ }
                    s.pilot(
                        a,
                        "МЭЙДЭЙ, МЭЙДЭЙ, МЭЙДЭЙ, ${a.call}, оба двигателя стоят, планируем к вам.",
                    )
                },
                { it.rep.landed == 2 && it.rep.departed >= 1 },
            ),
            Task(
                "r3",
                "Двое в тумане",
                "Остин, 2023 год. В густом тумане диспетчер выпустил борт перед садящимся: решил, что тот успеет. Самолёты разошлись примерно в пятидесяти метрах. Не гадайте, успеет ли. Выпустите борт, когда места хватит точно.",
                "kzn",
                90.0,
                base + Rule.LVP + Rule.HOLD,
                emptySet(),
                Wx.FOG,
                Light.DAWN,
                0,
                { s ->
                    s.putFinal("B77W", 13.0)
                    s.putHold("B738")
                    s.putFinal("A320", 52.0)
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "r4",
                "Ижма",
                "Коми, 2010 год. На Ту-154 отказало всё электричество: ни связи, ни приборов. Экипаж нашёл заброшенную полосу, которую начальник вертолётной площадки сам много лет держал в порядке. Все 81 человек живы. Уберите с полосы лишнее и покажите борту зелёный.",
                "sev",
                60.0,
                base,
                setOf(Rule.FIELD, Rule.LAMP),
                Wx.CLEAR,
                Light.DAWN,
                0,
                { s ->
                    s.x.put("moose")
                    s.putFinal("T134", 32.0).mute = true
                    s.putHold("AT76")
                },
                { it.rep.landed == 1 && it.x.haz.isEmpty() },
            ),
            // История Лены: открывается сценами после смен.
            Task(
                "l1",
                "Лена: первый час",
                "Лена заболела и просит подменить её на руление. Пятеро на поле, стоянок мало. Никого не держать дольше нужного.",
                "led",
                80.0,
                base,
                emptySet(),
                Wx.CLEAR,
                Light.DAWN,
                0,
                { s ->
                    s.putStand("A320", 1.0)
                    s.putStand("B738", 14.0)
                    s.putFinal("A321", 16.0, false)
                    s.putFinal("SU95", 34.0, false)
                },
                { it.rep.landed == 2 && it.rep.departed == 2 },
            ),
            Task(
                "l2",
                "Лена: тот самый вечер",
                "Вы вместе разбираете запись, из-за которой она ушла с посадки. Два борта в тумане и один на полосе. Сделайте то, чего не успела она.",
                "kzn",
                75.0,
                base + Rule.LINEUP,
                emptySet(),
                Wx.FOG,
                Light.DUSK,
                0,
                { s ->
                    s.putFinal("B738", 15.0)
                    s.putHold("A333")
                    s.putFinal("A320", 48.0)
                },
                { it.rep.landed == 2 && it.rep.departed == 1 },
            ),
            Task(
                "l3",
                "Лена: снова за пультом",
                "Лена ведёт посадку впервые за три года, вы рядом. Гаснут огни, на прямой трое. Помогите ей закончить.",
                "kzn",
                95.0,
                base + Rule.HOLD,
                setOf(Rule.FAIL),
                Wx.CLEAR,
                Light.NIGHT,
                0,
                { s ->
                    s.x.startDark()
                    s.putFinal("A333", 17.0)
                    s.putFinal("SU95", 35.0)
                    s.putFinal("A321", 52.0)
                },
                { it.rep.landed == 3 },
            ),
        )

    fun open(c: Career, t: Task) =
        when {
            t.id[0] == 'r' -> true
            t.id[0] == 'l' -> "case_${t.id}" in c.flags
            else -> {
                val i = all.indexOf(t)
                i < 2 || (c.stars[all[i - 1].id] ?: 0) > 0 || (c.stars[all[i - 2].id] ?: 0) > 0
            }
        }

    /** Чему учит случай, после решения. */
    fun lesson(id: String) =
        mapOf(
            "r1" to
                "После этого случая для топлива ввели отдельные слова: «минимальный остаток» и «бедствие по топливу». Приоритет даёт только второе, поэтому переспрашивают всегда.",
            "r2" to
                "Планирующему борту нельзя сказать «второй круг». Полосу для него освобождают заранее, даже если соседям придётся кружить.",
            "r3" to
                "Комиссия назвала причиной предположение диспетчера, что взлетающий успеет. В тумане проверить это глазами нельзя, поэтому интервал берут с запасом.",
            "r4" to
                "Полосу содержали без приказа и зарплаты, просто потому, что так правильно. Экипаж стал Героями России, смотритель получил медаль.",
            "c1" to
                "Правило после таких случаев: похожие номера в одной смене меняют ещё на земле.",
            "c2" to
                "Огни линии ожидания не заменяют слово «взлёт», но без них туман прощает меньше.",
            "c3" to "Медленному нужен не интервал по секундам, а место, куда уйти.",
            "c4" to "Плановое закрытие опасно не рабочими, а очередью, которую к нему собрали.",
            "c5" to "Об остатке топлива докладывают один раз. Второй раз — это уже авария.",
            "c6" to "Зелёный свет виден за пять километров. Его учат, чтобы ни разу не применить.",
            "c7" to "Срочному борту нужен не только коридор в небе, но и свободная рулёжка.",
            "c8" to "Беды ходят по три. Решать их всё равно по одной.",
            "l1" to "Лена написала: «Ты молодец. Чайник за мной».",
            "l2" to
                "Лена долго молчит. «Четыре секунды. Мне не хватило четырёх секунд, а я три года думала, что вообще не умею».",
            "l3" to
                "После смены Лена не уходит. Сидит в темноте и смотрит на огни. «Вот теперь я дома».",
        )[id] ?: ""
}
