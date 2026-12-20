package com.example.kalorihesaplaycs

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

object AiResultCache {

    private const val TAG = "AiResultCache"
    private const val CACHE_FILE_NAME = "ai_food_result_cache.json"
    private const val CACHE_VERSION = 1
    private const val MAX_ENTRIES = 200

    private val lock = Any()
    private var loadedFromDisk = false
    private val memoryCache = LinkedHashMap<String, AiFoodResult>(32, 0.75f, true)

    suspend fun get(context: Context, imageFile: File, userHint: String): AiFoodResult? =
        withContext(Dispatchers.IO) {
            val key = buildKey(imageFile, userHint) ?: return@withContext null
            val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
            synchronized(lock) {
                ensureLoadedLocked(cacheFile)
                memoryCache[key]
            }
        }

    suspend fun put(
        context: Context,
        imageFile: File,
        userHint: String,
        result: AiFoodResult
    ) = withContext(Dispatchers.IO) {
        val key = buildKey(imageFile, userHint) ?: return@withContext
        val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
        synchronized(lock) {
            ensureLoadedLocked(cacheFile)
            memoryCache[key] = result
            trimToLimitLocked()
            saveToDiskLocked(cacheFile)
        }
    }

    suspend fun count(context: Context): Int = withContext(Dispatchers.IO) {
        val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
        synchronized(lock) {
            ensureLoadedLocked(cacheFile)
            memoryCache.size
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
        synchronized(lock) {
            memoryCache.clear()
            loadedFromDisk = true
            if (cacheFile.exists()) {
                cacheFile.delete()
            }
        }
    }

    internal fun buildKey(imageFile: File, userHint: String): String? {
        val fileHash = sha256File(imageFile) ?: return null
        val normalizedHint = normalizeHint(userHint)
        return "v$CACHE_VERSION|$fileHash|$normalizedHint"
    }

    internal fun normalizeHint(userHint: String): String {
        return userHint
            .trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.forLanguageTag("tr-TR"))
    }

    internal fun serializeCache(entries: Map<String, AiFoodResult>): String {
        val root = JSONObject()
        root.put("version", CACHE_VERSION)
        val mapObj = JSONObject()
        for ((key, value) in entries) {
            mapObj.put(key, resultToJson(value))
        }
        root.put("entries", mapObj)
        return root.toString()
    }

    internal fun deserializeCache(raw: String): LinkedHashMap<String, AiFoodResult> {
        val out = LinkedHashMap<String, AiFoodResult>(32, 0.75f, true)
        if (raw.isBlank()) return out
        val root = JSONObject(raw)
        if (root.optInt("version", 0) != CACHE_VERSION) return out
        val mapObj = root.optJSONObject("entries") ?: return out
        val keys = mapObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = mapObj.optJSONObject(key) ?: continue
            val parsed = jsonToResult(obj) ?: continue
            out[key] = parsed
        }
        return out
    }

    internal fun clearMemoryForTests() {
        synchronized(lock) {
            memoryCache.clear()
            loadedFromDisk = false
        }
    }

    private fun ensureLoadedLocked(cacheFile: File) {
        if (loadedFromDisk) return
        loadedFromDisk = true
        if (!cacheFile.exists() || cacheFile.length() <= 0L) return
        try {
            val loaded = deserializeCache(cacheFile.readText(Charsets.UTF_8))
            memoryCache.clear()
            memoryCache.putAll(loaded)
            trimToLimitLocked()
        } catch (e: Exception) {
            Log.w(TAG, "AI önbelleği okunamadı, sıfırlanıyor", e)
            memoryCache.clear()
        }
    }

    private fun trimToLimitLocked() {
        while (memoryCache.size > MAX_ENTRIES) {
            val oldestKey = memoryCache.entries.firstOrNull()?.key ?: break
            memoryCache.remove(oldestKey)
        }
    }

    private fun saveToDiskLocked(cacheFile: File) {
        try {
            val jsonString = serializeCache(memoryCache)
            val tempFile = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
            tempFile.writeText(jsonString, Charsets.UTF_8)
            if (!tempFile.renameTo(cacheFile)) {
                tempFile.copyTo(cacheFile, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "AI önbelleği diske yazılamadı", e)
        }
    }

    private fun sha256File(file: File): String? {
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Dosya hash hesaplanamadı", e)
            null
        }
    }

    private fun resultToJson(result: AiFoodResult): JSONObject {
        return JSONObject().apply {
            put("name", result.name)
            put("calories", result.calories)
            put("portion", result.portion)
            put("confidence", result.confidence)
            put("fromLabel", result.fromLabel)
            put("cookingMethod", result.cookingMethod)
            put("estimationNote", result.estimationNote)
            put("items", JSONArray().apply {
                for (item in result.items) {
                    put(
                        JSONObject().apply {
                            put("name", item.name)
                            put("grams", item.grams)
                            put("kcalPer100g", item.kcalPer100g)
                            put("calories", item.calories)
                        }
                    )
                }
            })
        }
    }

    private fun jsonToResult(obj: JSONObject): AiFoodResult? {
        val name = obj.optString("name").trim()
        val calories = obj.optInt("calories", 0)
        if (name.isEmpty() || calories <= 0) return null

        val items = mutableListOf<AiFoodItem>()
        val itemsArr = obj.optJSONArray("items")
        if (itemsArr != null) {
            for (i in 0 until itemsArr.length()) {
                val itemObj = itemsArr.optJSONObject(i) ?: continue
                val itemName = itemObj.optString("name").trim()
                val grams = itemObj.optInt("grams", 0)
                val kcalPer100g = itemObj.optInt("kcalPer100g", 0)
                val itemCalories = itemObj.optInt("calories", 0)
                if (itemName.isNotEmpty() && grams > 0) {
                    items.add(AiFoodItem(itemName, grams, kcalPer100g, itemCalories))
                }
            }
        }

        return AiFoodResult(
            name = name,
            calories = calories,
            portion = obj.optString("portion"),
            items = items,
            confidence = obj.optString("confidence", "medium"),
            fromLabel = obj.optBoolean("fromLabel", false),
            cookingMethod = obj.optString("cookingMethod"),
            estimationNote = obj.optString("estimationNote")
        )
    }
}
