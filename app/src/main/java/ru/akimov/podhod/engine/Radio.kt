package ru.akimov.podhod.engine

/** Радиообмен с выбором ответа. Пока открыт разговор, время на аэродроме стоит. */
class Choice(
    val say: String,
    val next: String? = null,
    val act: (Sim, Plane) -> Unit = { _, _ -> },
)

class Node(val id: String, val from: String, val text: String, val choices: List<Choice>)

class RadioEvent(
    val id: String,
    val title: String,
    val minDensity: Int,
    val pick: (Sim) -> Plane?,
    val nodes: List<Node>,
    val begin: (Sim, Plane) -> Unit = { _, _ -> },
)

class Dialog(val ev: RadioEvent, val ac: Plane, var node: Node) {
    private fun fill(s: String, sim: Sim) =
        s.replace("{cs}", ac.call)
            .replace("{ap}", sim.airport.call)
            .replace("{rw}", sim.rwLand.id)
            .let { sim.airport.speak(it) }

    fun from(sim: Sim) = fill(node.from, sim)

    fun text(sim: Sim) = fill(node.text, sim)

    fun option(c: Choice, sim: Sim) = fill(c.say, sim)

    fun choose(i: Int, sim: Sim) {
        if (sim.dialog !== this) return
        val c = node.choices[i]
        sim.say(Who.ATC, sim.airport.call, option(c, sim))
        c.act(sim, ac)
        val n = c.next?.let { id -> ev.nodes.first { it.id == id } }
        if (n == null) {
            sim.dialog = null
            return
        }
        node = n
        sim.say(if (n.from == "{cs}") Who.PILOT else Who.INFO, from(sim), text(sim))
    }
}

object Radio {
    private fun fin(s: Sim) =
        s.planes
            .filter { it.st == St.FINAL && it.trouble == null && !it.mute && it.eta > 13 }
            .minByOrNull { it.eta }

    private fun near(s: Sim) =
        s.planes
            .filter { it.st == St.FINAL && it.trouble == null && !it.mute && it.eta in 6.0..14.0 }
            .minByOrNull { it.eta }

    private fun taxi(s: Sim) =
        s.planes
            .filter { it.st == St.TAXI_OUT && it.trouble == null && it.ask == Ask.NONE }
            .randomOrNull(s.rnd)

    private fun hold(s: Sim) =
        s.planes
            .filter {
                it.ask == Ask.TAKEOFF &&
                    it.st == St.TAXI_OUT &&
                    it.after == null &&
                    it.trouble == null
            }
            .randomOrNull(s.rnd)

    /** Срочный борт: успеть поставить на стоянку за sec секунд. */
    internal fun urgent(
        a: Plane,
        kind: String,
        s: Sim,
        sec: Double,
        ok: String,
        okPts: Int,
        bad: String,
        badPts: Int,
    ) {
        a.trouble = kind
        a.deadline = s.time + sec
        a.onSafe = { x -> x.note(ok, okPts) }
        a.onLate = { x ->
            x.note(bad, badPts)
            x.say(Who.ALERT, a.call, bad)
        }
    }

