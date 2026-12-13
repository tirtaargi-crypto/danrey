package com.danrey.supercam.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaActionSound
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.danrey.supercam.camera.CameraCapabilities
import com.danrey.supercam.camera.CameraEngine
import com.danrey.supercam.camera.Facing
import com.danrey.supercam.camera.LensInfo
import com.danrey.supercam.camera.ProParam
import com.danrey.supercam.capture.SaveConfig
import com.danrey.supercam.data.AppSettings
import com.danrey.supercam.data.SettingsKeys
import com.danrey.supercam.data.SettingsRepository
import com.danrey.supercam.lens.LensDetector
import com.danrey.supercam.video.QualityChoice
import com.danrey.supercam.video.StabMode
import com.danrey.supercam.video.VideoSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CameraMode(val label: String) { VIDEO("VIDEO"), PHOTO("FOTO"), PRO("PRO") }

data class UiState(
    val settings: AppSettings = AppSettings(),
    val capabilities: CameraCapabilities? = null,
    val lens: LensInfo? = null,
    val flash: Int = ImageCapture.FLASH_MODE_AUTO,
    val torch: Boolean = false,
    val grid: Boolean = false,
    val live: Boolean = false,
    val liveBusy: Boolean = false,
    val timer: Int = 0,
    val countdown: Int? = null,
    val burstProgress: Pair<Int, Int>? = null,
    val mode: CameraMode = CameraMode.PHOTO,
    val video: VideoSettings = VideoSettings(),
    val stab: StabMode = StabMode.ENHANCED,
    val videoPanel: Boolean = false,
    val storageFreeBytes: Long = 0,
    val storageTotalBytes: Long = 0,
    val histogram: Boolean = false,
    val zebra: Boolean = false,
    val peaking: Boolean = false,
    val panel: ProParam? = null,
    val galleryOpen: Boolean = false,
    val settingsOpen: Boolean = false,
    val thumb: Bitmap? = null,
    val lastUri: Uri? = null,
    val message: String? = null
)

class CameraViewModel(private val app: Application) : AndroidViewModel(app) {

    val engine = CameraEngine(app)
    private val repo = SettingsRepository(app)

    private val sound = MediaActionSound().apply {
        load(MediaActionSound.SHUTTER_CLICK)
        load(MediaActionSound.START_VIDEO_RECORDING)
        load(MediaActionSound.STOP_VIDEO_RECORDING)
    }

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val recording get() = engine.rec.value.recording
    private var timerJob: Job? = null
    private var burstJob: Job? = null

    init {
        engine.onNotice = { msg -> notify(msg) }
        engine.onVideoAdjusted = { vs -> _ui.update { it.copy(video = vs) } }

        // Pengaturan tersimpan: nilai awal diterapkan sekali, perubahan berikutnya hanya memperbarui `settings`.
        viewModelScope.launch {
            var first = true
            repo.settings.collect { s ->
                engine.save = SaveConfig(s.saveToDcim, s.organizeByDate)
                _ui.update { cur ->
                    if (first) cur.copy(
                        settings = s, grid = s.gridDefault, live = s.liveDefault,
                        video = s.video, stab = s.stab, timer = s.timerSeconds
                    ) else cur.copy(settings = s)
                }
                if (first) {
                    engine.setLiveEnabled(s.liveDefault && _ui.value.mode != CameraMode.VIDEO)
                    first = false
                }
                applyHdr()
            }
        }

        viewModelScope.launch {
            val caps = withContext(Dispatchers.Default) { LensDetector(app).detect() }
            val start = caps.defaultFor(Facing.BACK) ?: caps.defaultFor(Facing.FRONT)
            _ui.update {
                it.copy(
                    capabilities = caps,
                    lens = start,
                    message = if (start == null) "Tidak ada kamera yang terdeteksi" else null
                )
            }
        }
        engine.setFlash(_ui.value.flash)
        refreshStorage()
    }

    fun <T> pref(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch { repo.set(key, value) }
    }

    private fun applyHdr() {
        val s = _ui.value
        engine.setHdr(s.settings.hdr && s.mode != CameraMode.VIDEO)
    }

    // ---------------------------------------------------------------- lensa
    fun selectLens(lens: LensInfo) {
        val cur = _ui.value.lens
        if (recording && cur != null && lens.cameraId != cur.cameraId) {
            notify("Hentikan perekaman untuk berganti lensa"); return
        }
        _ui.update { it.copy(lens = lens) }
    }

