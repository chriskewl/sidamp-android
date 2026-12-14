package org.sidamp.player.engine

import kotlin.math.floor
import kotlin.math.pow

/**
 * 1:1 Kotlin port of SIDAmp's clean-room engine/model.py + xcode.s (gscan / gcheck gapless).
 * Produces the exact 25 SID register writes per frame for one 3-voice SID chip.
 */
/** Phrase calls a voice can nest (DEF counts as one level): 4, as in SIDAmp for the C64 (docs/MUS_SPEC.md). */
private const val CALL_DEPTH = 4

class SidplayerEngine(musBytes: ByteArray) {
    companion object {
        private val SEMI = intArrayOf(0, 0, 2, 4, 5, 7, 9, 11)
        private val ACCD = intArrayOf(2, 1, 0, -1)
        private val B7 = intArrayOf(
            34334, 36376, 38539, 40830, 43258, 45830,
            48556, 51443, 54502, 57743, 61176, 64814
        )
        private val B6 = IntArray(12) { i ->
            floor(440.0 * 2.0.pow((72 + i - 57) / 12.0) * (1 shl 24) / 1022727.0).toInt()
        }
        val FREQ_TABLE = IntArray(96) { n ->
            if (n / 12 == 7) B7[n % 12] else B6[n % 12] ushr (6 - n / 12)
        }
        private val WAVE_MAP = mapOf(
            "NOI" to 0x80, "TRI" to 0x10, "SAW" to 0x20, "T+S" to 0x30,
            "PUL" to 0x40, "P+T" to 0x50, "P+S" to 0x60, "ALL" to 0x70
        )
    }

    internal data class CallFrame(val isDef: Boolean, val data: ByteArray? = null, val pc: Int = 0)
    internal data class PhraseRef(val data: ByteArray, val pc: Int)

    class VoiceState(val index: Int, var data: ByteArray) {
        val rootData: ByteArray = data
        var pc: Int = 0
        var lastMusicalRootPc: Int = 0
        var dur: Int = 0
        var age: Int = 0
        var gate: Int = 0
        var tie: Boolean = false
        var tieIn: Boolean = false
        var rest: Boolean = false
        var halt: Boolean = false
        var gliding: Boolean = false
        var pDown: Boolean = false
        var hold1: Boolean = false

        var wave: Int = 0x40
        var atk: Int = 2
        var dcy: Int = 0
        var sus: Int = 15
        var rls: Int = 5
        var pw: Int = 2048
        var pwBase: Int = 2048
        var pnt: Int = 4
        var hld: Int = 0
        var tps: Int = 0
        var dtn: Int = 0
        var vdp: Int = 0
        var vph: Int = 0
        var vdir: Int = 1
        var vlat: Int = 0
        var vrt: Int = 1
        var voff: Int = 0
        var ps: Int = 0
        var por: Int = 0

        var freq: Int = 0
        var target: Int = 0
        var base: Int = 0
        var activeSemitone: Int = -1

        var flt: Int = 0
        var rng: Int = 0
        var snc: Int = 0

        var repPc: Int = 0
        var repCount: Int = 0
        var hasRep: Boolean = false
        internal val calls = ArrayDeque<CallFrame>(8)

        var outFreq: Int = 0
        var outPw: Int = 2048
        var outCtrl: Int = 0x40
        var outAd: Int = 0x20
        var outSr: Int = 0xF5

        init {
            // gscan equivalent: locate offset after last real note or CAL in root voice data
            var p = 0
            while (p + 1 < rootData.size) {
                val a = rootData[p].toInt() and 0xFF
                val b = rootData[p + 1].toInt() and 0xFF
                p += 2
                if ((a and 3) == 0) {
                    if ((a and 0x1C) == 0 || (b and 7) != 0) {
                        lastMusicalRootPc = p
                    }
                } else if (a == 1) {
                    if (b == 0x4F) break
                    if ((b and 15) == 2) lastMusicalRootPc = p
                }
            }
        }
    }

