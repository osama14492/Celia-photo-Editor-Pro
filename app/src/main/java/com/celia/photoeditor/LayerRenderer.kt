package com.celia.photoeditor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface

object LayerRenderer {
    fun colorMatrix(brightness: Float, contrast: Float, saturation: Float, filter: String = "NONE"): FloatArray {
        val presetSaturation = when (filter) {
            "MONO" -> 0f
            "VIVID" -> (saturation * 1.3f).coerceIn(0f, 2f)
            "VINTAGE" -> (saturation * .78f).coerceIn(0f, 2f)
            "WARM", "COOL" -> (saturation * 1.08f).coerceIn(0f, 2f)
            else -> saturation.coerceIn(0f, 2f)
        }
        val saturationMatrix = ColorMatrix().apply { setSaturation(presetSaturation) }
        val tintMatrix = when (filter) {
            "WARM" -> ColorMatrix(floatArrayOf(
                1.08f, 0f, 0f, 0f, 5f, 0f, 1.02f, 0f, 0f, 1f,
                0f, 0f, .90f, 0f, -3f, 0f, 0f, 0f, 1f, 0f
            ))
            "COOL" -> ColorMatrix(floatArrayOf(
                .92f, 0f, 0f, 0f, -2f, 0f, 1.02f, 0f, 0f, 1f,
                0f, 0f, 1.10f, 0f, 5f, 0f, 0f, 0f, 1f, 0f
            ))
            "VINTAGE" -> ColorMatrix(floatArrayOf(
                .90f, .05f, .02f, 0f, 10f, .03f, .86f, .04f, 0f, 5f,
                .02f, .04f, .72f, 0f, -2f, 0f, 0f, 0f, 1f, 0f
            ))
            else -> ColorMatrix()
        }
        saturationMatrix.postConcat(tintMatrix)
        val contrastValue = contrast.coerceIn(.5f, 2f)
        val offset = 128f * (1f - contrastValue)
        val contrastMatrix = ColorMatrix(floatArrayOf(
            contrastValue, 0f, 0f, 0f, offset,
            0f, contrastValue, 0f, 0f, offset,
            0f, 0f, contrastValue, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        ))
        val brightnessOffset = brightness.coerceIn(-100f, 100f) * 2.55f
        val brightnessMatrix = ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, brightnessOffset,
            0f, 1f, 0f, 0f, brightnessOffset,
            0f, 0f, 1f, 0f, brightnessOffset,
            0f, 0f, 0f, 1f, 0f
        ))
        saturationMatrix.postConcat(contrastMatrix)
        saturationMatrix.postConcat(brightnessMatrix)
        return saturationMatrix.array
    }

    fun render(project: EditorProject, source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val adjustmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(colorMatrix(project.brightness, project.contrast, project.saturation, project.filter)))
        }
        canvas.drawBitmap(source, 0f, 0f, adjustmentPaint)
        project.layers.filter { it.visible }.forEach { layer ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                textSize = (result.width.coerceAtMost(result.height) * .075f * layer.scale).coerceAtLeast(18f)
                setShadowLayer(5f, 2f, 2f, Color.BLACK)
            }
            val x = layer.x * result.width
            val y = layer.y * result.height
            canvas.save()
            canvas.rotate(layer.rotation, x, y)
            val metrics = paint.fontMetrics
            val centeredBaseline = y - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(layer.content, x, centeredBaseline, paint)
            canvas.restore()
        }
        return result
    }
}
