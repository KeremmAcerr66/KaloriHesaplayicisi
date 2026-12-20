package com.example.kalorihesaplaycs

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.kalorihesaplaycs.databinding.ActivityLoginBinding
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var auth: FirebaseAuth
    private var isAuthInProgress = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root, includeIme = true)
        blockScreenCapture(binding.root)
        auth = FirebaseAuth.getInstance()

        binding.btnLogin.setOnClickListener {
            if (isAuthInProgress) return@setOnClickListener

            val email = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                showAppToast("E-posta ve şifre boş bırakılamaz", ToastType.ERROR)
                return@setOnClickListener
            }

            setAuthLoading(true)

            auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener {
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    goToMain()
                }
                .addOnFailureListener { e ->
                    if (isFinishing || isDestroyed) return@addOnFailureListener
                    setAuthLoading(false)
                    showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR)
                }
        }

        binding.tvForgotPassword.setOnClickListener {
            if (isAuthInProgress) return@setOnClickListener

            val email = binding.etEmail.text.toString().trim()
            if (email.isEmpty()) {
                showAppToast("Önce e-posta adresini yazmalısın", ToastType.ERROR)
                return@setOnClickListener
            }

            binding.tvForgotPassword.isEnabled = false
            auth.sendPasswordResetEmail(email)
                .addOnSuccessListener {
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    binding.tvForgotPassword.isEnabled = true
                    showAppToast("Şifre sıfırlama bağlantısı e-postana gönderildi", ToastType.SUCCESS)
                }
                .addOnFailureListener { e ->
                    if (isFinishing || isDestroyed) return@addOnFailureListener
                    binding.tvForgotPassword.isEnabled = true
                    showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR)
                }
        }

        binding.btnRegister.setOnClickListener {
            if (isAuthInProgress) return@setOnClickListener
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun setAuthLoading(loading: Boolean) {
        isAuthInProgress = loading
        binding.btnLogin.isEnabled = !loading
        binding.btnRegister.isEnabled = !loading
        binding.tvForgotPassword.isEnabled = !loading
        binding.btnLogin.text = if (loading) "Giriş yapılıyor..." else "Giriş Yap"
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
