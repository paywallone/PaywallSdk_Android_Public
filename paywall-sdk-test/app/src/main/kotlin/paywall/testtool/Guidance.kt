package paywall.testtool

import com.google.gson.JsonElement
import paywall.sdk.Account
import paywall.sdk.AccountState
import paywall.sdk.CompletedStep
import paywall.sdk.ErrorOrigin
import paywall.sdk.FailedStep
import paywall.sdk.OtpError
import paywall.sdk.OtpKind
import paywall.sdk.OtpRequiredStep
import paywall.sdk.PaywallSdkException
import paywall.sdk.ReadyToCommitStep
import paywall.sdk.Redirect3dStep
import paywall.sdk.Step

enum class Tone { SUCCESS, ACTION, ERROR }

/** "Ne yapılmalı?": what an SDK result means and what the merchant app does next. */
class Guidance(val tone: Tone, val title: String, val meaning: String, val nextSteps: List<String>)

/** What one SDK call returned: a short label for the badge, the result as JSON and its guidance. */
class Outcome(val label: String, val json: JsonElement, val guidance: Guidance) {
    val tone: Tone get() = guidance.tone
}

object Outcomes {

    fun created(): Outcome = Outcome(
        "PaywallSdkInstance",
        SdkJson.obj("result" to "PaywallSdkInstance"),
        Guidance(
            Tone.SUCCESS,
            "SDK hazır",
            "Temp token doğrulandı. Bu örnek token'ın oturumunu kullanır; yeni temp token için yeniden create çağrılır.",
            listOf("sdk.masterpass.getAccount() ile hesap durumunu okuyun (test aracı bunu kendiliğinden çağırır)."),
        ),
    )

    fun account(account: Account): Outcome {
        val (meaning, next) = when (account.state) {
            AccountState.NO_ACCOUNT -> "Ödeyicinin Masterpass hesabı yok." to
                "Yeni kart formunu gösterin. Ödeyici kartını kaydederek öderse hesap o anda oluşur."
            AccountState.NOT_LINKED -> "Hesap var ama bu üye işyerine bağlı değil." to
                "\"Masterpass kartlarımı kullan\" seçeneği sunun ve link() çağırın."
            AccountState.LINKED -> "Hesap bağlı; ${account.cards.size} kart listelendi." to
                "Ödeyici kart seçer; kart ekleyebilir ya da silebilir."
        }
        return Outcome(
            "Account · ${account.state.wireValue}",
            SdkJson.account(account),
            Guidance(Tone.SUCCESS, "Account · ${account.state.wireValue}", meaning, listOf(next)),
        )
    }

    fun step(step: Step): Outcome {
        val json = SdkJson.step(step)
        return when (step) {
            is OtpRequiredStep<*> -> Outcome("otp_required · ${step.kind.wireValue}", json, otpGuidance(step))
            is Redirect3dStep -> Outcome(
                "redirect_3d",
                json,
                Guidance(
                    Tone.ACTION,
                    "redirect_3d: 3D sayfası",
                    "Ödeyici bankanın 3D sayfasına gidecek. SDK sayfayı kendiliğinden açmaz.",
                    listOf(
                        "Önce step.commit'i (sessionId, masterpassPaymentId, paymentId, uniqueCode, merchantUniqueCode) " +
                            "sunucunuza kaydedin; sonuç uygulamaya gelmez.",
                        "Sonra step.redirect(activity) çağırın ya da step.url'i kendiniz açın.",
                        "Banka ödeyiciyi pay'e verilen dönüş adresine gönderir; sunucunuz kaydettiği değerlerle orada commit eder.",
                    ),
                ),
            )
            is ReadyToCommitStep -> Outcome(
                "ready_to_commit",
                json,
                Guidance(
                    Tone.SUCCESS,
                    "ready_to_commit: Sunucu commit etmeli",
                    "Doğrulama bitti, Paywall işlem bilgisini aldı. Para çekilmedi.",
                    listOf(
                        "step.commit'i sunucunuza gönderin; sunucu masterpass/payment/commit çağrısını SessionId ve " +
                            "MasterpassPaymentId ile yapar.",
                        "Commit Result: true dönünce ödemeyi private/query/v2 ile siparişe karşı (sipariş kodu, tutar) " +
                            "doğrulayıp siparişi onaylayın.",
                    ),
                ),
            )
            is CompletedStep<*> -> Outcome(
                "completed",
                json,
                Guidance(Tone.SUCCESS, "completed", "İşlem bitti. Para hareketi yok.", emptyList()),
            )
            is FailedStep -> Outcome(
                "failed · ${step.code}",
                json,
                errorGuidance("failed · ${step.code}", step.code, step.message, step.origin, step.retryable),
            )
        }
    }

