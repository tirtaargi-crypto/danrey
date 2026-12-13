package com.danrey.supercam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.media.MediaCodec
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraState
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.danrey.supercam.capture.PhotoSaver
import com.danrey.supercam.capture.SaveConfig
import com.danrey.supercam.livephoto.LiveFrameBuffer
import com.danrey.supercam.livephoto.LivePhotoWriter
import com.danrey.supercam.video.QualityChoice
import com.danrey.supercam.video.RecState
import com.danrey.supercam.video.StabMode
import com.danrey.supercam.video.VideoCaps
import com.danrey.supercam.video.VideoSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.coroutines.resume

data class EngineState(
    val zoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val hasFlash: Boolean = false,
    val pro: ProCapabilities = ProCapabilities(),
    val manual: ManualState = ManualState(),
    val autoIso: Int = 100,
    val autoExposureNs: Long = 10_000_000L,
    val evIndex: Int = 0,
    val evMin: Int = 0,
    val evMax: Int = 0,
    val evStep: Float = 0f,
    val locked: Boolean = false,
    val videoCaps: VideoCaps = VideoCaps(),
    val stabEffective: StabMode = StabMode.OFF
)

private data class BoundConfig(
    val cameraId: String, val video: Boolean, val vs: VideoSettings, val stab: StabMode
)

/**
 * Engine CameraX + interop Camera2.
 * Foto/Pro: Preview + ImageCapture + ImageAnalysis. Video: Preview + VideoCapture.
 * (Kombinasi 4 use case tidak dijamin di perangkat LIMITED, jadi mode video tidak memasang analisis.)
 */
