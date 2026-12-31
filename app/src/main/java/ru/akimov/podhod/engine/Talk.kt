package ru.akimov.podhod.engine

import kotlin.math.*
import kotlin.random.Random

/**
 * Рабочее место «Деливери»: выдать разрешение на вылет и проверить, что экипаж всё записал верно.
 */
class Ask5(
    val call: String,
    val code: String,
    val type: String,
    val stand: String,
    val city: String,
    val exit: String,
    val level: Int,
    val squawk: String,
    val slot: Int,
    val born: Double,
) {
    var done = false
    var bad = 0
}

class Slot5(val name: String, val opts: List<String>, val right: Int)

class Delivery(val length: Double, seed: Long, val airport: Airport = World.airport("kzn")) {
    val rnd = Random(seed)
    var time = 0.0
    var over = false
    /** Схема выходов: куда лететь, через какую точку. */
    val map =
        linkedMapOf(
            "АРСЕН" to listOf("Петербург", "Мурманск", "Калининград"),
            "БУРЯК" to listOf("Екатеринбург", "Новосибирск", "Владивосток"),
            "ВЕЛЕС" to listOf("Сочи", "Стамбул", "Краснодар"),
            "ДУБКИ" to listOf("Астана", "Ташкент", "Оренбург"),
        )
    private val levels = mapOf("АРСЕН" to 1500, "БУРЯК" to 1800, "ВЕЛЕС" to 1200, "ДУБКИ" to 1500)
    var info = 0
        private set

    val runway
        get() = if (info % 2 == 0) "29" else "11"

    private var turnAt = length * rnd.nextDouble(0.4, 0.6)
    val list = ArrayList<Ask5>()
    var now: Ask5? = null
    var stage = 0
    var slots: List<Slot5> = emptyList()
    val picked = ArrayList<Int>()
    var reply = ""
    var wrong = false
    var good = 0
    var errors = 0
    var missed = 0
    var late = 0
    var said = ""
    var last = ""
    private var next = 1.0
    val total
        get() = good + errors + missed + late

    val score
        get() = if (total == 0) 0 else (100.0 * good / total).roundToInt()

    fun levelOf(e: String) = levels.getValue(e)

    fun step(dt: Double) {
        if (over) return
        time += dt
        if (time >= length) {
            over = true
            return
        }
        if (time > turnAt) {
            turnAt = 1e9
            info++
            last = "Ветер сменился. Рабочая полоса теперь $runway."
        }
        if (time >= next && list.size < 5 && time < length - 15) {
            next = time + rnd.nextDouble(13.0, 21.0)
            add()
        }
        for (a in list.toList()) if (a !== now && time > a.born + a.slot) {
            list -= a
            late++
            last = "${a.call} не дождался разрешения и потерял слот."
        }
    }

    private fun add() {
        val al = Fleet.airlines.filter { !it.cargo }.random(rnd)
        val n = rnd.nextInt(100, 999)
        val e = map.keys.random(rnd)
        val sq = List(4) { rnd.nextInt(0, 8) }.joinToString("")
        list +=
            Ask5(
                "${al.call} $n",
                "${al.code}$n",
                al.types.random(rnd),
                "${rnd.nextInt(1, 20)}",
                map.getValue(e).random(rnd),
                e,
                levelOf(e),
                sq,
                listOf(38, 50, 65).random(rnd),
                time,
            )
    }

