# Paywall Android SDK

Paywall Android SDK'nın üye işyerlerine dağıtılan paketi, dokümanı ve test uygulaması. SDK, Android uygulamanıza Masterpass ile ödeme, kart yönetimi ve ön provizyon eklemek için kullanılır.

**Sürüm:** `2.0.0` · Sürümler arasındaki değişiklikler: [CHANGELOG.md](CHANGELOG.md)

| Klasör | İçerik |
|---|---|
| [`public-sdk/`](public-sdk/) | SDK'nın dağıtım paketi (Maven deposu biçiminde `.aar` ve `.pom`). Bu klasörü projenize kopyalarsınız; ayrıntılar aşağıdaki [Kurulum](#kurulum) bölümünde. 1.x sürümü (`1.0.0`) de aynı klasördedir |
| [`paywall-sdk-test/`](paywall-sdk-test/) | SDK'nın bütün fonksiyonlarını cihazda ya da emülatörde deneyen test uygulaması. Her çağrıda merchant kodunu, giden istekleri ve SDK'nın döndüğü sonucu gösterir. Kurulum ve kullanım: [`paywall-sdk-test/README.md`](paywall-sdk-test/README.md) |

## Hızlı başlangıç

```kotlin
// settings.gradle.kts: maven { url = uri("public-sdk"); content { includeGroup("paywall") } }
// app/build.gradle.kts: implementation("paywall:paywall-android-sdk:2.0.0")
val sdk = PaywallSdk.create(PaywallEnvironment.PROD, tempToken)
val account = sdk.masterpass.getAccount()
```

Test uygulamasını çalıştırmak için:

```bash
cd paywall-sdk-test
./run.sh
```

Bu sayfanın geri kalanı SDK'nın tam dokümanıdır.

---

# Paywall Android SDK 2.0 — Masterpass

Android uygulamanıza Masterpass ile ödeme, kart yönetimi ve ön provizyon eklemek için kullanılan SDK. Talimatlı ödeme (recurring) şimdilik desteklenmez.

2.0'da tutar, taksit ve sipariş kodu uygulamadan gelmez. Sunucunuz ödeme anında Paywall'da bir **intent** açar. Uygulamadaki SDK yalnızca kartı seçtirir ve doğrulamayı (SMS kodu, 3D) yaptırır. Doğrulama bitince SDK size commit için gereken değerleri verir; parayı sunucunuz bu değerlerle verdiği **commit** emriyle çeker. Uygulamayı kurcalayan biri tutarı değiştiremez; siparişiniz yalnızca sunucunuzun aldığı commit cevabıyla onaylanır.

Davranış, adımlar, hata kodları ve mesajlar Paywall JavaScript SDK 2.0 ile aynıdır. Android'e özgü farklar ilgili bölümlerde belirtilmiştir.

