package ru.akimov.podhod.engine

import kotlin.math.max
import kotlin.math.roundToInt

class Upgrade(
    val id: String,
    val name: String,
    val group: String,
    val levels: List<Pair<Int, String>>,
    val upkeep: Double = 0.0,
)

object Shop {
    val all =
        listOf(
            Upgrade(
                "radar",
                "Обзорный локатор",
                "Техника",
                listOf(8 to "Борты на прямой видны за 34 секунды вместо 26", 14 to "За 44 секунды"),
            ),
            Upgrade(
                "stca",
                "Стоп-огни у полосы",
                "Техника",
                listOf(10 to "Не дадут выпустить борт перед садящимся"),
            ),
            Upgrade(
                "exits",
                "Скоростные РД",
                "Аэродром",
                listOf(11 to "Севшие освобождают полосу раньше и быстрее"),
            ),
            Upgrade(
                "stands",
                "Новые стоянки",
                "Аэродром",
                listOf(9 to "Открывают дополнительные места на перроне"),
            ),
            Upgrade(
                "tugs",
                "Новые тягачи",
                "Аэродром",
                listOf(6 to "Выталкивание в полтора раза быстрее"),
            ),
            Upgrade(
                "crew",
                "Бригады на перроне",
                "Люди",
                listOf(7 to "Обслуживание быстрее на 15 %", 13 to "Быстрее на 30 %"),
                0.2,
            ),
            Upgrade(
                "apron",
                "Диспетчер перрона",
                "Люди",
                listOf(12 to "Сам назначает стоянки"),
                0.35,
            ),
            Upgrade(
                "ground",
                "Диспетчер руления",
                "Люди",
                listOf(15 to "Сам разрешает выталкивание"),
                0.35,
            ),
            Upgrade(
                "train",
                "Тренажёрный класс",
                "Люди",
                listOf(8 to "Опыт за смену +25 %", 14 to "Опыт за смену +50 %"),
            ),
            Upgrade(
                "rest",
                "Комната отдыха",
                "Люди",
                listOf(5 to "Усталость копится на треть медленнее"),
            ),
        )
}

/** Развитие Омска: видно на поле. */
object Omsk {
    val steps =
        listOf(
            Triple(
                "Новый съезд",
                14,
                "Ещё одна дорожка с полосы посередине. Севшие освобождают её раньше.",
            ),
            Triple("Перрон на восток", 20, "Стоянки 10, 11 и 12 и склад за полем."),
            Triple("Второй терминал", 32, "Терминал Т2 с телетрапами у восточных стоянок."),
        )

    fun price(l: Int) = steps.getOrNull(l)?.second
}

/** Сутки аэропорта за четыре коротких смены. */
class DayPlan(val step: Int, val scores: List<Int>) {
    fun code() = "$step;${scores.joinToString(",")}"

    fun next(score: Int) = DayPlan(step + 1, scores + score)

    companion object {
        val parts =
            listOf(
                Triple("Утренний пик", Light.DAWN, 4),
                Triple("Полдень", Light.DAY, 2),
                Triple("Вечерний пик", Light.DUSK, 5),
                Triple("Ночь", Light.NIGHT, 2),
            )

        fun parse(s: String) =
            s.split(";").let {
                DayPlan(
                    it.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 3) ?: 0,
                    it.getOrNull(1).orEmpty().split(",").mapNotNull { q -> q.toIntOrNull() },
                )
            }
    }
}

