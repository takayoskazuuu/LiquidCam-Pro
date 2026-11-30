package com.example.liquidcam.camera

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.camera.video.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File

class LivePhotoBuffer(private val context: Context) {

    private var activeRecording: Recording? = null
    private var lastCompletedClip: File? = null
    private var currentRecordingFile: File? = null
    private var bufferJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun startBuffering(videoCapture: VideoCapture<Recorder>?) {
        stopBuffering()
        if (videoCapture == null) return

        bufferJob = scope.launch {
            while (isActive) {
                val tempFile = File(context.cacheDir, "live_seg_${System.currentTimeMillis()}.mp4")
                currentRecordingFile = tempFile
                val finalizedDeferred = CompletableDeferred<Boolean>()

                val outputOptions = FileOutputOptions.Builder(tempFile).build()
                val rec = videoCapture.output
                    .prepareRecording(context, outputOptions)
                    .start(ContextCompat.getMainExecutor(context)) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            if (!event.hasError() && tempFile.exists() && tempFile.length() > 2048) {
                                lastCompletedClip?.delete()
                                lastCompletedClip = tempFile
                            }
                            finalizedDeferred.complete(true)
                        }
                    }

                activeRecording = rec
                delay(2200) // Durasi klip Live Photo standar 2.2 detik
                try {
                    rec.stop()
                } catch (_: Exception) {}
                withTimeoutOrNull(1500) { finalizedDeferred.await() }
            }
        }
    }

    /**
     * Menyuntikkan klip video MP4 ke dalam JPEG dengan Dual Metadata:
     * 1. Google MotionPhoto V1 (GCamera:MotionPhoto) -> untuk Google Photos
     * 2. Android/Xiaomi MicroVideo (GCamera:MicroVideo) -> untuk Galeri MIUI/HyperOS & TikTok Foto Live
     */
    fun saveAsMotionPhoto(jpegBytes: ByteArray, baseFileName: String, onDone: (Boolean) -> Unit) {
        scope.launch {
            delay(900) // Tangkap gerakan 0.9 detik sesudah tombol jepret ditekan
            try {
                activeRecording?.stop()
            } catch (_: Exception) {}
            delay(450) // Tunggu penulisan moov atom MP4 selesai sempurna

            val videoFile = currentRecordingFile?.takeIf { it.exists() && it.length() > 2048 }
                ?: lastCompletedClip?.takeIf { it.exists() && it.length() > 2048 }

            val hasVideo = (videoFile != null)
            val finalBytes: ByteArray = if (hasVideo) {
                val videoBytes = videoFile!!.readBytes()
                embedDualLivePhotoMetadata(jpegBytes, videoBytes)
            } else {
                jpegBytes
            }

            // Gunakan awalan MVIMG_ agar Galeri HP & TikTok otomatis mengenali sebagai Live Photo
            val liveFileName = if (hasVideo) {
                baseFileName.replace("IPCAM_", "MVIMG_")
            } else {
                baseFileName
            }

            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, liveFileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera")
                }
            }

            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                contentValues
            )

            uri?.let {
                context.contentResolver.openOutputStream(it)?.use { out ->
                    out.write(finalBytes)
                }
            }

            withContext(Dispatchers.Main) {
                onDone(hasVideo)
            }
        }
    }

    private fun embedDualLivePhotoMetadata(jpegBytes: ByteArray, videoBytes: ByteArray): ByteArray {
        val videoSize = videoBytes.size
        val xmpHeader = "http://ns.adobe.com/xap/1.0/\u0000"
        val xmpXml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                  xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                  xmlns:Container="http://ns.google.com/photos/1.0/container/"
                  xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                  xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                  GCamera:MotionPhoto="1"
                  GCamera:MotionPhotoVersion="1"
                  GCamera:MotionPhotoPresentationTimestampUs="1000000"
                  GCamera:MicroVideo="1"
                  GCamera:MicroVideoVersion="1"
                  GCamera:MicroVideoOffset="$videoSize"
                  GCamera:MicroVideoPresentationTimestampUs="1000000"
                  MiCamera:XMPMeta="true">
                  <Container:Directory>
                    <rdf:Seq>
                      <rdf:li rdf:parseType="Resource">
                        <Item:Mime>image/jpeg</Item:Mime>
                        <Item:Semantic>Primary</Item:Semantic>
                      </rdf:li>
                      <rdf:li rdf:parseType="Resource">
                        <Item:Mime>video/mp4</Item:Mime>
                        <Item:Semantic>MotionPhoto</Item:Semantic>
                        <Item:Length>$videoSize</Item:Length>
                      </rdf:li>
                    </rdf:Seq>
                  </Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val payload = xmpHeader.toByteArray(Charsets.UTF_8) + xmpXml.toByteArray(Charsets.UTF_8)
        val segmentLength = payload.size + 2

        val out = ByteArrayOutputStream()
        // Tulis SOI marker JPEG (0xFF, 0xD8)
        out.write(jpegBytes, 0, 2)
        // Sisipkan APP1 XMP Segment (0xFF, 0xE1)
        out.write(0xFF)
        out.write(0xE1)
        out.write((segmentLength shr 8) and 0xFF)
        out.write(segmentLength and 0xFF)
        out.write(payload)
        // Tulis sisa data gambar JPEG
        out.write(jpegBytes, 2, jpegBytes.size - 2)
        // Gabungkan data video MP4 di bagian akhir file
        out.write(videoBytes)

        return out.toByteArray()
    }

    fun stopBuffering() {
        bufferJob?.cancel()
        try {
            activeRecording?.stop()
        } catch (_: Exception) {}
        activeRecording = null
    }
}
