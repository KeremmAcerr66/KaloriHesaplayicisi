package com.example.kalorihesaplaycs

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.example.kalorihesaplaycs.databinding.ActivityPhotoViewerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PhotoViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPhotoViewerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        binding = ActivityPhotoViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        allowScreenSharing(binding.root)

        applyTopOverlayInsets()

        val mealId = intent.getStringExtra(EXTRA_MEAL_ID).orEmpty()
        val mealName = intent.getStringExtra(EXTRA_MEAL_NAME).orEmpty()
        val calories = intent.getIntExtra(EXTRA_CALORIES, 0)
        val localImagePath = intent.getStringExtra(EXTRA_LOCAL_PATH).orEmpty()
        val directFilePath = intent.getStringExtra(EXTRA_DIRECT_FILE_PATH).orEmpty()

        binding.tvPhotoTitle.text = if (calories > 0) "$mealName ($calories kcal)" else mealName
        binding.tvPhotoMeta.text = "Orijinal fotoğraf açılıyor..."
        binding.btnCloseViewer.setOnClickListener { finish() }

        binding.ssivPhoto.apply {
            orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
            setMinimumScaleType(SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE)
            maxScale = 6f
            setDoubleTapZoomScale(1.0f)
            setDoubleTapZoomStyle(SubsamplingScaleImageView.ZOOM_FOCUS_FIXED)
        }

        lifecycleScope.launch {
            val file = resolveDirectAppFile(directFilePath) ?: MealPhotoHelper.resolveOriginalFile(
                context = this@PhotoViewerActivity,
                mealId = mealId,
                localImagePath = localImagePath,
                imageBase64 = ""
            )

            if (isFinishing || isDestroyed) return@launch

            if (file == null || !file.exists()) {
                binding.pbPhotoLoading.visibility = View.GONE
                showAppToast("Fotoğraf bu cihazda bulunamadı.", ToastType.ERROR)
                finish()
                return@launch
            }

            val dimensions = MealPhotoHelper.readOriginalDimensions(file)
            binding.tvPhotoMeta.text = if (dimensions != null) {
                "${dimensions.first} × ${dimensions.second} • Orijinal Kalite (Yakınlaştırmak için dokun)"
            } else {
                "Orijinal Kalite"
            }

            displayOriginalFile(file)
        }
    }

    private fun resolveDirectAppFile(path: String): File? {
        if (path.isBlank()) return null
        return try {
            val candidate = File(path).canonicalFile
            val allowedRoots = listOf(cacheDir.canonicalPath, filesDir.canonicalPath)
            val isInsideApp = allowedRoots.any { root ->
                candidate.path.startsWith(root + File.separator)
            }
            if (isInsideApp && candidate.exists() && candidate.length() > 0L) candidate else null
        } catch (_: Exception) {
            null
        }
    }

    private fun displayOriginalFile(file: File) {
        binding.ssivPhoto.setOnImageEventListener(object :
            SubsamplingScaleImageView.DefaultOnImageEventListener() {
            override fun onReady() {
                binding.pbPhotoLoading.visibility = View.GONE
                val targetDoubleTapScale = maxOf(1.0f, binding.ssivPhoto.minScale * 2.5f)
                    .coerceAtMost(binding.ssivPhoto.maxScale)
                binding.ssivPhoto.setDoubleTapZoomScale(targetDoubleTapScale)
            }

            override fun onImageLoaded() {
                binding.pbPhotoLoading.visibility = View.GONE
            }

            override fun onImageLoadError(e: Exception?) {
                Log.w(TAG, "SubsamplingScaleImageView yükleyemedi, fallback deneniyor", e)
                loadFallbackOriginal(file)
            }
        })

        binding.ssivPhoto.setImage(ImageSource.uri(Uri.fromFile(file)))
    }

    private fun loadFallbackOriginal(file: File) {
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = ImageDecoder.createSource(file)
                        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } else {
                        MealPhotoHelper.decodeSampledAndRotated(file, 4096)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Fallback fotoğraf okuma hatası", e)
                    null
                }
            }

            if (isFinishing || isDestroyed) return@launch
            binding.pbPhotoLoading.visibility = View.GONE

            if (bitmap != null) {
                binding.ssivPhoto.visibility = View.GONE
                binding.ivFallbackPhoto.visibility = View.VISIBLE
                binding.ivFallbackPhoto.setImageBitmap(bitmap)
            } else {
                showAppToast("Fotoğraf görüntülenemedi.", ToastType.ERROR)
                finish()
            }
        }
    }

    private fun applyTopOverlayInsets() {
        val overlay = binding.layoutTopOverlay
        val initialLeft = overlay.paddingLeft
        val initialTop = overlay.paddingTop
        val initialRight = overlay.paddingRight
        val initialBottom = overlay.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(overlay) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                initialLeft + bars.left,
                initialTop + bars.top,
                initialRight + bars.right,
                initialBottom
            )
            insets
        }
    }

    companion object {
        private const val TAG = "PhotoViewerActivity"
        private const val EXTRA_MEAL_ID = "extra_meal_id"
        private const val EXTRA_MEAL_NAME = "extra_meal_name"
        private const val EXTRA_CALORIES = "extra_calories"
        private const val EXTRA_LOCAL_PATH = "extra_local_path"
        private const val EXTRA_DIRECT_FILE_PATH = "extra_direct_file_path"

        fun createIntent(context: Context, meal: Meal): Intent {
            return Intent(context, PhotoViewerActivity::class.java).apply {
                putExtra(EXTRA_MEAL_ID, meal.id)
                putExtra(EXTRA_MEAL_NAME, meal.name)
                putExtra(EXTRA_CALORIES, meal.calories)
                putExtra(EXTRA_LOCAL_PATH, meal.localImagePath)
            }
        }

        fun createIntentForFile(
            context: Context,
            filePath: String,
            title: String,
            calories: Int = 0
        ): Intent {
            return Intent(context, PhotoViewerActivity::class.java).apply {
                putExtra(EXTRA_DIRECT_FILE_PATH, filePath)
                putExtra(EXTRA_MEAL_NAME, title)
                putExtra(EXTRA_CALORIES, calories)
            }
        }
    }
}
