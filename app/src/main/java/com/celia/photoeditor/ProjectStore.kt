package com.celia.photoeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

object ProjectStore {
    private fun root(context: Context) = File(context.filesDir, "celia_projects").apply { mkdirs() }

    fun importImage(context: Context, uri: Uri, projectId: String): String {
        val file = File(root(context), "$projectId-source.jpg")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open selected image" }
            FileOutputStream(file).use { output -> input.copyTo(output) }
        }
        return file.name
    }


    fun storeBitmap(context: Context, bitmap: Bitmap, fileName: String): String {
        val safe = fileName.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val file = File(root(context), safe)
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Could not save processed image" }
        }
        return file.name
    }

    fun save(context: Context, project: EditorProject) {
        val file = File(root(context), "${project.id}.celia.json")
        file.writeText(ProjectJson.encode(project), Charsets.UTF_8)
    }

    fun delete(context: Context, project: EditorProject) {
        File(root(context), "${project.id}.celia.json").delete()
        File(root(context), project.imageFile).delete()
        project.layers.filter { it.kind == LayerKind.IMAGE }.forEach { layer -> File(root(context), layer.content).delete() }
    }

    fun list(context: Context): List<EditorProject> = root(context).listFiles()
        ?.filter { it.name.endsWith(".celia.json") }
        ?.mapNotNull { runCatching { ProjectJson.decode(it.readText()) }.getOrNull() }
        ?.sortedByDescending { it.updatedAt } ?: emptyList()

    fun loadBitmap(context: Context, imageFile: String): Bitmap? {
        val f = File(root(context), imageFile)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDimension / sampleSize > 4096) sampleSize *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(f.absolutePath, options) ?: return null
        val orientation = runCatching {
            ExifInterface(f).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        }
        if (matrix.isIdentity) return decoded
        val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (oriented !== decoded) decoded.recycle()
        return oriented
    }

    fun export(context: Context, project: EditorProject, bitmap: Bitmap): String {
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Celia" }
        val fileName = "$safeName-${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CeliaPhotoEditorPro")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create image in gallery")
            try {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)) { "JPEG export failed" }
                } ?: error("Could not open image output")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }
            return fileName
        }
        val outDir = File(context.getExternalFilesDir(null), "CeliaExports").apply { mkdirs() }
        val out = File(outDir, fileName)
        FileOutputStream(out).use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        return out.name
    }
}
