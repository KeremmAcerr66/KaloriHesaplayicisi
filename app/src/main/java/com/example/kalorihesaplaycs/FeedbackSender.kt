package com.example.kalorihesaplaycs

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object FeedbackSender {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun sendFeedback(
        message: String,
        userEmail: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val accessKey = BuildConfig.WEB3FORMS_ACCESS_KEY
        if (accessKey.isBlank()) {
            return@withContext false to "Geri bildirim servisi yapılandırılmamış."
        }

        try {
            val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"
            val senderLine = if (userEmail.isNotBlank()) "\nKullanıcı: $userEmail" else ""
            val bodyJson = JSONObject().apply {
                put("access_key", accessKey)
                put("subject", "Kalori Takip Yeni Geri Bildirim")
                put("from_name", "Kalori Takip Uygulaması")
                put(
                    "message",
                    "$message\n\n---\nUygulama: Kalori Takip v${BuildConfig.VERSION_NAME}$senderLine\nCihaz: $deviceInfo"
                )
            }

            val request = Request.Builder()
                .url("https://api.web3forms.com/submit")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .addHeader("Accept", "application/json")
                .addHeader(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .addHeader("Origin", "http://localhost")
                .addHeader("Referer", "http://localhost/")
                .build()

            client.newCall(request).execute().use { resp ->
                val respStr = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(respStr) }.getOrNull()
                val ok = resp.isSuccessful && (json?.optBoolean("success", false) == true)

                if (ok) {
                    true to "Geri bildirimin gönderildi, teşekkürler!"
                } else {
                    val serverMsg = json?.optString("message").orEmpty()
                    val detail = if (serverMsg.isNotEmpty()) serverMsg else "HTTP ${resp.code}"
                    false to "Gönderilemedi ($detail)."
                }
            }
        } catch (e: Exception) {
            false to "Bağlantı hatası: ${e.message}"
        }
    }
}
