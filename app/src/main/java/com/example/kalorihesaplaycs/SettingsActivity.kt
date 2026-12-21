package com.example.kalorihesaplaycs

import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.view.Window
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.kalorihesaplaycs.databinding.ActivitySettingsBinding
import com.example.kalorihesaplaycs.databinding.DialogDeleteAccountBinding
import com.example.kalorihesaplaycs.databinding.DialogFeedbackBinding
import com.google.android.gms.tasks.Task
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private var isUpdatingThemeSwitch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root)
        allowScreenSharing(binding.root)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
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
        binding.cardPrivacyPolicy.setOnClickListener {
            showLegalDocumentDialog(
                title = "Gizlilik Politikası",
                body = LegalTexts.privacyPolicyBody,
                webUrl = LegalTexts.PRIVACY_POLICY_URL
            )
        }

        binding.cardHealthDisclaimer.setOnClickListener {
            showLegalDocumentDialog(
                title = "Sağlık & AI Bilgilendirmesi",
                body = LegalTexts.healthDisclaimerBody,
                webUrl = null
            )
        }

        binding.cardGithubLink.setOnClickListener {
            openExternalUrl(GITHUB_PROFILE_URL)
        }

        binding.cardFeedback.setOnClickListener {
            showFeedbackDialog()
        }
    }

    private fun showFeedbackDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val fBinding = DialogFeedbackBinding.inflate(layoutInflater)
        dialog.setContentView(fBinding.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            val width = (resources.displayMetrics.widthPixels * 0.92).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        fBinding.btnCloseFeedback.setOnClickListener { dialog.dismiss() }

        fBinding.btnSendFeedback.setOnClickListener {
            val message = fBinding.etFeedbackMessage.text?.toString()?.trim().orEmpty()
            if (message.length < 3) {
                dialog.showAppToast("Lütfen en az birkaç karakter yaz.", ToastType.ERROR)
                return@setOnClickListener
            }

            fBinding.btnSendFeedback.isEnabled = false
            fBinding.btnCloseFeedback.isEnabled = false
            fBinding.btnSendFeedback.text = "Gönderiliyor..."
            dialog.setCancelable(false)

            val userEmail = auth.currentUser?.email.orEmpty()
            lifecycleScope.launch {
                val (success, infoMsg) = FeedbackSender.sendFeedback(message, userEmail)
                if (isFinishing || isDestroyed) return@launch

                if (success) {
                    dialog.dismiss()
                    showAppToast(infoMsg, ToastType.SUCCESS, 3200L)
                } else {
                    fBinding.btnSendFeedback.isEnabled = true
                    fBinding.btnCloseFeedback.isEnabled = true
                    fBinding.btnSendFeedback.text = "Gönder"
                    dialog.setCancelable(true)
                    dialog.showAppToast(infoMsg, ToastType.ERROR, 3400L)
                }
            }
        }

        dialog.show()
    }

    private fun showLegalDocumentDialog(title: String, body: String, webUrl: String?) {
        val density = resources.displayMetrics.density
        val padH = (22 * density).toInt()
        val padV = (14 * density).toInt()

        val tv = TextView(this).apply {
            text = body
            textSize = 13.5f
            setLineSpacing(4f * density, 1f)
            setPadding(padH, padV, padH, padV)
        }
        val scroll = ScrollView(this).apply {
            addView(tv)
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Kapat", null)

        if (!webUrl.isNullOrBlank()) {
            builder.setNeutralButton("Web'de Aç") { _, _ ->
                openExternalUrl(webUrl)
            }
        }

        builder.show()
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            showAppToast("Tarayıcı açılamadı.", ToastType.ERROR)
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
                    navigateToLogin()
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        }

        binding.btnDeleteAccount.setOnClickListener {
            showDeleteAccountDialog()
        }
    }

    private fun showDeleteAccountDialog() {
        val currentUser = auth.currentUser ?: return
        val email = currentUser.email.orEmpty()
        if (email.isBlank()) {
            showAppToast("Hesap bilgisi doğrulanamadı.", ToastType.ERROR)
            return
        }

        val dialogBinding = DialogDeleteAccountBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Hesabı Kalıcı Olarak Sil")
            .setView(dialogBinding.root)
            .setPositiveButton("Kalıcı Olarak Sil", null)
            .setNegativeButton("Vazgeç", null)
            .create()

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val negativeBtn = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)

            positiveBtn.setOnClickListener {
                val password = dialogBinding.etDeletePassword.text?.toString()?.trim().orEmpty()
                if (password.isEmpty()) {
                    dialog.showAppToast("Lütfen mevcut şifreni gir.", ToastType.ERROR)
                    return@setOnClickListener
                }

                positiveBtn.isEnabled = false
                negativeBtn.isEnabled = false
                positiveBtn.text = "Siliniyor..."
                dialog.setCancelable(false)

                lifecycleScope.launch {
                    try {
                        val credential = EmailAuthProvider.getCredential(email, password)
                        currentUser.reauthenticate(credential).awaitTask()

                        val uid = currentUser.uid
                        deleteAllUserFirestoreData(uid)
                        MealPhotoHelper.deleteAllUserPhotos(applicationContext, uid)
                        AiResultCache.clear(applicationContext)

                        currentUser.delete().awaitTask()
                        auth.signOut()

                        if (!isFinishing && !isDestroyed) {
                            dialog.dismiss()
                            showAppToast("Hesabın ve tüm verilerin kalıcı olarak silindi.", ToastType.SUCCESS)
                            navigateToLogin()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Hesap silme hatası", e)
                        if (!isFinishing && !isDestroyed && dialog.isShowing) {
                            positiveBtn.isEnabled = true
                            negativeBtn.isEnabled = true
                            positiveBtn.text = "Kalıcı Olarak Sil"
                            dialog.setCancelable(true)
                            dialog.showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR, 3400L)
                        }
                    }
                }
            }
        }

        dialog.show()
    }

    private suspend fun deleteAllUserFirestoreData(uid: String) = withContext(Dispatchers.IO) {
        val userDocRef = db.collection("users").document(uid)
        deleteCollectionInBatches(userDocRef.collection("meals"))
        deleteCollectionInBatches(userDocRef.collection("water_logs"))
        userDocRef.delete().awaitTask()
    }

    private suspend fun deleteCollectionInBatches(collection: CollectionReference) {
        while (true) {
            val snapshot = collection.limit(400).get().awaitTask()
            if (snapshot.isEmpty) break
            val batch = db.batch()
            for (doc in snapshot.documents) {
                batch.delete(doc.reference)
            }
            batch.commit().awaitTask()
            if (snapshot.size() < 400) break
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }

    private fun navigateToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
    }

    companion object {
        private const val TAG = "SettingsActivity"
        private const val GITHUB_PROFILE_URL = "https://github.com/KeremmAcerr66"
    }
}
