package com.danrey.supercam.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danrey.supercam.data.SettingsKeys
import com.danrey.supercam.gallery.fmtBytes
import com.danrey.supercam.glass.GlassButton
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.ui.SuperYellow
import com.danrey.supercam.viewmodel.CameraViewModel
import com.danrey.supercam.viewmodel.UiState
import java.util.Locale

@Composable
fun SettingsScreen(vm: CameraViewModel, ui: UiState) {
    val s = ui.settings
    val eng by vm.engine.state.collectAsStateWithLifecycle()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { vm.closeSettings() }
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.systemBars)
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.82f)
                .padding(bottom = 8.dp)
                .liquidGlass(RoundedCornerShape(28.dp))
                .clickable(enabled = false) {}
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Pengaturan", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                GlassButton(onClick = { vm.closeSettings() }, size = 40.dp) {
                    Icon(Icons.Filled.Close, "Tutup", tint = Color.White)
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Section("Kamera")
                Toggle("Live Photo", ui.live, true) { vm.toggleLive() }
                Toggle(
                    if (eng.pro.hdr) "HDR (mode scene HDR perangkat)" else "HDR (tidak didukung lensa ini)",
                    s.hdr, eng.pro.hdr
                ) { vm.pref(SettingsKeys.HDR, it) }
                Choice("Timer", listOf("Mati" to 0, "3 dtk" to 3, "10 dtk" to 10), ui.timer) { vm.setTimer(it) }
                Choice("Burst (tahan shutter)", listOf("5" to 5, "10" to 10, "20" to 20), s.burstCount) {
                    vm.pref(SettingsKeys.BURST, it)
                }
                Toggle("Grid & level", ui.grid, true) { vm.toggleGrid() }

                Section("Antarmuka")
                SliderRow("Intensitas Liquid Glass", s.glassIntensity, 0f..1f) { vm.pref(SettingsKeys.GLASS_INTENSITY, it) }
                SliderRow("Transparansi kaca", s.glassTransparency, 0f..1f) { vm.pref(SettingsKeys.GLASS_TRANSPARENCY, it) }
                SliderRow("Kecepatan animasi", s.animationSpeed, 0.5f..2f) { vm.pref(SettingsKeys.ANIM_SPEED, it) }
                Toggle("Getaran haptik", s.haptics, true) { vm.pref(SettingsKeys.HAPTICS, it) }
                Toggle("Suara shutter", s.shutterSound, true) { vm.pref(SettingsKeys.SHUTTER_SOUND, it) }

                Section("Penyimpanan")
                Choice("Lokasi simpan", listOf("Pictures/Movies" to 0, "DCIM" to 1), if (s.saveToDcim) 1 else 0) {
                    vm.pref(SettingsKeys.SAVE_DCIM, it == 1)
                }
                Toggle("Folder per tanggal", s.organizeByDate, true) { vm.pref(SettingsKeys.BY_DATE, it) }
                val used = (ui.storageTotalBytes - ui.storageFreeBytes).coerceAtLeast(0L)
                Text(
                    "Terpakai ${fmtBytes(used)} dari ${fmtBytes(ui.storageTotalBytes)} · sisa ${fmtBytes(ui.storageFreeBytes)}",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp
                )
                Text(
                    "Format gambar: JPEG kualitas maksimum (RAW/DNG belum tersedia).",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp
                )

                Section("Tentang")
                Text("SUPERCAM · DanRey · Capture Beyond Limits", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title.uppercase(Locale.getDefault()), color = SuperYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Toggle(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked && enabled,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = SuperYellow,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.25f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun Choice(title: String, options: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color.White, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (label, value) ->
                val sel = value == selected
                Text(
                    label,
                    color = if (sel) SuperYellow else Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = if (sel) 0.25f else 0.10f))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

/** Nilai disimpan saat jari dilepas (bukan tiap frame), agar DataStore tidak ditulis berlebihan. */
@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, onCommit: (Float) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = Color.White, fontSize = 14.sp)
            Text(String.format(Locale.US, "%.2f", local), color = SuperYellow, fontSize = 13.sp)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onCommit(local) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = SuperYellow,
                activeTrackColor = SuperYellow,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            )
        )
    }
}
