package com.example.kalorihesaplaycs

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.math.max
import kotlin.math.roundToInt

data class AiFoodItem(
    val name: String,
    val grams: Int,
    val kcalPer100g: Int,
    val calories: Int
)

data class AiFoodResult(
    val name: String,
    val calories: Int,
    val portion: String,
    val items: List<AiFoodItem> = emptyList(),
    val confidence: String = "medium",
    val fromLabel: Boolean = false,
    val cookingMethod: String = "",
    val estimationNote: String = ""
)

object GeminiFoodHelper {

    private const val TAG = "GeminiFoodHelper"
    private const val AI_INPUT_MAX_SIZE = 1280

    private val candidateModels = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite"
    )

    @Volatile
    private var preferredModel: String? = null

    private val ingredientItemSchema = Schema.obj(
        description = "Tabaktaki veya içecekteki tek bir gıda bileşeni",
        properties = mapOf(
            "name" to Schema.string(description = "Bileşenin kısa Türkçe adı (örn: Izgara tavuk göğsü, Tereyağlı pirinç pilavı)"),
            "grams" to Schema.integer(description = "Pişmiş/tüketilmeye hazır tahmini ağırlık (gram veya ml, tam sayı)"),
            "kcalPer100g" to Schema.integer(description = "Bu bileşenin pişmiş/tüketilmeye hazır hali için 100g/100ml kalorisi (0-900 arası)")
        )
    )

    private val foodResponseSchema = Schema.obj(
        properties = mapOf(
            "isFood" to Schema.boolean(description = "Fotoğrafta yiyecek veya içecek olup olmadığı"),
            "hasVisibleCalorieLabel" to Schema.boolean(description = "Fotoğrafta doğrudan okunabilir kalori/besin değeri yazısı var mı"),
            "visibleLabelCalories" to Schema.integer(description = "Etikette okunan toplam tüketilen porsiyon kalorisi; etiket yoksa 0"),
            "visualScaleCues" to Schema.string(description = "Tabak, kase, çatal, bardak, el veya ambalaj boyutuna göre porsiyon ölçeği çıkarımı"),
            "cookingMethod" to Schema.string(description = "Pişirme veya hazırlama yöntemi (ızgara, haşlama, kızartma, fırın, tereyağlı, paketli vb.)"),
            "items" to Schema.array(
                description = "Görünen her bir gıda bileşeni (en az 1 öğe; yiyecek yoksa boş dizi)",
                items = ingredientItemSchema
            ),
            "name" to Schema.string(description = "Yemeğin kısa ve net Türkçe adı"),
            "portion" to Schema.string(description = "Toplam porsiyon özeti (örn: 1 orta tabak, yaklaşık 340 g)"),
            "confidence" to Schema.enumeration(
                values = listOf("high", "medium", "low"),
                description = "Tahmin güven seviyesi: high (etiket/net porsiyon), medium (normal yemek fotosu), low (kırpılmış/belirsiz/gizli içerik)"
            ),
            "estimationNote" to Schema.string(description = "Kullanıcıya 1 kısa Türkçe cümleyle ana varsayım notu")
        )
    )

    private val systemInstructionContent = content {
        text(
            """
            Sen TürKomp ve USDA besin değerleri veritabanlarına hakim, klinik düzeyde titiz bir Türk beslenme uzmanısın.
            Görevin: Fotoğraftaki yiyecek veya içeceğin kalorisini rastgele tahmin etmek değil, adım adım ve fiziksel olarak tutarlı biçimde hesaplamaktır.

            ZORUNLU KURALLAR:
            1. ETİKET KONTROLÜ:
               - Fotoğrafta doğrudan okunabilen bir kalori veya besin değeri tablosu varsa hasVisibleCalorieLabel=true yap ve etiketteki tüketilen porsiyon kalorisini visibleLabelCalories alanına yaz.
               - 100 g/100 ml değeri ile tüm paket veya 1 porsiyon değerini ASLA karıştırma.

            2. ÖLÇEK VE PORSİYON KALİBRASYONU (Etiket yoksa):
               - Önce visualScaleCues alanında tabak çapı (~24-26 cm yemek tabağı, ~18 cm pasta tabağı), kase (~250-300 ml), su bardağı (~200 ml), çatal/kaşık, el veya paket gibi görsel referansları tespit et.
               - Fotoğraf yakın çekim veya kırpılmışsa (tabak kenarı görünmüyorsa) porsiyonu abartma; gerçekçi standart 1 porsiyon referansı kullan ve confidence değerini "low" veya "medium" yap.

            3. MALZEME AYRIŞTIRMA VE PİŞMİŞ AĞIRLIK KURALI:
               - Yemeği mutlaka alt bileşenlerine ayır (et/tavuk/balık, pilav/makarna/ekmek/hamur, sebze/salata, sos/peynir/tatlı).
               - ÇOK ÖNEMLİ: Pilav, makarna, bakliyat, et gibi yiyeceklerin gramajını PİŞMİŞ/TÜKETİLMEYE HAZIR ağırlık olarak yaz ve kcalPer100g değerini de PİŞMİŞ 100g değerinden ver! (Örn: pişmiş sade pirinç pilavı ~130 kcal/100g, tereyağlı pilav ~165-185 kcal/100g; asla kuru pirinç değeri olan 360 kcal/100g'ı pişmiş gramla çarpma.)
               - Yağ/sos çift sayımı YAPMA: Eğer pişirme yağını yemeğin kcalPer100g değerine dahil ettiysen (örn. tereyağlı pilav 175 kcal/100g veya kızarmış patates 300 kcal/100g), ayrıca ikinci kez ekstra yağ satırı ekleme. Sadece belirgin ayrı sos/salata yağı/tereyağı varsa ayrı satır ekle (1 yemek kaşığı yağ ≈ 10-12 g, 884 kcal/100g).

            4. REFERANS KALORİ YOĞUNLUKLARI (100g / 100ml, pişmiş/hazır):
               - Izgara/haşlama tavuk göğsü: 155-170 | Tavuk but/kanat derili: 210-260 | Köfte/dana ızgara: 220-260 | Et döner: 240-280 | Somon ızgara: 205
               - Pişmiş sade pirinç pilavı: 130 | Tereyağlı pilav: 165-185 | Bulgur pilavı: 120-145 | Pişmiş sade makarna: 135-150 | Soslu makarna: 160-200
               - Mercimek/ezogelin çorbası: 65-80 (1 kase ~250 ml ≈ 170-200 kcal) | Sulu ev yemekleri (kuru fasulye, nohut, etli sebze): 100-140
               - Beyaz/tam buğday ekmek: 250-265 (1 dilim ≈ 30g) | Lahmacun/pide: 230-265 (1 lahmacun ≈ 140-160g) | Simit: 290-310 (1 adet ≈ 100g) | Börek: 280-340
               - Kızarmış patates: 285-315 | Fırın/haşlama patates: 85-110 | Yağsız salata: 25-35
               - Haşlanmış yumurta: 155 (1 orta boy ≈ 50g → ~78 kcal) | Menemen: 115-140 | Yoğurt: 60-70 | Beyaz peynir: 265-305 | Kaşar: 350-380
               - Baklava/şerbetli tatlı: 400-440 | Sütlü tatlı: 135-170 | Bisküvi/kek/çikolata: 450-540 | Kuruyemiş: 580-650
               - Şekersiz çay/kahve: 1-3 | Sütlü latte (şekersiz): 45-55 | Şekerli gazlı içecek: 42 | Ayran: 38

            5. FİZİKSEL SINIRLAR VE KULLANICI İPUCU:
               - Hiçbir gıda saf yağın (900 kcal/100g) üstünde olamaz.
               - Kullanıcı ek ipucu verdiyse (gramaj, pişirme yöntemi, şekersiz/yağsız, yemeğin içeriği vb.) o bilgiyi kesin doğru kabul et ve hesabı ona göre uyarla.
               - Fotoğrafta yiyecek veya içecek yoksa isFood=false, items=[] döndür.
            """.trimIndent()
        )
    }

    suspend fun analyzeFood(
        bitmap: Bitmap,
        userHint: String = ""
    ): Result<AiFoodResult> = withContext(Dispatchers.IO) {
        val resized = resizeBitmap(bitmap, AI_INPUT_MAX_SIZE)
        val ai = Firebase.ai(backend = GenerativeBackend.googleAI())
        val config = generationConfig {
            temperature = 0.2f
            responseMimeType = "application/json"
            responseSchema = foodResponseSchema
        }

        val cleanHint = userHint.trim()
        val userPrompt = buildString {
            append("Bu fotoğraftaki yiyecek veya içeceği kurallara göre ayrıntılı analiz et.")
            if (cleanHint.isNotEmpty()) {
                append("\nKullanıcının verdiği ek bilgi (kesin doğru kabul et): \"$cleanHint\"")
            }
        }

        val inputContent = content {
            image(resized)
            text(userPrompt)
        }

        val modelsToTry = orderWithPreferred(candidateModels)
        var lastError: Throwable? = null

        for ((index, modelName) in modelsToTry.withIndex()) {
            try {
                val model = ai.generativeModel(
                    modelName = modelName,
                    generationConfig = config,
                    systemInstruction = systemInstructionContent
                )
                val response = model.generateContent(inputContent)
                val rawText = response.text.orEmpty()

                val parsedResult = parseAndCalculateResult(rawText)
                if (parsedResult.isSuccess) {
                    preferredModel = modelName
                    val value = parsedResult.getOrThrow()
                    Log.d(
                        TAG,
                        "$modelName analiz: ${value.name} (${value.calories} kcal, items=${value.items.size}, fromLabel=${value.fromLabel}, conf=${value.confidence})"
                    )
                    return@withContext parsedResult
                }

                val err = parsedResult.exceptionOrNull()
                if (err is NonFoodException) {
                    preferredModel = modelName
                    return@withContext Result.failure(err)
                }

                lastError = err
                if (index + 1 < modelsToTry.size) {
                    delay(400L)
                    continue
                }
                return@withContext parsedResult
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "$modelName hata verdi: ${e.message}", e)
                val shouldRetryNext = index + 1 < modelsToTry.size && isRetryableError(e)
                if (shouldRetryNext) {
                    delay(500L)
                    continue
                }
                break
            }
        }

        Result.failure(Exception(mapErrorMessage(lastError)))
    }

    internal fun parseAndCalculateResult(rawResponseText: String): Result<AiFoodResult> {
        val cleaned = rawResponseText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        if (cleaned.isEmpty()) {
            return Result.failure(IllegalStateException("Yapay zeka boş yanıt döndürdü."))
        }

        val root = try {
            JSONObject(cleaned)
        } catch (e: Exception) {
            return Result.failure(IllegalStateException("Yapay zeka yanıtı okunamadı.", e))
        }

        val isFood = root.optBoolean("isFood", false)
        if (!isFood) {
            return Result.failure(NonFoodException("Fotoğrafta yiyecek veya içecek tespit edilemedi."))
        }

        val hasVisibleLabel = root.optBoolean("hasVisibleCalorieLabel", false)
        val visibleLabelCalories = root.optInt("visibleLabelCalories", 0)
        val cookingMethod = root.optString("cookingMethod").trim()
        val rawConfidence = root.optString("confidence", "medium").trim().lowercase()
        val estimationNote = root.optString("estimationNote").trim()

        val parsedItems = mutableListOf<AiFoodItem>()
        val itemsArray = root.optJSONArray("items")
        if (itemsArray != null) {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val itemName = obj.optString("name").trim()
                val grams = obj.optInt("grams", 0).coerceIn(0, 3000)
                val kcalPer100g = obj.optInt("kcalPer100g", 0).coerceIn(0, 900)
                if (itemName.isEmpty() || grams <= 0) continue

                val computedCalories = ((grams * kcalPer100g) / 100.0).roundToInt().coerceAtLeast(0)
                parsedItems.add(
                    AiFoodItem(
                        name = itemName,
                        grams = grams,
                        kcalPer100g = kcalPer100g,
                        calories = computedCalories
                    )
                )
            }
        }

        val itemsTotalCalories = parsedItems.sumOf { it.calories }
        val useLabelCalories = hasVisibleLabel && visibleLabelCalories in 1..6000
        val finalCalories = when {
            useLabelCalories -> visibleLabelCalories
            itemsTotalCalories > 0 -> itemsTotalCalories
            else -> root.optInt("calories", 0)
        }

        if (finalCalories <= 0) {
            return Result.failure(
                IllegalArgumentException("Kalori tahmini yapılamadı, daha net bir fotoğraf veya ipucu deneyin.")
            )
        }

        val name = root.optString("name").trim().ifBlank {
            parsedItems.firstOrNull()?.name ?: "Bilinmeyen Yemek"
        }

        val totalGrams = parsedItems.sumOf { it.grams }
        val portion = root.optString("portion").trim().ifBlank {
            if (totalGrams > 0) "yaklaşık $totalGrams g" else ""
        }

        val confidence = when {
            useLabelCalories -> "high"
            rawConfidence in listOf("high", "medium", "low") -> rawConfidence
            else -> "medium"
        }

        return Result.success(
            AiFoodResult(
                name = name,
                calories = finalCalories,
                portion = portion,
                items = parsedItems,
                confidence = confidence,
                fromLabel = useLabelCalories,
                cookingMethod = cookingMethod,
                estimationNote = estimationNote
            )
        )
    }

    private class NonFoodException(message: String) : IllegalArgumentException(message)

    private fun orderWithPreferred(models: List<String>): List<String> {
        val pref = preferredModel ?: return models
        if (!models.contains(pref)) return models
        return listOf(pref) + models.filter { it != pref }
    }

    private fun isRetryableError(e: Throwable): Boolean {
        if (e is SocketTimeoutException) return true
        val msg = e.message.orEmpty().lowercase()
        return msg.contains("404") ||
            msg.contains("not found") ||
            msg.contains("429") ||
            msg.contains("quota") ||
            msg.contains("resource_exhausted") ||
            msg.contains("500") ||
            msg.contains("503") ||
            msg.contains("unavailable") ||
            msg.contains("overloaded") ||
            msg.contains("timeout")
    }

    private fun mapErrorMessage(e: Throwable?): String {
        if (e == null) return "Fotoğraf analiz edilemedi, lütfen tekrar deneyin."
        if (e is NonFoodException) return e.message ?: "Fotoğrafta yiyecek veya içecek tespit edilemedi."
        if (e is FirebaseNetworkException || (e is IOException && e !is SocketTimeoutException)) {
            return "İnternet bağlantısı sağlanamadı, tekrar deneyin."
        }
        if (e is SocketTimeoutException) {
            return "Yapay zeka sunucusu çok yavaş yanıt verdi. Lütfen tekrar deneyin."
        }
        val msg = e.message.orEmpty().lowercase()
        return when {
            msg.contains("app check") ->
                "Firebase App Check doğrulanamadı. Logcat'teki debug token'ı Firebase Console > App Check > Manage debug tokens bölümüne ekleyin."
            msg.contains("429") || msg.contains("quota") || msg.contains("resource_exhausted") ->
                "Çok fazla istek gönderildi. Lütfen biraz bekleyip tekrar deneyin."
            msg.contains("503") || msg.contains("unavailable") || msg.contains("overloaded") ->
                "Yapay zeka sunucusu şu an çok yoğun. Lütfen birkaç saniye sonra tekrar deneyin."
            msg.contains("api has not been used") || msg.contains("not enabled") || msg.contains("403") || msg.contains("permission") ->
                "Firebase AI Logic servisi henüz aktif değil. Firebase Console > AI Logic bölümünden etkinleştirin."
            msg.contains("network") || msg.contains("unable to resolve host") ->
                "İnternet bağlantısı sağlanamadı, tekrar deneyin."
            else -> "Fotoğraf analiz edilemedi, lütfen tekrar deneyin."
        }
    }

    private fun resizeBitmap(source: Bitmap, maxSize: Int): Bitmap {
        val longestSide = max(source.width, source.height)
        if (longestSide <= maxSize) return source
        val scale = maxSize.toFloat() / longestSide
        val newWidth = (source.width * scale).roundToInt().coerceAtLeast(1)
        val newHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }
}
