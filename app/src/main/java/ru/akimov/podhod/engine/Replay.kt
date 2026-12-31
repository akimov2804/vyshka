package ru.akimov.podhod.engine

/**
 * Запись смены: с чего началась и какие команды отдал игрок на каком шаге. Смена считается
 * одинаково при одинаковом начале, поэтому по записи её можно восстановить до любой секунды. Всё,
 * что игрок делает с аэродромом, идёт через cmd, иначе после восстановления смена разойдётся.
 */
class Replay(private val s: Sim) {
    val list = ArrayList<String>()
    /** Сделанных шагов по 0,02 с. */
    var steps = 0
        internal set

    fun cmd(op: String, id: Int = 0, arg: String = ""): Boolean {
        val a = arg.filter { it !in "|\n~" }
        list += "$steps $op $id $a"
        return run(op, id, a)
    }

    private fun run(op: String, id: Int, arg: String): Boolean {
        val a = s.plane(id)
        fun with(f: (Plane) -> Unit): Boolean {
            if (a == null) return false
            f(a)
            return true
        }
        return when (op) {
            "act" -> a != null && s.act(a)
            "stand" ->
                with { p -> s.stands.firstOrNull { it.id == arg }?.let { s.setStand(p, it) } }
            "lineup" -> a != null && s.lineup(a)
            "after" -> a != null && s.conditional(a)
            "around" -> with { s.goAround(it) }
            "halt" -> with { s.toggleHold(it) }
            "way" -> with { p -> s.ways(p).firstOrNull { it.name == arg }?.let { s.take(p, it) } }
            "trace" -> {
                val w =
                    a?.let {
                        s.z.trace(
                            it,
                            arg.split(";").map { q ->
                                q.split(",").let { (x, y) -> V(x.toDouble(), y.toDouble()) }
                            },
                        )
                    }
                if (w != null) s.take(a, w)
                w != null
            }
            "exit" ->
                with { p -> s.z.exits(p).getOrNull(arg.toInt())?.let { s.z.pick(p, it.first) } }
            "car" -> s.cars.firstOrNull { it.id == id }?.let { s.allow(it) } ?: false
            "tap" -> s.x.tap(id)
            "turn" -> {
                s.turnField()
                true
            }
            "flip" -> {
                s.y.flip()
                true
            }
            "btn" ->
                s.x.acts().getOrNull(id)?.let {
                    it.go()
                    true
                } ?: false
            "wrong" ->
                s.readbacks
                    .lastOrNull { it.plane.id == id && !it.closed }
                    ?.let {
                        s.reject(it)
                        true
                    } ?: false
            "plan" -> {
                s.movePlan(id, arg.toInt())
                true
            }
            "share" -> {
                s.share()
                true
            }
            "say" ->
                s.dialog?.let {
                    it.choose(id, s)
                    true
                } ?: false
            "voice" -> {
                heard = Voice.run(s, arg)
                true
            }
            "grass" -> with { s.z.grass(it) }
            "hurry" -> with { s.y.hurry(it) }
            "cont" -> with { s.y.cont(it) }
            "mid" -> with { s.y.goMid(it) }
            "gap" -> with { s.v.gap(it) }
            "yield" -> with { s.v.yieldTo(it) }
            "limit" -> with { s.v.limit(it) }
            "resume" -> with { s.x.resume(it) }
            "first" -> with { s.x.first(it) }
            "ahead" -> with { s.x.ahead(it) }
            "fast" -> with { s.x.speed(it, true) }
            "slow" -> with { s.x.speed(it, false) }
            "hold" -> with { s.x.hold(it) }
            "divert" -> with { s.x.divert(it) }
            "green" -> with { s.x.lamp(it, true) }
            "red" -> with { s.x.lamp(it, false) }
            "sky" -> a != null && s.k.route(a, arg.toIntOrNull() ?: 0)
            "loop" -> a != null && s.k.loop(a)
            "out" -> s.k.go(id)
            // Смену перемотали и играют заново с этого места.
            "back" -> {
                s.rep.rewinds = id
                true
            }
            "cancel" -> with { s.u.cancel(it) }
            "stop" -> with { s.u.stop(it) }
            else -> false
        }
    }

    /** Что ответил разбор голоса на последнюю фразу. */
    var heard = ""
        private set

    fun code() = "$steps|${list.joinToString("~")}"

    /**
     * Проигрывает запись на только что созданной смене. until — до какого шага, если нужна не вся.
     */
    fun replay(code: String, until: Int = Int.MAX_VALUE) {
        val end = minOf(code.substringBefore('|').toIntOrNull() ?: return, until)
        val q = code.substringAfter('|').split("~").filter { it.isNotBlank() }
        var i = 0
        var idle = 0
        while (!s.over) {
            while (i < q.size) {
                val p = q[i].split(" ", limit = 4)
                if (p.size < 4 || p[0].toInt() > steps) break
                list += q[i]
                run(p[1], p[2].toInt(), p[3])
                i++
            }
            if (steps >= end) break
            val was = steps
            s.step(TICK)
            if (steps == was && ++idle > 9) break else if (steps != was) idle = 0
        }
    }

    companion object {
        const val TICK = 0.02
        /** Меняется, когда старая запись новой игрой уже не проигрывается верно. */
        const val ENGINE = 91
    }
}