/** Всё, что живёт между сменами. */
class Career {
    var shifts = 0
    var exp = 0
    var money = 6.0
    var fatigue = 0
    var team = 50
    var boss = 50
    var best = 0
    var totalLanded = 0
    var totalDeparted = 0
    var losses = 0
    var clean = 0
    /** Какой аэропорт выбран на главном экране и показывать ли подсказки во время смены. */
    var port = "oms"
    var hints = true
    /**
     * Экран: под какую руку собраны кнопки (0 — обычный), голоса по сторонам, вспышки молний,
     * быстрые команды.
     */
    var hand = 0
    var stereo = true
    var bolts = true
    val fav = ArrayList<String>()
    var tutorialDone = false
    var minutes = 5
    var voice = false
    var mode = 1
    var sound = true
    val owned = HashMap<String, Int>()
    val flags = HashSet<String>()
    val rulesSeen = LinkedHashSet<String>()
    val rules
        get() = Rule.active(mode, exp)

    val scenes = LinkedHashSet<String>()
    val at = HashMap<String, Int>()
    val recent = ArrayList<String>()
    val history = ArrayList<String>()
    // Версия 4: дни, люди, режимы.
    var day = 0
    var chatDay = -1
    var medDay = 0
    var mate = ""
    var trainee = false
    var window = false
    var live = false
    val exams = HashSet<String>()
    val album = LinkedHashSet<String>()
    val swaps = HashSet<String>()
    val stars = HashMap<String, Int>()
    val daily = HashMap<String, Int>()
    var endless = 0
    var streak = 0
    val plans = ArrayList<String>()
    // Версия 5: навыки, допуски, люди, письма, настройки экрана.
    val skills = HashMap<String, Int>()
    val quals = HashMap<String, Int>()
    val awards = LinkedHashSet<String>()
    val rel = HashMap<String, Int>()
    val deals = LinkedHashMap<String, Int>()
    val posts = HashMap<String, Int>()
    val mail = ArrayList<String>()
    var mailNew = 0
    var draft = ""
    val react = HashMap<String, Pair<Double, Int>>()
    var english = false
    var blind = false
    var big = false
    var buzz = true
    // Версия 6: стройка в Омске, тень лучшей смены, полный день, подстройка потока.
    // Звук: громкость эффектов и голосов 0–3, кто читает команды, фон.
    var fx = 2
    var vox = 2
    var me = 1
    var amb = true
    /**
     * Версия 7.5: что осталось с прошлой смены, что помнят командиры, лучшее время на тренажёре.
     */
    var carry = ""
    val memo = HashMap<String, String>()
    var drill = 0
    /** Версия 8: полный вылет, рабочее место, час смены (−1 — по графику). */
    var full = true
    var hour = -1
    /** Версия 9: за какими местами работает игрок, сумма Seat.bit. */
    var seats = Seat.ALL
    var omsk = 0
    var adapt = true
    val ghost = HashMap<String, Pair<Int, List<Int>>>()
    var dayRun = ""

    fun ghostKey(a: String) = "$a/$minutes"

    fun build(): Boolean {
        val p = Omsk.price(omsk) ?: return false
        if (money < p) return false
        money -= p
        omsk++
        return true
    }

    /** 0 лето, 1 осень, 2 весна, 3 зима: по восемь дней. Начинаем с осени. */
    val season
        get() = listOf(1, 3, 2, 0)[(day / 8) % 4]

    val points
        get() = exp / 250 - skills.values.sum()

    fun skill(id: String) = skills[id] ?: 0

    fun learn(id: String): Boolean {
        if (points <= 0 || skill(id) >= 3) return false
        skills[id] = skill(id) + 1
        return true
    }

    /** Сколько дней ещё действует допуск. */
    fun qual(id: String) = quals[id]?.let { (it + Quals.DAYS - day).coerceAtLeast(0) } ?: 0

    val theme
        get() = Theme.of(day)

    /** Отработали на другом рабочем месте: немного опыта, день не тратится. */
    fun post(id: String, score: Int): Int {
        val e = (score * 0.35).roundToInt()
        posts[id] = max(posts[id] ?: 0, score.coerceAtLeast(1))
        exp += e
        return e
    }

    fun note(ask: Map<Ask, DoubleArray>) {
        for ((k, v) in ask) {
            val o = react[k.name] ?: (0.0 to 0)
            react[k.name] = (o.first + v[0]) to (o.second + v[1].toInt())
        }
    }

