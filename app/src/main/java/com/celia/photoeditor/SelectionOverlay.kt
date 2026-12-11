package com.celia.photoeditor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.min

@Composable
fun SelectionOverlay(
    imageWidth: Int,
    imageHeight: Int,
    enabled: Boolean,
    onMaskReady: (Bitmap?) -> Unit,
    modifier: Modifier = Modifier,
    clearSignal: Int = 0
) {
    val strokes = remember(imageWidth, imageHeight) { mutableStateListOf<SnapshotStateList<Offset>>() }
    LaunchedEffect(clearSignal) {
        strokes.clear()
        onMaskReady(null)
    }

    Canvas(
        modifier.fillMaxSize().pointerInput(enabled, imageWidth, imageHeight, clearSignal) {
            if (!enabled) return@pointerInput
            fun toImagePoint(point: Offset): Offset {
                val scale = min(size.width / imageWidth.toFloat(), size.height / imageHeight.toFloat())
                val shownWidth = imageWidth * scale
                val shownHeight = imageHeight * scale
                val left = (size.width - shownWidth) / 2f
                val top = (size.height - shownHeight) / 2f
                return Offset(
                    ((point.x - left) / shownWidth).coerceIn(0f, 1f),
                    ((point.y - top) / shownHeight).coerceIn(0f, 1f)
                )
            }
            detectDragGestures(
                onDragStart = { start ->
                    strokes.add(mutableStateListOf(toImagePoint(start)))
                },
                onDrag = { change, _ ->
                    strokes.lastOrNull()?.add(toImagePoint(change.position))
                    change.consume()
                },
                onDragEnd = {
                    if (strokes.isNotEmpty()) {
                        val mask = Bitmap.createBitmap(imageWidth, imageHeight, Bitmap.Config.ARGB_8888)
                        val canvas = AndroidCanvas(mask)
                        canvas.drawColor(AndroidColor.BLACK)
                        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            color = AndroidColor.WHITE
                            style = AndroidPaint.Style.STROKE
                            strokeCap = AndroidPaint.Cap.ROUND
                            strokeJoin = AndroidPaint.Join.ROUND
                            strokeWidth = min(imageWidth, imageHeight) * 0.055f
                        }
                        strokes.forEach { points ->
                            if (points.size == 1) {
                                paint.style = AndroidPaint.Style.FILL
                                val p = points.first()
                                canvas.drawCircle(p.x * imageWidth, p.y * imageHeight, paint.strokeWidth / 2f, paint)
                                paint.style = AndroidPaint.Style.STROKE
                            } else if (points.size > 1) {
                                val path = android.graphics.Path()
                                points.forEachIndexed { index, point ->
                                    val x = point.x * imageWidth
                                    val y = point.y * imageHeight
                                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                canvas.drawPath(path, paint)
                            }
                        }
                        onMaskReady(mask)
                    }
                }
            )
        }
    ) {
        if (strokes.isNotEmpty()) {
            val scale = min(size.width / imageWidth.toFloat(), size.height / imageHeight.toFloat())
            val shownWidth = imageWidth * scale
            val shownHeight = imageHeight * scale
            val left = (size.width - shownWidth) / 2f
            val top = (size.height - shownHeight) / 2f
            strokes.forEach { points ->
                if (points.isNotEmpty()) {
                    val path = Path()
                    points.forEachIndexed { index, point ->
                        val x = left + point.x * shownWidth
                        val y = top + point.y * shownHeight
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, Color(0xFFFFD54F), style = Stroke(width = min(shownWidth, shownHeight) * 0.055f, cap = StrokeCap.Round))
                    points.forEach { point ->
                        drawCircle(Color(0x55FFD54F), radius = min(shownWidth, shownHeight) * 0.0275f,
                            center = Offset(left + point.x * shownWidth, top + point.y * shownHeight))
                    }
                }
            }
        }
    }
}
