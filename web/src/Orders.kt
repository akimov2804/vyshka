package ru.akimov.podhod.web

import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Scene
import ru.akimov.podhod.view.WAYS

class Order(val text: String, val color: String = "", val keep: Boolean = false, val go: () -> Unit)

/** Everything that can be said to the chosen aircraft now. The same list as Controls in ui/Shift.kt. */
fun orders(sim: Sim, scene: Scene, a: Plane, pick: (Int) -> Unit): List<Order> {
    val b = ArrayList<Order>()
    val x = sim.x
    val y = sim.y
    val none = (a.ask == Ask.STAND || a.ask == Ask.MOVE) && sim.options(a).isEmpty()
    if (none)
        sim.holder(a)?.let { h ->
            b +=
                if (h.ask == Ask.PUSH) Order("Вытолкнуть ${h.code}", "main", true) { sim.act(h) }
                else Order("Показать ${h.code}", keep = true) { pick(h.id) }
        }
    else if (a.mute) {
        b += Order("Зелёный", "good") { x.lamp(a, true) }
        b += Order("Красный", "loss") { x.lamp(a, false) }
    } else if (a.ask == Ask.STAND || a.ask == Ask.MOVE) b += Order("Ближайшая", "main") { sim.act(a) }
    else if (a.ask != Ask.NONE) b += Order(a.ask.ru, if (Coach.block(sim, a) == null) "main" else "") { sim.act(a) }
    if (sim.canLineup(a)) b += Order("Исполнительный") { sim.lineup(a) }
    if (sim.leader(a) != null) b += Order("После севшего") { sim.conditional(a) }
    // A button names only what makes its route different from the others.
    val all = scene.ways.map { it.name.split(" → ") }
    val diff = all.map { n -> n.filter { q -> q != "M" && q != "перрон" && all.any { q !in it } } }
    scene.ways.forEachIndexed { i, w ->
        val d = diff[i]
        val name =
            if (d.isEmpty()) "Прямо"
            else if (diff.count { it.firstOrNull() == d[0] } == 1) "Через ${d[0]}" else d.joinToString(", ")
        b += Order(name, listOf("way1", "way2", "way3")[i % WAYS.size]) { sim.take(a, w) }
    }
    for ((e, k) in sim.z.exits(a)) b +=
        Order("Съезд ${sim.z.name(a, e)}" + if (a.want === e) " ✓" else "", listOf("good", "warn", "loss")[k.coerceIn(0, 2)]) {
            sim.z.pick(a, e)
        }
    if (sim.z.canGrass(a)) b += Order("На грунтовую", "warn") { sim.z.grass(a) }
    if (y.canHurry(a)) b += Order("Освободить быстрее", "main") { y.hurry(a) }
    if (y.canCont(a)) b += Order("Продолжайте заход") { y.cont(a) }
    if (y.mid(a) != null) b += Order("От перемычки") { y.goMid(a) }
    if (sim.v.canGap(a)) b += Order("Просить окно") { sim.v.gap(a) }
    sim.v.rival(a)?.let { q -> b += Order("Пропустить ${q.code}") { sim.v.yieldTo(a) } }
    sim.v.bound(a)?.let { q -> b += Order("Граница ${q.first}") { sim.v.limit(a) } }
    if (a.st == St.HOLD && !sim.v.burning(a)) b += Order("На прямую", "main") { x.resume(a) }
    if (a.st == St.STAND && a.fuelWait) b += Order("Заправить первым", "main") { x.first(a) }
    if (x.canAhead(a)) b += Order("Вперёд соседа") { x.ahead(a) }
    if (x.canSpeed(a)) {
        b += Order("Быстрее") { x.speed(a, true) }
        b += Order("Медленнее") { x.speed(a, false) }
    }
    if (x.canHold(a)) b += Order("Пусть кружит") { x.hold(a) }
    if (a.st == St.FINAL && !a.mute) b += Order("Второй круг") { sim.goAround(a) }
    if (x.canDivert(a)) b += Order("На запасной") { x.divert(a) }
    if ((a.st == St.TAXI_IN || a.st == St.TAXI_OUT) && a.ask == Ask.NONE)
        b += Order(if (a.waiting) "Ехать" else "Стоп", keep = true) { sim.toggleHold(a) }
    return b
}
