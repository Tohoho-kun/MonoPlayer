package com.example.monoplayer.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-quality streaming Kaiser-windowed Sinc polyphase upsampler targeting 96 kHz
 * with optional ultrasonic harmonic extension (20 kHz - 40 kHz).
 *
 * - Accepts 16-bit, 24-bit (LE/BE), 32-bit (LE/BE), and 32-bit Float PCM.
 * - Bypasses completely when upsampling is disabled or input sample rate >= 96 kHz.
 * - Outputs 32-bit Float PCM at 96 kHz when active.
 */
@UnstableApi
class HiResUpsamplingAudioProcessor : AudioProcessor {

    companion object {
        const val TARGET_SAMPLE_RATE = 96_000
        private const val TAPS = 32
        private const val HALF_TAPS = TAPS / 2 // 16
        private const val PHASES = 256
        private const val KAISER_BETA = 8.5
        private const val CUTOFF = 0.455 // Normalized to input sample rate (~20.06 kHz @ 44.1 kHz)

        /**
         * Precomputed polyphase FIR table with (PHASES + 1) rows so linear interpolation
         * between row p and row p+1 never needs wrap-around handling.
         */
        private val POLYPHASE_TABLE: Array<FloatArray> by lazy {
            val denom = besselI0(KAISER_BETA)
            val halfSpan = (TAPS - 1) / 2.0
            Array(PHASES + 1) { p ->
                val frac = p.toDouble() / PHASES.toDouble()
                val row = FloatArray(TAPS)
                var sum = 0.0
                for (t in 0 until TAPS) {
                    val x = (t - (HALF_TAPS - 1)) - frac
                    val sinc = if (kotlin.math.abs(x) < 1e-9) {
                        1.0
                    } else {
                        val arg = 2.0 * PI * CUTOFF * x
                        sin(arg) / arg
                    }
                    val u = (t - halfSpan) / halfSpan
                    val win = besselI0(KAISER_BETA * sqrt((1.0 - u * u).coerceAtLeast(0.0))) / denom
                    val v = sinc * win
                    row[t] = v.toFloat()
                    sum += v
                }
                val inv = if (sum != 0.0) (1.0 / sum).toFloat() else 1f
                for (t in 0 until TAPS) {
                    row[t] *= inv
                }
                row
            }
        }

        private fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            val halfX = x * 0.5
            var k = 1
            while (k < 40) {
                val factor = halfX / k
                term *= factor * factor
                sum += term
                if (term < 1e-12 * sum) break
                k++
            }
            return sum
        }

        fun isSupportedEncoding(encoding: Int): Boolean =
            encoding == C.ENCODING_PCM_16BIT ||
                encoding == C.ENCODING_PCM_24BIT ||
                encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
                encoding == C.ENCODING_PCM_32BIT ||
                encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN ||
                encoding == C.ENCODING_PCM_FLOAT

        fun bytesPerSample(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> 2
        }

