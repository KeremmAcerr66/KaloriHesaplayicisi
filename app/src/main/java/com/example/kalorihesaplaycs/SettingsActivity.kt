package com.example.kalorihesaplaycs

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.kalorihesaplaycs.databinding.ActivitySettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var auth: FirebaseAuth
    private var isUpdatingThemeSwitch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root)
        allowScreenSharing(binding.root)

        auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            finish()
            return
        }

        binding.btnBackSettings.setOnClickListener { finish() }

        setupThemeControls()
        setupAiCacheControls()
        setupAccountControls()
        setupAboutControls()

        binding.tvAppVersion.text = "Kalori Takip • Sürüm ${BuildConfig.VERSION_NAME}"
    }

    private fun setupAboutControls() {
        binding.cardGithubLink.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_PROFILE_URL))
                startActivity(intent)
            } catch (_: Exception) {
                showAppToast("Tarayıcı açılamadı.", ToastType.ERROR)
            }
        }
    }

    private fun setupThemeControls() {
        val isDark = ThemeHelper.isDarkMode(this)
        isUpdatingThemeSwitch = true
        binding.switchDarkTheme.isChecked = isDark
        isUpdatingThemeSwitch = false

        binding.tvThemeStatus.text = if (isDark) "Karanlık tema aktif" else "Açık tema aktif"
        binding.ivThemeIcon.setImageResource(if (isDark) R.drawable.ic_sun else R.drawable.ic_moon)

        binding.cardThemeSetting.setOnClickListener {
            binding.switchDarkTheme.isChecked = !binding.switchDarkTheme.isChecked
        }

        binding.switchDarkTheme.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingThemeSwitch) return@setOnCheckedChangeListener
            if (checked != ThemeHelper.isDarkMode(this)) {
                ThemeHelper.toggleTheme(this)
            }
        }
    }

    private fun setupAiCacheControls() {
        refreshAiCacheCount()

        binding.btnClearAiCache.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("AI Önbelleğini Temizle")
                .setMessage("Aynı fotoğraflar için saklanan analiz sonuçları silinecek. Devam etmek istiyor musun?")
                .setPositiveButton("Temizle") { _, _ ->
                    lifecycleScope.launch {
                        AiResultCache.clear(applicationContext)
                        if (isFinishing || isDestroyed) return@launch
                        refreshAiCacheCount()
                        showAppToast("AI önbelleği temizlendi.", ToastType.SUCCESS)
                    }
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        }
    }

    private fun refreshAiCacheCount() {
        lifecycleScope.launch {
            val count = AiResultCache.count(applicationContext)
            if (isFinishing || isDestroyed) return@launch
            binding.tvAiCacheInfo.text = if (count > 0) {
                "Aynı fotoğraflar için $count kayıtlı analiz sonucu"
            } else {
                "Henüz önbelleğe alınmış analiz yok"
            }
            binding.btnClearAiCache.isEnabled = count > 0
        }
    }

    private fun setupAccountControls() {
        val email = auth.currentUser?.email.orEmpty()
        binding.tvAccountEmail.text = email.ifBlank { "Giriş yapılmış hesap" }

        binding.btnResetPassword.setOnClickListener {
            if (email.isBlank()) {
                showAppToast("Hesabınıza bağlı e-posta bulunamadı.", ToastType.ERROR)
                return@setOnClickListener
            }

            binding.btnResetPassword.isEnabled = false
            auth.sendPasswordResetEmail(email)
                .addOnSuccessListener {
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    binding.btnResetPassword.isEnabled = true
                    showAppToast("Şifre sıfırlama bağlantısı e-postana gönderildi.", ToastType.SUCCESS)
                }
                .addOnFailureListener { e ->
                    if (isFinishing || isDestroyed) return@addOnFailureListener
                    binding.btnResetPassword.isEnabled = true
                    showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR)
                }
        }

        binding.btnSettingsLogout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Çıkış Yap")
                .setMessage("Hesabından çıkış yapmak istiyor musun?")
                .setPositiveButton("Çıkış Yap") { _, _ ->
                    auth.signOut()
                    val intent = Intent(this, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        }
    }

    companion object {
        private const val GITHUB_PROFILE_URL = "https://github.com/KeremmAcerr66"
    }
}
