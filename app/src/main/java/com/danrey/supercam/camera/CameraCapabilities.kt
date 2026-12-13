package com.danrey.supercam.camera

enum class Facing { BACK, FRONT }

enum class LensType(val displayName: String) {
    ULTRAWIDE("Ultrawide"),
    MAIN("Utama"),
    TELEPHOTO("Telefoto"),
    MACRO("Makro"),
    FRONT("Depan")
}

/**
 * Satu "lensa" yang bisa dipilih pengguna.
 * [viaLogicalZoom] = true berarti lensa dicapai lewat zoom ratio kamera logis
 * (HAL perangkat yang memilih sensor fisiknya), bukan lewat camera ID terpisah.
 */
data class LensInfo(
    val cameraId: String,
    val facing: Facing,
    val type: LensType,
    val label: String,
    val displayRatio: Float,
    val focalLengthMm: Float,
    val equivalentMm: Float,
    val zoomRatio: Float,
    val viaLogicalZoom: Boolean,
    val minFocusDiopters: Float
)

data class CameraCapabilities(val lenses: List<LensInfo>) {
    fun lensesFor(facing: Facing) = lenses.filter { it.facing == facing }
    fun defaultFor(facing: Facing) =
        lenses.firstOrNull { it.facing == facing && (it.type == LensType.MAIN || it.type == LensType.FRONT) }
    val hasFront get() = lenses.any { it.facing == Facing.FRONT }
    val hasBack get() = lenses.any { it.facing == Facing.BACK }
}
