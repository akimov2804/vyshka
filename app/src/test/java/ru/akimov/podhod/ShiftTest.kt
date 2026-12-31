package ru.akimov.podhod

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.akimov.podhod.engine.*

class ShiftTest {
    private val all = Rule.values().toSet()

    private fun sim(n: Int) =
        World.airports[n % World.airports.size].let { a ->
            Sim(
                a,
                1 + n % 5,
                240.0,
                n * 31L,
                rules = if (n % 3 == 0) Rule.active(1, n * 7) else all,
                night = n % 4 == 0,
                setup =
                    Setup(
                        full = n % 2 == 0,
                        seats = if (n % 3 == 1) 1 + n * 7 % 31 else Seat.ALL,
                        risk = true,
                        adapt = true,
                    ),
            )
        }

    /** Нажимает наугад, но только через запись команд, как это делает экран. */
    private fun poke(s: Sim, r: Random) {
        val a = s.planes.randomOrNull(r)
        val id = a?.id ?: 0
        when (r.nextInt(30)) {
            0 -> s.ink.cmd("lineup", id)
            1 -> s.ink.cmd("hold", id)
            2 -> s.planes.firstOrNull { it.st == St.HOLD }?.let { s.ink.cmd("resume", it.id) }
            3 -> s.ink.cmd("fast", id)
            4 -> s.ink.cmd("slow", id)
            5 -> s.ink.cmd("halt", id)
            6 -> s.ink.cmd("btn", 0)
            7 -> s.ink.cmd("turn")
            8 -> s.ink.cmd("flip")
            9 -> s.cars.firstOrNull()?.let { s.ink.cmd("car", it.id) }
            10 -> s.ink.cmd("cont", id)
            11 -> s.ink.cmd("cancel", id)
            12 -> s.ink.cmd("exit", id, "0")
            13 -> s.freshReadbacks.lastOrNull()?.let { s.ink.cmd("wrong", it.plane.id) }
            14 -> a?.let { p -> s.ways(p).lastOrNull()?.let { s.ink.cmd("way", id, it.name) } }
            15 -> s.ink.cmd("voice", 0, "посадку разрешаю")
            16 -> s.ink.cmd("ahead", id)
            17 ->
                a?.let { p -> s.options(p).randomOrNull(r)?.let { s.ink.cmd("stand", id, it.id) } }
            18 -> s.ink.cmd("around", id)
            19 -> s.ink.cmd("sky", id, "${r.nextInt(3)}")
            20 -> s.ink.cmd("loop", id)
            21,
            22 -> s.k.outs.firstOrNull()?.let { s.ink.cmd("out", it.id) }
            else ->
                s.planes
                    .filter { it.ask != Ask.NONE && (it.ask != Ask.LAND || it.eta < 14) }
                    .randomOrNull(r)
                    ?.let { s.ink.cmd("act", it.id) }
        }
    }

    private fun print(s: Sim) =
        "${s.time} ${s.over} ${s.rep.landed} ${s.rep.departed} ${s.rep.goAround} ${s.rep.danger} ${s.rep.bonus} ${s.u.risk} ${s.rep.notes} ${s.tape.size} " +
            s.planes.joinToString { "${it.code} ${it.st} ${it.ask} ${it.p.x} ${it.p.y} ${it.s}" }

    /** Смена, продолженная по записи, совпадает с исходной до последней цифры. */
    @Test
    fun resumed() {
        for (n in 1..60) {
            val a = sim(n)
            val r = Random(n)
            val stop = 2000 + r.nextInt(9000)
            var g = 0
            while (!a.over && a.ink.steps < stop && g++ < 40000) {
                a.dialog?.let { a.ink.cmd("say", r.nextInt(it.node.choices.size)) }
                a.step(Replay.TICK)
                if (g % 23 == 0) poke(a, r)
            }
            val b = sim(n)
            b.ink.replay(a.ink.code())
            assertEquals("смена $n, ${a.airport.name}", print(a), print(b))
            assertEquals(a.ink.code(), b.ink.code())
        }
    }

    /** Ни одна смена не падает, не зависает и не считает лишнего. */
    @Test
    fun played() {
        for (n in 1..150) {
            val s = sim(n)
            val r = Random(n)
            var g = 0
            while (!s.over && g++ < 40000) {
                s.dialog?.let { it.choose(r.nextInt(it.node.choices.size), s) }
                s.step(0.05)
                if (g % 20 == 0) bot(s)
                // Карта неба рисует всех, кто есть на смене.
                if (g % 7 == 0) {
                    for (a in s.planes) s.k.at(a)?.let {
                        assertTrue(!it.first.x.isNaN() && !it.second.isNaN())
                    }
                    for (o in s.k.outs) s.k.cross(o)
                }
            }
            assertTrue("смена $n не кончилась", s.over)
            assertTrue(s.rep.score in 0..100)
            assertTrue(s.planes.none { it.p.x.isNaN() })
        }
    }

    /** Попутный ветер закрывает полосу, смена направления открывает. */
    @Test
    fun wind() {
        val s =
            Sim(
                World.airport("oms"),
                1,
                300.0,
                5,
                events = false,
                variant = 0,
                rules = setOf(Rule.WIND),
            )
        s.windAt = 60.0
        while (s.time < 75) s.step(Replay.TICK)
        val a = s.putFinal("A320", 10.0)
        assertTrue(s.v.against(a, s.rwLand))
        s.turnField()
        assertTrue(!s.v.against(a, s.rwLand))
    }

