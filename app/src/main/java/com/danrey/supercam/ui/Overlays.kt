package com.danrey.supercam.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.danrey.supercam.camera.AnalysisResult
import com.danrey.supercam.camera.FrameAnalyzer
import com.danrey.supercam.glass.liquidGlass
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Semua overlay membaca State DI DALAM draw scope, jadi update 10-15 Hz hanya
 * menggambar ulang kanvas, tidak merekomposisi layar.
 */
@Composable
fun AidsOverlay(analysis: State<AnalysisResult?>, zebra: Boolean, peaking: Boolean, modifier: Modifier = Modifier) {
    val zPaint = remember {
        Paint().apply {
            color = Color.White.copy(alpha = 0.8f); strokeWidth = 1f
            strokeCap = StrokeCap.Square; style = PaintingStyle.Stroke; isAntiAlias = false
        }
    }
    val pPaint = remember {
        Paint().apply {
            color = Color(0xFFFF2D55); strokeWidth = 1f
            strokeCap = StrokeCap.Square; style = PaintingStyle.Stroke; isAntiAlias = false
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val r = analysis.value ?: return@Canvas
        val s = size.width / FrameAnalyzer.GW
        scale(s, s, Offset.Zero) {
            drawIntoCanvas { c ->
                if (zebra && r.zebra.isNotEmpty()) c.drawRawPoints(PointMode.Points, r.zebra, zPaint)
                if (peaking && r.peaking.isNotEmpty()) c.drawRawPoints(PointMode.Points, r.peaking, pPaint)
            }
        }
    }
}

@Composable
fun HistogramView(analysis: State<AnalysisResult?>) {
    Canvas(
        Modifier
            .size(112.dp, 54.dp)
            .liquidGlass(RoundedCornerShape(12.dp))
            .padding(6.dp)
    ) {
        val h = analysis.value?.histogram ?: return@Canvas
        val bw = size.width / h.size
        for (i in h.indices) {
            val bh = (h[i] * size.height).coerceAtLeast(1f)
            drawRect(
                Color.White.copy(alpha = 0.85f),
                topLeft = Offset(i * bw, size.height - bh),
                size = Size(bw * 0.8f, bh)
            )
        }
    }
}

/** Garis horizon: kuning saat rata (|roll| < 1°). Hanya tampil saat ponsel relatif tegak. */
@Composable
fun LevelOverlay(roll: State<Float?>) {
    Canvas(Modifier.fillMaxSize()) {
        val r = roll.value ?: return@Canvas
        val level = abs(r) < 1f
        val color = if (level) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.85f)
        val half = 56.dp.toPx()
        val c = center
        // tanda tetap di kiri/kanan
        drawLine(Color.White.copy(alpha = 0.5f), Offset(c.x - half * 1.8f, c.y), Offset(c.x - half * 1.4f, c.y), 2.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.5f), Offset(c.x + half * 1.4f, c.y), Offset(c.x + half * 1.8f, c.y), 2.dp.toPx())
        rotate(-r, c) {
            drawLine(color, Offset(c.x - half, c.y), Offset(c.x + half, c.y), 2.dp.toPx())
        }
    }
}

/** Sudut roll dari akselerometer (derajat, + = miring searah jarum jam). null bila ponsel mendatar. */
@Composable
fun rememberRollDegrees(enabled: Boolean): State<Float?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(enabled) {
        if (!enabled) {
            state.value = null
            return@DisposableEffect onDispose { }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var smooth = 0f
        var init = false
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
                if (abs(z) > 7f || y < 0.5f) { state.value = null; init = false; return }
                val roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                smooth = if (init) smooth + 0.15f * (roll - smooth) else roll
                init = true
                state.value = smooth
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return state
}

/** Indikator gerakan dari giroskop: true bila ponsel sedang bergoyang (histeresis 0,5 / 0,3 rad/dtk). */
@Composable
fun rememberShaking(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        var smooth = 0f
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val mag = kotlin.math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                smooth += 0.2f * (mag - smooth)
                val now = state.value
                if (!now && smooth > 0.5f) state.value = true
                else if (now && smooth < 0.3f) state.value = false
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return state
}
