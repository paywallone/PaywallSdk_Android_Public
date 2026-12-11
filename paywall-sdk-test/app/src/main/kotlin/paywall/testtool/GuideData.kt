package paywall.testtool

import paywall.sdk.ErrorOrigin

/** One `code` of a failed step or a `PaywallSdkException`: what it means and what the screen does. */
class ErrorInfo(val code: String, val meaning: String, val action: String? = null)

class ErrorGroup(val origin: ErrorOrigin, val title: String, val codes: List<ErrorInfo>)

/** The README's error tables ("Hatalar"). */
object GuideData {

    val errorGroups: List<ErrorGroup> = listOf(
        ErrorGroup(
            ErrorOrigin.SDK,
            "SDK kodları (origin = SDK)",
            listOf(
                ErrorInfo("INVALID_OPTIONS", "create parametreleri geçersiz (örneğin boş token)", "Temp token'ı ve ortamı kontrol edin"),
                ErrorInfo(
                    "INVALID_PARAMETER",
                    "Fonksiyon parametresi eksik ya da geçersiz (örneğin boş intentId, geçersiz dönüş adresi, boş ürün listesi, 0 ya da daha küçük ürün tutarı), " +
                        "ya da Masterpass koşul kutusu işaretli değil",
                    "Parametreyi düzeltin; kart kaydında koşul kutusunu işaretletin",
                ),
                ErrorInfo("INVALID_CARD_NUMBER", "Kart numarası geçersiz; Masterpass'e gidilmedi", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("INVALID_EXPIRY_DATE", "Son kullanma tarihi geçersiz; Masterpass'e gidilmedi", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("INVALID_CVV", "CVV geçersiz; Masterpass'e gidilmedi", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("INVALID_CARD_HOLDER_NAME", "Kart üzerindeki isim geçersiz; Masterpass'e gidilmedi", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("INVALID_CARD_ALIAS", "Kart adı boş ya da kart numarası içeriyor", "Başka bir kart adı isteyin"),
                ErrorInfo("CARD_NOT_FOUND", "Kayıtlı kartla ödemede hesapta o adla kart yok", "Kart listesini getAccount() ile yenileyin"),
                ErrorInfo("NETWORK_ERROR", "Paywall ya da Masterpass'e ulaşılamadı", "Bağlantıyı kontrol edip yeni intent ile yeniden deneyin; para çekilmedi"),
                ErrorInfo("TIMEOUT", "Paywall ya da Masterpass zamanında cevap vermedi", "Yeni intent ile yeniden deneyin; para çekilmedi"),
                ErrorInfo("INVALID_RESPONSE", "Sunucudan beklenmeyen cevap geldi", "Yeniden deneyin; sürerse Paywall'a bildirin"),
                ErrorInfo("SESSION_EXPIRED", "Temp token ya da Masterpass oturumunun süresi doldu", "Yeni temp token alıp PaywallSdk.create ile yeniden başlatın"),
                ErrorInfo("MASTERPASS_SESSION_MISSING", "Temp token Masterpass oturumu taşımıyor", "Sunucu temp token'ı IncludeMasterpassSession: true ile almalı"),
                ErrorInfo("MARK_FAILED", "Doğrulama bitti ama bildirim Paywall'a ulaştırılamadı", "Yeni intent ile pay'i tekrarlayın"),
                ErrorInfo("INVALID_3D_URL", "Masterpass'in döndüğü 3D adresi güvenli (https) değil", "Yeniden deneyin; sürerse Paywall'a bildirin"),
                ErrorInfo(
                    "UNSUPPORTED_VERIFICATION",
                    "Hesap işleminde (kart ekleme, hesap bağlama) Masterpass 3D istedi; ya da güvenlik kodu (CVV) doğrulaması " +
                        "istedi (Android'de desteklenmez)",
                    "Başka bir kart ya da ödeme yöntemi önerin",
                ),
                ErrorInfo("CODE_LOCKED", "Kod kapandı ve yeniden gönderme hakkı kalmadı", "Ödemeyi baştan başlatın"),
                ErrorInfo("UNEXPECTED_ERROR", "Beklenmeyen bir hata, örneğin Masterpass'in desteklemediği rootlu bir cihaz. Asıl hata cause alanında", "cause alanına bakın"),
            ),
        ),
        ErrorGroup(
            ErrorOrigin.PAYWALL,
            "Paywall kodları (origin = PAYWALL)",
            listOf(
                ErrorInfo("INTENT_NOT_FOUND", "(100) Intent bulunamadı", "Yeni intent ile yeniden deneyin"),
                ErrorInfo("INTENT_EXPIRED", "(101) Intent'in 15 dakikası doldu", "Yeni intent ile yeniden deneyin"),
                ErrorInfo("INTENT_CLOSED", "(102) Aynı sipariş koduyla yeni intent açıldığı için bu intent iptal edildi", "Güncel intent'i kullanın"),
                ErrorInfo("INTENT_PAID", "(103; ödeme başlatmada 4) Sipariş ödenmiş ya da aynı gün o kodla ödeme yapılmış", "Ödemeyi yeniden başlatmayın; siparişin durumunu sunucudan okuyun"),
                ErrorInfo("INTENT_ALREADY_USED", "(105) Bu intent ile ödeme zaten başlatılmış (örneğin başka bir cihazda)", "Yeni intent ile yeniden deneyin"),
                ErrorInfo("INTENT_USER_MISMATCH", "(108) Intent başka bir telefonla açılmış", "Intent'i temp token'daki telefonla açın"),
                ErrorInfo("PAYMENT_IN_PROGRESS", "(98, 99) Bu sipariş için devam eden bir ödeme var", "Siparişin durumunu sunucudan okuyun"),
                ErrorInfo("INTEGRATION_ERROR", "(66) Masterpass ödeme geçidi tanımlı değil", "Geçit tanımını tamamlayın"),
                ErrorInfo("SESSION_EXPIRED", "Temp token'ın süresi doldu", "Yeni temp token ile SDK'yı yeniden başlatın"),
                ErrorInfo("PAYWALL_ERROR", "Paywall'ın diğer bütün hataları. Paywall'ın asıl kodu cause alanında", "Mesajı gösterin; retryable ise yeniden deneyin"),
            ),
        ),
        ErrorGroup(
            ErrorOrigin.MASTERPASS,
            "Masterpass kodları (origin = MASTERPASS)",
            listOf(
                ErrorInfo("SESSION_EXPIRED", "Masterpass oturumunun süresi doldu ya da oturum token'ının istek hakkı bitti", "Yeni temp token ile SDK'yı yeniden başlatın"),
                ErrorInfo("AUTHENTICATION_FAILED", "Ödeme denemesinin Masterpass token'ı kullanıldı (token başına en çok üç istek)", "Yeni intent ile pay'i tekrarlayın; yeni deneme yeni token alır"),
                ErrorInfo("PAYMENT_MISMATCH", "İstekteki tutar, taksit, işlem türü, sipariş numarası ya da para birimi intent'tekiyle tutmuyor", "Ödemeyi baştan başlatın"),
                ErrorInfo("INTEGRATION_ERROR", "Üye işyeri ya da Paywall tanımında sorun var", "Genel bir mesaj gösterin, Paywall'a bildirin"),
                ErrorInfo("ACCOUNT_NOT_FOUND", "Masterpass hesabı yok", "Hesap açma akışını sunun"),
                ErrorInfo("ACCOUNT_NOT_LINKED", "Hesap üye işyerine bağlı değil", "link() çağırın"),
                ErrorInfo("ACCOUNT_UNAVAILABLE", "Hesap bloke, silinmiş ya da güvenlik nedeniyle kapalı", "Masterpass dışı bir ödeme yöntemi önerin"),
                ErrorInfo("ACCOUNT_IN_USE", "Kullanıcı kimliği başka bir hesaba bağlı", "Mesaj gösterin"),
                ErrorInfo(
                    "ACCOUNT_LINKED_TO_OTHER_USER",
                    "Telefonun Masterpass hesabı sitede başka bir üyeliğe bağlı",
                    "Mesaj gösterin",
                ),
                ErrorInfo("PHONE_NUMBER_CHANGED", "Hesaptaki telefon numarası güncel değil", "Mesaj gösterin"),
                ErrorInfo("CARD_NOT_FOUND", "Kart bulunamadı", "Kart listesini getAccount() ile yenileyin"),
                ErrorInfo("CARD_ALREADY_EXISTS", "Kart hesapta zaten kayıtlı", "Mesaj gösterin"),
                ErrorInfo("CARD_ALIAS_IN_USE", "Kart adı başka bir kartta kullanılıyor (SDK da kontrol eder)", "Başka bir kart adı isteyin"),
                ErrorInfo("INVALID_CARD_ALIAS", "Kart adı kart numarası içeriyor", "Başka bir kart adı isteyin"),
                ErrorInfo("MAX_NUMBER_OF_CARDS_REACHED", "Hesap en fazla kart sayısında", "Bir kartı sildirin ya da kaydetmeden ödemeyi önerin"),
                ErrorInfo("INVALID_CARD_NUMBER", "Kart numarası geçersiz", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("INVALID_CVV", "CVV geçersiz", "Kart bilgisini yeniden girdirin"),
                ErrorInfo("CARD_NOT_SUPPORTED", "Kart, kart türü ya da banka bu işlemi desteklemiyor", "Başka bir kart isteyin"),
                ErrorInfo("VERIFICATION_FAILED", "Doğrulama (kod, 3D, RTA) başarısız", "Ödemeyi yeniden deneyin"),
                ErrorInfo("CODE_LOCKED", "Kod kapandı ve yeniden gönderme hakkı kalmadı", "Ödemeyi baştan başlatın"),
                ErrorInfo("TOO_MANY_CODE_REQUESTS", "Kısa sürede çok fazla kod istendi", "Ödeyiciye biraz beklemesini söyleyin"),
                ErrorInfo("BANK_UNAVAILABLE", "Bankaya ya da sanal POS'a ulaşılamadı", "Yeniden deneyin"),
                ErrorInfo("MASTERPASS_ERROR", "Listede olmayan bir ret; banka retleri (örneğin yetersiz bakiye) dahil. message Masterpass'in açıklamasıdır", "Mesajı gösterin"),
            ),
        ),
    )

    /** The entry for [code], preferring the group of [origin] (`SESSION_EXPIRED` is in all three). */
    fun error(code: String, origin: ErrorOrigin): ErrorInfo? =
        errorGroups.firstOrNull { it.origin == origin }?.codes?.firstOrNull { it.code == code }
            ?: errorGroups.firstNotNullOfOrNull { group -> group.codes.firstOrNull { it.code == code } }
}
