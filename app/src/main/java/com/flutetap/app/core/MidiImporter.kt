package com.flutetap.app.core

import kotlin.math.max

/**
 * 标准 MIDI 文件解析 + 折叠成七个按键的数字谱。
 * 支持 format 0/1、running status、速度变化、多轨合并。
 */
object MidiImporter {

    data class Note(val startMs: Long, val durMs: Long, val pitch: Int)

    private class RawNote(val startTick: Long, val durTick: Long, val pitch: Int)

    fun parse(bytes: ByteArray): List<Note> {
        var pos = 0

        fun need(n: Int) {
            if (pos + n > bytes.size) throw IllegalArgumentException("MIDI 文件不完整")
        }

        fun u8(): Int {
            need(1)
            return bytes[pos++].toInt() and 0xFF
        }

        fun u16(): Int = (u8() shl 8) or u8()

        fun u32(): Long {
            var v = 0L
            v = v or u8().toLong()
            v = (v shl 8) or u8().toLong()
            v = (v shl 8) or u8().toLong()
            v = (v shl 8) or u8().toLong()
            return v
        }

        fun vlq(): Int {
            var v = 0
            while (true) {
                val b = u8()
                v = (v shl 7) or (b and 0x7F)
                if ((b and 0x80) == 0) return v
                if (v > 0x0FFFFFFF) return v
            }
        }

        fun chunkId(): String {
            val sb = StringBuilder()
            for (i in 0 until 4) sb.append(u8().toChar())
            return sb.toString()
        }

        need(8)
        if (chunkId() != "MThd") throw IllegalArgumentException("这不是标准 MIDI 文件")
        val headerLen = u32().toInt()
        need(6)
        u16() // format，0/1/2 都按顺序轨解析即可
        val realTracks = u16()
        val division = u16()
        pos += (headerLen - 6).coerceAtLeast(0)
        if ((division and 0x8000) != 0) throw IllegalArgumentException("不支持 SMPTE 时间格式的 MIDI")

        val raw = ArrayList<RawNote>()
        val tempos = ArrayList<Pair<Long, Int>>()
        tempos.add(Pair(0L, 500000))

        val trackLimit = if (realTracks > 0) realTracks else 64
        for (t in 0 until trackLimit) {
            if (pos + 8 > bytes.size) break
            val id = chunkId()
            val len = u32().toInt()
            need(len)
            val end = pos + len
            if (id != "MTrk") {
                pos = end
                continue
            }
            var tick = 0L
            var running = 0
            val open = HashMap<Int, Long>()

            while (pos < end) {
                val loopStart = pos
                tick += vlq().toLong()
                var status = u8()
                if (status < 0x80) {
                    if (running == 0) break
                    pos--
                    status = running
                } else if (status < 0xF0) {
                    running = status
                }

                when {
                    status == 0xFF -> {
                        val type = u8()
                        val len2 = vlq()
                        if (type == 0x51 && len2 == 3) {
                            need(3)
                            val us = ((bytes[pos].toInt() and 0xFF) shl 16) or
                                ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                                (bytes[pos + 2].toInt() and 0xFF)
                            pos += 3
                            tempos.add(Pair(tick, us))
                        } else {
                            pos += len2
                        }
                    }

                    status == 0xF0 || status == 0xF7 -> {
                        val len2 = vlq()
                        pos += len2
                    }

                    status in 0xF1..0xF6 -> {
                        // 系统公共消息：按类型跳过数据字节
                        pos += when (status) {
                            0xF2 -> 2
                            0xF1, 0xF3 -> 1
                            else -> 0
                        }
                    }

                    status >= 0xF8 -> {
                        // 实时消息不带数据字节
                    }

                    else -> {
                        val cmd = status and 0xF0
                        val ch = status and 0x0F
                        when (cmd) {
                            0x80, 0x90 -> {
                                val note = u8()
                                val vel = u8()
                                val key = ch * 128 + note
                                if (cmd == 0x90 && vel > 0) {
                                    open[key] = tick
                                } else {
                                    val st = open.remove(key)
                                    if (st != null) {
                                        raw.add(RawNote(st, tick - st, note))
                                    }
                                }
                            }

                            0xA0, 0xB0, 0xE0 -> pos += 2
                            0xC0, 0xD0 -> pos += 1
                        }
                    }
                }
                if (pos > end) break
                if (pos == loopStart) break // 异常数据，避免死循环
            }
            pos = end
        }

        if (raw.isEmpty()) return emptyList()

        val sortedTempos = tempos.sortedBy { it.first }

        fun tickToMs(tick: Long): Double {
            var ms = 0.0
            var curTick = 0L
            var curUs = 500000
            val tpq = max(1, division).toDouble()
            for ((t, us) in sortedTempos) {
                if (t <= curTick) {
                    curUs = us
                    continue
                }
                if (t >= tick) break
                ms += (t - curTick) * curUs / tpq / 1000.0
                curTick = t
                curUs = us
            }
            ms += (tick - curTick) * curUs / tpq / 1000.0
            return ms
        }

        val out = ArrayList<Note>(raw.size)
        for (r in raw) {
            val s = tickToMs(r.startTick).toLong()
            val e = tickToMs(r.startTick + r.durTick).toLong()
            out.add(Note(s, max(30L, e - s), r.pitch))
        }
        out.sortBy { it.startMs }
        return out
    }

    /** 把音符合并成单声部事件，猜出调性后写成数字谱文本。 */
    fun toNotation(notes: List<Note>, stepMs: Int): String {
        if (notes.isEmpty()) return ""
        val mono = toMonophonic(notes)
        if (mono.isEmpty()) return ""

        val hist = DoubleArray(12)
        for (n in mono) {
            hist[((n.pitch % 12) + 12) % 12] += n.durMs.toDouble().coerceAtLeast(30.0)
        }
        val rootPc = Scale.detectRoot(hist)

        val t0 = mono.first().startMs
        val events = ArrayList<TapEvent>(mono.size)
        var lastStep = -1
        for (n in mono) {
            var step = ((n.startMs - t0) / stepMs.toLong()).toInt()
            if (step <= lastStep) step = lastStep + 1
            lastStep = step
            events.add(TapEvent(intArrayOf(Scale.degreeOfPitch(n.pitch, rootPc)), step))
        }
        if (events.isEmpty()) return ""
        val header = "// ${Scale.noteName(rootPc)} 大调\n"
        return header + NotationParser.render(events)
    }

    private fun toMonophonic(notes: List<Note>): List<Note> {
        val sorted = notes.sortedWith(compareBy({ it.startMs }, { -it.pitch }))
        val out = ArrayList<Note>()
        for (n in sorted) {
            val last = out.lastOrNull()
            if (last == null || n.startMs - last.startMs >= 30L) {
                out.add(n)
            } else if (n.pitch > last.pitch) {
                out[out.size - 1] = n
            }
        }
        return out
    }
}