    var ownOn = false
    var ownName = "Моя авиалиния"
    var ownCode = "МОЯ"
    var ownA = 0
    var ownB = 3
    val own
        get() =
            if (ownOn) Airline(ownCode, ownName, listOf("A320", "A321", "SU95", "A333", "B738"))
            else null

    /** График: день, день, ночь, выходной. */
    fun duty(d: Int) = if ("$d" in swaps) 'В' else "ДДНВДНВВ"[d % 8]

    fun light(d: Int) =
        if (duty(d) == 'Н') Light.NIGHT
        else listOf(Light.DAY, Light.DAY, Light.DAWN, Light.DAY, Light.DUSK)[(d * 3 + 1) % 5]

    val medDue
        get() = day >= medDay + 12

    fun dayOff() {
        fatigue = max(0, fatigue - 45)
        day++
    }

    fun swap(): Boolean {
        if (duty(day) == 'В') return false
        swaps += "$day"
        team = max(0, team - 6)
        return true
    }

    val tired
        get() = fatigue >= 70

    val rank
        get() =
            when {
                exp >= 2100 -> "Диспетчер 1 класса"
                exp >= 1100 -> "Диспетчер 2 класса"
                exp >= 450 -> "Диспетчер 3 класса"
                else -> "Стажёр"
            }

    val nextExp
        get() = listOf(450, 1100, 2100).firstOrNull { it > exp }

    fun lvl(id: String) = owned[id] ?: 0

    fun unlocked(a: Airport) = true

    /** Работать можно везде. Допуск нужен для надбавки: опыта хватает, экзамен не сдан. */
    fun examDue(a: Airport) = a.needExp > 0 && exp >= a.needExp && a.id !in exams

    fun licensed(a: Airport) = a.id in exams

    /** 0 ночь, 1 утро, 2 день, 3 вечер. */
    fun hourOf() =
        if (hour in 0..3) hour
        else
            when (light(day)) {
                Light.NIGHT -> 0
                Light.DAWN -> 1
                Light.DUSK -> 3
                else -> 2
            }

    fun lightOf() = listOf(Light.NIGHT, Light.DAWN, Light.DAY, Light.DUSK)[hourOf()]

    fun density(a: Airport): Int {
        val n = at[a.id] ?: 0
        val base =
            if (a.id == "oms" || a.id == "kzn" && (at["oms"] ?: 0) == 0) 1
            else if (a.id == "svo") 3 else 2
        val real = Flow.density(a, hourOf())
        return if (mode == 2) real else minOf(maxOf(real, base.coerceAtMost(2)), base + n / 3)
    }

    fun thin(a: Airport) = Flow.thin(a, hourOf())

    fun mods() =
        Mods(
            look =
                listOf(26.0, 34.0, 44.0)[lvl("radar").coerceAtMost(2)] *
                    (if (tired) 0.88 else 1.0) *
                    (1 + 0.07 * skill("eye")),
            roll = if (lvl("exits") > 0) 0.7 else 1.0,
            service = listOf(1.0, 0.85, 0.7)[lvl("crew").coerceAtMost(2)],
            push = if (lvl("tugs") > 0) 1.5 else 1.0,
            autoStand = lvl("apron") > 0,
            autoPush = lvl("ground") > 0,
            extra = lvl("stands") > 0,
            guard = lvl("stca") > 0,
            speech = skill("talk"),
            memory = skill("mem"),
        )

    fun price(u: Upgrade) = u.levels.getOrNull(lvl(u.id))?.first

    fun buy(u: Upgrade): Boolean {
        val p = price(u) ?: return false
        if (money < p) return false
        money -= p
        owned[u.id] = lvl(u.id) + 1
        return true
    }

    val upkeep
        get() = Shop.all.sumOf { if (lvl(it.id) > 0) it.upkeep else 0.0 }

