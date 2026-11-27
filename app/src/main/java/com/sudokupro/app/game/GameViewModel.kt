package com.sudokupro.app.game

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sudokupro.app.data.DiffStats
import com.sudokupro.app.data.SavedGame
import com.sudokupro.app.data.Settings
import com.sudokupro.app.data.Store
import com.sudokupro.app.engine.Difficulty
import com.sudokupro.app.engine.Generator
import com.sudokupro.app.engine.LogicSolver
import com.sudokupro.app.engine.Puzzle
import com.sudokupro.app.engine.Sudoku
import com.sudokupro.app.engine.Sudoku.bit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.random.Random

enum class Screen { HOME, GAME, STATS, SETTINGS }

enum class InputResult { NONE, OK, ERROR }

data class GameState(
    val givens: IntArray,
    val solution: IntArray,
    val values: IntArray,
    val notes: IntArray,
    val difficulty: Difficulty,
    val dailyKey: String?,
    val mistakes: Int,
    val hints: Int,
) {
    fun countOf(d: Int) = values.count { it == d }
}

class Hint(
    val cell: Int,
    val digit: Int,
    val title: String,
    val lines: List<String>,
    val area: Set<Int>,
    val focus: Set<Int>,
    val isError: Boolean = false,
)

class WinInfo(
    val ms: Long,
    val difficulty: Difficulty,
    val mistakes: Int,
    val hints: Int,
    val newRecord: Boolean,
    val daily: Boolean,
)

class Flash(val cells: Set<Int>, val id: Int)

