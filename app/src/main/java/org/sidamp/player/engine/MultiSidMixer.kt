package org.sidamp.player.engine

import org.sidamp.player.format.PartMix
import org.sidamp.player.format.SaxSong
import org.sidamp.player.format.VideoClock
import org.sidamp.player.settings.ClockPreference
import org.sidamp.player.settings.GapKillerMode
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel
import kotlin.math.abs
import kotlin.math.sqrt

data class VoiceTelemetry(
    val voiceNumber: Int, // 1..24
    val semitone: Int,    // -1 if rest/off, 0..95 for C0..B7
    val waveform: Int,
    val gateOn: Boolean
)

/**
 * Coordinates 1..8 SidplayerEngine + SidChip instances:
 * - Authentic C64 60.00 Hz CIA Timer A pacing on both NTSC (17,045 cycles @ 1,022,727 Hz)
 *   and PAL (16,421 cycles @ 985,248 Hz) + JIF * 64 cycle period offsets (matches build_drv.py).
 * - Exact JIF-aware wall-clock elapsed time tracking so the progress bar matches LN duration.
 * - Acoustic Gap Killer ("listens to the end of the note"): waits for score trailing rests,
 *   monitors SID ADSR release envelopes & post-filter PCM peak until genuine silence, applies
 *   a click-free micro-fade, and honors Smart Strict (0s), Natural (+1s), Relaxed (+2s), or Full HLT.
 */
