package com.danrey.supercam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danrey.supercam.camera.ProParam
import com.danrey.supercam.camera.WhiteBalance
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.viewmodel.CameraMode
import com.danrey.supercam.viewmodel.CameraViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ModeSelector(mode: CameraMode, enabled: Boolean = true, onSelect: (CameraMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        CameraMode.values().forEach { m ->
            Text(
                text = m.label,
                color = if (m == mode) SuperYellow else Color.White.copy(alpha = if (enabled) 0.7f else 0.3f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onSelect(m) }.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
fun AidToggles(vm: CameraViewModel, hist: Boolean, zebra: Boolean, peaking: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AidChip("HIST", hist) { vm.toggleHistogram() }
        AidChip("ZEBRA", zebra) { vm.toggleZebra() }
        AidChip("PEAK", peaking) { vm.togglePeaking() }
    }
}

@Composable
private fun AidChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (on) SuperYellow else Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .liquidGlass(RoundedCornerShape(50), if (on) 0.28f else 0.14f)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

/** Baris chip nilai: EV / ISO / SS / WB / MF. Kuning = manual, redup = tidak didukung perangkat. */
@Composable
fun ProChips(vm: CameraViewModel, selected: ProParam?) {
    val eng by vm.engine.state.collectAsStateWithLifecycle()
    val pro = eng.pro
    val m = eng.manual
    val evOk = eng.evMax > eng.evMin
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Chip(
            "EV ${formatEv(eng.evIndex, eng.evStep)}", Modifier.weight(1f),
            selected == ProParam.EV, manual = eng.evIndex != 0, enabled = evOk && !m.aeManual
        ) {
            if (!evOk) vm.notify("Kompensasi eksposur tidak didukung perangkat ini")
            else if (m.aeManual) vm.notify("EV tidak berlaku saat ISO/shutter manual")
            else vm.selectPanel(ProParam.EV)
        }
        Chip(
            "ISO ${if (m.aeManual) m.iso else eng.autoIso}", Modifier.weight(1f),
            selected == ProParam.ISO, manual = m.aeManual, enabled = pro.manualSensor
        ) {
            if (!pro.manualSensor) vm.notify("ISO manual tidak didukung perangkat ini") else vm.selectPanel(ProParam.ISO)
        }
        Chip(
            formatShutter(if (m.aeManual) m.exposureNs else eng.autoExposureNs), Modifier.weight(1f),
            selected == ProParam.SS, manual = m.aeManual, enabled = pro.manualSensor
        ) {
            if (!pro.manualSensor) vm.notify("Shutter manual tidak didukung perangkat ini") else vm.selectPanel(ProParam.SS)
        }
        Chip(
            "WB ${WhiteBalance.label(m.awbMode)}", Modifier.weight(1f),
            selected == ProParam.WB, manual = m.awbMode != WhiteBalance.presets.first(), enabled = pro.wbAvailable
        ) {
            if (!pro.wbAvailable) vm.notify("White balance manual tidak didukung perangkat ini") else vm.selectPanel(ProParam.WB)
        }
        Chip(
            if (m.afManual) formatFocus(m.focusDiopters) else "AF", Modifier.weight(1f),
            selected == ProParam.MF, manual = m.afManual, enabled = pro.manualFocus
        ) {
            if (!pro.manualFocus) vm.notify("Fokus manual tidak didukung lensa ini") else vm.selectPanel(ProParam.MF)
        }
    }
}

@Composable
private fun Chip(
    text: String, modifier: Modifier, active: Boolean, manual: Boolean, enabled: Boolean, onClick: () -> Unit
) {
    Box(
        modifier
            .height(36.dp)
            .liquidGlass(RoundedCornerShape(50), if (active) 0.30f else 0.14f)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                manual -> SuperYellow
                else -> Color.White
            },
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PanelHeader(title: String, value: String, action: String, actionActive: Boolean, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        Spacer(Modifier.width(10.dp))
        Text(value, color = SuperYellow, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(
            action,
            color = if (actionActive) SuperYellow else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = if (actionActive) 0.10f else 0.22f))
                .clickable(enabled = !actionActive, onClick = onAction)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun YellowSlider(
    value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, enabled: Boolean = true,
    onChange: (Float) -> Unit
) {
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = onChange,
        valueRange = range,
        steps = steps.coerceAtLeast(0),
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = SuperYellow,
            activeTrackColor = SuperYellow,
            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent
        )
    )
}

@Composable
fun ProPanel(vm: CameraViewModel, param: ProParam) {
    val eng by vm.engine.state.collectAsStateWithLifecycle()
    val pro = eng.pro
    val m = eng.manual
    Column(
        Modifier
            .fillMaxWidth(0.94f)
            .liquidGlass(RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        when (param) {
            ProParam.EV -> {
                PanelHeader("Eksposur", formatEv(eng.evIndex, eng.evStep) + " EV", "RESET", eng.evIndex == 0) { vm.engine.setEv(0) }
                YellowSlider(
                    eng.evIndex.toFloat(), eng.evMin.toFloat()..eng.evMax.toFloat(),
                    eng.evMax - eng.evMin - 1, enabled = !m.aeManual
                ) { vm.engine.setEv(it.roundToInt()) }
            }
            ProParam.ISO -> {
                val list = pro.isoList
                val cur = if (m.aeManual) m.iso else eng.autoIso
                PanelHeader("ISO", cur.toString(), "AUTO", !m.aeManual) { vm.engine.setAutoExposure() }
                if (list.size >= 2) {
                    val idx = list.indices.minByOrNull { abs(list[it] - cur) } ?: 0
                    YellowSlider(idx.toFloat(), 0f..(list.size - 1).toFloat(), list.size - 2) {
                        vm.engine.setIso(list[it.roundToInt().coerceIn(0, list.size - 1)])
                    }
                }
            }
            ProParam.SS -> {
                val list = pro.shutterList
                val cur = if (m.aeManual) m.exposureNs else eng.autoExposureNs
                PanelHeader("Shutter", formatShutter(cur), "AUTO", !m.aeManual) { vm.engine.setAutoExposure() }
                if (list.size >= 2) {
                    val idx = list.indices.minByOrNull { abs(list[it] - cur) } ?: 0
                    YellowSlider(idx.toFloat(), 0f..(list.size - 1).toFloat(), list.size - 2) {
                        vm.engine.setExposure(list[it.roundToInt().coerceIn(0, list.size - 1)])
                    }
                }
            }
            ProParam.WB -> {
                PanelHeader("White balance", WhiteBalance.label(m.awbMode), "AUTO", m.awbMode == WhiteBalance.presets.first()) {
                    vm.engine.setAwb(WhiteBalance.presets.first())
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pro.awbModes.forEach { mode ->
                        val sel = m.awbMode == mode
                        Text(
                            WhiteBalance.label(mode),
                            color = if (sel) SuperYellow else Color.White,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = if (sel) 0.25f else 0.10f))
                                .clickable { vm.engine.setAwb(mode) }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
            ProParam.MF -> {
                PanelHeader("Fokus", if (m.afManual) formatFocus(m.focusDiopters) else "AF", "AUTO", !m.afManual) {
                    vm.engine.setAutoFocus()
                }
                // kiri = jauh (∞), kanan = terdekat
                YellowSlider(
                    if (pro.minFocusDiopters > 0) m.focusDiopters / pro.minFocusDiopters else 0f, 0f..1f, 0
                ) { vm.manualFocus(it * pro.minFocusDiopters) }
            }
        }
    }
}

/** Penggeser EV vertikal yang muncul setelah tap-to-focus (seperti kamera iPhone). */
@Composable
fun EvDragger(vm: CameraViewModel, onTouch: () -> Unit, modifier: Modifier = Modifier) {
    val eng by vm.engine.state.collectAsStateWithLifecycle()
    if (eng.evMax <= eng.evMin || eng.manual.aeManual) return
    val range = eng.evMax - eng.evMin
    val frac = (eng.evIndex - eng.evMin).toFloat() / range
    val trackH = 160
    val thumb = 24
    Box(
        modifier
            .width(34.dp)
            .height(trackH.dp)
            .liquidGlass(RoundedCornerShape(17.dp), 0.12f)
            .pointerInput(eng.evMin, range) {
                detectVerticalDragGestures(onDragStart = { onTouch() }) { change, _ ->
                    change.consume()
                    val f = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                    vm.engine.setEv(eng.evMin + (f * range).roundToInt())
                    onTouch()
                }
            }
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (4 + (1f - frac) * (trackH - thumb - 8)).dp)
                .size(thumb.dp)
                .clip(CircleShape)
                .background(SuperYellow)
        )
    }
}
