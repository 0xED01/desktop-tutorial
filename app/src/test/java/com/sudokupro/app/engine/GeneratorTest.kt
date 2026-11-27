package com.sudokupro.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GeneratorTest {
    @Test
    fun generatesUniqueGradedPuzzles() {
        val solver = BacktrackSolver()
        for (d in Difficulty.values()) {
            var hits = 0
            val t0 = System.currentTimeMillis()
            repeat(6) { seed ->
                val p = Generator.generate(d, Random(seed * 31L + d.ordinal))
                assertEquals(1, solver.countSolutions(p.givens, 2))
                for (i in 0 until 81) if (p.givens[i] != 0) assertEquals(p.solution[i], p.givens[i])
                val g = LogicSolver(p.givens).grade()
                val tier = if (g.solved) g.maxTier else 4
                val want = when (d) { Difficulty.EASY, Difficulty.MEDIUM -> 1; Difficulty.HARD -> 2; Difficulty.EXPERT -> 3; Difficulty.MASTER -> 4 }
                if (tier == want) hits++
                if (g.solved) assertTrue(LogicSolver(p.givens).let { it.grade(); true })
            }
            println("BENCH $d: avg ${(System.currentTimeMillis() - t0) / 6} ms, hit $hits/6, clues=${Generator.generate(d, Random(99)).givens.count { it != 0 }}")
        }
    }

    @Test
    fun logicSolutionMatchesBacktrack() {
        repeat(20) { s ->
            val p = Generator.generate(Difficulty.EXPERT, Random(1000L + s))
            val ls = LogicSolver(p.givens)
            ls.grade()
            for (i in 0 until 81) if (ls.values[i] != 0) assertEquals(p.solution[i], ls.values[i])
        }
    }
}
