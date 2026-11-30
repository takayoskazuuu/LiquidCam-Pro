package com.example.liquidcam.camera

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.camera.video.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.File

class LivePhotoBuffer(private val context: Context) {

    private var activeBufferRecording: Recording? = null
    private var currentTempFile: File? = null
    private var bufferJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun startBuffering(videoCapture: VideoCapture<Recorder>?) {
        stopBuffering()
        if (videoCapture == null) return

        bufferJob = scope.launch {
            while (isActive) {
                val tempFile = File(context.cacheDir, "live_buf_${System.currentTimeMillis()}.mp4")
                currentTempFile = tempFile

                val fileOutput = FileOutputOptions.Builder(tempFile).build()
                val recording = videoCapture.output
                    .prepareRecording(context, fileOutput)
                    .start(ContextCompat.getMainExecutor(context)) {}

                activeBufferRecording = recording
                delay(3000)
                recording.stop()

                context.cacheDir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("live_buf_") && file != currentTempFile) {
                        file.delete()
                    }
                }
            }
        }
    }

    fun captureLiveClip(baseFileName: String) {
        scope.launch {
            delay(1500)
            activeBufferRecording?.stop()
            delay(250)

            val sourceFile = currentTempFile ?: return@launch
            if (!sourceFile.exists() || sourceFile.length() == 0L) return@launch

            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${baseFileName}_LIVE")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/LiquidCam")
                }
            }

            val uri = context.contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                contentValues
            )

            uri?.let { targetUri ->
                context.contentResolver.openOutputStream(targetUri)?.use { outStream ->
                    sourceFile.inputStream().use { inStream ->
                        inStream.copyTo(outStream)
                    }
                }
            }
        }
    }

    fun stopBuffering() {
        bufferJob?.cancel()
        activeBufferRecording?.stop()
        activeBufferRecording = null
    }
}