@OptIn(ExperimentalCamera2Interop::class)
class CameraEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var boundConfig: BoundConfig? = null
    private var boundOwner: LifecycleOwner? = null
    private var zoomLive: LiveData<ZoomState>? = null
    private var torchWanted = false

    var save = SaveConfig()
    var onNotice: (String) -> Unit = {}
    var onVideoAdjusted: (VideoSettings) -> Unit = {}

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _analysis = MutableStateFlow<AnalysisResult?>(null)
    val analysis: StateFlow<AnalysisResult?> = _analysis.asStateFlow()

    private val _rec = MutableStateFlow(RecState())
    val rec: StateFlow<RecState> = _rec.asStateFlow()

    @Volatile private var lastResultAt = 0L

    private val captureCb = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult
        ) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastResultAt < 250) return
            lastResultAt = now
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
            val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            if (iso != null && exp != null) _state.update { it.copy(autoIso = iso, autoExposureNs = exp) }
        }
    }

    private fun buildPreview(stabilize: Boolean): Preview = Preview.Builder().also { b ->
        Camera2Interop.Extender(b).setSessionCaptureCallback(captureCb)
        if (stabilize && Build.VERSION.SDK_INT >= 33) b.setPreviewStabilizationEnabled(true)
    }.build()

    private var preview: Preview = buildPreview(false)
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    private val imageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setJpegQuality(100)
        .build()

    val liveBuffer = LiveFrameBuffer()
    private val analyzer = FrameAnalyzer(liveBuffer) { _analysis.value = it }
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val imageAnalysis = ImageAnalysis.Builder()
        .setResolutionSelector(
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
        )
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
        .also { it.setAnalyzer(analysisExecutor, analyzer) }

    private val orientation = object : OrientationEventListener(appContext) {
        override fun onOrientationChanged(o: Int) {
            if (o == ORIENTATION_UNKNOWN) return
            imageCapture.targetRotation = when (o) {
                in 45..134 -> Surface.ROTATION_270
                in 135..224 -> Surface.ROTATION_180
                in 225..314 -> Surface.ROTATION_90
                else -> Surface.ROTATION_0
            }
        }
    }.also { if (it.canDetectOrientation()) it.enable() }

    fun release() {
        activeRecording?.stop()
        orientation.disable()
        imageAnalysis.clearAnalyzer()
        analysisExecutor.shutdown()
        provider?.unbindAll()
        camera = null
    }

    /** Lepas kamera (mis. saat galeri terbuka) tanpa menghancurkan engine. */
    fun pause() {
        zoomLive?.let { live -> boundOwner?.let { live.removeObservers(it) } }
        provider?.unbindAll()
        camera = null
        boundConfig = null
    }

    // ------------------------------------------------------------------ bind

    suspend fun bind(
        owner: LifecycleOwner,
        surface: Preview.SurfaceProvider,
        lens: LensInfo,
        video: Boolean,
        vs: VideoSettings,
        stab: StabMode
    ) {
        val p = provider ?: ProcessCameraProvider.getInstance(appContext).await().also { provider = it }
        val cfg = BoundConfig(lens.cameraId, video, vs, stab)

        // Konfigurasi sama (mis. ultrawide via zoom kamera logis): cukup ubah zoom, tanpa rebind.
        if (camera != null && boundOwner === owner && boundConfig == cfg && p.isBound(preview)) {
            setZoom(lens.zoomRatio)
            return
        }

        zoomLive?.let { live -> boundOwner?.let { live.removeObservers(it) } }
        p.unbindAll()
        analyzer.mirror = lens.facing == Facing.FRONT

        val strict = selector(lens, true)
        val loose = selector(lens, false)
        val info = runCatching { strict.filter(p.availableCameraInfos).firstOrNull() }.getOrNull()
            ?: runCatching { loose.filter(p.availableCameraInfos).firstOrNull() }.getOrNull()
        val caps = info?.let { readVideoCaps(it) } ?: VideoCaps()

        var vsUsed = vs
        val chain = stabChain(stab, caps, video)
        var eff = chain.first()

        val bound: Camera = if (video) {
            // Tangga fallback: stabilisasi DIPERTAHANKAN di setiap resolusi. Bila mode stabilisasi ditolak
            // pada resolusi/fps tertentu, mode lain (mis. OIS) dicoba sebelum fps/resolusi diturunkan.
            var found: Camera? = null
            for ((vsx, ef) in buildLadder(vs, chain, caps)) {
                val cam = tryVideo(p, owner, strict, loose, surface, vsx, ef)
                if (cam != null) { found = cam; vsUsed = vsx; eff = ef; break }
            }
            found ?: throw IllegalStateException("Tidak ada konfigurasi video yang didukung kamera ini")
        } else {
            preview = buildPreview(false)
            preview.setSurfaceProvider(surface)
            try {
                p.bindToLifecycle(owner, strict, preview, imageCapture, imageAnalysis)
            } catch (e: Exception) {
                p.unbindAll()
                try {
                    p.bindToLifecycle(owner, loose, preview, imageCapture, imageAnalysis)
                } catch (e2: Exception) {
                    p.unbindAll()
                    p.bindToLifecycle(owner, loose, preview, imageCapture)
                }
            }
        }
        camera = bound
        boundConfig = BoundConfig(lens.cameraId, video, vsUsed, stab)
        boundOwner = owner

        val live = bound.cameraInfo.zoomState
        zoomLive = live
        live.observe(owner) { z ->
            _state.update { it.copy(zoom = z.zoomRatio, minZoom = z.minZoomRatio, maxZoom = z.maxZoomRatio) }
        }

        val ev = bound.cameraInfo.exposureState
        val evOk = ev.isExposureCompensationSupported
        _state.update {
            it.copy(
                hasFlash = bound.cameraInfo.hasFlashUnit(),
                pro = readPro(bound),
                evIndex = 0,
                evMin = if (evOk) ev.exposureCompensationRange.lower else 0,
                evMax = if (evOk) ev.exposureCompensationRange.upper else 0,
                evStep = if (evOk) ev.exposureCompensationStep.toFloat() else 0f,
                locked = false,
                videoCaps = caps,
                stabEffective = eff
            )
        }
        updateManual { it.copy(aeLock = false) }
        if (torchWanted) bound.cameraControl.enableTorch(true)
        setZoom(lens.zoomRatio)

        // Dipanggil paling akhir: mengubah pengaturan UI memicu bind ulang yang akan langsung lolos (konfigurasi sama).
        if (video && (vsUsed.quality != vs.quality || vsUsed.fps != vs.fps || eff != chain.first())) {
            onNotice(
                "Diminta ${vs.quality.label} ${vs.fps}fps ${chain.first().label}; " +
                    "dipakai ${vsUsed.quality.label} ${vsUsed.fps}fps ${eff.label}"
            )
            onVideoAdjusted(vsUsed)
        }
    }

    private suspend fun tryVideo(
        p: ProcessCameraProvider, owner: LifecycleOwner, strict: CameraSelector, loose: CameraSelector,
        surface: Preview.SurfaceProvider, vs: VideoSettings, ef: StabMode
    ): Camera? {
        for (sel in listOf(strict, loose)) {
            try {
                preview = buildPreview(ef == StabMode.ENHANCED)
                preview.setSurfaceProvider(surface)
                val vc = buildVideo(vs, ef).also { videoCapture = it }
                val cam = p.bindToLifecycle(owner, sel, preview, vc)
                if (awaitOpen(cam, owner)) return cam
                p.unbindAll()
                return null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                p.unbindAll()
            }
        }
        return null
    }

    /** bindToLifecycle bisa "berhasil" lalu sesi gagal dibuat; tunggu status OPEN atau error konfigurasi. */
    private suspend fun awaitOpen(cam: Camera, owner: LifecycleOwner): Boolean =
        withTimeoutOrNull(2500) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val live = cam.cameraInfo.cameraState
                val obs = object : Observer<CameraState> {
                    override fun onChanged(value: CameraState) {
                        val code = value.error?.code
                        if (code == CameraState.ERROR_STREAM_CONFIG || code == CameraState.ERROR_CAMERA_FATAL_ERROR) {
                            live.removeObserver(this); cont.resume(false)
                        } else if (value.type == CameraState.Type.OPEN) {
                            live.removeObserver(this); cont.resume(true)
                        }
                    }
                }
                live.observe(owner, obs)
                cont.invokeOnCancellation { live.removeObserver(obs) }
            }
        } ?: true

    private fun buildLadder(
        vs: VideoSettings, chain: List<StabMode>, caps: VideoCaps
    ): List<Pair<VideoSettings, StabMode>> {
        val out = mutableListOf<Pair<VideoSettings, StabMode>>()
        for (q in QualityChoice.values().filter { it.ordinal >= vs.quality.ordinal }) {
            if (caps.qualities.isNotEmpty() && q !in caps.qualities) continue
            val maxF = if (q == vs.quality) vs.fps else minOf(vs.fps, 30)
            val steps = listOf(60, 30, 24).filter { it <= maxF }.ifEmpty { listOf(vs.fps) }
            for (f in steps) for (st in chain) out += vs.copy(quality = q, fps = f) to st
        }
        return out
    }

    private fun selector(lens: LensInfo, strict: Boolean): CameraSelector {
        val facing = if (lens.facing == Facing.FRONT) CameraSelector.LENS_FACING_FRONT
        else CameraSelector.LENS_FACING_BACK
        val b = CameraSelector.Builder().requireLensFacing(facing)
        if (strict) {
            b.addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == lens.cameraId } }
        }
        return b.build()
    }

    private fun toQuality(q: QualityChoice) = when (q) {
        QualityChoice.UHD -> Quality.UHD
        QualityChoice.FHD -> Quality.FHD
        QualityChoice.HD -> Quality.HD
        QualityChoice.SD -> Quality.SD
    }

    private fun buildVideo(vs: VideoSettings, eff: StabMode): VideoCapture<Recorder> {
        val q = toQuality(vs.quality)
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q)))
            .also { if (vs.bitrateMbps > 0) it.setTargetVideoEncodingBitRate(vs.bitrateMbps * 1_000_000) }
            .build()
        return VideoCapture.Builder(recorder)
            .setTargetFrameRate(Range(vs.fps, vs.fps))
            .setVideoStabilizationEnabled(eff == StabMode.EIS || eff == StabMode.ENHANCED)
            .build()
    }

    private fun readVideoCaps(info: CameraInfo): VideoCaps {
        val vc = Recorder.getVideoCapabilities(info)
        val qualities = vc.getSupportedQualities(DynamicRange.SDR).mapNotNull {
            when (it) {
                Quality.UHD -> QualityChoice.UHD
                Quality.FHD -> QualityChoice.FHD
                Quality.HD -> QualityChoice.HD
                Quality.SD -> QualityChoice.SD
                else -> null
            }
        }
        val ranges = info.supportedFrameRateRanges
        val fps = listOf(24, 30, 60).filter { f -> ranges.any { f in it.lower..it.upper } }
        val oisModes = Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?.toList().orEmpty()
        val map = Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        fun maxFps(vararg dims: Pair<Int, Int>): Int? {
            val m = map ?: return null
            val sizes = m.getOutputSizes(MediaCodec::class.java) ?: return null
            val sz = dims.firstNotNullOfOrNull { (w, h) -> sizes.firstOrNull { it.width == w && it.height == h } }
                ?: return null
            val d = m.getOutputMinFrameDuration(MediaCodec::class.java, sz)
            return if (d > 0) (1e9 / d).roundToInt() else null
        }
        val perQuality = buildMap<QualityChoice, Int> {
            maxFps(3840 to 2160, 4096 to 2160)?.let { put(QualityChoice.UHD, it) }
            maxFps(1920 to 1080)?.let { put(QualityChoice.FHD, it) }
            maxFps(1280 to 720)?.let { put(QualityChoice.HD, it) }
            maxFps(720 to 480, 640 to 480)?.let { put(QualityChoice.SD, it) }
        }
        return VideoCaps(
            qualities = qualities,
            fps = fps,
            maxFps = perQuality,
            ois = CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON in oisModes,
            eis = vc.isStabilizationSupported,
            enhanced = Build.VERSION.SDK_INT >= 33 && info.isPreviewStabilizationSupported
        )
    }

    /**
     * Urutan mode stabilisasi yang boleh dicoba (hanya yang didukung hardware), dari yang diminta
     * lalu cadangan. OFF hanya bila diminta atau perangkat tidak punya stabilisasi sama sekali.
     */
    private fun stabChain(req: StabMode, caps: VideoCaps, video: Boolean): List<StabMode> {
        if (req == StabMode.OFF) return listOf(StabMode.OFF)
        val order = when (req) {
            StabMode.ENHANCED -> listOf(StabMode.ENHANCED, StabMode.EIS, StabMode.OIS)
            StabMode.EIS -> listOf(StabMode.EIS, StabMode.OIS, StabMode.ENHANCED)
            else -> listOf(StabMode.OIS, StabMode.EIS, StabMode.ENHANCED)
        }
        return order.filter {
            when (it) {
                StabMode.ENHANCED -> video && caps.enhanced
                StabMode.EIS -> video && caps.eis
                StabMode.OIS -> caps.ois
                else -> false
            }
        }.ifEmpty { listOf(StabMode.OFF) }
    }

    private fun readPro(cam: Camera): ProCapabilities {
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
        val iso = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val afModes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toList().orEmpty()
        val awb = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toList().orEmpty()
        val scenes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)?.toList().orEmpty()
        val manualSensor = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps
        return ProCapabilities(
            manualSensor = manualSensor && iso != null && exp != null,
            isoMin = iso?.lower ?: 0,
            isoMax = iso?.upper ?: 0,
            expMinNs = exp?.lower ?: 0L,
            expMaxNs = exp?.upper ?: 0L,
            minFocusDiopters = minFocus,
            manualFocus = minFocus > 0f && CaptureRequest.CONTROL_AF_MODE_OFF in afModes,
            awbModes = WhiteBalance.presets.filter { it in awb },
            hdr = CaptureRequest.CONTROL_SCENE_MODE_HDR in scenes
        )
    }

    // ------------------------------------------------------------------ zoom / fokus

    fun setZoom(ratio: Float) {
        val cam = camera ?: return
        val z = cam.cameraInfo.zoomState.value ?: return
        cam.cameraControl.setZoomRatio(ratio.coerceIn(z.minZoomRatio, z.maxZoomRatio))
    }

    fun zoomBy(scale: Float) = setZoom(_state.value.zoom * scale)

    private fun meteringFlags(): Int {
        val m = _state.value.manual
        return (if (!m.afManual) FocusMeteringAction.FLAG_AF else 0) or
            (if (!m.aeManual) FocusMeteringAction.FLAG_AE else 0)
    }

    fun focusAt(factory: MeteringPointFactory, x: Float, y: Float) {
        val cam = camera ?: return
        val flags = meteringFlags()
        if (flags == 0) return
        val action = FocusMeteringAction.Builder(factory.createPoint(x, y), flags)
            .setAutoCancelDuration(4, TimeUnit.SECONDS).build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    fun lockAt(factory: MeteringPointFactory, x: Float, y: Float) {
        val cam = camera ?: return
        val flags = meteringFlags()
        if (flags == 0) return
        val action = FocusMeteringAction.Builder(factory.createPoint(x, y), flags).disableAutoCancel().build()
        _state.update { it.copy(locked = true) }
        cam.cameraControl.startFocusAndMetering(action).addListener({
            if (_state.value.locked) updateManual { m -> m.copy(aeLock = !m.aeManual) }
        }, mainExecutor)
    }

    fun unlock() {
        camera?.cameraControl?.cancelFocusAndMetering()
        updateManual { it.copy(aeLock = false) }
        _state.update { it.copy(locked = false) }
    }

    // ------------------------------------------------------------------ flash / torch / EV

    fun setFlash(mode: Int) { imageCapture.flashMode = mode }

    fun setTorch(on: Boolean) {
        torchWanted = on
        camera?.cameraControl?.enableTorch(on)
    }

    fun setEv(index: Int) {
        val s = _state.value
        val i = index.coerceIn(s.evMin, s.evMax)
        camera?.cameraControl?.setExposureCompensationIndex(i)
        _state.update { it.copy(evIndex = i) }
    }

    // ------------------------------------------------------------------ kontrol manual

    fun setIso(iso: Int) = updateManual { m ->
        val base = if (m.aeManual) m else m.copy(aeManual = true, exposureNs = _state.value.autoExposureNs, aeLock = false)
        base.copy(iso = iso)
    }

    fun setExposure(ns: Long) = updateManual { m ->
        val base = if (m.aeManual) m else m.copy(aeManual = true, iso = _state.value.autoIso, aeLock = false)
        base.copy(exposureNs = ns)
    }

    fun setAutoExposure() = updateManual { it.copy(aeManual = false) }
    fun setAwb(mode: Int) = updateManual { it.copy(awbMode = mode) }
    fun setManualFocus(diopters: Float) = updateManual { it.copy(afManual = true, focusDiopters = diopters) }
    fun setAutoFocus() = updateManual { it.copy(afManual = false) }

    fun resetPro() {
        if (_state.value.locked) unlock()
        updateManual { ManualState(hdr = it.hdr) }
        setEv(0)
    }

    fun setAids(histogram: Boolean, zebra: Boolean, peaking: Boolean) {
        analyzer.histogram = histogram
        analyzer.zebra = zebra
        analyzer.peaking = peaking
        if (!(histogram || zebra || peaking)) _analysis.value = null
    }

    fun setLiveEnabled(on: Boolean) { liveBuffer.enabled = on }

    fun setHdr(on: Boolean) = updateManual { it.copy(hdr = on) }

    private fun updateManual(transform: (ManualState) -> ManualState) {
        val pro = _state.value.pro
        val m = clamp(transform(_state.value.manual), pro)
        _state.update { it.copy(manual = m) }
        val cam = camera ?: return
        runCatching {
            Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(options(m))
        }
    }

    private fun clamp(m: ManualState, pro: ProCapabilities): ManualState {
        var r = m
        if (pro.manualSensor) {
            r = r.copy(
                iso = r.iso.coerceIn(pro.isoMin, pro.isoMax),
                exposureNs = r.exposureNs.coerceIn(pro.expMinNs, minOf(pro.expMaxNs, 1_000_000_000L))
            )
        } else r = r.copy(aeManual = false)
        r = if (pro.manualFocus) r.copy(focusDiopters = r.focusDiopters.coerceIn(0f, pro.minFocusDiopters))
        else r.copy(afManual = false)
        if (r.awbMode !in pro.awbModes) r = r.copy(awbMode = CaptureRequest.CONTROL_AWB_MODE_AUTO)
        if (!pro.hdr || r.aeManual) r = r.copy(hdr = false)
        return r
    }

    private fun options(m: ManualState): CaptureRequestOptions {
        val b = CaptureRequestOptions.Builder()
        val s = _state.value
        if (m.aeManual) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, m.iso)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, m.exposureNs)
        } else if (m.aeLock) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
        }
        if (m.hdr && !m.aeManual) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
            b.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_HDR)
        }
        if (m.awbMode != CaptureRequest.CONTROL_AWB_MODE_AUTO) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, m.awbMode)
        }
        if (m.afManual) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, m.focusDiopters)
        }
        // OIS: hanya disentuh bila hardware memilikinya. EIS/Enhanced mematikan OIS (HAL tidak menjalankan keduanya).
        if (s.videoCaps.ois) {
            b.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (s.stabEffective == StabMode.OIS) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }
        return b.build()
    }

    // ------------------------------------------------------------------ foto

    suspend fun capture(live: Boolean = false): Result<Uri> = suspendCancellableCoroutine { cont ->
        imageCapture.takePicture(
            PhotoSaver.photoOptions(appContext, save, live),
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                    val uri = r.savedUri
                    cont.resume(
                        if (uri != null) Result.success(uri)
                        else Result.failure(IllegalStateException("URI hasil foto kosong"))
                    )
                }

                override fun onError(e: ImageCaptureException) {
                    cont.resume(Result.failure(e))
                }
            }
        )
    }

    /** Foto + (bila Live Photo aktif) klip ~1,5 dtk sebelum & sesudah shutter, disematkan sebagai Motion Photo. */
    suspend fun captureLive(): Result<Uri> {
        val pending = liveBuffer.arm()
        val photo = capture(live = pending != null)
        val uri = photo.getOrNull()
        if (uri == null) { liveBuffer.cancel(); return photo }
        if (pending != null) {
            val clip = withTimeoutOrNull(5000) { pending.await() }
            if (clip != null && clip.frames.size >= 8) {
                val ok = withContext(Dispatchers.Default) { LivePhotoWriter.write(appContext, uri, clip) }
                if (!ok) {
                    markNotLive(uri)
                    onNotice("Live Photo gagal dibuat; foto tetap tersimpan")
                }
            } else {
                liveBuffer.cancel()
                markNotLive(uri)
                onNotice("Live Photo: frame belum cukup, hanya foto yang disimpan")
            }
        }
        return photo
    }

    /** Cabut penanda LIVE pada nama berkas bila klip gagal dibuat. */
    private fun markNotLive(uri: Uri) {
        runCatching {
            val cr = appContext.contentResolver
            val name = cr.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            if (name != null && name.startsWith("SUPERCAM_LIVE_")) {
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name.replaceFirst("SUPERCAM_LIVE_", "SUPERCAM_"))
                }
                cr.update(uri, cv, null, null)
            }
        }
    }

    // ------------------------------------------------------------------ video

    @SuppressLint("MissingPermission")
    fun startRecording(audio: Boolean, onDone: (Result<Uri>) -> Unit) {
        val vc = videoCapture
        if (vc == null || activeRecording != null) {
            onDone(Result.failure(IllegalStateException("Kamera video belum siap")))
            return
        }
        val name = "SUPERCAM_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, PhotoSaver.videoPath(save))
        }
        val out = MediaStoreOutputOptions.Builder(
            appContext.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(cv).build()
        var pending = vc.output.prepareRecording(appContext, out)
        if (audio) pending = pending.withAudioEnabled()
        _rec.value = RecState(recording = true)
        activeRecording = pending.start(mainExecutor) { ev ->
            when (ev) {
                is VideoRecordEvent.Status -> {
                    val st = ev.recordingStats
                    _rec.value = RecState(
                        recording = true,
                        durationMs = TimeUnit.NANOSECONDS.toMillis(st.recordedDurationNanos),
                        bytes = st.numBytesRecorded,
                        audioLevel = st.audioStats.audioAmplitude.toFloat().coerceIn(0f, 1f)
                    )
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    _rec.value = RecState()
                    if (ev.error == VideoRecordEvent.Finalize.ERROR_NONE) {
                        onDone(Result.success(ev.outputResults.outputUri))
                    } else {
                        onDone(Result.failure(IllegalStateException("Perekaman berhenti (kode ${ev.error})")))
                    }
                }
                else -> Unit
            }
        }
    }

    fun stopRecording() { activeRecording?.stop() }
}