    val voices: Array<VoiceState>
    var tem: Int = 144
    var utl: Int = 12
    var vol: Int = 8
    var fc: Int = 0
    var res: Int = 0
    var fmode: Int = 0
    var fx: Int = 1
    var v3off: Int = 0
    var fs: Int = 0
    var fsOwner: Int = -1
    var fcv: Int = 0
    var fsActive: Boolean = false
    var aut: Int = 0
    var autVoice: Int = -1
    var flagValue: Int = 0
    var flagCount: Int = 0 // E_FCNT: increments on every FLG command for .WDS lyric sync
    var jif: Int = 0

    private val phrases = HashMap<Int, PhraseRef>()
    val registers = IntArray(25)

    init {
        val split = MusDisassembler.split(musBytes)
        voices = Array(3) { i -> VoiceState(i, split.voices[i]) }
    }

    val isHalted: Boolean
        get() = voices.all { it.halt }

    /**
     * Matches SIDAmp xcode.s gcheck: true when all voices have either halted or passed their last real note into trailing rests.
     */
    val isPastLastNote: Boolean
        get() = voices.all { v ->
            v.halt || (v.data === v.rootData &&
                // A repeat that starts after the last note only repeats rests (padding at a song's end), and a
                // phrase opened with DEF but never closed doesn't hold the song open: only a CAL waiting to return does.
                (!v.hasRep || v.repPc >= v.lastMusicalRootPc) && v.calls.none { !it.isDef } &&
                v.rest && v.pc >= v.lastMusicalRootPc)
        }

    private fun computeDuration(a: Int): Int {
        val d = (a ushr 2) and 7
        var j = when (d) {
            1, 0 -> utl
            else -> tem ushr (d - 2)
        }
        j = when {
            (a and 0xA0) == 0xA0 -> j + j / 2 + j / 4 // dot + triplet = double dot
            (a and 0x20) != 0 -> j + j / 2
            (a and 0x80) != 0 -> (j * 2) / 3
            else -> j
        }
        return if (j == 0) 256 else j
    }

    private fun fetch(v: VoiceState) {
        var safety = 0
        while (safety++ < 512) {
            if (v.pc + 1 >= v.data.size) {
                v.halt = true
                v.gate = 0
                v.activeSemitone = -1
                return
            }
            val a = v.data[v.pc].toInt() and 0xFF
            val b = v.data[v.pc + 1].toInt() and 0xFF
            v.pc += 2

            when (val ev = MusDisassembler.decodeEvent(a, b)) {
                is MusEvent.Note -> {
                    if (ev.durCode == 0) {
                        var n = ev.octave * 12 + SEMI[ev.note] + ACCD[ev.acc] + v.tps
                        n = n.coerceIn(0, 95)
                        val f = (FREQ_TABLE[n] + v.dtn) and 0xFFFF
                        v.base = f
                        v.target = f
                        v.freq = f
                        v.gate = 1
                        v.rest = false
                        v.activeSemitone = n
                        continue
                    }
                    val tiePrev = v.tie
                    v.tieIn = tiePrev
                    v.tie = ev.tie
                    v.dur = computeDuration(a)
                    v.age = 0
                    if (ev.note == 0) {
                        v.rest = true
                        v.gate = 0
                        v.activeSemitone = -1
                        if (v.base != v.target) {
                            v.base = v.target
                            v.freq = v.target
                        }
                    } else {
                        v.rest = false
                        var n = ev.octave * 12 + SEMI[ev.note] + ACCD[ev.acc] + v.tps
                        while (n > 95) n -= 12
                        while (n < 0) n += 12
                        v.activeSemitone = n
                        val f = (FREQ_TABLE[n] + v.dtn) and 0xFFFF
                        if (aut != 0 && v.index == autVoice && !tiePrev) {
                            fc = (aut + (n * 5 + 1).floorDiv(3)) and 0x7FF
                        }
                        if (v.por != 0) v.base = v.target
                        v.target = f
                        if (v.por == 0) v.base = v.target
                        if (!tiePrev) {
                            v.gate = 1
                            if (v.ps != 0) v.pw = v.pwBase
                        }
                    }
                    return
                }
                is MusEvent.Cmd -> {
                    executeCommand(v, ev)
                    if (v.halt) return
                }
            }
        }
    }

