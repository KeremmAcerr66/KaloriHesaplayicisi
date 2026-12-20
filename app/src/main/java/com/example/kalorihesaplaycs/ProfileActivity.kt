package com.example.kalorihesaplaycs

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import com.example.kalorihesaplaycs.databinding.ActivityProfileBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private val activityLabels = listOf(
        "Hareketsiz (Masa başı)",
        "Az Hareketli (Haftada 1-3 gün spor)",
        "Orta Hareketli (Haftada 3-5 gün spor)",
        "Çok Hareketli (Haftada 6-7 gün spor)"
    )
    private val activityMultipliers = listOf(1.2, 1.375, 1.55, 1.725)

    private val goalLabels = listOf(
        "Kilo Vermek (-500 kcal)",
        "Kilomu Korumak",
        "Kilo Almak (+400 kcal)"
    )
    private val goalOffsets = listOf(-500, 0, 400)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root, includeIme = true)
        allowScreenSharing(binding.root)
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        setupSpinners()
        loadExistingProfile()

        binding.btnBackProfile.setOnClickListener {
            finish()
        }

        binding.btnCalculateSave.setOnClickListener {
            calculateAndSave()
        }
    }

    private fun setupSpinners() {
        binding.spActivity.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, activityLabels
        )
        binding.spGoal.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, goalLabels
        )
        binding.spGoal.setSelection(1)

        binding.spGoal.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                binding.tilTargetWeight.visibility = if (position == 1) View.GONE else View.VISIBLE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun loadExistingProfile() {
        val user = auth.currentUser ?: return
        binding.tvUserInfo.text = user.email ?: ""

        db.collection("users").document(user.uid).get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                if (doc.exists()) {
                    val fullName = doc.getString("fullName") ?: ""
                    val email = doc.getString("email") ?: user.email ?: ""
                    binding.tvUserInfo.text = if (fullName.isNotEmpty()) "$fullName • $email" else email

                    if (doc.getString("gender") == "Kadın") binding.rbFemale.isChecked = true
                    else binding.rbMale.isChecked = true

                    doc.getLong("age")?.let { binding.etAge.setText(it.toString()) }
                    doc.getLong("height")?.let { binding.etHeight.setText(it.toString()) }
                    doc.getDouble("weight")?.let { binding.etWeight.setText(it.toString()) }
                    doc.getDouble("targetWeight")?.let { binding.etTargetWeight.setText(it.toString()) }
                    doc.getLong("activityIndex")?.toInt()?.let { idx ->
                        binding.spActivity.setSelection(idx.coerceIn(0, activityLabels.lastIndex))
                    }
                    doc.getLong("goalIndex")?.toInt()?.let { idx ->
                        val safeIdx = idx.coerceIn(0, goalLabels.lastIndex)
                        binding.spGoal.setSelection(safeIdx)
                        binding.tilTargetWeight.visibility = if (safeIdx == 1) View.GONE else View.VISIBLE
                    }
                }
            }
    }

    private fun calculateAndSave() {
        val age = binding.etAge.text.toString().trim().toIntOrNull()
        val height = binding.etHeight.text.toString().trim().toIntOrNull()
        val weight = binding.etWeight.text.toString().trim().replace(",", ".").toDoubleOrNull()

        if (age == null || height == null || weight == null || age !in 10..120 || height !in 100..250 || weight !in 25.0..300.0) {
            showAppToast("Lütfen geçerli yaş, boy ve kilo girin", ToastType.ERROR)
            return
        }

        val goalIndex = binding.spGoal.selectedItemPosition
        var targetWeight = weight
        var targetEndDate = ""
        var summaryMessage = ""

        if (goalIndex != 1) {
            val enteredTarget = binding.etTargetWeight.text.toString().trim().replace(",", ".").toDoubleOrNull()
            if (enteredTarget == null || enteredTarget !in 25.0..300.0) {
                showAppToast("Lütfen geçerli bir hedef kilo girin", ToastType.ERROR)
                return
            }

            if (goalIndex == 0 && enteredTarget >= weight) {
                showAppToast("Kilo vermek için hedef kilon mevcut kilondan düşük olmalı", ToastType.ERROR, 3200L)
                return
            }

            if (goalIndex == 2 && enteredTarget <= weight) {
                showAppToast("Kilo almak için hedef kilon mevcut kilondan yüksek olmalı", ToastType.ERROR, 3200L)
                return
            }

            targetWeight = enteredTarget
            val diffKg = abs(weight - targetWeight)
            val dailyDelta = if (goalIndex == 0) 500.0 else 400.0
            val estimatedDays = ceil((diffKg * 7700.0) / dailyDelta).toInt().coerceAtLeast(1)

            val endDate = DateHelper.today().plusDays(estimatedDays.toLong())
            targetEndDate = DateHelper.toKey(endDate)
            val displayDate = DateHelper.formatShortDate(endDate)
            summaryMessage = " • Bitiş: $displayDate ($estimatedDays gün)"
        }

        val isMale = binding.rbMale.isChecked
        val bmr = if (isMale) {
            (10 * weight) + (6.25 * height) - (5 * age) + 5
        } else {
            (10 * weight) + (6.25 * height) - (5 * age) - 161
        }

        val activityIndex = binding.spActivity.selectedItemPosition
        val dailyGoal = (bmr * activityMultipliers[activityIndex] + goalOffsets[goalIndex])
            .roundToInt()
            .coerceAtLeast(1200)

        val uid = auth.currentUser?.uid ?: return
        binding.btnCalculateSave.isEnabled = false

        val profileData = hashMapOf(
            "gender" to if (isMale) "Erkek" else "Kadın",
            "age" to age,
            "height" to height,
            "weight" to weight,
            "targetWeight" to targetWeight,
            "targetEndDate" to targetEndDate,
            "activityIndex" to activityIndex,
            "goalIndex" to goalIndex,
            "dailyCalorieGoal" to dailyGoal
        )

        db.collection("users").document(uid)
            .set(profileData, SetOptions.merge())
            .addOnSuccessListener {
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                showAppToast("Günlük hedefin: $dailyGoal kcal$summaryMessage", ToastType.SUCCESS, 3000L)
                binding.root.postDelayed({
                    if (isFinishing || isDestroyed) return@postDelayed
                    val intent = Intent(this, MainActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                }, 1300L)
            }
            .addOnFailureListener { e ->
                Log.e("ProfileActivity", "Profil kayıt hatası", e)
                if (isFinishing || isDestroyed) return@addOnFailureListener
                binding.btnCalculateSave.isEnabled = true
                showAppToast(
                    "Bilgiler kaydedilemedi. İnternet bağlantınızı kontrol edip tekrar deneyin.",
                    ToastType.ERROR,
                    3200L
                )
            }
    }
}
