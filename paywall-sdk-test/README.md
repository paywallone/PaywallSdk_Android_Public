# Paywall Android SDK 2.0 Test Uygulaması

SDK 2.0'ın Masterpass akışlarını gerçek Paywall ve Masterpass test ortamlarında, cihazda ya da emülatörde denemek için kullanılan Android uygulaması (Jetpack Compose). SDK'yı bir üye işyeri uygulaması gibi kullanır: temp token ve intent ID'yi backend'den alıp yapıştırırsınız, ödeme ve kart işlemlerini uygulamadan yaparsınız, commit'i yine backend'den çağırırsınız.

Her SDK çağrısında dört şeyi görürsünüz: üye işyerinin yazacağı Kotlin kodu, SDK'ya verilen parametreler, SDK'nın döndüğü adım ve SDK'nın bu çağrı için Paywall'a ve Masterpass'e attığı HTTP istekleri.

SDK'nın kendisinin dokümanı: [ana README](../README.md).

## İçindekiler

- [Gereksinimler](#gereksinimler)
- [Kurulum ve çalıştırma](#kurulum-ve-çalıştırma)
- [Test akışı](#test-akışı)
- [Ekran](#ekran)
- [Örnek sonuçlar](#örnek-sonuçlar)
- [Sık karşılaşılan hatalar](#sık-karşılaşılan-hatalar)
- [SDK'yı güncelleme](#sdkyı-güncelleme)
- [Proje yapısı](#proje-yapısı)

## Gereksinimler

- Android Studio (güncel sürüm). Komut satırından çalıştırmak için JDK 17; Android Studio'nun içindeki Java da yeterlidir.
- Android 6.0 (API 23) ya da üstü bir emülatör veya cihaz. Masterpass rootlu cihazlarda çalışmaz.
- Paywall'a backend çağrıları yapabileceğiniz bir araç (Postman): temp token için Public, intent ve commit için Private anahtarlar.
- Masterpass test ortamında kullanılabilecek bir telefon numarası ve test kartları.

## Kurulum ve çalıştırma

**Android Studio ile:** `paywall-sdk-test` klasörünü açın (**File > Open**), Gradle senkronizasyonu bitince bir emülatör ya da cihaz seçip **Run 'app'** deyin.

**Komut satırından:**

```bash
cd paywall-sdk-test
./run.sh
```

`run.sh` bağlı bir cihaz ya da açık bir emülatör yoksa ilk sanal cihazı açar, uygulamayı kurar ve başlatır. Hiç sanal cihaz yoksa Android Studio'da **Device Manager**'dan bir tane oluşturun.

Uygulama SDK'yı bu reponun `public-sdk` klasöründen alır (`settings.gradle.kts`). İnternetten SDK indirilmez.

## Test akışı

### 1. Temp token alın (backend)

`POST /api/paywall/temptoken/sdk` — Public anahtar

```json
{
  "ClientCardSave": true,
  "ThreeDSession": false,
  "ClientSdk": true,
  "ScopeBased": false,
  "Scope": 0,
  "ExpiryMin": 1440,
  "IncludeMasterpassSession": true,
  "MasterpassSession": {
    "ReferenceCode": "b0a6c1f4-3f0e-4a3b-9f0d-0a7c2f1d5e11",
    "UserId": "uye-12345",
    "UserPhone": "905xxxxxxxxx",
    "Force3D": false,
    "PhoneVerifiedByMerchant": true
  }
}
```

Cevaptaki `Body.Token`'ı uygulamadaki **Temp token** alanına yapıştırın.

### 2. SDK'yı başlatın

**A) PaywallSdk.create** bölümünde ortamı (DEV, TEST, PROD) ve dili seçip `PaywallSdk.create`'e basın. SDK hazır olunca hesap durumu (`getAccount`) kendiliğinden okunur. Yeni bir temp token için `create` yeniden çağrılır.

### 3. Hesabı okuyun

**B) Hesap ve kartlar** bölümünde hesap durumu ve kartlar görünür.

| `state` | Ne yaparsınız |
|---|---|
| `LINKED` | Kartlar listelenir. Ödemede kullanılacak kartı seçin |
| `NOT_LINKED` | `link`'e basın. Masterpass telefona kod gönderir, kod penceresi açılır. Bittikten sonra kart listesi kendiliğinden yenilenir |
| `NO_ACCOUNT` | Yeni kartla ödeme yapın; kartı kaydederek öderseniz hesap o anda oluşur |

Kart silmek için listedeki `removeCard`'a basın. Kart eklemek için **Yeni kart** bölümünü doldurup koşul kutusunu işaretleyin ve `addCard`'a basın (banka kodu istenir).

### 4. Intent açın (backend)

`POST /api/paywall/masterpass/v2/intent` — Private anahtar

```json
{
  "HalfPayment": false,
  "PaymentDetail": {
    "Amount": 10.00,
    "MerchantUniqueCode": "test-siparis-001",
    "CurrencyId": 1,
    "Installment": 1
  },
  "UserPhone": "905xxxxxxxxx"
}
```

- `UserPhone`, temp token'daki `MasterpassSession.UserPhone` ile aynı olmalı.
- Cevaptaki `Body.MasterpassIntentId`'yi **C) Ödeme** bölümündeki **Intent ID** alanına yapıştırın.
- Bir intent ile yalnızca bir kez ödeme başlatılabilir. Her yeni denemede yeni intent açın.

### 5. Ödemeyi başlatın

**C) Ödeme** bölümünde:

- **Ödeme kaynağı:** Kayıtlı kart (B bölümünde seçili kart), yeni kart ya da yeni kart, kaydederek. Kaydederek ödemede kart adı ve koşul onayı gerekir; banka kodu istenir.
- **Dönüş adresleri:** 3D sonrası ödeyicinin döneceği adresler. Varsayılan `https://example.com/odeme-sonuc?result=success` ve `...=fail`.
- **Ürünler:** Tutarların toplamı intent tutarına eşit olmalı; toplam alanın altında görünür.
- **Müşteri:** İsteğe bağlı.

`sdk.masterpass.pay`'e basın. Kod istenirse kod penceresi açılır: banka ya da Masterpass kodunda `PaywallOtpField`, RTA'da `PaywallRtaField` görünür. **step.submit(code)** kodu gönderir, **step.resend()** yeni kod ister; **Kapat** adımı bırakır ve Masterpass'e bir şey göndermez. 3D istenirse ödeme bölümünde 3D adresi ve **step.redirect(activity)** düğmesi çıkar; düğme adresi Chrome sekmesinde (Custom Tab) açar.

### 6. Commit edin (backend)

Adım `ready_to_commit` olunca (3D'de `redirect_3d` geldiğinde) commit gövdesi ödeme bölümünün altında görünür. **Commit gövdesini kopyala** ile alın ve backend'den gönderin:

`POST /api/paywall/masterpass/payment/commit` — Private anahtar

```json
{
  "SessionId": "153f54ee-08e5-42a4-b69c-3b695aeb9f25",
  "MasterpassPaymentId": "2f502dee-d301-4d7d-87cd-55367dc43457"
}
```

Gövdenin altında adımın `paymentId`, `uniqueCode` ve `merchantUniqueCode` değerleri de görünür. Bunlar Paywall'daki ödemenin numarası, ödemenin benzersiz kodu ve intent'teki sipariş kodudur; commit gövdesine eklenmez, ödemeyi Paywall tarafında bulmak için siparişle birlikte saklanır.

3D'de banka ödeyiciyi dönüş adresine gönderir, sonuç uygulamaya gelmez. Commit gövdesini 3D sayfasına gitmeden önce kopyalayın.

Commit `Result: true` döndükten sonra ödemenin siparişe ait olduğunu `private/query/v2` ile (sipariş kodu ve tutar) doğrulayın.

## Ekran

Üstte uygulama adı, SDK sürümü ve seçili ortam, sağda **Yenile** vardır. Dört sekme:

| Sekme | Ne var |
|---|---|
| Test | Nasıl kullanılır; A) `PaywallSdk.create` (ortam, dil, temp token); B) hesap ve kartlar (`getAccount`, kart listesi, `removeCard`, `link`); yeni kart (güvenli kart alanları, kart adı, koşul onayı, `addCard`); C) ödeme (intent ID, ödeme kaynağı, sipariş bilgileri, `pay`, 3D ve commit kutuları) |
| Akış | Bütün SDK çağrıları sırayla: merchant kodu, SDK'ya verilen parametreler, çağrı sırasında atılan HTTP istekleri ve SDK'nın döndüğü sonuç. **Akışı kopyala (JSON)** ile hepsi kopyalanır; **Anlık durum** SDK'nın o anki durumunu gösterir |
| Ağ | SDK'nın Paywall'a ve Masterpass'e attığı HTTP istekleri: metot, adres, durum kodu, süre, başlıklar ve gövdeler. Token'lar maskelenir |
| Rehber | Akış, adımlar ve bütün hata kodları (anlamı ve ekranın yapacağı), arama ile |

Her düğmenin altında:

- **Durum rozeti:** ✔ success, ⚠ adım (kod ya da 3D bekleniyor), ✖ hata.
- **Ne yapılmalı?:** Sonucun anlamı ve sıradaki adım.
- **Merchant kodu:** Bu çağrı için üye işyerinin yazacağı Kotlin kodu, bu çalıştırmadaki değerlerle.
- **Sonuç JSON:** SDK'nın döndüğü adım ya da veri.

**Yenile** SDK örneğini, hesabı, adımları ve Akış ile Ağ kayıtlarını sıfırlar. Girilen alanlar (temp token, intent ID, kart sahibi, ürünler...) cihazda saklanır ve yenilemede kalır; **Alanları da sil** onları da temizler. Kart numarası, CVV ve kodlar hiç saklanmaz; Masterpass'in güvenli alanında kalırlar.

## Örnek sonuçlar

Her çağrının **Sonuç JSON** alanı, web SDK'nın döndüğü adımla aynı biçimdedir.

Kod istendi (`pay`, `link`, `addCard`):

```json
{
  "status": "otp_required",
  "success": true,
  "kind": "BANK",
  "canResend": true,
  "remainingResends": 3,
  "lastError": null
}
```

3D istendi:

```json
{
  "status": "redirect_3d",
  "success": true,
  "url": "https://...",
  "commit": {
    "sessionId": "153f54ee-08e5-42a4-b69c-3b695aeb9f25",
    "masterpassPaymentId": "2f502dee-d301-4d7d-87cd-55367dc43457",
    "paymentId": 123456,
    "uniqueCode": "e766188a-9881-417e-ba1c-ba091dbbaeb5",
    "merchantUniqueCode": "order-001"
  }
}
```

Doğrulama bitti, commit bekleniyor:

```json
{
  "status": "ready_to_commit",
  "success": true,
  "commit": {
    "sessionId": "153f54ee-08e5-42a4-b69c-3b695aeb9f25",
    "masterpassPaymentId": "2f502dee-d301-4d7d-87cd-55367dc43457",
    "paymentId": 123456,
    "uniqueCode": "e766188a-9881-417e-ba1c-ba091dbbaeb5",
    "merchantUniqueCode": "order-001"
  }
}
```

Başarısız (banka reddi). `cause` yalnızca hata ayıklama içindir; Masterpass'in ya da Paywall'ın asıl kodu oradadır:

```json
{
  "status": "failed",
  "success": false,
  "code": "MASTERPASS_ERROR",
  "message": "Basarisiz işlem, Genel banka hatası oluştu",
  "origin": "MASTERPASS",
  "retryable": true,
  "cause": { "code": "GENERAL_BANK_ERROR", "message": "Basarisiz işlem, Genel banka hatası oluştu", "httpStatus": 400 }
}
```

## Sık karşılaşılan hatalar

| Görünen | Neden | Ne yapılır |
|---|---|---|
| `create` → `INVALID_OPTIONS` | Temp token boş | Token'ı yapıştırın |
| `create` → `PAYWALL_ERROR`, `cause.code: "1001"` | Token bulunamadı: süresi dolmuş ya da başka ortamın token'ı | Seçili ortamdan yeni token alın |
| `create` → `MASTERPASS_SESSION_MISSING` | Token Masterpass oturumu taşımıyor | Temp token'ı `IncludeMasterpassSession: true` ile alın |
| `pay` → `INVALID_PARAMETER` | Intent ID, ürün ya da dönüş adresi eksik veya geçersiz (ürün tutarı 0'dan büyük olmalı); kart kaydında koşul kutusu işaretli değil | Alanları kontrol edin |
| `pay` → `CARD_NOT_FOUND` | Seçilen kart hesapta yok | `getAccount` ile listeyi yenileyin |
| `pay` → `INTENT_ALREADY_USED` | Intent ile daha önce ödeme başlatıldı | Yeni intent açın |
| `pay` → `INTENT_EXPIRED` | Intent'in 15 dakikası doldu | Yeni intent açın |
| `pay` → `INTENT_USER_MISMATCH` | Intent başka bir telefonla açıldı | Intent'i temp token'daki telefonla açın |
| `pay` → `PAYWALL_ERROR` | Ürün toplamı intent tutarına eşit değil ya da Paywall'ın başka bir reddi | `cause` alanındaki Paywall kodunu ve mesajını okuyun |
| `MASTERPASS_ERROR`, `cause.code: "GENERAL_BANK_ERROR"` | Banka reddetti | Test kartının son kullanma tarihini ve CVV'sini kontrol edin |
| `SESSION_EXPIRED` | Temp token'ın ya da Masterpass oturumunun süresi doldu | Yeni temp token alıp `create`'i yeniden çağırın |
| `UNEXPECTED_ERROR` (Masterpass) | Masterpass rootlu cihazda çalışmaz | Rootsuz bir cihaz ya da emülatör kullanın |
| `NETWORK_ERROR`, emülatörde | Emülatör Mac'in DNS ayarını kullanamadı (ör. VPN'den kalan) | Emülatörü `run.sh` ile açın; betik herkese açık DNS ile başlatır |
| `run.sh` → "Emülatör bulunamadı" | Hiç sanal cihaz yok | Android Studio > Device Manager'dan bir sanal cihaz oluşturun |

## SDK'yı güncelleme

Uygulama SDK'yı `../public-sdk` klasöründen, `gradle/libs.versions.toml` içindeki sürümle (`paywall-sdk`) alır. Yeni bir SDK sürümünü yayınlamak için SDK reposunda:

```bash
./publish-public.sh      # testleri çalıştırır, SDK'yı derler, public-sdk/ ve README.md'yi günceller
```

Sürüm numarası değiştiyse `gradle/libs.versions.toml` içindeki `paywall-sdk` değerini de güncelleyin. Yayınlamadan yerel bir SDK derlemesini denemek için: `./gradlew -PpaywallSdkRepo=/yerel/maven/klasoru :app:installDebug`.

## Proje yapısı

```
paywall-sdk-test/
├── run.sh                         Emülatörü açar, uygulamayı kurar ve başlatır
├── settings.gradle.kts            SDK'yı ../public-sdk klasöründen alır
├── gradle/libs.versions.toml      SDK ve kütüphane sürümleri
└── app/src/main/kotlin/paywall/testtool/
    ├── MainActivity.kt            Sekmeler, üst çubuk, Yenile
    ├── HarnessScreen.kt           Test sekmesi
    ├── HarnessState.kt            Bütün SDK çağrıları ve form alanları
    ├── Dialogs.kt                 Kod penceresi, yenileme ve kart silme onayı
    ├── FlowScreen.kt              Akış sekmesi
    ├── NetworkScreen.kt           Ağ sekmesi
    ├── GuideScreen.kt, GuideData.kt   Rehber sekmesi ve hata kodları
    ├── Guidance.kt                "Ne yapılmalı?" metinleri
    ├── CodeSamples.kt             Merchant kodu örnekleri
    └── SdkJson.kt                 Sonuçların JSON görünümü
```
