package ru.akimov.podhod.engine

/**
 * Разбор сказанной фразы: кому и что. Возвращает текст для экрана: что понято или чего не хватило.
 */
object Voice {
    private val ones =
        mapOf(
            "ноль" to 0,
            "один" to 1,
            "одна" to 1,
            "первая" to 1,
            "два" to 2,
            "две" to 2,
            "вторая" to 2,
            "три" to 3,
            "третья" to 3,
            "четыре" to 4,
            "пять" to 5,
            "пятая" to 5,
            "шесть" to 6,
            "шестая" to 6,
            "семь" to 7,
            "восемь" to 8,
            "девять" to 9,
        )
    private val teens =
        mapOf(
            "десять" to 10,
            "одиннадцать" to 11,
            "двенадцать" to 12,
            "тринадцать" to 13,
            "четырнадцать" to 14,
            "пятнадцать" to 15,
            "шестнадцать" to 16,
            "семнадцать" to 17,
            "восемнадцать" to 18,
            "девятнадцать" to 19,
        )
    private val tens =
        mapOf(
            "двадцать" to 20,
            "тридцать" to 30,
            "сорок" to 40,
            "пятьдесят" to 50,
            "шестьдесят" to 60,
            "семьдесят" to 70,
            "восемьдесят" to 80,
            "девяносто" to 90,
        )
    private val hund =
        mapOf(
            "сто" to 100,
            "двести" to 200,
            "триста" to 300,
            "четыреста" to 400,
            "пятьсот" to 500,
            "шестьсот" to 600,
            "семьсот" to 700,
            "восемьсот" to 800,
            "девятьсот" to 900,
        )

    /** «сто тридцать шесть», «один три шесть» и «1 36» превращаются в 136. */
    fun numbers(words: List<String>): List<Pair<Int, String>> {
        val r = ArrayList<Pair<Int, String>>()
        var i = 0
        while (i < words.size) {
            val st = i
            val b = StringBuilder()
            var last = 0
            while (i < words.size) {
                val w = words[i]
                val v: Int
                val rank: Int
                if (w.all { it.isDigit() } && w.isNotEmpty()) {
                    b.append(w)
                    last = 0
                    i++
                    continue
                }
                if (w in hund) {
                    v = hund[w]!!
                    rank = 3
                } else if (w in tens) {
                    v = tens[w]!!
                    rank = 2
                } else if (w in teens) {
                    v = teens[w]!!
                    rank = 1
                } else if (w in ones) {
                    v = ones[w]!!
                    rank = 1
                } else break
                // Сотня, десяток и единица складываются, отдельные цифры дописываются.
                if (
                    last > rank &&
                        v < Math.pow(10.0, (last - 1).toDouble()).toInt() &&
                        b.isNotEmpty() &&
                        v > 0
                ) {
                    val n = b.toString().toInt() + v
                    b.clear()
                    b.append(n)
                } else b.append(v)
                last = if (rank == 1) 0 else rank
                i++
            }
            if (i > st) r += st to b.toString() else i++
        }
        return r
    }

    private fun has(t: String, vararg k: String) = k.any { it in t }

