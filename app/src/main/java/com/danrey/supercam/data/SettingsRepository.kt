package com.danrey.supercam.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.danrey.supercam.video.QualityChoice
import com.danrey.supercam.video.StabMode
import com.danrey.supercam.video.VideoSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "supercam_settings")

object SettingsKeys {
    val GLASS_INTENSITY = floatPreferencesKey("glass_intensity")
    val GLASS_TRANSPARENCY = floatPreferencesKey("glass_transparency")
    val ANIM_SPEED = floatPreferencesKey("anim_speed")
    val HAPTICS = booleanPreferencesKey("haptics")
    val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
    val GRID = booleanPreferencesKey("grid_default")
    val LIVE = booleanPreferencesKey("live_default")
    val HDR = booleanPreferencesKey("hdr")
    val BURST = intPreferencesKey("burst_count")
    val TIMER = intPreferencesKey("timer_seconds")
    val VIDEO_QUALITY = stringPreferencesKey("video_quality")
    val VIDEO_FPS = intPreferencesKey("video_fps")
    val VIDEO_BITRATE = intPreferencesKey("video_bitrate")
    val VIDEO_AUDIO = booleanPreferencesKey("video_audio")
    val STAB = stringPreferencesKey("stab")
    val SAVE_DCIM = booleanPreferencesKey("save_dcim")
    val BY_DATE = booleanPreferencesKey("organize_by_date")
    val FAVORITES = stringSetPreferencesKey("favorites")
}

class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsStore

    val settings: Flow<AppSettings> = store.data.map { p ->
        val d = AppSettings()
        AppSettings(
            glassIntensity = p[SettingsKeys.GLASS_INTENSITY] ?: d.glassIntensity,
            glassTransparency = p[SettingsKeys.GLASS_TRANSPARENCY] ?: d.glassTransparency,
            animationSpeed = p[SettingsKeys.ANIM_SPEED] ?: d.animationSpeed,
            haptics = p[SettingsKeys.HAPTICS] ?: d.haptics,
            shutterSound = p[SettingsKeys.SHUTTER_SOUND] ?: d.shutterSound,
            gridDefault = p[SettingsKeys.GRID] ?: d.gridDefault,
            liveDefault = p[SettingsKeys.LIVE] ?: d.liveDefault,
            hdr = p[SettingsKeys.HDR] ?: d.hdr,
            burstCount = p[SettingsKeys.BURST] ?: d.burstCount,
            timerSeconds = p[SettingsKeys.TIMER] ?: d.timerSeconds,
            video = VideoSettings(
                quality = parseQuality(p[SettingsKeys.VIDEO_QUALITY]),
                fps = p[SettingsKeys.VIDEO_FPS] ?: d.video.fps,
                bitrateMbps = p[SettingsKeys.VIDEO_BITRATE] ?: d.video.bitrateMbps,
                audio = p[SettingsKeys.VIDEO_AUDIO] ?: d.video.audio
            ),
            stab = parseStab(p[SettingsKeys.STAB]),
            saveToDcim = p[SettingsKeys.SAVE_DCIM] ?: d.saveToDcim,
            organizeByDate = p[SettingsKeys.BY_DATE] ?: d.organizeByDate,
            favorites = p[SettingsKeys.FAVORITES] ?: d.favorites
        )
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { prefs -> prefs[key] = value }
    }

    suspend fun toggleFavorite(id: String) {
        store.edit { prefs ->
            val cur = prefs[SettingsKeys.FAVORITES] ?: emptySet()
            prefs[SettingsKeys.FAVORITES] = if (id in cur) cur - id else cur + id
        }
    }

    private fun parseQuality(s: String?): QualityChoice =
        QualityChoice.values().firstOrNull { it.name == s } ?: QualityChoice.FHD

    private fun parseStab(s: String?): StabMode =
        StabMode.values().firstOrNull { it.name == s } ?: StabMode.ENHANCED
}
