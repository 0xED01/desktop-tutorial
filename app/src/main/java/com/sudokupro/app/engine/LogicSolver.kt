package com.sudokupro.app.engine

import com.sudokupro.app.engine.Sudoku.BOX
import com.sudokupro.app.engine.Sudoku.COL
import com.sudokupro.app.engine.Sudoku.PEERS
import com.sudokupro.app.engine.Sudoku.ROW
import com.sudokupro.app.engine.Sudoku.UNITS
import com.sudokupro.app.engine.Sudoku.bit
import com.sudokupro.app.engine.Sudoku.cellName
import com.sudokupro.app.engine.Sudoku.unitName

enum class Technique(val zh: String, val tier: Int, val score: Int) {
    FULL_HOUSE("唯一空格", 1, 4),
    HIDDEN_SINGLE("隐性唯一数", 1, 8),
    NAKED_SINGLE("显性唯一数", 1, 14),
    POINTING("宫区块排除", 2, 40),
    CLAIMING("行列区块排除", 2, 45),
    NAKED_PAIR("显性数对", 2, 55),
    HIDDEN_PAIR("隐性数对", 3, 75),
    NAKED_TRIPLE("显性三数组", 3, 85),
    HIDDEN_TRIPLE("隐性三数组", 3, 100),
    X_WING("X-Wing", 3, 120),
    XY_WING("XY-Wing", 3, 140),
    SWORDFISH("剑鱼", 3, 160),
}

class Step(
    val technique: Technique,
    val placements: List<Pair<Int, Int>> = emptyList(),
    val eliminations: List<Pair<Int, Int>> = emptyList(),
    val focus: List<Int> = emptyList(),
    val area: List<Int> = emptyList(),
    val description: String,
)

data class Grade(val solved: Boolean, val maxTier: Int, val score: Int, val hardest: Technique?)

/** 模拟人类解题技巧的逻辑求解器：用于难度评级与“讲解式提示”。 */
class LogicSolver(start: IntArray) {
    val values = start.copyOf()
    val cands = Sudoku.candidates(values)

    fun isSolved() = values.all { it != 0 }

    fun apply(step: Step) {
        for ((cell, d) in step.placements) place(cell, d)
        for ((cell, d) in step.eliminations) cands[cell] = cands[cell] and bit(d).inv()
    }

    private fun place(cell: Int, d: Int) {
        if (values[cell] != 0) return
        values[cell] = d
        cands[cell] = 0
        val b = bit(d).inv()
        for (p in PEERS[cell]) cands[p] = cands[p] and b
    }

    fun grade(): Grade {
        var maxTier = 0
        var score = 0
        var hardest: Technique? = null
        var guard = 0
        while (!isSolved() && guard++ < 500) {
            val s = nextStep() ?: return Grade(false, 4, score + 1000, hardest)
            if (hardest == null || s.technique.score > hardest.score) hardest = s.technique
            maxTier = maxOf(maxTier, s.technique.tier)
            score += s.technique.score
            apply(s)
        }
        return Grade(isSolved(), maxTier, score, hardest)
    }

    fun nextStep(): Step? =
        fullHouse() ?: hiddenSingle() ?: nakedSingle() ?: pointing() ?: claiming()
        ?: nakedSubset(2) ?: hiddenSubset(2) ?: nakedSubset(3) ?: hiddenSubset(3)
        ?: fish(2) ?: xyWing() ?: fish(3)

    // ---------------- 单数技巧 ----------------

    private fun fullHouse(): Step? {
        for (u in 0 until 27) {
            val empty = UNITS[u].filter { values[it] == 0 }
            if (empty.size == 1 && Integer.bitCount(cands[empty[0]]) == 1) {
                val c = empty[0]
                val d = Sudoku.single(cands[c])
                return Step(
                    Technique.FULL_HOUSE, placements = listOf(c to d), focus = listOf(c), area = UNITS[u].toList(),
                    description = "${unitName(u)}只剩 ${cellName(c)} 一个空格，缺少的数字是 $d。"
                )
            }
        }
        return null
    }

    private fun hiddenSingle(): Step? {
        val order = (18 until 27) + (0 until 18)
        for (u in order) {
            for (d in 1..9) {
                var pos = -1
                var n = 0
                for (c in UNITS[u]) {
                    if (values[c] == d) { n = -1; break }
                    if (values[c] == 0 && cands[c] and bit(d) != 0) { n++; pos = c }
                }
                if (n == 1) {
                    return Step(
                        Technique.HIDDEN_SINGLE, placements = listOf(pos to d), focus = listOf(pos), area = UNITS[u].toList(),
                        description = "在${unitName(u)}中，数字 $d 只能放在 ${cellName(pos)}，其他格子都被同行、同列或同宫的 $d 排除了。"
                    )
                }
            }
        }
        return null
    }