    class Pay(val exp: Int, val money: Double, val fatigue: Int)

    fun finish(airport: Airport, sim: Sim): Pay {
        val r = sim.rep
        val over = duty(day) == 'В'
        val k = sim.length / 300.0
        val e =
            ((r.score * 0.9 + r.handled * 2.2 * (0.6 + 0.2 * sim.density)) *
                    (0.6 + 0.4 * k) *
                    (1 + 0.25 * lvl("train")) *
                    (if (fatigue >= 85) 0.6 else if (fatigue >= 60) 0.8 else 1.0) *
                    (1 +
                        (if (sim.night && qual("night") > 0) 0.2 else 0.0) +
                        (if (sim.wx in listOf(Wx.FOG, Wx.SNOW, Wx.STORM) && qual("bad") > 0) 0.2
                        else 0.0) +
                        (if (qual("emerg") > 0) 0.1 else 0.0)) *
                    (if (sim.setup.seats != Seat.ALL) 0.65 + 0.06 * Seat.list(sim.setup.seats).size
                    else 1.0) *
                    max(0.5, 1 - 0.1 * r.rewinds))
                .roundToInt()
        val m =
            max(
                0.0,
                (1.2 * k + r.handled * 0.13 + r.score / 60.0) *
                    (0.75 + boss / 200.0) *
                    (0.7 + r.mood.coerceIn(0, 100) / 270.0) *
                    (if (over) 1.5 else 1.0) *
                    (if (licensed(airport)) 1.2 else 1.0) -
                    upkeep * k -
                    (Mates.get(mate)?.price ?: 0.0) * k -
                    (if (r.stopped) 2.0 else 0.0),
            )
        val f =
            ((16 + 3 * sim.density) *
                    (if (lvl("rest") > 0) 0.66 else 1.0) *
                    (1.25 - team / 200.0) *
                    (0.5 + 0.5 * k) *
                    (if (over) 1.3 else 1.0) *
                    (if (mate.isNotEmpty()) 0.85 else 1.0) *
                    (1 - 0.1 * skill("calm")))
                .roundToInt()
        exp += e
        money += (m * 10).roundToInt() / 10.0
        fatigue = (fatigue + f).coerceAtMost(100)
        album += sim.guests
        if (trainee) team = (team + 1).coerceAtMost(100)
        day++
        shifts++
        at[airport.id] = (at[airport.id] ?: 0) + 1
        best = max(best, r.score)
        totalLanded += r.landed
        totalDeparted += r.departed
        losses += r.danger + r.serious
        clean = if (r.danger + r.serious == 0 && !r.stopped) clean + 1 else 0
        boss =
            (boss +
                    if (r.score >= 88) 3
                    else if (r.score >= 72) 1 else if (r.score >= 50) -1 else -5)
                .coerceIn(0, 100)
        recent += sim.seenEvents
        while (recent.size > 7) recent.removeAt(0)
        history.add(
            0,
            "${airport.name};${r.score};${r.landed};${r.departed};${r.danger + r.serious}",
        )
        while (history.size > 20) history.removeAt(history.size - 1)
        for ((k, v) in sim.y.rel) rel[k] = ((rel[k] ?: 0) + v).coerceIn(-5, 9)
        note(r.react)
        carry = sim.w.carry().code()
        memo += sim.w.memo
        ghostKey(airport.id).let { g ->
            if (!r.stopped && r.rewinds == 0 && r.score > (ghost[g]?.first ?: 0))
                ghost[g] = r.score to sim.z.track.toList()
        }
        return Pay(e, (m * 10).roundToInt() / 10.0, f)
    }

    fun rest() {
        fatigue = max(0, fatigue - 55)
        money = max(0.0, money - 0.6)
    }

