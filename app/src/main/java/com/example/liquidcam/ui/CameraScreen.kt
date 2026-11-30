package com.example.liquidcam.ui

import android.content.Intent
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.liquidcam.camera.CameraEngine
import com.example.liquidcam.ui.theme.liquidGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val cameraEngine = remember { CameraEngine(context) }
    val coroutineScope = rememberCoroutineScope()

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var currentMode by remember { mutableStateOf("PHOTO") } // VIDEO | PHOTO
    var isLivePhotoOn by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }

    // Zoom 0.6x - 10x dengan transisi halus
    var targetZoom by remember { mutableFloatStateOf(1.0f) }
    var showZoomWheel by remember { mutableStateOf(false) }
    var zoomHideTrigger by remember { mutableIntStateOf(0) }
    var isLensSwitching by remember { mutableStateOf(false) }

    val useUltraWide = (targetZoom < 0.95f && lensFacing == CameraSelector.LENS_FACING_BACK)

    val smoothZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.94f, stiffness = 260f),
        label = "smoothZoom120Hz"
    )

    // Efek blur/fade halus saat pergantian lensa fisik 0.6x <-> 1x agar tidak kaku
    val lensTransitionAlpha by animateFloatAsState(
        targetValue = if (isLensSwitching) 0.72f else 1.0f,
        animationSpec = tween(durationMillis = 160),
        label = "lensFade"
    )

    // Tap-to-Focus Kuning + Slider Matahari Vertikal
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showFocusBox by remember { mutableStateOf(false) }
    var focusHideTrigger by remember { mutableIntStateOf(0) }
    var sunOffsetY by remember { mutableFloatStateOf(0f) }

    // Pengaturan iPhone Style
    var aspectRatioMode by remember { mutableStateOf("3:4") } // 1:1 | 3:4 | 9:16 | FULL
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var timerSeconds by remember { mutableIntStateOf(0) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var exposureValue by remember { mutableIntStateOf(0) }
    var selectedFilter by remember { mutableStateOf("ASLI") }

    // Resolusi & FPS Video
    var videoRes by remember { mutableStateOf("2K") }
    var videoFps by remember { mutableIntStateOf(60) }

    // Bottom Sheet Liquid Glass
    var showControlSheet by remember { mutableStateOf(false) }
    var activeSubControl by remember { mutableStateOf("NONE") }

    LaunchedEffect(zoomHideTrigger) {
        if (zoomHideTrigger > 0) {
            showZoomWheel = true
            delay(2400)
            showZoomWheel = false
        }
    }

    LaunchedEffect(focusHideTrigger) {
        if (focusHideTrigger > 0) {
            showFocusBox = true
            delay(4500)
            showFocusBox = false
        }
    }

    LaunchedEffect(smoothZoom) {
        cameraEngine.setSmoothZoom(smoothZoom)
    }

    LaunchedEffect(exposureValue, lensFacing) {
        cameraEngine.setExposure(exposureValue, lensFacing == CameraSelector.LENS_FACING_FRONT)
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Re-bind kamera saat pindah lensa (termasuk 0.6x Ultrawide), mode, resolusi, atau flash
    val rebindKey = if (cameraEngine.needsCameraRebindForUltraWide()) useUltraWide else false
    LaunchedEffect(lensFacing, rebindKey, isLivePhotoOn, currentMode, videoRes, videoFps, flashMode) {
        if (rebindKey) isLensSwitching = true
        cameraEngine.startCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = lensFacing,
            useUltraWide = useUltraWide,
            isLivePhotoEnabled = (currentMode == "PHOTO" && isLivePhotoOn),
            isVideoMode = (currentMode == "VIDEO"),
            videoResolution = videoRes,
            videoFps = videoFps,
            flashMode = flashMode,
            exposureIndex = exposureValue,
            onCameraReady = {
                cameraEngine.setSmoothZoom(targetZoom)
                isLensSwitching = false
            }
        )
    }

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
                    if (!showControlSheet) {
                        val minZ = if (lensFacing == CameraSelector.LENS_FACING_BACK) 0.6f else 1.0f
                        val delta = (zoomChange - 1f) * 0.85f + 1f
                        targetZoom = (targetZoom * delta).coerceIn(minZ, 10.0f)
                        zoomHideTrigger++
                    }
                }
            }
    ) {
        // 1. Viewfinder Kamera + Grid 3x3 + Tap-to-Focus & Tap-to-Close Menu
        Box(
            modifier = viewfinderModifier
                .align(Alignment.Center)
                .alpha(lensTransitionAlpha)
                .pointerInput(showControlSheet) {
                    detectTapGestures { offset ->
                        // Jika menu Liquid Glass sedang terbuka, ketuk layar langsung menutup menu
                        if (showControlSheet) {
                            showControlSheet = false
                            activeSubControl = "NONE"
                        } else {
                            focusPoint = offset
                            sunOffsetY = 0f
                            focusHideTrigger++
                            cameraEngine.focusAndMeterAt(previewView, offset.x, offset.y)
                        }
                    }
                }
                .pointerInput(showFocusBox, showControlSheet) {
                    if (showFocusBox && !showControlSheet) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            focusHideTrigger++
                            sunOffsetY = (sunOffsetY + dragAmount.y).coerceIn(-130f, 130f)
                            val mappedEv = ((-sunOffsetY / 130f) * 4f).roundToInt()
                            exposureValue = mappedEv
                        }
                    }
                }
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            // Garis Grid 3x3 Tipis Khas iPhone
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 0.8.dp.toPx()
                val gridColor = Color.White.copy(alpha = 0.28f)
                val w = size.width
                val h = size.height

                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
            }

            // Kotak Fokus Kuning + Garis Vertikal Matahari
            if (showFocusBox && focusPoint != null && !showControlSheet) {
                val pt = focusPoint!!
                val boxSizePx = with(density) { 78.dp.toPx() }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (pt.x - boxSizePx / 2f).roundToInt(),
                                (pt.y - boxSizePx / 2f - 40f).roundToInt()
                            )
                        }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(modifier = Modifier.size(78.dp)) {
                            val yellow = Color(0xFFFFD60A)
                            val strokeW = 1.4.dp.toPx()
                            val tickLen = 6.dp.toPx()

                            drawRect(color = yellow, style = Stroke(width = strokeW))
                            drawLine(yellow, Offset(size.width / 2f, 0f), Offset(size.width / 2f, tickLen), strokeW)
                            drawLine(yellow, Offset(size.width / 2f, size.height - tickLen), Offset(size.width / 2f, size.height), strokeW)
                            drawLine(yellow, Offset(0f, size.height / 2f), Offset(tickLen, size.height / 2f), strokeW)
                            drawLine(yellow, Offset(size.width - tickLen, size.height / 2f), Offset(size.width, size.height / 2f), strokeW)
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .height(130.dp)
                                .width(26.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(1.2.dp)
                                    .fillMaxHeight()
                                    .background(Color(0xFFFFD60A).copy(alpha = 0.75f))
                            )
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = "Exposure",
                                tint = Color(0xFFFFD60A),
                                modifier = Modifier
                                    .size(22.dp)
                                    .offset { IntOffset(0, (sunOffsetY * 0.42f).roundToInt()) }
                            )
                        }
                    }
                }
            }
        }

        // Lapisan Tap Area kosong atas/bawah agar mengetuk area hitam di luar viewfinder juga menutup menu
        if (showControlSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showControlSheet = false
                        activeSubControl = "NONE"
                    }
            )
        }

        // Angka Hitung Mundur Timer
        if (countdownRemaining > 0) {
            Text(
                text = "$countdownRemaining",
                color = Color.White,
                fontSize = 84.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 2. Top Bar Liquid Glass Style iPhone
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tombol Kilat / Flash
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

            // Tengah: HANYA tampilkan Live Photo saat PHOTO, atau Resolusi/FPS saat VIDEO
            if (currentMode == "PHOTO") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                                showZoomWheel = false
                                activeSubControl = "EKSPOSUR"
                            }
                    )
                }
            } else {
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

            // Tombol Titik Tiga (...) Liquid Glass Menu
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (showControlSheet) Color(0xFFFFD60A) else Color.Black.copy(alpha = 0.45f))
                    .clickable {
                        showControlSheet = !showControlSheet
                        if (showControlSheet) {
                            showZoomWheel = false
                        } else {
                            activeSubControl = "NONE"
                        }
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

        // 3. Kontrol Bawah (Roda Zoom Melengkung Halus + Pill Zoom + Shutter di Atas + Mode VIDEO/PHOTO di Bawah)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // RODA DIAL ZOOM SETENGAH LINGKARAN HALUS (Diperbaiki dari lingkaran biru)
            AnimatedVisibility(
                visible = showZoomWheel && !showControlSheet && lensFacing == CameraSelector.LENS_FACING_BACK,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 4 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 4 }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                zoomHideTrigger++
                                val step = -dragAmount.x * 0.014f
                                targetZoom = (targetZoom + step).coerceIn(0.6f, 10.0f)
                            }
                        },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val centerX = size.width / 2f
                        val radius = size.width * 0.56f
                        val centerY = radius + 12.dp.toPx()

                        // Lingkaran Kaca Frosted Penuh yang Terpotong Rapi di Bagian Bawah
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF1C1C1E).copy(alpha = 0.78f),
                                    Color(0xFF0A0A0C).copy(alpha = 0.92f)
                                ),
                                startY = 8.dp.toPx(),
                                endY = size.height
                            ),
                            radius = radius,
                            center = Offset(centerX, centerY)
                        )

                        // Garis tepi kaca tipis di lengkungan atas
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.35f),
                                    Color.Transparent
                                ),
                                startY = 8.dp.toPx(),
                                endY = size.height * 0.7f
                            ),
                            radius = radius,
                            center = Offset(centerX, centerY),
                            style = Stroke(width = 1.dp.toPx())
                        )

                        // Garis Skala Tick Presisi yang Berputar Mengikuti Nilai Zoom
                        val rotationOffset = (targetZoom - 1.0f) * -8f
                        for (i in -24..24) {
                            val angleDeg = 270f + (i * 2.0f) + (rotationOffset % 2.0f)
                            val angleRad = Math.toRadians(angleDeg.toDouble())
                            val isMajor = (i % 6 == 0)
                            val innerR = radius - (if (isMajor) 18.dp.toPx() else 12.dp.toPx())
                            val outerR = radius - 6.dp.toPx()

                            val start = Offset(
                                centerX + (innerR * cos(angleRad)).toFloat(),
                                centerY + (innerR * sin(angleRad)).toFloat()
                            )
                            val end = Offset(
                                centerX + (outerR * cos(angleRad)).toFloat(),
                                centerY + (outerR * sin(angleRad)).toFloat()
                            )
                            drawLine(
                                color = Color.White.copy(alpha = if (isMajor) 0.75f else 0.28f),
                                start = start,
                                end = end,
                                strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Jarum Indikator Kuning Tetap di Puncak Tengah (270 derajat)
                        drawLine(
                            color = Color(0xFFFFD60A),
                            start = Offset(centerX, centerY - radius + 4.dp.toPx()),
                            end = Offset(centerX, centerY - radius + 22.dp.toPx()),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Angka Zoom Kuning Aktif & Pilihan Lensa di Dalam Roda
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fx", targetZoom),
                            color = Color(0xFFFFD60A),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0.6f to "0,6", 1.0f to "1x", 2.0f to "2", 5.0f to "5").forEach { (valZ, lbl) ->
                                val active = kotlin.math.abs(targetZoom - valZ) < 0.25f
                                Text(
                                    text = lbl,
                                    color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.75f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        targetZoom = valZ
                                        zoomHideTrigger++
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // PILL ZOOM CEPAT (0,6 | 1x | 2 | 5) -> OTOMATIS HILANG SAAT MENU DIBUKA (Lingkaran Merah)
            AnimatedVisibility(
                visible = !showControlSheet && !showZoomWheel && lensFacing == CameraSelector.LENS_FACING_BACK,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120))
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                zoomHideTrigger++
                                targetZoom = (targetZoom - dragAmount.x * 0.014f).coerceIn(0.6f, 10.0f)
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(0.6f, 1.0f, 2.0f, 5.0f).forEach { zoomLevel ->
                        val isSelected = when (zoomLevel) {
                            0.6f -> targetZoom < 0.95f
                            1.0f -> targetZoom in 0.95f..1.75f
                            2.0f -> targetZoom in 1.76f..3.8f
                            else -> targetZoom > 3.8f
                        }

                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 36.dp else 30.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) Color.Black.copy(alpha = 0.78f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.dp,
                                    color = if (isSelected) Color(0xFFFFD60A) else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    targetZoom = zoomLevel
                                    zoomHideTrigger++
                                },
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
            }

            Spacer(modifier = Modifier.height(10.dp))

            // BOTTOM SHEET LIQUID GLASS (KILAT, LIVE, ASPEK, TIMER, EKSPOSUR, FILTER)
            AnimatedVisibility(
                visible = showControlSheet,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .liquidGlass(cornerRadius = 28.dp, alpha = 0.24f)
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.5f))
                    )

                    Spacer(modifier = Modifier.height(14.dp))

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

                        if (currentMode == "PHOTO") {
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

                    if (activeSubControl == "ASPEK") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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

            Spacer(modifier = Modifier.height(14.dp))

            // 4. SUSUNAN BARU 100% MIRIP IPHONE (Lingkaran Hijau):
            //    Baris Atas: [Galeri]  [Tombol Bulat Shutter]  [Putar Kamera]
            //    Baris Bawah: Kapsul Liquid Glass [ VIDEO | PHOTO ] di bawah tombol bulat foto
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Kiri: Google Photos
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

                    // Tengah: Tombol Bulat Shutter Utama iPhone
                    val shutterScale by animateFloatAsState(
                        targetValue = if (isRecording) 0.82f else 1.0f,
                        label = "shutter"
                    )
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(5.dp)
                            .scale(shutterScale)
                            .clip(if (isRecording) RoundedCornerShape(14.dp) else CircleShape)
                            .background(
                                if (currentMode == "VIDEO") Color(0xFFFF3B30)
                                else Color.White
                            )
                            .clickable {
                                if (showControlSheet) {
                                    showControlSheet = false
                                    activeSubControl = "NONE"
                                }
                                if (currentMode == "PHOTO") {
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

                    // Kanan: Putar Kamera Depan/Belakang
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

                Spacer(modifier = Modifier.height(14.dp))

                // Kapsul Liquid Glass [ VIDEO | PHOTO ] di Bawah Tombol Shutter (Bisa diketuk & digeser)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E).copy(alpha = 0.85f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                if (!isRecording) {
                                    if (dragAmount > 12f) currentMode = "VIDEO"
                                    else if (dragAmount < -12f) currentMode = "PHOTO"
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("VIDEO", "PHOTO").forEach { mode ->
                        val active = currentMode == mode
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                                .clickable {
                                    if (!isRecording) {
                                        currentMode = mode
                                        activeSubControl = "NONE"
                                    }
                                }
                        ) {
                            Text(
                                text = mode,
                                color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.8f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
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
