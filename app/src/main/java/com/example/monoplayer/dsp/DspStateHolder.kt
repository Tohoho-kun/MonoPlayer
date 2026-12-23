package com.example.monoplayer.dsp

import android.content.Context
import com.example.monoplayer.data.AppPreferencesRepository
import com.example.monoplayer.data.DspCoreSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VisualizerTelemetry(
    val spectrumDb: FloatArray = FloatArray(32) { 0f },      // 32-band log-spaced spectrum (0f..1f)
    val naiveSpectrumDb: FloatArray = FloatArray(32) { 0f }, // Reference naive mono spectrum (0f..1f)
    val waveform: FloatArray = FloatArray(128) { 0f },       // Oscilloscope time-domain waveform (-1f..1f)
    val vuLeftDb: Float = -60f,                              // VU Meter Left/Mono in dB (-60..0)
    val vuRightDb: Float = -60f,                             // VU Meter Right/Mono in dB (-60..0)
    val rmsLinear: Float = 0f,                               // Overall energy (0f..1f)
    val hfPhaseCorrelation: Float = 1.0f,                    // High-freq phase correlation (-1f..+1f)
    val naiveHfLossDb: Float = 0.0f,                         // Naive mono high-freq loss (dB)
    val sparkleRetentionPercent: Int = 95,                   // Sparkle retention %
    val measuredLufs: Float = -24.0f,                        // On-the-fly K-weighted Short-Term LUFS
    val loudnessGainDb: Float = 0.0f,                        // Applied Loudness Normalizer gain (dB)
    val loudnessGateFrozen: Boolean = true,                  // Silence protection gate hold status
    val carClarityBoostDb: Float = 0.0f,                     // Car cabin dynamic vocal clarity boost (dB)
    val dynEqDetectedDb: FloatArray = FloatArray(3) { -60f },// LOW/MID/HIGH sidechain input level (dB)
    val dynEqGainDeltaDb: FloatArray = FloatArray(3) { 0f }, // LOW/MID/HIGH instantaneous dynamic EQ gain (dB)
    val spatialSideRatio: Float = 0f,                        // Stereo Side/(Mid+Side) background ratio (0..1)
    val spatialDepthDb: Float = -60f,                        // Z-axis Spatial Depth wet layer level (dB)
    val declipRate: Float = 0f,                              // Realtime declip activity ratio (0..1)
    val declipEventsTotal: Long = 0L,                        // Repaired clip & click events counter
    val declipThresholdDb: Float = 0f,                       // Estimated clipping ceiling in dBFS
    val declipMaxPeak: Float = 0f,                           // Reconstructed crest peak amplitude
    val carPreBoostDb: Float = -60f,                         // Pre-loudness/EQ window peak level (dBFS)
    val carPostBoostDb: Float = -60f,                        // Post-boost pre-limiter window peak level (dBFS)
    val carOutputDb: Float = -60f,                           // Final limited output window peak level (dBFS)
    val limiterGrDb: Float = 0f,                             // Active Mastering Limiter + Soft-Clip reduction (dB >= 0)
    val carBassBoostDb: Float = 0f,                          // Active dynamic 95Hz road-noise bass punch (dB)
    val sampleRate: Int = 44100,
    val timestampMs: Long = 0L
)

/**
 * Singleton state & real-time telemetry bus shared between the Media3 AudioProcessor and Jetpack Compose UI.
 */
object DspStateHolder {
    private var prefsRepo: AppPreferencesRepository? = null

    // User-configurable DSP parameters
    @Volatile var monoEnabled: Boolean = true
        private set
    @Volatile var algorithm: MonoAlgorithm = MonoAlgorithm.HILBERT
    @Volatile var sparkleBlendPercent: Float = 85f // 0..150%
    @Volatile var crossoverFreqHz: Float = 2000f   // 500..6000 Hz
    @Volatile var preampGainDb: Float = 0f         // -12..+12 dB
    @Volatile var eqEnabled: Boolean = true
    @Volatile var crossfadeSec: Float = 0.0f       // Crossfade duration in seconds (0 = off)
    @Volatile var crossfadeMultiplier: Float = 1.0f // Controlled by crossfade engine (0..1)
    @Volatile var isInitializedFromPrefs: Boolean = false

