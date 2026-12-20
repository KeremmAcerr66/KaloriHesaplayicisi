package com.example.kalorihesaplaycs

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.kalorihesaplaycs.databinding.ActivityMainBinding
import com.example.kalorihesaplaycs.databinding.DialogAddMealBinding
import com.example.kalorihesaplaycs.databinding.DialogAiLoadingBinding
import com.example.kalorihesaplaycs.databinding.DialogPhotoSourceBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var mealAdapter: MealAdapter

    private var mealsListener: ListenerRegistration? = null
    private var dailyGoal: Int = 0
    private var totalCaloriesToday: Int = 0

    private var waterListener: ListenerRegistration? = null
    private var waterGlassesToday: Int = 0
    private var dailyWaterGoalGlasses: Int = 10
    private var pendingWaterWrites: Int = 0
    private var latestServerWater: Int? = null

    private var currentPhotoFile: File? = null
    private var pendingAiHint: String = ""
    private var activeLoadingDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        if (savedInstanceState != null) {
            savedInstanceState.getString(KEY_PENDING_CAMERA_PATH)?.let { path ->
                currentPhotoFile = File(path)
            }
            pendingAiHint = savedInstanceState.getString(KEY_PENDING_AI_HINT).orEmpty()
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.main)
        binding.menuDrawerContainer.applySystemBarInsets()
        allowScreenSharing(binding.root)
        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        setupSideMenu()
        showTodayDateText()

        binding.btnAddMeal.setOnClickListener {
            showAddMealDialog()
        }

        binding.btnScanBarcode.setOnClickListener {
            startBarcodeScan()
        }

        binding.btnAiPhoto.setOnClickListener {
            showAiPhotoSourceDialog()
        }

        binding.btnWaterPlus.setOnClickListener {
            updateWaterGlasses(1)
        }

        binding.btnWaterMinus.setOnClickListener {
            updateWaterGlasses(-1)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentPhotoFile?.absolutePath?.let { path ->
            outState.putString(KEY_PENDING_CAMERA_PATH, path)
        }
        if (pendingAiHint.isNotEmpty()) {
            outState.putString(KEY_PENDING_AI_HINT, pendingAiHint)
        }
    }

    override fun onDestroy() {
        activeLoadingDialog?.dismiss()
        activeLoadingDialog = null
        super.onDestroy()
    }

    private val takePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { isSuccess ->
        val file = currentPhotoFile
        currentPhotoFile = null
        val hint = pendingAiHint
        pendingAiHint = ""

        if (!isSuccess || file == null || !file.exists()) {
            MealPhotoHelper.deletePendingFile(file)
            return@registerForActivityResult
        }

        lifecycleScope.launch {
            val pendingPhoto = MealPhotoHelper.prepareCameraPhoto(this@MainActivity, file)
            if (isFinishing || isDestroyed) {
                MealPhotoHelper.deletePendingFile(pendingPhoto?.file)
                return@launch
            }
            if (pendingPhoto != null) {
                analyzeFoodWithAi(pendingPhoto, userHint = hint)
            } else {
                showAppToast("Fotoğraf işlenemedi, tekrar deneyin.", ToastType.ERROR)
            }
        }
    }

    private val pickGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val hint = pendingAiHint
        pendingAiHint = ""
        if (uri == null) return@registerForActivityResult

        lifecycleScope.launch {
            val pendingPhoto = MealPhotoHelper.copyGalleryUriToPending(this@MainActivity, uri)
            if (isFinishing || isDestroyed) {
                MealPhotoHelper.deletePendingFile(pendingPhoto?.file)
                return@launch
            }
            if (pendingPhoto != null) {
                analyzeFoodWithAi(pendingPhoto, userHint = hint)
            } else {
                showAppToast("Fotoğraf açılamadı, başka bir görsel deneyin.", ToastType.ERROR)
            }
        }
    }

    private fun setupSideMenu() {
        val drawerBackCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                binding.drawerLayout.closeDrawer(GravityCompat.END)
            }
        }
        onBackPressedDispatcher.addCallback(this, drawerBackCallback)

        binding.drawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                drawerBackCallback.isEnabled = true
            }

            override fun onDrawerClosed(drawerView: View) {
                drawerBackCallback.isEnabled = false
            }
        })

        binding.btnMenu.setOnClickListener {
            binding.drawerLayout.openDrawer(GravityCompat.END)
        }

        binding.btnCloseMenu.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
        }

        binding.cardMenuHistory.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        binding.cardMenuProfile.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        binding.cardMenuSettings.setOnClickListener {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun showAiPhotoSourceDialog() {
        val sheetDialog = BottomSheetDialog(this)
        val sheetBinding = DialogPhotoSourceBinding.inflate(layoutInflater)
        sheetDialog.setContentView(sheetBinding.root)
        sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheetDialog.behavior.skipCollapsed = true

        sheetBinding.cardCamera.setOnClickListener {
            pendingAiHint = sheetBinding.etAiPhotoHint.text?.toString()?.trim().orEmpty()
            sheetDialog.dismiss()
            launchFullResCamera()
        }

        sheetBinding.cardGallery.setOnClickListener {
            pendingAiHint = sheetBinding.etAiPhotoHint.text?.toString()?.trim().orEmpty()
            sheetDialog.dismiss()
            pickGalleryLauncher.launch("image/*")
        }

        sheetDialog.show()
    }

    private fun analyzeFoodWithAi(
        pendingPhoto: PendingPhoto,
        userHint: String = "",
        previousAiResult: AiFoodResult? = null
    ) {
        val loadingBinding = DialogAiLoadingBinding.inflate(layoutInflater)
        val loadingDialog = MaterialAlertDialogBuilder(this)
            .setView(loadingBinding.root)
            .setCancelable(false)
            .create()
        activeLoadingDialog = loadingDialog

        val progressHandler = Handler(Looper.getMainLooper())
        var currentProgress = 0
        var isFinished = false
        var isCancelledByUser = false
        var analysisJob: Job? = null

        val progressRunnable = object : Runnable {
            override fun run() {
                if (isFinished) return

                val nextDelay: Long
                when {
                    currentProgress < 30 -> {
                        currentProgress += 4
                        loadingBinding.tvAiStatus.text = "Fotoğraf hazırlanıyor..."
                        nextDelay = 90L
                    }
                    currentProgress < 65 -> {
                        currentProgress += 3
                        loadingBinding.tvAiStatus.text = "Malzemeler ve porsiyon analiz ediliyor..."
                        nextDelay = 140L
                    }
                    currentProgress < 92 -> {
                        currentProgress += 1
                        loadingBinding.tvAiStatus.text = "Bileşen bazlı kalori hesaplanıyor..."
                        nextDelay = 280L
                    }
                    else -> {
                        loadingBinding.tvAiStatus.text = "Sonuçlar doğrulanıyor..."
                        return
                    }
                }

                loadingBinding.pbAiProgress.progress = currentProgress
                loadingBinding.tvAiPercent.text = "%$currentProgress"
                progressHandler.postDelayed(this, nextDelay)
            }
        }

        loadingBinding.btnCancelAi.setOnClickListener {
            if (isCancelledByUser) return@setOnClickListener
            isCancelledByUser = true
            isFinished = true
            progressHandler.removeCallbacks(progressRunnable)
            analysisJob?.cancel()
            loadingDialog.dismiss()

            if (previousAiResult != null) {
                val prevTitle = if (previousAiResult.portion.isNotEmpty()) {
                    "${previousAiResult.name} (${previousAiResult.portion})"
                } else {
                    previousAiResult.name
                }
                showAppToast("Yeniden analiz iptal edildi.", ToastType.INFO)
                showAddMealDialog(
                    prefillName = prevTitle,
                    prefillCalories = previousAiResult.calories.toString(),
                    pendingPhoto = pendingPhoto,
                    aiResult = previousAiResult
                )
            } else {
                MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                showAppToast("Yapay zeka analizi iptal edildi.", ToastType.INFO)
            }
        }

        loadingDialog.setOnDismissListener {
            isFinished = true
            progressHandler.removeCallbacks(progressRunnable)
            if (activeLoadingDialog == loadingDialog) {
                activeLoadingDialog = null
            }
        }

        loadingDialog.show()
        progressHandler.post(progressRunnable)

        analysisJob = lifecycleScope.launch {
            val cachedFood = AiResultCache.get(applicationContext, pendingPhoto.file, userHint)
            if (isCancelledByUser) return@launch
            if (cachedFood != null) {
                isFinished = true
                progressHandler.removeCallbacks(progressRunnable)
                loadingBinding.pbAiProgress.progress = 100
                loadingBinding.tvAiPercent.text = "%100"
                loadingBinding.tvAiStatus.text = "Kayıtlı analiz sonucu yüklendi!"

                delay(180L)
                if (isCancelledByUser) return@launch
                if (isFinishing || isDestroyed) {
                    MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                    return@launch
                }
                loadingDialog.dismiss()

                val cachedTitle = if (cachedFood.portion.isNotEmpty()) {
                    "${cachedFood.name} (${cachedFood.portion})"
                } else {
                    cachedFood.name
                }

                showAppToast(
                    "Aynı fotoğraf için önceki sonuç yüklendi.",
                    ToastType.SUCCESS,
                    2800L
                )

                showAddMealDialog(
                    prefillName = cachedTitle,
                    prefillCalories = cachedFood.calories.toString(),
                    pendingPhoto = pendingPhoto,
                    aiResult = cachedFood
                )
                return@launch
            }

            val aiBitmap = MealPhotoHelper.decodeSampledAndRotated(pendingPhoto.file, maxSize = 1280)
            if (isCancelledByUser) return@launch
            if (aiBitmap == null) {
                MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                if (!isFinishing && !isDestroyed) {
                    isFinished = true
                    progressHandler.removeCallbacks(progressRunnable)
                    loadingDialog.dismiss()
                    showAppToast("Fotoğraf işlenemedi, başka bir görsel deneyin.", ToastType.ERROR)
                }
                return@launch
            }

            val result = GeminiFoodHelper.analyzeFood(aiBitmap, userHint = userHint)
            if (isCancelledByUser) return@launch
            if (isFinishing || isDestroyed) {
                MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                return@launch
            }

            isFinished = true
            progressHandler.removeCallbacks(progressRunnable)

            result.onSuccess { food ->
                AiResultCache.put(applicationContext, pendingPhoto.file, userHint, food)
                if (isCancelledByUser) return@launch

                loadingBinding.pbAiProgress.progress = 100
                loadingBinding.tvAiPercent.text = "%100"
                loadingBinding.tvAiStatus.text = "Analiz tamamlandı!"

                delay(260L)
                if (isCancelledByUser) return@launch
                if (isFinishing || isDestroyed) {
                    MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                    return@launch
                }
                loadingDialog.dismiss()

                val titleWithPortion = if (food.portion.isNotEmpty()) {
                    "${food.name} (${food.portion})"
                } else {
                    food.name
                }

                showAppToast(
                    "Malzeme bazlı hesaplama hazır! Porsiyonu veya değerleri düzenleyebilirsin.",
                    ToastType.SUCCESS,
                    3200L
                )

                showAddMealDialog(
                    prefillName = titleWithPortion,
                    prefillCalories = food.calories.toString(),
                    pendingPhoto = pendingPhoto,
                    aiResult = food
                )
            }.onFailure { err ->
                loadingDialog.dismiss()
                showAppToast(
                    err.message ?: "Fotoğraf analiz edilemedi, lütfen tekrar deneyin.",
                    ToastType.ERROR,
                    3400L
                )
                if (previousAiResult != null) {
                    val prevTitle = if (previousAiResult.portion.isNotEmpty()) {
                        "${previousAiResult.name} (${previousAiResult.portion})"
                    } else {
                        previousAiResult.name
                    }
                    showAddMealDialog(
                        prefillName = prevTitle,
                        prefillCalories = previousAiResult.calories.toString(),
                        pendingPhoto = pendingPhoto,
                        aiResult = previousAiResult
                    )
                } else {
                    MealPhotoHelper.deletePendingFile(pendingPhoto.file)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        showTodayDateText()
        loadUserSummary()
        startListeningTodayMeals()
        startListeningTodayWater()
    }

    override fun onStop() {
        super.onStop()
        mealsListener?.remove()
        mealsListener = null
        waterListener?.remove()
        waterListener = null
    }

    private fun setupRecyclerView() {
        mealAdapter = MealAdapter(
            scope = lifecycleScope,
            onDeleteClick = { meal -> confirmDeleteMeal(meal) },
            onPhotoClick = { meal -> openPhotoViewer(meal) }
        )
        binding.rvMeals.layoutManager = LinearLayoutManager(this)
        binding.rvMeals.adapter = mealAdapter
    }

    private fun openPhotoViewer(meal: Meal) {
        val isLegacyBase64Only = meal.localImagePath.isEmpty() && meal.imageBase64.isNotEmpty()
        if (isLegacyBase64Only) {
            lifecycleScope.launch {
                val cached = MealPhotoHelper.resolveOriginalFile(
                    context = this@MainActivity,
                    mealId = meal.id,
                    localImagePath = "",
                    imageBase64 = meal.imageBase64
                )
                if (isFinishing || isDestroyed) return@launch
                if (cached != null) {
                    startActivity(PhotoViewerActivity.createIntent(this@MainActivity, meal))
                } else {
                    showAppToast("Fotoğraf açılamadı.", ToastType.ERROR)
                }
            }
        } else {
            startActivity(PhotoViewerActivity.createIntent(this, meal))
        }
    }

    private fun showTodayDateText() {
        binding.tvTodayDate.text = DateHelper.formatDisplayDate(DateHelper.today())
    }

    private fun loadUserSummary() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val firstName = doc.getString("firstName")
                    ?: doc.getString("fullName")?.substringBefore(" ")
                    ?: "Kullanıcı"
                dailyGoal = (doc.getLong("dailyCalorieGoal") ?: 0L).toInt()
                val weight = doc.getDouble("weight")
                dailyWaterGoalGlasses = if (weight != null && weight > 0) {
                    ((weight * 30.0) / 200.0).roundToInt().coerceIn(8, 15)
                } else {
                    10
                }
                updateWaterUI()
                val goalIndex = (doc.getLong("goalIndex") ?: 1L).toInt()
                val targetWeight = doc.getDouble("targetWeight")
                val targetEndDate = doc.getString("targetEndDate") ?: ""

                binding.tvWelcome.text = "Merhaba, $firstName"
                updateGoalCountdownUI(goalIndex, targetWeight, targetEndDate)
                updateCalorieUI()
            }
    }

    private fun startListeningTodayWater() {
        val uid = auth.currentUser?.uid ?: return
        val todayKey = DateHelper.todayKey()

        waterListener?.remove()
        waterListener = db.collection("users")
            .document(uid)
            .collection("water_logs")
            .document(todayKey)
            .addSnapshotListener { doc, error ->
                if (isFinishing || isDestroyed) return@addSnapshotListener
                if (error != null) {
                    Log.e("MainActivity", "Su verisi dinleme hatası", error)
                    return@addSnapshotListener
                }
                val serverGlasses = (doc?.getLong("glasses") ?: 0L).toInt().coerceIn(0, 30)
                latestServerWater = serverGlasses
                if (pendingWaterWrites > 0) return@addSnapshotListener
                waterGlassesToday = serverGlasses
                updateWaterUI()
            }
    }

    private fun updateWaterGlasses(delta: Int) {
        val newCount = (waterGlassesToday + delta).coerceIn(0, 30)
        val actualDelta = newCount - waterGlassesToday
        if (actualDelta == 0) return

        val uid = auth.currentUser?.uid ?: return
        val todayKey = DateHelper.todayKey()

        waterGlassesToday = newCount
        updateWaterUI()
        pendingWaterWrites++

        val waterData = hashMapOf<String, Any>(
            "glasses" to FieldValue.increment(actualDelta.toLong()),
            "date" to todayKey,
            "updatedAt" to System.currentTimeMillis()
        )

        db.collection("users")
            .document(uid)
            .collection("water_logs")
            .document(todayKey)
            .set(waterData, SetOptions.merge())
            .addOnCompleteListener { task ->
                pendingWaterWrites = (pendingWaterWrites - 1).coerceAtLeast(0)
                if (!task.isSuccessful) {
                    Log.e("MainActivity", "Su kayıt hatası", task.exception)
                    if (!isFinishing && !isDestroyed) {
                        waterGlassesToday = (waterGlassesToday - actualDelta).coerceIn(0, 30)
                        updateWaterUI()
                        showAppToast("Su miktarı güncellenemedi, tekrar deneyin.", ToastType.ERROR)
                    }
                } else if (pendingWaterWrites == 0 && !isFinishing && !isDestroyed) {
                    latestServerWater?.let { synced ->
                        if (synced != waterGlassesToday) {
                            waterGlassesToday = synced
                            updateWaterUI()
                        }
                    }
                }
            }
    }

    private fun updateWaterUI() {
        val totalMl = waterGlassesToday * 200
        val goalReached = waterGlassesToday >= dailyWaterGoalGlasses

        binding.tvWaterStatus.text = if (goalReached) {
            "$waterGlassesToday / $dailyWaterGoalGlasses bardak ($totalMl ml) • Hedef tamam!"
        } else {
            "$waterGlassesToday / $dailyWaterGoalGlasses bardak ($totalMl ml)"
        }

        binding.progressWater.max = dailyWaterGoalGlasses
        binding.progressWater.progress = waterGlassesToday.coerceAtMost(dailyWaterGoalGlasses)

        val barColor = ContextCompat.getColor(
            this,
            if (goalReached) R.color.status_ok else R.color.accent_water
        )
        binding.progressWater.progressTintList = ColorStateList.valueOf(barColor)
        binding.btnWaterMinus.isEnabled = waterGlassesToday > 0
        binding.btnWaterPlus.isEnabled = waterGlassesToday < 30
    }

    private fun updateGoalCountdownUI(goalIndex: Int, targetWeight: Double?, targetEndDate: String) {
        if (goalIndex == 1 || targetWeight == null || targetEndDate.isEmpty()) {
            binding.tvGoalCountdown.visibility = View.GONE
            return
        }

        val endDate = DateHelper.parseKey(targetEndDate)
        val diffDays = DateHelper.daysUntil(targetEndDate)
        if (endDate == null || diffDays == null) {
            binding.tvGoalCountdown.visibility = View.GONE
            return
        }

        val formattedEnd = DateHelper.formatShortDate(endDate)
        binding.tvGoalCountdown.visibility = View.VISIBLE
        binding.tvGoalCountdown.text = if (diffDays > 0) {
            "Hedef: $targetWeight kg • Bitiş: $formattedEnd ($diffDays gün kaldı)"
        } else {
            "Hedef süren doldu! Profilim'den kilonu güncelleyebilirsin."
        }
    }

    private fun startListeningTodayMeals() {
        val uid = auth.currentUser?.uid ?: return
        val todayKey = DateHelper.todayKey()

        mealsListener?.remove()
        mealsListener = db.collection("users")
            .document(uid)
            .collection("meals")
            .whereEqualTo("date", todayKey)
            .addSnapshotListener { snapshots, error ->
                if (isFinishing || isDestroyed) return@addSnapshotListener
                if (error != null) {
                    showAppToast("Öğünler yüklenemedi", ToastType.ERROR)
                    return@addSnapshotListener
                }

                val mealList = snapshots?.documents?.map { doc ->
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
                }?.sortedByDescending { it.createdAt } ?: emptyList()

                mealAdapter.updateList(mealList)
                binding.tvEmptyMeals.visibility = if (mealList.isEmpty()) View.VISIBLE else View.GONE
                binding.cardMealsCount.visibility = if (mealList.isEmpty()) View.GONE else View.VISIBLE
                binding.tvMealsCount.text = "${mealList.size} öğün"

                totalCaloriesToday = mealList.sumOf { it.calories }
                updateCalorieUI()
            }
    }

    private fun startBarcodeScan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E
            )
            .enableAutoZoom()
            .build()

        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val code = barcode.rawValue
                if (code.isNullOrBlank()) {
                    showAppToast("Barkod okunamadı, tekrar deneyin.", ToastType.ERROR)
                    return@addOnSuccessListener
                }
                Log.d("BarcodeScanner", "Okunan barkod: $code")
                fetchBarcodeProduct(code)
            }
            .addOnCanceledListener {
            }
            .addOnFailureListener { e ->
                if (isFinishing || isDestroyed) return@addOnFailureListener
                Log.e("BarcodeScanner", "Tarayıcı hatası", e)
                val message = if (e.message?.contains("Waiting for", ignoreCase = true) == true ||
                    e.message?.contains("downloaded", ignoreCase = true) == true
                ) {
                    "Barkod okuyucu hazırlanıyor, lütfen birkaç saniye sonra tekrar deneyin."
                } else {
                    "Barkod tarayıcı açılamadı. Lütfen tekrar deneyin."
                }
                showAppToast(message, ToastType.ERROR, 3200L)
            }
    }

    private fun fetchBarcodeProduct(barcode: String) {
        showAppToast("Ürün aranıyor...", ToastType.INFO)

        BarcodeApiHelper.fetchProduct(
            barcode = barcode,
            onSuccess = { product ->
                if (isFinishing || isDestroyed) return@fetchProduct
                if (product.calories > 0 && product.isPer100) {
                    showBarcodeAmountDialog(product)
                } else if (product.calories > 0) {
                    showAddMealDialog(
                        prefillName = "${product.name} (1 porsiyon)",
                        prefillCalories = product.calories.toString()
                    )
                } else {
                    showAppToast(
                        "Ürün bulundu ama kalori bilgisi eksik, elle girebilirsin.",
                        ToastType.INFO,
                        3200L
                    )
                    showAddMealDialog(prefillName = product.name)
                }
            },
            onError = { errorMsg ->
                if (isFinishing || isDestroyed) return@fetchProduct
                showAppToast(errorMsg, ToastType.ERROR, 3200L)
            }
        )
    }

    private fun showBarcodeAmountDialog(product: BarcodeProduct) {
        val unitOptions = mutableListOf<Pair<String, Double>>()

        if (product.unit == "ml") {
            unitOptions.add("Su Bardağı (200 ml)" to 200.0)
            unitOptions.add("Çay Bardağı (100 ml)" to 100.0)
            unitOptions.add("Kutu / Küçük Şişe (330 ml)" to 330.0)
            unitOptions.add("Özel miktar (ml)" to 1.0)
        } else {
            val packageGrams = extractPackageGrams(product.quantity)
            if (packageGrams != null) {
                unitOptions.add("Tam Paket (${packageGrams.roundToInt()} g)" to packageGrams)
            }
            unitOptions.add("Porsiyon / Adet (50 g)" to 50.0)
            unitOptions.add("Dilim / Avuç (30 g)" to 30.0)
            unitOptions.add("Isırık (15 g)" to 15.0)
            unitOptions.add("Özel miktar (gram)" to 1.0)
        }

        val paddingPx = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(paddingPx, paddingPx / 2, paddingPx, 0)
        }

        val tvLabel = TextView(this).apply {
            text = "Ölçü Birimi:"
            textSize = 14f
        }

        val spUnit = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                unitOptions.map { it.first }
            )
        }

        val etAmount = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = if (product.unit == "ml") "Kaç bardak? (örn: 1 veya 1.5)" else "Miktar (örn: 1 veya 2)"
            setText("1")
            setSelection(text.length)
        }

        spUnit.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val isRawUnit = unitOptions[position].second == 1.0
                etAmount.setText(if (isRawUnit) "100" else "1")
                etAmount.setSelection(etAmount.text.length)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        container.addView(tvLabel)
        container.addView(spUnit)
        container.addView(etAmount)

        val packageInfo = if (product.quantity.isNotEmpty()) "Paket: ${product.quantity}\n" else ""
        val question = if (product.unit == "ml") "Ne kadar içtin?" else "Ne kadar tükettin?"
        val message = "${packageInfo}100 ${product.unit} = ${product.calories} kcal\n$question"

        MaterialAlertDialogBuilder(this)
            .setTitle(product.name)
            .setMessage(message)
            .setView(container)
            .setPositiveButton("Hesapla", null)
            .setNegativeButton("İptal", null)
            .create()
            .apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val amount = etAmount.text.toString().trim().replace(",", ".").toDoubleOrNull()
                        if (amount == null || amount <= 0.0) {
                            showAppToast("Geçerli bir miktar girin.", ToastType.ERROR)
                            return@setOnClickListener
                        }

                        val (selectedLabel, multiplier) = unitOptions[spUnit.selectedItemPosition]
                        val totalGramsOrMl = amount * multiplier
                        val calculatedCalories = ((product.calories * totalGramsOrMl) / 100.0)
                            .roundToInt()
                            .coerceAtLeast(1)

                        val amountText = if (amount % 1.0 == 0.0) amount.toInt().toString() else amount.toString()
                        val mealTitle = if (multiplier == 1.0) {
                            "${product.name} ($amountText ${product.unit})"
                        } else {
                            val shortUnit = selectedLabel.substringBefore(" (")
                            "${product.name} ($amountText $shortUnit)"
                        }

                        dismiss()
                        showAddMealDialog(
                            prefillName = mealTitle,
                            prefillCalories = calculatedCalories.toString()
                        )
                    }
                }
                show()
            }
    }

    private fun extractPackageGrams(quantity: String): Double? {
        val match = Regex("""(\d+(?:[.,]\d+)?)\s*(kg|g|gr)\b""", RegexOption.IGNORE_CASE).find(quantity)
            ?: return null
        val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].lowercase()
        val grams = if (unit == "kg") value * 1000.0 else value
        return if (grams in 5.0..250.0) grams else null
    }

    private fun updateCalorieUI() {
        if (dailyGoal <= 0) {
            binding.tvCalorieStatus.text = "$totalCaloriesToday kcal"
            binding.progressCalories.max = 100
            binding.progressCalories.setProgressCompat(0, true)
            binding.progressCalories.setIndicatorColor(ContextCompat.getColor(this, R.color.brand_primary))
            binding.tvCaloriePercent.text = "—"
            binding.tvCaloriePercent.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvRemainingCalories.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvRemainingCalories.text = "Hedef belirlemek için Menü > Profil'e gir."
            return
        }

        val percent = (totalCaloriesToday * 100) / dailyGoal
        binding.tvCalorieStatus.text = "$totalCaloriesToday / $dailyGoal kcal"
        binding.tvCaloriePercent.text = "%$percent"
        binding.progressCalories.max = dailyGoal
        binding.progressCalories.setProgressCompat(totalCaloriesToday.coerceAtMost(dailyGoal), true)

        val remaining = dailyGoal - totalCaloriesToday

        val statusColor = ContextCompat.getColor(
            this,
            when {
                remaining < 0 -> R.color.status_danger
                percent >= 85 -> R.color.status_warn
                else -> R.color.status_ok
            }
        )

        binding.progressCalories.setIndicatorColor(statusColor)
        binding.tvRemainingCalories.setTextColor(statusColor)
        binding.tvCaloriePercent.setTextColor(statusColor)

        binding.tvRemainingCalories.text = if (remaining >= 0) {
            "Kalan: $remaining kcal"
        } else {
            "Hedef ${-remaining} kcal aşıldı"
        }
    }

    private fun showAddMealDialog(
        prefillName: String = "",
        prefillCalories: String = "",
        pendingPhoto: PendingPhoto? = null,
        aiResult: AiFoodResult? = null
    ) {
        val sheetDialog = BottomSheetDialog(this)
        val dialogBinding = DialogAddMealBinding.inflate(layoutInflater)
        sheetDialog.setContentView(dialogBinding.root)
        sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheetDialog.behavior.skipCollapsed = true

        var shouldDeletePendingOnDismiss = pendingPhoto != null

        val defaultChipId = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..10 -> R.id.chipBreakfast
            in 11..15 -> R.id.chipLunch
            in 16..21 -> R.id.chipDinner
            else -> R.id.chipSnack
        }
        dialogBinding.chipGroupMealType.check(defaultChipId)

        if (prefillName.isNotEmpty()) dialogBinding.etMealName.setText(prefillName)
        if (prefillCalories.isNotEmpty()) dialogBinding.etMealCalories.setText(prefillCalories)

        if (pendingPhoto != null) {
            dialogBinding.cardMealPreview.setOnClickListener {
                val currentTitle = dialogBinding.etMealName.text?.toString()?.trim()
                    .orEmpty()
                    .ifBlank { "AI Analiz Fotoğrafı" }
                val currentCalories = dialogBinding.etMealCalories.text?.toString()?.trim()?.toIntOrNull() ?: 0
                startActivity(
                    PhotoViewerActivity.createIntentForFile(
                        context = this,
                        filePath = pendingPhoto.file.absolutePath,
                        title = currentTitle,
                        calories = currentCalories
                    )
                )
            }

            lifecycleScope.launch {
                val previewBitmap = MealPhotoHelper.decodeSampledAndRotated(pendingPhoto.file, maxSize = 300)
                if (previewBitmap != null && sheetDialog.isShowing && !isFinishing && !isDestroyed) {
                    dialogBinding.ivMealPreview.setImageBitmap(previewBitmap)
                    dialogBinding.cardMealPreview.visibility = View.VISIBLE
                }
            }
        }

        if (aiResult != null) {
            dialogBinding.cardAiDetails.visibility = View.VISIBLE
            val (badgeText, badgeColor) = when {
                aiResult.fromLabel -> "Etiketten Okundu" to Color.parseColor("#22C55E")
                aiResult.confidence == "high" -> "Yüksek Güven" to Color.parseColor("#22C55E")
                aiResult.confidence == "low" -> "Tahmini (Kontrol Et)" to Color.parseColor("#EF4444")
                else -> "Orta Güven" to Color.parseColor("#F59E0B")
            }
            dialogBinding.tvAiConfidenceBadge.text = badgeText
            dialogBinding.tvAiConfidenceBadge.setTextColor(badgeColor)

            fun updateBreakdownForScale(scale: Double, updateCalorieInput: Boolean) {
                val scaledTotal = (aiResult.calories * scale).roundToInt().coerceAtLeast(1)
                if (updateCalorieInput) {
                    dialogBinding.etMealCalories.setText(scaledTotal.toString())
                }
                dialogBinding.tvAiBreakdown.text = if (aiResult.items.isNotEmpty()) {
                    aiResult.items.joinToString("\n") { item ->
                        val g = (item.grams * scale).roundToInt().coerceAtLeast(1)
                        val kcal = (item.calories * scale).roundToInt().coerceAtLeast(0)
                        "• ${item.name} ($g g) — $kcal kcal"
                    }
                } else {
                    "• Etiket değeri: $scaledTotal kcal"
                }
            }

            updateBreakdownForScale(1.0, updateCalorieInput = false)

            val noteParts = listOfNotNull(
                aiResult.cookingMethod.takeIf { it.isNotEmpty() }?.let { "Yöntem: $it" },
                aiResult.estimationNote.takeIf { it.isNotEmpty() }
            )
            if (noteParts.isNotEmpty()) {
                dialogBinding.tvAiNote.text = noteParts.joinToString(" • ")
                dialogBinding.tvAiNote.visibility = View.VISIBLE
            }

            dialogBinding.chipGroupPortionScale.check(R.id.chipScaleOne)
            dialogBinding.chipGroupPortionScale.setOnCheckedStateChangeListener { _, checkedIds ->
                val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
                val scale = when (checkedId) {
                    R.id.chipScaleHalf -> 0.5
                    R.id.chipScaleThreeQuarter -> 0.75
                    R.id.chipScaleOne -> 1.0
                    R.id.chipScaleOneQuarter -> 1.25
                    R.id.chipScaleOneHalf -> 1.5
                    R.id.chipScaleDouble -> 2.0
                    else -> 1.0
                }
                updateBreakdownForScale(scale, updateCalorieInput = true)
            }

            dialogBinding.btnReanalyze.setOnClickListener {
                val correction = dialogBinding.etReanalyzeHint.text?.toString()?.trim().orEmpty()
                if (correction.isEmpty()) {
                    sheetDialog.showAppToast(
                        "Düzeltme notu yazın (örn: 250g, yağsız, dana eti)",
                        ToastType.INFO
                    )
                    return@setOnClickListener
                }
                if (pendingPhoto != null) {
                    shouldDeletePendingOnDismiss = false
                    sheetDialog.dismiss()
                    analyzeFoodWithAi(
                        pendingPhoto = pendingPhoto,
                        userHint = correction,
                        previousAiResult = aiResult
                    )
                }
            }
        }

        sheetDialog.setOnDismissListener {
            if (shouldDeletePendingOnDismiss && pendingPhoto != null) {
                MealPhotoHelper.deletePendingFile(pendingPhoto.file)
            }
        }

        dialogBinding.btnCancelMeal.setOnClickListener {
            sheetDialog.dismiss()
        }

        dialogBinding.btnSaveMeal.setOnClickListener {
            val name = dialogBinding.etMealName.text.toString().trim()
            val calories = dialogBinding.etMealCalories.text.toString().trim().toIntOrNull()
            val mealType = when (dialogBinding.chipGroupMealType.checkedChipId) {
                R.id.chipBreakfast -> "Kahvaltı"
                R.id.chipLunch -> "Öğle"
                R.id.chipDinner -> "Akşam"
                else -> "Ara Öğün"
            }

            if (name.isEmpty() || calories == null || calories <= 0) {
                sheetDialog.showAppToast("Geçerli yiyecek adı ve kalori girin", ToastType.ERROR)
                return@setOnClickListener
            }

            if (pendingPhoto == null) {
                saveMealToFirestore(name, calories, mealType)
                sheetDialog.dismiss()
                return@setOnClickListener
            }

            val uid = auth.currentUser?.uid ?: return@setOnClickListener
            dialogBinding.btnSaveMeal.isEnabled = false
            dialogBinding.btnCancelMeal.isEnabled = false
            dialogBinding.btnSaveMeal.text = "Kaydediliyor..."
            sheetDialog.setCancelable(false)

            lifecycleScope.launch {
                val mealDocRef = db.collection("users")
                    .document(uid)
                    .collection("meals")
                    .document()

                val savePhotoResult = MealPhotoHelper.saveOriginalPhotoLocally(
                    context = applicationContext,
                    uid = uid,
                    mealId = mealDocRef.id,
                    pending = pendingPhoto
                )

                if (isFinishing || isDestroyed) return@launch

                savePhotoResult.onSuccess { relativePath ->
                    shouldDeletePendingOnDismiss = false
                    MealPhotoHelper.deletePendingFile(pendingPhoto.file)

                    val mealData = hashMapOf<String, Any>(
                        "name" to name,
                        "calories" to calories,
                        "mealType" to mealType,
                        "date" to DateHelper.todayKey(),
                        "createdAt" to System.currentTimeMillis(),
                        "localImagePath" to relativePath
                    )

                    sheetDialog.dismiss()
                    showAppToast("Öğün orijinal fotoğrafıyla kaydedildi.", ToastType.SUCCESS)

                    mealDocRef.set(mealData)
                        .addOnFailureListener { e ->
                            Log.e("MainActivity", "Öğün kayıt hatası", e)
                            MealPhotoHelper.deleteMealPhoto(
                                applicationContext,
                                mealDocRef.id,
                                relativePath
                            )
                            if (!isFinishing && !isDestroyed) {
                                showAppToast("Öğün kaydedilemedi, tekrar deneyin.", ToastType.ERROR)
                            }
                        }
                }.onFailure { e ->
                    Log.e("MainActivity", "Orijinal fotoğraf cihaza kayıt hatası", e)
                    if (sheetDialog.isShowing) {
                        dialogBinding.btnSaveMeal.isEnabled = true
                        dialogBinding.btnCancelMeal.isEnabled = true
                        dialogBinding.btnSaveMeal.text = "Kaydet"
                        sheetDialog.setCancelable(true)
                        sheetDialog.showAppToast("Fotoğraf kaydedilemedi, depolama alanını kontrol edin.", ToastType.ERROR, 3200L)
                    }
                }
            }
        }

        sheetDialog.show()
    }

    private fun saveMealToFirestore(
        name: String,
        calories: Int,
        mealType: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        val mealData = hashMapOf<String, Any>(
            "name" to name,
            "calories" to calories,
            "mealType" to mealType,
            "date" to DateHelper.todayKey(),
            "createdAt" to System.currentTimeMillis()
        )

        db.collection("users")
            .document(uid)
            .collection("meals")
            .add(mealData)
            .addOnFailureListener { e ->
                Log.e("MainActivity", "Öğün kayıt hatası", e)
                if (!isFinishing && !isDestroyed) {
                    showAppToast("Öğün kaydedilemedi, tekrar deneyin", ToastType.ERROR)
                }
            }
    }

    private fun launchFullResCamera() {
        try {
            val imagesDir = File(cacheDir, "images").apply { mkdirs() }
            val photoFile = File(imagesDir, "meal_${System.currentTimeMillis()}.jpg")
            currentPhotoFile = photoFile

            val photoUri: Uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                photoFile
            )
            takePhotoLauncher.launch(photoUri)
        } catch (e: Exception) {
            Log.e("AiPhoto", "Kamera başlatılamadı", e)
            showAppToast("Kamera açılamadı, lütfen tekrar deneyin.", ToastType.ERROR)
        }
    }

    private fun confirmDeleteMeal(meal: Meal) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Öğünü Sil")
            .setMessage("\"${meal.name}\" (${meal.calories} kcal) kaydını silmek istiyor musun?")
            .setPositiveButton("Sil") { _, _ ->
                val uid = auth.currentUser?.uid ?: return@setPositiveButton
                db.collection("users")
                    .document(uid)
                    .collection("meals")
                    .document(meal.id)
                    .delete()
                    .addOnSuccessListener {
                        MealPhotoHelper.deleteMealPhoto(
                            applicationContext,
                            meal.id,
                            meal.localImagePath
                        )
                    }
                    .addOnFailureListener {
                        if (!isFinishing && !isDestroyed) {
                            showAppToast("Silme başarısız oldu", ToastType.ERROR)
                        }
                    }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    companion object {
        private const val KEY_PENDING_CAMERA_PATH = "state_pending_camera_path"
        private const val KEY_PENDING_AI_HINT = "state_pending_ai_hint"
    }
}
