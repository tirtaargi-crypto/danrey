package com.danrey.supercam.gallery

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream

/** Mengekstrak klip MP4 dari Motion Photo buatan SUPERCAM (atribut GCamera:MicroVideoOffset). */
object MotionPhotoReader {

    fun extractClip(context: Context, uri: Uri): File? {
        try {
            val cr = context.contentResolver
            val head = ByteArray(256 * 1024)
            val n = cr.openInputStream(uri)?.use { readFully(it, head) } ?: return null
            val text = String(head, 0, n, Charsets.ISO_8859_1)
            val offset = Regex("MicroVideoOffset=\"(\\d+)\"").find(text)?.groupValues?.get(1)?.toLongOrNull()
                ?: return null
            val total = cr.openFileDescriptor(uri, "r")?.use { it.statSize } ?: return null
            if (offset <= 0L || offset >= total) return null

            val out = File(context.cacheDir, "live_play.mp4")
            val input = cr.openInputStream(uri) ?: return null
            input.use { ins ->
                skipFully(ins, total - offset)
                out.outputStream().use { os -> ins.copyTo(os) }
            }
            return out
        } catch (e: Exception) {
            return null
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var read = 0
        while (read < buf.size) {
            val r = input.read(buf, read, buf.size - read)
            if (r < 0) break
            read += r
        }
        return read
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val s = input.skip(left)
            if (s > 0) {
                left -= s
            } else {
                if (input.read() < 0) break
                left--
            }
        }
    }
}
