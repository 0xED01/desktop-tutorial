package com.sudokupro.app.engine

import kotlin.random.Random

enum class Difficulty(val zh: String, val stars: Int) {
    EASY("简单", 1),
    MEDIUM("中等", 2),
    HARD("困难", 3),
    EXPERT("专家", 4),
    MASTER("大师", 5);
}

class Puzzle(val givens: IntArray, val solution: IntArray, val difficulty: Difficulty, val score: Int)

/**
 * 生成器：随机终盘 -> 中心对称挖洞并保证唯一解 -> 用逻辑求解器评级，直到命中目标难度。
 * 简单/中等：仅需单数技巧；困难：需要区块/数对；专家：需要高级技巧（X-Wing、XY-Wing、剑鱼等）；
 * 大师：上述技巧均无法解开，需要更深层推理。
 */
object Generator {

    fun generate(target: Difficulty, rnd: Random, maxAttempts: Int = 400, deadlineMs: Long = Long.MAX_VALUE): Puzzle {
        val solver = BacktrackSolver()
        val start = System.currentTimeMillis()
        var best: Puzzle? = null
        var bestDist = Int.MAX_VALUE
        var attempt = 0
        while (true) {
            attempt++
            val solution = solver.randomFilled(rnd)
            val puzzle = dig(solution, target, rnd, solver)
            val g = LogicSolver(puzzle).grade()
            val tier = if (g.solved) g.maxTier else 4
            val want = when (target) {
                Difficulty.EASY, Difficulty.MEDIUM -> 1
                Difficulty.HARD -> 2
                Difficulty.EXPERT -> 3
                Difficulty.MASTER -> 4
            }
            val p = Puzzle(puzzle, solution, target, g.score)
            if (tier == want) return p
            val dist = kotlin.math.abs(tier - want)
            if (dist < bestDist) { best = p; bestDist = dist }
            if (attempt >= maxAttempts || System.currentTimeMillis() - start > deadlineMs) return best!!
        }
    }

    private fun dig(solution: IntArray, target: Difficulty, rnd: Random, solver: BacktrackSolver): IntArray {
        val p = solution.copyOf()
        val targetClues = when (target) {
            Difficulty.EASY -> 38 + rnd.nextInt(4)
            Difficulty.MEDIUM -> 30 + rnd.nextInt(4)
            else -> 17
        }
        var clues = 81
        val order = (0..40).shuffled(rnd)
        for (i in order) {
            if (clues <= targetClues) break
            val j = 80 - i
            val a = p[i]; val b = p[j]
            p[i] = 0; p[j] = 0
            if (solver.countSolutions(p, 2) != 1) {
                p[i] = a; p[j] = b
            } else {
                clues -= if (i == j) 1 else 2
            }
        }
        return p
    }
}
