package com.example.liquidcam.camera

import android.graphics.*
import kotlin.math.pow

object ColorGradingProcessor {

    /**
     * Memproses foto dengan Smart HDR Shadow Lift, Clarity HD, dan Tone Cerah khas iPhone
     */
    fun applyIphoneTone(source: Bitmap, filterType: String = "ASLI"): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        // 1. Buat Lookup Table (LUT) Kurva Gamma & Shadow Lift (Smart HDR)
        // Mengangkat area gelap secara halus tanpa membakar area terang (highlight)
        val gammaLut = IntArray(256) { i ->
            val normalized = i / 255.0
            // Kurva gamma 0.78 mengangkat shadow secara signifikan seperti Smart HDR iPhone
            val lifted = normalized.pow(0.78)
            // Tambahkan sedikit S-Curve lembut agar tetap berdimensi dan tidak pudar
            val sCurve = lifted * lifted * (3.0 - 2.0 * lifted)
            val blended = (lifted * 0.72 + sCurve * 0.28)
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

        // 2. Terapkan Color Matrix sesuai pilihan Filter & Kehangatan Warna iPhone
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val colorMatrix = when (filterType) {
            "CERAH" -> ColorMatrix(
                floatArrayOf(
                    1.08f, 0f, 0f, 0f, 12f,
                    0f, 1.07f, 0f, 0f, 10f,
                    0f, 0f, 1.04f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "HANGAT" -> ColorMatrix(
                floatArrayOf(
                    1.10f, 0f, 0f, 0f, 10f,
                    0f, 1.04f, 0f, 0f, 5f,
                    0f, 0f, 0.92f, 0f, -2f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            "DRAMATIS" -> ColorMatrix(
                floatArrayOf(
                    1.16f, 0f, 0f, 0f, -4f,
                    0f, 1.14f, 0f, 0f, -4f,
                    0f, 0f, 1.12f, 0f, -2f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            else -> ColorMatrix( // "ASLI" (Natural Cerah & Clean Skin Tone khas iPhone)
                floatArrayOf(
                    1.05f, 0f, 0f, 0f, 8f,
                    0f, 1.04f, 0f, 0f, 6f,
                    0f, 0f, 1.00f, 0f, 3f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        val saturation = ColorMatrix().apply {
            setSaturation(if (filterType == "DRAMATIS") 1.18f else 1.12f)
        }
        colorMatrix.postConcat(saturation)

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(liftedBitmap, 0f, 0f, paint)
        liftedBitmap.recycle()

        return output
    }
}