    fun open(a: Ask5) {
        now = a
        stage = 0
        picked.clear()
        reply = ""
        fun <T> mix(ok: T, bad: List<T>): Slot5 {
            val l = (bad.filter { it != ok }.distinct().shuffled(rnd).take(2) + ok).shuffled(rnd)
            return Slot5("", l.map { "$it" }, l.indexOf(ok))
        }
        fun swap(s: String): String {
            val c = s.toCharArray()
            val i = rnd.nextInt(0, 3)
            val t = c[i]
            c[i] = c[i + 1]
            c[i + 1] = t
            return c.concatToString()
        }
        val near =
            generateSequence { swap(a.squawk) }.take(8).toList() +
                "${a.squawk.dropLast(1)}${(a.squawk.last() - '0' + 1) % 8}" +
                "${(a.squawk[0] - '0' + 1) % 8}${a.squawk.drop(1)}"
        slots =
            listOf(
                mix(a.exit, map.keys.toList()).let { Slot5("Выход", it.opts, it.right) },
                mix(runway, listOf("29", "11", "09")).let { Slot5("Полоса", it.opts, it.right) },
                mix(a.level, listOf(900, 1200, 1500, 1800)).let {
                    Slot5("Начальный набор", it.opts, it.right)
                },
                mix(a.squawk, near).let { Slot5("Код ответчика", it.opts, it.right) },
            )
        said = "${a.call}, ${airport.name}-Деливери, до города ${a.city} разрешаю"
    }

    fun pick(i: Int) {
        val a = now ?: return
        if (stage >= 4) return
        picked += i
        val s = slots[stage]
        if (i != s.right) {
            errors++
            list -= a
            last =
                "${a.call}: ${s.name.lowercase()} не тот, верно ${s.opts[s.right]}. Разрешение пришлось отзывать."
            now = null
            return
        }
        said +=
            when (stage) {
                0 -> ", выход ${s.opts[i]}"
                1 -> ", полоса ${s.opts[i]}"
                2 -> ", набирайте ${s.opts[i]}"
                else -> ", код ${s.opts[i]}."
            }
        stage++
        if (stage == 4) {
            wrong = rnd.nextDouble() < 0.4
            var ex = a.exit
            val rw = runway
            var lv = a.level
            var sq = a.squawk
            if (wrong)
                when (rnd.nextInt(4)) {
                    0 -> ex = map.keys.filter { it != ex }.random(rnd)
                    1 -> ex = map.keys.filter { it != ex }.random(rnd)
                    2 -> lv += if (rnd.nextBoolean()) 300 else -300
                    else ->
                        sq =
                            "${sq[0]}${sq[2]}${sq[1]}${sq[3]}"
                                .let {
                                    if (it == sq) "${sq.dropLast(1)}${(sq.last() - '0' + 3) % 8}"
                                    else it
                                }
                }
            reply =
                "До города ${a.city} разрешено, выход $ex, полоса $rw, набираю $lv, код $sq, ${a.call}."
        }
    }

    fun answer(ok: Boolean) {
        val a = now ?: return
        list -= a
        now = null
        if (ok != wrong) {
            good++
            last =
                if (wrong) "${a.call} исправился. Разрешение выдано."
                else "${a.call}: разрешение выдано."
        } else {
            missed++
            last =
                if (wrong) "${a.call} записал неверно, и вы это пропустили."
                else "${a.call} всё повторил верно, вы сбили его зря."
        }
    }
}

/** Тренажёр фразеологии: собрать команду из слов в правильном порядке. */
class Phrase(val say: String, val words: List<String>, val extra: List<String>, val why: String)