    private fun executeCommand(v: VoiceState, cmd: MusEvent.Cmd) {
        val x = cmd.value
        when (cmd.mnemonic) {
            "TEM" -> tem = if (x == 0) 256 else x
            "UTL" -> utl = if (x == 0) 256 else x
            "VOL" -> vol = x and 0x0F
            "ATK" -> v.atk = x and 0x0F
            "DCY" -> v.dcy = x and 0x0F
            "SUS" -> v.sus = x and 0x0F
            "RLS" -> v.rls = x and 0x0F
            "WAV" -> v.wave = WAVE_MAP[cmd.strVal] ?: 0x40
            "P-W" -> {
                v.pw = x and 0xFFFF
                v.pwBase = v.pw
            }
            "PNT" -> v.pnt = x
            "HED" -> {
                v.repPc = v.pc
                v.repCount = x
                v.hasRep = true
            }
            "TAL" -> if (v.hasRep) {
                v.repCount -= 1
                if (v.repCount > 0) v.pc = v.repPc else v.hasRep = false
            }
            "DEF" -> {
                phrases[x] = PhraseRef(v.data, v.pc)
                if (v.calls.size < CALL_DEPTH) v.calls.addLast(CallFrame(isDef = true))
            }
            "CAL" -> {
                val targetPhrase = phrases[x]
                if (targetPhrase != null && v.calls.size < CALL_DEPTH) {
                    v.calls.addLast(CallFrame(isDef = false, data = v.data, pc = v.pc))
                    v.data = targetPhrase.data
                    v.pc = targetPhrase.pc
                }
            }
            "END" -> if (v.calls.isNotEmpty()) {
                val frame = v.calls.removeLast()
                if (!frame.isDef && frame.data != null) {
                    v.data = frame.data
                    v.pc = frame.pc
                }
            }
            "HLT" -> {
                v.halt = true
                v.gate = 0
                v.activeSemitone = -1
            }
            "TPS" -> v.tps = x
            "DTN" -> v.dtn = x
            "VDP" -> v.vdp = x
            "VRT" -> v.vrt = if (x == 0) 256 else x
            "P-S" -> v.ps = x
            "POR" -> v.por = x
            "FLG" -> {
                flagValue = x
                flagCount += 1
            }
            "BMP" -> vol = (vol + x).coerceIn(0, 15)
            "FLT" -> v.flt = x
            "RNG" -> v.rng = x
            "SNC" -> v.snc = x
            "F-X" -> fx = x
            "3-O" -> v3off = x
            "F-C" -> {
                fc = x and 0x7FF
                fcv = (fc shl 3) and 0xFFFF
                fsActive = false
            }
            "RES" -> res = x and 0x0F
            "F-M" -> {
                val idx = MusDisassembler.FMODES.indexOf(cmd.strVal)
                if (idx >= 0) fmode = idx
            }
            "F-S" -> {
                fs = x
                fsOwner = v.index
            }
            "AUT" -> {
                aut = x
                autVoice = v.index
            }
            "JIF" -> jif = x
        }
    }