        fun readNormalizedSample(buf: ByteBuffer, encoding: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> buf.short / 32768f
            C.ENCODING_PCM_24BIT -> {
                val b0 = buf.get().toInt() and 0xFF
                val b1 = buf.get().toInt() and 0xFF
                val b2 = buf.get().toInt() // sign-extended MSB
                val v = (b2 shl 16) or (b1 shl 8) or b0
                v / 8388608f
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                val b2 = buf.get().toInt() // sign-extended MSB
                val b1 = buf.get().toInt() and 0xFF
                val b0 = buf.get().toInt() and 0xFF
                val v = (b2 shl 16) or (b1 shl 8) or b0
                v / 8388608f
            }
            C.ENCODING_PCM_32BIT -> {
                val v = buf.int
                (v / 2147483648.0).toFloat()
            }
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> {
                val b3 = buf.get().toInt() and 0xFF
                val b2 = buf.get().toInt() and 0xFF
                val b1 = buf.get().toInt() and 0xFF
                val b0 = buf.get().toInt() and 0xFF
                val v = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                (v / 2147483648.0).toFloat()
            }
            C.ENCODING_PCM_FLOAT -> {
                val f = buf.float
                if (f.isFinite()) f else 0f
            }
            else -> 0f
        }
    }

    private class Biquad(
        private val b0: Float,
        private val b1: Float,
        private val b2: Float,
        private val a1: Float,
        private val a2: Float
    ) {
        private var z1 = 0f
        private var z2 = 0f

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return if (y.isFinite()) y else {
                reset()
                0f
            }
        }

        fun reset() {
            z1 = 0f
            z2 = 0f
        }
    }

    private class UltrasonicChannelState(sr: Float) {
        private val extHpf = makeButterworthHpf(sr, 10_000f)
        private val extLpf = makeButterworthLpf(sr, 19_500f)
        private val ultraHpf1 = makeButterworthHpf(sr, 19_000f)
        private val ultraHpf2 = makeButterworthHpf(sr, 19_000f)
        private val ultraLpf = makeButterworthLpf(sr, 40_000f)

        fun process(x: Float, strength: Float): Float {
            val band = extLpf.process(extHpf.process(x))
            val drive = (band * 3.0f).coerceIn(-1.5f, 1.5f)
            val h2 = drive * drive
            val h3 = drive * drive * drive
            val raw = 0.65f * h2 + 0.35f * h3
            val ultra = ultraLpf.process(ultraHpf2.process(ultraHpf1.process(raw)))
            val ext = (ultra * strength * 0.35f).coerceIn(-0.18f, 0.18f)
            return (x + ext).coerceIn(-1f, 1f)
        }

        fun reset() {
            extHpf.reset()
            extLpf.reset()
            ultraHpf1.reset()
            ultraHpf2.reset()
            ultraLpf.reset()
        }

        companion object {
            private const val Q_BUTTERWORTH = 0.7071067811865476

            private fun makeButterworthLpf(sr: Float, fc: Float): Biquad {
                val w0 = 2.0 * PI * fc / sr
                val c = cos(w0)
                val alpha = sin(w0) / (2.0 * Q_BUTTERWORTH)
                val a0 = 1.0 + alpha
                return Biquad(
                    b0 = (((1.0 - c) * 0.5) / a0).toFloat(),
                    b1 = ((1.0 - c) / a0).toFloat(),
                    b2 = (((1.0 - c) * 0.5) / a0).toFloat(),
                    a1 = ((-2.0 * c) / a0).toFloat(),
                    a2 = ((1.0 - alpha) / a0).toFloat()
                )
            }

            private fun makeButterworthHpf(sr: Float, fc: Float): Biquad {
                val w0 = 2.0 * PI * fc / sr
                val c = cos(w0)
                val alpha = sin(w0) / (2.0 * Q_BUTTERWORTH)
                val a0 = 1.0 + alpha
                return Biquad(
                    b0 = (((1.0 + c) * 0.5) / a0).toFloat(),
                    b1 = (-(1.0 + c) / a0).toFloat(),
                    b2 = (((1.0 + c) * 0.5) / a0).toFloat(),
                    a1 = ((-2.0 * c) / a0).toFloat(),
                    a2 = ((1.0 - alpha) / a0).toFloat()
                )
            }
        }
    }

    private var active = false
    private var inputAudioFormat: AudioFormat = AudioFormat.NOT_SET
    private var outputAudioFormat: AudioFormat = AudioFormat.NOT_SET
    private var inputEnded = false

    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var internalBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    private var history: Array<FloatArray> = emptyArray()
    private var staging: Array<FloatArray> = emptyArray()
    private var ultrasonicStates: Array<UltrasonicChannelState> = emptyArray()
    private var srcPos = 0.0
    private var step = 1.0

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        DspStateHolder.lastInputSampleRateHz = inputAudioFormat.sampleRate
        if (!isSupportedEncoding(inputAudioFormat.encoding)) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        if (!DspStateHolder.hiResConfig.upsampleTo96kEnabled ||
            inputAudioFormat.sampleRate >= TARGET_SAMPLE_RATE ||
            inputAudioFormat.sampleRate < 8_000 ||
            inputAudioFormat.channelCount !in 1..8
        ) {
            active = false
            this.inputAudioFormat = AudioFormat.NOT_SET
            this.outputAudioFormat = AudioFormat.NOT_SET
            history = emptyArray()
            staging = emptyArray()
            ultrasonicStates = emptyArray()
            return AudioFormat.NOT_SET
        }

        val ch = inputAudioFormat.channelCount
        active = true
        this.inputAudioFormat = inputAudioFormat
        this.outputAudioFormat = AudioFormat(TARGET_SAMPLE_RATE, ch, C.ENCODING_PCM_FLOAT)
        history = Array(ch) { FloatArray(TAPS) }
        staging = Array(ch) { FloatArray(TAPS + 2048) }
        ultrasonicStates = Array(ch) { UltrasonicChannelState(TARGET_SAMPLE_RATE.toFloat()) }
        srcPos = 0.0
        step = inputAudioFormat.sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        return this.outputAudioFormat
    }

    override fun isActive(): Boolean = active

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!active || !inputBuffer.hasRemaining()) return

        val chCount = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        val bps = bytesPerSample(encoding)
        val frameSize = chCount * bps
        val numFrames = inputBuffer.remaining() / frameSize
        if (numFrames <= 0) return

        val neededStaging = TAPS + numFrames
        for (ch in 0 until chCount) {
            if (staging[ch].size < neededStaging) {
                staging[ch] = FloatArray(neededStaging)
            }
            System.arraycopy(history[ch], 0, staging[ch], 0, TAPS)
        }

        for (i in 0 until numFrames) {
            val dstIdx = TAPS + i
            for (ch in 0 until chCount) {
                staging[ch][dstIdx] = readNormalizedSample(inputBuffer, encoding)
            }
        }

        val maxOutFrames = ((numFrames.toDouble() - srcPos) / step).toInt() + 4
        val outBytesNeeded = maxOutFrames.coerceAtLeast(1) * chCount * 4
        if (internalBuffer.capacity() < outBytesNeeded) {
            internalBuffer = ByteBuffer.allocateDirect(outBytesNeeded).order(ByteOrder.nativeOrder())
        } else {
            internalBuffer.clear()
        }

        val table = POLYPHASE_TABLE
        val hiResCfg = DspStateHolder.hiResConfig
        val useUltrasonic = hiResCfg.ultrasonicExtensionEnabled && hiResCfg.ultrasonicStrength > 0.001f
        val strength = hiResCfg.ultrasonicStrength.coerceIn(0f, 1f)
        val limit = numFrames.toDouble()

        while (srcPos < limit) {
            val idx = srcPos.toInt()
            val frac = srcPos - idx
            val phasePos = frac * PHASES
            val pIdx = phasePos.toInt().coerceIn(0, PHASES - 1)
            val pFrac = (phasePos - pIdx).toFloat()
            val rowA = table[pIdx]
            val rowB = table[pIdx + 1]

            for (ch in 0 until chCount) {
                val buf = staging[ch]
                var acc = 0f
                for (t in 0 until TAPS) {
                    val coef = rowA[t] + pFrac * (rowB[t] - rowA[t])
                    acc += buf[idx + t] * coef
                }
                val sample = if (useUltrasonic) {
                    ultrasonicStates[ch].process(acc, strength)
                } else {
                    acc
                }
                internalBuffer.putFloat(if (sample.isFinite()) sample else 0f)
            }

            srcPos += step
        }

        srcPos -= limit
        for (ch in 0 until chCount) {
            System.arraycopy(staging[ch], numFrames, history[ch], 0, TAPS)
        }

        internalBuffer.flip()
        outputBuffer = internalBuffer
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        srcPos = 0.0
        for (h in history) h.fill(0f)
        for (s in ultrasonicStates) s.reset()
    }

    override fun reset() {
        flush()
        active = false
        inputAudioFormat = AudioFormat.NOT_SET
        outputAudioFormat = AudioFormat.NOT_SET
        internalBuffer = AudioProcessor.EMPTY_BUFFER
        history = emptyArray()
        staging = emptyArray()
        ultrasonicStates = emptyArray()
    }
}
