package com.example.liquidcam.camera

import android.graphics.*

object ColorGradingProcessor {

    fun applyIphoneTone(source: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val contrast = 1.08f
        val brightness = 8f
        val translate = (-.5f * contrast + .5f) * 255f + brightness

        val colorMatrix = ColorMatrix(
            floatArrayOf(
                contrast * 1.03f, 0f, 0f, 0f, translate + 3f,
                0f, contrast * 1.01f, 0f, 0f, translate + 1f,
                0f, 0f, contrast * 0.96f, 0f, translate - 2f,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val saturationMatrix = ColorMatrix().apply {
            setSaturation(1.12f)
        }
        colorMatrix.postConcat(saturationMatrix)

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)

        return output
    }
}