object Phrases {
    val all =
        listOf(
            Phrase(
                "Аэрофлот 412 на прямой, полоса 29 свободна.",
                listOf("Аэрофлот 412", "полоса 29", "посадку", "разрешаю"),
                listOf("можно", "наверное"),
                "Сначала позывной, потом полоса, потом действие. Полосу называют всегда.",
            ),
            Phrase(
                "Борт у полосы готов, прямая пустая.",
                listOf("Сибирь 136", "исполнительный", "взлёт разрешаю", "ВПП 29"),
                listOf("поехали", "быстро"),
                "Слово «взлёт» звучит только в самом разрешении. В других командах говорят «вылет».",
            ),
            Phrase(
                "Борту нужно выехать на полосу, но взлетать рано.",
                listOf("ЮТэйр 208", "полоса 29", "занимайте исполнительный", "и ждите"),
                listOf("взлёт", "потом"),
                "Слова «взлёт» здесь нет нарочно, чтобы экипаж не услышал разрешение.",
            ),
            Phrase(
                "На полосе собака, а борт в десяти секундах.",
                listOf("Победа 731", "уходите", "на второй круг", "полоса занята"),
                listOf("подождите", "пожалуйста"),
                "Сначала действие, причина после. Экипаж начнёт уходить с первых слов.",
            ),
            Phrase(
                "Экипаж ответил «24 правая», а вы давали 24 левую.",
                listOf("Россия 505", "ошибка", "ВПП 24 левая"),
                listOf("отрицаю", "верно"),
                "Сначала «ошибка», сразу за ней верное содержание. «Отрицаю» в нынешних правилах нет.",
            ),
            Phrase(
                "Севшему нужно место на перроне.",
                listOf("Ямал 318", "рулите", "по Alpha", "стоянка 7"),
                listOf("куда-нибудь", "взлёт"),
                "Маршрут раньше места: экипаж пишет в том порядке, в котором едет.",
            ),
            Phrase(
                "Борт пересекает полосу, она свободна.",
                listOf("Сибирь 977", "пересекайте", "полосу 24 левую", "доложите освобождение"),
                listOf("осторожно", "занимайте"),
                "Полосу называют целиком: «левая» и «правая» — разные полосы.",
            ),
            Phrase(
                "Следующий борт займёт полосу после севшего.",
                listOf(
                    "ЮТэйр 640",
                    "после севшего Боинга",
                    "занимайте исполнительный",
                    "и ждите",
                    "после севшего",
                ),
                listOf("сейчас"),
                "Условие повторяют дважды: в начале и в конце. Так его не пропустят.",
            ),
            Phrase(
                "Борт просит выталкивание, сзади пусто.",
                listOf("Аэрофлот 201", "выталкивание и запуск", "разрешаю", "хвостом на север"),
                listOf("взлёт", "назад"),
                "Куда встать хвостом, говорят сразу, иначе спросят отдельно.",
            ),
            Phrase(
                "За садящимся слишком близко идёт другой.",
                listOf("Победа 115", "уменьшите скорость", "до минимальной", "впереди Боинг"),
                listOf("не спешите", "ладно"),
                "Причина помогает: экипаж сам начнёт следить за тем, кто впереди.",
            ),
            Phrase(
                "Вылетевший покидает вашу зону.",
                listOf("Сибирь 233", "работайте", "с Подходом", "119,4"),
                listOf("до встречи", "куда хотите"),
                "Частоту дают цифрами, и экипаж её повторяет.",
            ),
            Phrase(
                "Экипаж объявил аварию.",
                listOf("Россия 88", "МЭЙДЭЙ принял", "полоса 29 свободна", "ветер 290, 5 метров"),
                listOf("почему", "подождите"),
                "Не расспрашивают. Дают то, что нужно для посадки, и замолкают.",
            ),
            Phrase(
                "Борт сообщил сдвиг ветра, следом идёт другой.",
                listOf("Аэрофлот 77", "предыдущий борт", "сообщил сдвиг ветра", "на малой высоте"),
                listOf("не бойтесь", "наверное"),
                "Кто сообщил и где — важнее силы: решение примет экипаж.",
            ),
            Phrase(
                "Рулящий должен остановиться немедленно.",
                listOf("ЮТэйр 9", "стойте", "ЮТэйр 9", "стойте"),
                listOf("можно", "если удобно"),
                "Срочную команду повторяют вместе с позывным. Это единственный случай, когда говорят дважды подряд.",
            ),
        )
}

/** Рабочее место «Старший смены»: расставить людей по пультам на восемь часов. */
class Man(val name: String, val about: String, val skill: Map<Post, Int>) {
    var tired = 0
    var rest = 0
    var post: Post? = null
    var hours = 0
}

enum class Post(val ru: String) {
    TOWER("Вышка"),
    GROUND("Руление"),
    APRON("Перрон"),
    APPR("Подход"),
}

class Turn(val text: String, val opts: List<Triple<String, String, (Chief) -> Unit>>)

