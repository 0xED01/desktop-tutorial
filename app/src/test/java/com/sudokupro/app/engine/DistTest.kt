package com.sudokupro.app.engine

import org.junit.Test
import kotlin.random.Random

class DistTest {
    @Test
    fun dist() {
        val s = BacktrackSolver()
        val r = Random(7)
        val tiers = IntArray(5)
        val techs = HashMap<String, Int>()
        repeat(300) {
            val p = Generator.generate(Difficulty.HARD, r, maxAttempts = 1)
            val g = LogicSolver(p.givens).grade()
            val t = if (g.solved) g.maxTier else 4
            tiers[t]++
            techs.merge(g.hardest?.name ?: "none", 1, Int::plus)
        }
        println("DIST tiers=${tiers.toList()} techs=$techs")
        // known hard puzzle (Arto Inkala) should be unsolvable by basic techniques
        val hard = "800000000003600000070090200050007000000045700000100030001000068008500010090000400"
        val g = LogicSolver(Sudoku.decode(hard)).grade()
        println("DIST inkala solved=${g.solved}")
        val easy = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
        val ge = LogicSolver(Sudoku.decode(easy)).grade()
        println("DIST easy solved=${ge.solved} tier=${ge.maxTier}")
    }
}
