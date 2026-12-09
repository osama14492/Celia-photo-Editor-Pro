package com.celia.photoeditor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

object LayerRenderer {
    fun render(project: EditorProject, source: Bitmap): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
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
            canvas.drawText(layer.content, x, y, paint)
            canvas.restore()
        }
        return result
    }
}
