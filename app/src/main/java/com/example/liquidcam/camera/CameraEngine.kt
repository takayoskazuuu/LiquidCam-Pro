package com.example.liquidcam.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Range
import android.widget.Toast
import androidx.annotation.OptIn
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

class CameraEngine(private val context: Context) {

    var cameraControl: CameraControl? = null
    var cameraInfo: CameraInfo? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    val livePhotoBuffer = LivePhotoBuffer(context)

    @OptIn(ExperimentalCamera2Interop::class)
    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int = CameraSelector.LENS_FACING_BACK,
        isLivePhotoEnabled: Boolean = true,
        isVideoMode: Boolean = false,
        videoResolution: String = "2K",
        videoFps: Int = 60,
        flashMode: Int = ImageCapture.FLASH_MODE_AUTO,
        exposureIndex: Int = 0
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT)

            val previewBuilder = Preview.Builder()
            val extPreview = Camera2Interop.Extender(previewBuilder)

            // Stabilizer Optik & Elektronik
            if (!isFrontCamera) {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            }

            // Kunci 120fps hanya di mode VIDEO; biarkan mode FOTO menyerap cahaya maksimal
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
            }

            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            // ImageCapture HD Super Jernih & Tajam
            val imageBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
            val extImage = Camera2Interop.Extender(imageBuilder)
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
            extImage.setCaptureRequestOption(
                CaptureRequest.SHADING_MODE,
                CaptureRequest.SHADING_MODE_HIGH_QUALITY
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
            videoCapture = VideoCapture.withOutput(recorder)

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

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

                // Auto Bright Boost: Tambah +2 EV secara default agar tampilan & hasil foto selalu cerah
                val evState = camera.cameraInfo.exposureState
                val baseBoost = if (isFrontCamera) 3 else 2
                val targetEv = if (exposureIndex == 0) baseBoost else (exposureIndex + baseBoost)
                val clampedEv = targetEv.coerceIn(
                    evState.exposureCompensationRange.lower,
                    evState.exposureCompensationRange.upper
                )
                cameraControl?.setExposureCompensationIndex(clampedEv)

                if (isVideoMode && flashMode == ImageCapture.FLASH_MODE_ON) {
                    cameraControl?.enableTorch(true)
                } else {
                    cameraControl?.enableTorch(false)
                }

                if (!isVideoMode && isLivePhotoEnabled) {
                    livePhotoBuffer.startBuffering(videoCapture)
                } else {
                    livePhotoBuffer.stopBuffering()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun getMinZoom(): Float = cameraInfo?.zoomState?.value?.minZoomRatio ?: 0.6f
    fun getMaxZoom(): Float = cameraInfo?.zoomState?.value?.maxZoomRatio ?: 10.0f

    fun setSmoothZoom(zoomRatio: Float) {
        val clamped = zoomRatio.coerceIn(getMinZoom(), getMaxZoom())
        cameraControl?.setZoomRatio(clamped)
    }

    fun setExposure(index: Int) {
        val range = cameraInfo?.exposureState?.exposureCompensationRange ?: return
        val boosted = (index + 2).coerceIn(range.lower, range.upper)
        cameraControl?.setExposureCompensationIndex(boosted)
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
                    // Terapkan Smart HDR Shadow Lift & Color Grading iPhone (berlaku untuk Foto biasa & Live Photo)
                    val gradedBitmap = ColorGradingProcessor.applyIphoneTone(bitmap, filterType)
                    image.close()

                    val jpegStream = ByteArrayOutputStream()
                    gradedBitmap.compress(Bitmap.CompressFormat.JPEG, 98, jpegStream)
                    val jpegBytes = jpegStream.toByteArray()

                    if (isLivePhotoOn) {
                        livePhotoBuffer.saveAsMotionPhoto(jpegBytes, baseName) { hasMotion ->
                            livePhotoBuffer.startBuffering(videoCapture)
                            onSaved()
                            Toast.makeText(
                                context,
                                if (hasMotion) "Live Photo HD Cerah Tersimpan" else "Foto HD Cerah Tersimpan",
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
                    Toast.makeText(context, "Video Stabil Tersimpan", Toast.LENGTH_SHORT).show()
                }
            }
    }
}
