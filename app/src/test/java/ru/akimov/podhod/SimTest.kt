package ru.akimov.podhod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ru.akimov.podhod.engine.Rule
import ru.akimov.podhod.engine.Setup
import ru.akimov.podhod.engine.Sim
import ru.akimov.podhod.engine.World

/** The engine does not depend on Android, so whole shifts run here in milliseconds. */
class SimTest {
    private fun shift(airport: Int, variant: Int, seed: Long, all: Boolean, calm: Boolean) =
        World.airports[airport].let {
            Sim(
                it,
                it.maxDensity,
                260.0,
                seed,
                variant = variant,
                rules = if (all) Rule.values().toSet() else emptySet(),
                events = false,
                setup = Setup(calm = calm),
            )
        }

    private fun everywhere(calm: Boolean, check: (Sim, String) -> Unit) {
        for ((n, airport) in World.airports.withIndex()) for (variant in
            0 until airport.variants) for (seed in 1L..3L) for (all in listOf(false, true)) check(
            shift(n, variant, seed, all, calm),
            "${airport.id}, layout $variant, seed $seed, all rules $all",
        )
    }

    /** Returns a trace of the shift: same trace, same shift. */
    private fun play(s: Sim, where: String): List<Any> {
        val trace = ArrayList<Any>()
        var steps = 0
        while (!s.over) {
            s.step(0.05)
            if (++steps % 100 == 0) trace.add(s.planes.map { it.p to it.st })
            assertTrue(steps < 20_000, "the shift never ends: $where")
            assertTrue(
                s.planes.all { it.p.x.isFinite() && it.p.y.isFinite() },
                "lost a plane: $where",
            )
        }
        return trace + s.rep.score
    }

    @Test
    fun autopilotIsSafeAtEveryAirport() =
        everywhere(calm = true) { s, where ->
            play(s, where)
            assertEquals(0, s.rep.danger + s.rep.serious, "dangerous situation: $where")
            assertTrue(s.rep.handled > 0, "nobody landed or left: $where")
        }

    @Test
    fun shiftEndsEvenIfThePlayerDoesNothing() =
        everywhere(calm = false) { s, where -> play(s, where) }

    @Test
    fun sameSeedGivesTheSameShift() {
        for (airport in World.airports.indices) assertEquals(
            play(shift(airport, 0, 7, true, true), "first run"),
            play(shift(airport, 0, 7, true, true), "second run"),
        )
    }
}
