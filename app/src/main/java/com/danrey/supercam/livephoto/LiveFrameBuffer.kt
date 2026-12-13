package com.danrey.supercam.livephoto

import android.os.SystemClock
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.CompletableDeferred

/** Potongan Live Photo: frame I420 berurutan, shutterIndex = frame saat shutter ditekan. */
class LiveClip(
    val frames: List<ByteArray>,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val fps: Int,
    val shutterIndex: Int
)

/**
 * Buffer cincin ~1,5 dtk frame terakhir (15 fps, 640x480 I420 ≈ 10 MB maks).
 * Saat arm() dipanggil (tepat sebelum shutter), isi cincin diambil sebagai "sebelum",
 * lalu ~1,5 dtk frame berikutnya dikumpulkan sebagai "sesudah".
 * Hanya aktif bila enabled = true, sehingga tidak ada biaya saat Live Photo mati.
 */
class LiveFrameBuffer {
    @Volatile var enabled = false
        set(value) {
            field = value
            if (!value) synchronized(lock) { ring.clear(); resetPending() }
        }

    private val lock = Any()
    private val ring = ArrayDeque<ByteArray>()
    private var w = 0
    private var h = 0
    private var rot = 0
    private var lastAt = 0L
    private var pre: List<ByteArray>? = null
    private var post: MutableList<ByteArray>? = null
    private var deferred: CompletableDeferred<LiveClip?>? = null

    /** Dipanggil dari thread analisis untuk setiap frame. */
    fun offer(image: ImageProxy) {
        if (!enabled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt < 1000L / FPS - 6) return
        lastAt = now

        val iw = image.width and 1.inv()
        val ih = image.height and 1.inv()
        synchronized(lock) {
            if (iw != w || ih != h) { ring.clear(); w = iw; h = ih }
            rot = image.imageInfo.rotationDegrees
            val size = iw * ih * 3 / 2
            val collecting = post != null
            // Daur ulang array tertua agar tidak ada alokasi berlebih saat hanya mengisi cincin.
            val buf = if (!collecting && ring.size >= PRE) {
                ring.removeFirst().takeIf { it.size == size } ?: ByteArray(size)
            } else ByteArray(size)
            toI420(image, buf, iw, ih)
            val p = post
            if (p != null) {
                p.add(buf)
                if (p.size >= POST) finish()
            } else ring.addLast(buf)
        }
    }

    /** Mulai satu klip. null bila belum aktif / belum ada frame / klip lain masih berjalan. */
    fun arm(): CompletableDeferred<LiveClip?>? {
        synchronized(lock) {
            if (!enabled || post != null || w == 0) return null
            val d = CompletableDeferred<LiveClip?>()
            pre = ring.toList()
            ring.clear()
            post = ArrayList(POST)
            deferred = d
            return d
        }
    }

    fun cancel() = synchronized(lock) { resetPending() }

    private fun finish() {
        val before = pre.orEmpty()
        val all = before + post.orEmpty()
        deferred?.complete(LiveClip(all, w, h, rot, FPS, before.size))
        pre = null; post = null; deferred = null
    }

    private fun resetPending() {
        deferred?.complete(null)
        pre = null; post = null; deferred = null
    }

    private fun toI420(img: ImageProxy, dst: ByteArray, w: Int, h: Int) {
        val yp = img.planes[0]
        val yb = yp.buffer
        val yrs = yp.rowStride
        for (r in 0 until h) {
            yb.position(r * yrs)
            yb.get(dst, r * w, w)
        }
        val up = img.planes[1]; val vp = img.planes[2]
        val ub = up.buffer; val vb = vp.buffer
        val cw = w / 2; val ch = h / 2
        val uOff = w * h
        val vOff = uOff + cw * ch
        for (r in 0 until ch) {
            val ur = r * up.rowStride; val vr = r * vp.rowStride
            for (c in 0 until cw) {
                dst[uOff + r * cw + c] = ub.get(ur + c * up.pixelStride)
                dst[vOff + r * cw + c] = vb.get(vr + c * vp.pixelStride)
            }
        }
    }

    companion object {
        const val FPS = 15
        const val PRE = 22
        const val POST = 22
    }
}
