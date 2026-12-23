package com.example.monoplayer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.monoplayer.data.PlayerDisplayConfig
import com.example.monoplayer.dsp.AudioOutputDeviceInspector
import com.example.monoplayer.dsp.DspStateHolder
import com.example.monoplayer.dsp.MonoAlgorithm
import com.example.monoplayer.dsp.OutputStageMode
import com.example.monoplayer.dsp.SpatialStageConfig

@Composable
fun SettingsScreen(
    viewModel: MonoPlayerViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val displayConfig by viewModel.displayConfig.collectAsState()
    val crossfadeSec by viewModel.crossfadeSec.collectAsState()
    val autoPlayOnBt by viewModel.autoPlayOnBtConnect.collectAsState()
    val syncOffsetMs by DspStateHolder.syncOffsetMsFlow.collectAsState()
    val activeAlgo by DspStateHolder.algoFlow.collectAsState()
    val spatialConfig by DspStateHolder.spatialConfigFlow.collectAsState()
    val hiResConfig by DspStateHolder.hiResConfigFlow.collectAsState()
    val activeOutputFormat by DspStateHolder.activeOutputFormatFlow.collectAsState()

    var outputDevice by remember {
        mutableStateOf(AudioOutputDeviceInspector.inspectActiveOutputDevice(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                outputDevice = AudioOutputDeviceInspector.inspectActiveOutputDevice(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val autoLeadMs = DspStateHolder.syncBuffer.autoBufferLeadMs
    val totalDelayMs = DspStateHolder.syncBuffer.getTotalDelayMs()

    // 折りたたみ状態（初期状態では誤操作防止・画面圧縮のため閉じる）
    var isMonoAlgoExpanded by remember { mutableStateOf(false) }
    var isNarrowModeExpanded by remember { mutableStateOf(false) }
    var isSyncSliderExpanded by remember { mutableStateOf(false) }
    var isCrossfadeSliderExpanded by remember { mutableStateOf(false) }

    // ヘルプダイアログ & OSSライセンスダイアログ & リセット確認ダイアログ表示用
    var activeHelpItem by remember { mutableStateOf<SettingHelpItem?>(null) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val gold = AcousticPebbleColors.PrimaryContainer
    val cardBg = AcousticPebbleColors.SurfaceContainerLow
    val cardBorder = AcousticPebbleColors.SurfaceContainerHigh

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AcousticPebbleColors.Surface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Stage Exclusive Selector (二者択一: Settings Overview vs Jacket)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "再生画面メイン表示",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = {
                        activeHelpItem = SettingHelpItem(
                            title = "再生画面メイン表示",
                            description = "楽曲再生中の画面中央に、CDジャケット表示または現在の設定一覧（1画面サマリー）のどちらを表示するかを選択します。再生画面右上のアイコンからもワンタップで切り替え可能です。"
                        )
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "ヘルプ",
                        tint = AcousticPebbleColors.OnSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StageChoiceButton(
                    title = "CDジャケット表示",
                    subtitle = "高級アートワーク額装",
                    selected = !displayConfig.showSettingsOverview,
                    accent = gold,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setHeroStageSettingsOverview(false) }
                )
                StageChoiceButton(
                    title = "現在の設定一覧",
                    subtitle = "スクロールなし1画面表示",
                    selected = displayConfig.showSettingsOverview,
                    accent = gold,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setHeroStageSettingsOverview(true) }
                )
            }
        }

        // 2. Mono Algorithm Selector (モノラル方式選択 & 詳細解説)
        val monoAlgorithms = remember {
            MonoAlgorithm.entries.filter { it != MonoAlgorithm.STEREO_REF }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "モノラル化方式の選択",
                        color = AcousticPebbleColors.OnSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            activeHelpItem = SettingHelpItem(
                                title = "モノラル化方式の詳細",
                                description = monoAlgorithms.joinToString("\n\n") { algo ->
                                    "【${algo.title}】(${algo.badge})\n${algo.description}\n式: ${algo.formula}"
                                }
                            )
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "ヘルプ",
                            tint = AcousticPebbleColors.OnSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                TextButton(
                    onClick = { isMonoAlgoExpanded = !isMonoAlgoExpanded },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isMonoAlgoExpanded) "閉じる" else "変更する",
                        color = gold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = if (isMonoAlgoExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = gold,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticPebbleColors.SurfaceContainerHigh)
                    .border(1.dp, gold.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeAlgo.title,
                        color = AcousticPebbleColors.OnSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${activeAlgo.badge} • ${activeAlgo.subtitle}",
                        color = gold,
                        fontSize = 10.sp
                    )
                }
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "適用中",
                    tint = gold,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(
                visible = isMonoAlgoExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    monoAlgorithms.forEach { candidate ->
                        val selected = activeAlgo == candidate
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) AcousticPebbleColors.SurfaceContainerHigh else AcousticPebbleColors.SurfaceContainerLowest)
                                .border(1.dp, if (selected) gold else cardBorder, RoundedCornerShape(8.dp))
                                .clickable { DspStateHolder.setMonoAlgorithm(candidate) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = candidate.title,
                                    color = if (selected) gold else AcousticPebbleColors.OnSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = gold,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = candidate.description,
                                color = AcousticPebbleColors.OnSurfaceVariant,
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }
        }

        // 2.5 Narrow Stereo Style Selector
        val narrowPresets = remember {
            SpatialStageConfig.PRESETS.filterValues { it.stageMode == OutputStageMode.NARROW_STEREO }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ナローステレオ方式の選択",
                        color = AcousticPebbleColors.OnSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            activeHelpItem = SettingHelpItem(
                                title = "ナローステレオ方式",
                                description = "表の「ナローステレオ」ボタンを選択した際に適用するステレオ幅・Z軸奥行きプロファイルを選びます。低域をモノラル固定しつつ自然な立体感を維持できます。"
                            )
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "ヘルプ",
                            tint = AcousticPebbleColors.OnSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                TextButton(
                    onClick = { isNarrowModeExpanded = !isNarrowModeExpanded },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isNarrowModeExpanded) "閉じる" else "変更する",
                        color = gold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = if (isNarrowModeExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = gold,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticPebbleColors.SurfaceContainerHigh)
                    .border(1.dp, gold.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (spatialConfig.stageMode == OutputStageMode.NARROW_STEREO) spatialConfig.presetName else "Narrow Stereo (幅 ${spatialConfig.narrowWidthPercent.toInt()}%)",
                        color = AcousticPebbleColors.OnSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "幅 ${spatialConfig.narrowWidthPercent.toInt()}% • 奥行き ${(spatialConfig.depthAmount * 100).toInt()}%",
                        color = gold,
                        fontSize = 10.sp
                    )
                }
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "適用中",
                    tint = gold,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(
                visible = isNarrowModeExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    narrowPresets.forEach { (presetName, presetCfg) ->
                        val selected = spatialConfig.presetName == presetName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) AcousticPebbleColors.SurfaceContainerHigh else AcousticPebbleColors.SurfaceContainerLowest)
                                .border(1.dp, if (selected) gold else cardBorder, RoundedCornerShape(8.dp))
                                .clickable { DspStateHolder.applySpatialPreset(presetName) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = presetName,
                                    color = if (selected) gold else AcousticPebbleColors.OnSurface,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "幅 ${presetCfg.narrowWidthPercent.toInt()}% • 奥行き ${(presetCfg.depthAmount * 100).toInt()}%",
                                    color = AcousticPebbleColors.OnSurfaceVariant,
                                    fontSize = 9.sp
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = gold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Audio Sync & Crossfade (スライダー折りたたみ格納・誤操作防止)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "オーディオ同期 ＆ クロスフェード",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = {
                        activeHelpItem = SettingHelpItem(
                            title = "バッファ同期 ＆ クロスフェード",
                            description = "【自動同期】スピーカーやBluetooth機器のオーディオバッファ遅延（約${autoLeadMs}ms）を自動測定し、ビジュアライザー描画と発音の瞬間を完全一致させています。\n\n【タイミング微調整】車載外部DSPや高遅延Bluetooth機器で映像と音がずれる場合のみ微調整してください。\n\n【クロスフェード】曲末尾と次曲の頭を滑らかにフェード接続します。"
                        )
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "ヘルプ",
                        tint = AcousticPebbleColors.OnSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // タイミング微調整 (折りたたみ式)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLowest)
                    .border(1.dp, cardBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isSyncSliderExpanded = !isSyncSliderExpanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "描画・音声同期微調整",
                            color = AcousticPebbleColors.OnSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "自動補正: ${autoLeadMs} ms • 現在値: ${"%+d".format(syncOffsetMs)} ms (合計 ${totalDelayMs} ms)",
                            color = gold,
                            fontSize = 10.sp,
                            fontFamily = PlusJakartaSansFamily,
                            letterSpacing = 0.5.sp
                        )
                    }
                    IconButton(
                        onClick = { isSyncSliderExpanded = !isSyncSliderExpanded },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isSyncSliderExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.Tune,
                            contentDescription = "調整スライダーを開閉",
                            tint = gold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isSyncSliderExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        Slider(
                            value = syncOffsetMs.toFloat(),
                            onValueChange = { DspStateHolder.setManualSyncOffsetMs(it.toInt()) },
                            valueRange = -200f..600f,
                            colors = SliderDefaults.colors(thumbColor = gold, activeTrackColor = gold)
                        )
                    }
                }
            }

            // クロスフェード (折りたたみ式)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLowest)
                    .border(1.dp, cardBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isCrossfadeSliderExpanded = !isCrossfadeSliderExpanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "曲間クロスフェード時間",
                            color = AcousticPebbleColors.OnSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (crossfadeSec <= 0.1f) "設定: OFF" else "設定: ${"%.1f".format(crossfadeSec)} 秒",
                            color = gold,
                            fontSize = 10.sp,
                            fontFamily = PlusJakartaSansFamily,
                            letterSpacing = 0.5.sp
                        )
                    }
                    IconButton(
                        onClick = { isCrossfadeSliderExpanded = !isCrossfadeSliderExpanded },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isCrossfadeSliderExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.Tune,
                            contentDescription = "調整スライダーを開閉",
                            tint = gold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isCrossfadeSliderExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        Slider(
                            value = crossfadeSec,
                            onValueChange = { viewModel.setCrossfadeSeconds(it) },
                            valueRange = 0f..12f,
                            colors = SliderDefaults.colors(thumbColor = gold, activeTrackColor = gold)
                        )
                    }
                }
            }

            HorizontalDivider(color = cardBorder, modifier = Modifier.padding(vertical = 2.dp))

            // Bluetooth 自動再生優先権
            SettingSwitchRowWithHelp(
                label = "Bluetooth接続時の自動再生＆優先権",
                checked = autoPlayOnBt,
                onHelp = {
                    activeHelpItem = SettingHelpItem(
                        title = "Bluetooth自動再生＆優先権",
                        description = "ONにすると、直前の再生曲・位置・キューをMediaSessionに常時ウォーム保持します。車載機やBluetoothイヤホン接続時に他の音楽・動画アプリに優先権を奪われず、スムーズに自動再生を再開します。"
                    )
                },
                onToggle = { viewModel.setAutoPlayOnBtConnect(it) }
            )
        }

        // 4. Player Screen Sub-Elements (シンプル化設定)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "再生画面の表示項目",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = {
                        activeHelpItem = SettingHelpItem(
                            title = "再生画面の表示項目",
                            description = "再生画面をよりシンプルで落ち着いた外観に保つため、アーティスト名・アルバム名、再生スコープ（プレイリスト名等）、ハイレゾ周波数/ビットレートバッジの表示・非表示を個別に設定できます。"
                        )
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "ヘルプ",
                        tint = AcousticPebbleColors.OnSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            SettingSwitchRow("アーティスト名・アルバム名を表示", displayConfig.showArtistAndAlbum) {
                viewModel.updateDisplayConfig(displayConfig.copy(showArtistAndAlbum = it))
            }
            SettingSwitchRow("再生スコープ名を上部に控えめ表示", displayConfig.showScopeAndPlaylistBar) {
                viewModel.updateDisplayConfig(displayConfig.copy(showScopeAndPlaylistBar = it))
            }
            SettingSwitchRow("サンプリング周波数・ビットレート表示", displayConfig.showAudioFormatBadge) {
                viewModel.updateDisplayConfig(displayConfig.copy(showAudioFormatBadge = it))
            }
            SettingSwitchRow("CPU使用率を再生画面に表示", displayConfig.showCpuUsage) {
                viewModel.updateDisplayConfig(displayConfig.copy(showCpuUsage = it))
            }
        }

        val ctx = androidx.compose.ui.platform.LocalContext.current
        val appVersion = remember(ctx) {
            try {
                val pInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                pInfo.versionName ?: "1.0"
            } catch (_: Exception) {
                "1.0"
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "アプリバージョン",
                color = AcousticPebbleColors.OnSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                "v$appVersion",
                color = AcousticPebbleColors.OnSurfaceVariant,
                fontSize = 13.sp,
                fontFamily = PlusJakartaSansFamily,
                letterSpacing = 0.5.sp
            )
        }

        // Open-Source Licenses & Copyright Notice Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                .clickable { showLicensesDialog = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "オープンソースライセンス / 使用ライブラリ",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Media3・Jetpack Compose・Coil・Kotlin 等の権利表記",
                    color = AcousticPebbleColors.OnSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "表示 ›",
                color = gold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 7. ハイレゾ出力 ＆ 96kHz アップサンプリング
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ハイレゾ出力 ＆ 96kHz アップサンプリング",
                        color = AcousticPebbleColors.OnSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            activeHelpItem = SettingHelpItem(
                                title = "ハイレゾ出力・96kHz 補間・超音波補間",
                                description = "【ハイレゾ出力 (32-bit Float)】\n24-bit/32-bit 音源を 16-bit へ切り捨てず、32-bit Float の高精度で出力します。\n\n【96kHz 高品質アップサンプリング】\n44.1kHz/48kHz 音源を Kaiser 窓付き Sinc ポリフェーズ補間（32タップ）で 96kHz へ変換し、OS 側リサンプラーを回避しながら全 DSP を 96kHz で動作させます。ネイティブ 96kHz 以上の音源は自動でスルーします。\n\n【超音波・高域倍音補間 (20〜40kHz)】\n96kHz 時に 10〜19.5kHz から穏やかな倍音を生成し 20〜40kHz 帯へ控えめに付加します（実験的体験機能）。\n\n※Galaxy Buds3 Pro では Galaxy Wearable の「超高音質オーディオ (UHQ)」が ON の場合、SSC UHQ 96kHz/24bit で伝送されます。"
                            )
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "ヘルプ",
                            tint = AcousticPebbleColors.OnSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        outputDevice = AudioOutputDeviceInspector.inspectActiveOutputDevice(context)
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "出力デバイス情報を更新",
                        tint = gold,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLowest)
                    .border(1.dp, AcousticPebbleColors.SurfaceContainerHigh, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "出力先: ${outputDevice.name} (${outputDevice.typeLabel})",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "対応: ${outputDevice.maxSampleRateLabel} • ${outputDevice.formatsLabel}",
                    color = AcousticPebbleColors.OnSurfaceVariant,
                    fontSize = 10.sp
                )
                if (activeOutputFormat.isNotBlank()) {
                    Text(
                        text = "現在の経路: $activeOutputFormat",
                        color = gold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            SettingSwitchRow(
                label = "ハイレゾ出力 (32-bit Float)",
                checked = hiResConfig.floatOutputEnabled,
                onToggle = { enabled ->
                    DspStateHolder.updateHiResConfig(
                        hiResConfig.copy(
                            floatOutputEnabled = enabled,
                            upsampleTo96kEnabled = if (!enabled) false else hiResConfig.upsampleTo96kEnabled,
                            ultrasonicExtensionEnabled = if (!enabled) false else hiResConfig.ultrasonicExtensionEnabled
                        )
                    )
                }
            )

            SettingSwitchRow(
                label = "96kHz 高品質アップサンプリング (Kaiser-Sinc)",
                checked = hiResConfig.upsampleTo96kEnabled,
                onToggle = { enabled ->
                    DspStateHolder.updateHiResConfig(
                        hiResConfig.copy(
                            floatOutputEnabled = if (enabled) true else hiResConfig.floatOutputEnabled,
                            upsampleTo96kEnabled = enabled,
                            ultrasonicExtensionEnabled = if (!enabled) false else hiResConfig.ultrasonicExtensionEnabled
                        )
                    )
                }
            )

            if (hiResConfig.upsampleTo96kEnabled) {
                SettingSwitchRow(
                    label = "超音波・高域倍音補間 (20kHz〜40kHz)",
                    checked = hiResConfig.ultrasonicExtensionEnabled,
                    onToggle = { enabled ->
                        DspStateHolder.updateHiResConfig(
                            hiResConfig.copy(ultrasonicExtensionEnabled = enabled)
                        )
                    }
                )

                if (hiResConfig.ultrasonicExtensionEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "超音波補間強度",
                                color = AcousticPebbleColors.OnSurface,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "${(hiResConfig.ultrasonicStrength * 100).toInt()}%",
                                color = gold,
                                fontSize = 11.sp,
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = hiResConfig.ultrasonicStrength,
                            onValueChange = {
                                DspStateHolder.updateHiResConfig(
                                    hiResConfig.copy(ultrasonicStrength = it)
                                )
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = gold,
                                activeTrackColor = gold
                            )
                        )
                    }
                }
            }
        }

        // 8. 設定のリセット
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AcousticPebbleColors.ErrorContainer.copy(alpha = 0.25f))
                .border(1.dp, AcousticPebbleColors.Error.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clickable { showResetConfirmDialog = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "エフェクト・音質設定をリセット",
                    color = AcousticPebbleColors.Error,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "モノラル方式・EQ・ラウドネス・空間・デクリックを初期値に戻す",
                    color = AcousticPebbleColors.OnSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "リセット",
                tint = AcousticPebbleColors.Error,
                modifier = Modifier.size(18.dp)
            )
        }
    }

    // 共通ヘルプダイアログ
    activeHelpItem?.let { item ->
        AlertDialog(
            onDismissRequest = { activeHelpItem = null },
            title = {
                Text(
                    text = item.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = AcousticPebbleColors.OnSurface
                )
            },
            text = {
                Text(
                    text = item.description,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = AcousticPebbleColors.OnSurface
                )
            },
            confirmButton = {
                TextButton(onClick = { activeHelpItem = null }) {
                    Text("閉じる", color = gold, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = AcousticPebbleColors.SurfaceContainerHigh,
            shape = RoundedCornerShape(14.dp)
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = {
                Text(
                    text = "エフェクト設定をリセット",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = AcousticPebbleColors.OnSurface
                )
            },
            text = {
                Text(
                    text = "モノラル方式、10バンドEQ、プリアンプ、ラウドネス正規化、空間奥行き、ダイナミックEQ、デクリッピング、クロスフェードをすべて初期値に戻しますか？",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = AcousticPebbleColors.OnSurface
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        viewModel.resetDspSettingsToDefaults()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AcousticPebbleColors.Error,
                        contentColor = AcousticPebbleColors.OnError
                    )
                ) {
                    Text("リセットする", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text("キャンセル", color = AcousticPebbleColors.OnSurfaceVariant)
                }
            },
            containerColor = AcousticPebbleColors.SurfaceContainerHigh,
            shape = RoundedCornerShape(14.dp)
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = {
                Text(
                    text = "オープンソースライセンス・権利表記",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = AcousticPebbleColors.OnSurface
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "本アプリは以下のオープンソースソフトウェア（いずれも Apache License 2.0）を使用しています。",
                        fontSize = 12.sp,
                        color = AcousticPebbleColors.OnSurface,
                        lineHeight = 17.sp
                    )
                    LicenseNoticeBlock(
                        name = "AndroidX Media3 (ExoPlayer / MediaSession)",
                        detail = "androidx.media3:media3-{exoplayer,session,common} 1.5.1\nCopyright The Android Open Source Project — Apache License 2.0"
                    )
                    LicenseNoticeBlock(
                        name = "Jetpack Compose & AndroidX Libraries",
                        detail = "Compose BOM 2026.03.01, Core KTX 1.18.0, Activity 1.13.0, Lifecycle 2.10.0, Navigation3 1.0.1, DocumentFile 1.0.1\nCopyright The Android Open Source Project — Apache License 2.0"
                    )
                    LicenseNoticeBlock(
                        name = "Coil Compose",
                        detail = "io.coil-kt:coil-compose 2.7.0\nCopyright Coil Contributors — Apache License 2.0"
                    )
                    LicenseNoticeBlock(
                        name = "Kotlin & kotlinx.serialization",
                        detail = "Kotlin 2.3.20 / kotlinx-serialization-json 1.8.0\nCopyright JetBrains s.r.o. and Kotlin Contributors — Apache License 2.0"
                    )
                    LicenseNoticeBlock(
                        name = "monoplayer_core (Rust Native DSP)",
                        detail = "Pure Rust std 実装（外部 Rust クレート依存なし）"
                    )
                    Text(
                        text = "Apache License 2.0 全文: https://www.apache.org/licenses/LICENSE-2.0",
                        fontSize = 10.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp,
                        color = AcousticPebbleColors.OnSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text("閉じる", color = gold, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = AcousticPebbleColors.SurfaceContainerHigh,
            shape = RoundedCornerShape(14.dp)
        )
    }
}

@Composable
private fun LicenseNoticeBlock(name: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(AcousticPebbleColors.SurfaceContainerLowest)
            .border(1.dp, AcousticPebbleColors.SurfaceContainerHigh, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = name, color = AcousticPebbleColors.PrimaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(text = detail, color = AcousticPebbleColors.OnSurface, fontSize = 10.sp, lineHeight = 14.sp)
    }
}

private data class SettingHelpItem(
    val title: String,
    val description: String
)

@Composable
private fun StageChoiceButton(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AcousticPebbleColors.SurfaceContainerHigh else AcousticPebbleColors.SurfaceContainerLowest)
            .border(1.4.dp, if (selected) accent else AcousticPebbleColors.OutlineVariant, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = if (selected) accent else AcousticPebbleColors.OnSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = AcousticPebbleColors.OnSurfaceVariant, fontSize = 10.sp)
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = AcousticPebbleColors.OnSurface, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AcousticPebbleColors.Primary,
                checkedTrackColor = AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.45f)
            )
        )
    }
}

@Composable
private fun SettingSwitchRowWithHelp(
    label: String,
    checked: Boolean,
    onHelp: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Text(label, color = AcousticPebbleColors.OnSurface, fontSize = 12.sp)
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onHelp, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "ヘルプ",
                    tint = AcousticPebbleColors.OnSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AcousticPebbleColors.Primary,
                checkedTrackColor = AcousticPebbleColors.PrimaryContainer.copy(alpha = 0.45f)
            )
        )
    }
}
