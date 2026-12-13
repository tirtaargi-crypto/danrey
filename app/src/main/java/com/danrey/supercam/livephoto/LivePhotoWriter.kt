package com.danrey.supercam.livephoto

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Menghasilkan "Motion Photo" (format Google, juga dibaca banyak galeri):
 * JPEG + XMP (MotionPhoto & MicroVideo) + MP4 ditempel di akhir berkas.
 * Foto asli tidak di-re-encode: byte JPEG dipertahankan utuh, hanya disisipi segmen XMP.
 */
object LivePhotoWriter {

    fun write(context: Context, jpegUri: Uri, clip: LiveClip): Boolean {
        val tmp = File(context.cacheDir, "live_${System.nanoTime()}.mp4")
        try {
            if (!LiveVideoEncoder.encode(clip, tmp)) return false
            val mp4 = tmp.readBytes()
            val jpeg = context.contentResolver.openInputStream(jpegUri)?.use { it.readBytes() } ?: return false
            if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return false

            val presentationUs = clip.shutterIndex * 1_000_000L / clip.fps
            val app1 = buildApp1(mp4.size, presentationUs)
            val insertAt = insertionPoint(jpeg)

            val out = ByteArray(jpeg.size + app1.size + mp4.size)
            System.arraycopy(jpeg, 0, out, 0, insertAt)
            System.arraycopy(app1, 0, out, insertAt, app1.size)
            System.arraycopy(jpeg, insertAt, out, insertAt + app1.size, jpeg.size - insertAt)
            System.arraycopy(mp4, 0, out, jpeg.size + app1.size, mp4.size)

            context.contentResolver.openOutputStream(jpegUri, "wt")?.use { it.write(out) } ?: return false
            return true
        } catch (e: Exception) {
            return false
        } finally {
            tmp.delete()
        }
    }

    /** Setelah SOI dan segmen APP0 (JFIF) / APP1 (Exif) yang sudah ada, supaya Exif tetap pertama. */
    private fun insertionPoint(j: ByteArray): Int {
        var pos = 2
        while (pos + 4 < j.size && j[pos] == 0xFF.toByte()) {
            val marker = j[pos + 1].toInt() and 0xFF
            val len = ((j[pos + 2].toInt() and 0xFF) shl 8) or (j[pos + 3].toInt() and 0xFF)
            val isExif = marker == 0xE1 && pos + 9 < j.size &&
                j[pos + 4] == 'E'.code.toByte() && j[pos + 5] == 'x'.code.toByte() &&
                j[pos + 6] == 'i'.code.toByte() && j[pos + 7] == 'f'.code.toByte()
            if (marker == 0xE0 || isExif) pos += 2 + len else break
        }
        return pos
    }

    private fun buildApp1(mp4Size: Int, presentationUs: Long): ByteArray {
        val xmp = """<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="SUPERCAM"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about="" xmlns:GCamera="http://ns.google.com/photos/1.0/camera/" xmlns:Container="http://ns.google.com/photos/1.0/container/" xmlns:Item="http://ns.google.com/photos/1.0/container/item/" GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1" GCamera:MotionPhotoPresentationTimestampUs="$presentationUs" GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1" GCamera:MicroVideoOffset="$mp4Size" GCamera:MicroVideoPresentationTimestampUs="$presentationUs"><Container:Directory><rdf:Seq><rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/></rdf:li><rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$mp4Size" Item:Padding="0"/></rdf:li></rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>"""
        val header = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)
        val body = xmp.toByteArray(Charsets.UTF_8)
        val len = 2 + header.size + body.size
        val out = ByteArray(2 + len)
        out[0] = 0xFF.toByte(); out[1] = 0xE1.toByte()
        out[2] = (len shr 8).toByte(); out[3] = (len and 0xFF).toByte()
        System.arraycopy(header, 0, out, 4, header.size)
        System.arraycopy(body, 0, out, 4 + header.size, body.size)
        return out
    }
}
