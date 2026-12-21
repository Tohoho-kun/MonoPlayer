package com.example.monoplayer.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.monoplayer.data.RepeatScopeMode
import com.example.monoplayer.data.TrackItem
import com.example.monoplayer.dsp.DeclipConfig
import com.example.monoplayer.dsp.DspStateHolder
import com.example.monoplayer.dsp.DynamicEqConfig
import com.example.monoplayer.dsp.LoudnessConfig
import com.example.monoplayer.dsp.LoudnessMode
import com.example.monoplayer.dsp.MonoAlgorithm
import com.example.monoplayer.dsp.OutputStageMode
import com.example.monoplayer.dsp.SpatialStageConfig

@Composable
fun NowPlayingScreen(
    viewModel: MonoPlayerViewModel,
    onOpenPlaylistAssignDialog: (TrackItem) -> Unit,
    onOpenQueue: () -> Unit = {}
) {
    val currentTrack by viewModel.currentTrack.collectAsState()
    val artworkBitmap by viewModel.currentArtwork.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val positionMs by viewModel.currentPositionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    val scopeTitle by viewModel.scopeTitle.collectAsState()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val displayConfig by viewModel.displayConfig.collectAsState()
    val crossfadeSec by viewModel.crossfadeSec.collectAsState()
    val monoEnabled by DspStateHolder.monoEnabledFlow.collectAsState()
    val activeAlgo by DspStateHolder.algoFlow.collectAsState()
    val preampDb by DspStateHolder.preampFlow.collectAsState()
    val eqEnabled by DspStateHolder.eqEnabledFlow.collectAsState()
    val eqPreset by DspStateHolder.activePresetName.collectAsState()
    val declipConfig by DspStateHolder.declipConfigFlow.collectAsState()
    val loudnessConfig by DspStateHolder.loudnessConfigFlow.collectAsState()
    val dynamicEqConfig by DspStateHolder.dynamicEqConfigFlow.collectAsState()
    val spatialConfig by DspStateHolder.spatialConfigFlow.collectAsState()

    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderFraction by remember { mutableFloatStateOf(0f) }

    // Acoustic Pebble: Obsidian Glass + Smoked Acrylic + Submerged Glacial Cyan Glow
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AcousticPebbleColors.Surface)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.08f),
                            AcousticPebbleColors.SurfaceContainerHigh.copy(alpha = 0.45f),
                            AcousticPebbleColors.Surface.copy(alpha = 0f)
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.30f),
                        radius = size.minDimension * 0.90f
                    ),
                    radius = size.minDimension * 0.90f,
                    center = Offset(size.width * 0.5f, size.height * 0.30f)
                )
            }
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Minimalist Top Row (No app name, no setting clutter)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (displayConfig.showScopeAndPlaylistBar) {
                    Box(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scopeTitle,
                            color = AcousticPebbleColors.PrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AcousticPebbleColors.SurfaceContainerLow)
                                .border(
                                    1.dp,
                                    AcousticPebbleColors.OutlineVariant.copy(alpha = 0.4f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenQueue,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "再生キューを表示",
                            tint = AcousticPebbleColors.OnSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            viewModel.setHeroStageSettingsOverview(!displayConfig.showSettingsOverview)
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (displayConfig.showSettingsOverview) Icons.Default.Album else Icons.Default.Tune,
                            contentDescription = "CDジャケット / 設定一覧 切替",
                            tint = if (displayConfig.showSettingsOverview) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OnSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    currentTrack?.let { track ->
                        IconButton(
                            onClick = { onOpenPlaylistAssignDialog(track) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "プレイリストに追加",
                                tint = AcousticPebbleColors.OnSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 2. Central Hero Stage (CD Jacket <-> 1-Screen Settings Overview)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(targetState = displayConfig.showSettingsOverview, label = "stage_exclusive") { showOverview ->
                    if (showOverview) {
                        CurrentSettingsOverviewStage(
                            monoEnabled = monoEnabled,
                            activeAlgo = activeAlgo,
                            spatialConfig = spatialConfig,
                            eqEnabled = eqEnabled,
                            eqPreset = eqPreset,
                            preampDb = preampDb,
                            loudnessConfig = loudnessConfig,
                            dynamicEqConfig = dynamicEqConfig,
                            declipConfig = declipConfig,
                            crossfadeSec = crossfadeSec,
                            onSwitchToJacket = { viewModel.setHeroStageSettingsOverview(false) }
                        )
                    } else {
                        LuxuryJacketStage(
                            artworkBitmap = artworkBitmap,
                            onClick = { viewModel.setHeroStageSettingsOverview(true) }
                        )
                    }
                }
            }

            // 2.5 Simple Mono Toggle + Half-width 2-Button Switcher (モノラル / ナローステレオ)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLow.copy(alpha = 0.85f))
                    .border(1.dp, AcousticPebbleColors.OnSurface.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (monoEnabled) "モノラル化 ON" else "モノラル化 OFF（通常ステレオ）",
                        color = if (monoEnabled) AcousticPebbleColors.OnSurface else AcousticPebbleColors.OnSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Switch(
                        checked = monoEnabled,
                        onCheckedChange = { DspStateHolder.setMonoEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AcousticPebbleColors.Primary,
                            checkedTrackColor = AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.45f)
                        )
                    )
                }

                if (monoEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isMono = spatialConfig.stageMode == OutputStageMode.PURE_MONO
                        val isNarrow = spatialConfig.stageMode == OutputStageMode.NARROW_STEREO

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isMono) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.SurfaceContainerLowest)
                                .border(
                                    width = 1.dp,
                                    color = if (isMono) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OutlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    DspStateHolder.updateSpatialConfig(
                                        spatialConfig.copy(stageMode = OutputStageMode.PURE_MONO, presetName = "Custom")
                                    )
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "モノラル",
                                color = if (isMono) AcousticPebbleColors.OnPrimary else AcousticPebbleColors.OnSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isNarrow) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.SurfaceContainerLowest)
                                .border(
                                    width = 1.dp,
                                    color = if (isNarrow) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OutlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    DspStateHolder.updateSpatialConfig(
                                        spatialConfig.copy(stageMode = OutputStageMode.NARROW_STEREO, presetName = "Custom")
                                    )
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ナローステレオ",
                                color = if (isNarrow) AcousticPebbleColors.OnPrimary else AcousticPebbleColors.OnSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 3. Dignified Track Metadata
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = currentTrack?.title ?: "楽曲を選択してください",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (displayConfig.showArtistAndAlbum) {
                    Text(
                        text = if (currentTrack != null) {
                            "${currentTrack!!.rawArtist}  —  ${currentTrack!!.album}"
                        } else {
                            "ライブラリから再生を開始"
                        },
                        color = AcousticPebbleColors.OnSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                if (displayConfig.showAudioFormatBadge && currentTrack != null) {
                    Text(
                        text = "${currentTrack!!.sampleRate} Hz / ${currentTrack!!.bitrateKbps} kbps",
                        color = AcousticPebbleColors.PrimaryContainer,
                        fontSize = 10.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp
                    )
                }
                if (displayConfig.showCpuUsage) {
                    var cpuPercent by remember { mutableFloatStateOf(0f) }
                    LaunchedEffect(Unit) {
                        var lastWall = android.os.SystemClock.elapsedRealtime()
                        var lastCpu = android.os.Process.getElapsedCpuTime()
                        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                        while (true) {
                            kotlinx.coroutines.delay(1000L)
                            val nowWall = android.os.SystemClock.elapsedRealtime()
                            val nowCpu = android.os.Process.getElapsedCpuTime()
                            val dWall = (nowWall - lastWall).coerceAtLeast(1L)
                            val dCpu = (nowCpu - lastCpu).coerceAtLeast(0L)
                            cpuPercent = ((dCpu.toFloat() / dWall.toFloat()) * 100f / cores).coerceIn(0f, 100f)
                            lastWall = nowWall
                            lastCpu = nowCpu
                        }
                    }
                    Text(
                        text = "CPU ${String.format(java.util.Locale.US, "%.1f", cpuPercent)}%",
                        color = AcousticPebbleColors.OnSurfaceVariant,
                        fontSize = 10.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            // 4. Smoked Acrylic Transport Deck
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLow.copy(alpha = 0.85f))
                    .border(
                        width = 1.dp,
                        color = AcousticPebbleColors.OnSurface.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                val progress = if (isDraggingSlider) {
                    sliderFraction
                } else if (durationMs > 0L) {
                    (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Slider(
                    value = progress,
                    onValueChange = {
                        isDraggingSlider = true
                        sliderFraction = it
                    },
                    onValueChangeFinished = {
                        isDraggingSlider = false
                        viewModel.seekToFraction(sliderFraction)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = AcousticPebbleColors.Primary,
                        activeTrackColor = AcousticPebbleColors.PrimaryContainer,
                        inactiveTrackColor = AcousticPebbleColors.SurfaceContainerHigh
                    ),
                    modifier = Modifier.height(22.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDurationMs(positionMs),
                        color = AcousticPebbleColors.OnSurfaceVariant,
                        fontSize = 10.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = formatDurationMs(durationMs),
                        color = AcousticPebbleColors.OnSurfaceVariant,
                        fontSize = 10.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.toggleShuffle() }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "シャッフル",
                            tint = if (shuffleEnabled) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OnSurface.copy(alpha = 0.5f)
                        )
                    }

                    IconButton(onClick = { viewModel.skipPrevious() }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "前の曲",
                            tint = AcousticPebbleColors.OnSurface,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(AcousticPebbleColors.SurfaceContainerHigh)
                            .border(1.dp, AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.45f), CircleShape)
                            .clickable { viewModel.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "再生/一時停止",
                            tint = AcousticPebbleColors.PrimaryContainer,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(onClick = { viewModel.skipNext() }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "次の曲",
                            tint = AcousticPebbleColors.OnSurface,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    IconButton(onClick = { viewModel.cycleRepeatMode() }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = if (repeatMode == RepeatScopeMode.REPEAT_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = "リピート",
                            tint = if (repeatMode != RepeatScopeMode.OFF) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OnSurface.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LuxuryJacketStage(
    artworkBitmap: Bitmap?,
    onClick: () -> Unit
) {
    val jacketBorderBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.03f)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        AcousticPebbleColors.SurfaceContainer,
                        AcousticPebbleColors.SurfaceContainerLow,
                        AcousticPebbleColors.SurfaceContainerLowest
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = jacketBorderBrush,
                shape = RoundedCornerShape(32.dp)
            )
            .clickable { onClick() }
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        if (artworkBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight(0.88f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        width = 1.dp,
                        color = AcousticPebbleColors.OutlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(20.dp)
                    )
            ) {
                Image(
                    bitmap = artworkBitmap.asImageBitmap(),
                    contentDescription = "アルバムジャケット",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun CurrentSettingsOverviewStage(
    monoEnabled: Boolean,
    activeAlgo: MonoAlgorithm,
    spatialConfig: SpatialStageConfig,
    eqEnabled: Boolean,
    eqPreset: String,
    preampDb: Float,
    loudnessConfig: LoudnessConfig,
    dynamicEqConfig: DynamicEqConfig,
    declipConfig: DeclipConfig,
    crossfadeSec: Float,
    onSwitchToJacket: () -> Unit
) {
    val outputModeTitle = when {
        !monoEnabled -> "通常ステレオ"
        spatialConfig.stageMode == OutputStageMode.NARROW_STEREO -> "ナローステレオ"
        else -> "モノラル"
    }
    val outputModeDetail = when {
        !monoEnabled -> "2ch スルー再生"
        spatialConfig.stageMode == OutputStageMode.NARROW_STEREO -> "幅 ${spatialConfig.narrowWidthPercent.toInt()}% • ${activeAlgo.badge}"
        else -> activeAlgo.title
    }

    val loudnessTitle = when (loudnessConfig.mode) {
        LoudnessMode.OFF -> "OFF"
        LoudnessMode.NORMAL_HIFI -> "Hi-Fi 基準"
        LoudnessMode.NOISY_CAR -> "車載モード"
    }
    val loudnessDetail = when (loudnessConfig.mode) {
        LoudnessMode.OFF -> "正規化なし"
        LoudnessMode.NORMAL_HIFI -> "目標 ${"%.1f".format(loudnessConfig.normalTargetLufs)} LUFS"
        LoudnessMode.NOISY_CAR -> "目標 ${"%.1f".format(loudnessConfig.carTargetLufs)} LUFS • ${(loudnessConfig.carCabinIntensity * 100).toInt()}%"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(28.dp))
            .background(AcousticPebbleColors.SurfaceContainerLowest)
            .border(1.dp, AcousticPebbleColors.OutlineVariant.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "現在の音質・エフェクト設定",
                color = AcousticPebbleColors.OnSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "ジャケットへ ›",
                color = AcousticPebbleColors.PrimaryContainer,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSwitchToJacket() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // 2x3 Non-scrollable Grid filling the 1-screen stage
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverviewTile(
                    label = "出力モード",
                    value = outputModeTitle,
                    detail = outputModeDetail,
                    active = monoEnabled,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                OverviewTile(
                    label = "10バンド EQ",
                    value = if (eqEnabled) eqPreset else "OFF",
                    detail = "プリアンプ ${"%+.1f".format(preampDb)} dB",
                    active = eqEnabled,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverviewTile(
                    label = "ラウドネス",
                    value = loudnessTitle,
                    detail = loudnessDetail,
                    active = loudnessConfig.mode != LoudnessMode.OFF,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                OverviewTile(
                    label = "空間奥行き",
                    value = if (spatialConfig.depthEnabled) "ON" else "OFF",
                    detail = if (spatialConfig.depthEnabled) "奥行き ${(spatialConfig.depthAmount * 100).toInt()}%" else "無効",
                    active = spatialConfig.depthEnabled,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverviewTile(
                    label = "ダイナミックEQ",
                    value = if (dynamicEqConfig.enabled) dynamicEqConfig.presetName else "OFF",
                    detail = if (dynamicEqConfig.enabled) "3バンド自動補正" else "無効",
                    active = dynamicEqConfig.enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                OverviewTile(
                    label = "波形修復 / 曲間",
                    value = if (declipConfig.enabled) "修復 ON" else "修復 OFF",
                    detail = if (crossfadeSec <= 0.1f) "クロスフェード OFF" else "CF ${"%.1f".format(crossfadeSec)} 秒",
                    active = declipConfig.enabled || crossfadeSec > 0.1f,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun OverviewTile(
    label: String,
    value: String,
    detail: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) AcousticPebbleColors.SurfaceContainerLow else AcousticPebbleColors.SurfaceContainerLowest)
            .border(
                width = 1.dp,
                color = if (active) AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.40f) else AcousticPebbleColors.OutlineVariant.copy(alpha = 0.35f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = AcousticPebbleColors.OnSurfaceVariant,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = if (active) AcousticPebbleColors.PrimaryContainer else AcousticPebbleColors.OnSurfaceVariant,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = detail,
            color = AcousticPebbleColors.OnSurfaceVariant,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
