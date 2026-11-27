package com.sudokupro.app.data

import android.content.Context
import com.sudokupro.app.engine.Difficulty
import com.sudokupro.app.engine.Puzzle
import com.sudokupro.app.engine.Sudoku
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode(val zh: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

data class Settings(
    val mistakeCheck: Boolean = true,
    val mistakeLimit: Boolean = true,
    val highlightSame: Boolean = true,
    val highlightRegion: Boolean = true,
    val autoRemoveNotes: Boolean = true,
    val hideCompleted: Boolean = true,
    val showTimer: Boolean = true,
    val haptics: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
)

data class DiffStats(
    val played: Int = 0,
    val won: Int = 0,
    val perfect: Int = 0,
    val bestMs: Long = 0,
    val totalWinMs: Long = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
) {
    val avgMs get() = if (won == 0) 0L else totalWinMs / won
    val winRate get() = if (played == 0) 0 else won * 100 / played
}

data class SavedGame(
    val givens: IntArray,
    val solution: IntArray,
    val values: IntArray,
    val notes: IntArray,
    val difficulty: Difficulty,
    val dailyKey: String?,
    val mistakes: Int,
    val hints: Int,
    val elapsedMs: Long,
)

class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("sudoku_pro", Context.MODE_PRIVATE)

    // ---------- 设置 ----------
    fun loadSettings(): Settings = Settings(
        mistakeCheck = prefs.getBoolean("s_check", true),
        mistakeLimit = prefs.getBoolean("s_limit", true),
        highlightSame = prefs.getBoolean("s_same", true),
        highlightRegion = prefs.getBoolean("s_region", true),
        autoRemoveNotes = prefs.getBoolean("s_autonotes", true),
        hideCompleted = prefs.getBoolean("s_hide", true),
        showTimer = prefs.getBoolean("s_timer", true),
        haptics = prefs.getBoolean("s_haptic", true),
        theme = runCatching { ThemeMode.valueOf(prefs.getString("s_theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM),
    )

    fun saveSettings(s: Settings) {
        prefs.edit()
            .putBoolean("s_check", s.mistakeCheck)
            .putBoolean("s_limit", s.mistakeLimit)
            .putBoolean("s_same", s.highlightSame)
            .putBoolean("s_region", s.highlightRegion)
            .putBoolean("s_autonotes", s.autoRemoveNotes)
            .putBoolean("s_hide", s.hideCompleted)
            .putBoolean("s_timer", s.showTimer)
            .putBoolean("s_haptic", s.haptics)
            .putString("s_theme", s.theme.name)
            .apply()
    }

    // ---------- 统计 ----------
    fun loadStats(d: Difficulty): DiffStats {
        val js = prefs.getString("st_${d.name}", null) ?: return DiffStats()
        return runCatching {
            val o = JSONObject(js)
            DiffStats(
                o.optInt("p"), o.optInt("w"), o.optInt("pf"), o.optLong("b"), o.optLong("t"),
                o.optInt("s"), o.optInt("bs")
            )
        }.getOrDefault(DiffStats())
    }

    fun saveStats(d: Difficulty, s: DiffStats) {
        val o = JSONObject()
            .put("p", s.played).put("w", s.won).put("pf", s.perfect).put("b", s.bestMs)
            .put("t", s.totalWinMs).put("s", s.streak).put("bs", s.bestStreak)
        prefs.edit().putString("st_${d.name}", o.toString()).apply()
    }

    fun resetStats() {
        val e = prefs.edit()
        Difficulty.values().forEach { e.remove("st_${it.name}") }
        e.remove("daily_done").apply()
    }

    // ---------- 每日挑战 ----------
    fun dailyDone(): Map<String, Long> {
        val js = prefs.getString("daily_done", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(js)
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap())
    }

    fun markDaily(key: String, ms: Long) {
        val m = dailyDone().toMutableMap()
        m[key] = ms
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("daily_done", o.toString()).apply()
    }

    // ---------- 存档 ----------
    fun saveGame(g: SavedGame?) {
        if (g == null) { prefs.edit().remove("game").apply(); return }
        val o = JSONObject()
            .put("g", Sudoku.encode(g.givens))
            .put("s", Sudoku.encode(g.solution))
            .put("v", Sudoku.encode(g.values))
            .put("n", JSONArray(g.notes.toList()))
            .put("d", g.difficulty.name)
            .put("dk", g.dailyKey ?: "")
            .put("m", g.mistakes)
            .put("h", g.hints)
            .put("e", g.elapsedMs)
        prefs.edit().putString("game", o.toString()).apply()
    }

    fun loadGame(): SavedGame? {
        val js = prefs.getString("game", null) ?: return null
        return runCatching {
            val o = JSONObject(js)
            val n = o.getJSONArray("n")
            SavedGame(
                Sudoku.decode(o.getString("g")),
                Sudoku.decode(o.getString("s")),
                Sudoku.decode(o.getString("v")),
                IntArray(81) { n.getInt(it) },
                Difficulty.valueOf(o.getString("d")),
                o.optString("dk").ifEmpty { null },
                o.optInt("m"), o.optInt("h"), o.optLong("e"),
            )
        }.getOrNull()
    }

    // ---------- 预生成题目缓存（秒开新局） ----------
    fun takeCached(d: Difficulty): Puzzle? {
        val s = prefs.getString("cache_${d.name}", null) ?: return null
        prefs.edit().remove("cache_${d.name}").apply()
        if (s.length != 163) return null
        return Puzzle(Sudoku.decode(s.substring(0, 81)), Sudoku.decode(s.substring(82)), d, 0)
    }

    fun hasCached(d: Difficulty) = prefs.contains("cache_${d.name}")

    fun putCached(p: Puzzle) {
        prefs.edit().putString("cache_${p.difficulty.name}", Sudoku.encode(p.givens) + "|" + Sudoku.encode(p.solution)).apply()
    }
}
