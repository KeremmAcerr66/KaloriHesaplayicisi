package com.example.kalorihesaplaycs

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException

object AuthErrorHelper {

    fun getMessage(e: Exception): String {
        return when (e) {
            is FirebaseNetworkException ->
                "İnternet bağlantınızı kontrol edip tekrar deneyin."
            is FirebaseTooManyRequestsException ->
                "Çok fazla hatalı deneme yaptınız. Lütfen biraz bekleyin."
            is FirebaseAuthException -> when (e.errorCode) {
                "ERROR_INVALID_EMAIL" ->
                    "Lütfen geçerli bir e-posta adresi girin."
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND",
                "ERROR_INVALID_CREDENTIAL" ->
                    "E-posta adresiniz veya şifreniz hatalı."
                "ERROR_EMAIL_ALREADY_IN_USE" ->
                    "Bu e-posta adresiyle zaten bir hesap mevcut."
                "ERROR_WEAK_PASSWORD" ->
                    "Şifreniz çok zayıf. Daha güçlü bir şifre belirleyin."
                "ERROR_USER_DISABLED" ->
                    "Bu hesap devre dışı bırakılmış."
                "ERROR_TOO_MANY_REQUESTS" ->
                    "Çok fazla deneme yapıldı. Lütfen biraz sonra tekrar deneyin."
                "ERROR_REQUIRES_RECENT_LOGIN" ->
                    "Güvenlik için lütfen çıkış yapıp tekrar giriş yaptıktan sonra deneyin."
                else ->
                    "İşlem gerçekleştirilemedi. Bilgilerinizi kontrol edip tekrar deneyin."
            }
            else ->
                "Beklenmeyen bir hata oluştu. Lütfen tekrar deneyin."
        }
    }
}