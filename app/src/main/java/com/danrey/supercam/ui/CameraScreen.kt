package com.danrey.supercam.ui

import androidx.activity.compose.BackHandler
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MotionPhotosOff
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danrey.supercam.camera.Facing
import com.danrey.supercam.gallery.GalleryScreen
import com.danrey.supercam.gallery.GalleryViewModel
import com.danrey.supercam.glass.GlassButton
import com.danrey.supercam.glass.GlassStyle
import com.danrey.supercam.glass.LocalGlass
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.settings.SettingsScreen
import com.danrey.supercam.viewmodel.CameraMode
import com.danrey.supercam.viewmodel.CameraViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    vm: CameraViewModel = viewModel(),
    gallery: GalleryViewModel = viewModel()
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val s = ui.settings

    val glass = remember(s.glassIntensity, s.glassTransparency, s.animationSpeed) {
        GlassStyle(s.glassIntensity, s.glassTransparency, s.animationSpeed)
    }
    val buzz: (HapticFeedbackType) -> Unit = { type ->
        if (s.haptics) haptic.performHapticFeedback(type)
    }

    val zoom by remember { vm.engine.state.map { it.zoom }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(1f)
    val hasFlash by remember { vm.engine.state.map { it.hasFlash }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    val locked by remember { vm.engine.state.map { it.locked }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    val recording by remember { vm.engine.rec.map { it.recording }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    val analysis = vm.engine.analysis.collectAsStateWithLifecycle()
    val roll = rememberRollDegrees(ui.grid)
    val shaking = rememberShaking()

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    val isVideo = ui.mode == CameraMode.VIDEO
    val isPhotoPro = ui.mode == CameraMode.PRO
    val showProUi = isVideo || isPhotoPro

    BackHandler(enabled = ui.galleryOpen || ui.settingsOpen) {
        if (ui.galleryOpen) vm.closeGallery() else vm.closeSettings()
    }

    val lens = ui.lens
    LaunchedEffect(lens, isVideo, ui.video, ui.stab, ui.galleryOpen) {
        if (ui.galleryOpen) {
            vm.engine.pause() // galeri terbuka: lepas kamera agar hemat baterai
        } else if (lens != null) {
            try {
                vm.engine.bind(owner, previewView.surfaceProvider, lens, isVideo, ui.video, ui.stab)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.notify("Gagal membuka kamera: ${e.message}")
            }
        }
    }
    LaunchedEffect(isVideo) {
        while (isVideo) { vm.refreshStorage(); delay(5000) }
    }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var tapStamp by remember { mutableLongStateOf(0L) }
    var touchStamp by remember { mutableLongStateOf(0L) }
    val focusScale = remember { Animatable(1.4f) }
    LaunchedEffect(tapStamp) {
        if (focusPoint != null) {
            focusScale.snapTo(1.4f)
            focusScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f * s.animationSpeed))
        }
    }
    LaunchedEffect(tapStamp, touchStamp, locked) {
        if (focusPoint != null && !locked) { delay(2500); focusPoint = null }
    }
    LaunchedEffect(ui.message) {
        if (ui.message != null) { delay(3500); vm.clearMessage() }
    }

    CompositionLocalProvider(LocalGlass provides glass) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                // ---------- Top controls
                Row(
                    Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (hasFlash) {
                        if (isVideo) {
                            GlassButton(onClick = { vm.toggleTorch() }, selected = ui.torch) {
                                GlassIcon(
                                    if (ui.torch) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                    if (ui.torch) "Torch menyala" else "Torch mati"
                                )
                            }
                        } else {
                            val (icon, desc) = when (ui.flash) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn to "Flash menyala"
                                ImageCapture.FLASH_MODE_OFF -> Icons.Filled.FlashOff to "Flash mati"
                                else -> Icons.Filled.FlashAuto to "Flash otomatis"
                            }
                            GlassButton(onClick = { vm.cycleFlash() }) { GlassIcon(icon, desc) }
                        }
                    } else Box(Modifier.size(48.dp))

                    if (!isVideo) {
                        GlassButton(onClick = { vm.toggleLive() }, selected = ui.live) {
                            GlassIcon(
                                if (ui.live) Icons.Filled.MotionPhotosOn else Icons.Filled.MotionPhotosOff,
                                if (ui.live) "Live Photo menyala" else "Live Photo mati"
                            )
                        }
                    } else Box(Modifier.size(48.dp))

                    StatusPill(vm, ui)

                    GlassButton(onClick = { vm.toggleGrid() }, selected = ui.grid) {
                        GlassIcon(if (ui.grid) Icons.Filled.GridOn else Icons.Filled.GridOff, "Grid dan level")
                    }
                }

                // ---------- Preview 4:3
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(4.dp))
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(locked, s.haptics) {
                                detectTapGestures(
                                    onTap = { o ->
                                        if (locked) vm.engine.unlock()
                                        focusPoint = o; tapStamp++
                                        buzz(HapticFeedbackType.TextHandleMove)
                                        vm.engine.focusAt(previewView.meteringPointFactory, o.x, o.y)
                                    },
                                    onLongPress = { o ->
                                        focusPoint = o; tapStamp++
                                        buzz(HapticFeedbackType.LongPress)
                                        vm.engine.lockAt(previewView.meteringPointFactory, o.x, o.y)
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, _, z, _ ->
                                    if (z != 1f) vm.engine.zoomBy(z)
                                }
                            }
                    )

                    if (isPhotoPro && (ui.zebra || ui.peaking)) AidsOverlay(analysis, ui.zebra, ui.peaking)

                    if (ui.grid) {
                        Canvas(Modifier.fillMaxSize()) {
                            val c = Color.White.copy(alpha = 0.35f)
                            for (i in 1..2) {
                                val x = size.width * i / 3f
                                val y = size.height * i / 3f
                                drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                                drawLine(c, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                            }
                        }
                        LevelOverlay(roll)
                    }

                    focusPoint?.let { p ->
                        val half = with(LocalDensity.current) { 38.dp.roundToPx() }
                        Box(
                            Modifier
                                .offset { IntOffset(p.x.roundToInt() - half, p.y.roundToInt() - half) }
                                .size(76.dp)
                                .scale(focusScale.value)
                                .border(1.5.dp, SuperYellow, RoundedCornerShape(10.dp))
                        )
                        EvDragger(
                            vm, onTouch = { touchStamp++ },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)
                        )
                    }

                    // Kiri-atas: alat bantu (Pro) / monitor rekaman (Video)
                    Column(
                        Modifier.align(Alignment.TopStart).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPhotoPro) {
                            AidToggles(vm, ui.histogram, ui.zebra, ui.peaking)
                            if (ui.histogram) HistogramView(analysis)
                        }
                        if (isVideo) RecordingStats(vm, ui)
                    }

                    if (ui.liveBusy) {
                        Text(
                            "LIVE", color = Color.Black, fontSize = 11.sp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(SuperYellow)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }

                    Column(
                        Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (locked) {
                            Text(
                                "AE/AF TERKUNCI", color = Color.Black, fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(SuperYellow)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        ui.burstProgress?.let { (i, n) ->
                            Text(
                                "BURST $i/$n", color = SuperYellow, fontSize = 12.sp,
                                modifier = Modifier.liquidGlass(RoundedCornerShape(50))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        MotionIndicator(shaking)
                    }

                    ui.countdown?.let { n ->
                        Text(
                            "$n", color = Color.White, fontSize = 110.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    // Kiri-bawah: timer & pengaturan
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(onClick = { vm.cycleTimer() }, size = 40.dp, selected = ui.timer > 0) {
                            if (ui.timer == 0) GlassIcon(Icons.Filled.TimerOff, "Timer mati")
                            else Text("${ui.timer}s", color = SuperYellow, fontSize = 12.sp)
                        }
                        GlassButton(onClick = { vm.openSettings() }, size = 40.dp) {
                            GlassIcon(Icons.Filled.Settings, "Pengaturan")
                        }
                    }

                    // Panel + zoom + pemilih lensa
                    Column(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showProUi) ui.panel?.let { ProPanel(vm, it) }
                        if (isVideo && ui.videoPanel && !recording) VideoPanel(vm, ui)
                        if (lens != null && abs(zoom - lens.zoomRatio) > 0.05f) {
                            Text(
                                text = String.format(java.util.Locale.US, "%.1fx", zoom),
                                color = SuperYellow,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .liquidGlass(RoundedCornerShape(50))
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        val choices = ui.capabilities?.lensesFor(lens?.facing ?: Facing.BACK).orEmpty()
                        if (choices.size > 1) {
                            Row(
                                Modifier.liquidGlass(RoundedCornerShape(50)).padding(5.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                choices.forEach { l ->
                                    val sel = l == lens
                                    GlassButton(
                                        onClick = { vm.selectLens(l) },
                                        size = if (sel) 46.dp else 38.dp,
                                        selected = sel
                                    ) {
                                        Text(
                                            text = if (sel) "${l.label}x" else l.label,
                                            color = if (sel) SuperYellow else Color.White,
                                            fontSize = if (sel) 14.sp else 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ui.message?.let {
                        Text(
                            it,
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                                .liquidGlass(RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                // ---------- Bottom controls
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    if (showProUi) ProChips(vm, ui.panel)

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val thumb = ui.thumb
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                .clickable {
                                    gallery.refresh()
                                    vm.openGallery()
                                }
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Buka galeri",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        ShutterButton(
                            ui.mode, recording,
                            onClick = { buzz(HapticFeedbackType.LongPress); vm.onShutter() },
                            onLongPress = { buzz(HapticFeedbackType.LongPress); vm.burst() }
                        )

                        val canSwitch = (ui.capabilities?.hasFront == true) && (ui.capabilities?.hasBack == true)
                        if (canSwitch) {
                            GlassButton(onClick = { vm.switchFacing() }, size = 56.dp) {
                                GlassIcon(Icons.Filled.FlipCameraAndroid, "Ganti kamera")
                            }
                        } else Box(Modifier.size(56.dp))
                    }

                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ModeSelector(ui.mode, enabled = !recording) { vm.setMode(it) }
                    }
                }
            }

            if (ui.settingsOpen) SettingsScreen(vm, ui)
            if (ui.galleryOpen) GalleryScreen(gallery) { vm.closeGallery() }
        }
    }
}

@Composable
private fun MotionIndicator(shaking: State<Boolean>) {
    if (shaking.value) {
        Text(
            "Goyang", color = Color.White, fontSize = 11.sp,
            modifier = Modifier.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun GlassIcon(icon: ImageVector, desc: String) {
    Icon(icon, contentDescription = desc, tint = Color.White, modifier = Modifier.size(24.dp))
}
