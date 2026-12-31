package ru.akimov.podhod.engine

import kotlin.math.*
import kotlin.random.Random

/** Борт в зоне подхода. Координаты в километрах, высота в метрах. */
class Fly(
    val id: Int,
    val air: Airline,
    val num: Int,
    val type: AcType,
    var x: Double,
    var y: Double,
    var hdg: Double,
    var alt: Double,
    var spd: Double,
    val dep: Gate?,
) {
    val code = "${air.code}$num"
    val call = "${air.call} $num"
    var toHdg = hdg
    var toAlt = alt
    var toSpd = spd
    /** Точка, куда велели лететь: борт сам подправляет курс. */
    var goal: V? = null
    var ils = false
    var onPath = false
    var told = false
    var gone = false
    var born = 0.0
    var alarm = 0.0
    var near = false
    var turned = false
    var orbit = false
    val hit = HashSet<Int>()
}

class Gate(val name: String, val x: Double, val y: Double)

/**
 * Рабочее место «Подход»: собрать прилетающих с разных сторон в одну цепочку и вывести вылетевших.
 * Время идёт в шесть раз быстрее настоящего.
 */
class Approach(
    val density: Int,
    val length: Double,
    seed: Long,
    night: Boolean = false,
    english: Boolean = false,
    /** Номер полосы своей Вышки: тогда вылеты приходят с неё. */
    val tower: String? = null,
) {
    /** Борт в восьми километрах и передан: дальше его ведёт Вышка. */
    var onTower: ((Fly, Double) -> Unit)? = null
    val w = 36.0
    val h = 54.0
    val rnd = Random(seed)
    var time = 0.0
    var over = false
    private var ids = 1
    val list = ArrayList<Fly>()
    val log = ArrayList<Pair<Double, String>>()
    /** Садятся вдоль этого курса: ветер выбирает, с какого конца. */
    val land = if (rnd.nextBoolean()) 20.0 else 200.0
    val rx = 18.0
    val ry = 27.0
    val dir = V(sin(Math.toRadians(land)), -cos(Math.toRadians(land)))
    val gates =
        listOf(
            Gate("АРСЕН", 2.0, 8.0),
            Gate("БУРЯК", 34.0, 6.0),
            Gate("ВЕЛЕС", 2.5, 46.0),
            Gate("ДУБКИ", 33.5, 47.0),
        )
    var landed = 0
    var out = 0
    var lost = 0
    var close = 0
    var missed = 0
    var rough = 0
    var alert = 0
    val notes = ArrayList<String>()
    val storm =
        if (rnd.nextDouble() < 0.5)
            V(rnd.nextDouble(6.0, 30.0), rnd.nextDouble(6.0, 48.0)).let {
                if ((it - V(rx, ry)).len() < 9 || line(it).second < 6) null else it
            }
        else null
    var sx = storm?.x ?: 0.0
    var sy = storm?.y ?: 0.0
    val sr = 4.2
    private val sv = V(rnd.nextDouble(-0.05, 0.05), rnd.nextDouble(-0.05, 0.05))
    private var nextArr = 2.0
    private var nextDep = 22.0
    val runway = tower ?: if (land < 100) "02" else "20"
    val score: Int
        get() {
            val t = landed + out + lost + missed
            return if (t == 0) 0
            else (100.0 * (landed + out) / t - close * 7 - rough * 4).roundToInt().coerceIn(0, 100)
        }

    fun say(s: String) {
        log += time to s
        while (log.size > 60) log.removeAt(0)
    }

    fun get(id: Int?) = list.firstOrNull { it.id == id && !it.gone }

    /** Сколько до торца вдоль прямой и насколько в стороне. */
    fun line(p: V): Pair<Double, Double> {
        val q = p - V(rx, ry)
        return -q.dot(dir) - 1.5 to abs(q.x * dir.y - q.y * dir.x)
    }

    fun step(dt: Double) {
        if (over) return
        time += dt
        if (time > length && list.none { !it.gone } || time > length + 70) {
            over = true
            return
        }
        if (time < length - 25) {
            if (time >= nextArr) {
                nextArr = time + (50.0 - density * 6) * rnd.nextDouble(0.8, 1.2)
                arrive()
            }
            if (tower == null && density > 1 && time >= nextDep) {
                nextDep = time + (62.0 - density * 7) * rnd.nextDouble(0.8, 1.2)
                if (list.none { it.dep != null && time - it.born < 14 }) depart()
            }
        }
        sx += sv.x * dt
        sy += sv.y * dt
        for (a in list) if (!a.gone) move(a, dt)
        watch(dt)
        list.removeAll { it.gone }
    }

    private fun new(x: Double, y: Double, hdg: Double, alt: Double, spd: Double, dep: Gate?): Fly {
        var al = Fleet.airlines.random(rnd)
        var ty = Fleet.types.getValue(al.types.random(rnd))
        while (tower != null && (al.cargo || ty.size == Size.H)) {
            al = Fleet.airlines.random(rnd)
            ty = Fleet.types.getValue(al.types.random(rnd))
        }
        var n = rnd.nextInt(100, 999)
        while (list.any { it.num == n }) n++
        return Fly(ids++, al, n, ty, x, y, hdg, alt, spd, dep).also {
            it.born = time
            list += it
        }
    }

    private fun arrive() {
        val g =
            gates.filter { q -> list.none { hypot(it.x - q.x, it.y - q.y) < 13 } }.randomOrNull(rnd)
                ?: return
        val hdg = heading(V(g.x, g.y), V(rx, ry))
        val a = new(g.x, g.y, hdg, listOf(3900.0, 4500.0).random(rnd), 440.0, null)
        say("${a.call}: Подход, прошёл ${g.name}, высота ${a.alt.toInt()}, на посадку.")
    }

    /** Вылетел со своей Вышки. */
    fun climb(al: Airline, num: Int, ty: AcType) {
        val away = gates.filter { q -> (V(q.x, q.y) - V(rx, ry)).dot(dir) > 0 }.random(rnd)
        val a = Fly(ids++, al, num, ty, rx + dir.x * 2, ry + dir.y * 2, land, 200.0, 330.0, away)
        a.born = time
        list += a
        a.toAlt = 900.0
        a.toSpd = 440.0
        say("${a.call}: Подход, взлёт произвёл, набираю 900, выход на ${away.name}.")
    }

    private fun depart() {
        val away = gates.filter { q -> (V(q.x, q.y) - V(rx, ry)).dot(dir) > 0 }.random(rnd)
        val a = new(rx + dir.x * 2, ry + dir.y * 2, land, 200.0, 330.0, away)
        a.toAlt = 900.0
        a.toSpd = 440.0
        say("${a.call}: Подход, взлёт произвёл, набираю 900, выход на ${away.name}.")
    }

    // ---------- Команды ----------
    fun fly(a: Fly, x: Double, y: Double) {
        if (a.onPath) {
            a.onPath = false
            a.told = false
        }
        a.ils = false
        a.goal = V(x, y)
        a.orbit = false
        a.turned = true
        val hd = heading(V(a.x, a.y), V(x, y))
        say(
            "Вы: ${a.call}, курс ${"%03d".format(((hd / 10).roundToInt() * 10).let { if (it == 0) 360 else it })}."
        )
    }

    fun alt(a: Fly, m: Int) {
        if (a.onPath) return
        a.toAlt = m.toDouble()
        say("Вы: ${a.call}, ${if (m < a.alt) "снижайтесь" else "набирайте"} $m.")
    }

    fun speed(a: Fly, v: Int) {
        a.toSpd = v.toDouble()
        say("Вы: ${a.call}, скорость $v.")
    }

    fun approach(a: Fly) {
        if (a.dep != null) return
        a.ils = true
        val (d, side) = line(V(a.x, a.y))
        say("Вы: ${a.call}, заход на полосу $runway разрешаю.")
        if (d < 5 || side < 25 && a.alt > 1500 && d < 14)
            say("${a.call}: Разрешили, но высоковато будет.")
    }

    fun leave(a: Fly) {
        val g = a.dep ?: return
        a.goal = V(g.x, g.y)
        a.turned = true
        if (a.toAlt < 3000) a.toAlt = 3000.0
        say("Вы: ${a.call}, следуйте на ${g.name}, набирайте 3000.")
    }

    fun tower(a: Fly) {
        if (a.onPath && !a.told) {
            a.told = true
            say("Вы: ${a.call}, работайте со Стартом, 119,0, до свидания.")
        }
    }

    fun canTower(a: Fly) = a.onPath && !a.told && line(V(a.x, a.y)).first < 14

    private fun move(a: Fly, dt: Double) {
        a.goal?.let { g ->
            if (hypot(g.x - a.x, g.y - a.y) < 0.9) {
                a.goal = null
                a.orbit = a.dep == null
            } else a.toHdg = heading(V(a.x, a.y), g)
        }
        // Долетел до точки и ждёт команды: встаёт в вираж.
        if (a.goal == null && a.orbit && !a.ils && !a.onPath) a.toHdg = (a.hdg + 40) % 360
        val (d, side) = line(V(a.x, a.y))
        if (a.ils && !a.onPath) {
            if (d in 4.5..28.0 && side < 9) {
                val q = V(rx, ry) - dir * (1.5 + max(2.0, d - max(2.5, side * 1.1)))
                a.toHdg = heading(V(a.x, a.y), q)
                a.goal = null
            } else if (d < 4.5 && side < 9) {
                a.ils = false
                a.orbit = true
                say("${a.call}: Не успеваем на прямую, заводите заново.")
                alert++
            }
        }
        if (a.ils && !a.onPath && side < 0.9 && d in 4.0..27.0 && abs(turn(a.hdg, land)) < 65) {
            if (a.alt > d * 68 + 420) {
                if (!a.near) {
                    a.near = true
                    say("${a.call}: Слишком высоко для захода, нужно ниже.")
                }
            } else {
                a.onPath = true
                a.goal = null
                say("${a.call}: На прямой, полоса $runway.")
            }
        }
        if (a.onPath) {
            // Доворот к оси и снижение по глиссаде.
            val q = V(a.x - rx, a.y - ry)
            val cross = q.x * dir.y - q.y * dir.x
            a.toHdg = land + (cross * 28).coerceIn(-40.0, 40.0) * 1.0
            a.alt = min(a.alt, max(60.0, d * 56))
            a.toAlt = a.alt
            a.toSpd = min(a.toSpd, if (d < 9) 270.0 else 330.0)
            onTower?.let { f ->
                if (a.told && d < 7.5) {
                    a.gone = true
                    landed++
                    f(a, d / (max(200.0, a.spd) / 3600 * 6))
                    return
                }
            }
            if (d < 0.4) {
                if (!a.told) {
                    missed++
                    a.onPath = false
                    a.ils = false
                    a.near = false
                    a.toAlt = 900.0
                    a.toHdg = land
                    a.toSpd = 330.0
                    say("${a.call}: Старт нас не ждёт, ухожу на второй круг.")
                    notes += "${a.call} не передан Вышке и ушёл на второй круг."
                    alert++
                } else {
                    landed++
                    a.gone = true
                    say("Вышка: ${a.call} сел.")
                }
                return
            }
        }
        val t = turn(a.hdg, a.toHdg)
        a.hdg = (a.hdg + t.coerceIn(-16 * dt, 16 * dt) + 360) % 360
        a.alt += (a.toAlt - a.alt).coerceIn(-75 * dt, 85 * dt)
        a.spd += (a.toSpd - a.spd).coerceIn(-22 * dt, 22 * dt)
        val v = a.spd / 3600 * 6
        a.x += sin(Math.toRadians(a.hdg)) * v * dt
        a.y -= cos(Math.toRadians(a.hdg)) * v * dt
        val g = a.dep
        if (g != null && hypot(g.x - a.x, g.y - a.y) < 3.2) {
            a.gone = true
            if (a.alt >= 2500) {
                out++
                say("${a.call}: ${g.name}, спасибо, до свидания.")
            } else {
                lost++
                notes += "${a.call} вышел через ${g.name} слишком низко, соседи были против."
            }
            return
        }
        if (a.x < -2 || a.x > w + 2 || a.y < -2 || a.y > h + 2) {
            a.gone = true
            lost++
            alert++
            notes += "${a.call} ушёл из зоны без разрешения соседей."
            say("Соседний центр: чей это ${a.code} у нас?")
        }
        if (
            storm != null && hypot(a.x - sx, a.y - sy) < sr * 0.8 && a.alt < 6000 && a.hit.add(-1)
        ) {
            rough++
            alert++
            say("${a.call}: Попали в грозу, сильная болтанка!")
            notes += "${a.call} прошёл через грозу."
        }
    }

    /**
     * Норма: десять километров в стороны, на прямой за Вышкой пять, или триста метров по высоте.
     */
    var pairs: List<Pair<Fly, Fly>> = emptyList()
        private set

    private fun watch(dt: Double) {
        val p = ArrayList<Pair<Fly, Fly>>()
        for (a in list) a.alarm = 0.0
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]
            val b = list[j]
            if (a.gone || b.gone) continue
            val dd = hypot(a.x - b.x, a.y - b.y)
            val dz = abs(a.alt - b.alt)
            // На прямой уже действует норма аэродромного диспетчера.
            val need = if (a.onPath && b.onPath) 5.0 else 10.0
            if (time - max(a.born, b.born) < 5) continue
            if (dz < 290 && dd < need + 2.5) {
                p += a to b
                if (dd < need) {
                    a.alarm = 1.0
                    b.alarm = 1.0
                    if (a.hit.add(b.id)) {
                        b.hit += a.id
                        close++
                        alert++
                        say(
                            "Сближение: ${a.code} и ${b.code}, ${"%.1f".format(dd).replace('.', ',')} км."
                        )
                        notes += "${a.call} и ${b.call} сошлись ближе нормы."
                    }
                }
            }
        }
        pairs = p
    }

    companion object {
        fun heading(a: V, b: V) = (Math.toDegrees(atan2(b.x - a.x, -(b.y - a.y))) + 360) % 360

        fun turn(a: Double, b: Double) = ((b - a + 540) % 360) - 180
    }
}
