package com.example.kalorihesaplaycs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

data class PendingPhoto(
    val file: File,
    val mimeType: String,
    val extension: String
)

object MealPhotoHelper {

    private const val TAG = "MealPhotoHelper"
    private const val PENDING_DIR = "pending_meal_photos"
    private const val PERMANENT_DIR = "meal_photos"
    private const val LEGACY_CACHE_DIR = "legacy_meal_photos"
    private const val MAX_LEGACY_CACHE_BYTES = 100L * 1024L * 1024L

    private val thumbnailCache: LruCache<String, Bitmap> = run {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheSizeKb = (maxMemoryKb / 8).coerceIn(4 * 1024, 24 * 1024)
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return (value.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private val fileLocks = ConcurrentHashMap<String, Any>()

    fun getCachedThumbnail(mealId: String): Bitmap? = thumbnailCache.get(mealId)

    suspend fun prepareCameraPhoto(context: Context, cameraFile: File): PendingPhoto? =
        withContext(Dispatchers.IO) {
            if (!cameraFile.exists() || cameraFile.length() <= 0L) return@withContext null
            try {
                val pendingDir = File(context.cacheDir, PENDING_DIR).apply { mkdirs() }
                val targetFile = File(pendingDir, "meal_${System.currentTimeMillis()}.jpg")
                if (!cameraFile.renameTo(targetFile)) {
                    cameraFile.inputStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    cameraFile.delete()
                }
                PendingPhoto(targetFile, "image/jpeg", "jpg")
            } catch (e: Exception) {
                Log.e(TAG, "Kamera dosyası hazırlanamadı", e)
                null
            }
        }

    suspend fun copyGalleryUriToPending(context: Context, uri: Uri): PendingPhoto? =
        withContext(Dispatchers.IO) {
            try {
                val mimeType = context.contentResolver.getType(uri)
                    ?.takeIf { it.startsWith("image/") }
                    ?: "image/jpeg"
                val extension = extensionFromMime(mimeType)
                val pendingDir = File(context.cacheDir, PENDING_DIR).apply { mkdirs() }
                val targetFile = File(pendingDir, "meal_${System.currentTimeMillis()}.$extension")

                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output) > 0L
                    }
                } ?: false

                if (!copied || !targetFile.exists() || targetFile.length() <= 0L) {
                    targetFile.delete()
                    return@withContext null
                }

                PendingPhoto(targetFile, mimeType, extension)
            } catch (e: Exception) {
                Log.e(TAG, "Galeri fotoğrafı kopyalanamadı", e)
                null
            }
        }

    suspend fun decodeSampledAndRotated(file: File, maxSize: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            decodeSampledAndRotatedSync(file, maxSize)
        }

    suspend fun readOriginalDimensions(file: File): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@withContext null

            val orientation = readExifOrientation(file)
            val swapped = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                orientation == ExifInterface.ORIENTATION_TRANSVERSE

            if (swapped) height to width else width to height
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveOriginalPhotoLocally(
        context: Context,
        uid: String,
        mealId: String,
        pending: PendingPhoto
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!pending.file.exists() || pending.file.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Fotoğraf dosyası bulunamadı."))
            }

            val safeUid = uid.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val safeMealId = mealId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val relativePath = "$safeUid/$safeMealId.${pending.extension}"

            val baseDir = File(context.filesDir, PERMANENT_DIR)
            val targetFile = File(baseDir, relativePath)
            targetFile.parentFile?.mkdirs()

            val tempFile = File(targetFile.parentFile, "${targetFile.name}.${System.nanoTime()}.tmp")
            pending.file.inputStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            Result.success(relativePath)
        } catch (e: Exception) {
            Log.e(TAG, "Orijinal fotoğraf cihaza kaydedilemedi", e)
            Result.failure(e)
        }
    }

    suspend fun resolveOriginalFile(
        context: Context,
        mealId: String,
        localImagePath: String,
        imageBase64: String
    ): File? = withContext(Dispatchers.IO) {
        if (localImagePath.isNotEmpty()) {
            val localFile = getPermanentPhotoFile(context, localImagePath)
            if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                return@withContext localFile
            }
        }

        val lockKey = mealId.ifBlank { imageBase64.hashCode().toString() }
        if (mealId.isNotEmpty()) {
            val existingLegacyFile = getLegacyCacheFile(context, lockKey)
            if (existingLegacyFile.exists() && existingLegacyFile.length() > 0L) {
                existingLegacyFile.setLastModified(System.currentTimeMillis())
                return@withContext existingLegacyFile
            }
        }

        if (imageBase64.isEmpty()) return@withContext null

        val lock = fileLocks.computeIfAbsent(lockKey) { Any() }
        val cacheFile = getLegacyCacheFile(context, lockKey)

        try {
            val bytes = Base64.decode(imageBase64, Base64.DEFAULT)
            synchronized(lock) {
                if (!cacheFile.exists() || cacheFile.length() <= 0L) {
                    val tempFile = File(cacheFile.parentFile, "${cacheFile.name}.${System.nanoTime()}.tmp")
                    FileOutputStream(tempFile).use { it.write(bytes) }
                    if (!tempFile.renameTo(cacheFile)) {
                        tempFile.copyTo(cacheFile, overwrite = true)
                        tempFile.delete()
                    }
                }
            }
            pruneLegacyCacheIfNeeded(context)
            cacheFile.takeIf { it.exists() && it.length() > 0L }
        } catch (e: Exception) {
            Log.e(TAG, "Eski Base64 fotoğraf açılamadı ($lockKey)", e)
            null
        }
    }

    suspend fun loadThumbnail(
        context: Context,
        meal: Meal,
        maxSizePx: Int = 256
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!meal.hasPhoto) return@withContext null
        thumbnailCache.get(meal.id)?.let { return@withContext it }

        val originalFile = resolveOriginalFile(
            context = context,
            mealId = meal.id,
            localImagePath = meal.localImagePath,
            imageBase64 = meal.imageBase64
        ) ?: return@withContext null

        val thumb = decodeSampledAndRotatedSync(originalFile, maxSizePx) ?: return@withContext null
        thumbnailCache.put(meal.id, thumb)
        thumb
    }

    fun deleteMealPhoto(context: Context, mealId: String, localImagePath: String) {
        if (mealId.isNotEmpty()) {
            thumbnailCache.remove(mealId)
            val legacyFile = getLegacyCacheFile(context, mealId)
            if (legacyFile.exists()) {
                legacyFile.delete()
            }
        }
        if (localImagePath.isNotEmpty()) {
            val permanentFile = getPermanentPhotoFile(context, localImagePath)
            if (permanentFile != null && permanentFile.exists()) {
                permanentFile.delete()
            }
        }
    }

    suspend fun deleteAllUserPhotos(context: Context, uid: String) = withContext(Dispatchers.IO) {
        thumbnailCache.evictAll()
        val safeUid = uid.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (safeUid.isNotEmpty()) {
            val userDir = File(File(context.filesDir, PERMANENT_DIR), safeUid)
            if (userDir.exists()) {
                userDir.deleteRecursively()
            }
        }
        val legacyDir = File(context.cacheDir, LEGACY_CACHE_DIR)
        if (legacyDir.exists()) {
            legacyDir.deleteRecursively()
        }
        val pendingDir = File(context.cacheDir, PENDING_DIR)
        if (pendingDir.exists()) {
            pendingDir.deleteRecursively()
        }
    }

    fun deletePendingFile(file: File?) {
        if (file != null && file.exists()) {
            file.delete()
        }
    }

    private fun getPermanentPhotoFile(context: Context, relativePath: String): File? {
        return try {
            val baseDir = File(context.filesDir, PERMANENT_DIR).canonicalFile
            val target = File(baseDir, relativePath).canonicalFile
            if (target.path.startsWith(baseDir.path + File.separator)) target else null
        } catch (_: Exception) {
            null
        }
    }

    private fun getLegacyCacheFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, LEGACY_CACHE_DIR).apply { mkdirs() }
        val safeName = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(dir, "$safeName.img")
    }

    private fun pruneLegacyCacheIfNeeded(context: Context) {
        try {
            val dir = File(context.cacheDir, LEGACY_CACHE_DIR)
            val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
            var totalSize = files.sumOf { it.length() }
            if (totalSize <= MAX_LEGACY_CACHE_BYTES) return

            for (file in files.sortedBy { it.lastModified() }) {
                if (totalSize <= MAX_LEGACY_CACHE_BYTES * 8 / 10) break
                val size = file.length()
                if (file.delete()) {
                    totalSize -= size
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun decodeSampledAndRotatedSync(file: File, maxSize: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= maxSize &&
                bounds.outHeight / (sampleSize * 2) >= maxSize
            ) {
                sampleSize *= 2
            }

            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            val rotated = applyExifOrientation(decoded, readExifOrientation(file))

            val longest = max(rotated.width, rotated.height)
            if (longest <= maxSize) {
                rotated
            } else {
                val scale = maxSize.toFloat() / longest
                val newWidth = (rotated.width * scale).roundToInt().coerceAtLeast(1)
                val newHeight = (rotated.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rotated, newWidth, newHeight, true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Bitmap decode hatası: ${file.name}", e)
            null
        }
    }

    private fun readExifOrientation(file: File): Int {
        return try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun extensionFromMime(mimeType: String): String {
        return when (mimeType.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                ?.takeIf { it.isNotBlank() }
                ?: "jpg"
        }
    }
}