    fun run(s: Sim, said: String): String {
        val t =
            said
                .lowercase()
                .replace('ё', 'е')
                .replace(Regex("[^а-яa-z0-9 ]"), " ")
                .replace(Regex("(?<=[а-я])(?=[0-9])|(?<=[0-9])(?=[а-я])"), " ")
                .replace(Regex(" +"), " ")
                .trim()
        if (t.isEmpty()) return "Ничего не услышал"
        val words = t.split(" ")
        val nums = numbers(words)
        val x = s.x
        if (has(t, "отставить")) {
            x.intents.firstOrNull()?.let {
                x.acts().first().go()
                return "Отставить"
            }
        }
        if (has(t, "неверно", "отрицаю", "ошибка")) {
            val b = s.freshReadbacks.lastOrNull { it.wrong } ?: s.freshReadbacks.lastOrNull()
            if (b != null) {
                s.reject(b)
                return "Поправка для ${b.plane.code}"
            }
        }
        if (has(t, "сдвиг")) {
            x.acts()
                .firstOrNull { "Сдвиг" in it.text }
                ?.let {
                    it.go()
                    return "Предупредил всех"
                }
        }
        if (has(t, "резерв")) {
            x.acts()
                .firstOrNull { "резерв" in it.text }
                ?.let {
                    it.go()
                    return "Резерв включают"
                }
        }
        if (has(t, "вертолет")) {
            val h = x.helis.firstOrNull { it.asks } ?: return "Вертолёт ничего не просит"
            x.tap(h.id)
            return "Вертолёт ${h.num}, разрешаю"
        }
        if (has(t, "осмотр", "снегоубор", "орнитолог", "чистк")) {
            val c = s.cars.firstOrNull { !it.on } ?: return "Машин у полосы нет"
            return if (s.allow(c)) "${c.kind}, занимайте" else "Полоса занята"
        }
        if (has(t, "сменить полосу", "рабочая полоса") && s.windTurned && !s.windDone) {
            s.turnField()
            return "Меняем полосу"
        }

        val stand =
            if ("стоянк" in t)
                words
                    .indexOfFirst { it.startsWith("стоянк") }
                    .let { i -> nums.firstOrNull { it.first == i + 1 }?.second }
            else null
        val rwy =
            words
                .indexOfFirst { it.startsWith("полос") || it == "впп" }
                .let { i -> if (i < 0) null else nums.firstOrNull { it.first == i + 1 } }
        val calls =
            nums
                .filter {
                    it !== rwy &&
                        !(stand != null &&
                            it.first == words.indexOfFirst { w -> w.startsWith("стоянк") } + 1)
                }
                .map { it.second }
        val want: ((Plane) -> Boolean)?
        val verb: String
        val go: (Plane) -> Boolean
        when {
            has(t, "второй круг", "уходите на втор") -> {
                want = { it.st == St.FINAL }
                verb = "второй круг"
                go = {
                    s.goAround(it)
                    true
                }
            }
            has(t, "ожидан", "кружите") -> {
                want = { x.canHold(it) }
                verb = "в зону ожидания"
                go = {
                    x.hold(it)
                    true
                }
            }
            has(t, "прекратите взлет", "остановитесь немедленно") -> {
                want = { s.u.canStop(it) }
                verb = "взлёт прекратить"
                go = {
                    s.u.stop(it)
                    true
                }
            }
            has(t, "взлет запрещаю", "оставайтесь на месте") -> {
                want = { s.u.canCancel(it) }
                verb = "взлёт отменить"
                go = {
                    s.u.cancel(it)
                    true
                }
            }
            has(t, "продолжайте заход") -> {
                want = { s.y.canCont(it) }
                verb = "продолжайте заход"
                go = {
                    s.y.cont(it)
                    true
                }
            }
            has(t, "коротк", "средний", "средним", "длинн") -> {
                val leg = if (has(t, "коротк")) 0 else if (has(t, "длинн")) 2 else 1
                want = { s.k.canRoute(it) }
                verb = "${Zone.LEGS[leg]} заход"
                go = { s.k.route(it, leg) }
            }
            has(t, "вираж") -> {
                want = { s.k.canLoop(it) }
                verb = "вираж"
                go = { s.k.loop(it) }
            }
            has(t, "набирайте", "с контролем") && s.k.outs.any { it.asks } -> {
                val o =
                    s.k.outs
                        .filter { it.asks }
                        .let { l ->
                            l.firstOrNull { q -> nums.any { it.second == "${q.num}" } } ?: l.first()
                        }
                s.k.go(o.id)
                return "${o.call}: ${if (o.st == 1) "набор" else "Контроль"}"
            }
            has(t, "разрешение", "ответчик") -> {
                want = { it.ask == Ask.CLEAR }
                verb = "разрешение"
                go = { s.act(it) }
            }
            has(t, "работайте с") -> {
                want = { it.ask == Ask.PASS || it.ask == Ask.BYE }
                verb = "передать"
                go = { s.act(it) }
            }
            has(t, "запасн") -> {
                want = { x.canDivert(it) }
                verb = "на запасной"
                go = {
                    x.divert(it)
                    true
                }
            }
            has(t, "на прямую") -> {
                want = { it.st == St.HOLD }
                verb = "на прямую"
                go = {
                    x.resume(it)
                    true
                }
            }
            has(t, "вперед", "первым заход") -> {
                want = { x.canAhead(it) }
                verb = "вперёд"
                go = {
                    x.ahead(it)
                    true
                }
            }
            has(t, "уменьш", "медленн", "скорость меньше") -> {
                want = { x.canSpeed(it) }
                verb = "медленнее"
                go = {
                    x.speed(it, false)
                    true
                }
            }
            has(t, "максимальн", "ускор", "быстрее") -> {
                want = { x.canSpeed(it) }
                verb = "быстрее"
                go = {
                    x.speed(it, true)
                    true
                }
            }
            has(t, "предварительн") && s.planes.any { it.ask == Ask.TAXI } -> {
                want = { it.ask == Ask.TAXI }
                verb = "предварительный"
                go = { s.act(it) }
            }
            has(t, "после севш") -> {
                want = { s.leader(it) != null }
                verb = "после севшего"
                go = { s.conditional(it) }
            }
            has(t, "занимайте", "исполнительн") && !has(t, "взлет") -> {
                want = { s.canLineup(it) }
                verb = "занять и ждать"
                go = { s.lineup(it) }
            }
            has(t, "взлет") -> {
                want = { it.ask == Ask.TAKEOFF }
                verb = "взлёт"
                go = { s.act(it) }
            }
            has(t, "посадк", "садитесь") -> {
                want = { it.ask == Ask.LAND }
                verb = "посадка"
                go = { s.act(it) }
            }
            has(t, "пересек") -> {
                want = { it.ask == Ask.CROSS }
                verb = "пересечь"
                go = { s.act(it) }
            }
            has(t, "облив", "облить", "облейте") -> {
                want = { it.ask == Ask.ICE }
                verb = "облив"
                go = { s.act(it) }
            }
            has(t, "тягач") -> {
                want = { it.ask == Ask.TUG || it.ask == Ask.STUCK }
                verb = "тягач"
                go = { s.act(it) }
            }
            stand != null -> {
                want = { p -> s.options(p).any { q -> q.id.filter(Char::isDigit) == stand } }
                verb = "стоянка $stand"
                go = { p ->
                    s.options(p)
                        .firstOrNull { it.id == stand }
                        .let {
                            it ?: s.options(p).first { q -> q.id.filter(Char::isDigit) == stand }
                        }
                        .let {
                            s.setStand(p, it)
                            true
                        }
                }
            }
            has(t, "запуск") && s.planes.any { it.ask == Ask.START } -> {
                want = { it.ask == Ask.START }
                verb = "запуск"
                go = { s.act(it) }
            }
            has(t, "букси", "выталк") -> {
                want = { it.ask == Ask.PUSH }
                verb = "выталкивание"
                go = { s.act(it) }
            }
            has(t, "рулите") -> {
                want = { it.ask == Ask.TAXI }
                verb = "руление"
                go = { s.act(it) }
            }
            has(t, "ближайш", "стоянк") -> {
                want = { it.ask == Ask.STAND }
                verb = "ближайшая стоянка"
                go = { s.act(it) }
            }
            has(t, "стойте", "остановитесь", "стоп") -> {
                want = { (it.st == St.TAXI_IN || it.st == St.TAXI_OUT) && !it.waiting }
                verb = "стоп"
                go = {
                    s.toggleHold(it)
                    true
                }
            }
            has(t, "продолжайте") -> {
                want = { it.waiting }
                verb = "продолжайте"
                go = {
                    s.toggleHold(it)
                    true
                }
            }
            else -> return "Не понял команду"
        }
        // Кому: по номеру, потом по имени авиакомпании, иначе — если подходит только один.
        val named =
            s.planes.filter { p ->
                val c = p.airline.call.lowercase().replace('ё', 'е')
                words.any { w ->
                    w.length > 3 && c.split("-", " ").any { q -> q.take(4) == w.take(4) }
                }
            }
        val byNum =
            s.planes.filter { p ->
                calls.any { c -> c == "${p.num}" || c.length == 2 && "${p.num}".endsWith(c) }
            }
        val pool =
            if (byNum.isNotEmpty()) byNum else if (named.isNotEmpty()) named else s.planes.toList()
        val fit = pool.filter { want!!(it) }
        if (fit.isEmpty())
            return if (byNum.isEmpty() && calls.isNotEmpty()) "Борта ${calls[0]} нет"
            else "Сейчас нельзя: $verb"
        if (fit.size > 1 && byNum.isEmpty()) return "Уточните борт: $verb"
        val p = fit.first()
        return if (go(p)) "${p.call}: $verb" else "${p.code}: пока нельзя"
    }
}
