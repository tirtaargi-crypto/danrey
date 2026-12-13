package com.danrey.supercam.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.video.StabMode
import com.danrey.supercam.viewmodel.CameraMode
import com.danrey.supercam.viewmodel.CameraViewModel
import com.danrey.supercam.viewmodel.UiState
import java.util.Locale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import com.danrey.supercam.glass.LocalGlass
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

val RecRed = Color(0xFFFF3B30)

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", b / (1024.0 * 1024 * 1024))
    else -> String.format(Locale.US, "%d MB", b / (1024 * 1024))
}

/** Pil status tengah: nama lensa (foto), konfigurasi video (tap = pengaturan), atau timer rekaman. */
@Composable
fun StatusPill(vm: CameraViewModel, ui: UiState) {
    val rec by vm.engine.rec.collectAsStateWithLifecycle()
    val stab by remember { vm.engine.state.map { it.stabEffective }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(StabMode.OFF)

    when {
        rec.recording -> Text(
            "● ${formatDuration(rec.durationMs)}", color = RecRed, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp)
        )
        ui.mode == CameraMode.VIDEO -> Text(
            "${ui.video.quality.label} · ${ui.video.fps} · ${stab.label}",
            color = if (ui.videoPanel) SuperYellow else Color.White, fontSize = 13.sp,
            modifier = Modifier
                .liquidGlass(RoundedCornerShape(50), if (ui.videoPanel) 0.3f else 0.16f)
                .clickable { vm.toggleVideoPanel() }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        else -> ui.lens?.let {
            Text(
                it.type.displayName, color = Color.White, fontSize = 13.sp,
                modifier = Modifier.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** Monitor rekaman: level audio, ukuran file, sisa penyimpanan. */
@Composable
fun RecordingStats(vm: CameraViewModel, ui: UiState) {
    val rec by vm.engine.rec.collectAsStateWithLifecycle()
    val bitrate = (if (ui.video.bitrateMbps > 0) ui.video.bitrateMbps else when (ui.video.quality) {
        com.danrey.supercam.video.QualityChoice.UHD -> 40
        com.danrey.supercam.video.QualityChoice.FHD -> 14
        com.danrey.supercam.video.QualityChoice.HD -> 8
        com.danrey.supercam.video.QualityChoice.SD -> 3
    }) * 125_000L // byte/dtk
    val minutes = if (ui.storageFreeBytes > 0) ui.storageFreeBytes / bitrate / 60 else 0
    Column(
        Modifier.liquidGlass(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (ui.video.audio) {
            Canvas(Modifier.size(96.dp, 6.dp)) {
                drawRect(Color.White.copy(alpha = 0.25f))
                drawRect(
                    if (rec.audioLevel > 0.9f) RecRed else Color(0xFF30D158),
                    size = androidx.compose.ui.geometry.Size(size.width * rec.audioLevel, size.height)
                )
            }
        }
        Text(
            if (rec.recording) formatBytes(rec.bytes) else "Siap merekam",
            color = Color.White, fontSize = 11.sp
        )
        Text(
            "Sisa ${formatBytes(ui.storageFreeBytes)} · ~${minutes} mnt",
            color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp
        )
    }
}

@Composable
private fun OptionRow(title: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun Opt(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) SuperYellow else Color.White,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (selected) 0.25f else 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    )
}

/** Panel pengaturan video. Hanya opsi yang didukung kamera aktif yang ditampilkan. */
@Composable
fun VideoPanel(vm: CameraViewModel, ui: UiState) {
    val eng by vm.engine.state.collectAsStateWithLifecycle()
    val caps = eng.videoCaps
    Column(
        Modifier
            .fillMaxWidth(0.94f)
            .liquidGlass(RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OptionRow("Resolusi") {
            caps.qualities.forEach { q -> Opt(q.label, ui.video.quality == q) { vm.setVideoQuality(q) } }
        }
        OptionRow("Frame rate") {
            listOf(24, 30, 60).forEach { f ->
                val max = caps.maxFps[ui.video.quality]
                val verified = if (max != null) f <= max && f in caps.fps else f in caps.fps
                Opt(if (verified) "$f" else "$f*", ui.video.fps == f) { vm.setVideoFps(f) }
            }
        }
        OptionRow("Stabilisasi") {
            Opt(StabMode.OFF.label, eng.stabEffective == StabMode.OFF) { vm.setStab(StabMode.OFF) }
            if (caps.ois) Opt(StabMode.OIS.label, eng.stabEffective == StabMode.OIS) { vm.setStab(StabMode.OIS) }
            if (caps.eis) Opt(StabMode.EIS.label, eng.stabEffective == StabMode.EIS) { vm.setStab(StabMode.EIS) }
            if (caps.enhanced) Opt(StabMode.ENHANCED.label, eng.stabEffective == StabMode.ENHANCED) { vm.setStab(StabMode.ENHANCED) }
        }
        OptionRow("Bitrate") {
            Opt("Auto", ui.video.bitrateMbps == 0) { vm.setVideoBitrate(0) }
            listOf(8, 16, 32, 64).forEach { b -> Opt("$b", ui.video.bitrateMbps == b) { vm.setVideoBitrate(b) } }
        }
        OptionRow("Audio") {
            Opt("Nyala", ui.video.audio) { vm.setVideoAudio(true) }
            Opt("Mati", !ui.video.audio) { vm.setVideoAudio(false) }
        }
        Text(
            buildString {
                append("* belum terverifikasi: tetap dicoba, turun otomatis bila gagal. ")
                if (!caps.ois && !caps.eis && !caps.enhanced) append("Perangkat ini tidak melaporkan stabilisasi apa pun.")
                else append("Stabilisasi dipertahankan di semua resolusi; bila satu mode ditolak, mode lain dicoba dulu sebelum resolusi/fps diturunkan.")
            },
            color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp
        )
    }
}

@Composable
fun ShutterButton(mode: CameraMode, recording: Boolean, onClick: () -> Unit, onLongPress: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongPress)
    val speed = LocalGlass.current.animSpeed
    val s by animateFloatAsState(
        if (pressed) 0.88f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f * speed), label = "shutter"
    )
    val video = mode == CameraMode.VIDEO
    val inner by animateFloatAsState(if (recording) 0.5f else 1f, spring(0.6f, 400f * speed), label = "inner")
    Box(
        Modifier
            .size(84.dp)
            .graphicsLayer { scaleX = s; scaleY = s }
            .border(4.dp, Color.White, CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { click() },
                    onLongPress = { long() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size((68 * inner).dp)
                .clip(if (recording) RoundedCornerShape(10.dp) else CircleShape)
                .background(if (video) RecRed else Color.White)
        )
    }
}
