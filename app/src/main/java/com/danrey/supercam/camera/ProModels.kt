package com.danrey.supercam.camera

import android.hardware.camera2.CaptureRequest

enum class ProParam { EV, ISO, SS, WB, MF }

/** Kemampuan manual kamera yang SEDANG aktif, dibaca dari CameraCharacteristics. */
data class ProCapabilities(
    val manualSensor: Boolean = false,
    val isoMin: Int = 0,
    val isoMax: Int = 0,
    val expMinNs: Long = 0,
    val expMaxNs: Long = 0,
    val minFocusDiopters: Float = 0f,
    val manualFocus: Boolean = false,
    val awbModes: List<Int> = emptyList(),
    val hdr: Boolean = false
) {
    val wbAvailable get() = awbModes.size > 1

    val isoList: List<Int>
        get() = if (!manualSensor) emptyList()
        else (listOf(50, 100, 200, 400, 800, 1600, 3200, 6400, 12800).filter { it in isoMin..isoMax } + isoMin + isoMax)
            .distinct().sorted()

    /** Dibatasi maks 1 detik agar preview tidak membeku. */
    val shutterList: List<Long>
        get() {
            if (!manualSensor) return emptyList()
            val cap = minOf(expMaxNs, 1_000_000_000L)
            val std = listOf(8000, 4000, 2000, 1000, 500, 250, 125, 60, 30, 15, 8, 4, 2)
                .map { 1_000_000_000L / it } + 1_000_000_000L
            return std.filter { it in expMinNs..cap }.ifEmpty { listOf(expMinNs, cap).distinct() }
        }
}

data class ManualState(
    val aeManual: Boolean = false,
    val iso: Int = 100,
    val exposureNs: Long = 10_000_000L,
    val aeLock: Boolean = false,
    val awbMode: Int = CaptureRequest.CONTROL_AWB_MODE_AUTO,
    val afManual: Boolean = false,
    val focusDiopters: Float = 0f,
    val hdr: Boolean = false
)

object WhiteBalance {
    val presets = listOf(
        CaptureRequest.CONTROL_AWB_MODE_AUTO,
        CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT,
        CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT,
        CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
        CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
    )

    fun label(mode: Int) = when (mode) {
        CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT -> "Pijar"
        CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT -> "Neon"
        CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT -> "Siang"
        CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "Mendung"
        else -> "Auto"
    }
}