class Chief(seed: Long) {
    private val rnd = Random(seed)
    val hours = 8
    var hour = 0
    var over = false
    var points = 100
    var trust = 50
    val diary = ArrayList<String>()
    var event: Turn? = null
    val men =
        listOf(
            Man(
                "Тимур",
                "Надёжен на рулении, на Вышке медлит",
                mapOf(Post.TOWER to 2, Post.GROUND to 4, Post.APRON to 3, Post.APPR to 1),
            ),
            Man(
                "Лена",
                "Быстрая, с Подходом не ладит",
                mapOf(Post.TOWER to 3, Post.GROUND to 4, Post.APRON to 4, Post.APPR to 1),
            ),
            Man(
                "Рустам",
                "Силён в воздухе",
                mapOf(Post.TOWER to 4, Post.GROUND to 2, Post.APRON to 2, Post.APPR to 4),
            ),
            Man(
                "Аня",
                "Учится, старается",
                mapOf(Post.TOWER to 2, Post.GROUND to 2, Post.APRON to 3, Post.APPR to 2),
            ),
            Man(
                "Воронцов",
                "Лучший, но сил меньше",
                mapOf(Post.TOWER to 5, Post.GROUND to 3, Post.APRON to 2, Post.APPR to 4),
            ),
            Man(
                "Гордеев",
                "Новый, спокойный",
                mapOf(Post.TOWER to 3, Post.GROUND to 3, Post.APRON to 2, Post.APPR to 3),
            ),
        )
    /** Нагрузка по часам: видна заранее, но не точно. */
    val load =
        List(hours) { h ->
            Post.values().associateWith { p ->
                (1 + (if (h in 2..3 || h in 6..7) 1 else 0) + rnd.nextInt(0, 2)).coerceIn(1, 3)
            }
        }

    fun need(h: Int = hour) =
        load[h.coerceAtMost(hours - 1)].mapValues {
            if (extra && h >= hours - 2) min(5, it.value + 1) else it.value
        }

    /** Кто с кем сегодня не разговаривает. */
    var feud: Pair<String, String> =
        listOf("Тимур" to "Лена", "Рустам" to "Тимур", "Лена" to "Гордеев").random(rnd)

    fun at(p: Post) = men.filter { it.post == p }

    /** Поставить человека; второй раз на то же место — отправить отдыхать. */
    fun put(m: Man, p: Post) {
        m.post = if (m.post == p) null else p
    }

    /** Хватает ли людей: 0 — нет никого, 1 — тяжело, 2 — нормально, 3 — с запасом. */
    fun fit(p: Post): Int {
        val l = need().getValue(p)
        val s = power(p)
        return if (at(p).isEmpty()) 0 else if (s < l) 1 else if (s < l + 1.5) 2 else 3
    }

    private fun power(p: Post): Double {
        val a = at(p)
        val one = a.maxOfOrNull { skill(it, p) * (1 - it.tired / 200.0) } ?: 0.0
        val q = one + (a.size - 1).coerceAtLeast(0) * 0.8
        return if (a.any { it.name == feud.first } && a.any { it.name == feud.second }) q - 1.5
        else q
    }

    fun ready() = Post.values().all { at(it).isNotEmpty() }

    fun play() {
        if (over || event != null) return
        val l = need()
        val bad = ArrayList<String>()
        for (p in Post.values()) {
            val s = power(p)
            val need = l.getValue(p)
            val d = need - s
            if (at(p).isEmpty()) {
                points -= 16
                bad += "${p.ru}: никого, задержки на всём поле"
            } else if (d > 1.2) {
                points -= 9
                bad += "${p.ru}: не справились, опасное сближение"
            } else if (d > 0) {
                points -= 3
                bad += "${p.ru}: борты ждали"
            }
        }
        val nb = listOf(Post.TOWER, Post.GROUND)
        val a = nb.map { q -> at(q).map { it.name } }
        if (
            feud.first in a[0] && feud.second in a[1] || feud.second in a[0] && feud.first in a[1]
        ) {
            points -= 3
            bad += "${feud.first} и ${feud.second} не предупредили друг друга"
        }
        for (m in men) if (m.post != null) {
            m.hours++
            m.rest = 0
            m.tired =
                min(
                    100,
                    m.tired +
                        8 +
                        3 * l.getValue(m.post!!) +
                        (if (m.name == "Воронцов") 6 else 0) +
                        (if (m.hours > 2) 10 else 0),
                )
        } else {
            m.rest++
            m.hours = 0
            m.tired = max(0, m.tired - 34)
        }
        men.firstOrNull { it.tired >= 85 && it.post != null }
            ?.let {
                points -= 5
                bad += "${it.name} засыпает за пультом"
            }
        points = max(0, points)
        diary.add(
            0,
            "${8 + hour}:00. " +
                if (bad.isEmpty()) "Час прошёл ровно." else bad.joinToString(". ") + ".",
        )
        hour++
        if (hour >= hours) {
            over = true
            return
        }
        if (hour in listOf(2, 4, 6)) event = events.removeAt(0)
    }

