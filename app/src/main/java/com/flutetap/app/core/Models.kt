package com.flutetap.app.core

/** 一次点击：keys 为一组按键编号（1..8），同时按下的为一组。 */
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
    val jitterMs: Int,
    val loop: Boolean
)
