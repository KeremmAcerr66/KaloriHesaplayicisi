package com.example.kalorihesaplaycs

import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.kalorihesaplaycs.databinding.ActivityHistoryBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var adapter: HistoryMealAdapter

    private var selectedDate: LocalDate = DateHelper.today()
    private var activeRequestId: Long = 0L

    private var dailyCalorieGoal: Int = 0
    private var dailyWaterGoalGlasses: Int = 10
    private var selectedDayCalories: Int = 0
    private var selectedDayWater: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root)
        allowScreenSharing(binding.root)
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        if (auth.currentUser == null) {
            finish()
            return
        }

        if (savedInstanceState != null) {
            savedInstanceState.getString(KEY_SELECTED_DATE)
                ?.let { DateHelper.parseKey(it) }
                ?.let { selectedDate = it }
        }

        setupRecyclerView()
        setupButtons()
        loadUserGoals()
        updateDateUIAndFetch()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SELECTED_DATE, DateHelper.toKey(selectedDate))
    }

    private fun setupRecyclerView() {
        adapter = HistoryMealAdapter(lifecycleScope) { meal ->
            openPhotoViewer(meal)
        }
        binding.rvHistoryMeals.layoutManager = LinearLayoutManager(this)
        binding.rvHistoryMeals.adapter = adapter
    }

    private fun openPhotoViewer(meal: Meal) {
        val isLegacyBase64Only = meal.localImagePath.isEmpty() && meal.imageBase64.isNotEmpty()

        if (isLegacyBase64Only) {
            lifecycleScope.launch {
                val cached = MealPhotoHelper.resolveOriginalFile(
                    context = this@HistoryActivity,
                    mealId = meal.id,
                    localImagePath = "",
                    imageBase64 = meal.imageBase64
                )
                if (isFinishing || isDestroyed) return@launch
                if (cached != null) {
                    startActivity(PhotoViewerActivity.createIntent(this@HistoryActivity, meal))
                } else {
                    showAppToast("Fotoğraf açılamadı.", ToastType.ERROR)
                }
            }
        } else {
            startActivity(PhotoViewerActivity.createIntent(this, meal))
        }
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnPrevDay.setOnClickListener {
            selectedDate = selectedDate.minusDays(1)
            updateDateUIAndFetch()
        }

        binding.btnNextDay.setOnClickListener {
            if (!isSelectedToday()) {
                selectedDate = selectedDate.plusDays(1)
                updateDateUIAndFetch()
            }
        }

        binding.tvSelectedDate.setOnClickListener {
            showDatePicker()
        }
    }

    private fun showDatePicker() {
        val dialog = DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val picked = LocalDate.of(year, month + 1, dayOfMonth)
                val today = DateHelper.today()
                selectedDate = if (picked.isAfter(today)) today else picked
                updateDateUIAndFetch()
            },
            selectedDate.year,
            selectedDate.monthValue - 1,
            selectedDate.dayOfMonth
        )
        dialog.datePicker.maxDate = System.currentTimeMillis()
        dialog.show()
    }

    private fun isSelectedToday(): Boolean {
        return !selectedDate.isBefore(DateHelper.today())
    }

    private fun loadUserGoals() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                dailyCalorieGoal = (doc.getLong("dailyCalorieGoal") ?: 0L).toInt()
                val weight = doc.getDouble("weight")
                dailyWaterGoalGlasses = if (weight != null && weight > 0) {
                    ((weight * 30.0) / 200.0).roundToInt().coerceIn(8, 15)
                } else {
                    10
                }
                updateSummaryUI()
            }
    }

    private fun updateDateUIAndFetch() {
        val requestId = ++activeRequestId
        val dateText = DateHelper.formatDisplayDate(selectedDate)
        binding.tvSelectedDate.text = if (isSelectedToday()) "$dateText (Bugün)" else dateText
        binding.btnNextDay.isEnabled = !isSelectedToday()

        selectedDayCalories = 0
        selectedDayWater = 0
        updateSummaryUI()

        val dateKey = DateHelper.toKey(selectedDate)
        fetchDayMeals(dateKey, requestId)
        fetchDayWater(dateKey, requestId)
    }

    private fun fetchDayMeals(dateKey: String, requestId: Long) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users")
            .document(uid)
            .collection("meals")
            .whereEqualTo("date", dateKey)
            .get()
            .addOnSuccessListener { snapshots ->
                if (isFinishing || isDestroyed || requestId != activeRequestId) {
                    return@addOnSuccessListener
                }

                val list = snapshots.documents.map { doc ->
                    Meal(
                        id = doc.id,
                        name = doc.getString("name") ?: "",
                        calories = (doc.getLong("calories") ?: 0L).toInt(),
                        mealType = doc.getString("mealType") ?: "",
                        date = doc.getString("date") ?: "",
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        localImagePath = doc.getString("localImagePath") ?: "",
                        imageBase64 = doc.getString("imageBase64") ?: ""
                    )
                }.sortedByDescending { it.createdAt }

                adapter.updateList(list)
                binding.tvHistoryEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

                selectedDayCalories = list.sumOf { it.calories }
                updateSummaryUI()
            }
            .addOnFailureListener { e ->
                if (isFinishing || isDestroyed || requestId != activeRequestId) {
                    return@addOnFailureListener
                }
                Log.e("HistoryActivity", "Geçmiş öğün okuma hatası", e)
                showAppToast("Geçmiş öğünler yüklenemedi.", ToastType.ERROR)
            }
    }

    private fun fetchDayWater(dateKey: String, requestId: Long) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users")
            .document(uid)
            .collection("water_logs")
            .document(dateKey)
            .get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed || requestId != activeRequestId) {
                    return@addOnSuccessListener
                }
                selectedDayWater = (doc.getLong("glasses") ?: 0L).toInt().coerceIn(0, 30)
                updateSummaryUI()
            }
            .addOnFailureListener { e ->
                if (isFinishing || isDestroyed || requestId != activeRequestId) {
                    return@addOnFailureListener
                }
                Log.e("HistoryActivity", "Geçmiş su okuma hatası", e)
            }
    }

    private fun updateSummaryUI() {
        val waterMl = selectedDayWater * 200
        binding.tvHistoryWater.text = "Su Tüketimi: $selectedDayWater / $dailyWaterGoalGlasses bardak ($waterMl ml)"

        if (dailyCalorieGoal <= 0) {
            binding.tvHistoryCalories.text = "$selectedDayCalories kcal"
            binding.progressHistoryCalories.max = 100
            binding.progressHistoryCalories.setProgressCompat(0, true)
            binding.progressHistoryCalories.setIndicatorColor(ContextCompat.getColor(this, R.color.brand_primary))
            binding.tvHistoryPercent.text = "—"
            binding.tvHistoryPercent.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvHistoryCalorieNote.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvHistoryCalorieNote.text = "Günlük hedef tanımlı değil."
            return
        }

        val percent = (selectedDayCalories * 100) / dailyCalorieGoal
        binding.tvHistoryCalories.text = "$selectedDayCalories / $dailyCalorieGoal kcal"
        binding.tvHistoryPercent.text = "%$percent"
        binding.progressHistoryCalories.max = dailyCalorieGoal
        binding.progressHistoryCalories.setProgressCompat(selectedDayCalories.coerceAtMost(dailyCalorieGoal), true)

        val remaining = dailyCalorieGoal - selectedDayCalories
        val statusColor = ContextCompat.getColor(
            this,
            when {
                remaining < 0 -> R.color.status_danger
                percent >= 85 -> R.color.status_warn
                else -> R.color.status_ok
            }
        )

        binding.progressHistoryCalories.setIndicatorColor(statusColor)
        binding.tvHistoryCalorieNote.setTextColor(statusColor)
        binding.tvHistoryPercent.setTextColor(statusColor)

        binding.tvHistoryCalorieNote.text = when {
            selectedDayCalories == 0 -> "Bu gün hiç öğün kaydedilmemiş."
            remaining >= 0 -> "Hedefin $remaining kcal altında tamamlandı."
            else -> "Günlük hedef ${-remaining} kcal aşıldı."
        }
    }

    companion object {
        private const val KEY_SELECTED_DATE = "state_selected_date"
    }
}