class MultiSidMixer(
    val sampleRate: Int = 48000
) {
    private var partBytes: List<ByteArray> = emptyList()
    /** Where each loaded part plays (same order as partBytes), from MX or the odd-left/even-right default. */
    private var partMix: List<PartMix> = emptyList()
    /** True when the song's MX names a placement for part 1 of a mono song. */
    private var monoHasMx: Boolean = false
    private var engines: Array<SidplayerEngine> = emptyArray()
    private var chips: Array<SidChip> = emptyArray()

    // Pre-allocated audio scratch buffers (zero GC pressure inside real-time audio loop)
    private var monoScratch = FloatArray(4096)
    private var accL = FloatArray(4096)
    private var accR = FloatArray(4096)

    private var useNtscCrystal: Boolean = true
    private var cpuClockHz: Double = 1022727.0
    private var baseCiaCycles: Double = 17045.0 // 17045 NTSC (60.00 Hz), 16421 PAL (60.00 Hz)
    private var samplesUntilNextTick: Double = 0.0

    var currentTick: Int = 0
        private set
    private var elapsedSongSecAt1x: Double = 0.0
    private var nominalDurationMs: Long = 180_000L
    var lengthTicks: Int = 0
        private set
    var musicEndTicks: Int = 0
        private set

    // Acoustic Gap Killer state
    private var tailActive: Boolean = false
    private var tailSamplesElapsed: Long = 0L
    private var quietConsecutiveSamples: Int = 0
    private var tailSilenced: Boolean = false
    private var postSilenceSamples: Long = 0L
    private var gapCutoffReached: Boolean = false

    @Volatile var sidModel: SidModel = SidModel.MOS_8580
        set(value) {
            field = value
            chips.forEach { it.sidModel = value }
        }

    @Volatile var stereoSeparation: Float = 0.75f

    /**
     * SIDAmp's own volume, 0-100 (Settings > Sound > Volume), apart from the phone's volume: lets SID songs sit at
     * a comfortable level next to other music. Applied last, after the song-ending listener, with an audio taper
     * (gain = (v/100)^2) so the steps sound even.
     */
    @Volatile var masterVolume: Int = 75
    @Volatile var monoMirror: Boolean = true
    @Volatile var gapKillerMode: GapKillerMode = GapKillerMode.NATURAL_1S
    @Volatile var tempoMultiplier: Double = 1.0 // 0.1x .. 2.0x
    @Volatile var duckGain: Float = 1.0f        // 1.0f normal, 0.25f when ducking for navigation

    val activeSidCount: Int
        get() = engines.size

    val activeLyricIndex: Int
        get() = engines.firstOrNull()?.flagCount ?: 0

    @Synchronized
    fun loadSong(song: SaxSong, config: SidAmpConfig) {
        // Keep each part's real number: a song with parts 1 and 3 plays both on the left.
        val partNumbers = (1..8).filter { song.parts.containsKey(it) }
        partBytes = partNumbers.map { song.parts.getValue(it) }
        partMix = partNumbers.map { song.mixFor(it) }
        monoHasMx = partNumbers.size == 1 &&
            ((song.mixBytes?.getOrNull(0)?.toInt() ?: 0) and 0xFF) in 1..3

        useNtscCrystal = when (config.clockPreference) {
            ClockPreference.FORCE_NTSC -> true
            ClockPreference.FORCE_PAL -> false
            ClockPreference.AUTO_NTSC -> song.videoClock != VideoClock.PAL
            ClockPreference.AUTO_PAL -> song.videoClock == VideoClock.NTSC
        }
        // Per SIDAmp C64 engine/build_drv.py:
        // NTSC: 1,022,727 Hz / 17,045 = 60.00 Hz; PAL: 985,248 Hz / 16,421 = 60.00 Hz!
        cpuClockHz = if (useNtscCrystal) 1022727.0 else 985248.0
        baseCiaCycles = if (useNtscCrystal) 17045.0 else 16421.0

        sidModel = config.sidModel
        stereoSeparation = config.stereoSeparation
        masterVolume = config.masterVolume
        monoMirror = config.monoMirrorSecondSid
        gapKillerMode = config.gapKillerMode

        lengthTicks = song.lengthTicks ?: 0
        musicEndTicks = song.musicEndTicks ?: 0

        val headerDurMs = song.durationMs()
        rebuildEngines()
        nominalDurationMs = if (headerDurMs > 0L) headerDurMs else preScanExactDurationMs()
        if (headerDurMs == 0L) {
            rebuildEngines()
        }
    }

    /**
     * For loose .MUS/.STR files without a .SAX LN chunk: the song's length, by running its engines (no sound) to
     * the end. Up to 2 hours of song time: a count of player calls alone cut songs with a fast player rate short
     * (Symphony No. 5 showed 13:05 of 25:05). Unless Song endings is Full Length, the length ends where playback
     * does: at the last note, not after rests that pad the end (Fore Side 2: 16:43, not 19:06).
     */
    private fun preScanExactDurationMs(): Long {
        if (engines.isEmpty()) return 180_000L
        var simSec = 0.0
        var lastMusicSec = 0.0
        while (simSec < 2 * 60 * 60 && !engines.all { it.isHalted }) {
            for (e in engines) e.stepFrame()
            simSec += currentTickDurationSecAt1x()
            if (!engines.all { it.isPastLastNote }) lastMusicSec = simSec
        }
        val endSec = if (gapKillerMode == GapKillerMode.OFF_FULL_HLT || lastMusicSec <= 0.0) simSec
            else minOf(simSec, lastMusicSec + gapKillerMode.postTailSeconds.coerceAtLeast(0.0))
        simSec = endSec
        return (simSec * 1000.0).toLong().coerceAtLeast(1000L)
    }

    @Synchronized
    private fun rebuildEngines() {
        engines = Array(partBytes.size) { idx -> SidplayerEngine(partBytes[idx]) }
        val chipCount = if (partBytes.size == 1) 2 else partBytes.size
        chips = Array(chipCount) {
            SidChip(sampleRate = sampleRate, sidModel = sidModel, cpuClockHz = cpuClockHz)
        }
        currentTick = 0
        elapsedSongSecAt1x = 0.0
        samplesUntilNextTick = 0.0
        resetGapKillerState()
    }

    private fun resetGapKillerState() {
        tailActive = false
        tailSamplesElapsed = 0L
        quietConsecutiveSamples = 0
        tailSilenced = false
        postSilenceSamples = 0L
        gapCutoffReached = false
    }

    private fun currentTickDurationSecAt1x(): Double {
        val jifOffset = engines.firstOrNull()?.jif ?: 0
        val adjustedPeriod = (baseCiaCycles + jifOffset * 64.0).coerceIn(4000.0, 65535.0)
        return adjustedPeriod / cpuClockHz
    }

    private fun samplesPerFrame(): Double {
        val tickSec = currentTickDurationSecAt1x() / tempoMultiplier.coerceIn(0.1, 4.0)
        return (sampleRate.toDouble() * tickSec).coerceAtLeast(32.0)
    }

    @Synchronized
    fun seekToMs(targetMs: Long) {
        if (engines.isEmpty()) return
        val targetSec = (targetMs.coerceAtLeast(0L)) / 1000.0
        if (targetSec < elapsedSongSecAt1x) {
            rebuildEngines()
        } else {
            resetGapKillerState()
        }
        while (elapsedSongSecAt1x < targetSec && !engines.all { it.isHalted }) {
            for (e in engines) e.stepFrame()
            elapsedSongSecAt1x += currentTickDurationSecAt1x()
            currentTick++
        }
        if (engines.size == 1) {
            val regs = engines[0].registers
            chips[0].applyRegisters(regs)
            if (monoMirror && chips.size > 1) chips[1].applyRegisters(regs)
        } else {
            for (i in engines.indices) chips[i].applyRegisters(engines[i].registers)
        }
        samplesUntilNextTick = samplesPerFrame()
    }

    fun currentPositionMs(): Long = (elapsedSongSecAt1x * 1000.0).toLong()

    fun durationMs(): Long = maxOf(nominalDurationMs, currentPositionMs())

    /** The song's listed length (LN, or the pre-scan): fixed for the whole song. */
    fun listedDurationMs(): Long = nominalDurationMs

    @Synchronized
    fun isSongFinished(): Boolean {
        if (engines.isEmpty()) return true
        if (gapKillerMode == GapKillerMode.OFF_FULL_HLT) {
            return engines.all { it.isHalted }
        }
        if (gapCutoffReached) return true
        // Even if all voices hit HLT, wait for any final release tail + configured breather unless already silent!
        if (engines.all { it.isHalted } && tailSilenced &&
            postSilenceSamples >= (gapKillerMode.postTailSeconds.coerceAtLeast(0.0) * sampleRate).toLong()
        ) {
            return true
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

    private fun ensureScratchCapacity(frames: Int) {
        if (monoScratch.size < frames) {
            val nextSize = maxOf(frames, monoScratch.size * 2)
            monoScratch = FloatArray(nextSize)
            accL = FloatArray(nextSize)
            accR = FloatArray(nextSize)
        }
    }

    /**
     * Renders stereo interleaved PCM16 samples (frames * 2 shorts). Returns frames rendered.
     */
    @Synchronized
    fun renderStereoPcm(outInterleaved: ShortArray, framesToRender: Int): Int {
        if (engines.isEmpty() || isSongFinished()) return 0
        ensureScratchCapacity(framesToRender)

        val mode = gapKillerMode
        var writtenFrames = 0

        while (writtenFrames < framesToRender) {
            if (samplesUntilNextTick <= 0.0) {
                if (mode == GapKillerMode.OFF_FULL_HLT && engines.all { it.isHalted }) {
                    break
                }
                if (!engines.all { it.isHalted }) {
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
                    elapsedSongSecAt1x += currentTickDurationSecAt1x()
                    currentTick++
                }
                samplesUntilNextTick += samplesPerFrame()

                // Check score-level end gate (isPastLastNote / ME / HLT)
                if (mode != GapKillerMode.OFF_FULL_HLT) {
                    // ME (the .SAX music end, in player calls) is where GAPLESS ends the song, as on
                    // the C64. Without ME, fall back to the engines' own last-note detection.
                    val scoreDone = engines.all { it.isHalted } ||
                        if (musicEndTicks > 0) currentTick >= musicEndTicks
                        else engines.all { it.isPastLastNote }
                    if (scoreDone) {
                        tailActive = true
                    } else {
                        // A phrase call or loop resumed musical notes; cancel tail monitor
                        resetGapKillerState()
                    }
                }
            }

            val chunk = minOf(
                framesToRender - writtenFrames,
                samplesUntilNextTick.toInt().coerceAtLeast(1)
            )

            for (k in 0 until chunk) {
                accL[k] = 0f
                accR[k] = 0f
            }

            val activeCount = if (engines.size == 1 && monoMirror) 2 else engines.size
            val norm = (1.0f / sqrt(activeCount.toFloat())) * duckGain
            val sep = stereoSeparation.coerceIn(0f, 1f)

            var maxEnv = 0f
            for (cIdx in 0 until activeCount) {
                if (!tailSilenced) {
                    chips[cIdx].renderSamples(monoScratch, chunk)
                    val env = chips[cIdx].maxEnvelopeLevel()
                    if (env > maxEnv) maxEnv = env

                    val pan = if (engines.size == 1) {
                        // Mono: centered (mirrored to both SIDs or not), unless MX places part 1.
                        if (monoHasMx) panOf(partMix[0], sep) else 0f
                    } else {
                        panOf(partMix.getOrElse(cIdx) { if (cIdx % 2 == 0) PartMix.LEFT else PartMix.RIGHT }, sep)
                    }
                    val gainL = ((1f - pan) * 0.5f + 0.25f) * norm
                    val gainR = ((1f + pan) * 0.5f + 0.25f) * norm

                    for (k in 0 until chunk) {
                        val s = monoScratch[k]
                        accL[k] += s * gainL
                        accR[k] += s * gainR
                    }
                }
            }

            // Acoustic Tail Listener: verify both ADSR envelope AND post-filter PCM peak have decayed!
            if (mode != GapKillerMode.OFF_FULL_HLT && tailActive) {
                if (!tailSilenced) {
                    var peak = 0f
                    for (k in 0 until chunk) {
                        val p = maxOf(abs(accL[k]), abs(accR[k]))
                        if (p > peak) peak = p
                    }
                    tailSamplesElapsed += chunk
                    val safetyMaxSamples = sampleRate * 6L // 6-second safety cap for stuck gates
                    if ((maxEnv < 1.2f && peak < 0.0018f) || tailSamplesElapsed >= safetyMaxSamples) {
                        quietConsecutiveSamples += chunk
                        // Require ~45ms of verified silence (or safety timeout) before declaring tail finished
                        if (quietConsecutiveSamples >= (sampleRate / 22) || tailSamplesElapsed >= safetyMaxSamples) {
                            // Smooth micro-fade across this final quiet block to prevent any DC click
                            for (k in 0 until chunk) {
                                val fade = 1.0f - (k.toFloat() / chunk.toFloat())
                                accL[k] *= fade
                                accR[k] *= fade
                            }
                            tailSilenced = true
                        }
                    } else {
                        quietConsecutiveSamples = 0
                    }
                } else {
                    postSilenceSamples += chunk
                    val requiredPostSamples = (mode.postTailSeconds.coerceAtLeast(0.0) * sampleRate).toLong()
                    if (postSilenceSamples >= requiredPostSamples) {
                        gapCutoffReached = true
                    }
                }
            }

            val vol = masterVolume.coerceIn(0, 100) / 100f
            val master = vol * vol
            for (k in 0 until chunk) {
                val outIdx = (writtenFrames + k) * 2
                outInterleaved[outIdx] = ((accL[k] * master).coerceIn(-1f, 1f) * 32760f).toInt().toShort()
                outInterleaved[outIdx + 1] = ((accR[k] * master).coerceIn(-1f, 1f) * 32760f).toInt().toShort()
            }

            writtenFrames += chunk
            samplesUntilNextTick -= chunk.toDouble()

            if (gapCutoffReached) break
        }
        return writtenFrames
    }

    private fun panOf(mix: PartMix, sep: Float): Float = when (mix) {
        PartMix.LEFT -> -sep
        PartMix.RIGHT -> sep
        PartMix.CENTER -> 0f
    }
}
