package com.example.kalorihesaplaycs

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.kalorihesaplaycs.databinding.ActivityRegisterBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupEdgeToEdge(binding.root, includeIme = true)
        blockScreenCapture(binding.root)
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        binding.btnSignUp.setOnClickListener {
            val firstName = binding.etFirstName.text.toString().trim()
            val lastName = binding.etLastName.text.toString().trim()
            val email = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()
            val passwordConfirm = binding.etPasswordConfirm.text.toString().trim()

            if (firstName.isEmpty() || lastName.isEmpty() || email.isEmpty() || password.isEmpty()) {
                showAppToast("Lütfen tüm alanları doldurun", ToastType.ERROR)
                return@setOnClickListener
            }

            if (password.length < 8) {
                showAppToast("Şifre en az 8 karakter olmalı", ToastType.ERROR)
                return@setOnClickListener
            }

            if (password != passwordConfirm) {
                showAppToast("Şifreler birbiriyle eşleşmiyor", ToastType.ERROR)
                return@setOnClickListener
            }

            setSigningUp(true)

            auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener { result ->
                    val createdUser = result.user
                    if (createdUser == null) {
                        if (!isFinishing && !isDestroyed) {
                            setSigningUp(false)
                            showAppToast("Hesap oluşturulamadı, lütfen tekrar deneyin.", ToastType.ERROR)
                        }
                        return@addOnSuccessListener
                    }

                    val userMap = hashMapOf(
                        "firstName" to firstName,
                        "lastName" to lastName,
                        "fullName" to "$firstName $lastName",
                        "email" to email,
                        "dailyCalorieGoal" to 0
                    )

                    db.collection("users").document(createdUser.uid)
                        .set(userMap)
                        .addOnSuccessListener {
                            if (isFinishing || isDestroyed) return@addOnSuccessListener
                            showAppToast("Kayıt başarılı!", ToastType.SUCCESS)
                            binding.root.postDelayed({
                                if (isFinishing || isDestroyed) return@postDelayed
                                val intent = Intent(this, MainActivity::class.java)
                                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                startActivity(intent)
                            }, 1000L)
                        }
                        .addOnFailureListener { e ->
                            createdUser.delete().addOnCompleteListener {
                                auth.signOut()
                                if (isFinishing || isDestroyed) return@addOnCompleteListener
                                setSigningUp(false)
                                showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR, 3200L)
                            }
                        }
                }
                .addOnFailureListener { e ->
                    if (isFinishing || isDestroyed) return@addOnFailureListener
                    setSigningUp(false)
                    showAppToast(AuthErrorHelper.getMessage(e), ToastType.ERROR, 3200L)
                }
        }

        binding.tvBackToLogin.setOnClickListener {
            finish()
        }
    }

    private fun setSigningUp(loading: Boolean) {
        binding.btnSignUp.isEnabled = !loading
        binding.tvBackToLogin.isEnabled = !loading
        binding.btnSignUp.text = if (loading) "Hesap oluşturuluyor..." else "Kayıt Ol"
    }
}
