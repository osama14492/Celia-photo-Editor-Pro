package com.celia.photoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Secure client bridge for CELIA's own AI gateway.
 * The provider API key must live on the server, never in the APK.
 * Contract: POST multipart/form-data field "image" to the configured URL;
 * respond with image bytes (PNG/JPEG).
 */
object CeliaAiService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = BuildConfig.CELIA_AI_REMOVE_BG_URL.isNotBlank()

    suspend fun removeBackground(context: Context, input: Bitmap): Bitmap = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.CELIA_AI_REMOVE_BG_URL.trim()
        require(endpoint.startsWith("https://")) {
            "خدمة CELIA AI غير مضبوطة. يلزم عنوان HTTPS لخادم الذكاء الاصطناعي."
        }
        val upload = File(context.cacheDir, "celia-ai-upload.jpg")
        FileOutputStream(upload).use { out ->
            check(input.compress(Bitmap.CompressFormat.JPEG, 94, out)) { "تعذر تجهيز الصورة" }
        }
        try {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("image", "celia-input.jpg", upload.asRequestBody("image/jpeg".toMediaType()))
                .build()
            val request = Request.Builder().url(endpoint).post(body).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("خدمة AI أعادت خطأ HTTP ${response.code}")
                val bytes = response.body?.bytes() ?: error("استجابة AI فارغة")
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("الخادم لم يُرجع صورة PNG/JPEG صالحة")
            }
        } finally {
            upload.delete()
        }
    }
}