    fun exception(e: Throwable): Outcome = when (e) {
        is PaywallSdkException -> Outcome(
            "PaywallSdkException · ${e.code}",
            SdkJson.exception(e),
            errorGuidance("PaywallSdkException · ${e.code}", e.code, e.message, e.origin, e.retryable),
        )
        else -> Outcome(
            e.javaClass.simpleName,
            SdkJson.obj("type" to e.javaClass.name, "message" to e.message),
            Guidance(
                Tone.ERROR,
                "Beklenmeyen exception: ${e.javaClass.simpleName}",
                e.message.orEmpty(),
                listOf("SDK yalnızca PaywallSdkException fırlatır; bu bir SDK hatasıdır, Paywall'a bildirin."),
            ),
        )
    }

    private fun otpGuidance(step: OtpRequiredStep<*>): Guidance {
        val asked = when (step.kind) {
            OtpKind.BANK -> "Bankanın ödeyicinin telefonuna gönderdiği kod"
            OtpKind.MASTERPASS -> "Masterpass'in ödeyicinin telefonuna gönderdiği kod (telefon doğrulaması)"
            OtpKind.RTA -> "RTA doğrulama kodu (PaywallRtaField)"
            OtpKind.CVV -> "Kartın güvenlik kodu"
        }
        val error = when (step.lastError) {
            null -> "Yeni bir doğrulama ya da yeni gönderilmiş bir kod."
            OtpError.INVALID_CODE -> "Önceki kod yanlıştı (INVALID_CODE)."
            OtpError.CODE_LOCKED -> "Kod üç kez yanlış girildi ve kapandı (CODE_LOCKED); doğru kod da kabul edilmez."
            OtpError.TOO_SOON -> "Yeniden gönderme çok erken istendi (TOO_SOON); elindeki kod geçerli."
            OtpError.LIMIT_REACHED -> "Yeniden gönderme hakkı doldu (LIMIT_REACHED); elindeki kod geçerli."
        }
        return Guidance(
            Tone.ACTION,
            "otp_required: ${step.kind.wireValue} kodu",
            "$asked bekleniyor. $error",
            listOfNotNull(
                "Kod penceresi açıldı: step.submit(code) ya da step.resend() çağırın ve dönen yeni adıma bakın.",
                if (step.lastError == OtpError.CODE_LOCKED) "step.resend() ile yeni kod isteyin." else null,
                "canResend = ${step.canResend}, remainingResends = ${step.remainingResends}",
            ),
        )
    }

    private fun errorGuidance(title: String, code: String, message: String, origin: ErrorOrigin, retryable: Boolean): Guidance {
        val info = GuideData.error(code, origin)
        return Guidance(
            Tone.ERROR,
            title,
            "$message\n(origin: ${origin.wireValue}${info?.let { " · ${it.meaning}" } ?: ""})",
            listOfNotNull(
                info?.action,
                if (retryable) {
                    "retryable = true: Yeniden denenebilir. Ödemede önce sunucudan yeni intent alın; bir intent ile bir deneme yapılır."
                } else {
                    "retryable = false: Yeniden denemek işe yaramaz; code'a göre davranın."
                },
            ),
        )
    }
}
