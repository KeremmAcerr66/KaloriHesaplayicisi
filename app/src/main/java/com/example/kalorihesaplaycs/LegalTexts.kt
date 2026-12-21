package com.example.kalorihesaplaycs

object LegalTexts {

    const val PRIVACY_POLICY_URL =
        "https://keremmacerr66.github.io/KaloriHesaplayicisi/privacy-policy.html"
    const val DELETE_ACCOUNT_URL =
        "https://keremmacerr66.github.io/KaloriHesaplayicisi/delete-account.html"

    val privacyPolicyBody: String = """
        Son Güncelleme: 21 Aralık 2026

        Kalori Takip uygulaması, kullanıcı gizliliğine önem verir. Bu politika; hangi verilerin toplandığını, nasıl işlendiğini ve nasıl silebileceğinizi açıklar.

        1. Toplanan Veriler
        • Hesap Bilgileri: Ad, soyad ve e-posta adresi (Firebase Authentication).
        • Profil ve Hedef Bilgileri: Cinsiyet, yaş, boy, kilo, hedef kilo, aktivite seviyesi ve hesaplanan günlük kalori/su hedefi.
        • Günlük Kayıtlar: Eklediğiniz öğün adları, kalori değerleri, öğün türleri, tarihler ve günlük su tüketimi (Cloud Firestore).
        • Yemek Fotoğrafları: Seçtiğiniz yemek fotoğrafları kalıcı olarak yalnızca kendi cihazınızın uygulama klasöründe saklanır; bulut sunucularına kalıcı olarak yüklenmez.

        2. Üçüncü Taraf Servisler
        • Google Firebase (Authentication, Cloud Firestore, App Check, Analytics): Oturum yönetimi, verilerinizin güvenli saklanması ve uygulama güvenliği için kullanılır.
        • Firebase AI Logic (Google Gemini): Yalnızca "AI Fotoğraf" özelliğini kullandığınızda, seçtiğiniz fotoğrafın küçültülmüş kopyası yemek ve kalori tahmini yapılması amacıyla geçici olarak işlenir.
        • Open Food Facts API: Barkod tarama özelliğini kullandığınızda yalnızca okutulan barkod numarası ürün bilgisi getirmek için sorgulanır.

        3. Veri Güvenliği
        Verileriniz şifreli bağlantılar (HTTPS/TLS) üzerinden iletilir ve yalnızca kendi kullanıcı hesabınızla erişilebilecek şekilde saklanır. Kişisel verileriniz üçüncü taraflara satılmaz veya reklam amacıyla paylaşılmaz.

        4. Hesap ve Verilerin Silinmesi
        Uygulama içinden Menü → Ayarlar → "Hesabımı Kalıcı Olarak Sil" adımını kullanarak hesabınızı, tüm öğün/su kayıtlarınızı ve cihazınızdaki uygulama fotoğraflarını anında ve kalıcı olarak silebilirsiniz.

        5. İletişim
        Gizlilik ve veri talepleriniz için: keremacerr@gmail.com
    """.trimIndent()

    val healthDisclaimerBody: String = """
        Kalori Takip uygulaması yalnızca genel bilgilendirme ve kişisel takip amaçlıdır.

        • Günlük kalori hedefi (Mifflin-St Jeor formülü), tahmini hedef bitiş süresi ve su tüketim önerileri genel ortalamalara dayanır.
        • Yapay zeka fotoğraf analizinden elde edilen yemek adları, gramajlar ve kalori değerleri yaklaşık tahminlerdir; pişirme yağı, porsiyon derinliği ve gizli içeriklere göre farklılık gösterebilir.
        • Barkod tarama sonuçları Open Food Facts topluluk veritabanından alınır; ürün ambalajı üzerindeki güncel besin değeri tablosunu esas alınız.
        • Bu uygulama tıbbi tanı, tedavi veya profesyonel diyetisyen/hekim tavsiyesi yerine geçmez. Sağlık durumunuz veya özel bir beslenme programınız varsa mutlaka bir sağlık uzmanına danışınız.
    """.trimIndent()
}
