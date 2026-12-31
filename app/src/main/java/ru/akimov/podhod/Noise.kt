package ru.akimov.podhod

import kotlin.math.hypot
import kotlin.math.max
import kotlin.random.Random
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Bolt
import ru.akimov.podhod.view.Cam3

/** Слушает смену и решает, что должно звучать: двигатели, шины, погода, сирены. */
class Noise(private val a: Audio, private val sim: Sim) {
    private val was = HashMap<Int, St>()
    private val seen = HashSet<Int>()
    private var struck = -1
    private var boom = -99.0
    private val r = Random(System.nanoTime())
    private val PROPS = setOf("prop", "ga", "an2", "il14", "li2", "il18")
    private var ex = 180.0
    private var ey = 300.0
    private var near = 420.0
    private var yaw = 0.0

    /** Насколько громко слышно точку поля. */
    private fun gain(p: V, up: Double = 0.0): Float {
        val d = hypot(hypot(p.x - ex, p.y - ey), up * 75)
        return (1 / (1 + (d / near) * (d / near) * 2.2)).toFloat()
    }

    private fun pan(p: V): Float {
        val dx = p.x - ex
        val dy = p.y - ey
        val c = kotlin.math.cos(Math.toRadians(yaw))
        val s = kotlin.math.sin(Math.toRadians(yaw))
        return ((dx * c + dy * s) / 220).toFloat().coerceIn(-0.9f, 0.9f)
    }

    fun step(eye: Cam3?, chase: Plane?, paused: Boolean, dark: Float) {
        if (paused) {
            a.calm()
            return
        }
        // На карте слушаем с вышки, в 3D оттуда, где камера.
        if (chase != null) {
            ex = chase.p.x
            ey = chase.p.y
            near = 90.0
            yaw = eye?.yaw?.toDouble() ?: 0.0
        } else if (eye != null) {
            ex = eye.tx.toDouble()
            ey = eye.tz.toDouble()
            near = max(110.0, eye.dist * 0.55)
            yaw = eye.yaw.toDouble()
        } else {
            ex = sim.field.w / 2
            ey = sim.field.h / 2
            near = 330.0
            yaw = 0.0
        }
        var taxi = 0f
        var tp = 0f
        var prop = 0f
        var pp = 0f
        var push = 0f
        var bp = 0f
        var fly = 0f
        var fp = 0f
        for (p in sim.planes) {
            val k = p.type.sprite in PROPS
            val g = gain(p.p, p.lift)
            val old = was.put(p.id, p.st)
            when (p.st) {
                St.TAKEOFF ->
                    if (old != null && old != St.TAKEOFF)
                        a.fx(
                            if (k) "prop" else "takeoff",
                            0.95f * max(0.35f, g),
                            pan(p.p),
                            when (p.size) {
                                Size.H -> 0.86f
                                Size.M -> 1f
                                Size.S -> 1.12f
                            },
                        )
                St.ROLLOUT ->
                    if (old == St.FINAL) {
                        a.fx(
                            "screech",
                            0.75f * max(0.3f, g),
                            pan(p.p),
                            0.95f + r.nextFloat() * 0.15f,
                        )
                        if (!k)
                            a.fx(
                                "reverse",
                                0.8f * max(0.3f, g),
                                pan(p.p),
                                if (p.size == Size.H) 0.85f else 1f,
                            )
                    }
                St.TAXI_OUT -> if (old == St.PUSH) a.fx("spool", 0.4f * g, pan(p.p))
                St.PUSH ->
                    if (g * 0.16f > push) {
                        push = g * 0.16f
                        bp = pan(p.p)
                    }
                else -> {}
            }
            val v =
                when (p.st) {
                    St.TAXI_IN,
                    St.TAXI_OUT -> if (p.spd > 1) 0.3f else 0.16f
                    St.LINEUP,
                    St.ROLLOUT -> 0.26f
                    St.FINAL -> if (p.lift < 0.9) 0.42f else 0f
                    else -> 0f
                } * g
            if (p.st == St.FINAL && !k) {
                if (v > fly) {
                    fly = v
                    fp = pan(p.p)
                }
            } else if (k) {
                if (v > prop) {
                    prop = v
                    pp = pan(p.p)
                }
            } else if (v > taxi) {
                taxi = v
                tp = pan(p.p)
            }
        }
        for (h in sim.z.hops) {
            val v =
                (if (h.st == 3 || h.st == 7) 0f else if (h.st == 5) 0.5f else 0.34f) *
                    gain(h.p, h.lift)
            if (v > prop) {
                prop = v
                pp = pan(h.p)
            }
        }
        a.loop("taxi_l", max(taxi, fly), if (fly > taxi) fp else tp, if (fly > taxi) 0.8f else 1f)
        a.loop("prop_l", prop, pp)
        a.loop("beep_l", push, bp)
        var heli = 0f
        var hp = 0f
        for (h in sim.x.helis) if (h.st != 2) {
            val v = 0.5f * gain(h.p, 0.2)
            if (v > heli) {
                heli = v
                hp = pan(h.p)
            }
        }
        a.loop("heli_l", heli, hp)
        val c = sim.z.crash
        var siren = 0f
        var foam = 0f
        if (c != null && c.stage == 2) {
            val t = c.trucks.firstOrNull()
            siren = if (t != null && (t - c.p).len() > 34) 0.5f * gain(t) else 0.1f
            if (c.fire > 0 && t != null && (t - c.p).len() < 34) foam = 0.4f * gain(c.p)
        } else if (sim.planes.any { "amb" in it.once && it.st == St.STAND && sim.time < it.doneAt })
            siren = 0.09f
        a.loop("siren_l", siren)
        a.loop("foam_l", foam)
        for (h in sim.x.haz) if (seen.add(h.id))
            when (h.kind) {
                "dog" -> a.fx("dog", 0.5f * max(0.4f, gain(h.p)), pan(h.p))
                "moose" -> a.fx("birds", 0.25f, pan(h.p))
            }
        for (q in sim.cars) if (q.on && q.kind == "Орнитолог" && sim.time - boom > 5) {
            boom = sim.time
            a.fx(if (r.nextBoolean()) "gun" else "birds", 0.5f * max(0.4f, gain(q.p)), pan(q.p))
        }
        // Погода и время суток.
        val wx = sim.wx
        val rain = if (wx == Wx.RAIN) 0.34f else if (wx == Wx.STORM) 0.42f else 0f
        val amb = a.ambient
        a.loop("rain_l", if (amb) rain else 0f)
        a.loop(
            "wind_l",
            if (!amb) 0f
            else if (sim.x.gust) 0.55f else if (wx == Wx.STORM || wx == Wx.SNOW) 0.3f else 0.07f,
        )
        a.loop("night_l", if (amb && rain == 0f && wx != Wx.SNOW) 0.3f * dark else 0f)
        a.loop("day_l", if (amb && rain == 0f && wx != Wx.SNOW) 0.3f * (1 - dark) else 0f)
        if (wx == Wx.STORM) { // Гром приходит вслед за вспышкой.
            val w = (System.nanoTime() / 1e9 % 10000).toFloat()
            val i = Bolt.index(w)
            if (i != struck && w - Bolt.at(i) > 1.4f) {
                val late = w - Bolt.at(i) > 3f
                struck = i
                if (!late)
                    a.fx(
                        if (r.nextBoolean()) "thunder1" else "thunder2",
                        0.4f + r.nextFloat() * 0.4f,
                        r.nextFloat() - 0.5f,
                        0.9f + r.nextFloat() * 0.2f,
                    )
            }
        }
    }
}
