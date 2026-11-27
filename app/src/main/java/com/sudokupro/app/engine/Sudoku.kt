package com.sudokupro.app.engine

import kotlin.random.Random

/** 基础几何与位运算工具。数字 d(1..9) 对应位 1 shl (d-1)。 */
object Sudoku {
    const val ALL = 0x1FF

    val ROW = IntArray(81) { it / 9 }
    val COL = IntArray(81) { it % 9 }
    val BOX = IntArray(81) { (it / 27) * 3 + (it % 9) / 3 }

    /** 27 个单元：0-8 行，9-17 列，18-26 宫。 */
    val UNITS: Array<IntArray> = Array(27) { u ->
        when {
            u < 9 -> IntArray(9) { u * 9 + it }
            u < 18 -> IntArray(9) { it * 9 + (u - 9) }
            else -> {
                val b = u - 18
                val r0 = (b / 3) * 3
                val c0 = (b % 3) * 3
                IntArray(9) { (r0 + it / 3) * 9 + c0 + it % 3 }
            }
        }
    }

    val PEERS: Array<IntArray> = Array(81) { i ->
        (0 until 81).filter { j ->
            j != i && (ROW[j] == ROW[i] || COL[j] == COL[i] || BOX[j] == BOX[i])
        }.toIntArray()
    }

    fun bit(d: Int) = 1 shl (d - 1)
    fun has(mask: Int, d: Int) = mask and bit(d) != 0
    fun digits(mask: Int): List<Int> = (1..9).filter { has(mask, it) }
    fun single(mask: Int): Int = Integer.numberOfTrailingZeros(mask) + 1

    fun sees(a: Int, b: Int) = a != b && (ROW[a] == ROW[b] || COL[a] == COL[b] || BOX[a] == BOX[b])

    fun cellName(i: Int) = "R${ROW[i] + 1}C${COL[i] + 1}"
    fun unitName(u: Int) = when {
        u < 9 -> "第${u + 1}行"
        u < 18 -> "第${u - 8}列"
        else -> "第${u - 17}宫"
    }

    /** 根据已填数字计算每格候选数。 */
    fun candidates(values: IntArray): IntArray {
        val c = IntArray(81)
        for (i in 0 until 81) {
            if (values[i] != 0) continue
            var used = 0
            for (p in PEERS[i]) if (values[p] != 0) used = used or bit(values[p])
            c[i] = ALL and used.inv()
        }
        return c
    }

    fun encode(a: IntArray) = a.joinToString("")
    fun decode(s: String) = IntArray(81) { s[it] - '0' }
}

/** 位掩码回溯求解器（MRV 启发），用于唯一解校验与生成终盘。 */
class BacktrackSolver {
    private val grid = IntArray(81)
    private val rows = IntArray(9)
    private val cols = IntArray(9)
    private val boxes = IntArray(9)
    private var count = 0
    private var limit = 2
    private var solution: IntArray? = null
    private var rnd: Random? = null

    fun countSolutions(puzzle: IntArray, limit: Int = 2): Int {
        if (!load(puzzle)) return 0
        this.limit = limit; rnd = null
        search()
        return count
    }

    fun solve(puzzle: IntArray): IntArray? {
        if (!load(puzzle)) return null
        limit = 1; rnd = null
        search()
        return solution
    }

    fun randomFilled(r: Random): IntArray {
        load(IntArray(81))
        limit = 1; rnd = r
        search()
        return solution!!
    }

    private fun load(p: IntArray): Boolean {
        rows.fill(0); cols.fill(0); boxes.fill(0)
        count = 0; solution = null
        for (i in 0 until 81) {
            val d = p[i]
            grid[i] = d
            if (d != 0) {
                val b = Sudoku.bit(d)
                val r = Sudoku.ROW[i]; val c = Sudoku.COL[i]; val x = Sudoku.BOX[i]
                if (rows[r] and b != 0 || cols[c] and b != 0 || boxes[x] and b != 0) return false
                rows[r] = rows[r] or b; cols[c] = cols[c] or b; boxes[x] = boxes[x] or b
            }
        }
        return true
    }

    /** 返回 true 表示已达上限，停止搜索。 */
    private fun search(): Boolean {
        var best = -1
        var bestCount = 10
        var bestMask = 0
        for (i in 0 until 81) {
            if (grid[i] != 0) continue
            val m = Sudoku.ALL and (rows[Sudoku.ROW[i]] or cols[Sudoku.COL[i]] or boxes[Sudoku.BOX[i]]).inv()
            val c = Integer.bitCount(m)
            if (c < bestCount) {
                best = i; bestCount = c; bestMask = m
                if (c <= 1) break
            }
        }
        if (best == -1) {
            count++
            if (solution == null) solution = grid.copyOf()
            return count >= limit
        }
        if (bestCount == 0) return false
        val ds = IntArray(bestCount)
        var k = 0
        var m = bestMask
        while (m != 0) {
            val low = m and -m
            ds[k++] = Integer.numberOfTrailingZeros(low) + 1
            m = m xor low
        }
        rnd?.let { r ->
            for (i in ds.size - 1 downTo 1) {
                val j = r.nextInt(i + 1)
                val t = ds[i]; ds[i] = ds[j]; ds[j] = t
            }
        }
        val r = Sudoku.ROW[best]; val c = Sudoku.COL[best]; val x = Sudoku.BOX[best]
        for (d in ds) {
            val b = Sudoku.bit(d)
            grid[best] = d
            rows[r] = rows[r] or b; cols[c] = cols[c] or b; boxes[x] = boxes[x] or b
            if (search()) return true
            rows[r] = rows[r] xor b; cols[c] = cols[c] xor b; boxes[x] = boxes[x] xor b
        }
        grid[best] = 0
        return false
    }
}
