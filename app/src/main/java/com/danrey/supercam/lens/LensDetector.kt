package com.danrey.supercam.lens

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import com.danrey.supercam.camera.CameraCapabilities
import com.danrey.supercam.camera.Facing
import com.danrey.supercam.camera.LensInfo
import com.danrey.supercam.camera.LensType
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Mendeteksi lensa nyata lewat Camera2 CameraCharacteristics.
 * Tidak ada lensa yang dipalsukan: yang tidak terdeteksi tidak muncul.
 */
class LensDetector(context: Context) {

    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private data class Raw(
        val id: String,
        val facing: Facing,
        val focal: Float,
        val equiv: Float,
        val minFocus: Float,
        val zoomMin: Float
    )

    fun detect(): CameraCapabilities {
        val raws = manager.cameraIdList.mapNotNull { id -> runCatching { read(id) }.getOrNull() }
        val lenses = mutableListOf<LensInfo>()

        // ---- Kamera depan
        raws.firstOrNull { it.facing == Facing.FRONT }?.let { f ->
            lenses += info(f, LensType.FRONT, 1f, 1f, 1f, false)
        }

        // ---- Kamera belakang
        val backs = raws.filter { it.facing == Facing.BACK }
        if (backs.isNotEmpty()) {
            val mainPool = backs.filter { it.equiv in 20f..36f }.ifEmpty { backs }
            // ID logis terendah biasanya kamera utama; bila ada kamera makro, ia punya fokus terdekat lebih besar.
            val nearest = mainPool.minOf { it.minFocus }
            val main = mainPool.filter { it.minFocus <= nearest + 0.01f }
                .minBy { it.id.toIntOrNull() ?: Int.MAX_VALUE }
            lenses += info(main, LensType.MAIN, 1f, 1f, 1f, false)

            var hasUltrawide = false
            for (r in backs) {
                if (r.id == main.id) continue
                val ratio = r.equiv / main.equiv
                when {
                    ratio < 0.75f -> { hasUltrawide = true; lenses += info(r, LensType.ULTRAWIDE, ratio, 1f, 1f, false) }
                    ratio > 1.5f -> lenses += info(r, LensType.TELEPHOTO, ratio, 1f, 1f, false)
                    r.minFocus >= 10f -> lenses += info(r, LensType.MACRO, ratio, 1f, 1f, false)
                    // selain itu: duplikat kamera utama, diabaikan
                }
            }
            // Ultrawide yang tersembunyi di balik kamera logis (zoom ratio < 1)
            if (!hasUltrawide && main.zoomMin < 0.95f) {
                lenses += info(main, LensType.ULTRAWIDE, main.zoomMin, main.zoomMin, main.zoomMin, true)
            }
        }

        val sorted = lenses.sortedWith(compareBy<LensInfo> { it.facing }.thenBy { it.displayRatio })
        return CameraCapabilities(sorted)
    }

    private fun info(r: Raw, type: LensType, ratio: Float, zoom: Float, labelRatio: Float, viaZoom: Boolean) =
        LensInfo(
            cameraId = r.id,
            facing = r.facing,
            type = type,
            label = labelFor(if (type == LensType.ULTRAWIDE && viaZoom) labelRatio else ratio),
            displayRatio = ratio,
            focalLengthMm = r.focal,
            equivalentMm = r.equiv,
            zoomRatio = zoom,
            viaLogicalZoom = viaZoom,
            minFocusDiopters = r.minFocus
        )

    private fun read(id: String): Raw? {
        val c = manager.getCameraCharacteristics(id)
        val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> Facing.BACK
            CameraCharacteristics.LENS_FACING_FRONT -> Facing.FRONT
            else -> return null // eksternal diabaikan
        }
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        if (caps != null && CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE !in caps.toList()) return null
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: return null
        val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        val equiv = focal * 43.27f / hypot(size.width, size.height)
        val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val zoomMin = if (Build.VERSION.SDK_INT >= 30)
            c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1f else 1f
        return Raw(id, facing, focal, equiv, minFocus, zoomMin)
    }

    private fun labelFor(ratio: Float): String =
        if (ratio < 1f) String.format(Locale.US, "%.1f", ratio)
        else {
            val r = (ratio * 2).roundToInt() / 2f
            if (abs(r - r.toInt()) < 0.01f) r.toInt().toString() else r.toString()
        }
}
