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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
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
import com.example.liquidcam.ui.theme.liquidBubble
import com.example.liquidcam.ui.theme.liquidGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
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

    // Zoom 0.6x - 10.0x
    var targetZoom by remember { mutableFloatStateOf(1.0f) }
    var showZoomWheel by remember { mutableStateOf(false) }
    var zoomHideTrigger by remember { mutableIntStateOf(0) }
    var isLensSwitching by remember { mutableStateOf(false) }

    val useUltraWide = (targetZoom < 0.95f && lensFacing == CameraSelector.LENS_FACING_BACK)

    val smoothZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.94f, stiffness = 280f),
        label = "smoothZoom120Hz"
    )

    val lensTransitionAlpha by animateFloatAsState(
        targetValue = if (isLensSwitching) 0.78f else 1.0f,
        animationSpec = tween(durationMillis = 150),
        label = "lensFade"
    )

    // Tap-to-Focus Kuning + Slider Matahari Vertikal
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showFocusBox by remember { mutableStateOf(false) }
    var focusHideTrigger by remember { mutableIntStateOf(0) }
    var sunOffsetY by remember { mutableFloatStateOf(0f) }

    // Pengaturan iPhone Style
    var aspectRatioMode by remember { mutableStateOf("FULL") } // FULL | 9:16 | 3:4 | 1:1
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var timerSeconds by remember { mutableIntStateOf(0) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var exposureValue by remember { mutableIntStateOf(0) }
    var selectedFilter by remember { mutableStateOf("ASLI") }

    // Resolusi & FPS Video
    var videoRes by remember { mutableStateOf("2K") }
    var videoFps by remember { mutableIntStateOf(60) }

    // Floating Bubble Liquid Glass Menu
    var showControlSheet by remember { mutableStateOf(false) }
    var activeSubControl by remember { mutableStateOf("NONE") }

    LaunchedEffect(zoomHideTrigger) {
        if (zoomHideTrigger > 0) {
            showZoomWheel = true
            delay(2500)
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
            .background(Color(0xFF0A0A0D))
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
        // 1. Viewfinder Fullscreen Mewah + Grid 3x3 + Tap-to-Focus
        Box(
            modifier = viewfinderModifier
                .align(Alignment.Center)
                .alpha(lensTransitionAlpha)
                .pointerInput(showControlSheet) {
                    detectTapGestures { offset ->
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

            // Garis Grid 3x3 Halus
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 0.8.dp.toPx()
                val gridColor = Color.White.copy(alpha = 0.24f)
                val w = size.width
                val h = size.height

                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
            }

            // Kotak Fokus Kuning + Slider Matahari Vertikal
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
                                    .background(Color(0xFFFFD60A).copy(alpha = 0.78f))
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

        // Tepi Transparan Blur Mewah Pembatas Atas & Bawah (Menggantikan Kotak Hitam Kaku)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            Color(0xFF14141A).copy(alpha = 0.42f),
                            Color.Transparent
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(215.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF14141A).copy(alpha = 0.48f),
                            Color.White.copy(alpha = 0.12f)
                        )
                    )
                )
        )

        // Lapisan Tap Area kosong untuk menutup menu Liquid Glass saat disentuh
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

        if (countdownRemaining > 0) {
            Text(
                text = "$countdownRemaining",
                color = Color.White,
                fontSize = 84.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 2. Top Bar Liquid Glass Bubbles Mengambang Mewah
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .liquidBubble(isHighlighted = flashMode == ImageCapture.FLASH_MODE_ON)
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
                    modifier = Modifier.size(19.dp)
                )
            }

            if (currentMode == "PHOTO") {
                Row(
                    modifier = Modifier
                        .liquidBubble(cornerRadius = 50.dp)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MotionPhotosOn,
                        contentDescription = "Live Photo",
                        tint = if (isLivePhotoOn) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { isLivePhotoOn = !isLivePhotoOn }
                    )

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(14.dp)
                            .background(Color.White.copy(alpha = 0.28f))
                    )

                    Text(
                        text = String.format(Locale.US, "%+.1f EV", exposureValue * 0.5f),
                        color = if (exposureValue != 0) Color(0xFFFFD60A) else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            showControlSheet = true
                            showZoomWheel = false
                            activeSubControl = "EKSPOSUR"
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .liquidBubble(cornerRadius = 50.dp)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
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
                    Text(text = "•", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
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

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .liquidBubble(isHighlighted = showControlSheet)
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

        // 3. Kontrol Bawah (Roda Zoom Melengkung + Bubble Zoom + Shutter + VIDEO/PHOTO)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(122.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = showZoomWheel && !showControlSheet && lensFacing == CameraSelector.LENS_FACING_BACK,
                    enter = fadeIn(tween(180)) + scaleIn(tween(200), initialScale = 0.92f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.92f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    zoomHideTrigger++
                                    val factor = 1f - (dragAmount.x * 0.0045f)
                                    targetZoom = (targetZoom * factor).coerceIn(0.6f, 10.0f)
                                }
                            },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val centerX = size.width / 2f
                            val radius = size.width * 0.56f
                            val centerY = radius + 12.dp.toPx()

                            drawCircle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color(0xFF14141A).copy(alpha = 0.72f)
                                    ),
                                    startY = 8.dp.toPx(),
                                    endY = size.height
                                ),
                                radius = radius,
                                center = Offset(centerX, centerY)
                            )

                            drawCircle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.65f),
                                        Color.Transparent
                                    ),
                                    startY = 8.dp.toPx(),
                                    endY = size.height * 0.75f
                                ),
                                radius = radius,
                                center = Offset(centerX, centerY),
                                style = Stroke(width = 1.2.dp.toPx())
                            )

                            val minLog = ln(0.6)
                            val maxLog = ln(10.0)
                            val currentProgress = ((ln(targetZoom.toDouble()) - minLog) / (maxLog - minLog)).toFloat()

                            val totalTicks = 48
                            val totalSpanDegrees = 88f

                            for (tickIndex in 0..totalTicks) {
                                val tickProgress = tickIndex.toFloat() / totalTicks.toFloat()
                                val angleDeg = 270f + (tickProgress - currentProgress) * totalSpanDegrees

                                if (angleDeg in 222f..318f) {
                                    val angleRad = Math.toRadians(angleDeg.toDouble())
                                    val isMajor = (tickIndex % 8 == 0)
                                    val innerR = radius - (if (isMajor) 20.dp.toPx() else 13.dp.toPx())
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
                                        color = Color.White.copy(alpha = if (isMajor) 0.88f else 0.36f),
                                        start = start,
                                        end = end,
                                        strokeWidth = if (isMajor) 1.6.dp.toPx() else 1.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                            }

                            drawLine(
                                color = Color(0xFFFFD60A),
                                start = Offset(centerX, centerY - radius + 4.dp.toPx()),
                                end = Offset(centerX, centerY - radius + 24.dp.toPx()),
                                strokeWidth = 2.6.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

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
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(0.6f to "0,6", 1.0f to "1x", 2.0f to "2", 5.0f to "5").forEach { (valZ, lbl) ->
                                    val active = abs(targetZoom - valZ) < 0.25f
                                    Text(
                                        text = lbl,
                                        color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.78f),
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

                AnimatedVisibility(
                    visible = !showControlSheet && !showZoomWheel && lensFacing == CameraSelector.LENS_FACING_BACK,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140))
                ) {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .liquidBubble(cornerRadius = 50.dp)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    zoomHideTrigger++
                                    val factor = 1f - (dragAmount.x * 0.0045f)
                                    targetZoom = (targetZoom * factor).coerceIn(0.6f, 10.0f)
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
                                        if (isSelected) Color.Black.copy(alpha = 0.65f)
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
            }

            Spacer(modifier = Modifier.height(10.dp))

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
                    // Kiri: Bubble Galeri Google Photos
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .liquidBubble()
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

                    // Tengah: Tombol Shutter Liquid Glass Ring + Inti Putih/Merah
                    val shutterScale by animateFloatAsState(
                        targetValue = if (isRecording) 0.82f else 1.0f,
                        label = "shutter"
                    )
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .liquidBubble(cornerRadius = 50.dp)
                            .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            .padding(7.dp)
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

                    // Kanan: Bubble Putar Kamera
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .liquidBubble()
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

                // Kapsul Bubble Liquid Glass [ VIDEO | PHOTO ]
                Row(
                    modifier = Modifier
                        .liquidBubble(cornerRadius = 50.dp)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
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
                                .background(if (active) Color.White.copy(alpha = 0.24f) else Color.Transparent)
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
                                color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.85f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 4. Floating Liquid Glass Bubble Panel
        AnimatedVisibility(
            visible = showControlSheet,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 148.dp, start = 16.dp, end = 16.dp),
            enter = fadeIn(tween(200)) + scaleIn(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, 1f)
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                animationSpec = tween(150),
                targetScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, 1f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 32.dp, alpha = 0.16f)
                    .padding(vertical = 18.dp, horizontal = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.55f))
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassControlBubble(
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
                        GlassControlBubble(
                            icon = Icons.Rounded.MotionPhotosOn,
                            label = "LIVE",
                            isActive = isLivePhotoOn,
                            onClick = { isLivePhotoOn = !isLivePhotoOn }
                        )
                    } else {
                        GlassControlBubble(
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

                    GlassControlBubble(
                        icon = Icons.Rounded.AspectRatio,
                        label = aspectRatioMode,
                        isActive = activeSubControl == "ASPEK",
                        onClick = {
                            activeSubControl = if (activeSubControl == "ASPEK") "NONE" else "ASPEK"
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassControlBubble(
                        icon = Icons.Rounded.Timer,
                        label = if (timerSeconds == 0) "TIMER" else "${timerSeconds}DTK",
                        isActive = timerSeconds > 0 || activeSubControl == "TIMER",
                        onClick = {
                            activeSubControl = if (activeSubControl == "TIMER") "NONE" else "TIMER"
                        }
                    )

                    GlassControlBubble(
                        icon = Icons.Rounded.Exposure,
                        label = "EKSPOSUR",
                        isActive = exposureValue != 0 || activeSubControl == "EKSPOSUR",
                        onClick = {
                            activeSubControl = if (activeSubControl == "EKSPOSUR") "NONE" else "EKSPOSUR"
                        }
                    )

                    GlassControlBubble(
                        icon = Icons.Rounded.FilterVintage,
                        label = "FILTER",
                        isActive = selectedFilter != "ASLI" || activeSubControl == "FILTER",
                        onClick = {
                            activeSubControl = if (activeSubControl == "FILTER") "NONE" else "FILTER"
                        }
                    )
                }

                if (activeSubControl == "ASPEK") {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("FULL", "9:16", "3:4", "1:1").forEach { ratio ->
                            val selected = aspectRatioMode == ratio
                            Text(
                                text = ratio,
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .liquidBubble(cornerRadius = 16.dp, isHighlighted = selected)
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                                    .clickable { aspectRatioMode = ratio }
                            )
                        }
                    }
                } else if (activeSubControl == "TIMER") {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        listOf(0 to "MATI", 3 to "3 DETIK", 10 to "10 DETIK").forEach { (sec, text) ->
                            val selected = timerSeconds == sec
                            Text(
                                text = text,
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .liquidBubble(cornerRadius = 16.dp, isHighlighted = selected)
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                                    .clickable { timerSeconds = sec }
                            )
                        }
                    }
                } else if (activeSubControl == "EKSPOSUR") {
                    Spacer(modifier = Modifier.height(12.dp))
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
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("ASLI", "CERAH", "HANGAT", "DRAMATIS").forEach { flt ->
                            val selected = selectedFilter == flt
                            Text(
                                text = flt,
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .liquidBubble(cornerRadius = 16.dp, isHighlighted = selected)
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                    .clickable { selectedFilter = flt }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassControlBubble(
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
                .size(54.dp)
                .liquidBubble(cornerRadius = 50.dp, isHighlighted = isActive),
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