    private val events =
        mutableListOf(
                Turn(
                    "${feud.first} и ${feud.second} поругались при всех. Работать рядом отказываются.",
                    listOf(
                        Triple("Поговорить с обоими", "Полчаса на разговор, но помирятся") { c ->
                            c.feud = "" to ""
                            c.points -= 3
                            c.trust += 6
                        },
                        Triple("Развести по разным местам", "Ссора останется") { c ->
                            c.trust += 1
                        },
                        Triple("Объявить замечание", "Замолчат, но запомнят") { c ->
                            c.feud = "" to ""
                            c.trust -= 12
                        },
                    ),
                ),
                Turn(
                    "Аня просит на час Вышку. Говорит, готова.",
                    listOf(
                        Triple("Разрешить", "Аня растёт: Вышка +1") { c ->
                            c.up("Аня", Post.TOWER)
                            c.trust += 5
                        },
                        Triple("Не сегодня", "Ничего не изменится") { c -> c.trust -= 3 },
                    ),
                ),
                Turn(
                    "Гордееву звонят из дома: заболел ребёнок.",
                    listOf(
                        Triple("Отпустить", "До конца смены вас на одного меньше") { c ->
                            c.gone += "Гордеев"
                            c.trust += 10
                        },
                        Triple("Попросить доработать", "Останется, но мысли не здесь") { c ->
                            c.men.first { it.name == "Гордеев" }.tired = 70
                            c.trust -= 8
                        },
                    ),
                ),
                Turn(
                    "Руководство предлагает принять ещё пять рейсов в последние часы.",
                    listOf(
                        Triple("Отказать", "Руководство поворчит") { c -> c.trust += 4 },
                        Triple("Принять", "Последние часы тяжелее, зато премия") { c ->
                            c.extra = true
                            c.points += 6
                        },
                    ),
                ),
                Turn(
                    "Воронцов говорит, что не устал. Глаза говорят другое.",
                    listOf(
                        Triple("Отправить пить чай", "Отдохнёт прямо сейчас") { c ->
                            c.men
                                .first { it.name == "Воронцов" }
                                .let {
                                    it.tired = max(0, it.tired - 35)
                                    it.post = null
                                }
                            c.trust += 3
                        },
                        Triple("Поверить на слово", "Он останется за пультом") { c ->
                            c.men.first { it.name == "Воронцов" }.tired += 10
                        },
                    ),
                ),
            )
            .also { it.shuffle(rnd) }
    val gone = HashSet<String>()
    var extra = false
    private val ups = HashSet<String>()

    fun up(n: String, p: Post) {
        ups += "$n$p"
    }

    fun skill(m: Man, p: Post) = m.skill.getValue(p) + if ("${m.name}$p" in ups) 1 else 0

    fun choose(i: Int) {
        val e = event ?: return
        event = null
        e.opts[i].third(this)
        trust = trust.coerceIn(0, 100)
        points = points.coerceIn(0, 100)
        men.filter { it.name in gone }.forEach { it.post = null }
    }

    val score
        get() = (points * 0.8 + trust * 0.2).roundToInt().coerceIn(0, 100)
}