    fun switchFacing() {
        if (recording) { notify("Hentikan perekaman untuk berganti kamera"); return }
        val s = _ui.value
        val caps = s.capabilities ?: return
        val cur = s.lens ?: return
        val target = if (cur.facing == Facing.BACK) Facing.FRONT else Facing.BACK
        caps.defaultFor(target)?.let { l -> _ui.update { it.copy(lens = l) } }
    }

    // ---------------------------------------------------------------- flash / torch / grid / live / timer
    fun cycleFlash() {
        val next = when (_ui.value.flash) {
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
            else -> ImageCapture.FLASH_MODE_AUTO
        }
        engine.setFlash(next)
        _ui.update { it.copy(flash = next) }
    }

    fun toggleTorch() {
        val on = !_ui.value.torch
        engine.setTorch(on)
        _ui.update { it.copy(torch = on) }
    }

    fun toggleGrid() {
        val on = !_ui.value.grid
        _ui.update { it.copy(grid = on) }
        pref(SettingsKeys.GRID, on)
    }

    fun toggleLive() {
        val on = !_ui.value.live
        engine.setLiveEnabled(on && _ui.value.mode != CameraMode.VIDEO)
        _ui.update { it.copy(live = on) }
        pref(SettingsKeys.LIVE, on)
    }

    fun setTimer(seconds: Int) {
        _ui.update { it.copy(timer = seconds) }
        pref(SettingsKeys.TIMER, seconds)
    }

    fun cycleTimer() = setTimer(when (_ui.value.timer) { 0 -> 3; 3 -> 10; else -> 0 })

    // ---------------------------------------------------------------- mode & alat bantu
    fun setMode(mode: CameraMode) {
        if (mode == _ui.value.mode) return
        if (recording) { notify("Hentikan perekaman dulu"); return }
        if (mode == CameraMode.PHOTO) engine.resetPro()
        if (mode != CameraMode.VIDEO && _ui.value.torch) { engine.setTorch(false); _ui.update { it.copy(torch = false) } }
        _ui.update { it.copy(mode = mode, panel = null, videoPanel = false) }
        engine.setLiveEnabled(_ui.value.live && mode != CameraMode.VIDEO)
        applyHdr()
        pushAids()
        if (mode == CameraMode.VIDEO) refreshStorage()
    }

    fun toggleHistogram() { _ui.update { it.copy(histogram = !it.histogram) }; pushAids() }
    fun toggleZebra() { _ui.update { it.copy(zebra = !it.zebra) }; pushAids() }
    fun togglePeaking() { _ui.update { it.copy(peaking = !it.peaking) }; pushAids() }

    private fun pushAids() {
        val s = _ui.value
        val pro = s.mode == CameraMode.PRO
        engine.setAids(pro && s.histogram, pro && s.zebra, pro && s.peaking)
    }

    fun selectPanel(p: ProParam) = _ui.update { it.copy(panel = if (it.panel == p) null else p, videoPanel = false) }

    fun manualFocus(diopters: Float) {
        if (!engine.state.value.manual.afManual && !_ui.value.peaking && _ui.value.mode == CameraMode.PRO) togglePeaking()
        engine.setManualFocus(diopters)
    }

    // ---------------------------------------------------------------- pengaturan video (tersimpan)
    fun toggleVideoPanel() = _ui.update { it.copy(videoPanel = !it.videoPanel, panel = null) }

    fun setVideoQuality(q: QualityChoice) {
        _ui.update { it.copy(video = it.video.copy(quality = q)) }
        pref(SettingsKeys.VIDEO_QUALITY, q.name)
    }

    fun setVideoFps(f: Int) {
        _ui.update { it.copy(video = it.video.copy(fps = f)) }
        pref(SettingsKeys.VIDEO_FPS, f)
    }

    fun setVideoBitrate(mbps: Int) {
        _ui.update { it.copy(video = it.video.copy(bitrateMbps = mbps)) }
        pref(SettingsKeys.VIDEO_BITRATE, mbps)
    }

    fun setVideoAudio(on: Boolean) {
        _ui.update { it.copy(video = it.video.copy(audio = on)) }
        pref(SettingsKeys.VIDEO_AUDIO, on)
    }

    fun setStab(s: StabMode) {
        _ui.update { it.copy(stab = s) }
        pref(SettingsKeys.STAB, s.name)
    }

