package org.sidamp.player.engine

import org.sidamp.player.format.SaxSong
import org.sidamp.player.format.VideoClock
import org.sidamp.player.settings.ClockPreference
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel
import kotlin.math.roundToInt

data class VoiceTelemetry(
    val voiceNumber: Int, // 1..24
    val semitone: Int,    // -1 if rest/off, 0..95 for C0..B7
    val waveform: Int,
    val gateOn: Boolean
)

/**
 * Coordinates 1..8 SidplayerEngine + SidChip instances, stereo panning, mono-mirroring,
 * JIF frame timing, tempo scaling (steps 1..9), ME/gcheck gapless cutoff, and tickrun fast seeking.
 */
class MultiSidMixer(
    private val sampleRate: Int = 44100
) {
    private var partBytes: List<ByteArray> = emptyList()
    private var engines: Array<SidplayerEngine> = emptyArray()
    private var chips: Array<SidChip> = emptyArray()
    private var monoScratch = FloatArray(2048)

    private var baseHz: Double = 60.0
    private var cpuClockHz: Double = 1022727.0
    private var samplesUntilNextTick: Double = 0.0

    var currentTick: Int = 0
        private set
    var lengthTicks: Int = 0
        private set
    var musicEndTicks: Int = 0
        private set

    @Volatile var sidModel: SidModel = SidModel.MOS_6581
        set(value) {
            field = value
            chips.forEach { it.sidModel = value }
        }

    @Volatile var stereoSeparation: Float = 0.75f
    @Volatile var monoMirror: Boolean = true
    @Volatile var gaplessEnabled: Boolean = true
    @Volatile var tempoMultiplier: Double = 1.0 // 0.5x .. 2.0x

    val activeSidCount: Int
        get() = engines.size

    val activeLyricIndex: Int
        get() = engines.firstOrNull()?.flagCount ?: 0

    @Synchronized
    fun loadSong(song: SaxSong, config: SidAmpConfig) {
        val orderedParts = (1..8).mapNotNull { song.parts[it] }
        partBytes = orderedParts

        val useNtsc = when (config.clockPreference) {
            ClockPreference.FORCE_NTSC -> true
            ClockPreference.FORCE_PAL -> false
            ClockPreference.AUTO_NTSC -> song.videoClock != VideoClock.PAL
            ClockPreference.AUTO_PAL -> song.videoClock == VideoClock.NTSC
        }
        baseHz = if (useNtsc) 60.0 else 50.0
        cpuClockHz = if (useNtsc) 1022727.0 else 985248.0

        sidModel = config.sidModel
        stereoSeparation = config.stereoSeparation
        monoMirror = config.monoMirrorSecondSid
        gaplessEnabled = config.gaplessPlayback

        lengthTicks = song.lengthTicks ?: 0
        musicEndTicks = song.musicEndTicks ?: 0
        rebuildEngines()
    }

    @Synchronized
    private fun rebuildEngines() {
        engines = Array(partBytes.size) { idx -> SidplayerEngine(partBytes[idx]) }
        val chipCount = if (partBytes.size == 1) 2 else partBytes.size // 2nd chip ready for mono-mirror
        chips = Array(chipCount) {
            SidChip(sampleRate = sampleRate, sidModel = sidModel, cpuClockHz = cpuClockHz)
        }
        currentTick = 0
        samplesUntilNextTick = 0.0
    }

    @Synchronized
    fun seekToMs(targetMs: Long) {
        if (engines.isEmpty()) return
        val targetTick = ((targetMs / 1000.0) * baseHz).roundToInt().coerceAtLeast(0)
        if (targetTick < currentTick) {
            rebuildEngines()
        }
        // Fast silent tickrun (identical to SIDAmp DRV.OBJ tickrun!)
        while (currentTick < targetTick && !isSongFinished()) {
            for (e in engines) e.stepFrame()
            currentTick++
        }
        // Apply current register state to SID chips without clicking
        if (engines.size == 1) {
            val regs = engines[0].registers
            chips[0].applyRegisters(regs)
            if (monoMirror && chips.size > 1) chips[1].applyRegisters(regs)
        } else {
            for (i in engines.indices) chips[i].applyRegisters(engines[i].registers)
        }
        samplesUntilNextTick = samplesPerFrame()
    }

    fun currentPositionMs(): Long = ((currentTick.toDouble() / baseHz) * 1000.0).toLong()

    fun durationMs(): Long {
        if (lengthTicks > 0) {
            return ((lengthTicks.toDouble() / baseHz) * 1000.0).toLong()
        }
        return 180_000L
    }

    @Synchronized
    fun isSongFinished(): Boolean {
        if (engines.isEmpty()) return true
        if (engines.all { it.isHalted }) return true
        if (gaplessEnabled) {
            if (musicEndTicks > 0 && currentTick >= musicEndTicks) return true
            if (engines.all { it.isPastLastNote }) return true
        }
        return false
    }

    @Synchronized
    fun snapshotVoices(): List<VoiceTelemetry> {
        val list = ArrayList<VoiceTelemetry>(engines.size * 3)
        for (eIdx in engines.indices) {
            for (v in engines[eIdx].voices) {
                list.add(
                    VoiceTelemetry(
                        voiceNumber = eIdx * 3 + v.index + 1,
                        semitone = if (v.gate != 0 && !v.rest && !v.halt) v.activeSemitone else -1,
                        waveform = v.wave,
                        gateOn = v.gate != 0 && !v.rest && !v.halt
                    )
                )
            }
        }
        return list
    }

    private fun samplesPerFrame(): Double {
        val jifOffset = engines.firstOrNull()?.jif ?: 0
        val baseCia = if (baseHz > 55.0) 17045.0 else 19705.0
        val adjustedPeriod = (baseCia + jifOffset * 64.0).coerceIn(4000.0, 65535.0)
        val effectiveHz = (cpuClockHz / adjustedPeriod) * tempoMultiplier.coerceIn(0.25, 4.0)
        return (sampleRate / effectiveHz).coerceAtLeast(32.0)
    }

    /**
     * Renders stereo interleaved PCM16 samples (frames * 2 shorts). Returns frames rendered.
     */
    @Synchronized
    fun renderStereoPcm(outInterleaved: ShortArray, framesToRender: Int): Int {
        if (engines.isEmpty() || isSongFinished()) return 0
        if (monoScratch.size < framesToRender) {
            monoScratch = FloatArray(framesToRender)
        }

        var writtenFrames = 0
        while (writtenFrames < framesToRender) {
            if (samplesUntilNextTick <= 0.0) {
                if (isSongFinished()) break
                if (engines.size == 1) {
                    val regs = engines[0].stepFrame()
                    chips[0].applyRegisters(regs)
                    if (monoMirror && chips.size > 1) chips[1].applyRegisters(regs)
                } else {
                    for (i in engines.indices) {
                        val regs = engines[i].stepFrame()
                        chips[i].applyRegisters(regs)
                    }
                }
                currentTick++
                samplesUntilNextTick += samplesPerFrame()
            }

            val chunk = minOf(
                framesToRender - writtenFrames,
                samplesUntilNextTick.toInt().coerceAtLeast(1)
            )

            var accL = FloatArray(chunk)
            var accR = FloatArray(chunk)

            val activeCount = if (engines.size == 1 && monoMirror) 2 else engines.size
            val norm = 1.0f / kotlin.math.sqrt(activeCount.toFloat())
            val sep = stereoSeparation.coerceIn(0f, 1f)

            for (cIdx in 0 until activeCount) {
                chips[cIdx].renderSamples(monoScratch, chunk)
                // Odd parts (1, 3, 5, 7 -> idx 0, 2, 4, 6) pan Left; Even parts (2, 4, 6, 8 -> idx 1, 3, 5, 7) pan Right
                val pan = if (engines.size == 1 && !monoMirror) {
                    0f
                } else if (cIdx % 2 == 0) {
                    -sep
                } else {
                    sep
                }
                val gainL = ((1f - pan) * 0.5f + 0.25f) * norm
                val gainR = ((1f + pan) * 0.5f + 0.25f) * norm

                for (k in 0 until chunk) {
                    val s = monoScratch[k]
                    accL[k] += s * gainL
                    accR[k] += s * gainR
                }
            }

            for (k in 0 until chunk) {
                val outIdx = (writtenFrames + k) * 2
                outInterleaved[outIdx] = (accL[k].coerceIn(-1f, 1f) * 32760f).toInt().toShort()
                outInterleaved[outIdx + 1] = (accR[k].coerceIn(-1f, 1f) * 32760f).toInt().toShort()
            }

            writtenFrames += chunk
            samplesUntilNextTick -= chunk.toDouble()
        }
        return writtenFrames
    }
}