> Paywall servislerinin alan ayrıntıları [developer.paywall.one](https://developer.paywall.one) servis sayfalarındadır. Sürümler arasındaki değişiklikler [CHANGELOG.md](CHANGELOG.md) dosyasındadır.

## İçindekiler

- [Nasıl çalışır](#nasıl-çalışır)
- [Ön koşullar](#ön-koşullar)
- [Kurulum](#kurulum)
- [Güvenli giriş alanları](#güvenli-giriş-alanları)
- [Adım 1: Temp token alın (sunucu)](#adım-1-temp-token-alın-sunucu)
- [Adım 2: SDK'yı başlatın ve hesap durumunu okuyun](#adım-2-sdkyı-başlatın-ve-hesap-durumunu-okuyun)
- [Adım 3: Intent açın (sunucu)](#adım-3-intent-açın-sunucu)
- [Adım 4: Ödemeyi başlatın ve adımları yönetin](#adım-4-ödemeyi-başlatın-ve-adımları-yönetin)
- [Adım 5: Commit edin (sunucu)](#adım-5-commit-edin-sunucu)
- [3D'li ödeme](#3dli-ödeme)
- [Hesap ve kart işlemleri](#hesap-ve-kart-işlemleri)
- [Yeni kartı kaydederek ödeme](#yeni-kartı-kaydederek-ödeme)
- [Ön provizyonlu ödeme](#ön-provizyonlu-ödeme)
- [API referansı](#api-referansı)
- [Hatalar](#hatalar)
- [Hata ve kenar durumları](#hata-ve-kenar-durumları)
- [Güvenlik](#güvenlik)
- [1.x sürümünden geçiş](#1x-sürümünden-geçiş)
- [Yayın öncesi kontrol listesi](#yayın-öncesi-kontrol-listesi)

## Nasıl çalışır

| # | Nerede | Ne olur |
|---|---|---|
| 1 | Sunucu | Ödeme ekranı açılırken Paywall'dan temp token alırsınız |
| 2 | Uygulama | SDK temp token ile başlar, ödeyicinin Masterpass hesabını ve kartlarını okur |
| 3 | Sunucu | Ödeyici "Öde"ye basınca tutarı kendi kaydınızdan okuyup intent açarsınız |
| 4 | Uygulama | `pay()` ödemeyi başlatır; SDK gerekirse kod ister ya da 3D adresini verir. Doğrulama bitince adım `ReadyToCommitStep` olur |
| 5 | Sunucu | SDK'nın verdiği `sessionId` ve `masterpassPaymentId` ile commit edersiniz. Para bu çağrıyla çekilir; ödemeyi siparişe karşı doğrulayıp onaylarsınız |

Yazmanız gereken parçalar:

| Parça | Nerede | Ne yapar |
|---|---|---|
| Ödeme ekranı | Uygulama | SDK'yı başlatır, kartları gösterir, `pay` çağırır, dönen adıma göre ekranı yönetir |
| Temp token | Sunucu | Ödeme ekranı açılırken `temptoken/sdk` çağırır, token'ı uygulamaya verir |
| Intent uç noktası | Sunucu | "Öde"ye basılınca tutarı kendi kaydından okur, intent açar |
| Onay uç noktası | Sunucu | Commit eder, siparişi onaylar |
| 3D dönüş adresi | Sunucu | Onay uç noktasıyla aynı fonksiyonu çağırır, ödeyiciyi uygulamaya geri gönderir |

Masterpass'e ve Paywall'un SDK servislerine giden çağrıları SDK yapar. Kart bilgisi yalnızca Masterpass'e gider; uygulamanıza, sunucunuza ve Paywall'a uğramaz.

## Ön koşullar

- **Masterpass ödeme geçidi:** Üye işyerinizde tanımlı olmalıdır. APM tarafında Masterpass bağlantısı olması yetmez.
- **Anahtarlar:** Temp token Public anahtarla; intent ve commit Private anahtarla çağrılır. Private anahtarı uygulamaya koymayın. Başlıklar için [yetkilendirme dokümanına](https://developer.paywall.one/client-side-servisler/2.-yetkilendirme-sdk) bakın.
- **Ödeyici bilgisi:** Ödeyicinin sizdeki tekil kimliği (`UserId`) ve doğrulanmış telefon numarası (`UserPhone`).
- **Dönüş adresi:** 3D doğrulamasından sonra ödeyicinin döneceği bir sayfa ve ödeyiciyi oradan uygulamanıza geri getirecek bir bağlantı ([3D'li ödeme](#3dli-ödeme)).

## Kurulum

### SDK'yı projenize ekleme

SDK, `public-sdk` klasörü olarak dağıtılır. Klasörü indirip projenizin içine koyarsınız; internetten bir şey çekilmez.

1. `public-sdk` klasörünü projenizin kök klasörüne, `settings.gradle.kts` dosyasının yanına kopyalayın:

   ```
   MerchantApp/
   ├── app/
   ├── public-sdk/
   │   └── paywall/paywall-android-sdk/
   │       ├── maven-metadata.xml
   │       └── 2.0.0/  (paywall-android-sdk-2.0.0.aar, .pom, .module ...)
   ├── settings.gradle.kts
   └── build.gradle.kts
   ```

2. `settings.gradle.kts` içinde klasörü depo olarak tanımlayın:

   ```kotlin
   dependencyResolutionManagement {
       repositories {
           google()
           mavenCentral()
           maven {
               url = uri("public-sdk")
               content { includeGroup("paywall") }
           }
       }
   }
   ```

3. `app/build.gradle.kts` içine bağımlılığı ekleyin ve Gradle'ı senkronize edin (Android Studio: **Sync Now**):

   ```kotlin
   dependencies {
       implementation("paywall:paywall-android-sdk:2.0.0")
   }
   ```

Projeniz Groovy kullanıyorsa (`settings.gradle`, `app/build.gradle`) aynı satırlar şöyledir:

```groovy
maven {
    url = uri("public-sdk")
    content { includeGroup("paywall") }
}

implementation "paywall:paywall-android-sdk:2.0.0"
```

- **Klasörün tamamını kopyalayın.** `.aar` dosyasını tek başına `libs/` klasörüne koymayın. SDK'nın kullandığı AndroidX, Compose, OkHttp, Gson ve coroutines kütüphaneleri klasördeki `.pom` / `.module` dosyalarında tanımlıdır; Gradle bunları bu dosyalardan okuyup kendisi ekler.
- **Masterpass'i ayrıca eklemeyin.** Masterpass Android SDK, SDK'nın içinde gelir. İkinci kez eklenirse derleme "duplicate class" hatası verir.
- **Yeni sürüm geldiğinde** `public-sdk` klasörünü yenisiyle değiştirin ve bağımlılıktaki sürüm numarasını güncelleyin.

### Gereksinimler

| | |
|---|---|
| minSdk | 23 |
| compileSdk | 36 |
| Kotlin | 2.1+ (fonksiyonlar `suspend`; coroutine ile çağrılır) |
| Jetpack Compose | İsteğe bağlı; yalnızca Compose bileşenleri kullanılacaksa |

Manifest'e ve R8 / ProGuard kurallarına bir şey eklemeniz gerekmez; izinler ve kurallar SDK ile birlikte gelir.

### Çağırma şekli

Bütün fonksiyonlar `suspend`'dir ve ana thread'den güvenle çağrılabilir:

```kotlin
lifecycleScope.launch {
    val sdk = PaywallSdk.create(PaywallEnvironment.PROD, tempToken)
}
```

> Java'dan kullanım için callback'li API henüz yok; şimdilik Kotlin coroutine ile kullanılır.

### Ortamlar

| `PaywallEnvironment` | Paywall API | Masterpass |
|---|---|---|
| `PROD` | `https://payment-api.paywall.com.tr` | Canlı |
| `TEST` | `https://test-payment-api.itspaywall.com` | Test |
| `DEV` | `https://dev-payment-api.itspaywall.com` | Test |

Sunucu çağrılarınızda da aynı ortamın Paywall adresini kullanın. Temp token'daki Masterpass oturumu farklı bir Masterpass ortamı belirtiyorsa SDK onu kullanır.

## Güvenli giriş alanları

Android'de kart numarası, CVV ve doğrulama kodu yalnızca Paywall'ın güvenli alanlarıyla alınır. Değerler Masterpass'in güvenli alanında kalır: uygulamanız, SDK ve Paywall bunları **okuyamaz**; Masterpass şifreleyip gönderir. Fonksiyonlara alanın değeri değil, alanın `input` nesnesi verilir.

| Alan | View | Compose | Fonksiyona verilen |
|---|---|---|---|
| Kart numarası | `PaywallCardNumberField` | `PaywallCardNumberField` + `rememberPaywallCardNumberState()` | `input` (`CardNumberInput`) |
| CVV | `PaywallCvvField` | `PaywallCvvField` + `rememberPaywallCvvState()` | View: `input`, Compose: `cvvInput` (`CvvInput`) |
| Kod (banka, Masterpass) | `PaywallOtpField` | `PaywallOtpField` + `rememberPaywallOtpState()` | View: `input`, Compose: `otpInput` (`OtpInput`) |
| RTA kodu | `PaywallRtaField` | `PaywallRtaField` + `rememberPaywallRtaState()` | View: `input`, Compose: `otpInput` (`OtpInput`) |
| Masterpass koşul onayı | `PaywallTermsCheckBox` | `PaywallTermsCheckBox` + `rememberPaywallTermsState()` | `input` (`TermsConsentInput`) |

Alanlardan okunabilenler: kart alanında `bin` (ilk 8 hane; 8 haneden azsa `null`), metin alanlarında `digitCount` ve `isValid`, koşul kutusunda `isChecked`. Değerin kendisi okunamaz. Alanı boşaltmak için `clear()`.

### View (XML)

```xml
<paywall.sdk.ui.PaywallCardNumberField
    android:id="@+id/cardNumber"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:hint="Kart numarası"
    android:textSize="18sp"
    android:background="@drawable/input_bg"
    android:padding="16dp" />

<paywall.sdk.ui.PaywallCvvField
    android:id="@+id/cvv"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:hint="CVV" />

<paywall.sdk.ui.PaywallTermsCheckBox
    android:id="@+id/terms"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content"
    android:text="Masterpass kullanım koşullarını kabul ediyorum" />
```

```kotlin
val cardNumber = findViewById<PaywallCardNumberField>(R.id.cardNumber)
cardNumber.setOnBinChangedListener { bin -> /* ilk 8 hane ya da null: kart tipi, taksit seçenekleri için */ }
cardNumber.setOnInputChangedListener { /* ör. cardNumber.digitCount ile buton aktifliği */ }
cardNumber.editText.typeface = myTypeface   // stil için; metin okunamaz
```

### Compose

```kotlin
val cardState = rememberPaywallCardNumberState()
val cvvState = rememberPaywallCvvState()
val termsState = rememberPaywallTermsState()

PaywallCardNumberField(
    state = cardState,
    modifier = Modifier.fillMaxWidth(),
    textStyle = MaterialTheme.typography.bodyLarge,
    decorationBox = { inner ->
        Box(Modifier.border(1.dp, Color.Gray, RoundedCornerShape(8.dp)).padding(16.dp)) { inner() }
    },
)
PaywallCvvField(state = cvvState)
PaywallTermsCheckBox(state = termsState) { Text("Masterpass kullanım koşullarını kabul ediyorum") }

// cardState.bin, cardState.digitCount, cardState.isValid → Compose state'tir, değişince ekran yenilenir
```

### Stil

- Görünüm tamamen size aittir: View'da XML öznitelikleri ve `editText`, Compose'da `modifier`, `textStyle`, `cursorBrush`, `decorationBox`; koşul kutusunda `colors`, `labelAtStart` ve `label`.
- Kart alanı numarayı 4'lü gruplar halinde gösterir ve klavyesi her zaman sayısaldır (`android:inputType` bu alanda dikkate alınmaz).
- Koşul kutusu yalnızca ödeyicinin dokunuşuyla işaretlenir; programla işaretlenemez.

## Adım 1: Temp token alın (sunucu)

Ödeme ekranı açılırken sunucunuz Paywall'dan bir temp token alır. Bu, 1.x'teki servisin aynısıdır.

**İstek:** `POST /api/paywall/temptoken/sdk` — Public anahtar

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

**Cevap:**

```json
{
  "ErrorCode": 0,
  "Result": true,
  "Body": {
    "Token": "eyJhbGciOi...",
    "ExpiryDateTime": "2026-11-06T19:00:00"
  }
}
```

- `Body.Token`'ı uygulamaya verin. Başka bir alanı uygulamaya taşımanız gerekmez; SDK oturum bilgisini bu token ile kendisi okur.
- `UserPhone`, ödeyicinin Masterpass hesabını bulmak için kullanılır. `UserId` ve `UserPhone` SDK fonksiyonlarına parametre olarak verilmez; her zaman bu oturumdan okunur.
- `Force3D: true` gönderirseniz bu oturumdaki bütün ödemeler 3D ile doğrulanır. Ödeme bazında değiştirilemez.
- `IncludeMasterpassSession: true` zorunludur. Masterpass oturumu olmayan token ile SDK başlamaz (`MASTERPASS_SESSION_MISSING`).

## Adım 2: SDK'yı başlatın ve hesap durumunu okuyun

```kotlin
val sdk = PaywallSdk.create(PaywallEnvironment.PROD, tempToken)
val account = sdk.masterpass.getAccount()
```

`create` temp token'ı doğrular ve SDK'yı tek çağrıda hazır hale getirir. Yeni bir temp token aldığınızda `create` ile yeni bir örnek oluşturun.

`getAccount()` cevabı (`Account`):

```kotlin
Account(
    state = AccountState.LINKED,
    cards = listOf(
        MasterpassCard(
            alias = "Maaş kartım",
            maskedNumber = "540061******1616",
            bin = "540061",
            type = "Credit",
            isDefault = true,
            isExpired = false,
        ),
    ),
)
```

| `state` | Anlamı | Ekranda ne gösterilir |
|---|---|---|
| `NO_ACCOUNT` | Ödeyicinin Masterpass hesabı yok | Yeni kart formu. Ödeyici isterse kartını kaydederek öder; hesap o anda oluşur |
| `NOT_LINKED` | Hesabı var ama bu üye işyerine bağlı değil | "Masterpass kartlarımı kullan" seçeneği. [`link()`](#hesabı-bağlama-link) çağrılır |
| `LINKED` | Hesap bağlı | `account.cards` listesi. Ödeyici kart seçer, kart ekleyebilir ya da silebilir |

`cards` yalnızca `LINKED` durumda doludur.

## Adım 3: Intent açın (sunucu)

Ödeyici "Öde"ye basınca uygulama sunucunuza yalnızca siparişi ve seçilen taksiti söyler. Tutarı sunucunuz kendi kaydından okur ve Paywall'da intent açar.

**İstek:** `POST /api/paywall/masterpass/v2/intent` — Private anahtar

```json
{
  "HalfPayment": false,
  "PaymentDetail": {
    "Amount": 1000.0,
    "MerchantUniqueCode": "siparis-123",
    "TrackingCode": "takip-123",
    "CurrencyId": 1,
    "Installment": 1
  },
  "UserPhone": "905xxxxxxxxx"
}
```

| Alan | Zorunlu | Anlamı |
|---|---|---|
| `PaymentDetail.Amount` | Evet | Çekilecek tutar, sıfırdan büyük |
| `PaymentDetail.MerchantUniqueCode` | Evet | Sipariş kodu, en fazla 250 karakter. Sorgulama, iptal, iade ve provizyon işlemleri sonradan bu kodla yapılır |
| `PaymentDetail.TrackingCode` | Hayır | Takip kodu, en fazla 250 karakter |
| `PaymentDetail.CurrencyId`, `Installment` | Evet | Para birimi ve taksit sayısı |
| `HalfPayment` | Hayır | `true` ise ödeme ön provizyon olarak alınır; bu durumda `Installment` 1 olmalıdır. Varsayılan `false` |
| `UserPhone` | Evet | Ödeyicinin telefonu, en fazla 15 karakter. Temp token alırken verdiğiniz `MasterpassSession.UserPhone` ile aynı olmalıdır |

**Cevap:**

```json
{
  "ErrorCode": 0,
  "Result": true,
  "Body": {
    "MasterpassIntentId": "0f0e8a52-6f6f-4c0e-9b56-5d1c2a7e9d11",
    "ExpiryDateTime": "2026-11-05T19:15:00"
  }
}
```

**Hata cevabı** (örneğin sipariş kodu daha önce kullanıldıysa):

```json
{
  "ErrorCode": 4,
  "Result": false,
  "Message": "Merchant Unique Code Already Exist",
  "Body": { "MasterpassIntentId": "00000000-0000-0000-0000-000000000000", "ExpiryDateTime": "0001-01-01T00:00:00" }
}
```

Hata cevabında da `Body` doludur. Sonuca `Body`'ye bakarak değil, yalnızca `Result`'a bakarak karar verin.

Örnek sunucu kodu (Node.js; sunucunuz hangi dilde olursa olsun aynı istek atılır). Dönüş adreslerini ve ürün listesini de sunucunuz hazırlar ve uygulamaya intent ID ile birlikte verir; uygulama bunları kendisi oluşturmaz:

```js
app.post('/orders/:id/intent', async (req, res) => {
  const order = await orders.get(req.params.id);
  const installment = allowedInstallment(order, req.body.installment); // taksiti sunucuda doğrulayın
  const r = await paywall.post('/api/paywall/masterpass/v2/intent', {
    HalfPayment: false,
    PaymentDetail: {
      Amount: order.total,
      MerchantUniqueCode: order.code,
      CurrencyId: 1,
      Installment: installment,
    },
    UserPhone: order.customerPhone,
  }, PRIVATE_KEYS);
  if (!r.Result) return res.status(400).json({ message: r.Message });
  await orders.update(order.id, { intentId: r.Body.MasterpassIntentId });
  res.json({
    intentId: r.Body.MasterpassIntentId,
    successUrl: `${SITE}/orders/${order.id}/return`,
    failUrl: `${SITE}/orders/${order.id}/return`,
    products: order.items.map((item) => ({
      productId: item.sku, productName: item.name, productAmount: item.total,
    })),
  });
});
```

- **Tutar:** Uygulamadan gelen tutarı kullanmayın. Taksit uygulamadan gelir, ama sunucuda doğrulanmalıdır.
- **Intent ID'yi siparişin yanına yazın:** Hangi denemenin hangi intent ile yapıldığını izlersiniz. Commit ise intent ID ile değil, SDK'nın verdiği değerlerle yapılır ([Adım 5](#adım-5-commit-edin-sunucu)).
- **Zamanlama:** Intent'i "Öde"ye basılınca açın, ödeme ekranı açılırken değil. Intent 15 dakika geçerlidir.
- **Her deneme yeni intent:** Bir intent ile yalnızca bir kez ödeme başlatılabilir. Ödeyici yeniden denerse (başarısız deneme, süresi dolan intent, değişen sepet ya da taksit) sunucunuz yeni intent açar. Adım 4'teki örnek bunu zaten yapar: "Öde"ye her basışta önce intent açılır.
- **Sipariş kodu:** Aynı `MerchantUniqueCode` ile yeni intent açtığınızda o kodun açık intent'i iptal edilir ve yenisi açılır. Aynı gün o kodla intent'siz (1.x) bir ödeme ya da başarılı veya bloke edilmiş bir 2.0 ödemesi varsa intent açılmaz (`ErrorCode: 4`, `Merchant Unique Code Already Exist`).

## Adım 4: Ödemeyi başlatın ve adımları yönetin

```kotlin
suspend fun onPayClick(source: PaymentSource) {
    // Intent ID, dönüş adresleri ve ürünler sunucunuzdan gelir (Adım 3)
    val order = backend.openIntent(orderId, installment)
    var step = sdk.masterpass.pay(
        PayParams(
            intentId = order.intentId,
            source = source,
            successUrl = order.successUrl,
            failUrl = order.failUrl,
            products = order.products,
        ),
    )

    while (step is PaymentStep.OtpRequired) {
        val input = askCode(step) // ödeyici kodu girer ya da "tekrar gönder" der
        step = if (input.resend) step.resend() else step.submit(input.code)
    }

    when (step) {
        is FailedStep -> showError(step.message, step.retryable)
        is Redirect3dStep -> {
            // Banka ödeyiciyi uygulamaya değil, dönüş adresine gönderir: commit değerlerini önce sunucunuza kaydedin
            backend.saveCommitParams(orderId, step.commit)
            step.redirect(activity)
        }
        is ReadyToCommitStep -> showResult(backend.confirm(orderId, step.commit))
        is PaymentStep.OtpRequired -> Unit // döngü bunu bitirdi
    }
}
```

`backend`, kendi sunucunuza giden kodunuzdur. `askCode`, kod ekranınızı gösteren kendi fonksiyonunuzdur; ödeyicinin girdiği kodu `PaywallOtpField`'ın (RTA'da `PaywallRtaField`'ın) `input` nesnesi olarak döndürür.

`pay` tutar, taksit ve sipariş kodu almaz; bunlar intent'ten gelir. Ödeme başlatılırken Paywall'a gidecek sipariş bilgilerini ise `PayParams` taşır:

| Parametre | Zorunlu | Anlamı |
|---|---|---|
| `intentId` | Evet | Sunucunuzun açtığı intent'in ID'si |
| `source` | Evet | Ödemenin yapılacağı kart (aşağıda) |
| `successUrl`, `failUrl` | Evet | 3D sonrası ödeyicinin döneceği adresler; `http` ya da `https` ile başlayan tam adres |
| `products` | Evet | En az bir `Product`: `productId`, `productName`, `productAmount` (`BigDecimal`, 0'dan büyük); isteğe bağlı `productCategory`, `productDescription`. Tutarların toplamı intent tutarına eşit olmalıdır, yoksa Paywall ödemeyi başlatmaz |
| `customer` | Hayır | `Customer`: `fullName`, `phone`, `email`, `country`, `city`, `address`, `identityNumber`, `taxNumber`. Gönderilmeyen alanları Paywall `-` ile doldurur; telefon gönderilmezse Paywall rastgele bir numara üretir |

`customer.identityNumber` ya dolu (ödeyicinin kimlik numarası) ya da `null` gönderilmelidir. `-`, `0` gibi yer tutucu değerler göndermeyin: Masterpass kartı kaydetmeden yapılan ödemede kimlik numarasının en az 5 karakter olmasını ister ve yer tutucuyla gelen ödemeyi reddeder.

Bu bilgileri uygulamada oluşturmayın; sunucunuzdan alın. Uygulamaya ödeyici müdahale edebilir: tutar intent'te sabit olduğu için değişmez, ama dönüş adresi ya da ürün ve müşteri bilgileri değişebilir. SDK bu değerleri doğrular (adres biçimi, ürünlerin dolu olması, tutarın 0'dan büyük olması); geçersizse ağ çağrısı yapmadan `INVALID_PARAMETER` ile `FailedStep` döner.

Hangi Masterpass servisinin çağrılacağını SDK `source` değerinden kendisi seçer:

| Durum | `source` |
|---|---|
| Kayıtlı kart | `PaymentSource.Saved("Maaş kartım")` |
| Yeni kart, kaydetmeden | `PaymentSource.New(card)` |
| Yeni kart, kaydederek | `PaymentSource.New(card, CardSave("Kart adı", terms.input))` |

Kayıtlı kartla ödemede SDK kartın BIN'ini ve maskeli numarasını `getAccount()`'un okuduğu listeden alır. Uygulama listeyi okumadıysa SDK bir kez kendisi okur. Hesapta o adla kart yoksa `pay` `CARD_NOT_FOUND` ile `FailedStep` döner. Paywall'a BIN olarak kartın ilk 8 hanesi gider; kayıtlı kartta Masterpass 8 haneden azını verirse verdiği kadarı gider.

Kartı kaydederek ödeme [Yeni kartı kaydederek ödeme](#yeni-kartı-kaydederek-ödeme) bölümündedir. Kart kaydedilirken ödeyicinin Masterpass koşullarını onaylaması gerekir; `terms` bir `PaywallTermsCheckBox`'tır.

`card` nesnesi `pay` ve `addCard` için aynıdır:

```kotlin
val card = NewCard(
    number = cardNumberField.input, // PaywallCardNumberField
    expMonth = 12,                  // 1-12
    expYear = 2028,                 // 2 ya da 4 hane
    cvv = cvvField.input,           // PaywallCvvField
    holderName = "Ada Lovelace",
)
```

SDK kartı Masterpass'e göndermeden önce kontrol eder (kart numarası, son kullanma tarihi, CVV, isim). Geçersizse ağ çağrısı yapmadan `FailedStep` döner.

### Adımlar

Akış başlatan her fonksiyon bir **adım** döner. Ekranınız Masterpass kodlarını bilmek zorunda kalmaz; yalnızca adımın tipine (`step.status`) ve `step.success`'e bakar. Adımlar `sealed` bir hiyerarşidir; `when` ile bütün durumları kaçırmadan karşılarsınız.

Her adımda `success` alanı vardır. Yalnızca `FailedStep`'te `false`'tur; kod istenmesi ya da 3D yönlendirmesi hata değildir, bu adımlarda `true`'dur. Hata olup olmadığını `success`, sırada ne yapılacağını adımın tipi söyler.

> **`success == true` paranın çekildiği anlamına gelmez.** Para yalnızca sunucunuzun commit çağrısıyla çekilir; siparişi yalnızca commit cevabı `Result: true` ise onaylayın.

| Adım (`status`) | `success` | Anlamı | Alanlar | Metotlar | Ekran ne yapar |
|---|---|---|---|---|---|
| `PaymentStep.OtpRequired` / `AccountStep.OtpRequired` (`otp_required`) | `true` | Ödeyiciden bir kod bekleniyor | `kind`, `canResend`, `remainingResends`, `lastError` | `submit(code)`, `resend()` | Kodu ister; `submit` ya da `resend` çağırır, dönen yeni adıma bakar |
| `Redirect3dStep` (`redirect_3d`) | `true` | Ödeyici bankanın 3D sayfasına gidecek | `url`, `commit` | `redirect(context)` | `commit`'i sunucusuna kaydeder, sonra `redirect(activity)` çağırır. Akışı dönüş adresinde sunucunuz sürdürür |
| `ReadyToCommitStep` (`ready_to_commit`) | `true` | Doğrulama bitti, Paywall işlem bilgisini aldı. **Para çekilmedi** | `commit` | — | `commit`'i sunucusuna gönderip "onayla" der |
| `CompletedStep` (`completed`) | `true` | Para hareketi olmayan işlem bitti (kart ekleme, kart silme, hesap bağlama) | `result` | — | Ekranı günceller |
| `FailedStep` (`failed`) | `false` | İşlem ilerleyemedi | `code`, `message`, `origin`, `retryable` | — | Mesaj gösterir; `retryable` ve `code`'a göre davranır |

- `ReadyToCommitStep`, `CompletedStep` ve `FailedStep` son durumlardır.
- `commit` alanı bir `CommitParams(sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode)` taşır. Sunucunuz commit'i `sessionId` ve `masterpassPaymentId` ile yapar. `paymentId` Paywall'daki ödemenin numarası, `uniqueCode` Paywall'daki ödemenin benzersiz kodu, `merchantUniqueCode` intent'teki sipariş kodunuzdur; bu üçü commit isteğine eklenmez. Bunlar yalnızca uygulamada vardır: ödeme kimlikleri ödeme başlatılırken üretilir, oturum da o sırada yenilenebilir.
- `pay` için "başarılı" anlamına gelen bir durum yoktur. Ödemenin son durumu `ReadyToCommitStep`'tir; para commit ile çekilir.
- **Bir adım tek bir sonraki adıma götürür.** `submit` ve `resend` yeni bir adım döner; eskisini bırakın. Aynı adımda yalnızca ilk çağrı çalışır; sonraki çağrılar (örneğin çift dokunma) aynı sonraki adımı döner.
- Akış başlatan fonksiyonlar exception fırlatmaz; her durumda bir adım döner.

### Kod adımı (`OtpRequired`)

`kind`, ödeyiciden ne isteneceğini söyler:

| `kind` | Ödeyiciden istenen | Giriş alanı | Tekrar gönderilebilir mi |
|---|---|---|---|
| `BANK` | Bankasının telefonuna gönderdiği kod | `PaywallOtpField` | Evet |
| `MASTERPASS` | Masterpass'in telefonuna gönderdiği kod (telefon doğrulaması) | `PaywallOtpField` | Evet |
| `RTA` | RTA doğrulama kodu | `PaywallRtaField` | Hayır |
| `CVV` | Kartın güvenlik kodu | — | Hayır |

- "Kodu tekrar gönder" seçeneğini `step.canResend` doğruysa gösterin. Bir doğrulamada en çok üç kez yeniden gönderilebilir; kalan hak `step.remainingResends` alanındadır.
- Bir doğrulamadan sonra bir başkası gelebilir (örneğin önce Masterpass kodu, sonra banka kodu; ya da koddan sonra 3D). `submit` her seferinde yeni bir adım döndüğü için yukarıdaki döngü bunu kendiliğinden karşılar.
- Eksik girilmiş bir kod Masterpass'e gönderilmez; adım `lastError = INVALID_CODE` ile döner.
- **Android:** Masterpass Android SDK güvenlik kodu (`CVV`) doğrulamasını desteklemez. Masterpass bunu isterse adım `FailedStep` (`UNSUPPORTED_VERIFICATION`) olur.

Dönen adımda `lastError` doluysa, adım reddedilen bir `submit` ya da `resend` sonucunda gelmiştir. Boşsa (`null`) yeni bir doğrulama ya da yeni gönderilmiş bir koddur:

| `lastError` | Anlamı | Ekran ne yapar |
|---|---|---|
| `INVALID_CODE` | Kod yanlış girildi | Kodu yeniden ister |
| `CODE_LOCKED` | Kod üç kez yanlış girildi ve kapandı; doğru kod da artık kabul edilmez | `resend()` ile yeni kod ister |
| `TOO_SOON` | Yeniden gönderme çok erken istendi | Mesaj gösterir; ödeyici elindeki kodu girebilir |
| `LIMIT_REACHED` | Yeniden gönderme hakkı doldu | Mesaj gösterir; ödeyici elindeki kodu girebilir |

Kod kapandıysa ve yeniden gönderme hakkı da bittiyse adım `FailedStep` (`CODE_LOCKED`) olur; ödemeyi baştan başlatın.

### Başarısız adım (`FailedStep`)

| Alan | Anlamı |
|---|---|
| `code` | Ekranın dallanacağı sabit kod. Tam liste: [Hatalar](#hatalar) |
| `message` | Ödeyiciye gösterilebilecek açıklama |
| `origin` | Hatayı kimin ürettiği: `ErrorOrigin.SDK`, `PAYWALL` ya da `MASTERPASS` |
| `retryable` | Ödemenin (yeni bir intent ile) yeniden denenip denenemeyeceği |
| `cause` | Hata ayıklama içindir. `UNEXPECTED_ERROR`'da altındaki asıl hatayı; Masterpass ve Paywall hatalarında asıl cevabı taşıyan bir `ErrorCause`'u (`code`, `description`, `httpStatus`) taşır. `toString()` çıktısında ve stack trace'te görünmez; ödeyiciye göstermeyin. `PaywallSdkException.cause` da aynıdır |

Bir intent ile yalnızca bir kez ödeme başlatılabilir. Bu yüzden her yeniden deneme, sunucunuzdan **yeni bir intent** alıp `pay`'i yeniden çağırmaktır. `retryable` bunun anlamlı olup olmadığını söyler; başarıyı garanti etmez.

- `true`: Ödeyiciye "tekrar dene" sunun. Tekrar denerken önce yeni intent açın; ödeyici başka bir kart da seçebilir.
- `false`: Yeniden denemek işe yaramaz. Ne yapacağınızı `code` söyler:

| `code` | Anlamı | Ekran ne yapar |
|---|---|---|
| `INTENT_PAID` | Sipariş zaten ödenmiş ya da aynı gün o sipariş koduyla ödeme yapılmış | Ödemeyi yeniden başlatmaz; siparişin durumunu sunucusundan okur |
| `PAYMENT_IN_PROGRESS` | Bu sipariş için devam eden bir ödeme var | Siparişin durumunu sunucusundan okur |
| `INTENT_USER_MISMATCH` | Intent başka bir ödeyicinin telefonuyla açılmış | Intent'i temp token'daki telefonla açtığınızı kontrol eder |
| `INTEGRATION_ERROR` | Üye işyeri ya da Paywall tanımında sorun var | Genel bir mesaj gösterir, Paywall'a bildirir |
| `SESSION_EXPIRED` | Temp token'ın ya da Masterpass oturumunun süresi doldu | Yeni temp token alır, `PaywallSdk.create` ile SDK'yı yeniden başlatır |

```kotlin
if (step is FailedStep) {
    when {
        step.code == "SESSION_EXPIRED" -> { /* yeni temp token ile PaywallSdk.create */ }
        step.retryable -> showError(step.message, retry = true) // "tekrar dene": yeni intent alıp pay'i yeniden çağırın
        else -> showError(step.message, retry = false) // siparişin durumunu sunucudan okuyun
    }
}
```

`pay` sırasında zaman aşımı ya da bağlantı hatası olursa (`TIMEOUT`, `NETWORK_ERROR`) para çekilmemiştir; para yalnızca commit ile çekilir. Yeni intent ile yeniden denemek güvenlidir.

## Adım 5: Commit edin (sunucu)

Uygulama `ReadyToCommitStep` aldığında adımın `commit` alanını (`sessionId`, `masterpassPaymentId`, `paymentId`, `uniqueCode`, `merchantUniqueCode`) sunucunuza gönderir. Sunucunuz `sessionId` ve `masterpassPaymentId` ile commit eder. `paymentId` (Paywall'daki ödemenin numarası), `uniqueCode` (Paywall'daki ödemenin benzersiz kodu) ve `merchantUniqueCode` (intent'teki sipariş kodunuz) commit isteğinde yoktur; ödemeyi Paywall tarafında bulabilmek için siparişinizle birlikte saklayın. Tutar ve taksit intent'ten gelir; commit isteğinde yoktur.

**İstek:** `POST /api/paywall/masterpass/payment/commit` — Private anahtar

```json
{
  "SessionId": "e90d151a-3174-453d-8c77-90429fbf5621",
  "MasterpassPaymentId": "5063bc94-9532-420f-bacd-d24ac8a1cd37"
}
```

**Cevap:** 1.x commit cevabıyla aynıdır. `Result: true` ise para çekilmiş (ön provizyonda bloke edilmiş), `Result: false` ise çekilmemiştir.

**Ödemenin bu siparişe ait olduğunu doğrulayın.** Commit değerleri uygulamadan gelir. Ödeyici, ucuz bir siparişte aldığı değerleri pahalı bir siparişin onay isteğine koyabilir; commit başarılı olur, ama çekilen para ucuz siparişindir. Bu yüzden siparişi commit cevabına bakarak hemen onaylamayın: `private/query/v2` ile siparişinizin `MerchantUniqueCode`'unu sorgulayın ve ödemenin bu kodla, beklediğiniz tutarla alındığını kontrol edin.

```js
// Redirect3dStep'te uygulama, bankaya gitmeden önce commit değerlerini buraya kaydeder
app.post('/orders/:id/commit-params', async (req, res) => {
  const { sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode } = req.body;
  await orders.update(req.params.id, { sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode });
  res.json({ ok: true });
});

// ReadyToCommitStep'te uygulama buraya gelir
app.post('/orders/:id/confirm', async (req, res) => {
  const { sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode } = req.body;
  await orders.update(req.params.id, { sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode });
  res.json(await confirm(await orders.get(req.params.id)));
});

// Hem onay uç noktası hem 3D dönüş adresi bu fonksiyonu çağırır
async function confirm(order) {
  const r = await paywall.post('/api/paywall/masterpass/payment/commit',
    { SessionId: order.sessionId, MasterpassPaymentId: order.masterpassPaymentId }, PRIVATE_KEYS);
  if (!r.Result) return orders.markFailed(order.id, r.Message); // para çekilmedi

  // Değerler uygulamadan geldi: ödemenin bu siparişe ait olduğunu doğrulayın
  const payment = await queryPayment(order.code);              // private/query/v2, MerchantUniqueCode ile
  if (!payment || payment.amount !== order.total) return orders.markForReview(order.id);
  return orders.markPaid(order.id);
}
```

| Durum | `Result` | Para | Ne yaparsınız |
|---|---|---|---|
| Satış başarılı | `true` | Çekildi | Ödemeyi siparişe karşı doğrular, siparişi onaylarsınız |
| Ön provizyon başarılı | `true` | Bloke edildi | Doğrular, onaylarsınız; sonra provizyonu kapatır ya da iptal edersiniz |
| Doğrulanmış deneme yok ya da Masterpass reddetti (banka reddi, başarısız 3D) | `false` | Hareket yok | Onaylamazsınız. Ödeyici yeni intent ile yeniden deneyebilir |
| Cevap gelmedi (zaman aşımı) | — | Bilinmiyor | Tekrar commit etmeden önce `private/query/v2` ile durumu sorgularsınız |

- **Tek doğru kaynak:** Siparişi yalnızca commit `Result: true` döndükten ve ödeme siparişe karşı doğrulandıktan sonra onaylayın. Uygulamadan gelen "başarılı" bilgisine göre onaylamayın.
- **Gecikme:** Uygulama "onayla" der demez commit edin; bekletmeyin.
- **Aynı ödeme iki kez commit edilemez.** Zaman aşımında ya da şüphede önce durumu sorgulayın.

## 3D'li ödeme

Ödeme `Redirect3dStep` döndüğünde uygulama önce `step.commit`'i sunucusuna kaydeder, sonra ödeyiciyi bankasının 3D sayfasına gönderir. SDK sayfayı kendiliğinden açmaz; açmak sizin elinizdedir:

- **`step.redirect(activity)`:** Adresi uygulamanızın üzerinde açılan bir Chrome sekmesinde (Custom Tab) açar. Custom Tab yoksa varsayılan tarayıcıyı kullanır. Gerçek bir tarayıcı olduğu için bankalar sorunsuz çalışır ve ödeyici adres çubuğunu görür. Önerilen yol budur.
- **`step.url`:** Adresi kendi WebView'ınızda ya da istediğiniz şekilde açabilirsiniz.

Banka doğrulamasından sonra Paywall 3D sonucunu alır, para çekmez ve ödeyiciyi `pay`'e verdiğiniz `successUrl` ya da `failUrl` adresine yönlendirir. Akış buradan sonra sunucunuzda, kaydettiğiniz commit değerleriyle sürer:

```js
// 3D dönüş adresi
app.all('/orders/:id/return', async (req, res) => {
  const order = await orders.get(req.params.id); // ya da dönüşteki MerchantUniqueCode ile bulun
  await confirm(order);                          // Adım 5'teki aynı fonksiyon; kaydedilen commit değerleriyle
  res.redirect(`myapp://odeme-sonuc?order=${order.id}`); // ödeyiciyi uygulamaya geri gönderin
});
```

Ödeyiciyi uygulamanıza geri getirmek için dönüş sayfanız uygulamanıza açılan bir bağlantıya yönlendirir. Bu bağlantıyı `AndroidManifest.xml`'de tanımlayın (bir [App Link](https://developer.android.com/training/app-links) kullanmak daha güvenlidir; örnek basitlik için özel bir şema kullanıyor):

```xml
<activity android:name=".PaymentResultActivity" android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />
        <data android:scheme="myapp" android:host="odeme-sonuc" />
    </intent-filter>
</activity>
```

- Uygulama açılınca siparişin sonucunu **kendi sunucunuzdan** okuyun. Bağlantıdaki parametrelere bakarak siparişi başarılı saymayın.
- 3D'li ve 3D'siz ödeme sunucuda aynı `confirm` ile sonuçlanır.
- Başarılı ve başarısız dönüş adresi aynı olabilir. Hangisine dönülürse dönülsün commit çağrılır; sonucu commit söyler.
- 3D başarısızsa commit `Result: false` döner.
- Ödeyici dönmezse commit çağrılmaz, para çekilmez. Ödeyici uygulamaya kendisi geri dönerse siparişin durumunu sunucunuzdan okuyun.
- SDK 3D adresini yalnızca `https` ise verir; değilse adım `FailedStep` (`INVALID_3D_URL`) olur.
- Kaydetmeden yeni kartla ödemede Masterpass 3D ister. Yeni kart kabul ediyorsanız `pay`'e her zaman dönüş adresi verin ve 3D dönüşünü karşılayın.

## Hesap ve kart işlemleri

Bu işlemler de `pay` gibi bir adım döner ve `CompletedStep` ile biter. Aynı döngüyle yönetilir:

```kotlin
suspend fun <T> runAccountStep(first: AccountStep<T>): AccountStep<T> {
    var step = first
    while (step is AccountStep.OtpRequired) {
        val input = askCode(step)
        step = if (input.resend) step.resend() else step.submit(input.code)
    }
    return step
}
```

### Hesabı bağlama (`link`)

`NOT_LINKED` durumdaki ödeyicinin Masterpass hesabını üye işyerinize bağlar. Masterpass telefona kod gönderir (`kind = MASTERPASS`).

Masterpass hesabın zaten bağlı olduğunu söylerse SDK hesabı bir kez okur:

- Hesap bu ödeyiciye bağlıysa `link` `CompletedStep` döner.
- Telefonun Masterpass hesabı sitenizde başka bir üyeliğe bağlıysa `link` `ACCOUNT_LINKED_TO_OTHER_USER` ile `FailedStep` döner. Bu durum, aynı telefonla iki üyelik açmış bir ödeyicinin ikinci üyeliğinde görülür.
- Ödeyicinin kullanıcı kimliği başka bir Masterpass hesabına bağlıysa `link` `ACCOUNT_IN_USE` ile `FailedStep` döner.

```kotlin
val step = runAccountStep(sdk.masterpass.link())
if (step is CompletedStep) {
    val account = sdk.masterpass.getAccount() // artık LINKED; kartlar geldi
}
```

### Kart ekleme (`addCard`)

```kotlin
val step = runAccountStep(sdk.masterpass.addCard(AddCardParams(card, "Maaş kartım", termsCheckBox.input)))
if (step is CompletedStep) {
    println(step.result) // AddedCard(alias=Maaş kartım, maskedNumber=555555******4444)
}
```

Masterpass kart eklemede banka kodu ister (`kind = BANK`). **Android:** Masterpass Android SDK, kart eklerken ödeyicinin Masterpass koşullarını onaylamasını ister; bu yüzden `AddCardParams` bir `termsConsent` (`PaywallTermsCheckBox`) alır. Kutu işaretli değilse adım `FailedStep` (`INVALID_PARAMETER`) olur. Kart numarası uygulamada okunamadığından maskeli numara kart listesinden alınır; liste okunamazsa yalnızca ilk 6 hane gösterilir (`555555**********`).

Hesapta aynı adla bir kart varsa `addCard` Masterpass'e gitmeden `CARD_ALIAS_IN_USE` ile `FailedStep` döner. Büyük/küçük harf farkı aynı ad sayılır. Masterpass böyle bir kartı hata vermeden başka bir adla kaydettiği için bu kontrol SDK'dadır; aksi halde o adla yapılan ödeme diğer karttan çekilirdi. SDK kontrol için `getAccount()`'un okuduğu listeyi kullanır; liste okunmamışsa ya da son kart işleminden sonra okunmadıysa bir kez kendisi okur.

### Kart silme (`removeCard`)

```kotlin
val step = sdk.masterpass.removeCard(RemoveCardParams("Maaş kartım"))
if (step is CompletedStep) {
    // kart listesini yenileyin
}
```

Kart silme doğrulama istemez.

## Yeni kartı kaydederek ödeme

Yeni kartla ödeyen ödeyici kartını Masterpass'e kaydedebilir. Bunu `pay` çağrısındaki `PaymentSource.New(card, save)` ile istersiniz; ayrı bir fonksiyon yoktur. `CardSave` kart adını ve ödeyicinin Masterpass koşullarını onayını (`termsConsent`) taşır. SDK ödemeyi Masterpass'in "kaydet ve öde" (registerAndPurchase) akışıyla başlatır; kart yalnızca ödeme başarıyla tamamlanınca kaydedilir.

- **Doğrulama:** Ödeyici bankasının kodunu ekranda girer (`OtpRequired`). Force3D açık oturumda 3D istenir.
- **Ödeme başarısız olursa** kart kaydedilmez.
- **Kart hesapta zaten kayıtlıysa** ödeme alınır, kart yeniden eklenmez.
- **Hesap azami kart sayısındaysa** `pay` ilk adımda `FailedStep` (`MAX_NUMBER_OF_CARDS_REACHED`) döner; para çekilmez.
- **Hesapta aynı adla bir kart varsa** `pay` ödemeyi başlatmadan `CARD_ALIAS_IN_USE` ile `FailedStep` döner (`addCard`'daki kontrolün aynısı). Kart listesi okunamazsa ödeme kontrolsüz devam eder.
- **Koşul kutusu işaretli değilse** `pay` Masterpass'e gitmeden `FailedStep` (`INVALID_PARAMETER`) döner.
- SDK'nın son adımı yine `ReadyToCommitStep`'tir; kayıt için ayrı bir çağrı yoktur.

```kotlin
val step = sdk.masterpass.pay(
    PayParams(
        intentId = order.intentId,      // Adım 4'teki gibi sunucunuzdan
        source = PaymentSource.New(card, CardSave("Yeni kartım", termsCheckBox.input)),
        successUrl = order.successUrl,
        failUrl = order.failUrl,
        products = order.products,
    ),
)
```

## Ön provizyonlu ödeme

Tutar önce bloke edilir; sonradan kesinleşen tutarı çekersiniz ya da blokeyi kaldırırsınız. Uygulama kodu ve commit çağrısı aynıdır. İki fark vardır:

1. Intent'i `HalfPayment: true` ile açarsınız.
2. Commit `Result: true` döndükten sonra tutar blokededir, çekilmemiştir. Sonradan kapatır ya da iptal edersiniz:

```jsonc
// Kapat: POST /api/paywall/payment/provision/v2
{ "Date": "2026-11-06", "MerchantUniqueCode": "siparis-123", "ProvisionAmount": 800.0 }

// İptal: POST /api/paywall/payment/provision/cancel/v2
{ "Date": "2026-11-06", "MerchantUniqueCode": "siparis-123" }
```

- **Tutar:** `ProvisionAmount` bloke tutardan düşük ya da ona eşit olabilir; boş gönderilirse bloke tutarın tamamı çekilir. Bloke tutardan fazlası çekilemez.
- **Tek kapatma:** Provizyon bir kez kapatılır. Düşük tutarla kapatılırsa kalan tutar sonradan çekilemez.
- **Taksit yok:** Ön provizyonlu ödeme tek çekim alınır; `Installment > 1` ile intent açılamaz.
- **Unutmayın:** Açık provizyon ödeyicinin kartında blokedir. İş bitince kapatın, vazgeçilirse iptal edin.

## API referansı

### `PaywallSdk.create(environment, token, language)`

| Parametre | Tip | Açıklama |
|---|---|---|
| `environment` | `PaywallEnvironment` (`PROD`, `TEST`, `DEV`) | [Ortamlar](#ortamlar) |
| `token` | `String` | Sunucunuzun aldığı temp token |
| `language` | `PaywallLanguage` (`TR`, `EN`) | SDK mesajlarının ve Masterpass açıklamalarının dili. Varsayılan `TR` |

`PaywallSdkInstance` döner. Hata durumunda `PaywallSdkException` fırlatır.

### `sdk.masterpass`

| Fonksiyon | Parametre | Döndürdüğü | Ara durumlar | Başarılı son durum |
|---|---|---|---|---|
| `getAccount()` | — | `Account` | — | — |
| `link()` | — | `AccountStep<Unit>` | `OtpRequired` | `CompletedStep` |
| `addCard(AddCardParams(card, alias, termsConsent))` | Yeni kart, karta verilecek ad, koşul onayı | `AccountStep<AddedCard>` | `OtpRequired` | `CompletedStep`; `result` eklenen kartı taşır |
| `removeCard(RemoveCardParams(alias))` | Silinecek kart | `AccountStep<Unit>` | — | `CompletedStep` |
| `pay(PayParams(intentId, source, successUrl, failUrl, products, customer))` | Intent ID, ödeme kaynağı, sipariş bilgileri ([Adım 4](#adım-4-ödemeyi-başlatın-ve-adımları-yönetin)) | `PaymentStep` | `OtpRequired`, `Redirect3dStep` | `ReadyToCommitStep` |

- Her adım fonksiyonu `FailedStep` dönebilir ve hiçbir zaman exception fırlatmaz.
- `create` ve `getAccount` veri döner. Hata durumunda `code`, `message`, `origin` ve `retryable` alanlarını taşıyan bir `PaywallSdkException` fırlatırlar.
- Hiçbir fonksiyon tutar, taksit, sipariş kodu, telefon numarası, kullanıcı kimliği ya da oturum numarası almaz. Dönüş adreslerini ve ürünleri yalnızca `pay` alır.
- SDK'da commit fonksiyonu yoktur; commit sunucunuzdan yapılır.

```kotlin
try {
    val account = sdk.masterpass.getAccount()
} catch (e: PaywallSdkException) {
    if (e.code == "SESSION_EXPIRED") {
        // yeni temp token ile PaywallSdk.create
    }
}
```

### Tipler

Paket `paywall.sdk` altında şu tipleri sunar: `PaywallSdk`, `PaywallSdkInstance`, `MasterpassApi`, `PaywallEnvironment`, `PaywallLanguage`, `Account`, `AccountState`, `MasterpassCard`, `NewCard`, `PaymentSource`, `CardSave`, `PayParams`, `Product`, `Customer`, `CommitParams`, `AddCardParams`, `AddedCard`, `RemoveCardParams`, `Step`, `StepStatus`, `PaymentStep`, `AccountStep`, `OtpRequiredStep`, `OtpKind`, `OtpError`, `Redirect3dStep`, `ReadyToCommitStep`, `CompletedStep`, `FailedStep`, `ErrorOrigin`, `ErrorCause`, `PaywallSdkException`. Güvenli alanlar `paywall.sdk.ui` (View) ve `paywall.sdk.ui.compose` (Compose) altındadır.

Adımlar `sealed` olduğu için `when` bütün durumları kaçırmadan karşılar ve Kotlin adımın alanlarını tipine göre tanır:

```kotlin
fun describe(step: PaymentStep): String = when (step) {
    is PaymentStep.OtpRequired -> "${step.kind} kodu bekleniyor, ${step.remainingResends} gönderim hakkı var"
    is Redirect3dStep -> "3D: ${step.url}"
    is ReadyToCommitStep -> "Sunucuya onay gönderilebilir: ${step.commit.masterpassPaymentId}"
    is FailedStep -> "${step.origin}/${step.code}: ${step.message}"
}
```

`step.status.wireValue` web SDK'daki `status` metnini verir (`otp_required`, `redirect_3d`, `ready_to_commit`, `completed`, `failed`).

## Hatalar

`code` değeri sabit bir listeden gelir; ekranınız Masterpass'in ya da Paywall'ın iç kodlarını bilmek zorunda kalmaz. `origin` hatayı kimin ürettiğini söyler.

### SDK kodları

SDK'nın kendi ürettiği kodlar:

| `code` | Ne zaman |
|---|---|
| `INVALID_OPTIONS` | `create` parametreleri geçersiz (örneğin boş token) |
| `INVALID_PARAMETER` | Fonksiyon parametresi eksik ya da geçersiz (örneğin boş `intentId`, geçersiz dönüş adresi, boş ürün listesi), ya da Masterpass koşul kutusu işaretli değil |
| `INVALID_CARD_NUMBER`, `INVALID_EXPIRY_DATE`, `INVALID_CVV`, `INVALID_CARD_HOLDER_NAME` | Kart bilgisi geçersiz; Masterpass'e gidilmez |
| `INVALID_CARD_ALIAS` | Kart adı boş ya da kart numarası içeriyor |
| `CARD_NOT_FOUND` | Kayıtlı kartla ödemede hesapta o adla kart yok |
| `NETWORK_ERROR`, `TIMEOUT` | Paywall ya da Masterpass'e ulaşılamadı ya da cevap gelmedi |
| `INVALID_RESPONSE` | Sunucudan beklenmeyen cevap geldi |
| `SESSION_EXPIRED` | Temp token ya da Masterpass oturumu süresi doldu (`retryable: false`) |
| `MASTERPASS_SESSION_MISSING` | Temp token Masterpass oturumu taşımıyor |
| `MARK_FAILED` | Doğrulama bitti ama bildirim Paywall'a ulaştırılamadı. Yeni intent ile tekrar deneyin |
| `INVALID_3D_URL` | Masterpass'in döndüğü 3D adresi güvenli (https) değil |
| `UNSUPPORTED_VERIFICATION` | Hesap işleminde (kart ekleme, hesap bağlama) Masterpass 3D istedi; ya da Masterpass güvenlik kodu (CVV) doğrulaması istedi (Android'de desteklenmez) |
| `CODE_LOCKED` | Kod kapandı ve yeniden gönderme hakkı kalmadı |
| `UNEXPECTED_ERROR` | Beklenmeyen bir hata, örneğin Masterpass'in desteklemediği rootlu bir cihaz. Asıl hata `cause` alanındadır |

### Paywall kodları (`origin = PAYWALL`)

| `code` | Anlamı | Ekran ne yapar |
|---|---|---|
| `INTENT_NOT_FOUND` (100) | Intent bulunamadı | Yeni intent ile yeniden dener |
| `INTENT_EXPIRED` (101) | Intent'in 15 dakikası doldu | Yeni intent ile yeniden dener |
| `INTENT_CLOSED` (102) | Aynı sipariş koduyla yeni intent açıldığı için bu intent iptal edildi | Güncel intent'i kullanır |
| `INTENT_PAID` (103; ödeme başlatmada 4) | Sipariş ödenmiş ya da aynı gün o kodla ödeme yapılmış | Siparişin durumunu sunucusundan okur |
| `INTENT_ALREADY_USED` (105) | Bu intent ile ödeme zaten başlatılmış (örneğin başka bir cihazda) | Yeni intent ile yeniden dener |
| `INTENT_USER_MISMATCH` (108) | Intent başka bir telefonla açılmış | Intent'i temp token'daki telefonla açar |
| `PAYMENT_IN_PROGRESS` (98, 99) | Bu sipariş için devam eden bir ödeme var | Siparişin durumunu sunucusundan okur |
| `INTEGRATION_ERROR` (66) | Masterpass ödeme geçidi tanımlı değil | Geçit tanımını tamamlar |
| `SESSION_EXPIRED` | Temp token'ın süresi doldu | Yeni temp token ile SDK'yı yeniden başlatır |
| `PAYWALL_ERROR` | Paywall'ın diğer bütün hataları | Mesajı gösterir; `retryable` ise yeniden dener |

`message` her zaman SDK'nın Türkçe ya da İngilizce mesajıdır; Paywall'ın kendi mesajı ödeyiciye gösterilmez. Paywall'ın asıl kodu ve mesajı `cause` alanında, hata ayıklama için durur.

### Masterpass kodları (`origin = MASTERPASS`)

Masterpass'in hata kodları aşağıdaki kodlara indirgenir. Her kodun Türkçe ve İngilizce mesajı SDK'dadır. Masterpass'in asıl kodu ve açıklaması `cause` alanında, hata ayıklama için durur.

| `code` | Anlamı | Ekran ne yapar |
|---|---|---|
| `SESSION_EXPIRED` | Masterpass oturumunun süresi doldu ya da oturum token'ının istek hakkı bitti | Yeni temp token ile SDK'yı yeniden başlatır |
| `AUTHENTICATION_FAILED` | Ödeme denemesinin Masterpass token'ı kullanıldı (token başına en çok üç istek) | Yeni intent ile `pay`'i tekrarlar; yeni deneme yeni token alır |
| `PAYMENT_MISMATCH` | İstekteki tutar, taksit, işlem türü, sipariş numarası ya da para birimi intent'tekiyle tutmuyor | Ödemeyi baştan başlatır |
| `INTEGRATION_ERROR` | Üye işyeri ya da Paywall tanımında sorun var; ödeyicinin çözebileceği bir şey değil | Genel bir mesaj gösterir, Paywall'a bildirir |
| `ACCOUNT_NOT_FOUND` | Masterpass hesabı yok | Hesap açma akışını sunar |
| `ACCOUNT_NOT_LINKED` | Hesap üye işyerine bağlı değil | `link()` çağırır |
| `ACCOUNT_UNAVAILABLE` | Hesap bloke, silinmiş ya da güvenlik nedeniyle kapalı | Masterpass dışı bir ödeme yöntemi önerir |
| `ACCOUNT_IN_USE` | Kullanıcı kimliği başka bir hesaba bağlı | Mesaj gösterir |
| `ACCOUNT_LINKED_TO_OTHER_USER` | Telefonun Masterpass hesabı sitenizde başka bir üyeliğe bağlı | Mesaj gösterir; ödeyici Masterpass'i diğer üyeliğinde kullanır ya da kaydetmeden öder |
| `PHONE_NUMBER_CHANGED` | Hesaptaki telefon numarası güncel değil | Mesaj gösterir |
| `CARD_NOT_FOUND` | Kart bulunamadı | Kart listesini `getAccount()` ile yeniler |
| `CARD_ALREADY_EXISTS` | Kart hesapta zaten kayıtlı | Mesaj gösterir |
| `CARD_ALIAS_IN_USE` | Kart adı başka bir kartta kullanılıyor (`addCard` ve kaydederek ödemede SDK kendisi de kontrol eder) | Başka bir kart adı ister |
| `INVALID_CARD_ALIAS` | Kart adı kart numarası içeriyor | Başka bir kart adı ister |
| `MAX_NUMBER_OF_CARDS_REACHED` | Hesap en fazla kart sayısında | Bir kartı sildirir ya da kaydetmeden ödemeyi önerir |
| `INVALID_CARD_NUMBER`, `INVALID_CVV` | Kart numarası ya da CVV geçersiz | Kart bilgisini yeniden girdirir |
| `CARD_NOT_SUPPORTED` | Kart, kart türü ya da banka bu işlemi desteklemiyor | Başka bir kart ister |
| `VERIFICATION_FAILED` | Doğrulama (kod, 3D, RTA) başarısız | Ödemeyi yeniden dener |
| `CODE_LOCKED` | Kod kapandı ve yeniden gönderme hakkı kalmadı | Ödemeyi baştan başlatır |
| `TOO_MANY_CODE_REQUESTS` | Kısa sürede çok fazla kod istendi | Ödeyiciye biraz beklemesini söyler |
| `BANK_UNAVAILABLE` | Bankaya ya da sanal POS'a ulaşılamadı | Yeniden dener |
| `MASTERPASS_ERROR` | Listede olmayan bir ret; banka retleri (örneğin yetersiz bakiye) dahil. `message` Masterpass'in açıklamasıdır | Mesajı gösterir |

`retryable` yalnızca `INTENT_PAID`, `PAYMENT_IN_PROGRESS`, `INTENT_USER_MISMATCH`, `INTEGRATION_ERROR` ve `SESSION_EXPIRED` kodlarında `false`'tur. Ödemeyi yeniden denemek her zaman yeni bir intent ile yapılır.

## Hata ve kenar durumları

| Durum | Ne olur | Ne yaparsınız |
|---|---|---|
| Ödeyici doğrulamayı yarıda bırakıp ekranı kapattı | Commit çağrılmaz, para çekilmez | Bir şey yapmazsınız. Ödeyici dönerse yeni intent açılır |
| Uygulama arka planda kapandı (sistem uygulamayı sonlandırdı) | Bekleyen kod adımı kaybolur | Ödeyici dönünce yeni intent alıp `pay`'i yeniden çağırırsınız |
| Kod yanlış girildi | Adım `lastError = INVALID_CODE` ile yeniden `OtpRequired` döner | Kodu yeniden istersiniz |
| Kod üç kez yanlış girildi | Adım `lastError = CODE_LOCKED` ile döner; yeniden gönderme hakkı da bittiyse `FailedStep` | `step.resend()` ile yeni kod istersiniz; `FailedStep` ise ödemeyi baştan başlatırsınız |
| Kod gelmedi ya da süresi doldu | Ödeyici yeni kod ister | `step.resend()` çağırır, dönen yeni adımı kullanırsınız |
| Yeniden gönderme reddedildi | Adım `lastError = TOO_SOON` ya da `LIMIT_REACHED` ile `OtpRequired` kalır | Mesaj gösterirsiniz; ödeyici elindeki kodu girer ya da baştan başlar |
| Kısa sürede art arda kod istendi (ödeyici kod ekranını bırakıp yeniden başladı) | `pay` ya da `addCard` `FailedStep` döner (`TOO_MANY_CODE_REQUESTS`, `retryable: true`) | Ödeyiciye biraz beklemesini söylersiniz; sonra `addCard`'ı tekrarlar, `pay`'i yeni intent ile çağırırsınız |
| Hesap azami kart sayısındayken kartı kaydederek ödeme | `pay` `FailedStep` döner (`MAX_NUMBER_OF_CARDS_REACHED`); para çekilmez | Kartı kaydetmeden ödemeyi önerir ya da bir kartı sildirirsiniz |
| `pay` `FailedStep` döndü, `retryable: true` | Deneme kapandı | Sunucudan yeni intent alıp `pay`'i yeniden çağırırsınız |
| Intent süresi doldu | `pay` `FailedStep` döner: `INTENT_EXPIRED` | Yeni intent alıp yeniden denersiniz |
| Aynı intent ile ikinci kez ödeme başlatıldı (başka cihaz, çift dokunma) | `pay` `FailedStep` döner: `INTENT_ALREADY_USED` | Yeni intent alıp yeniden denersiniz |
| Sepet ya da taksit değişti | Eski intent'teki değerler geçersiz | Yeni intent açarsınız |
| Commit zaman aşımına uğradı | Para çekilmiş olabilir | Tekrar commit etmeden önce `private/query/v2` ile durumu sorgularsınız |
| Commit `Result: false` döndü | Para çekilmedi | Siparişi onaylamazsınız; ödeyici yeniden deneyebilir |
| Ödeyici art arda iki kez bastı, iki onay isteği geldi | Aynı ödeme ikinci kez commit edilemez; ikinci istek hata döner | Siparişin durumunu sorgulayıp ona göre davranırsınız |
| Ödeyici 3D'den dönmedi | Commit çağrılmaz, para çekilmez | Sipariş ödenmemiş kalır |
| Ödeyici uygulamayı kurcalayıp tutarı değiştirdi | Masterpass isteği reddeder, `pay` `FailedStep` döner | Mesaj gösterirsiniz; para çekilmez |
| Ödeme ekranında 15 dakikadan uzun kalındı | Ödeme çalışır. Kart ekleme gibi hesap işlemleri `SESSION_EXPIRED` ile `FailedStep` dönebilir | Yeni temp token alıp SDK'yı yeniden başlatırsınız |
| Masterpass ödeme geçidi tanımlı değil | Temp token isteği `Masterpass payment gateway not found` döner | Geçit tanımını tamamlarsınız |
| Ön provizyon unutuldu | Tutar blokede kalır | Kapatır ya da iptal edersiniz |

## Güvenlik

- Kart numarası, CVV ve doğrulama kodları uygulamanıza, SDK'ya ve Paywall'a hiç girmez; Masterpass güvenli alanında kalır ve Masterpass şifreleyerek gönderir. Paywall'a yalnızca BIN, maskeli numara ve kart üzerindeki isim gider. Yeni kartta güvenli alan son dört haneyi vermediği için ödeme başlatılırken maskeli numara yalnızca ilk altı haneyi taşır (`555555**********`); Masterpass'in cevabı kartın maskeli numarasını getirdiğinde SDK bunu ödeme bildirimiyle Paywall'a gönderir ve ödemedeki kart numarası son dört haneyle güncellenir (`555555******4444`).
- Güvenli alanlar değeri erişilebilirlik servislerine, otomatik doldurma servislerine, klavye öğrenmesine ve kopyala / yapıştıra kapatır; üstü başka bir pencereyle örtülüyken dokunuş kabul etmez.
- **Ödeme ekranlarında `FLAG_SECURE` kullanın** (ekran görüntüsü, ekran kaydı ve "son uygulamalar" önizlemesine karşı):

  ```kotlin
  window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
  ```
- SDK, Masterpass'in döndüğü 3D adresini yalnızca `https` ise verir; doğrulama kodunu yalnızca Masterpass'in kendi adresine gönderir.
- Paywall ve Masterpass çağrılarında zaman aşımı vardır; ulaşılamayan bir sunucu ödeyiciyi bekletmez.
- Token ve oturum yalnızca bellekte tutulur.
- `PaywallSdk.setNetworkListener(context, listener)` SDK'nın HTTP trafiğini hata ayıklama için dinler ve yalnızca debug build'de çalışır; release'de kurulmaz (`false` döner).

## 1.x sürümünden geçiş

2.0, 1.x'in public API'sini kaldırır; uygulamanızdaki 1.x çağrılarını aşağıdaki karşılıklarıyla değiştirin. Güvenli giriş alanları aynen kalır. Paywall'ın 1.x servisleri çalışmaya devam eder.

| Konu | 1.x | 2.0 |
|---|---|---|
| Başlatma | `PaywallSdk.initPaywallSdk(...)`, sonra `providers.masterpass.init()` | `PaywallSdk.create(environment, token, language)` |
| Hesap ve kartlar | `providers.masterpass.getCardList(...)` | `sdk.masterpass.getAccount()` |
| Ödeme başlatma | `payment.init`, `payment.initWithRegisteredCard`, `payment.registerAndPurchase`; tutar uygulamadan | `sdk.masterpass.pay(PayParams(intentId, source, successUrl, failUrl, products))`; tutar intent'te |
| Doğrulama | `SdkResponse` durumuna göre ayrı dallar, `providers.masterpass.verifyOtp(...)` | Adımın tipi, `step.submit(code)` |
| Kodu yeniden gönderme | `providers.masterpass.resendOtp()` | `step.resend()` |
| Hesap bağlama, kart ekleme, kart silme | `linkMerchant`, `addCard`, `deleteCard` | `link()`, `addCard(AddCardParams(...))`, `removeCard(RemoveCardParams(...))` |
| Hesap bilgisi parametreleri | `accountKey`, `userId`, `requestReferenceNumber` fonksiyonlara verilirdi | Verilmez; temp token'daki oturumdan okunur |
| Commit | `masterpass/payment/commit` (`SessionId`, `MasterpassPaymentId`) ya da AutoCommit | Aynı servis ve gövde; değerler `ReadyToCommitStep.commit`'ten gelir. AutoCommit yok |
| Ön provizyon | Yok | Intent'te `HalfPayment` |
| Yeni kartı kaydetme | `payment.registerAndPurchase` | `pay` içinde `PaymentSource.New(card, CardSave(...))` |
| Hata modeli | `SdkResponse` (`status`, `errorCode`, `providerMeta`) | Adım (`FailedStep`: `code`, `retryable`) ya da `PaywallSdkException` |
| Log seviyesi | `initPaywallSdk(logLevel = ...)` | Kaldırıldı |

Sunucunuzda yeni iş: intent uç noktası, 3D öncesi commit değerlerini kaydeden uç nokta ve commit'ten sonra ödemenin siparişe karşı doğrulanması.

## Yayın öncesi kontrol listesi

- [ ] Tutar ve taksit sunucuda belirleniyor; uygulamadan gelen tutar kullanılmıyor.
- [ ] Dönüş adresleri ve ürünler sunucudan geliyor; uygulamada oluşturulmuyor.
- [ ] Private anahtar yalnızca sunucuda; uygulamada yok.
- [ ] Sipariş yalnızca commit cevabı `Result: true` ise onaylanıyor.
- [ ] Commit'ten sonra ödeme `private/query/v2` ile siparişe karşı doğrulanıyor (sipariş kodu ve tutar).
- [ ] Onay uç noktası ile 3D dönüş adresi aynı fonksiyonu çağırıyor.
- [ ] 3D'den önce `step.commit` sunucuya kaydediliyor; 3D dönüş adresi bu değerlerle commit ediyor.
- [ ] 3D dönüş sayfası ödeyiciyi uygulamaya geri getiriyor; uygulama sonucu sunucudan okuyor.
- [ ] Commit zaman aşımında, tekrar commit etmeden önce durum sorgulanıyor.
- [ ] `FailedStep`'te `retryable` değerine göre yeniden deneme sunuluyor; her yeniden deneme yeni intent ile yapılıyor.
- [ ] Kart eklerken ve kartı kaydederek öderken Masterpass koşul kutusu gösteriliyor.
- [ ] Ödeme ekranlarında `FLAG_SECURE` açık.
- [ ] Ön provizyon kullanılıyorsa her provizyon kapatılıyor ya da iptal ediliyor.