    private fun nakedSingle(): Step? {
        for (c in 0 until 81) {
            if (values[c] == 0 && Integer.bitCount(cands[c]) == 1) {
                val d = Sudoku.single(cands[c])
                return Step(
                    Technique.NAKED_SINGLE, placements = listOf(c to d), focus = listOf(c),
                    area = PEERS[c].toList(),
                    description = "${cellName(c)} 所在的行、列、宫已经出现了除 $d 以外的所有数字，所以这里只能是 $d。"
                )
            }
        }
        return null
    }

    // ---------------- 区块排除 ----------------

    private fun pointing(): Step? {
        for (b in 18 until 27) for (d in 1..9) {
            val cells = UNITS[b].filter { values[it] == 0 && cands[it] and bit(d) != 0 }
            if (cells.size < 2) continue
            val r = ROW[cells[0]]
            if (cells.all { ROW[it] == r }) {
                val el = UNITS[r].filter { BOX[it] != b - 18 && values[it] == 0 && cands[it] and bit(d) != 0 }
                if (el.isNotEmpty()) return Step(
                    Technique.POINTING, eliminations = el.map { it to d }, focus = cells, area = UNITS[b].toList() + UNITS[r].toList(),
                    description = "${unitName(b)}中数字 $d 只可能出现在第${r + 1}行，所以第${r + 1}行的其他格子都不能是 $d。"
                )
            }
            val c = COL[cells[0]]
            if (cells.all { COL[it] == c }) {
                val el = UNITS[9 + c].filter { BOX[it] != b - 18 && values[it] == 0 && cands[it] and bit(d) != 0 }
                if (el.isNotEmpty()) return Step(
                    Technique.POINTING, eliminations = el.map { it to d }, focus = cells, area = UNITS[b].toList() + UNITS[9 + c].toList(),
                    description = "${unitName(b)}中数字 $d 只可能出现在第${c + 1}列，所以第${c + 1}列的其他格子都不能是 $d。"
                )
            }
        }
        return null
    }

    private fun claiming(): Step? {
        for (u in 0 until 18) for (d in 1..9) {
            val cells = UNITS[u].filter { values[it] == 0 && cands[it] and bit(d) != 0 }
            if (cells.size < 2) continue
            val bx = BOX[cells[0]]
            if (cells.all { BOX[it] == bx }) {
                val el = UNITS[18 + bx].filter { it !in cells && values[it] == 0 && cands[it] and bit(d) != 0 }
                if (el.isNotEmpty()) return Step(
                    Technique.CLAIMING, eliminations = el.map { it to d }, focus = cells, area = UNITS[u].toList() + UNITS[18 + bx].toList(),
                    description = "${unitName(u)}中数字 $d 只出现在第${bx + 1}宫内，所以第${bx + 1}宫的其他格子都不能是 $d。"
                )
            }
        }
        return null
    }

    // ---------------- 数组 ----------------

    private fun combos(n: Int, k: Int, out: IntArray = IntArray(k), start: Int = 0, depth: Int = 0, f: (IntArray) -> Boolean): Boolean {
        if (depth == k) return f(out)
        for (i in start until n) {
            out[depth] = i
            if (combos(n, k, out, i + 1, depth + 1, f)) return true
        }
        return false
    }

    private fun nakedSubset(size: Int): Step? {
        val tech = if (size == 2) Technique.NAKED_PAIR else Technique.NAKED_TRIPLE
        for (u in 0 until 27) {
            val pool = UNITS[u].filter { values[it] == 0 && Integer.bitCount(cands[it]) in 2..size }
            if (pool.size < size) continue
            var result: Step? = null
            combos(pool.size, size) { idx ->
                var mask = 0
                for (i in idx) mask = mask or cands[pool[i]]
                if (Integer.bitCount(mask) != size) return@combos false
                val set = idx.map { pool[it] }
                val el = ArrayList<Pair<Int, Int>>()
                for (c in UNITS[u]) {
                    if (c in set || values[c] != 0) continue
                    val hit = cands[c] and mask
                    if (hit != 0) for (d in Sudoku.digits(hit)) el.add(c to d)
                }
                if (el.isEmpty()) return@combos false
                val ds = Sudoku.digits(mask).joinToString("、")
                result = Step(
                    tech, eliminations = el, focus = set, area = UNITS[u].toList(),
                    description = "${set.joinToString("、") { cellName(it) }} 的候选数只有 {$ds}，这些数字必定被它们占用，${unitName(u)}的其他格子删去 $ds。"
                )
                true
            }
            if (result != null) return result
        }
        return null
    }

