package com.example.liquidcam.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Range
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class CameraEngine(private val context: Context) {

    var cameraControl: CameraControl? = null
    var cameraInfo: CameraInfo? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    val livePhotoBuffer = LivePhotoBuffer(context)

    private var wideCameraId: String? = null
    private var ultraWideCameraId: String? = null
    private var isCurrentlyUltraWide: Boolean = false
    private var supportsNativeRatioZoom: Boolean = false

    init {
        detectAllBackLenses()
    }

    private fun detectAllBackLenses() {
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val lensFocalMap = mutableMapOf<String, Float>()

            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                    val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    val minFocal = focals?.minOrNull() ?: 4.0f
                    lensFocalMap[id] = minFocal

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val zoomRange = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                        if (zoomRange != null && zoomRange.lower <= 0.7f) {
                            supportsNativeRatioZoom = true
                        }
                    }
                }
            }

            val sorted = lensFocalMap.toList().sortedBy { it.second }
            if (sorted.size >= 2 && sorted[0].second < sorted[1].second * 0.85f) {
                ultraWideCameraId = sorted[0].first
                wideCameraId = sorted[1].first
            } else if (sorted.isNotEmpty()) {
                wideCameraId = sorted[0].first
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun needsCameraRebindForUltraWide(): Boolean {
        return !supportsNativeRatioZoom && (ultraWideCameraId != null)
    }

    /**
     * Mengaktifkan stabilizer super stabil (OIS + EIS + Preview/Video Stabilization)
     * untuk Video maupun buffer Live Photo.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun applySuperStabilizer(extender: Camera2Interop.Extender<*>, isFrontCamera: Boolean) {
        if (!isFrontCamera) {
            extender.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
        }
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int = CameraSelector.LENS_FACING_BACK,
        useUltraWide: Boolean = false,
        isLivePhotoEnabled: Boolean = true,
        isVideoMode: Boolean = false,
        videoResolution: String = "2K",
        videoFps: Int = 60,
        flashMode: Int = ImageCapture.FLASH_MODE_AUTO,
        exposureIndex: Int = 0,
        onCameraReady: () -> Unit = {}
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT)
        isCurrentlyUltraWide = !isFrontCamera && useUltraWide && needsCameraRebindForUltraWide()

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val previewBuilder = Preview.Builder()
                .setPreviewStabilizationEnabled(true)
            val extPreview = Camera2Interop.Extender(previewBuilder)
            applySuperStabilizer(extPreview, isFrontCamera)

            if (isVideoMode && !isFrontCamera) {
                val minFps = if (videoFps >= 60) 60 else 30
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(minFps, videoFps)
                )
            } else {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AWB_MODE,
                    CaptureRequest.CONTROL_AWB_MODE_AUTO
                )
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON
                )
            }

            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val imageBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
            val extImage = Camera2Interop.Extender(imageBuilder)
            applySuperStabilizer(extImage, isFrontCamera)
            extImage.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_HIGH_QUALITY
            )
            extImage.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            )
            extImage.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
            )
            imageCapture = imageBuilder.build()

            val qualitySelector = if (isVideoMode) {
                if (videoResolution == "2K") {
                    QualitySelector.fromOrderedList(
                        listOf(Quality.UHD, Quality.FHD, Quality.HD),
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)
                    )
                } else {
                    QualitySelector.fromOrderedList(
                        listOf(Quality.FHD, Quality.HD),
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)
                    )
                }
            } else {
                QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
            }

            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()

            val videoBuilder = VideoCapture.Builder(recorder)
                .setVideoStabilizationEnabled(true)
            val extVideo = Camera2Interop.Extender(videoBuilder)
            applySuperStabilizer(extVideo, isFrontCamera)
            videoCapture = videoBuilder.build()

            val cameraSelector = if (!isFrontCamera && isCurrentlyUltraWide && ultraWideCameraId != null) {
                CameraSelector.Builder()
                    .addCameraFilter(CameraFilter { cameraInfos ->
                        cameraInfos.filter {
                            Camera2CameraInfo.from(it).cameraId == ultraWideCameraId
                        }.ifEmpty { cameraInfos }
                    })
                    .build()
            } else if (!isFrontCamera && wideCameraId != null) {
                CameraSelector.Builder()
                    .addCameraFilter(CameraFilter { cameraInfos ->
                        cameraInfos.filter {
                            Camera2CameraInfo.from(it).cameraId == wideCameraId
                        }.ifEmpty { cameraInfos }
                    })
                    .build()
            } else {
                CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
            }

            try {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture,
                    videoCapture
                )
                cameraControl = camera.cameraControl
                cameraInfo = camera.cameraInfo

                setExposure(exposureIndex, isFrontCamera)

                if (isVideoMode && flashMode == ImageCapture.FLASH_MODE_ON) {
                    cameraControl?.enableTorch(true)
                } else {
                    cameraControl?.enableTorch(false)
                }

                // Buffer Live Photo memakai stream video yang sudah aktif dengan Video + OIS/EIS stabilizer
                if (!isVideoMode && isLivePhotoEnabled) {
                    livePhotoBuffer.startBuffering(videoCapture)
                } else {
                    livePhotoBuffer.stopBuffering()
                }

                onCameraReady()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun focusAndMeterAt(previewView: PreviewView, x: Float, y: Float) {
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(5, TimeUnit.SECONDS)
            .build()
        cameraControl?.startFocusAndMetering(action)
    }

    fun setSmoothZoom(zoomRatio: Float) {
        val info = cameraInfo ?: return
        val minZ = info.zoomState.value?.minZoomRatio ?: 1.0f
        val maxZ = info.zoomState.value?.maxZoomRatio ?: 10.0f

        // Sedikit margin zoom (+4% saat >= 1x) membantu meredam getaran mikro pada Live Photo & Video
        val baseRatio = if (isCurrentlyUltraWide && zoomRatio < 1.0f) {
            (zoomRatio / 0.6f).coerceIn(minZ, maxZ)
        } else {
            (zoomRatio * 1.04f).coerceIn(minZ, maxZ)
        }
        cameraControl?.setZoomRatio(baseRatio)
    }

    fun setExposure(index: Int, isFrontCamera: Boolean = false) {
        val range = cameraInfo?.exposureState?.exposureCompensationRange ?: return
        val baseBoost = if (isFrontCamera) 4 else 2
        val target = (index + baseBoost).coerceIn(range.lower, range.upper)
        cameraControl?.setExposureCompensationIndex(target)
    }

    fun takePhotoWithGrading(
        isLivePhotoOn: Boolean,
        isFrontCamera: Boolean,
        filterType: String,
        onSaved: () -> Unit
    ) {
        val imageCapture = imageCapture ?: return
        val baseName = "IPCAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"

        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToBitmap(image, isFrontCamera)
                    val gradedBitmap = ColorGradingProcessor.applyIphoneTone(bitmap, filterType)
                    image.close()

                    val jpegStream = ByteArrayOutputStream()
                    gradedBitmap.compress(Bitmap.CompressFormat.JPEG, 99, jpegStream)
                    val jpegBytes = jpegStream.toByteArray()

                    if (isLivePhotoOn) {
                        livePhotoBuffer.saveAsMotionPhoto(jpegBytes, baseName) { hasMotion ->
                            livePhotoBuffer.startBuffering(videoCapture)
                            onSaved()
                            Toast.makeText(
                                context,
                                if (hasMotion) "Live Photo Super Stabil Tersimpan" else "Foto HD Cerah Tersimpan",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        saveStandardJpeg(jpegBytes, baseName)
                        onSaved()
                        Toast.makeText(context, "Foto HD Cerah Tersimpan", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(context, "Gagal memotret: ${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun saveStandardJpeg(jpegBytes: ByteArray, fileName: String) {
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(jpegBytes) }
        }
    }

    private fun imageProxyToBitmap(image: ImageProxy, mirrorHorizontal: Boolean): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val matrix = Matrix().apply {
            postRotate(image.imageInfo.rotationDegrees.toFloat())
            if (mirrorHorizontal) {
                postScale(-1f, 1f, rawBitmap.width / 2f, rawBitmap.height / 2f)
            }
        }
        return Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
    }

    fun toggleVideoRecording(onStateChanged: (Boolean) -> Unit) {
        val videoCapture = this.videoCapture ?: return
        val curRecording = activeRecording
        if (curRecording != null) {
            curRecording.stop()
            activeRecording = null
            onStateChanged(false)
            return
        }

        livePhotoBuffer.stopBuffering()

        val name = "IPVID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Camera")
            }
        }

        val mediaStoreOutput = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        activeRecording = videoCapture.output
            .prepareRecording(context, mediaStoreOutput)
            .apply { withAudioEnabled() }
            .start(ContextCompat.getMainExecutor(context)) { recordEvent ->
                if (recordEvent is VideoRecordEvent.Start) {
                    onStateChanged(true)
                } else if (recordEvent is VideoRecordEvent.Finalize) {
                    onStateChanged(false)
                    Toast.makeText(context, "Video Super Stabil Tersimpan", Toast.LENGTH_SHORT).show()
                }
            }
    }
}
