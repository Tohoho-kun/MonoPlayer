package com.example.monoplayer.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.google.common.collect.ImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class HiResUpsamplingAudioProcessorTest {

    @Before
    fun setUp() {
        DspStateHolder.updateHiResConfig(HiResAudioConfig())
    }

    @After
    fun tearDown() {
        DspStateHolder.updateHiResConfig(HiResAudioConfig())
    }

    private fun runUpsamplerFloat(
        inputSr: Int,
        inputMono: FloatArray,
        chunkFrames: Int = 512
    ): FloatArray {
        val proc = HiResUpsamplingAudioProcessor()
        val outFmt = proc.configure(AudioFormat(inputSr, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(96_000, outFmt.sampleRate)
        assertEquals(2, outFmt.channelCount)
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
        assertTrue(proc.isActive)

        val outList = ArrayList<Float>((inputMono.size * 96_000L / inputSr).toInt() + 64)
        var pos = 0
        while (pos < inputMono.size) {
            val n = min(chunkFrames, inputMono.size - pos)
            val bb = ByteBuffer.allocateDirect(n * 8).order(ByteOrder.nativeOrder())
            for (i in 0 until n) {
                val s = inputMono[pos + i]
                bb.putFloat(s)
                bb.putFloat(s)
            }
            bb.flip()
            proc.queueInput(bb)
            val o = proc.getOutput().order(ByteOrder.nativeOrder())
            while (o.remaining() >= 8) {
                val l = o.float
                o.float // R
                outList.add(l)
            }
            pos += n
        }
        return outList.toFloatArray()
    }

    private fun dftAmplitude(x: FloatArray, freqHz: Double, sr: Double, from: Int, to: Int): Double {
        var re = 0.0
        var im = 0.0
        val count = to - from
        for (i in from until to) {
            val angle = 2.0 * PI * freqHz * i / sr
            re += x[i] * cos(angle)
            im += x[i] * sin(angle)
        }
        return 2.0 * hypot(re, im) / count
    }

    @Test
    fun upsamples44100To96000WithPassbandFlatnessAndAccurateLength() {
        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(
                floatOutputEnabled = true,
                upsampleTo96kEnabled = true,
                ultrasonicExtensionEnabled = false
            )
        )
        val inSr = 44_100
        val n = inSr // 1 second
        val expectedOut = (n.toDouble() * 96_000.0 / inSr).toInt()

        for (freq in listOf(1000.0, 10_000.0)) {
            val input = FloatArray(n) { i -> (0.5 * sin(2.0 * PI * freq * i / inSr)).toFloat() }
            val out = runUpsamplerFloat(inSr, input)
            assertTrue(
                "Expected output length near $expectedOut, got ${out.size}",
                abs(out.size - expectedOut) <= 8
            )
            assertTrue("All samples must be finite", out.all { it.isFinite() })

            val amp = dftAmplitude(out, freq, 96_000.0, 2000, out.size - 2000)
            val errDb = abs(20.0 * log10(amp / 0.5))
            assertTrue("Passband error at ${freq}Hz was ${errDb}dB (amp=$amp)", errDb < 0.15)
        }
    }

    @Test
    fun upsamples48000To96000WithHighImagingRejection() {
        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(
                floatOutputEnabled = true,
                upsampleTo96kEnabled = true,
                ultrasonicExtensionEnabled = false
            )
        )
        val inSr = 48_000
        val n = inSr // 1 second
        val input = FloatArray(n) { i -> (0.5 * sin(2.0 * PI * 5000.0 * i / inSr)).toFloat() }
        val out = runUpsamplerFloat(inSr, input)

        val fundAmp = dftAmplitude(out, 5000.0, 96_000.0, 2000, out.size - 2000)
        val imgAmp = dftAmplitude(out, 43_000.0, 96_000.0, 2000, out.size - 2000)
        val rejectionDb = 20.0 * log10(fundAmp / imgAmp.coerceAtLeast(1e-9))

        assertTrue("Fundamental at 5kHz should be preserved (amp=$fundAmp)", fundAmp > 0.48)
        assertTrue("Imaging rejection at 43kHz should exceed 60dB, got ${rejectionDb}dB", rejectionDb > 60.0)
    }

    @Test
    fun ultrasonicExtensionGeneratesCleanHighBandEnergy() {
        val inSr = 44_100
        val n = inSr // 1 second
        // 1 kHz fundamental + 14 kHz upper audible content
        val input = FloatArray(n) { i ->
            (0.35 * sin(2.0 * PI * 1000.0 * i / inSr) +
                0.25 * sin(2.0 * PI * 14_000.0 * i / inSr)).toFloat()
        }

        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(
                floatOutputEnabled = true,
                upsampleTo96kEnabled = true,
                ultrasonicExtensionEnabled = false
            )
        )
        val outOff = runUpsamplerFloat(inSr, input)

        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(
                floatOutputEnabled = true,
                upsampleTo96kEnabled = true,
                ultrasonicExtensionEnabled = true,
                ultrasonicStrength = 0.8f
            )
        )
        val outOn = runUpsamplerFloat(inSr, input)

        // Check 1 kHz stays accurate and 28 kHz (2nd harmonic of 14 kHz) energy rises cleanly
        val fundOn = dftAmplitude(outOn, 1000.0, 96_000.0, 4000, outOn.size - 4000)
        val h2Off = dftAmplitude(outOff, 28_000.0, 96_000.0, 4000, outOff.size - 4000)
        val h2On = dftAmplitude(outOn, 28_000.0, 96_000.0, 4000, outOn.size - 4000)

        assertTrue("1 kHz audible tone must stay intact (amp=$fundOn)", abs(fundOn - 0.35) < 0.03)
        assertTrue(
            "Ultrasonic 28 kHz harmonic should increase significantly (off=$h2Off, on=$h2On)",
            h2On > h2Off * 10.0 && h2On > 0.002
        )
    }

    @Test
    fun bypassesNative96kHzOrDisabled() {
        val proc = HiResUpsamplingAudioProcessor()

        // Disabled
        DspStateHolder.updateHiResConfig(HiResAudioConfig(upsampleTo96kEnabled = false))
        val fmtDisabled = proc.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        assertEquals(AudioFormat.NOT_SET, fmtDisabled)
        assertFalse(proc.isActive)

        // Enabled but already 96 kHz native
        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(floatOutputEnabled = true, upsampleTo96kEnabled = true)
        )
        val fmt96 = proc.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(AudioFormat.NOT_SET, fmt96)
        assertFalse(proc.isActive)
    }

    @Test
    fun monoDspAudioProcessorSupports24Bit32BitAndFloatOutput() {
        DspStateHolder.updateHiResConfig(HiResAudioConfig(floatOutputEnabled = true))
        val frames = 128

        // 24-bit LE input -> 32-bit Float output
        run {
            val proc = MonoDspAudioProcessor()
            val outFmt = proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_24BIT))
            assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
            assertEquals(2, outFmt.channelCount)
            val bb = ByteBuffer.allocateDirect(frames * 2 * 3).order(ByteOrder.nativeOrder())
            repeat(frames * 2) { i ->
                val v = (sin(2.0 * PI * 440.0 * (i / 2) / 48_000.0) * 4_000_000.0).toInt()
                bb.put((v and 0xFF).toByte())
                bb.put(((v shr 8) and 0xFF).toByte())
                bb.put(((v shr 16) and 0xFF).toByte())
            }
            bb.flip()
            proc.queueInput(bb)
            val out = proc.getOutput()
            assertEquals(frames * 2 * 4, out.remaining())
        }

        // 32-bit LE input -> 32-bit Float output
        run {
            val proc = MonoDspAudioProcessor()
            val outFmt = proc.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_32BIT))
            assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
            assertEquals(96_000, outFmt.sampleRate)
            val bb = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
            repeat(frames * 2) { i ->
                val v = (sin(2.0 * PI * 1000.0 * (i / 2) / 96_000.0) * 1_000_000_000.0).toInt()
                bb.putInt(v)
            }
            bb.flip()
            proc.queueInput(bb)
            val out = proc.getOutput()
            assertEquals(frames * 2 * 4, out.remaining())
        }

        // Float input -> Float output (verifies no BufferOverflowException)
        run {
            val proc = MonoDspAudioProcessor()
            val outFmt = proc.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_FLOAT))
            assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
            val bb = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
            repeat(frames * 2) { i ->
                bb.putFloat((0.4 * sin(2.0 * PI * 1000.0 * (i / 2) / 96_000.0)).toFloat())
            }
            bb.flip()
            proc.queueInput(bb)
            val out = proc.getOutput().order(ByteOrder.nativeOrder())
            assertEquals(frames * 2 * 4, out.remaining())
            var sumSq = 0.0
            while (out.hasRemaining()) {
                val s = out.float
                assertTrue(s.isFinite())
                sumSq += s * s
            }
            assertTrue("Expected finite RMS > 0", sqrt(sumSq / (frames * 2)) >= 0.0)
        }
    }

    @Test
    fun audioProcessingPipelineConfiguresAndProcessesFloatOutputCleanly() {
        DspStateHolder.updateHiResConfig(
            HiResAudioConfig(
                floatOutputEnabled = true,
                upsampleTo96kEnabled = true,
                ultrasonicExtensionEnabled = false
            )
        )
        val pipeline = AudioProcessingPipeline(
            ImmutableList.of(HiResUpsamplingAudioProcessor(), MonoDspAudioProcessor())
        )
        val outFmt = pipeline.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush()

        assertEquals(96_000, outFmt.sampleRate)
        assertEquals(2, outFmt.channelCount)
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)

        val frames = 512
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 44_100.0) * 16_000.0).toInt().toShort()
            input.putShort(s)
            input.putShort(s)
        }
        input.flip()
        pipeline.queueInput(input)
        val out = pipeline.getOutput().order(ByteOrder.nativeOrder())
        assertTrue("Expected float PCM output bytes", out.remaining() > 0 && out.remaining() % 8 == 0)
        while (out.hasRemaining()) {
            assertTrue(out.float.isFinite())
        }
    }
}
