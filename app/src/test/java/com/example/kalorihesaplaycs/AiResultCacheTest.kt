package com.example.kalorihesaplaycs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiResultCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildKey_isIdenticalForSamePhotoBytesAndNormalizedHint() {
        val file1 = tempFolder.newFile("meal_a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val file2 = tempFolder.newFile("meal_b.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val differentFile = tempFolder.newFile("meal_c.jpg").apply { writeBytes(byteArrayOf(9, 8, 7, 6, 5)) }

        val key1 = AiResultCache.buildKey(file1, "  250G   yağsız ")
        val key2 = AiResultCache.buildKey(file2, "250g yağsız")
        val keyDifferentHint = AiResultCache.buildKey(file1, "300g")
        val keyDifferentFile = AiResultCache.buildKey(differentFile, "250g yağsız")

        assertNotNull(key1)
        assertEquals(key1, key2)
        assertNotEquals(key1, keyDifferentHint)
        assertNotEquals(key1, keyDifferentFile)
    }

    @Test
    fun serializeAndDeserialize_preservesExactFoodResultAndItems() {
        val original = AiFoodResult(
            name = "Tavuklu Pilav",
            calories = 589,
            portion = "1 orta tabak (~430 g)",
            items = listOf(
                AiFoodItem("Izgara tavuk göğsü", 150, 165, 248),
                AiFoodItem("Tereyağlı pirinç pilavı", 180, 170, 306),
                AiFoodItem("Salata", 100, 35, 35)
            ),
            confidence = "medium",
            fromLabel = false,
            cookingMethod = "Izgara ve tereyağlı",
            estimationNote = "Orta boy tabak referans alındı."
        )

        val serialized = AiResultCache.serializeCache(mapOf("k1" to original))
        val restored = AiResultCache.deserializeCache(serialized)["k1"]

        assertEquals(original, restored)
    }
}