    /** Пока на полосе борт без разрешения на взлёт, посадку не дать. */
    @Test
    fun occupied() {
        val s =
            Sim(
                World.airport("oms"),
                1,
                300.0,
                5,
                variant = 0,
                rules = setOf(Rule.LINEUP),
                setup = Setup(quiet = true),
            )
        val d = s.putHold("A320")
        while (d.ask != Ask.TAKEOFF && s.time < 20) s.step(Replay.TICK)
        val a = s.putFinal("A320", 12.0)
        assertTrue(s.u.shut(a) == null)
        s.lineup(d)
        s.step(Replay.TICK)
        assertTrue(s.u.shut(a) != null)
        assertTrue(!s.act(a))
    }

    /** Сохранение читается обратно без потерь. */
    @Test
    fun saved() {
        val c = Career()
        c.exp = 321
        c.money = 12.5
        c.seats = 12
        c.hour = 3
        c.full = false
        c.exams += "kzn"
        c.at["oms"] = 4
        assertEquals(c.save(), Career.load(c.save()).save())
    }

    /** Где полоса одна, экипаж не может перепутать её с другой. */
    @Test
    fun oneRunway() {
        for (n in 1..40) {
            val s =
                Sim(World.airport("oms"), 4, 240.0, n * 7L, rules = all, setup = Setup(full = true))
            val id = s.rwLand.id
            val r = Random(n)
            var g = 0
            while (!s.over && g++ < 6000) {
                s.dialog?.let { it.choose(0, s) }
                s.step(0.04)
                if (g % 20 == 0) bot(s)
                assertTrue(s.planes.none { it.badRw })
                assertTrue(
                    s.readbacks.none { it.wrong && "ВПП" in it.heard && "посадка" in it.heard }
                )
            }
        }
    }

    /** Особый борт сам говорит, что случилось, и стоит в очереди выше обычных. */
    @Test
    fun rank() {
        val s =
            Sim(
                World.airport("oms"),
                1,
                300.0,
                5,
                events = false,
                rules = setOf(Rule.HOLD),
                variant = 0,
            )
        val a = s.putFinal("A320", 20.0)
        val b = s.putFinal("A320", 34.0)
        s.w.put(b, Flags.of("gear"))
        assertTrue(s.w.rank(b) > s.w.rank(a))
        assertTrue(b.deadline > 0)
        assertEquals(
            "ABC",
            World.airport("oms").build(1).gates.map { it.second }.sorted().joinToString(""),
        )
    }

    /** Каждый уровень можно пройти, и оценка у него есть. */
    @Test
    fun levels() {
        for (a in Levels.ports) for (l in Levels.of(a)) {
            val s = l.sim()
            var g = 0
            while (!s.over && g++ < 40000) {
                s.dialog?.let { it.choose(0, s) }
                s.step(0.05)
                if (g % 14 == 0) bot(s)
            }
            assertTrue("${l.id} не кончился", s.over)
            assertTrue("${l.id}: ${s.rep.score}", l.grade(s) in 1..5)
            assertTrue("${l.id}: пусто", s.rep.handled > 1)
        }
    }

    /** Перемотка: смена с середины записи та же, что была тогда. */
    @Test
    fun rewound() {
        val a = sim(6)
        val r = Random(4)
        var g = 0
        var mark = ""
        while (!a.over && a.ink.steps < 9000 && g++ < 40000) {
            a.dialog?.let { a.ink.cmd("say", 0) }
            if (a.ink.steps == 5000 && mark == "") mark = print(a)
            a.step(Replay.TICK)
            if (g % 23 == 0) poke(a, r)
        }
        val b = sim(6)
        b.ink.replay(a.ink.code(), 5000)
        assertEquals(mark, print(b))
        b.ink.cmd("back", 1)
        assertEquals(1, b.rep.rewinds)
    }

    /** Маршруты: чем длиннее, тем позже посадка, а борт без ответа летит сам. */
    @Test
    fun sky() {
        val s =
            Sim(
                World.airport("oms"),
                1,
                300.0,
                5,
                events = false,
                rules = setOf(Rule.AIRWAY),
                variant = 0,
            )
        val a = s.spawn()
        assertEquals(Ask.AIRWAY, a.ask)
        assertTrue(s.k.eta(a, 2) > s.k.eta(a, 1) && s.k.eta(a, 1) > s.k.eta(a, 0))
        s.k.route(a, 2)
        assertEquals(2, a.leg)
        while (a.ask != Ask.LAND && s.time < 90) s.step(Replay.TICK)
        assertTrue(!a.app)
        assertTrue(a.eta <= Zone.HAND)
    }

    /** Обучение можно пройти от начала до конца. */
    @Test
    fun lesson() {
        val t =
            Tutorial(
                Sim(
                    World.airports[0],
                    1,
                    1e9,
                    7,
                    events = false,
                    tutorial = true,
                    variant = 0,
                    setup = Setup(full = true),
                )
            )
        var g = 0
        while (!t.finished && g++ < 40000) {
            if (t.step.pause) t.advance() else t.sim.step(Replay.TICK)
            t.update(null)
            if (g % 60 == 0)
                t.ac?.let { a ->
                    if (t.step.text.contains("«Исполнительный»")) t.sim.lineup(a) else t.sim.act(a)
                }
        }
        assertTrue("застряли на шаге: ${t.step.text}", t.finished)
    }
}
