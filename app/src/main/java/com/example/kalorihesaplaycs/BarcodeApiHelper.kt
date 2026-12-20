package com.example.kalorihesaplaycs

import android.os.Handler
import android.os.Looper
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import kotlin.math.roundToInt

data class BarcodeProduct(
    val name: String,
    val calories: Int,
    val unit: String,
    val quantity: String,
    val isPer100: Boolean
)

object BarcodeApiHelper {

    private val client = OkHttpClient()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val liquidRegex = Regex("""\d+\s*(ml|cl|lt|l)\b""", RegexOption.IGNORE_CASE)

    fun fetchProduct(
        barcode: String,
        onSuccess: (BarcodeProduct) -> Unit,
        onError: (message: String) -> Unit
    ) {
        val url = "https://world.openfoodfacts.org/api/v2/product/$barcode.json?fields=product_name,product_name_tr,brands,quantity,nutriments"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "KaloriHesaplayiciAndroid/1.0")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                mainHandler.post {
                    onError("İnternet bağlantısı sağlanamadı, tekrar deneyin.")
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        mainHandler.post { onError("Ürün bilgisi alınamadı, tekrar deneyin.") }
                        return
                    }

                    val body = res.body?.string()
                    if (body.isNullOrEmpty()) {
                        mainHandler.post { onError("Sunucudan yanıt alınamadı.") }
                        return
                    }

                    try {
                        val json = JSONObject(body)
                        if (json.optInt("status", 0) != 1) {
                            mainHandler.post {
                                onError("Barkod ($barcode) veritabanında kayıtlı değil.")
                            }
                            return
                        }

                        val product = json.optJSONObject("product")
                        if (product == null) {
                            mainHandler.post { onError("Ürün detayı okunamadı.") }
                            return
                        }

                        val rawName = product.optString("product_name_tr").ifBlank {
                            product.optString("product_name")
                        }.ifBlank { "Bilinmeyen Ürün" }

                        val brand = product.optString("brands").substringBefore(",").trim()
                        val fullName = if (brand.isNotEmpty() && !rawName.contains(brand, ignoreCase = true)) {
                            "$brand $rawName"
                        } else {
                            rawName
                        }

                        val quantity = product.optString("quantity").trim()
                        val unit = if (liquidRegex.containsMatchIn(quantity)) "ml" else "g"

                        val nutriments = product.optJSONObject("nutriments")
                        var isPer100 = true
                        var kcal = nutriments?.optDouble("energy-kcal_100g", -1.0) ?: -1.0

                        if (kcal <= 0) {
                            kcal = nutriments?.optDouble("energy-kcal_serving", -1.0) ?: -1.0
                            if (kcal > 0) isPer100 = false
                        }
                        if (kcal <= 0) {
                            kcal = nutriments?.optDouble("energy-kcal", -1.0) ?: -1.0
                        }
                        if (kcal <= 0) {
                            val kj = nutriments?.optDouble("energy-kj_100g", -1.0) ?: -1.0
                            if (kj > 0) kcal = kj / 4.184
                        }

                        val finalCalories = if (kcal > 0) kcal.roundToInt() else 0
                        val result = BarcodeProduct(
                            name = fullName,
                            calories = finalCalories,
                            unit = unit,
                            quantity = quantity,
                            isPer100 = isPer100
                        )

                        mainHandler.post { onSuccess(result) }
                    } catch (_: Exception) {
                        mainHandler.post { onError("Ürün verisi işlenirken hata oluştu.") }
                    }
                }
            }
        })
    }
}