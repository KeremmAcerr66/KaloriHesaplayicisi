# Kalori Takip

Yapay zeka destekli fotoğraf analizi, barkod tarama, günlük kalori ve su takibi sunan modern Android uygulaması.

## Özellikler

- **Yapay Zeka Yemek Analizi (Firebase AI Logic / Gemini):** Kamera veya galeriden yüklenen yemek fotoğraflarını malzeme ve gramaj bazlı analiz ederek kalori tahmini yapar. Porsiyon çarpanı (`0.5×` – `2×`), ipucu ile yeniden hesaplama ve aynı fotoğraf için kalıcı sonuç önbelleği içerir.
- **Barkod Tarama (ML Kit + Open Food Facts):** Paketli ürünlerin barkodunu okutarak bardak, dilim, tam paket veya gram cinsinden kalori hesaplar.
- **Kişisel Hedef & BMR Hesabı:** Mifflin-St Jeor formülü ile günlük kalori hedefi, kilo hedefine göre tahmini bitiş geri sayımı ve kiloya bağlı dinamik su hedefi.
- **Orijinal Kalite Fotoğraf Görüntüleme:** Çekilen/yüklenen yemek fotoğrafları kalite kaybı olmadan cihazda saklanır ve tam ekran yakınlaştırmalı görüntüleyici (`SubsamplingScaleImageView`) ile açılır.
- **Geçmiş Kayıtlar:** Takvim veya gün navigasyonu ile geçmiş günlerin kalori, su tüketimi ve yemek fotoğraflarını inceleme.
- **Güvenlik & Gizlilik:** Giriş ve kayıt ekranlarında ekran görüntüsü/kayıt engeli (`FLAG_SECURE`), APK içine gömülü API anahtarı olmadan Firebase App Check doğrulaması.
- **Açık & Koyu Tema:** Material 3 tasarım dili, dairesel kalori halkası ve sağdan açılan yan menü.

## Teknolojiler

- **Dil & Arayüz:** Kotlin, Android Views (XML), ViewBinding, Material 3, Coroutines
- **Backend & Servisler:** Firebase Authentication, Cloud Firestore, Firebase AI Logic, Firebase App Check
- **Tarama & Medya:** Google Play Services Code Scanner (ML Kit), OkHttp (Open Food Facts API v2), Subsampling Scale Image View

## Kurulum

1. Depoyu klonlayın ve Android Studio ile açın.
2. Firebase Console'da bir proje oluşturup Android uygulaması olarak `com.example.kalorihesaplaycs` paket adını ekleyin.
3. İndirdiğiniz `google-services.json` dosyasını `app/google-services.json` konumuna yerleştirin.
4. Firebase Console üzerinden:
   - **Authentication** (E-posta/Şifre) ve **Cloud Firestore** servislerini etkinleştirin.
   - **AI Logic** bölümünden **Gemini Developer API**'yi aktifleştirin.
   - Debug geliştirme için Logcat'te yazan `DebugAppCheckProvider` token'ını **App Check → Manage debug tokens** bölümüne ekleyin.
5. Projeyi cihazınızda veya emülatörde çalıştırın.