    // ---------------------------------------------------------------- layar
    fun openGallery() {
        if (recording) { notify("Hentikan perekaman dulu"); return }
        _ui.update { it.copy(galleryOpen = true, settingsOpen = false) }
    }

    fun closeGallery() = _ui.update { it.copy(galleryOpen = false) }

    fun openSettings() {
        refreshStorage()
        _ui.update { it.copy(settingsOpen = true, panel = null, videoPanel = false) }
    }

    fun closeSettings() = _ui.update { it.copy(settingsOpen = false) }

    fun refreshStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = runCatching { StatFs(Environment.getExternalStorageDirectory().path) }.getOrNull()
            _ui.update {
                it.copy(
                    storageFreeBytes = st?.availableBytes ?: 0L,
                    storageTotalBytes = st?.totalBytes ?: 0L
                )
            }
        }
    }

    // ---------------------------------------------------------------- pesan
    fun notify(msg: String) = _ui.update { it.copy(message = msg) }
    fun clearMessage() = _ui.update { it.copy(message = null) }

    private fun playSound(which: Int) {
        if (_ui.value.settings.shutterSound) sound.play(which)
    }

    // ---------------------------------------------------------------- shutter, timer, burst
    fun onShutter() {
        if (timerJob?.isActive == true) {
            timerJob?.cancel()
            _ui.update { it.copy(countdown = null) }
            return
        }
        if (burstJob?.isActive == true) return
        if (recording) { toggleRecord(); return }
        val t = _ui.value.timer
        if (t > 0) {
            timerJob = viewModelScope.launch {
                for (s in t downTo 1) {
                    _ui.update { it.copy(countdown = s) }
                    delay(1000)
                }
                _ui.update { it.copy(countdown = null) }
                doShutter()
            }
        } else doShutter()
    }

    private fun doShutter() {
        if (_ui.value.mode == CameraMode.VIDEO) toggleRecord() else capturePhoto()
    }

    private fun capturePhoto() {
        val live = _ui.value.live
        viewModelScope.launch {
            playSound(MediaActionSound.SHUTTER_CLICK)
            if (live) _ui.update { it.copy(liveBusy = true) }
            engine.captureLive()
                .onSuccess { uri -> publish(uri) }
                .onFailure { e -> notify("Gagal menyimpan foto: ${e.message}") }
            _ui.update { it.copy(liveBusy = false) }
        }
    }

    /** Tekan lama shutter: burst foto beruntun (jumlah dari Pengaturan). Tidak berlaku di mode video. */
    fun burst() {
        if (_ui.value.mode == CameraMode.VIDEO || recording) return
        if (burstJob?.isActive == true || timerJob?.isActive == true) return
        val n = _ui.value.settings.burstCount
        burstJob = viewModelScope.launch {
            for (i in 1..n) {
                _ui.update { it.copy(burstProgress = i to n) }
                playSound(MediaActionSound.SHUTTER_CLICK)
                val r = engine.capture()
                val uri = r.getOrNull()
                if (uri == null) {
                    notify("Burst berhenti: ${r.exceptionOrNull()?.message}")
                    break
                }
                publish(uri)
                delay(60)
            }
            _ui.update { it.copy(burstProgress = null) }
        }
    }

    private fun toggleRecord() {
        if (recording) {
            playSound(MediaActionSound.STOP_VIDEO_RECORDING)
            engine.stopRecording()
            return
        }
        val wantAudio = _ui.value.video.audio
        val granted = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (wantAudio && !granted) notify("Izin mikrofon ditolak: video direkam tanpa suara")
        playSound(MediaActionSound.START_VIDEO_RECORDING)
        engine.startRecording(audio = wantAudio && granted) { result ->
            refreshStorage()
            result
                .onSuccess { uri -> viewModelScope.launch { publish(uri) } }
                .onFailure { e -> notify(e.message ?: "Perekaman gagal") }
        }
    }

    private suspend fun publish(uri: Uri) {
        val thumb = withContext(Dispatchers.IO) {
            runCatching { app.contentResolver.loadThumbnail(uri, Size(256, 256), null) }.getOrNull()
        }
        _ui.update { it.copy(lastUri = uri, thumb = thumb ?: it.thumb) }
    }

    override fun onCleared() {
        sound.release()
        engine.release()
    }
}
