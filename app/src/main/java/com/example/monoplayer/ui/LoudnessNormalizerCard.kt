package com.example.monoplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.monoplayer.dsp.LoudnessConfig
import com.example.monoplayer.dsp.LoudnessMode
import com.example.monoplayer.dsp.VisualizerTelemetry

@Composable
fun LoudnessNormalizerCard(
    config: LoudnessConfig,
    telemetry: VisualizerTelemetry,
    onConfigChange: (LoudnessConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AcousticPebbleColors.SurfaceContainerLow)
            .border(1.dp, AcousticPebbleColors.SurfaceContainerHigh, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "リアルタイム聴覚ラウドネス・ノーマライザー",
                    color = AcousticPebbleColors.OnSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "ITU-R BS.1770-4 K-Weighting 即時解析 / 43ms先読みピーク保護",
                    color = AcousticPebbleColors.OnSurfaceVariant,
                    fontSize = 10.sp
                )
            }
            val gateColor = if (telemetry.loudnessGateFrozen) AcousticPebbleColors.TertiaryContainer else AcousticPebbleColors.PrimaryContainer
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(gateColor.copy(alpha = 0.16f))
                    .border(1.dp, gateColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (telemetry.loudnessGateFrozen) "GATE HOLD" else "TRACKING",
                    color = gateColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFamily,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // 3-Mode Selector Cards (OFF / NORMAL_HIFI / NOISY_CAR)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LoudnessMode.entries.forEach { mode ->
                val selected = config.mode == mode
                val accent = when (mode) {
                    LoudnessMode.OFF -> AcousticPebbleColors.OnSurfaceVariant
                    LoudnessMode.NORMAL_HIFI -> AcousticPebbleColors.PrimaryContainer
                    LoudnessMode.NOISY_CAR -> AcousticPebbleColors.TertiaryContainer
                }
                val icon = when (mode) {
                    LoudnessMode.OFF -> Icons.Default.PowerSettingsNew
                    LoudnessMode.NORMAL_HIFI -> Icons.Default.Headphones
                    LoudnessMode.NOISY_CAR -> Icons.Default.DirectionsCar
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) accent.copy(alpha = 0.18f) else AcousticPebbleColors.SurfaceContainerLowest)
                        .border(1.2.dp, if (selected) accent else AcousticPebbleColors.SurfaceContainerHigh, RoundedCornerShape(10.dp))
                        .clickable { onConfigChange(config.copy(mode = mode)) }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(icon, contentDescription = mode.title, tint = if (selected) accent else AcousticPebbleColors.OnSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text(
                        text = mode.shortBadge,
                        color = if (selected) accent else AcousticPebbleColors.OnSurface,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        Text(
            text = config.mode.subtitle,
            color = AcousticPebbleColors.OnSurfaceVariant,
            fontSize = 11.sp
        )

        // Live LUFS & Bidirectional Normalization Gain Meter
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(AcousticPebbleColors.SurfaceContainerLowest)
                .border(1.dp, AcousticPebbleColors.SurfaceContainerHigh, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "計測: ${"%.1f".format(telemetry.measuredLufs)} LUFS",
                    color = AcousticPebbleColors.Primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFamily,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = "補正ゲイン: ${"%+.1f".format(telemetry.loudnessGainDb)} dB",
                    color = if (config.mode == LoudnessMode.NOISY_CAR) AcousticPebbleColors.TertiaryContainer else AcousticPebbleColors.PrimaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlusJakartaSansFamily,
                    letterSpacing = 0.5.sp
                )
            }

            Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                val midX = size.width * 0.5f
                drawRoundRect(
                    color = AcousticPebbleColors.SurfaceContainerHigh,
                    size = size,
                    cornerRadius = CornerRadius(6f, 6f)
                )
                val gainFrac = (telemetry.loudnessGainDb / 18f).coerceIn(-1f, 1f)
                if (gainFrac >= 0f) {
                    val barW = gainFrac * (size.width * 0.5f)
                    drawRoundRect(
                        color = AcousticPebbleColors.PrimaryContainer,
                        topLeft = Offset(midX, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                } else {
                    val barW = -gainFrac * (size.width * 0.5f)
                    drawRoundRect(
                        color = AcousticPebbleColors.Error,
                        topLeft = Offset(midX - barW, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
                drawLine(AcousticPebbleColors.OnSurface.copy(alpha = 0.6f), Offset(midX, 0f), Offset(midX, size.height), strokeWidth = 2f)
            }

            if (config.mode == LoudnessMode.NOISY_CAR) {
                Text(
                    text = "車内ロードノイズ補償: 低域パンチ補強 ON  •  声帯域サポート +${"%.1f".format(telemetry.carClarityBoostDb)} dB (2.6kHz)",
                    color = AcousticPebbleColors.TertiaryContainer,
                    fontSize = 10.sp,
                    fontFamily = PlusJakartaSansFamily,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Mode-specific Controls
        if (config.mode == LoudnessMode.NORMAL_HIFI) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("目標ラウドネス (Hi-Fi 基準)", color = AcousticPebbleColors.OnSurface, fontSize = 12.sp)
                Text("${"%.1f".format(config.normalTargetLufs)} LUFS", color = AcousticPebbleColors.PrimaryContainer, fontSize = 12.sp, fontFamily = PlusJakartaSansFamily, letterSpacing = 0.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = config.normalTargetLufs,
                onValueChange = { onConfigChange(config.copy(normalTargetLufs = it)) },
                valueRange = -20f..-9f,
                colors = SliderDefaults.colors(thumbColor = AcousticPebbleColors.PrimaryContainer, activeTrackColor = AcousticPebbleColors.PrimaryContainer)
            )
        } else if (config.mode == LoudnessMode.NOISY_CAR) {
            // Target LUFS (Idle Headroom Baseline) for Car Mode
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("車内ベース音量 (停車基準・余裕確保)", color = AcousticPebbleColors.OnSurface, fontSize = 12.sp)
                Text("${"%.1f".format(config.carTargetLufs)} LUFS", color = AcousticPebbleColors.TertiaryContainer, fontSize = 12.sp, fontFamily = PlusJakartaSansFamily, letterSpacing = 0.5.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "車側の音量を大きめにし基準値を低く保つほど、騒音コンペンセーション(最大+8.8dB)を音割れなく広く使えます",
                color = AcousticPebbleColors.OnSurfaceVariant,
                fontSize = 9.sp
            )
            Slider(
                value = config.carTargetLufs.coerceIn(-24f, -8f),
                onValueChange = { onConfigChange(config.copy(carTargetLufs = it)) },
                valueRange = -24f..-8f,
                colors = SliderDefaults.colors(thumbColor = AcousticPebbleColors.TertiaryContainer, activeTrackColor = AcousticPebbleColors.TertiaryContainer)
            )

            // Car Cabin Compensation Intensity Panel
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AcousticPebbleColors.SurfaceContainerLowest)
                    .border(1.dp, AcousticPebbleColors.OutlineVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("車内騒音コンペンセーション強度 (0〜200%)", color = AcousticPebbleColors.OnSurface, fontSize = 11.sp)
                    Text(
                        text = "${(config.carCabinIntensity * 100).toInt()}% (+${"%.1f".format(config.carCabinIntensity * 4.4f)} dB)",
                        color = AcousticPebbleColors.TertiaryContainer,
                        fontSize = 11.sp,
                        fontFamily = PlusJakartaSansFamily,
                        letterSpacing = 0.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = config.carCabinIntensity.coerceIn(0f, 2f),
                    onValueChange = { onConfigChange(config.copy(carCabinIntensity = it)) },
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(thumbColor = AcousticPebbleColors.TertiaryContainer, activeTrackColor = AcousticPebbleColors.TertiaryContainer)
                )
            }
        }
    }
}
