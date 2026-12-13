package com.danrey.supercam.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Parameter material kaca; dikendalikan dari Pengaturan dan dibagikan lewat CompositionLocal. */
data class GlassStyle(
    val intensity: Float = 0.5f,     // 0..1: kekuatan tint, highlight tepi & spekular
    val transparency: Float = 0.5f,  // 0..1: 0 = gelap pekat, 1 = paling bening
    val animSpeed: Float = 1f        // pengali kekakuan spring
)

val LocalGlass = staticCompositionLocalOf { GlassStyle() }

/**
 * Liquid Glass ringan: lapisan gelap tipis (keterbacaan) + gradien tint + highlight spekular +
 * highlight tepi. Tidak ada blur latar real-time di atas preview kamera (SurfaceView tidak bisa
 * di-blur dari Compose tanpa biaya GPU besar dan menurunkan ketajaman).
 */
fun Modifier.liquidGlass(shape: Shape, tint: Float = 0.16f): Modifier = composed {
    val g = LocalGlass.current
    val dark = 0.52f - 0.38f * g.transparency
    val fill = tint * (0.5f + g.intensity)
    val edge = 0.25f + 0.5f * g.intensity
    val top = (fill + 0.08f).coerceAtMost(0.6f)
    val spec = 0.22f * g.intensity
    this
        .clip(shape)
        .background(Color.Black.copy(alpha = dark))
        .background(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = top), Color.White.copy(alpha = fill * 0.5f)))
        )
        .drawBehind {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = spec), Color.Transparent),
                    center = Offset(size.width * 0.15f, 0f),
                    radius = size.maxDimension * 0.9f
                )
            )
        }
        .border(
            BorderStroke(
                0.8.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = edge), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = edge * 0.5f))
                )
            ),
            shape
        )
}

@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    selected: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val speed = LocalGlass.current.animSpeed
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 400f * speed),
        label = "glassPress"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .liquidGlass(CircleShape, if (selected) 0.28f else 0.16f)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