    fun save(): String = buildString {
        fun p(k: String, v: Any) {
            append(k).append('=').append(v).append('\n')
        }
        p("v", 2)
        p("shifts", shifts)
        p("exp", exp)
        p("money", money)
        p("fatigue", fatigue)
        p("team", team)
        p("boss", boss)
        p("best", best)
        p("landed", totalLanded)
        p("departed", totalDeparted)
        p("losses", losses)
        p("clean", clean)
        p("tut", tutorialDone)
        p("min", minutes)
        p("voice", voice)
        p("mode", mode)
        p("rules", rulesSeen.joinToString(","))
        p("sound", sound)
        p("owned", owned.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("at", at.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("flags", flags.joinToString(","))
        p("scenes", scenes.joinToString(","))
        p("recent", recent.joinToString(","))
        p("history", history.joinToString("|"))
        p("day", day)
        p("chat", chatDay)
        p("med", medDay)
        p("mate", mate)
        p("trainee", trainee)
        p("window", window)
        p("live", live)
        p("exams", exams.joinToString(","))
        p("album", album.joinToString(","))
        p("swaps", swaps.joinToString(","))
        p("stars", stars.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("daily", daily.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("endless", endless)
        p("streak", streak)
        p("plans", plans.joinToString("|"))
        p("skills", skills.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("quals", quals.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("awards", awards.joinToString(","))
        p("rel", rel.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("deals", deals.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("posts", posts.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("mail", mail.joinToString("~"))
        p("mailnew", mailNew)
        p("draft", draft)
        p(
            "react",
            react.entries.joinToString(",") {
                "${it.key}:${(it.value.first * 10).roundToInt()}:${it.value.second}"
            },
        )
        p("eng", english)
        p("blind", blind)
        p("big", big)
        p("buzz", buzz)
        p("port", port)
        p("hints", hints)
        p("hand", hand)
        p("stereo", stereo)
        p("bolts", bolts)
        p("fav", fav.joinToString(","))
        p("fx", fx)
        p("vox", vox)
        p("me", me)
        p("amb", amb)
        p("omsk", omsk)
        p("full", full)
        p("seats", seats)
        p("hour", hour)
        p("carry", carry)
        p("memo", memo.entries.joinToString(",") { "${it.key}:${it.value}" })
        p("drill", drill)
        p("adapt", adapt)
        p("dayrun", dayRun)
        p(
            "ghost",
            ghost.entries.joinToString("|") {
                "${it.key}:${it.value.first}:${it.value.second.joinToString(",")}"
            },
        )
        p("own", listOf(ownOn, ownName, ownCode, ownA, ownB).joinToString("|"))
    }

    companion object {
        fun load(s: String?): Career {
            val c = Career()
            if (s.isNullOrBlank()) return c
            val m =
                s.lines()
                    .filter { '=' in it }
                    .associate { it.substringBefore('=') to it.substringAfter('=') }
            fun i(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
            fun list(k: String, sep: String = ",") =
                m[k].orEmpty().split(sep).filter { it.isNotBlank() }
            if (i("v", 0) < 2) return c // карьера из версии с радаром не переносится
            c.shifts = i("shifts", 0)
            c.exp = i("exp", 0)
            c.money = m["money"]?.toDoubleOrNull() ?: 6.0
            c.fatigue = i("fatigue", 0)
            c.team = i("team", 50)
            c.boss = i("boss", 50)
            c.best = i("best", 0)
            c.totalLanded = i("landed", 0)
            c.totalDeparted = i("departed", 0)
            c.losses = i("losses", 0)
            c.clean = i("clean", 0)
            c.port = m["port"] ?: "oms"
            c.hints = m["hints"] != "false"
            c.hand = i("hand", 0).coerceIn(0, 2)
            c.stereo = m["stereo"] != "false"
            c.bolts = m["bolts"] != "false"
            c.fav += list("fav")
            c.tutorialDone = m["tut"] == "true"
            c.minutes = i("min", 5)
            c.voice = m["voice"] == "true"
            c.mode = i("mode", 1)
            c.rulesSeen += list("rules")
            c.sound = m["sound"] != "false"
            list("owned").forEach {
                c.owned[it.substringBefore(':')] = it.substringAfter(':').toIntOrNull() ?: 0
            }
            list("at").forEach {
                c.at[it.substringBefore(':')] = it.substringAfter(':').toIntOrNull() ?: 0
            }
            c.flags += list("flags")
            c.scenes += list("scenes")
            c.recent += list("recent")
            c.history += list("history", "|")
            c.day = i("day", c.shifts)
            c.chatDay = i("chat", -1)
            c.medDay = i("med", c.day)
            c.mate = m["mate"].orEmpty()
            c.trainee = m["trainee"] == "true"
            c.window = m["window"] == "true"
            c.live = m["live"] == "true"
            c.exams += list("exams")
            c.album += list("album")
            c.swaps += list("swaps")
            list("stars").forEach {
                c.stars[it.substringBefore(':')] = it.substringAfter(':').toIntOrNull() ?: 0
            }
            list("daily").forEach {
                c.daily[it.substringBefore(':')] = it.substringAfter(':').toIntOrNull() ?: 0
            }
            c.endless = i("endless", 0)
            c.streak = i("streak", 0)
            c.plans += list("plans", "|")
            fun pairs(k: String, to: MutableMap<String, Int>) =
                list(k).forEach {
                    to[it.substringBefore(':')] = it.substringAfter(':').toIntOrNull() ?: 0
                }
            pairs("skills", c.skills)
            pairs("quals", c.quals)
            pairs("rel", c.rel)
            pairs("deals", c.deals)
            pairs("posts", c.posts)
            c.awards += list("awards")
            c.mail += list("mail", "~")
            c.mailNew = i("mailnew", 0)
            c.draft = m["draft"].orEmpty()
            list("react").forEach { x ->
                val p = x.split(":")
                if (p.size == 3)
                    c.react[p[0]] = ((p[1].toIntOrNull() ?: 0) / 10.0) to (p[2].toIntOrNull() ?: 0)
            }
            c.fx = i("fx", if (m["sound"] == "false") 0 else 2).coerceIn(0, 3)
            c.vox = i("vox", 2).coerceIn(0, 3)
            c.me = i("me", 1).coerceIn(0, 2)
            c.amb = m["amb"] != "false"
            c.carry = m["carry"].orEmpty()
            list("memo").forEach { c.memo[it.substringBefore(':')] = it.substringAfter(':') }
            c.drill = i("drill", 0)
            c.omsk = i("omsk", 0).coerceIn(0, 3)
            c.full = m["full"] != "false"
            c.seats =
                i(
                        "seats",
                        when (i("place", 0)) {
                            1 -> Seat.GROUND
                            2 -> Seat.TOWER
                            else -> Seat.ALL
                        },
                    )
                    .coerceIn(1, Seat.ALL)
            c.hour = i("hour", -1).coerceIn(-1, 3)
            c.adapt = m["adapt"] != "false"
            c.dayRun = m["dayrun"].orEmpty()
            list("ghost", "|").forEach { x ->
                val p = x.split(":")
                if (p.size == 3)
                    c.ghost[p[0]] =
                        (p[1].toIntOrNull() ?: 0) to p[2].split(",").mapNotNull { it.toIntOrNull() }
            }
            c.english = m["eng"] == "true"
            c.blind = m["blind"] == "true"
            c.big = m["big"] == "true"
            c.buzz = m["buzz"] != "false"
            m["own"]?.split("|")?.let {
                if (it.size == 5) {
                    c.ownOn = it[0] == "true"
                    c.ownName = it[1]
                    c.ownCode = it[2]
                    c.ownA = it[3].toIntOrNull() ?: 0
                    c.ownB = it[4].toIntOrNull() ?: 3
                }
            }
            return c
        }
    }
}