    private fun hiddenSubset(size: Int): Step? {
        val tech = if (size == 2) Technique.HIDDEN_PAIR else Technique.HIDDEN_TRIPLE
        for (u in 0 until 27) {
            val unit = UNITS[u]
            val pos = IntArray(10) // 每个数字在单元中的位置掩码（9 位）
            for ((k, c) in unit.withIndex()) if (values[c] == 0) {
                for (d in Sudoku.digits(cands[c])) pos[d] = pos[d] or (1 shl k)
            }
            val ds = (1..9).filter { Integer.bitCount(pos[it]) in 2..size }
            if (ds.size < size) continue
            var result: Step? = null
            combos(ds.size, size) { idx ->
                var cellMask = 0
                var digitMask = 0
                for (i in idx) { cellMask = cellMask or pos[ds[i]]; digitMask = digitMask or bit(ds[i]) }
                if (Integer.bitCount(cellMask) != size) return@combos false
                val cells = (0 until 9).filter { cellMask and (1 shl it) != 0 }.map { unit[it] }
                val el = ArrayList<Pair<Int, Int>>()
                for (c in cells) {
                    val extra = cands[c] and digitMask.inv()
                    for (d in Sudoku.digits(extra)) el.add(c to d)
                }
                if (el.isEmpty()) return@combos false
                val dn = Sudoku.digits(digitMask).joinToString("、")
                result = Step(
                    tech, eliminations = el, focus = cells, area = unit.toList(),
                    description = "在${unitName(u)}中，数字 {$dn} 只出现在 ${cells.joinToString("、") { cellName(it) }}，所以这些格子可以删去其他候选数。"
                )
                true
            }
            if (result != null) return result
        }
        return null
    }

    // ---------------- 鱼 ----------------

    private fun fish(size: Int): Step? {
        val tech = if (size == 2) Technique.X_WING else Technique.SWORDFISH
        for (d in 1..9) for (byRow in listOf(true, false)) {
            val lines = ArrayList<Int>()
            val masks = ArrayList<Int>()
            for (l in 0 until 9) {
                var m = 0
                for (k in 0 until 9) {
                    val c = if (byRow) l * 9 + k else k * 9 + l
                    if (values[c] == 0 && cands[c] and bit(d) != 0) m = m or (1 shl k)
                }
                if (Integer.bitCount(m) in 2..size) { lines.add(l); masks.add(m) }
            }
            if (lines.size < size) continue
            var result: Step? = null
            combos(lines.size, size) { idx ->
                var cover = 0
                for (i in idx) cover = cover or masks[i]
                if (Integer.bitCount(cover) != size) return@combos false
                val base = idx.map { lines[it] }
                val coverLines = (0 until 9).filter { cover and (1 shl it) != 0 }
                val el = ArrayList<Pair<Int, Int>>()
                val focus = ArrayList<Int>()
                for (cl in coverLines) for (l in 0 until 9) {
                    val c = if (byRow) l * 9 + cl else cl * 9 + l
                    if (values[c] != 0 || cands[c] and bit(d) == 0) continue
                    if (l in base) focus.add(c) else el.add(c to d)
                }
                if (el.isEmpty()) return@combos false
                val a = if (byRow) "行" else "列"
                val b = if (byRow) "列" else "行"
                result = Step(
                    tech, eliminations = el, focus = focus,
                    area = focus,
                    description = "数字 $d 在第${base.joinToString("、") { "${it + 1}" }}${a}中都只出现在第${coverLines.joinToString("、") { "${it + 1}" }}${b}，构成${tech.zh}，这些${b}的其他格子都不能是 $d。"
                )
                true
            }
            if (result != null) return result
        }
        return null
    }

    private fun xyWing(): Step? {
        val bivalue = (0 until 81).filter { values[it] == 0 && Integer.bitCount(cands[it]) == 2 }
        for (pivot in bivalue) {
            val pm = cands[pivot]
            val wings = bivalue.filter { it != pivot && Sudoku.sees(it, pivot) && Integer.bitCount(cands[it] and pm) == 1 }
            for (i in wings.indices) for (j in i + 1 until wings.size) {
                val a = wings[i]; val b = wings[j]
                val xa = cands[a] and pm; val xb = cands[b] and pm
                if (xa == xb) continue
                val za = cands[a] and pm.inv(); val zb = cands[b] and pm.inv()
                if (za != zb || Integer.bitCount(za) != 1) continue
                val z = Sudoku.single(za)
                val el = (0 until 81).filter {
                    it != a && it != b && it != pivot && values[it] == 0 && cands[it] and za != 0 &&
                        Sudoku.sees(it, a) && Sudoku.sees(it, b)
                }.map { it to z }
                if (el.isEmpty()) continue
                return Step(
                    Technique.XY_WING, eliminations = el, focus = listOf(pivot, a, b), area = listOf(pivot, a, b),
                    description = "枢纽 ${cellName(pivot)} 与两翼 ${cellName(a)}、${cellName(b)} 构成 XY-Wing：无论枢纽取哪个值，两翼之一必为 $z，因此同时看到两翼的格子不能是 $z。"
                )
            }
        }
        return null
    }
}
