package com.example.kalorihesaplaycs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFoodHelperTest {

    @Test
    fun parseAndCalculateResult_computesExactSumFromIngredients() {
        val json = """
            {
              "isFood": true,
              "hasVisibleCalorieLabel": false,
              "visibleLabelCalories": 0,
              "visualScaleCues": "Orta boy yemek tabağı",
              "cookingMethod": "Izgara ve tereyağlı",
              "items": [
                { "name": "Izgara tavuk göğsü", "grams": 150, "kcalPer100g": 165 },
                { "name": "Tereyağlı pirinç pilavı", "grams": 180, "kcalPer100g": 170 },
                { "name": "Çoban salata", "grams": 100, "kcalPer100g": 35 }
              ],
              "name": "Tavuklu Pilav",
              "portion": "1 orta tabak (~430 g)",
              "confidence": "medium",
              "estimationNote": "Orta boy yemek tabağı referans alındı."
            }
        """.trimIndent()

        val result = GeminiFoodHelper.parseAndCalculateResult(json)
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()

        assertEquals(589, food.calories)
        assertEquals(3, food.items.size)
        assertFalse(food.fromLabel)
        assertEquals("medium", food.confidence)
    }

    @Test
    fun parseAndCalculateResult_usesVisibleLabelWhenPresent() {
        val json = """
            {
              "isFood": true,
              "hasVisibleCalorieLabel": true,
              "visibleLabelCalories": 215,
              "visualScaleCues": "Paket üzerinde yazıyor",
              "cookingMethod": "Paketli ürün",
              "items": [
                { "name": "Protein Bar", "grams": 50, "kcalPer100g": 430 }
              ],
              "name": "Protein Bar",
              "portion": "1 paket (50 g)",
              "confidence": "medium",
              "estimationNote": "Etiketten okundu."
            }
        """.trimIndent()

        val result = GeminiFoodHelper.parseAndCalculateResult(json)
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()

        assertEquals(215, food.calories)
        assertTrue(food.fromLabel)
        assertEquals("high", food.confidence)
    }

    @Test
    fun parseAndCalculateResult_clampsImpossibleCalorieDensity() {
        val json = """
            {
              "isFood": true,
              "hasVisibleCalorieLabel": false,
              "visibleLabelCalories": 0,
              "visualScaleCues": "Yakın çekim",
              "cookingMethod": "Kızartma",
              "items": [
                { "name": "Test Yemek", "grams": 100, "kcalPer100g": 2500 }
              ],
              "name": "Test Yemek",
              "portion": "100 g",
              "confidence": "low",
              "estimationNote": "Kırpılmış görüntü."
            }
        """.trimIndent()

        val result = GeminiFoodHelper.parseAndCalculateResult(json)
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()

        assertEquals(900, food.calories)
    }

    @Test
    fun parseAndCalculateResult_rejectsNonFoodImage() {
        val json = """
            {
              "isFood": false,
              "hasVisibleCalorieLabel": false,
              "visibleLabelCalories": 0,
              "visualScaleCues": "",
              "cookingMethod": "",
              "items": [],
              "name": "",
              "portion": "",
              "confidence": "high",
              "estimationNote": ""
            }
        """.trimIndent()

        val result = GeminiFoodHelper.parseAndCalculateResult(json)
        assertTrue(result.isFailure)
    }
}
