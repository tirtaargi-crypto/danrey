package com.danrey.supercam.metadata

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface
import com.danrey.supercam.gallery.MediaItem
import com.danrey.supercam.gallery.fmtBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Metadata foto (EXIF: ISO, shutter, focal length, eksposur) dan video untuk panel info galeri. */
object MediaInfo {

    fun read(context: Context, item: MediaItem): List<Pair<String, String>> {
        val rows = mutableListOf<Pair<String, String>>()
        rows += "Nama" to item.name
        rows += "Ukuran berkas" to fmtBytes(item.size)
        rows += "Tanggal" to SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(item.dateSec * 1000))
        if (item.isVideo) readVideo(context, item, rows) else readPhoto(context, item, rows)
        return rows
    }

    private fun readPhoto(context: Context, item: MediaItem, rows: MutableList<Pair<String, String>>) {
        if (item.width > 0) rows += "Dimensi" to "${item.width} × ${item.height}"
        if (item.isLive) rows += "Live Photo" to "Ya (±1,5 dtk sebelum & sesudah)"
        try {
            val exif = context.contentResolver.openInputStream(item.uri)?.use { ExifInterface(it) } ?: return
            exif.getAttribute(ExifInterface.TAG_MODEL)?.let { rows += "Kamera" to it }
            exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { rows += "ISO" to it }
            val exp = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
            if (exp > 0.0) {
                rows += "Shutter" to (if (exp < 1.0) "1/${(1.0 / exp).roundToInt()} dtk"
                else String.format(Locale.US, "%.1f dtk", exp))
            }
            val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
            if (focal > 0.0) {
                val eq = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0.0)
                rows += "Focal length" to (String.format(Locale.US, "%.1f mm", focal) +
                    (if (eq > 0.0) " (setara ${eq.roundToInt()} mm)" else ""))
            }
            val f = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
            if (f > 0.0) rows += "Aperture" to String.format(Locale.US, "f/%.1f", f)
            val bias = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_BIAS_VALUE, Double.NaN)
            if (!bias.isNaN()) rows += "Kompensasi EV" to String.format(Locale.US, "%+.1f", bias)
        } catch (e: Exception) {
            // metadata tidak terbaca: tampilkan yang ada saja
        }
    }

    private fun readVideo(context: Context, item: MediaItem, rows: MutableList<Pair<String, String>>) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, item.uri)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if ((rot == 90 || rot == 270) && w != null && h != null) { val t = w; w = h; h = t }
            val br = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
            val fps = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
            if (dur != null) rows += "Durasi" to String.format(Locale.US, "%d:%02d", dur / 60000, (dur / 1000) % 60)
            if (w != null && h != null) rows += "Resolusi" to "$w × $h"
            if (fps != null) rows += "Frame rate" to String.format(Locale.US, "%.0f fps", fps)
            if (br != null) rows += "Bitrate" to String.format(Locale.US, "%.1f Mbps", br / 1_000_000.0)
        } catch (e: Exception) {
            // abaikan
        } finally {
            runCatching { r.release() }
        }
    }
}
