package com.guanxi.app.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * 背景音闪避（ducking）的纯逻辑部分，便于单元测试。
 *
 * 因为每个语音片段的起止时间是已知的，这里不做滞后的侧链压缩，而是提前 [leadMs] 就开始缓慢让位，
 * 语音结束后等待 [holdMs] 再慢慢恢复，听感上不会有"抽吸"。
 */
class DuckEnvelope(private val cues: List<LongRange>, duckDb: Float, private val leadMs: Long = 900, private val holdMs: Long = 700) {
    private val ducked = 10f.pow(-duckDb / 20f)

    private fun indexAt(pos: Long): Int {
        // 最后一个 start - lead <= pos 的片段
        var lo = 0
        var hi = cues.size - 1
        var r = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].first - leadMs <= pos) { r = mid; lo = mid + 1 } else hi = mid - 1
        }
        return r
    }

    fun target(pos: Long): Float {
        val i = indexAt(pos)
        return if (i >= 0 && pos <= cues[i].last + holdMs) ducked else 1f
    }

    /** 距离下一次目标变化还有多久；没有则返回 null。 */
    fun untilChange(pos: Long): Long? {
        val i = indexAt(pos)
        if (i >= 0 && pos <= cues[i].last + holdMs) return cues[i].last + holdMs - pos + 1
        return cues.getOrNull(i + 1)?.let { it.first - leadMs - pos }
    }

    /** 当前正在说的片段下标，没有则为 -1。 */
    fun speaking(pos: Long, tailMs: Long = 1200): Int {
        val i = indexAt(pos)
        return if (i >= 0 && pos >= cues[i].first - 150 && pos <= cues[i].last + tailMs) i else -1
    }
}

/** 指数平滑：压低快一些，恢复慢一些。 */
class Smoother(var value: Float, private val downMs: Float, private val upMs: Float) {
    fun step(target: Float, dtMs: Long): Float {
        val tau = if (target < value) downMs else upMs
        value += (target - value) * (1f - exp(-dtMs / tau))
        if (abs(target - value) < 0.002f) value = target
        return value
    }

    fun settled(target: Float) = value == target
}
