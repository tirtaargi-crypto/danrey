package com.danrey.supercam

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.ui.CameraScreen
import com.danrey.supercam.ui.SupercamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SupercamTheme {
                var granted by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                }
                // Kamera wajib; mikrofon opsional (tanpa mikrofon video direkam tanpa suara).
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { granted = it[Manifest.permission.CAMERA] == true }
                val request = { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

                if (granted) {
                    CameraScreen()
                } else {
                    LaunchedEffect(Unit) { request() }
                    Column(
                        Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("SUPERCAM butuh izin kamera (dan mikrofon untuk video).", color = Color.White)
                        Text(
                            "Beri izin",
                            color = Color.White,
                            modifier = Modifier
                                .padding(top = 24.dp)
                                .liquidGlass(RoundedCornerShape(24.dp))
                                .clickable { request() }
                                .padding(horizontal = 28.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
    }
}