    /**
     * Advances 1 player frame (jiffy) and updates the 25 SID registers.
     */
    fun stepFrame(): IntArray {
        for (v in voices) {
            if (v.halt) continue
            if (v.dur == 0) {
                fetch(v)
            } else {
                v.age += 1
            }
            if (v.halt) continue

            val left = v.dur - v.age
            if (!v.rest && !v.tie && v.pnt != 0 && left <= v.pnt && v.age >= maxOf(1, v.hld)) {
                v.gate = 0
            }
            if (v.por != 0 && !v.rest && v.age == 0) {
                v.gliding = true
                if (v.target > v.base) v.pDown = false
                else if (v.target < v.base) v.pDown = true
            }
            if (v.por != 0 && v.age > 0 && !v.rest && v.gliding) {
                if (!v.pDown) {
                    v.base = (v.base + v.por) and 0xFFFF
                    if (v.base >= v.target) v.base = v.target
                } else {
                    v.base = (v.base - v.por) and 0xFFFF
                    if (v.base <= v.target) v.base = v.target
                }
                if (v.base == v.target) {
                    v.gliding = false
                    v.hold1 = true
                }
            }

            val glide = v.base != v.target || v.hold1
            v.hold1 = false
            val on = v.gate != 0 && !v.rest && !glide
            if (on) {
                if (v.age > 0 && v.vdp != 0) {
                    if (v.vph == 0) v.vlat = v.vdp
                    v.vph += v.vdir
                    if ((v.vdir > 0 && v.vph >= v.vrt) || (v.vdir < 0 && v.vph <= -v.vrt)) {
                        v.vdir = -v.vdir
                    }
                }
                if (v.vph == 0) v.vlat = v.vdp
            }
            if (on) {
                v.voff = if (v.vdp != 0) v.vph * v.vlat else 0
            } else if (glide && !v.rest) {
                v.voff = if (v.vdp != 0) v.vph * v.vlat else 0
            } else {
                if (!v.rest) {
                    v.vph = 0
                    v.vdir = 1
                    v.vlat = v.vdp
                }
                v.voff = 0
            }

            if (!v.rest) v.freq = (v.base + v.voff) and 0xFFFF
            if (v.ps != 0 && v.age > 0 && !v.rest) v.pw = (v.pw + v.ps) and 0xFFFF

            if (fs != 0 && v.index == fsOwner && !v.rest) {
                if (v.age == 0) {
                    if (!v.tieIn) {
                        fcv = (fc shl 3) and 0xFFFF
                        fsActive = true
                    }
                } else if (fsActive) {
                    fcv = (fcv + fs) and 0xFFFF
                }
            }

            v.outFreq = v.freq
            v.outPw = v.pw
            v.outCtrl = v.wave or v.gate or (v.rng shl 2) or (v.snc shl 1)
            v.outAd = (v.atk shl 4) or v.dcy
            v.outSr = (v.sus shl 4) or v.rls

            if (v.age + 1 >= v.dur) v.dur = 0
        }

        for (i in 0 until 3) {
            val v = voices[i]
            val o = 7 * i
            if (v.halt) {
                registers[o + 4] = registers[o + 4] and 0xFE // gate off on halted voice
                continue
            }
            registers[o] = v.outFreq and 0xFF
            registers[o + 1] = (v.outFreq ushr 8) and 0xFF
            registers[o + 2] = v.outPw and 0xFF
            registers[o + 3] = (v.outPw ushr 8) and 0x0F
            registers[o + 5] = v.outAd and 0xFF
            registers[o + 6] = v.outSr and 0xFF
            registers[o + 4] = v.outCtrl and 0xFF
        }

        val cl: Int
        val ch: Int
        if (fsActive && fs != 0) {
            cl = fcv and 7
            ch = (fcv ushr 3) and 0xFF
        } else {
            cl = (fc ushr 8) and 7
            ch = fc and 0xFF
        }
        registers[0x15] = cl
        registers[0x16] = ch
        val fltMask = (if (voices[0].flt != 0) 1 else 0) or
            (if (voices[1].flt != 0) 2 else 0) or
            (if (voices[2].flt != 0) 4 else 0)
        registers[0x17] = ((res and 0x0F) shl 4) or fltMask or ((fx and 1) shl 3)
        registers[0x18] = ((fmode and 7) shl 4) or ((v3off and 1) shl 7) or (vol and 0x0F)
        return registers
    }
}
