package com.flutetap.app.core

/**
 * 数字简谱解析（七个键版本）。
 *
 * 规则：
 *  1..7  按第 1~7 个键，每个占一格
 *  0     休止一格
 *  空格   休止一格
 *  -     延长一格（把下一个音往后推一格）
 *  (135) 同时按下 1、3、5，整组算一格
 *  |     小节线，不占时间
 *  换行   不影响时间，仅用于排版
 *  //    行注释（音频转谱生成的速度提示就写在这里）
 */
object NotationParser {

    private const val MAX_ERRORS = 4

    fun parse(text: String): ParsedScore {
        val events = ArrayList<TapEvent>()
        val errors = ArrayList<String>()
        var step = 0
        var i = 0

        while (i < text.length) {
            val c = text[i]
            when {
                c in '1'..'7' -> {
                    events.add(TapEvent(intArrayOf(c - '0'), step))
                    step++
                    i++
                }

                c == '0' -> {
                    step++
                    i++
                }

                c == '8' || c == '9' -> {
                    if (errors.size < MAX_ERRORS) {
                        errors.add("“$c”不是有效按键，这把琴只有 1-7 六个音，已跳过")
                    }
                    i++
                }

                c == '(' || c == '（' -> {
                    val close = findClose(text, i)
                    if (close < 0) {
                        if (errors.size < MAX_ERRORS) errors.add("括号没有闭合")
                        i++
                    } else {
                        val inner = text.substring(i + 1, close)
                        val keys = ArrayList<Int>()
                        for (ch in inner) {
                            if (ch in '1'..'7') {
                                val k = ch - '0'
                                if (!keys.contains(k)) keys.add(k)
                            }
                        }
                        if (keys.isEmpty()) {
                            if (errors.size < MAX_ERRORS) errors.add("括号里没有有效按键，已跳过")
                        } else {
                            val arr = IntArray(keys.size)
                            for (j in keys.indices) arr[j] = keys[j]
                            events.add(TapEvent(arr, step))
                            step++
                        }
                        i = close + 1
                    }
                }

                c == '-' || c == '—' || c == '_' -> {
                    step++
                    i++
                }

                c == ' ' || c == '\t' || c == ',' || c == '，' || c == '、' -> {
                    step++
                    i++
                }

                c == '|' || c == '\n' || c == '\r' -> {
                    i++
                }

                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') i++
                }

                else -> {
                    if (!c.isWhitespace() && errors.size < MAX_ERRORS) {
                        errors.add("跳过无法识别的字符“$c”")
                    }
                    i++
                }
            }
        }

        val totalSteps = if (events.isEmpty()) 0 else events.maxOf { it.step } + 1
        return ParsedScore(events, totalSteps, errors)
    }

    private fun findClose(text: String, start: Int): Int {
        var k = start + 1
        while (k < text.length) {
            if (text[k] == ')' || text[k] == '）') return k
            k++
        }
        return -1
    }

    /** 把事件列表还原成数字谱文本（用于 MIDI / 音频转谱后的结果）。 */
    fun render(events: List<TapEvent>, lineWidth: Int = 16): String {
        if (events.isEmpty()) return ""
        val minStep = events.minOf { it.step }
        val shifted = events.map { TapEvent(it.keys, it.step - minStep) }
        val total = shifted.maxOf { it.step } + 1
        val cells = arrayOfNulls<String>(total)
        for (e in shifted) {
            val sb = StringBuilder()
            for (k in e.keys) sb.append(('0' + k))
            cells[e.step] = sb.toString()
        }
        val out = StringBuilder()
        for (s in 0 until total) {
            if (s > 0 && s % lineWidth == 0) out.append('\n')
            val cell = cells[s]
            if (cell == null || cell.isEmpty()) {
                out.append(' ')
            } else if (cell.length == 1) {
                out.append(cell)
            } else {
                out.append('(').append(cell).append(')')
            }
        }
        return out.toString().trimEnd()
    }
}