    fun resetCrossfadeOnTrackBoundary() {
        crossfadeMultiplier = 1.0f
    }

    @Volatile var declipConfig: DeclipConfig = DeclipConfig()
    @Volatile var loudnessConfig: LoudnessConfig = LoudnessConfig()
    @Volatile var dynamicEqConfig: DynamicEqConfig = DynamicEqConfig()
    @Volatile var spatialConfig: SpatialStageConfig = SpatialStageConfig()
    @Volatile var hiResConfig: HiResAudioConfig = HiResAudioConfig()

    @Volatile var lastInputSampleRateHz: Int = 0
    @Volatile var activeInputSampleRateHz: Int = 0
    @Volatile var activeOutputSampleRateHz: Int = 0
    @Volatile var activeOutputIsFloat: Boolean = false

    val declipProcessor = DeclipProcessor(48000)
    val stereoDepth = StereoDepthProcessor(48000)
    val loudnessNormalizer = RealtimeLoudnessNormalizer(48000)
    val dynamicEq = ThreeBandDynamicEq(48000)
    val equalizer = TenBandEqualizer(44100)
    val syncBuffer = TelemetrySyncBuffer(160)

    private val _telemetry = MutableStateFlow(VisualizerTelemetry())
    val telemetry: StateFlow<VisualizerTelemetry> = _telemetry.asStateFlow()

    private val _syncOffsetMsFlow = MutableStateFlow(0)
    val syncOffsetMsFlow: StateFlow<Int> = _syncOffsetMsFlow.asStateFlow()

    private val _monoEnabledFlow = MutableStateFlow(true)
    val monoEnabledFlow: StateFlow<Boolean> = _monoEnabledFlow.asStateFlow()

    private val _algoFlow = MutableStateFlow(MonoAlgorithm.HILBERT)
    val algoFlow: StateFlow<MonoAlgorithm> = _algoFlow.asStateFlow()

    private val _blendFlow = MutableStateFlow(85f)
    val blendFlow: StateFlow<Float> = _blendFlow.asStateFlow()

    private val _crossoverFlow = MutableStateFlow(2000f)
    val crossoverFlow: StateFlow<Float> = _crossoverFlow.asStateFlow()

    private val _preampFlow = MutableStateFlow(0f)
    val preampFlow: StateFlow<Float> = _preampFlow.asStateFlow()

    private val _eqEnabledFlow = MutableStateFlow(true)
    val eqEnabledFlow: StateFlow<Boolean> = _eqEnabledFlow.asStateFlow()

    private val _eqBandsFlow = MutableStateFlow(FloatArray(10) { 0f })
    val eqBandsFlow: StateFlow<FloatArray> = _eqBandsFlow.asStateFlow()

    private val _activePresetName = MutableStateFlow("Flat")
    val activePresetName: StateFlow<String> = _activePresetName.asStateFlow()

    private val _declipConfigFlow = MutableStateFlow(DeclipConfig())
    val declipConfigFlow: StateFlow<DeclipConfig> = _declipConfigFlow.asStateFlow()

    private val _loudnessConfigFlow = MutableStateFlow(LoudnessConfig())
    val loudnessConfigFlow: StateFlow<LoudnessConfig> = _loudnessConfigFlow.asStateFlow()

    private val _dynamicEqConfigFlow = MutableStateFlow(DynamicEqConfig())
    val dynamicEqConfigFlow: StateFlow<DynamicEqConfig> = _dynamicEqConfigFlow.asStateFlow()

    private val _spatialConfigFlow = MutableStateFlow(SpatialStageConfig())
    val spatialConfigFlow: StateFlow<SpatialStageConfig> = _spatialConfigFlow.asStateFlow()

