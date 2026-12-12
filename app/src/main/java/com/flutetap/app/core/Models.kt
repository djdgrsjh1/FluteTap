package com.flutetap.app.core

/** 一次点击：keys 为一组按键编号（1..7），同时按下的为一组。 */
data class TapEvent(val keys: IntArray, val step: Int)

class ParsedScore(
    val events: List<TapEvent>,
    val steps: Int,
    val errors: List<String>
) {
    val noteCount: Int get() = events.size
    val isEmpty: Boolean get() = events.isEmpty()
    val hasChord: Boolean get() = events.any { it.keys.size > 1 }
}

data class ScoreItem(
    val id: String,
    val name: String,
    val notation: String,
    val updatedAt: Long
)

data class PlayConfig(
    val stepMs: Int,
    val holdMs: Int,
    val jitterMs: Int
)

/** 悬浮窗右上角那个按钮切换的三种模式。 */
enum class PlayMode {
    SINGLE_LOOP,
    SEQUENTIAL,
    RANDOM;

    val label: String
        get() = when (this) {
            SINGLE_LOOP -> "单曲循环"
            SEQUENTIAL -> "顺序播放"
            RANDOM -> "随机播放"
        }

    val shortLabel: String
        get() = when (this) {
            SINGLE_LOOP -> "单曲"
            SEQUENTIAL -> "顺序"
            RANDOM -> "随机"
        }

    fun next(): PlayMode = when (this) {
        SINGLE_LOOP -> SEQUENTIAL
        SEQUENTIAL -> RANDOM
        RANDOM -> SINGLE_LOOP
    }

    companion object {
        fun fromInt(v: Int): PlayMode = when (v) {
            1 -> SEQUENTIAL
            2 -> RANDOM
            else -> SINGLE_LOOP
        }
    }
}
