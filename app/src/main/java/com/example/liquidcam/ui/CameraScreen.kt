package com.example.liquidcam.ui

import android.content.Intent
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.liquidcam.camera.CameraEngine
import com.example.liquidcam.ui.theme.liquidGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraEngine = remember { CameraEngine(context) }
    val coroutineScope = rememberCoroutineScope()

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var currentMode by remember { mutableStateOf("FOTO") } // FOTO | VIDEO
    var isLivePhotoOn by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }

    // Zoom Super Smooth (0.6x sampai 10x)
    var targetZoom by remember { mutableFloatStateOf(1.0f) }
    val smoothZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.95f, stiffness = 220f),
        label = "ultraSmoothZoom"
    )

    // Pengaturan iPhone Style
    var aspectRatioMode by remember { mutableStateOf("3:4") } // 1:1 | 3:4 | 9:16 | FULL
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var timerSeconds by remember { mutableIntStateOf(0) } // 0 | 3 | 10
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var exposureValue by remember { mutableIntStateOf(0) } // -4 s/d +4
    var selectedFilter by remember { mutableStateOf("ASLI") }

    // Resolusi & FPS Video
    var videoRes by remember { mutableStateOf("2K") }     // HD | 2K
    var videoFps by remember { mutableIntStateOf(60) }      // 30 | 60 | 120

    // Kontrol Panel Liquid Glass Sheet
    var showControlSheet by remember { mutableStateOf(false) }
    var activeSubControl by remember { mutableStateOf("NONE") } // NONE | ASPEK | TIMER | EKSPOSUR | FILTER

    LaunchedEffect(smoothZoom) {
        cameraEngine.setSmoothZoom(smoothZoom)
    }

    LaunchedEffect(exposureValue) {
        cameraEngine.setExposure(exposureValue)
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(lensFacing, isLivePhotoOn, currentMode, videoRes, videoFps, flashMode) {
        cameraEngine.startCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = lensFacing,
            isLivePhotoEnabled = (currentMode == "FOTO" && isLivePhotoOn),
            isVideoMode = (currentMode == "VIDEO"),
            videoResolution = videoRes,
            videoFps = videoFps,
            flashMode = flashMode,
            exposureIndex = exposureValue
        )
    }

    // Modifier rasio layar dinamis (1:1, 3:4, 9:16, FULL)
    val viewfinderModifier = when (aspectRatioMode) {
        "1:1" -> Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
        "3:4" -> Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
        "9:16" -> Modifier
            .fillMaxWidth()
            .aspectRatio(9f / 16f)
        else -> Modifier.fillMaxSize()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoomChange, _ ->
                    // Interpolasi logaritmik agar pinch-to-zoom super halus
                    val delta = (zoomChange - 1f) * 0.85f + 1f
                    targetZoom = (targetZoom * delta).coerceIn(0.6f, 10.0f)
                }
            }
    ) {
        // 1. Viewfinder dengan Aspek Rasio Pilihan + Garis Grid 3x3
        Box(
            modifier = viewfinderModifier.align(Alignment.Center)
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            // Garis Grid 3x3 tipis khas iPhone
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 1.dp.toPx()
                val gridColor = Color.White.copy(alpha = 0.28f)
                val w = size.width
                val h = size.height

                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
            }
        }

        // Angka Hitung Mundur Timer di Tengah Layar
        if (countdownRemaining > 0) {
            Text(
                text = "$countdownRemaining",
                color = Color.White,
                fontSize = 84.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 2. Top Bar Khas iPhone
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Ikon Kilat (Flash)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (flashMode == ImageCapture.FLASH_MODE_ON) Color(0xFFFFD60A) else Color.Black.copy(alpha = 0.45f))
                    .clickable {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                            else -> ImageCapture.FLASH_MODE_AUTO
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (flashMode) {
                        ImageCapture.FLASH_MODE_OFF -> Icons.Rounded.FlashOff
                        ImageCapture.FLASH_MODE_ON -> Icons.Rounded.FlashOn
                        else -> Icons.Rounded.FlashAuto
                    },
                    contentDescription = "Flash",
                    tint = if (flashMode == ImageCapture.FLASH_MODE_ON) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Tengah: HANYA tampilkan Live Photo saat mode FOTO, atau Pilihan Resolusi/FPS saat mode VIDEO
            if (currentMode == "FOTO") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Ikon Live Photo
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable { isLivePhotoOn = !isLivePhotoOn },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MotionPhotosOn,
                            contentDescription = "Live Photo",
                            tint = if (isLivePhotoOn) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Indikator EV saat ini
                    Text(
                        text = String.format(Locale.US, "%+.1f EV", exposureValue * 0.5f),
                        color = if (exposureValue != 0) Color(0xFFFFD60A) else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clickable {
                                showControlSheet = true
                                activeSubControl = "EKSPOSUR"
                            }
                    )
                }
            } else {
                // Mode VIDEO: Tombol Live Photo HILANG, diganti pemilih Resolusi & FPS seperti IP
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = videoRes,
                        color = Color(0xFFFFD60A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            if (!isRecording) videoRes = if (videoRes == "2K") "HD" else "2K"
                        }
                    )
                    Text(text = "•", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                    Text(
                        text = "$videoFps FPS",
                        color = Color(0xFFFFD60A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            if (!isRecording) {
                                videoFps = when (videoFps) {
                                    30 -> 60
                                    60 -> 120
                                    else -> 30
                                }
                            }
                        }
                    )
                }
            }

            // Tombol Titik Tiga (...) untuk membuka Panel Kontrol Liquid Glass
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (showControlSheet) Color(0xFFFFD60A) else Color.Black.copy(alpha = 0.45f))
                    .clickable {
                        showControlSheet = !showControlSheet
                        if (!showControlSheet) activeSubControl = "NONE"
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Menu",
                    tint = if (showControlSheet) Color.Black else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 3. Area Bawah (Zoom Pill, Bottom Sheet Liquid Glass, Mode & Shutter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pill Zoom Mulus (0.6x, 1x, 2x, 3x, 5x)
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f).forEach { zoomLevel ->
                    val isSelected = kotlin.math.abs(targetZoom - zoomLevel) < 0.25f
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 36.dp else 30.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) Color.Black.copy(alpha = 0.75f)
                                else Color.Transparent
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) Color(0xFFFFD60A) else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { targetZoom = zoomLevel },
                        contentAlignment = Alignment.Center
                    ) {
                        val labelText = if (isSelected) {
                            String.format(Locale.US, "%.1fx", targetZoom)
                        } else if (zoomLevel < 1.0f) {
                            "0,6"
                        } else {
                            "${zoomLevel.toInt()}"
                        }
                        Text(
                            text = labelText,
                            color = if (isSelected) Color(0xFFFFD60A) else Color.White,
                            fontSize = if (isSelected) 11.sp else 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // PANEL LIQUID GLASS SHEET (Persis Referensi Gambar: KILAT, LIVE, ASPEK, TIMER, EKSPOSUR, FILTER)
            AnimatedVisibility(
                visible = showControlSheet,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .liquidGlass(cornerRadius = 28.dp, alpha = 0.24f)
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Garis pegangan atas (handle bar)
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.5f))
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Baris 1: KILAT, LIVE, ASPEK
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        GlassControlItem(
                            icon = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> Icons.Rounded.FlashOff
                                ImageCapture.FLASH_MODE_ON -> Icons.Rounded.FlashOn
                                else -> Icons.Rounded.FlashAuto
                            },
                            label = "KILAT",
                            isActive = flashMode == ImageCapture.FLASH_MODE_ON,
                            onClick = {
                                flashMode = when (flashMode) {
                                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                    ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                                    else -> ImageCapture.FLASH_MODE_AUTO
                                }
                            }
                        )

                        // Tombol LIVE hanya muncul di mode FOTO
                        if (currentMode == "FOTO") {
                            GlassControlItem(
                                icon = Icons.Rounded.MotionPhotosOn,
                                label = "LIVE",
                                isActive = isLivePhotoOn,
                                onClick = { isLivePhotoOn = !isLivePhotoOn }
                            )
                        } else {
                            GlassControlItem(
                                icon = Icons.Rounded.Hd,
                                label = "$videoRes • $videoFps",
                                isActive = true,
                                onClick = {
                                    videoFps = when (videoFps) {
                                        30 -> 60
                                        60 -> 120
                                        else -> 30
                                    }
                                }
                            )
                        }

                        GlassControlItem(
                            icon = Icons.Rounded.AspectRatio,
                            label = aspectRatioMode,
                            isActive = activeSubControl == "ASPEK",
                            onClick = {
                                activeSubControl = if (activeSubControl == "ASPEK") "NONE" else "ASPEK"
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Baris 2: TIMER, EKSPOSUR, FILTER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        GlassControlItem(
                            icon = Icons.Rounded.Timer,
                            label = if (timerSeconds == 0) "TIMER" else "${timerSeconds}DTK",
                            isActive = timerSeconds > 0 || activeSubControl == "TIMER",
                            onClick = {
                                activeSubControl = if (activeSubControl == "TIMER") "NONE" else "TIMER"
                            }
                        )

                        GlassControlItem(
                            icon = Icons.Rounded.Exposure,
                            label = "EKSPOSUR",
                            isActive = exposureValue != 0 || activeSubControl == "EKSPOSUR",
                            onClick = {
                                activeSubControl = if (activeSubControl == "EKSPOSUR") "NONE" else "EKSPOSUR"
                            }
                        )

                        GlassControlItem(
                            icon = Icons.Rounded.FilterVintage,
                            label = "FILTER",
                            isActive = selectedFilter != "ASLI" || activeSubControl == "FILTER",
                            onClick = {
                                activeSubControl = if (activeSubControl == "FILTER") "NONE" else "FILTER"
                            }
                        )
                    }

                    // Sub-Menu Pilihan Saat Salah Satu Ikon Ditekan
                    if (activeSubControl == "ASPEK") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("1:1", "3:4", "9:16", "FULL").forEach { ratio ->
                                val selected = aspectRatioMode == ratio
                                Text(
                                    text = ratio,
                                    color = if (selected) Color(0xFFFFD60A) else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) Color.Black.copy(alpha = 0.5f) else Color.Transparent)
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .clickable { aspectRatioMode = ratio }
                                )
                            }
                        }
                    } else if (activeSubControl == "TIMER") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0 to "MATI", 3 to "3 DETIK", 10 to "10 DETIK").forEach { (sec, text) ->
                                val selected = timerSeconds == sec
                                Text(
                                    text = text,
                                    color = if (selected) Color(0xFFFFD60A) else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { timerSeconds = sec }
                                )
                            }
                        }
                    } else if (activeSubControl == "EKSPOSUR") {
                        Spacer(modifier = Modifier.height(10.dp))
                        Slider(
                            value = exposureValue.toFloat(),
                            onValueChange = { exposureValue = it.toInt() },
                            valueRange = -4f..4f,
                            steps = 7,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFD60A),
                                activeTrackColor = Color(0xFFFFD60A)
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    } else if (activeSubControl == "FILTER") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            listOf("ASLI", "CERAH", "HANGAT", "DRAMATIS").forEach { flt ->
                                val selected = selectedFilter == flt
                                Text(
                                    text = flt,
                                    color = if (selected) Color(0xFFFFD60A) else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { selectedFilter = flt }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4. Bar Mode (VIDEO / FOTO) & Tombol Utama Bawah
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("VIDEO", "FOTO").forEach { mode ->
                        val active = currentMode == mode
                        Text(
                            text = mode,
                            color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.75f),
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.clickable {
                                if (!isRecording) {
                                    currentMode = mode
                                    activeSubControl = "NONE"
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Kiri Bawah: Buka Langsung Google Photos
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            .clickable {
                                val googlePhotosIntent = context.packageManager
                                    .getLaunchIntentForPackage("com.google.android.apps.photos")
                                if (googlePhotosIntent != null) {
                                    context.startActivity(googlePhotosIntent)
                                } else {
                                    val fallback = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                                    context.startActivity(fallback)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Google Photos",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Tengah: Tombol Shutter Ikonik iPhone
                    val shutterScale by animateFloatAsState(
                        targetValue = if (isRecording) 0.82f else 1.0f,
                        label = "shutter"
                    )
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .scale(shutterScale)
                            .clip(if (isRecording) RoundedCornerShape(14.dp) else CircleShape)
                            .background(
                                if (currentMode == "VIDEO") Color(0xFFFF3B30)
                                else Color.White
                            )
                            .clickable {
                                if (currentMode == "FOTO") {
                                    if (timerSeconds > 0 && countdownRemaining == 0) {
                                        coroutineScope.launch {
                                            for (i in timerSeconds downTo 1) {
                                                countdownRemaining = i
                                                delay(1000)
                                            }
                                            countdownRemaining = 0
                                            cameraEngine.takePhotoWithGrading(
                                                isLivePhotoOn = isLivePhotoOn,
                                                isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT),
                                                filterType = selectedFilter
                                            ) {}
                                        }
                                    } else {
                                        cameraEngine.takePhotoWithGrading(
                                            isLivePhotoOn = isLivePhotoOn,
                                            isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT),
                                            filterType = selectedFilter
                                        ) {}
                                    }
                                } else {
                                    cameraEngine.toggleVideoRecording { recording ->
                                        isRecording = recording
                                    }
                                }
                            }
                    )

                    // Kanan Bawah: Putar Kamera Depan/Belakang
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable {
                                if (!isRecording) {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                                        CameraSelector.LENS_FACING_FRONT
                                    else CameraSelector.LENS_FACING_BACK
                                    targetZoom = 1.0f
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlipCameraIos,
                            contentDescription = "Flip Camera",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassControlItem(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(84.dp)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(
                    if (isActive) Color(0xFFFFD60A)
                    else Color.Black.copy(alpha = 0.45f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) Color.Black else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = if (isActive) Color(0xFFFFD60A) else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
