package com.danrey.supercam.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SuperYellow = Color(0xFFFFD60A)

@Composable
fun SupercamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SuperYellow,
            background = Color.Black,
            surface = Color.Black
        ),
        content = content
    )
}