    private val _hiResConfigFlow = MutableStateFlow(HiResAudioConfig())
    val hiResConfigFlow: StateFlow<HiResAudioConfig> = _hiResConfigFlow.asStateFlow()

    private val _activeOutputFormatFlow = MutableStateFlow("")
    val activeOutputFormatFlow: StateFlow<String> = _activeOutputFormatFlow.asStateFlow()

    @Synchronized
    fun initializeFromPreferences(context: Context) {
        if (prefsRepo == null) {
            prefsRepo = AppPreferencesRepository(context.applicationContext)
        }
        if (isInitializedFromPrefs) return
        val repo = prefsRepo ?: return

        val core = repo.loadDspCoreSettings()
        monoEnabled = core.monoEnabled
        _monoEnabledFlow.value = core.monoEnabled

        val loadedAlgo = MonoAlgorithm.fromId(core.algorithmId).let {
            if (it == MonoAlgorithm.STEREO_REF) MonoAlgorithm.HILBERT else it
        }
        algorithm = loadedAlgo
        _algoFlow.value = loadedAlgo

        val clampedBlend = core.sparkleBlendPercent.coerceIn(0f, 150f)
        sparkleBlendPercent = clampedBlend
        _blendFlow.value = clampedBlend

        val clampedCross = core.crossoverFreqHz.coerceIn(500f, 6000f)
        crossoverFreqHz = clampedCross
        _crossoverFlow.value = clampedCross

        val clampedPreamp = core.preampGainDb.coerceIn(-12f, 12f)
        preampGainDb = clampedPreamp
        _preampFlow.value = clampedPreamp

        eqEnabled = core.eqEnabled
        _eqEnabledFlow.value = core.eqEnabled

        val bands = FloatArray(10) { idx -> core.eqBands.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        equalizer.setAllBands(bands)
        _eqBandsFlow.value = equalizer.getBandGains()
        _activePresetName.value = core.eqPresetName.ifBlank { "Custom" }

        crossfadeSec = repo.loadCrossfadeSeconds().coerceIn(0f, 12f)

        val declip = repo.loadDeclipConfig()
        declipConfig = declip
        _declipConfigFlow.value = declip

        val loudness = repo.loadLoudnessConfig()
        loudnessConfig = loudness
        _loudnessConfigFlow.value = loudness

        val dynEq = repo.loadDynamicEqConfig()
        dynamicEqConfig = dynEq
        _dynamicEqConfigFlow.value = dynEq

        val spatial = repo.loadSpatialConfig()
        spatialConfig = spatial
        _spatialConfigFlow.value = spatial

        val hiRes = repo.loadHiResConfig().let {
            it.copy(ultrasonicStrength = it.ultrasonicStrength.coerceIn(0f, 1f))
        }
        hiResConfig = hiRes
        _hiResConfigFlow.value = hiRes

        val offset = repo.loadSyncOffsetMs().coerceIn(-200, 600)
        syncBuffer.manualSyncOffsetMs = offset
        _syncOffsetMsFlow.value = offset

        isInitializedFromPrefs = true
    }

    private fun persistCoreSettings() {
        prefsRepo?.saveDspCoreSettings(
            DspCoreSettings(
                monoEnabled = monoEnabled,
                algorithmId = algorithm.id,
                sparkleBlendPercent = sparkleBlendPercent,
                crossoverFreqHz = crossoverFreqHz,
                preampGainDb = preampGainDb,
                eqEnabled = eqEnabled,
                eqBands = equalizer.getBandGains().toList(),
                eqPresetName = _activePresetName.value
            )
        )
    }

    fun setMonoEnabled(enabled: Boolean) {
        monoEnabled = enabled
        _monoEnabledFlow.value = enabled
        persistCoreSettings()
    }

    fun setMonoAlgorithm(algo: MonoAlgorithm) {
        val safeAlgo = if (algo == MonoAlgorithm.STEREO_REF) MonoAlgorithm.HILBERT else algo
        algorithm = safeAlgo
        _algoFlow.value = safeAlgo
        persistCoreSettings()
    }

    fun setSparkleBlend(percent: Float) {
        val clamped = percent.coerceIn(0f, 150f)
        sparkleBlendPercent = clamped
        _blendFlow.value = clamped
        persistCoreSettings()
    }

    fun setCrossoverFreq(hz: Float) {
        val clamped = hz.coerceIn(500f, 6000f)
        crossoverFreqHz = clamped
        _crossoverFlow.value = clamped
        persistCoreSettings()
    }

    fun setPreampGain(db: Float) {
        val clamped = db.coerceIn(-12f, 12f)
        preampGainDb = clamped
        _preampFlow.value = clamped
        persistCoreSettings()
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        eqEnabled = enabled
        _eqEnabledFlow.value = enabled
        persistCoreSettings()
    }

    fun setEqBand(index: Int, db: Float) {
        equalizer.setBandGain(index, db)
        _eqBandsFlow.value = equalizer.getBandGains()
        _activePresetName.value = "Custom"
        persistCoreSettings()
    }

    fun applyEqPreset(presetName: String) {
        val gains = TenBandEqualizer.PRESETS[presetName] ?: return
        equalizer.setAllBands(gains)
        _eqBandsFlow.value = equalizer.getBandGains()
        _activePresetName.value = presetName
        persistCoreSettings()
    }

    fun updateLoudnessConfig(config: LoudnessConfig) {
        val sanitized = config.copy(
            normalTargetLufs = config.normalTargetLufs.coerceIn(-20f, -9f),
            carTargetLufs = config.carTargetLufs.coerceIn(-24f, -8f),
            carCabinIntensity = config.carCabinIntensity.coerceIn(0f, 2f)
        )
        loudnessConfig = sanitized
        _loudnessConfigFlow.value = sanitized
        prefsRepo?.saveLoudnessConfig(sanitized)
    }

    fun cycleLoudnessMode(): LoudnessMode {
        val next = loudnessConfig.mode.nextMode()
        updateLoudnessConfig(loudnessConfig.copy(mode = next))
        return next
    }

    fun updateDynamicEqConfig(config: DynamicEqConfig) {
        dynamicEqConfig = config
        _dynamicEqConfigFlow.value = config
        prefsRepo?.saveDynamicEqConfig(config)
    }

    fun applyDynamicEqPreset(presetName: String) {
        val preset = DynamicEqConfig.PRESETS[presetName] ?: return
        val updated = preset.copy(enabled = true)
        updateDynamicEqConfig(updated)
    }

    fun updateSpatialConfig(config: SpatialStageConfig) {
        val sanitized = config.copy(
            narrowWidthPercent = config.narrowWidthPercent.coerceIn(5f, 80f),
            depthAmount = config.depthAmount.coerceIn(0f, 1f),
            frontBackContrast = config.frontBackContrast.coerceIn(0f, 1f),
            preDelayMs = config.preDelayMs.coerceIn(4f, 42f),
            roomDecay = config.roomDecay.coerceIn(0.10f, 0.85f)
        )
        spatialConfig = sanitized
        _spatialConfigFlow.value = sanitized
        prefsRepo?.saveSpatialConfig(sanitized)
    }

    fun applySpatialPreset(presetName: String) {
        val preset = SpatialStageConfig.PRESETS[presetName] ?: return
        updateSpatialConfig(preset)
    }

    fun updateDeclipConfig(config: DeclipConfig) {
        val sanitized = config.copy(
            sensitivity = config.sensitivity.coerceIn(0f, 1f),
            minAmplitude = config.minAmplitude.coerceIn(0.01f, 0.90f),
            maxReconstructRatio = config.maxReconstructRatio.coerceIn(1.05f, 2.50f)
        )
        declipConfig = sanitized
        _declipConfigFlow.value = sanitized
        prefsRepo?.saveDeclipConfig(sanitized)
    }

    fun setManualSyncOffsetMs(offsetMs: Int) {
        val clamped = offsetMs.coerceIn(-200, 600)
        syncBuffer.manualSyncOffsetMs = clamped
        _syncOffsetMsFlow.value = clamped
        prefsRepo?.saveSyncOffsetMs(clamped)
    }

    fun updateHiResConfig(config: HiResAudioConfig) {
        val sanitized = config.copy(
            ultrasonicStrength = if (config.ultrasonicStrength.isFinite()) {
                config.ultrasonicStrength.coerceIn(0f, 1f)
            } else {
                0.35f
            }
        )
        hiResConfig = sanitized
        _hiResConfigFlow.value = sanitized
        prefsRepo?.saveHiResConfig(sanitized)
    }

    fun updateActiveAudioFormat(inputSr: Int, outputSr: Int, isFloat: Boolean) {
        activeInputSampleRateHz = inputSr
        activeOutputSampleRateHz = outputSr
        activeOutputIsFloat = isFloat
        val formatLabel = if (isFloat) "32-bit Float" else "16-bit PCM"
        val inLabel = formatKhz(inputSr)
        val outLabel = formatKhz(outputSr)
        _activeOutputFormatFlow.value = if (inputSr > 0 && inputSr != outputSr) {
            "$inLabel → $outLabel / $formatLabel"
        } else if (outputSr > 0) {
            "$outLabel / $formatLabel"
        } else {
            ""
        }
    }

    private fun formatKhz(hz: Int): String {
        return if (hz % 1000 == 0) {
            "${hz / 1000} kHz"
        } else {
            String.format(java.util.Locale.US, "%.1f kHz", hz / 1000.0)
        }
    }

    fun resetDspSettingsToDefaults() {
        monoEnabled = true
        _monoEnabledFlow.value = true

        algorithm = MonoAlgorithm.HILBERT
        _algoFlow.value = MonoAlgorithm.HILBERT

        sparkleBlendPercent = 85f
        _blendFlow.value = 85f

        crossoverFreqHz = 2000f
        _crossoverFlow.value = 2000f

        preampGainDb = 0f
        _preampFlow.value = 0f

        eqEnabled = true
        _eqEnabledFlow.value = true
        val flat = TenBandEqualizer.PRESETS["Flat"] ?: FloatArray(10) { 0f }
        equalizer.setAllBands(flat)
        _eqBandsFlow.value = equalizer.getBandGains()
        _activePresetName.value = "Flat"

        persistCoreSettings()
        updateDeclipConfig(DeclipConfig())
        updateLoudnessConfig(LoudnessConfig())
        updateDynamicEqConfig(DynamicEqConfig())
        updateSpatialConfig(
            SpatialStageConfig.PRESETS.getValue("Mono Z-Depth (標準・前後立体)")
        )
        updateHiResConfig(HiResAudioConfig())
        setManualSyncOffsetMs(0)
    }

    fun publishTelemetry(
        data: VisualizerTelemetry,
        produceRealtimeMs: Long = System.nanoTime() / 1_000_000L,
        queuedStreamMs: Long = 0L,
        flushGen: Int = syncBuffer.flushGeneration
    ) {
        syncBuffer.push(data, produceRealtimeMs, queuedStreamMs, flushGen)
        // Expose latency-compensated frame to general StateFlow observers as well
        _telemetry.value = syncBuffer.sampleAt(produceRealtimeMs) ?: data
    }

    fun pollSyncedTelemetry(nowRealtimeMs: Long = System.nanoTime() / 1_000_000L): VisualizerTelemetry {
        val synced = syncBuffer.sampleAt(nowRealtimeMs)
        if (synced != null && synced !== _telemetry.value) {
            _telemetry.value = synced
        }
        return synced ?: _telemetry.value
    }
}
