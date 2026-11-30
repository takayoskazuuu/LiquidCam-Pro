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
        isVideoMode: Boolean = false
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val previewBuilder = Preview.Builder()
            val extPreview = Camera2Interop.Extender(previewBuilder)

            // Stabilizer Optik & Elektronik selalu aktif
            extPreview.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )
            extPreview.setCaptureRequestOption(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
            )

            // 120fps HANYA dikunci di mode VIDEO agar mode FOTO tidak gelap/berbintik di dalam ruangan
            if (isVideoMode) {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(60, 120)
                )
            } else {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            // ImageCapture HD dengan Noise Reduction & Edge Sharpening maksimal
            val imageBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            val extImage = Camera2Interop.Extender(imageBuilder)
            extImage.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_HIGH_QUALITY
            )
            extImage.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            )
            imageCapture = imageBuilder.build()

            // VideoCapture: gunakan HD (720p) untuk buffer Live Photo agar ringan, UHD/FHD untuk Video utama
            val qualitySelector = if (isVideoMode) {
                QualitySelector.fromOrderedList(
                    listOf(Quality.UHD, Quality.FHD, Quality.HD),
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)
                )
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

    fun setSmoothZoom(zoomRatio: Float) {
        val minZoom = cameraInfo?.zoomState?.value?.minZoomRatio ?: 1.0f
        val maxZoom = cameraInfo?.zoomState?.value?.maxZoomRatio ?: 8.0f
        cameraControl?.setZoomRatio(zoomRatio.coerceIn(minZoom, maxZoom))
    }

    fun takePhotoWithGrading(isLivePhotoOn: Boolean, onSaved: () -> Unit) {
        val imageCapture = imageCapture ?: return
        val baseName = "IPCAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"

        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToBitmap(image)
                    val gradedBitmap = ColorGradingProcessor.applyIphoneTone(bitmap)
                    image.close()

                    val jpegStream = ByteArrayOutputStream()
                    gradedBitmap.compress(Bitmap.CompressFormat.JPEG, 96, jpegStream)
                    val jpegBytes = jpegStream.toByteArray()

                    if (isLivePhotoOn) {
                        livePhotoBuffer.saveAsMotionPhoto(jpegBytes, baseName) { hasMotion ->
                            livePhotoBuffer.startBuffering(videoCapture)
                            onSaved()
                            Toast.makeText(
                                context,
                                if (hasMotion) "Live Photo Tersimpan (Tahan di Galeri)" else "Foto HD Tersimpan",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        saveStandardJpeg(jpegBytes, baseName)
                        onSaved()
                        Toast.makeText(context, "Foto HD Tersimpan", Toast.LENGTH_SHORT).show()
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
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/LiquidCam")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(jpegBytes) }
        }
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val matrix = Matrix().apply {
            postRotate(image.imageInfo.rotationDegrees.toFloat())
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
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/LiquidCam")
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
                    Toast.makeText(context, "Video 2K Stabil Tersimpan", Toast.LENGTH_SHORT).show()
                }
            }
    }
}
