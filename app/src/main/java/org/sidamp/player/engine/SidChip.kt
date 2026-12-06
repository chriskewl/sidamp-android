package org.sidamp.player.engine

import org.sidamp.player.settings.SidModel
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure-Kotlin MOS 6581 / MOS 8580 SID synthesizer.
 * Models 24-bit phase accumulators, 23-bit LFSR noise, ring modulation, hard sync,
 * hardware exponential ADSR rate counters, combined waveform behavior (6581 vs 8580),
 * and Chamberlin two-integrator state-variable resonant filter with distinct
 * 6581 nonlinear S-curve + analog saturation vs 8580 linear exponential cutoff curves.
 */
class SidChip(
    private val sampleRate: Int = 44100,
    @Volatile var sidModel: SidModel = SidModel.MOS_6581,
    @Volatile var cpuClockHz: Double = 1022727.0
) {
    companion object {
        // Hardware SID ADSR clock rate periods (in C64 CPU cycles)
        private val ADSR_CYCLES = intArrayOf(
            9, 32, 63, 95, 149, 220, 267, 313,
            392, 977, 1954, 3126, 3907, 11720, 19532, 31251
        )
    }

    private enum class EnvStage { ATTACK, DECAY, SUSTAIN, RELEASE }

    private class Channel {
        var freqReg: Int = 0
        var pwReg: Int = 2048
        var ctrlReg: Int = 0
        var prevGate: Boolean = false
        var attack: Int = 0
        var decay: Int = 0
        var sustain: Int = 0
        var release: Int = 0

        var phase: Double = 0.0
        var prevMsb: Boolean = false
        var lfsr: Int = 0x7FFFF8
        var noiseOut: Float = 0f

        var envStage: EnvStage = EnvStage.RELEASE
        var envLevel: Float = 0f // 0f..255f
    }

    private val ch = Array(3) { Channel() }
    private var fcRaw: Int = 0
    private var filterRes: Int = 0
    private var filterMask: Int = 0
    private var filterMode: Int = 0
    private var voice3Off: Boolean = false
    private var masterVol: Int = 15

    private var lowPass: Float = 0f
    private var bandPass: Float = 0f
    private var dcPrevX: Float = 0f
    private var dcPrevY: Float = 0f


    /**
     * Highest active ADSR envelope level (0f..255f) across the 3 voices on this SID chip,
     * scaled by master volume — used by the smart acoustic gap killer so release tails never clip.
     */
    fun maxEnvelopeLevel(): Float {
        if (masterVol == 0) return 0f
        val maxCh = maxOf(ch[0].envLevel, ch[1].envLevel, if (voice3Off && (filterMask and 4) == 0) 0f else ch[2].envLevel)
        return maxCh * (masterVol / 15.0f)
    }

    fun reset() {
        for (c in ch) {
            c.phase = 0.0
            c.prevGate = false
            c.lfsr = 0x7FFFF8
            c.envStage = EnvStage.RELEASE
            c.envLevel = 0f
        }
        lowPass = 0f
        bandPass = 0f
        dcPrevX = 0f
        dcPrevY = 0f
    }

    fun applyRegisters(regs: IntArray) {
        for (i in 0 until 3) {
            val o = i * 7
            val c = ch[i]
            c.freqReg = (regs[o] and 0xFF) or ((regs[o + 1] and 0xFF) shl 8)
            c.pwReg = (regs[o + 2] and 0xFF) or ((regs[o + 3] and 0x0F) shl 8)
            c.attack = (regs[o + 5] ushr 4) and 0x0F
            c.decay = regs[o + 5] and 0x0F
            c.sustain = (regs[o + 6] ushr 4) and 0x0F
            c.release = regs[o + 6] and 0x0F

            val ctrl = regs[o + 4] and 0xFF
            val gate = (ctrl and 0x01) != 0
            if (gate && !c.prevGate) {
                c.envStage = EnvStage.ATTACK
            } else if (!gate && c.prevGate) {
                c.envStage = EnvStage.RELEASE
            }
            if ((ctrl and 0x08) != 0) {
                // TEST bit resets phase and unlocks noise LFSR
                c.phase = 0.0
                c.lfsr = 0x7FFFF8
            }
            c.prevGate = gate
            c.ctrlReg = ctrl
        }
        fcRaw = ((regs[0x16] and 0xFF) shl 3) or (regs[0x15] and 0x07) // 0..2047
        filterMask = regs[0x17] and 0x07
        filterRes = (regs[0x17] ushr 4) and 0x0F
        masterVol = regs[0x18] and 0x0F
        filterMode = (regs[0x18] ushr 4) and 0x07
        voice3Off = (regs[0x18] and 0x80) != 0
    }

    fun renderSamples(outMono: FloatArray, count: Int) {
        val model = sidModel
        val cyclesPerSample = cpuClockHz / sampleRate.toDouble()
        val phaseScale = cyclesPerSample / 16777216.0

        // Compute filter coefficients per block (distinct 6581 vs 8580 hardware curves)
        val cutoffHz = computeCutoffHz(fcRaw, model)
        // 2x oversampled Chamberlin SVF stability
        val fCoeff = (2.0 * sin(PI * (cutoffHz.coerceIn(30.0, sampleRate * 0.42)) / (sampleRate * 2.0))).toFloat()
        val qDamp = if (model == SidModel.MOS_6581) {
            // 6581 has softer resonance peak (~1 / Q)
            (1.0f / (0.55f + (filterRes / 15.0f) * 2.4f))
        } else {
            // 8580 has sharper, cleaner resonance
            (1.0f / (0.50f + (filterRes / 15.0f) * 3.4f))
        }
        // 6581 exhibits subtle background DC/mixer warmth bias
        val voiceDcOffset = if (model == SidModel.MOS_6581) 0.035f else 0.0f
        val volGain = masterVol / 15.0f

        for (s in 0 until count) {
            // 1. Advance oscillators & hard-sync
            for (i in 0 until 3) {
                val c = ch[i]
                if ((c.ctrlReg and 0x08) != 0) continue
                val prevPhase = c.phase
                val step = c.freqReg * phaseScale
                c.phase += step
                if (c.phase >= 1.0) c.phase -= 1.0

                // Clock LFSR when bit 19 (~16x per cycle) flips
                if ((prevPhase * 16.0).toInt() != (c.phase * 16.0).toInt()) {
                    val bit0 = ((c.lfsr ushr 22) xor (c.lfsr ushr 17)) and 1
                    c.lfsr = ((c.lfsr shl 1) or bit0) and 0x7FFFFF
                    val n12 = ((c.lfsr ushr 11) and 0xFFF)
                    c.noiseOut = (n12 / 2047.5f) - 1.0f
                }

                val curMsb = c.phase >= 0.5
                // Hard sync checks modulator ((i + 2) % 3) rising MSB edge -> syncs target i
                c.prevMsb = curMsb
            }

            // Apply hard sync between modulator (i+2)%3 and carrier i
            for (i in 0 until 3) {
                val c = ch[i]
                if ((c.ctrlReg and 0x02) != 0) {
                    val mod = ch[(i + 2) % 3]
                    val modStep = mod.freqReg * phaseScale
                    if (mod.phase < modStep) {
                        c.phase = 0.0
                    }
                }
            }

            // 2. Step ADSR envelopes & synthesize waveforms
            var filteredIn = 0f
            var directOut = 0f

            for (i in 0 until 3) {
                val c = ch[i]
                stepEnvelope(c, cyclesPerSample.toFloat())
                val modPhase = ch[(i + 2) % 3].phase
                val waveSample = generateWaveform(c, modPhase, model)
                val envNorm = c.envLevel / 255.0f
                val voiced = (waveSample * envNorm) + (if (c.envLevel > 1f) voiceDcOffset else 0f)

                val routedToFilter = (filterMask and (1 shl i)) != 0
                if (routedToFilter) {
                    filteredIn += voiced
                } else if (!(i == 2 && voice3Off)) {
                    directOut += voiced
                }
            }

            // 3. 2x Oversampled Resonant State-Variable Filter
            if (model == SidModel.MOS_6581) {
                // 6581 pre-filter FET soft distortion when hot
                filteredIn = tanh(filteredIn * 0.85f) * 1.15f
            } else {
                filteredIn *= 0.90f
            }

            var hp = 0f
            repeat(2) {
                hp = filteredIn - lowPass - qDamp * bandPass
                bandPass = (bandPass + fCoeff * hp).coerceIn(-4f, 4f)
                lowPass = (lowPass + fCoeff * bandPass).coerceIn(-4f, 4f)
            }

            var filterOut = 0f
            if ((filterMode and 0x01) != 0) filterOut += lowPass
            if ((filterMode and 0x02) != 0) filterOut += bandPass
            if ((filterMode and 0x04) != 0) filterOut += hp

            var mixed = (directOut + filterOut) * volGain * 0.36f
            if (model == SidModel.MOS_6581) {
                mixed = tanh(mixed * 1.15f).toFloat()
            }

            // High-pass DC blocker (~12 Hz)
            val y = mixed - dcPrevX + 0.9982f * dcPrevY
            dcPrevX = mixed
            dcPrevY = y
            outMono[s] = y.coerceIn(-0.98f, 0.98f)
        }
    }

    private fun stepEnvelope(c: Channel, cyclesPerSample: Float) {
        val susTarget = ((c.sustain shl 4) or c.sustain).toFloat()
        // Hardware exponential rate counter approximation
        val expFactor = when {
            c.envLevel >= 0x5D -> 1.0f
            c.envLevel >= 0x36 -> 0.5f
            c.envLevel >= 0x1A -> 0.25f
            c.envLevel >= 0x0E -> 0.125f
            c.envLevel >= 0x06 -> 0.0625f
            else -> 0.03125f
        }

        when (c.envStage) {
            EnvStage.ATTACK -> {
                val step = cyclesPerSample / ADSR_CYCLES[c.attack].toFloat()
                c.envLevel += step
                if (c.envLevel >= 255f) {
                    c.envLevel = 255f
                    c.envStage = EnvStage.DECAY
                }
            }
            EnvStage.DECAY -> {
                if (c.envLevel <= susTarget) {
                    c.envLevel = susTarget
                    c.envStage = EnvStage.SUSTAIN
                } else {
                    val step = (cyclesPerSample / ADSR_CYCLES[c.decay].toFloat()) * expFactor
                    c.envLevel = (c.envLevel - step).coerceAtLeast(susTarget)
                }
            }
            EnvStage.SUSTAIN -> {
                c.envLevel = susTarget
            }
            EnvStage.RELEASE -> {
                if (c.envLevel > 0f) {
                    val step = (cyclesPerSample / ADSR_CYCLES[c.release].toFloat()) * expFactor
                    c.envLevel = (c.envLevel - step).coerceAtLeast(0f)
                }
            }
        }
    }

    private fun generateWaveform(c: Channel, modPhase: Double, model: SidModel): Float {
        val waveBits = (c.ctrlReg ushr 4) and 0x0F
        if (waveBits == 0) return 0f
        if ((waveBits and 0x08) != 0) {
            // Noise (combined noise + tone locks/attenuates on real SIDs)
            return if (waveBits == 0x08) c.noiseOut else c.noiseOut * 0.25f
        }

        val p = c.phase.toFloat()
        // Triangle (with Ring Modulation when ctrl bit 2 is set)
        var tri = if (p < 0.5f) (p * 4.0f - 1.0f) else (3.0f - p * 4.0f)
        if ((c.ctrlReg and 0x04) != 0 && modPhase >= 0.5) {
            tri = -tri
        }
        // Sawtooth
        val saw = p * 2.0f - 1.0f
        // Pulse
        val duty = (c.pwReg.coerceIn(0, 4095)) / 4096.0f
        val pul = if (p >= duty) 1.0f else -1.0f

        return when (waveBits) {
            0x01 -> tri
            0x02 -> saw
            0x04 -> pul
            else -> {
                // Combined waveforms (T+S, P+T, P+S, P+T+S):
                // On NMOS 6581, adjacent DAC bit pull-down makes combined waves darker/quieter with asymmetric crunch;
                // On HMOS-II 8580, combined waves remain strong and bright.
                var acc12 = 0xFFF
                if ((waveBits and 0x01) != 0) acc12 = acc12 and (((tri + 1f) * 2047.5f).toInt().coerceIn(0, 4095))
                if ((waveBits and 0x02) != 0) acc12 = acc12 and (((saw + 1f) * 2047.5f).toInt().coerceIn(0, 4095))
                if ((waveBits and 0x04) != 0) acc12 = acc12 and (if (pul > 0f) 0xFFF else 0x000)

                if (model == SidModel.MOS_6581) {
                    // 6581 neighbor-bit pull-down effect
                    val pulled = acc12 and ((acc12 shl 1) or 0x001) and ((acc12 ushr 1) or 0x800)
                    ((pulled / 2047.5f) - 1.0f) * 1.15f
                } else {
                    (acc12 / 2047.5f) - 1.0f
                }
            }
        }
    }

    private fun computeCutoffHz(fc11: Int, model: SidModel): Double {
        val x = fc11.coerceIn(0, 2047) / 2047.0
        return if (model == SidModel.MOS_6581) {
            // Classic 6581 S-curve (~220 Hz floor, steep midrange kink around $400, ~16.5 kHz top)
            val sCurve = 1.0 / (1.0 + exp(-8.5 * (x - 0.48)))
            210.0 + 16200.0 * sCurve
        } else {
            // Crisp 8580 smooth exponential/linear response (~30 Hz to ~12.5 kHz)
            30.0 + 12500.0 * Math.pow(x, 1.25)
        }
    }
}
