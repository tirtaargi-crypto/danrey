package com.danrey.supercam.ui

import java.util.Locale
import kotlin.math.roundToInt

fun formatShutter(ns: Long): String = when {
    ns > 1_050_000_000L -> String.format(Locale.US, "%.1f s", ns / 1e9)
    ns >= 950_000_000L -> "1 s"
    else -> "1/${(1e9 / ns).roundToInt()}"
}

fun formatEv(index: Int, step: Float): String {
    val v = index * step
    return if (index == 0) "0" else String.format(Locale.US, "%+.1f", v)
}

fun formatFocus(diopters: Float): String =
    if (diopters <= 0.02f) "∞" else String.format(Locale.US, "%.2f m", 1f / diopters)
