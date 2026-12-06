package org.sidamp.player.engine

/**
 * 1:1 Kotlin port of SIDAmp's engine/musdis.py.
 */
sealed class MusEvent {
    data class Note(
        val durCode: Int, // 0='A' (absolute), 1='U' (utility), 2..7 = whole..32nd
        val dot: Boolean,
        val tie: Boolean,
        val trip: Boolean,
        val acc: Int,
        val octave: Int,
        val note: Int, // 0 = rest, 1..7 = C..B
        val rawA: Int,
        val rawB: Int
    ) : MusEvent()

    data class Cmd(val mnemonic: String, val value: Int = 0, val strVal: String = "") : MusEvent()
}

data class SplitMus(val voices: List<ByteArray>, val creditBytes: ByteArray)

object MusDisassembler {
    private val CMD01 = mapOf(
        0x0 to "DCY", 0x2 to "CAL", 0x6 to "DEF",
        0x8 to "RLS", 0xA to "RES", 0xE to "VOL"
    )
    private val CMD6 = arrayOf(
        "TEM", "UTL", "PNT", "HED", "FLG", "P-S", "F-S", "VDP",
        "VRT", "AUT", "TPS", "AUX", "C6?", "D6?", "E6?", "F6?"
    )
    private val FLAGS = mapOf(
        0x1 to "FLT", 0x2 to "RNG", 0x3 to "SNC", 0x4 to "F-X", 0x5 to "3-O"
    )
    val WAVES = arrayOf("NOI", "TRI", "SAW", "T+S", "PUL", "P+T", "P+S", "ALL")
    val FMODES = arrayOf("OFF", "LP", "BP", "L+B", "HP", "H+L", "H+B", "ALL")

    fun split(data: ByteArray): SplitMus {
        if (data.size < 8) {
            val emptyHlt = byteArrayOf(0x01, 0x4F)
            return SplitMus(listOf(emptyHlt, emptyHlt, emptyHlt), ByteArray(0))
        }
        val l1 = (data[2].toInt() and 0xFF) or ((data[3].toInt() and 0xFF) shl 8)
        val l2 = (data[4].toInt() and 0xFF) or ((data[5].toInt() and 0xFF) shl 8)
        val l3 = (data[6].toInt() and 0xFF) or ((data[7].toInt() and 0xFF) shl 8)
        val lens = intArrayOf(l1, l2, l3)
        var p = 8
        val voices = ArrayList<ByteArray>(3)
        for (len in lens) {
            val end = (p + len).coerceIn(p, data.size)
            voices.add(data.copyOfRange(p, end))
            p = end
        }
        val credits = if (p < data.size) data.copyOfRange(p, data.size) else ByteArray(0)
        return SplitMus(voices, credits)
    }

    fun decodeEvent(a: Int, b: Int): MusEvent {
        if ((a and 3) == 0) {
            return MusEvent.Note(
                durCode = (a ushr 2) and 7,
                dot = (a and 0x20) != 0,
                tie = (a and 0x40) != 0,
                trip = (a and 0x80) != 0,
                acc = (b ushr 6) and 3,
                octave = 7 - ((b ushr 3) and 7),
                note = b and 7,
                rawA = a,
                rawB = b
            )
        }
        if (a == 1) {
            val lo = b and 15
            if ((lo and 7) == 4) {
                val mnem = if ((b and 0x80) != 0) "SUS" else "ATK"
                val v = (((b ushr 4) and 7) shl 1) or ((b ushr 3) and 1)
                return MusEvent.Cmd(mnem, v)
            }
            CMD01[lo]?.let { return MusEvent.Cmd(it, b ushr 4) }
            if (lo == 7) {
                return if ((b and 0x10) != 0) {
                    MusEvent.Cmd("F-M", strVal = FMODES[(b ushr 5) and 7])
                } else {
                    MusEvent.Cmd("WAV", strVal = WAVES[(b ushr 5) and 7])
                }
            }
            if (lo == 3 || lo == 0xB) {
                if ((b ushr 4) == 0) {
                    return MusEvent.Cmd("BMP", if (lo == 3) 1 else -1)
                }
                val flName = FLAGS[b ushr 4] ?: "FL${b ushr 4}"
                return MusEvent.Cmd(flName, if (lo == 0xB) 1 else 0)
            }
            if (b == 0x0F) return MusEvent.Cmd("TAL", 0)
            if (b == 0x2F) return MusEvent.Cmd("END", 0)
            if (b == 0x4F) return MusEvent.Cmd("HLT", 0)
            return MusEvent.Cmd("?01", b)
        }
        if ((a and 3) == 3) {
            return MusEvent.Cmd("POR", ((a ushr 2) shl 8) or b)
        }
        val lo = a and 15
        if (lo == 2) {
            return MusEvent.Cmd("P-W", ((a ushr 4) shl 8) or b)
        }
        if (lo == 6) {
            val m = CMD6[(a ushr 4) and 15]
            if (m == "P-S" || m == "F-S" || m == "AUT") {
                return MusEvent.Cmd(m, signed(b, 8))
            }
            if (m == "TPS") {
                val semis = b ushr 4
                val octs = (b ushr 1) and 7
                val tps = if ((b and 1) == 0) {
                    12 * (7 - octs) + semis
                } else {
                    -(12 * octs + 11 - semis)
                }
                return MusEvent.Cmd("TPS", tps)
            }
            return MusEvent.Cmd(m, b)
        }
        if (lo == 0xA) {
            val dtn = (((a ushr 5) shl 8) or b) - if ((a and 0x10) != 0) 2048 else 0
            return MusEvent.Cmd("DTN", dtn)
        }
        if (lo == 0xE) {
            if ((a and 0x10) == 0) {
                return MusEvent.Cmd("F-C", ((a ushr 5) shl 8) or b)
            }
            if ((a and 0x20) == 0) {
                return MusEvent.Cmd("MEA", ((a ushr 6) shl 8) or b)
            }
            return MusEvent.Cmd("JIF", signed(b, 8) * 4 + (a ushr 6))
        }
        return MusEvent.Cmd("?${a.toString(16)}", b)
    }

    private fun signed(v: Int, bits: Int): Int {
        val signBit = 1 shl (bits - 1)
        return if ((v and signBit) != 0) v - (1 shl bits) else v
    }
}
