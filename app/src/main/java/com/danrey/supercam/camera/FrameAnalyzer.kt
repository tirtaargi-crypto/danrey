package com.danrey.supercam.camera

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.danrey.supercam.livephoto.LiveFrameBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * histogram: 64 bin luma ternormalisasi (skala akar agar terbaca).
 * zebra / peaking: pasangan (x, y) koordinat sel grid GW x GH (sudah dalam orientasi layar).
 */
class AnalysisResult(val histogram: FloatArray, val zebra: FloatArray, val peaking: FloatArray)

/**
 * Analisis frame luma (Y plane) ~10 fps, hanya saat ada alat bantu yang aktif.
 * Berjalan di executor sendiri, tidak menyentuh main thread.
 */
class FrameAnalyzer(
    private val live: LiveFrameBuffer,
    private val onResult: (AnalysisResult) -> Unit
) : ImageAnalysis.Analyzer {

    @Volatile var histogram = false
    @Volatile var zebra = false
    @Volatile var peaking = false
    @Volatile var mirror = false

    private var last = 0L
    private val bins = IntArray(64)
    private val zbuf = FloatArray(GW * GH * 2)
    private val pbuf = FloatArray(GW * GH * 2)

    override fun analyze(image: ImageProxy) {
        try {
            live.offer(image)
            aids(image)
        } finally {
            image.close()
        }
    }

    private fun aids(image: ImageProxy) {
        run {
            val wantH = histogram; val wantZ = zebra; val wantP = peaking
            if (!(wantH || wantZ || wantP)) return
            val now = SystemClock.elapsedRealtime()
            if (now - last < 100) return
            last = now

            val plane = image.planes[0]
            val buf = plane.buffer
            val rs = plane.rowStride
            val w = image.width
            val h = image.height
            val rot = image.imageInfo.rotationDegrees

            var hist = FloatArray(64)
            if (wantH) {
                java.util.Arrays.fill(bins, 0)
                var yy = 0
                while (yy < h) {
                    val row = yy * rs
                    var xx = 0
                    while (xx < w) {
                        bins[(buf.get(row + xx).toInt() and 0xFF) shr 2]++
                        xx += 4
                    }
                    yy += 4
                }
                val max = bins.max()
                if (max > 0) for (i in 0 until 64) hist[i] = sqrt(bins[i].toFloat() / max)
            }

            var zc = 0
            var pc = 0
            if (wantZ || wantP) {
                val mir = mirror
                for (gy in 0 until GH) {
                    val v = (gy + 0.5f) / GH
                    for (gx in 0 until GW) {
                        var u = (gx + 0.5f) / GW
                        if (mir) u = 1f - u
                        val su: Float
                        val sv: Float
                        when (rot) {
                            90 -> { su = v; sv = 1f - u }
                            180 -> { su = 1f - u; sv = 1f - v }
                            270 -> { su = 1f - v; sv = u }
                            else -> { su = u; sv = v }
                        }
                        val sx = (su * w).toInt().coerceIn(1, w - 2)
                        val sy = (sv * h).toInt().coerceIn(1, h - 2)
                        val c = buf.get(sy * rs + sx).toInt() and 0xFF
                        if (wantZ && c >= 235 && ((gx + gy) / 3) % 2 == 0) {
                            zbuf[zc++] = gx + 0.5f; zbuf[zc++] = gy + 0.5f
                        }
                        if (wantP && c in 20..250) {
                            val gxv = abs((buf.get(sy * rs + sx + 1).toInt() and 0xFF) - (buf.get(sy * rs + sx - 1).toInt() and 0xFF))
                            val gyv = abs((buf.get((sy + 1) * rs + sx).toInt() and 0xFF) - (buf.get((sy - 1) * rs + sx).toInt() and 0xFF))
                            if (gxv + gyv >= 80) { pbuf[pc++] = gx + 0.5f; pbuf[pc++] = gy + 0.5f }
                        }
                    }
                }
            }
            onResult(AnalysisResult(hist, zbuf.copyOf(zc), pbuf.copyOf(pc)))
        }
    }

    companion object {
        const val GW = 108
        const val GH = 144
    }
}
