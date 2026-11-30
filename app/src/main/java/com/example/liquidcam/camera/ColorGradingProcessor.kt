package com.example.liquidcam.camera

import android.graphics.*
import kotlin.math.pow

object ColorGradingProcessor {

    /**
     * Memproses foto dengan Smart HDR Shadow Lift, Clarity HD (Unsharp Mask),
     * dan Color Grading Cerah Mewah ala iPhone hasil edit profesional
     */
    fun applyIphoneTone(source: Bitmap, filterType: String = "ASLI"): Bitmap {
        val width = source.width
        val height = source.height

        // 1. Smart HDR Lookup Table: angkat shadow gelap dengan halus, jaga highlight tetap bersih
        val gammaLut = IntArray(256) { i ->
            val norm = i / 255.0
            val lifted = norm.pow(0.72)
            val sCurve = lifted * lifted * (3.0 - 2.0 * lifted)
            val blended = (lifted * 0.78 + sCurve * 0.22)
            (blended * 255.0).toInt().coerceIn(0, 255)
        }

        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        for (idx in pixels.indices) {
            val c = pixels[idx]
            val a = (c ushr 24) and 0xFF
            val r = gammaLut[(c ushr 16) and 0xFF]
            val g = gammaLut[(c ushr 8) and 0xFF]
            val b = gammaLut[c and 0xFF]
            pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        val liftedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        liftedBitmap.setPixels(pixels, 0, width, 0, 0, width, height)

        // 2. Terapkan Tone & Color Grading ala iPhone
        val gradedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(gradedBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val colorMatrix = when (filterType) {
            "CERAH" -> ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 18f,
                    0f, 1.10f, 0f, 0f, 15f,
                    0f, 0f, 1.06f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "HANGAT" -> ColorMatrix(
                floatArrayOf(
                    1.14f, 0f, 0f, 0f, 14f,
                    0f, 1.06f, 0f, 0f, 8f,
                    0f, 0f, 0.94f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "DRAMATIS" -> ColorMatrix(
                floatArrayOf(
                    1.18f, 0f, 0f, 0f, 2f,
                    0f, 1.15f, 0f, 0f, 2f,
                    0f, 0f, 1.14f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            else -> ColorMatrix( // "ASLI" - Natural Cerah Jernih & Kulit Bersih ala iPhone
                floatArrayOf(
                    1.08f, 0f, 0f, 0f, 14f,
                    0f, 1.07f, 0f, 0f, 11f,
                    0f, 0f, 1.03f, 0f, 6f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        val satMatrix = ColorMatrix().apply {
            setSaturation(if (filterType == "DRAMATIS") 1.22f else 1.15f)
        }
        colorMatrix.postConcat(satMatrix)

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(liftedBitmap, 0f, 0f, paint)
        liftedBitmap.recycle()

        // 3. Clarity HD (High-Pass Unsharp Detail) agar hasil foto tajam & jelas seperti di-edit
        return applyClaritySharpen(gradedBitmap, amount = 0.28f)
    }

    private fun applyClaritySharpen(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8) return src

        val smallW = (w / 4).coerceAtLeast(1)
        val smallH = (h / 4).coerceAtLeast(1)

        // Buat versi blur halus lalu perbesar kembali untuk mengekstrak detail mikro
        val blurredSmall = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val blurred = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        blurredSmall.recycle()

        val srcPixels = IntArray(w * h)
        val blurPixels = IntArray(w * h)
        src.getPixels(srcPixels, 0, w, 0, 0, w, h)
        blurred.getPixels(blurPixels, 0, w, 0, 0, w, h)
        blurred.recycle()

        for (i in srcPixels.indices) {
            val s = srcPixels[i]
            val b = blurPixels[i]

            val a = (s ushr 24) and 0xFF
            val sr = (s ushr 16) and 0xFF
            val sg = (s ushr 8) and 0xFF
            val sb = s and 0xFF

            val br = (b ushr 16) and 0xFF
            val bg = (b ushr 8) and 0xFF
            val bb = b and 0xFF

            val r = (sr + (sr - br) * amount).roundToByte()
            val g = (sg + (sg - bg) * amount).roundToByte()
            val bl = (sb + (sb - bb) * amount).roundToByte()

            srcPixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or bl
        }

        val sharpBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        sharpBitmap.setPixels(srcPixels, 0, w, 0, 0, w, h)
        src.recycle()
        return sharpBitmap
    }

    private fun Float.roundToByte(): Int = kotlin.math.round(this).toInt().coerceIn(0, 255)
}
