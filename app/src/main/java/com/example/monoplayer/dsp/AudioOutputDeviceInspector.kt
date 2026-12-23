package com.example.monoplayer.dsp

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager

data class AudioOutputDeviceSummary(
    val name: String,
    val typeLabel: String,
    val maxSampleRateLabel: String,
    val formatsLabel: String
)

object AudioOutputDeviceInspector {

    fun inspectActiveOutputDevice(context: Context): AudioOutputDeviceSummary {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AudioOutputDeviceSummary(
                name = "不明",
                typeLabel = "AudioManager 取得不可",
                maxSampleRateLabel = "OS自動管理",
                formatsLabel = "—"
            )

        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val prioritized = devices
            .filter { it.isSink }
            .sortedBy { devicePriority(it.type) }
            .firstOrNull()
            ?: return AudioOutputDeviceSummary(
                name = "標準出力",
                typeLabel = "内蔵スピーカー",
                maxSampleRateLabel = "OS自動管理",
                formatsLabel = "—"
            )

        val maxRate = prioritized.sampleRates.maxOrNull()
        val maxRateLabel = if (maxRate != null && maxRate > 0) {
            if (maxRate % 1000 == 0) {
                "最大 ${maxRate / 1000} kHz"
            } else {
                String.format(java.util.Locale.US, "最大 %.1f kHz", maxRate / 1000.0)
            }
        } else {
            "OS自動管理"
        }

        val encLabels = mutableListOf<String>()
        val encs = prioritized.encodings
        if (encs.contains(AudioFormat.ENCODING_PCM_FLOAT)) encLabels.add("Float")
        if (encs.contains(AudioFormat.ENCODING_PCM_32BIT)) encLabels.add("32-bit")
        if (encs.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED)) encLabels.add("24-bit")
        if (encs.contains(AudioFormat.ENCODING_PCM_16BIT)) encLabels.add("16-bit")
        val formatsLabel = if (encLabels.isNotEmpty()) encLabels.joinToString(" / ") else "OS自動管理"

        val typeLabel = when (prioritized.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "LE Audio Headset"
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "LE Audio Speaker"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio DAC"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "有線ヘッドホン"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有線ヘッドセット"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "内蔵スピーカー"
            else -> "オーディオ出力"
        }

        val name = prioritized.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeLabel
        return AudioOutputDeviceSummary(
            name = name,
            typeLabel = typeLabel,
            maxSampleRateLabel = maxRateLabel,
            formatsLabel = formatsLabel
        )
    }

    private fun devicePriority(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 0
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> 1
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 2
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 3
        else -> 4
    }
}