    val all =
        listOf(
            RadioEvent(
                "birds",
                "Птицы у полосы",
                1,
                { near(it) },
                listOf(
                    Node(
                        "a",
                        "Орнитолог",
                        "Вышка, стая чаек поднялась прямо у торца {rw}. На прямой {cs}.",
                        listOf(
                            Choice("{cs}, у торца птицы, уходите на второй круг.", "b") { s, a ->
                                s.goAround(a)
                                s.rep.goAround--
                                s.close(16.0, "Птицы у полосы")
                            },
                            Choice("{cs}, у торца птицы, решение за вами.", "c"),
                            Choice("Принял. Пусть садится.") { s, a -> strike(s, a) },
                        ),
                    ),
                    Node(
                        "b",
                        "Орнитолог",
                        "Включаю пушки. Полминуты, и можно работать.",
                        listOf(
                            Choice("Понял, полосу придержу.") { s, _ ->
                                s.note("Стаю у торца разогнали, никто не пострадал.", 5)
                            }
                        ),
                    ),
                    Node(
                        "c",
                        "{cs}",
                        "Вижу стаю, ниже нас. Ухожу на второй круг.",
                        listOf(
                            Choice("{cs}, понял, второй круг.") { s, a ->
                                s.goAround(a)
                                s.rep.goAround--
                                s.note("${a.call}: предупредили о птицах, экипаж решил сам.", 4)
                            }
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "radio",
                "Борт не отвечает",
                2,
                { fin(it) },
                listOf(
                    Node(
                        "a",
                        "Помощник",
                        "{cs} на прямой, на вызовы не отвечает. Похоже, отказ связи.",
                        listOf(
                            Choice("Дайте ему зелёный прожектором: посадка разрешена.", "b") { s, a
                                ->
                                a.silentUntil = 0.0
                                a.cleared = true
                                a.ask = Ask.NONE
                                s.note("${a.call}: посадку разрешили световым сигналом.", 6)
                            },
                            Choice("Дайте красный прожектор, пусть уходит.", "c") { s, a ->
                                s.goAround(a)
                                s.rep.goAround--
                            },
                            Choice("Продолжайте вызывать.", "d"),
                        ),
                    ),
                    Node(
                        "b",
                        "Помощник",
                        "Покачал крыльями. Увидел.",
                        listOf(Choice("Отлично. Встретьте его машиной сопровождения.")),
                    ),
                    Node(
                        "c",
                        "Помощник",
                        "Ушёл. На втором круге связь у них восстановилась.",
                        listOf(Choice("Хорошо, работаем дальше.")),
                    ),
                    Node(
                        "d",
                        "Помощник",
                        "Молчит. Без разрешения он сядет или уйдёт, как решит сам.",
                        listOf(
                            Choice("Тогда зелёный прожектор, быстро.") { _, a ->
                                a.silentUntil = 0.0
                                a.cleared = true
                                a.ask = Ask.NONE
                            }
                        ),
                    ),
                ),
            ) { s, a ->
                a.silentUntil = s.time + 60
            },
            RadioEvent(
                "drone",
                "Беспилотник у полосы",
                2,
                { near(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "{ap}, {cs}, на прямой. Слева что-то висит, похоже на квадрокоптер, метрах в двухстах.",
                        listOf(
                            Choice("{cs}, уходите на второй круг. Полосу закрываю.", "b") { s, a ->
                                s.goAround(a)
                                s.rep.goAround--
                                s.close(24.0, "Беспилотник у полосы")
                            },
                            Choice("{cs}, посадку продолжаете?", "c"),
                            Choice("{cs}, информацию принял, полоса свободна.") { s, a ->
                                risk(s, a)
                            },
                        ),
                    ),
                    Node(
                        "b",
                        "Охрана",
                        "Вышка, выехали. Полчаса не обещаю, но быстро.",
                        listOf(
                            Choice("Понял. Прилёт держу в воздухе.") { s, _ ->
                                s.note(
                                    "Из-за беспилотника полосу закрыли сразу. Оператора задержали у ограды.",
                                    6,
                                )
                            }
                        ),
                    ),
                    Node(
                        "c",
                        "{cs}",
                        "Он ниже нас и в стороне. Готовы продолжить, решение за вами.",
                        listOf(
                            Choice("{cs}, уходите на второй круг. Полосу закрываю.", "b") { s, a ->
                                s.goAround(a)
                                s.rep.goAround--
                                s.close(24.0, "Беспилотник у полосы")
                            },
                            Choice("{cs}, продолжайте заход, посадку разрешаю.") { s, a ->
                                a.cleared = true
                                a.ask = Ask.NONE
                                risk(s, a)
                            },
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "laser",
                "Лазер в кабину",
                1,
                { near(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "{ap}, нас слепят зелёным лазером справа! Второй пилот ничего не видит.",
                        listOf(
                            Choice("{cs}, понял. Продолжите заход или уходите?", "b"),
                            Choice("{cs}, терпите, осталось немного.") { s, _ ->
                                s.note("Ослеплённому экипажу предложили терпеть. Разбор будет.", -5)
                            },
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Командир видит полосу, продолжаем.",
                        listOf(
                            Choice(
                                "Всем бортам: на прямой лазер, справа. Полиция извещена. {cs}, посадку разрешаю."
                            ) { s, a ->
                                a.cleared = true
                                a.ask = Ask.NONE
                                s.note("О лазере предупредили всех, полиция нашла нарушителя.", 5)
                            },
                            Choice("{cs}, продолжайте."),
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "hear",
                "Обратная связь",
                1,
                { taxi(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "Занимаю полосу, {cs}.",
                        listOf(
                            Choice("{cs}, нет! Стойте на предварительном, разрешения не было.") {
                                s,
                                _ ->
                                s.note(
                                    "Поймали чужую команду, принятую экипажем на себя: на полосу никто не выехал.",
                                    6,
                                )
                            },
                            Choice("{cs}, верно.") { s, a ->
                                s.rep.danger++
                                s.note(
                                    "${a.call} выехал на полосу без разрешения, ошибку подтвердили.",
                                    -5,
                                )
                                s.close(12.0, "Посторонний на полосе")
                            },
                            Choice("{cs}, повторите.", "b"),
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Занимаю полосу, {cs}. Вы же нам давали?",
                        listOf(
                            Choice(
                                "{cs}, нет, команда была другому борту. Ждите на предварительном."
                            ) { s, _ ->
                                s.note(
                                    "Поймали чужую команду, принятую экипажем на себя: на полосу никто не выехал.",
                                    5,
                                )
                            },
                            Choice("{cs}, хорошо, занимайте.") { s, _ ->
                                s.rep.danger++
                                s.close(12.0, "Посторонний на полосе")
                            },
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "fod",
                "Предмет на полосе",
                1,
                { hold(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "{ap}, {cs} с предварительного. На полосе что-то лежит, похоже на кусок покрышки.",
                        listOf(
                            Choice("{cs}, спасибо. Полосу закрываю, выезжает осмотр.") { s, _ ->
                                s.close(20.0, "Осмотр полосы")
                                s.note("Обломок покрышки убрали с полосы за двадцать секунд.", 6)
                            },
                            Choice("{cs}, далеко от оси?", "b"),
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Почти на осевой.",
                        listOf(
                            Choice("Закрываю полосу, выезжает осмотр.") { s, _ ->
                                s.close(20.0, "Осмотр полосы")
                                s.note("Обломок покрышки убрали с полосы.", 4)
                            },
                            Choice("Понял, обойдём.") { s, _ ->
                                s.note(
                                    "Обломок оставили на полосе. Следующий борт порезал колесо.",
                                    -9,
                                )
                            },
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "ice",
                "Обледенение",
                2,
                { hold(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "{ap}, {cs}. Долго стоим, на крыле снова лёд. Просим вернуться на обработку.",
                        listOf(
                            Choice("{cs}, понял, машину с жидкостью отправляю прямо к вам.") { s, a
                                ->
                                a.ask = Ask.NONE
                                a.askAt = s.time
                                a.waiting = true
                                s.after(14.0) { a.waiting = false }
                                s.note("${a.call}: крыло обработали прямо у полосы.", 5)
                            },
                            Choice("{cs}, перед вами никого, взлетайте.", "b"),
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Со льдом на крыле не полечу. Командир воздушного судна я.",
                        listOf(
                            Choice("{cs}, вы правы. Отправляю машину.") { s, a ->
                                a.ask = Ask.NONE
                                a.waiting = true
                                s.after(18.0) { a.waiting = false }
                                s.note("Командир отказался лететь со льдом, и был прав.", 1)
                            }
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "lowpass",
                "Проход над полосой",
                2,
                { fin(it) },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "{ap}, {cs}, лампа носовой стойки не горит. Просим пройти низко над полосой, посмотрите снизу, вышло ли колесо.",
                        listOf(
                            Choice("{cs}, проход над полосой разрешаю, смотрим.") { s, a ->
                                a.pass = true
                                a.cleared = true
                                a.ask = Ask.NONE
                                s.note("${a.call}: осмотрели стойку с вышки.", 3)
                            },
                            Choice("{cs}, садитесь так, лампа могла перегореть.", "b"),
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Рисковать не будем. Уходим на круг, готовьте пожарных.",
                        listOf(
                            Choice("{cs}, понял, пожарных поднимаю.") { s, a ->
                                s.around(a, "стойка не подтверждена")
                                s.note(
                                    "${a.call}: проход разрешить не захотели, экипаж решил сам.",
                                    -3,
                                )
                            }
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "abort",
                "Прерванный взлёт",
                1,
                { null },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "Прекращаю взлёт, {cs}! Двигатель не вышел на режим. Останавливаюсь на полосе.",
                        listOf(
                            Choice("{cs}, понял. Полоса ваша, освобождайте, как сможете.", "b"),
                            Choice("{cs}, срочно освобождайте, на прямой борт!", "c") { s, _ ->
                                s.note("Экипаж после прерванного взлёта подгоняли по радио.", -3)
                            },
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Тормоза горячие, постою немного и вернусь по полосе к предварительному.",
                        listOf(
                            Choice("{cs}, хорошо. Пожарные посмотрят колёса.") { s, a ->
                                s.abort(a)
                                s.note("${a.call}: взлёт прерван спокойно, самолёт цел.", 5)
                            }
                        ),
                    ),
                    Node(
                        "c",
                        "{cs}",
                        "Быстрее не могу, колёса горячие.",
                        listOf(Choice("{cs}, понял, стойте.") { s, a -> s.abort(a) }),
                    ),
                ),
            ),
            RadioEvent(
                "strike",
                "Птица в двигателе",
                1,
                { null },
                listOf(
                    Node(
                        "a",
                        "{cs}",
                        "ПАН-ПАН, {cs}. Удар после отрыва, вибрация левого двигателя. Просим немедленный возврат.",
                        listOf(
                            Choice("{cs}, возврат разрешаю, прямая ваша. Пожарных поднимаю.") { s, a
                                ->
                                s.comeBack(a)
                                urgent(
                                    a,
                                    "bird",
                                    s,
                                    105.0,
                                    "${a.call}: вернулся с птицей в двигателе, все целы.",
                                    8,
                                    "${a.call}: возвращался слишком долго.",
                                    -7,
                                )
                            },
                            Choice("{cs}, сможете продолжить полёт?", "b"),
                        ),
                    ),
                    Node(
                        "b",
                        "{cs}",
                        "Не сможем. Возвращаемся.",
                        listOf(
                            Choice("{cs}, понял, возврат разрешаю.") { s, a ->
                                s.comeBack(a)
                                urgent(
                                    a,
                                    "bird",
                                    s,
                                    95.0,
                                    "${a.call}: вернулся с птицей в двигателе, все целы.",
                                    4,
                                    "${a.call}: возвращался слишком долго.",
                                    -7,
                                )
                            }
                        ),
                    ),
                ),
            ),
            RadioEvent(
                "cadet",
                "Курсант заблудился",
                3,
                { it.planes.firstOrNull() },
                listOf(
                    Node(
                        "a",
                        "Борт 02745",
                        "Кто-нибудь… Это 02745, учебный. Я одна, вошла в облака и потеряла ориентировку.",
                        listOf(
                            Choice(
                                "02745, {ap}. Слышу вас хорошо. Смотрите на авиагоризонт, крылья ровно. Получилось?",
                                "b",
                            ),
                            Choice("02745, назовите координаты и курс.", "c"),
                            Choice("02745, это частота Вышки, перейдите на свою.", "d"),
                        ),
                    ),
                    Node(
                        "c",
                        "Борт 02745",
                        "Я не знаю, где я! Приборы крутятся!",
                        listOf(
                            Choice(
                                "02745, координаты не нужны. Только авиагоризонт: крылья ровно, нос на горизонт.",
                                "b",
                            )
                        ),
                    ),
                    Node(
                        "d",
                        "Борт 02745",
                        "Пожалуйста, не отключайтесь. Я не знаю другую частоту.",
                        listOf(
                            Choice(
                                "02745, я остаюсь с вами. Смотрите на авиагоризонт, крылья ровно.",
                                "b",
                            ) { s, _ ->
                                s.rep.bonus -= 2
                            }
                        ),
                    ),
                    Node(
                        "b",
                        "Борт 02745",
                        "Да… Да, ровно. Высота 2500 футов. Руки трясутся.",
                        listOf(
                            Choice(
                                "Вы всё делаете правильно. Держите высоту и медленно вправо на девяносто, без крутого крена.",
                                "e",
                            ),
                            Choice("Хорошо. Теперь быстро разворот на сто восемьдесят.", "g"),
                        ),
                    ),
                    Node(
                        "g",
                        "Борт 02745",
                        "Кренит! Я теряю высоту!",
                        listOf(
                            Choice("Стоп разворот. Крылья ровно. Вот так. Теперь плавно.", "e") {
                                s,
                                _ ->
                                s.rep.bonus -= 3
                            }
                        ),
                    ),
                    Node(
                        "e",
                        "Борт 02745",
                        "Вижу землю! Вижу реку и мост… и мой аэродром, прямо передо мной!",
                        listOf(
                            Choice("Отлично, 02745. Садитесь спокойно, инструктор вас ждёт.") { s, _
                                ->
                                s.note(
                                    "Курсантка на борту 02745 вышла из облаков и села. Она просила передать вам спасибо.",
                                    8,
                                )
                            }
                        ),
                    ),
                ),
            ),
        )

    private fun risk(s: Sim, a: Plane) {
        if (s.rnd.nextDouble() < 0.4)
            s.after(6.0) {
                s.say(Who.PILOT, a.call, "Удар в носовую часть! Садимся. ${a.call}.")
                s.note("${a.call} столкнулся с беспилотником после разрешения продолжать.", -14)
            }
        else s.note("Борту разрешили садиться рядом с беспилотником. Обошлось.", -4)
    }

    private fun strike(s: Sim, a: Plane) {
        s.after(5.0) {
            s.say(Who.PILOT, a.call, "Птицы в двигателе! Садимся. ${a.call}.")
            s.note("${a.call} поймал птиц: о стае не предупредили.", -10)
        }
    }

    fun start(s: Sim): Boolean {
        // Чаще особый борт приходит сам, без окна с разговором.
        if (s.rnd.nextDouble() < 0.7 && s.w.raise()) return true
        val pool =
            all.filter {
                it.id != "abort" &&
                    it.id != "strike" &&
                    it.minDensity <= s.density &&
                    it.id !in s.seenEvents
            }
        val fresh = pool.filter { it.id !in s.skipEvents }
        for (e in (fresh.shuffled(s.rnd) + (pool - fresh.toSet()).shuffled(s.rnd))) {
            val a = e.pick(s) ?: continue
            open(s, e, a)
            return true
        }
        return false
    }

    fun open(s: Sim, e: RadioEvent, a: Plane) {
        e.begin(s, a)
        s.seenEvents += e.id
        val d = Dialog(e, a, e.nodes[0])
        s.dialog = d
        s.say(if (d.node.from == "{cs}") Who.PILOT else Who.INFO, d.from(s), d.text(s))
    }
}
