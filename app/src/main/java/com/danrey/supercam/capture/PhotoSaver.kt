package com.danrey.supercam.capture

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SaveConfig(val toDcim: Boolean = false, val byDate: Boolean = false)

/** Menyimpan langsung ke MediaStore, tanpa kompresi ulang. */
object PhotoSaver {

    private fun folder(save: SaveConfig, video: Boolean): String {
        val root = when {
            save.toDcim -> Environment.DIRECTORY_DCIM
            video -> Environment.DIRECTORY_MOVIES
            else -> Environment.DIRECTORY_PICTURES
        }
        val date = if (save.byDate) "/" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) else ""
        return "$root/SUPERCAM$date"
    }

    fun videoPath(save: SaveConfig): String = folder(save, true)

    /** Foto Live diberi awalan SUPERCAM_LIVE_ agar galeri bisa menandainya. */
    fun photoOptions(context: Context, save: SaveConfig, live: Boolean): ImageCapture.OutputFileOptions {
        val prefix = if (live) "SUPERCAM_LIVE_" else "SUPERCAM_"
        val name = prefix + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder(save, false))
        }
        return ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()
    }
}
