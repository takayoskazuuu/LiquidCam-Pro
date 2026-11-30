package com.example.liquidcam.ui

import android.content.Intent
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.liquidcam.camera.CameraEngine
import com.example.liquidcam.ui.theme.liquidGlass

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraEngine = remember { CameraEngine(context) }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var currentMode by remember { mutableStateOf("FOTO") }
    var isLivePhotoOn by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }
    var targetZoom by remember { mutableFloatStateOf(1.0f) }

    val smoothZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 350f),
        label = "smoothZoom"
    )

    LaunchedEffect(smoothZoom) {
        cameraEngine.setSmoothZoom(smoothZoom)
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(lensFacing, isLivePhotoOn, currentMode) {
        cameraEngine.startCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = lensFacing,
            isLivePhotoEnabled = (currentMode == "FOTO" && isLivePhotoOn),
            isVideoMode = (currentMode == "VIDEO")
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoomChange, _ ->
                    targetZoom = (targetZoom * zoomChange).coerceIn(1.0f, 8.0f)
                }
            }
    ) {
        // Viewfinder Kamera Fullscreen
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Kapsul Top Bar Liquid Glass
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp)
                .liquidGlass(cornerRadius = 50.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                modifier = Modifier.clickable {
                    if (!isRecording) isLivePhotoOn = !isLivePhotoOn
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.MotionPhotosOn,
                    contentDescription = "Live Photo",
                    tint = if (isLivePhotoOn && currentMode == "FOTO") Color(0xFFFFD60A) else Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isLivePhotoOn && currentMode == "FOTO") "LIVE" else "OFF",
                    color = if (isLivePhotoOn && currentMode == "FOTO") Color(0xFFFFD60A) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = if (currentMode == "VIDEO") "2K • 120FPS" else "HD • HDR",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )

            Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Stabilizer",
                tint = Color(0xFF32D74B),
                modifier = Modifier.size(18.dp)
            )
        }

        // Kontrol Bawah Liquid Glass
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pill Zoom Cepat (1x, 2x, 3x, 5x)
            Row(
                modifier = Modifier
                    .liquidGlass(cornerRadius = 50.dp, alpha = 0.22f)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1.0f, 2.0f, 3.0f, 5.0f).forEach { zoomLevel ->
                    val isSelected = kotlin.math.abs(targetZoom - zoomLevel) < 0.3f
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) Color.Black.copy(alpha = 0.55f)
                                else Color.Transparent
                            )
                            .clickable { targetZoom = zoomLevel },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isSelected) String.format("%.1fx", targetZoom)
                            else "${zoomLevel.toInt()}x",
                            color = if (isSelected) Color(0xFFFFD60A) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Panel Kontrol Utama
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .liquidGlass(cornerRadius = 32.dp, alpha = 0.18f)
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Pemilih Mode VIDEO / FOTO
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("VIDEO", "FOTO").forEach { mode ->
                        val active = currentMode == mode
                        Text(
                            text = mode,
                            color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.clickable {
                                if (!isRecording) currentMode = mode
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Baris Galeri, Shutter, & Putar Kamera
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tombol Buka Galeri HP
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.15f))
                            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                                context.startActivity(intent)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Galeri",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Tombol Shutter Ikonik
                    val shutterScale by animateFloatAsState(
                        targetValue = if (isRecording) 0.85f else 1.0f,
                        label = "shutter"
                    )
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .scale(shutterScale)
                            .clip(CircleShape)
                            .background(
                                if (currentMode == "VIDEO") Color(0xFFFF3B30)
                                else Color.White
                            )
                            .clickable {
                                if (currentMode == "FOTO") {
                                    cameraEngine.takePhotoWithGrading(isLivePhotoOn) {}
                                } else {
                                    cameraEngine.toggleVideoRecording { recording ->
                                        isRecording = recording
                                    }
                                }
                            }
                    )

                    // Tombol Putar Kamera
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.15f))
                            .clickable {
                                if (!isRecording) {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                                        CameraSelector.LENS_FACING_FRONT
                                    else CameraSelector.LENS_FACING_BACK
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlipCameraIos,
                            contentDescription = "Flip",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
