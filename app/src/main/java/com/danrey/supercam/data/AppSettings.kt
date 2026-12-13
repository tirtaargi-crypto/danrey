package com.danrey.supercam.data

import com.danrey.supercam.video.StabMode
import com.danrey.supercam.video.VideoSettings

data class AppSettings(
    // Antarmuka
    val glassIntensity: Float = 0.5f,
    val glassTransparency: Float = 0.5f,
    val animationSpeed: Float = 1f,
    val haptics: Boolean = true,
    val shutterSound: Boolean = true,
    val gridDefault: Boolean = false,
    // Kamera
    val liveDefault: Boolean = false,
    val hdr: Boolean = false,
    val burstCount: Int = 8,
    val timerSeconds: Int = 0,
    val video: VideoSettings = VideoSettings(),
    val stab: StabMode = StabMode.ENHANCED,
    // Penyimpanan
    val saveToDcim: Boolean = false,
    val organizeByDate: Boolean = false,
    // Galeri
    val favorites: Set<String> = emptySet()
)
