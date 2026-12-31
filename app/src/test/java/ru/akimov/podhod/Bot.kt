package ru.akimov.podhod

import kotlin.math.*
import ru.akimov.podhod.engine.*

/** Смена без игрока: бот отдаёт команды с задержкой act секунд. */
fun play(
    ap: Airport,
    d: Int,
    seed: Long,
    act: Double,
    len: Double = 300.0,
    m: Mods = Mods(),
    rules: Set<Rule> = emptySet(),
    alert: Double = 0.9,
    set: Setup = Setup(),
    night: Boolean = false,
    wx: Wx? = null,
): Sim {
    val s = Sim(ap, d, len, seed, m, rules = rules, setup = set, night = night, weather = wx)
    var nx = 0.0
    var g = 0
    while (!s.over && g++ < 40000) {
        s.dialog?.let { it.choose(0, s) }
        s.step(0.05)
        if (act > 0) {
            for (b in s.freshReadbacks) if (
                b.wrong && s.time > b.until - 5 && (b.plane.id * 37 % 100) < alert * 100
            )
                s.reject(b)
            if (s.windTurned && !s.windDone && s.time > s.windAt + 5) s.turnField()
        }
        if (act > 0 && s.time > nx) {
            val did = bot(s)
            nx = s.time + if (did) act else 0.3
        }
    }
    return s
}

