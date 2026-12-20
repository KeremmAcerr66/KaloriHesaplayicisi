package com.example.kalorihesaplaycs

data class Meal(
    val id: String = "",
    val name: String = "",
    val calories: Int = 0,
    val mealType: String = "",
    val date: String = "",
    val createdAt: Long = 0L,
    val localImagePath: String = "",
    val imageBase64: String = ""
) {
    val hasPhoto: Boolean
        get() = localImagePath.isNotEmpty() || imageBase64.isNotEmpty()
}