const val MAX_MISTAKES = 3

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var settings by mutableStateOf(store.loadSettings()); private set
    var screen by mutableStateOf(Screen.HOME)
    var game by mutableStateOf<GameState?>(null); private set
    var selected by mutableIntStateOf(-1); private set
    var notesMode by mutableStateOf(false)
    var hint by mutableStateOf<Hint?>(null); private set
    var paused by mutableStateOf(false); private set
    var elapsed by mutableLongStateOf(0L); private set
    var loading by mutableStateOf<Difficulty?>(null); private set
    var win by mutableStateOf<WinInfo?>(null); private set
    var failed by mutableStateOf(false); private set
    var flash by mutableStateOf(Flash(emptySet(), 0)); private set
    var message by mutableStateOf<String?>(null)
    var saved by mutableStateOf(store.loadGame()); private set
    var statsVersion by mutableIntStateOf(0); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    private val undoStack = ArrayDeque<Pair<IntArray, IntArray>>()
    private val redoStack = ArrayDeque<Pair<IntArray, IntArray>>()
    private var foreground = true
    private val genLock = Mutex()

    init {
        // 计时器：用单调时钟累加，精确且不受系统时间影响
        viewModelScope.launch {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(200)
                val now = SystemClock.elapsedRealtime()
                if (isRunning()) elapsed += now - last
                last = now
            }
        }
        // 后台为每个难度预生成一题，新局秒开
        viewModelScope.launch(Dispatchers.Default) {
            for (d in Difficulty.values()) refill(d)
        }
    }

    private fun isRunning() = game != null && screen == Screen.GAME && !paused && foreground && win == null && !failed

    private suspend fun refill(d: Difficulty) = genLock.withLock {
        if (!store.hasCached(d)) store.putCached(Generator.generate(d, Random.Default, maxAttempts = 400, deadlineMs = 8000))
    }

    // ================= 生命周期 =================

    fun onForeground(fg: Boolean) {
        foreground = fg
        if (!fg) {
            if (game != null && win == null && !failed && screen == Screen.GAME) paused = true
            persist()
        }
    }

    // ================= 开局 =================

    fun newGame(d: Difficulty) {
        if (loading != null) return
        loading = d
        viewModelScope.launch {
            val p = withContext(Dispatchers.Default) {
                store.takeCached(d) ?: Generator.generate(d, Random.Default, maxAttempts = 400, deadlineMs = 5000)
            }
            abandonCurrent()
            start(p, null, d)
            loading = null
            launch(Dispatchers.Default) { refill(d) }
        }
    }

    fun todayKey(): String {
        val c = Calendar.getInstance()
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun dailyDifficulty(): Difficulty = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> Difficulty.MEDIUM
        Calendar.TUESDAY -> Difficulty.HARD
        Calendar.WEDNESDAY -> Difficulty.MEDIUM
        Calendar.THURSDAY -> Difficulty.HARD
        Calendar.FRIDAY -> Difficulty.EXPERT
        Calendar.SATURDAY -> Difficulty.EXPERT
        else -> Difficulty.MASTER
    }

    fun dailyDone(): Map<String, Long> = store.dailyDone()

    fun startDaily() {
        if (loading != null) return
        val key = todayKey()
        saved?.let {
            if (it.dailyKey == key) { resume(); return }
        }
        val d = dailyDifficulty()
        loading = d
        viewModelScope.launch {
            val seed = key.replace("-", "").toLong() * 7919L
            val p = withContext(Dispatchers.Default) { Generator.generate(d, Random(seed), maxAttempts = 400) }
            abandonCurrent()
            start(p, key, d)
            loading = null
        }
    }

    private fun abandonCurrent() {
        val s = saved ?: return
        val st = store.loadStats(s.difficulty)
        store.saveStats(s.difficulty, st.copy(streak = 0))
        statsVersion++
    }

    private fun start(p: Puzzle, dailyKey: String?, d: Difficulty) {
        game = GameState(p.givens, p.solution, p.givens.copyOf(), IntArray(81), d, dailyKey, 0, 0)
        elapsed = 0
        resetSession()
        val st = store.loadStats(d)
        store.saveStats(d, st.copy(played = st.played + 1))
        statsVersion++
        persist()
        screen = Screen.GAME
    }

    fun resume() {
        val s = saved ?: return
        game = GameState(s.givens, s.solution, s.values, s.notes, s.difficulty, s.dailyKey, s.mistakes, s.hints)
        elapsed = s.elapsedMs
        resetSession()
        screen = Screen.GAME
        if (s.mistakes >= MAX_MISTAKES && settings.mistakeLimit && settings.mistakeCheck) failed = true
    }

    fun restart() {
        val g = game ?: return
        game = g.copy(values = g.givens.copyOf(), notes = IntArray(81), mistakes = 0, hints = 0)
        elapsed = 0
        resetSession()
        persist()
    }

    private fun resetSession() {
        selected = -1; notesMode = false; hint = null; paused = false; win = null; failed = false
        undoStack.clear(); redoStack.clear(); updateUndo()
    }

    fun leaveGame() {
        persist()
        screen = Screen.HOME
        win = null
    }

    private fun persist() {
        val g = game
        if (g == null || win != null) { store.saveGame(null); saved = null; return }
        val s = SavedGame(g.givens, g.solution, g.values, g.notes, g.difficulty, g.dailyKey, g.mistakes, g.hints, elapsed)
        store.saveGame(s)
        saved = s
    }

    // ================= 操作 =================

    private fun active() = game != null && !paused && win == null && !failed

    fun select(cell: Int) {
        if (!active()) return
        selected = cell
    }

    fun togglePause() {
        if (game == null || win != null || failed) return
        paused = !paused
        if (paused) persist()
    }

    private fun commit(g: GameState, values: IntArray, notes: IntArray, mistakes: Int = g.mistakes, hints: Int = g.hints) {
        undoStack.addLast(g.values to g.notes)
        if (undoStack.size > 500) undoStack.removeFirst()
        redoStack.clear()
        game = g.copy(values = values, notes = notes, mistakes = mistakes, hints = hints)
        updateUndo()
    }

    private fun updateUndo() {
        canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty()
    }

    fun input(d: Int): InputResult {
        val g = game ?: return InputResult.NONE
        val c = selected
        if (!active() || c < 0 || g.givens[c] != 0) return InputResult.NONE
        if (notesMode) {
            if (g.values[c] != 0) return InputResult.NONE
            val n = g.notes.copyOf()
            n[c] = n[c] xor bit(d)
            commit(g, g.values, n)
            persist()
            return InputResult.OK
        }
        if (g.values[c] == d) return InputResult.NONE
        return place(g, c, d, isHint = false)
    }

    private fun place(g: GameState, c: Int, d: Int, isHint: Boolean): InputResult {
        val v = g.values.copyOf()
        val n = g.notes.copyOf()
        v[c] = d
        n[c] = 0
        val correct = d == g.solution[c]
        var m = g.mistakes
        if (!correct && settings.mistakeCheck) m++
        if (settings.autoRemoveNotes && (correct || !settings.mistakeCheck)) {
            val mask = bit(d).inv()
            for (p in Sudoku.PEERS[c]) n[p] = n[p] and mask
        }
        hint = null
        commit(g, v, n, m, if (isHint) g.hints + 1 else g.hints)

        if (correct) {
            val cells = HashSet<Int>()
            val units = intArrayOf(Sudoku.ROW[c], 9 + Sudoku.COL[c], 18 + Sudoku.BOX[c])
            for (u in units) {
                val unit = Sudoku.UNITS[u]
                if (unit.all { v[it] == g.solution[it] }) cells.addAll(unit.toList())
            }
            if (v.count { it == d } == 9 && (0 until 81).all { v[it] != d || g.solution[it] == d }) {
                for (i in 0 until 81) if (v[i] == d) cells.add(i)
            }
            if (cells.isNotEmpty()) flash = Flash(cells, flash.id + 1)
        }

        if (v.contentEquals(g.solution)) {
            onWin()
            return InputResult.OK
        }
        if (!correct && settings.mistakeCheck && settings.mistakeLimit && m >= MAX_MISTAKES) failed = true
        if (v.none { it == 0 } && !settings.mistakeCheck) message = "盘面已填满，但还有错误哦"
        persist()
        return if (correct || !settings.mistakeCheck) InputResult.OK else InputResult.ERROR
    }

    fun erase() {
        val g = game ?: return
        val c = selected
        if (!active() || c < 0 || g.givens[c] != 0) return
        if (g.values[c] == 0 && g.notes[c] == 0) return
        val v = g.values.copyOf(); val n = g.notes.copyOf()
        if (v[c] != 0) v[c] = 0 else n[c] = 0
        commit(g, v, n)
        persist()
    }

    fun undo() {
        val g = game ?: return
        if (!active() || undoStack.isEmpty()) return
        val (v, n) = undoStack.removeLast()
        redoStack.addLast(g.values to g.notes)
        game = g.copy(values = v, notes = n)
        hint = null
        updateUndo(); persist()
    }

    fun redo() {
        val g = game ?: return
        if (!active() || redoStack.isEmpty()) return
        val (v, n) = redoStack.removeLast()
        undoStack.addLast(g.values to g.notes)
        game = g.copy(values = v, notes = n)
        hint = null
        updateUndo(); persist()
    }

    fun autoNotes() {
        val g = game ?: return
        if (!active()) return
        // 仅以正确的数字为依据计算候选，避免错误数字污染笔记
        val basis = IntArray(81) { if (g.values[it] == g.solution[it]) g.values[it] else 0 }
        val cand = Sudoku.candidates(basis)
        val n = IntArray(81) { if (g.values[it] == 0) cand[it] else 0 }
        commit(g, g.values, n)
        persist()
        message = "已自动填写全部候选数"
    }

    fun clearNotes() {
        val g = game ?: return
        if (!active() || g.notes.all { it == 0 }) return
        commit(g, g.values, IntArray(81))
        persist()
    }

    // ================= 讲解式提示 =================

    fun requestHint() {
        val g = game ?: return
        if (!active()) return
        val wrong = (0 until 81).firstOrNull { g.values[it] != 0 && g.values[it] != g.solution[it] }
        if (wrong != null) {
            selected = wrong
            hint = Hint(
                wrong, g.solution[wrong], "发现错误",
                listOf("${Sudoku.cellName(wrong)} 中的 ${g.values[wrong]} 与答案不符，先修正它再继续推理。"),
                emptySet(), setOf(wrong), isError = true
            )
            return
        }
        val ls = LogicSolver(g.values)
        val pre = ArrayList<com.sudokupro.app.engine.Step>()
        var guard = 0
        while (guard++ < 300) {
            val s = ls.nextStep() ?: break
            if (s.placements.isNotEmpty()) {
                val (cell, digit) = s.placements.first()
                val lines = ArrayList<String>()
                pre.takeLast(2).forEach { lines.add("【${it.technique.zh}】${it.description}") }
                if (pre.size > 2) lines.add(0, "（先经过 ${pre.size} 步候选数排除）")
                lines.add("【${s.technique.zh}】${s.description}")
                selected = cell
                hint = Hint(
                    cell, digit, s.technique.zh, lines,
                    (s.area + pre.takeLast(1).flatMap { it.focus }).toSet(),
                    s.focus.toSet() + pre.takeLast(1).flatMap { it.focus }.toSet()
                )
                return
            }
            pre.add(s)
            ls.apply(s)
        }
        // 超出技巧范围：揭示候选数最少的格子
        val cand = Sudoku.candidates(g.values)
        val cell = (0 until 81).filter { g.values[it] == 0 }.minByOrNull { Integer.bitCount(cand[it]) } ?: return
        selected = cell
        hint = Hint(
            cell, g.solution[cell], "深度推理",
            listOf("当前局面需要链式或试探推理。${Sudoku.cellName(cell)} 的候选数最少，它的答案是 ${g.solution[cell]}。"),
            emptySet(), setOf(cell)
        )
    }

    fun applyHint() {
        val h = hint ?: return
        val g = game ?: return
        if (h.isError) {
            val v = g.values.copyOf(); v[h.cell] = 0
            commit(g, v, g.notes, hints = g.hints + 1)
            hint = null
            persist()
            return
        }
        selected = h.cell
        place(g, h.cell, h.digit, isHint = true)
    }

    fun dismissHint() { hint = null }

    // ================= 结束 =================

    private fun onWin() {
        val g = game ?: return
        val st = store.loadStats(g.difficulty)
        val record = st.bestMs == 0L || elapsed < st.bestMs
        val streak = st.streak + 1
        store.saveStats(
            g.difficulty,
            st.copy(
                won = st.won + 1,
                perfect = st.perfect + if (g.mistakes == 0 && g.hints == 0) 1 else 0,
                bestMs = if (record) elapsed else st.bestMs,
                totalWinMs = st.totalWinMs + elapsed,
                streak = streak,
                bestStreak = maxOf(st.bestStreak, streak),
            )
        )
        g.dailyKey?.let { store.markDaily(it, elapsed) }
        statsVersion++
        selected = -1
        win = WinInfo(elapsed, g.difficulty, g.mistakes, g.hints, record && st.won > 0, g.dailyKey != null)
        store.saveGame(null)
        saved = null
    }

    fun secondChance() {
        val g = game ?: return
        game = g.copy(mistakes = MAX_MISTAKES - 1)
        failed = false
        persist()
    }

    fun giveUp() {
        val g = game ?: return
        val st = store.loadStats(g.difficulty)
        store.saveStats(g.difficulty, st.copy(streak = 0))
        statsVersion++
        store.saveGame(null)
        saved = null
        game = null
        failed = false
        screen = Screen.HOME
    }

    // ================= 设置 / 统计 =================

    fun updateSettings(s: Settings) {
        settings = s
        store.saveSettings(s)
    }

    fun stats(d: Difficulty): DiffStats = store.loadStats(d)

    fun resetStats() {
        store.resetStats()
        statsVersion++
    }
}