/** Одна разумная команда за вызов. Не мастер, но порядок держит. */
fun bot(s: Sim): Boolean {
    val x = s.x
    val y = s.y
    val u = s.u
    u.fail?.let { f ->
        if (u.slow) {
            if (u.run(f.a) < u.v1(f.a)) u.stop(f.a) else u.let(f.a)
            return true
        }
    }
    if (
        y.bars && s.planes.any { it.ask == Ask.TAKEOFF && it.st == St.TAXI_OUT && y.canTakeoff(it) }
    ) {
        y.flip()
        return true
    }
    if (
        s.has(Rule.STOPBAR) &&
            !y.bars &&
            s.planes.none {
                it.ask == Ask.TAKEOFF &&
                    it.st == St.TAXI_OUT &&
                    (s.planes.filter { f -> f.st == St.FINAL }.minOfOrNull { f -> f.eta } ?: 99.0) >
                        9
            }
    ) {
        y.flip()
        return true
    }
    s.planes
        .firstOrNull { it.ask == Ask.AIRWAY && u.mine(it) && s.time - it.askAt > 1.5 }
        ?.let {
            return s.act(it)
        }
    s.planes
        .firstOrNull {
            s.k.canLoop(it) &&
                s.k.gap(it, it.leg) < -2 &&
                s.planes.any { o -> o.st == St.FINAL && o.eta < it.eta }
        }
        ?.let {
            return s.k.loop(it)
        }
    s.k.outs
        .firstOrNull { it.asks && (s.k.cross(it) == null || s.time - it.askAt > 15) }
        ?.let {
            return s.k.go(it.id)
        }
    s.planes
        .firstOrNull { it.ask == Ask.BYE && u.mine(it) }
        ?.let {
            return s.act(it)
        }
    s.planes
        .firstOrNull { y.canHurry(it) && s.planes.any { f -> f.st == St.FINAL && f.eta < 9 } }
        ?.let {
            y.hurry(it)
            return true
        }
    s.planes
        .firstOrNull { y.canCont(it) && it.eta < 4 && s.busy(it.rw, it) }
        ?.let {
            y.cont(it)
            return true
        }
    s.planes
        .firstOrNull { y.mid(it) != null && it.id % 3 == 0 }
        ?.let {
            y.goMid(it)
            return true
        }
    for (i in x.intents) if (i.wrong) {
        x.acts().first().go()
        return true
    }
    x.acts()
        .firstOrNull { !it.text.startsWith("Аня") && "тяжёлым" !in it.text }
        ?.let {
            it.go()
            return true
        }
    x.haz
        .firstOrNull { !it.handled && s.time - it.born > 5 }
        ?.let {
            return x.tap(it.id)
        }
    x.helis
        .firstOrNull { it.asks }
        ?.let { h ->
            val e = s.planes.filter { it.st == St.FINAL }.minOfOrNull { it.eta } ?: 99.0
            if (e > 9 && s.planes.none { it.st == St.TAKEOFF || it.st == St.ROLLOUT })
                return x.tap(h.id)
        }
    val block = x.vipSoon && s.time > x.vipFrom - 12
    val sp = x.stormP
    val stormy = sp != null && (sp - (s.rwLand.a - s.rwLand.d * 30.0)).len() < x.stormR + 12
    if (block || stormy)
        s.planes
            .firstOrNull { x.canHold(it) && it.eta < 14 }
            ?.let {
                x.hold(it)
                return true
            }
    else if (
        (y.works == null || s.time + 5 > y.worksTo) && s.planes.count { it.st == St.FINAL } < 2
    )
        s.planes
            .firstOrNull { it.st == St.HOLD && !s.v.burning(it) && !s.v.sky }
            ?.let {
                x.resume(it)
                return true
            }
    if (y.works != null)
        s.planes
            .firstOrNull {
                x.canHold(it) &&
                    s.time + it.eta in y.worksFrom - 1..y.worksTo + 1 &&
                    it.rwy.group == y.works!!.group
            }
            ?.let {
                x.hold(it)
                return true
            }
    s.planes
        .firstOrNull { it.lost > 0 && s.time - it.lost > 3 }
        ?.let {
            s.toggleHold(it)
            return true
        }
    val fin = s.planes.filter { it.st == St.FINAL }.minByOrNull { it.eta }
    if (fin != null && u.mine(fin) && fin.ask == Ask.LAND && fin.eta < 16) {
        if (u.shut(fin) == null) return s.act(fin)
        if (fin.eta < 5 && y.canCont(fin)) {
            y.cont(fin)
            return true
        }
    }
    for (c in s.cars.toList()) if (!c.on) {
        val e =
            s.planes
                .filter { it.st == St.FINAL && it.rwy.group == c.rw.group }
                .minOfOrNull { it.eta } ?: 99.0
        if (e > 17 && s.planes.none { s.onGroup(it, c.rw.group) } && s.time - c.askAt > 3)
            return s.allow(c)
    }
    s.planes
        .firstOrNull { s.leader(it) != null }
        ?.let { if ((it.id % 2) == 0) return s.conditional(it) }
    s.planes
        .firstOrNull { s.canLineup(it) && s.busy(s.field.dep, it) && it.after == null }
        ?.let { a ->
            val e =
                s.planes
                    .filter { it.st == St.FINAL && it.rwy.group == s.rwDep.group }
                    .minOfOrNull { it.eta } ?: 99.0
            if (e > 20 && s.lineup(a)) return true
        }
    if (s.has(Rule.ROUTE))
        s.planes
            .firstOrNull { it.id % 3 == 0 && it.way == 0 && it.s > 5 && s.ways(it).size > 1 }
            ?.let {
                it.way = 1
                s.take(it, s.ways(it)[1])
                return true
            }
    val q =
        s.planes
            .filter {
                it.ask != Ask.NONE && it.ask != Ask.LAND && u.mine(it) && s.time >= it.silentUntil
            }
            .sortedBy { it.askAt }
    for (a in q) {
        val e = s.planes.filter { it.st == St.FINAL }.minOfOrNull { it.eta } ?: 99.0
        val same = s.rwLand.group == s.rwDep.group
        if (
            a.ask == Ask.TAKEOFF &&
                (a.after != null ||
                    s.busy(s.field.dep, a) ||
                    s.time < s.closedUntil ||
                    (same && e < 9 && a.st != St.LINEUP) ||
                    s.wakeLeft(a) > 0 ||
                    (a.slotFrom > s.time))
        )
            continue
        if (a.ask == Ask.CROSS && (s.busy(a.rw, a) || (s.field.runways[a.rw].land && e < 7)))
            continue
        if (a.ask == Ask.STAND && s.options(a).isEmpty()) continue
        if (
            a.ask == Ask.PUSH &&
                s.planes.any {
                    it !== a &&
                        it.st in listOf(St.TAXI_IN, St.TAXI_OUT, St.PUSH) &&
                        (it.p - a.stand!!.lane).len() < 44
                }
        )
            continue
        if (a.link != null && s.time - a.askAt < 40) continue
        if (
            y.deny(a, a.ask) != null ||
                a.ask == Ask.HANGAR && !s.tailFree(a) ||
                a.ask == Ask.TAKEOFF && y.noTakeoff(a) != null
        )
            continue
        if (a.ask == Ask.MOVE && s.options(a).isEmpty() || a.ask == Ask.ICE && x.treating() >= 2)
            continue
        if (
            a.ask == Ask.TAKEOFF &&
                (block ||
                    x.gust && a.size == Size.S ||
                    sp != null && (sp - s.rwDep.b).len() < x.stormR)
        )
            continue
        return s.act(a)
    }
    return false
}
