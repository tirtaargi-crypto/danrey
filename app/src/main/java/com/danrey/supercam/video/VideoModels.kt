package com.danrey.supercam.video

enum class QualityChoice(val label: String) { UHD("4K"), FHD("1080p"), HD("720p"), SD("480p") }

data class VideoSettings(
    val quality: QualityChoice = QualityChoice.FHD,
    val fps: Int = 30,
    val bitrateMbps: Int = 0, // 0 = otomatis
    val audio: Boolean = true
)

enum class StabMode(val label: String) {
    OFF("Mati"),
    OIS("OIS"),            // optik, tanpa crop
    EIS("EIS"),            // elektronik (video), crop kecil
    ENHANCED("Enhanced")   // preview stabilization (API 33+), crop lebih besar
}

/** Kemampuan video/stabilisasi kamera aktif, dibaca dari perangkat. */
data class VideoCaps(
    val qualities: List<QualityChoice> = emptyList(),
    val fps: List<Int> = emptyList(),
    val ois: Boolean = false,
    val eis: Boolean = false,
    val enhanced: Boolean = false,
    /** fps maksimum terverifikasi per resolusi (dari StreamConfigurationMap). Kosong = tidak diketahui. */
    val maxFps: Map<QualityChoice, Int> = emptyMap()
)

data class RecState(
    val recording: Boolean = false,
    val durationMs: Long = 0,
    val bytes: Long = 0,
    val audioLevel: Float = 0f
)
