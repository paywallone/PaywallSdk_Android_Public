package paywall.testtool

import paywall.sdk.CommitParams
import paywall.sdk.Customer
import paywall.sdk.OtpKind
import paywall.sdk.PaywallEnvironment
import paywall.sdk.PaywallLanguage
import paywall.sdk.Product

/**
 * The Kotlin a merchant app writes for each call, with the values used in this run. Card number, CVV and codes
 * come from the Paywall secure fields, so they appear as field references, never as values.
 */
object CodeSamples {

    private fun q(value: String?): String = if (value == null) "null" else "\"" + value.replace("\"", "\\\"") + "\""

    fun create(environment: PaywallEnvironment, language: PaywallLanguage): String = """
        // Temp token: sunucunuz Paywall'dan alır (temptoken/sdk, IncludeMasterpassSession: true).
        val sdk = PaywallSdk.create(
            environment = PaywallEnvironment.${environment.name},
            token = tempTokenFromServer,
            language = PaywallLanguage.${language.name},
        ) // hata: PaywallSdkException
    """.trimIndent()

    fun getAccount(): String = """
        val account = sdk.masterpass.getAccount() // hata: PaywallSdkException
        when (account.state) {
            AccountState.NO_ACCOUNT -> showNewCardForm()
            AccountState.NOT_LINKED -> offerLink()
            AccountState.LINKED -> showCards(account.cards)
        }
    """.trimIndent()

    fun link(): String = """
        val step = runAccountStep(sdk.masterpass.link()) // MASTERPASS kodu istenir
        if (step is CompletedStep) sdk.masterpass.getAccount()
    """.trimIndent()

    fun addCard(alias: String, holderName: String, expMonth: String, expYear: String): String = """
        val step = runAccountStep(
            sdk.masterpass.addCard(
                AddCardParams(
                    card = ${newCard(holderName, expMonth, expYear)},
                    alias = ${q(alias)},
                    termsConsent = termsState.input, // PaywallTermsCheckBox
                ),
            ),
        ) // BANK kodu istenir; CompletedStep.result: AddedCard
    """.trimIndent()

    fun removeCard(alias: String): String = """
        val step = sdk.masterpass.removeCard(RemoveCardParams(alias = ${q(alias)}))
    """.trimIndent()

    fun pay(
        intentId: String,
        source: String,
        successUrl: String,
        failUrl: String,
        products: List<Product>,
        customer: Customer?,
    ): String = """
        // intentId, dönüş adresleri ve ürünler sunucunuzdan gelir (masterpass/v2/intent'i açan uç nokta)
        var step = sdk.masterpass.pay(
            PayParams(
                intentId = ${q(intentId)},
                source = $source,
                successUrl = ${q(successUrl)},
                failUrl = ${q(failUrl)},
                products = listOf(
                    ${products.joinToString(",\n                    ") { productCode(it) }},
                ),${customer?.let { "\n                customer = ${customerCode(it)}," } ?: ""}
            ),
        )
        while (step is PaymentStep.OtpRequired) {
            val input = askCode(step)
            step = if (input.resend) step.resend() else step.submit(input.code)
        }
        when (step) {
            is FailedStep -> showError(step.message, step.retryable) // tekrar denerken yeni intent alın
            is Redirect3dStep -> {
                backend.saveCommitParams(orderId, step.commit) // sonuç uygulamaya gelmez; önce kaydedin
                step.redirect(activity)
            }
            is ReadyToCommitStep -> backend.confirm(orderId, step.commit) // sunucu commit eder
            is PaymentStep.OtpRequired -> Unit
        }
    """.trimIndent()

    private fun productCode(product: Product): String =
        "Product(${q(product.productId)}, ${q(product.productName)}, BigDecimal(${q(product.productAmount.toPlainString())}))"

    private fun customerCode(customer: Customer): String = listOfNotNull(
        customer.fullName?.let { "fullName = ${q(it)}" },
        customer.phone?.let { "phone = ${q(it)}" },
        customer.email?.let { "email = ${q(it)}" },
    ).joinToString(prefix = "Customer(", postfix = ")")

    fun savedSource(alias: String?): String = "PaymentSource.Saved(${q(alias)})"

    fun newSource(holderName: String, expMonth: String, expYear: String, save: String?): String =
        "PaymentSource.New(\n        card = ${newCard(holderName, expMonth, expYear)},${save?.let { "\n        save = $it," } ?: ""}\n    )"

    fun cardSave(alias: String): String = "CardSave(${q(alias)}, termsState.input)"

    private fun newCard(holderName: String, expMonth: String, expYear: String): String =
        "NewCard(number = cardNumberState.input, expMonth = ${expMonth.ifBlank { "?" }}, expYear = ${expYear.ifBlank { "?" }}, " +
            "cvv = cvvState.cvvInput, holderName = ${q(holderName)})"

    fun submit(kind: OtpKind): String = """
        // Aynı adımda yalnızca ilk submit/resend çalışır; dönen yeni adımı kullanın.
        val next = step.submit(${if (kind == OtpKind.RTA) "rtaState.otpInput // PaywallRtaField" else "otpState.otpInput // PaywallOtpField"})
    """.trimIndent()

    fun resend(): String = """
        val next = step.resend() // lastError: TOO_SOON / LIMIT_REACHED olabilir
    """.trimIndent()

    fun redirect(): String = """
        if (step is Redirect3dStep) step.redirect(activity) // Custom Tab; ya da step.url'i kendiniz açın
    """.trimIndent()

    fun commit(commit: CommitParams): String = """
        // Sunucu (Private anahtar): POST /api/paywall/masterpass/payment/commit
        {
          "SessionId": ${q(commit.sessionId)},
          "MasterpassPaymentId": ${q(commit.masterpassPaymentId)}
        }
        // paymentId: ${commit.paymentId}, uniqueCode: ${commit.uniqueCode}, merchantUniqueCode: ${commit.merchantUniqueCode}
        // (Paywall'daki ödeme numarası, ödemenin benzersiz kodu ve sipariş kodu; commit gövdesinde yoktur, siparişle saklayın)
    """.trimIndent()

    /** The commit body alone, for copying into Postman or the merchant server. */
    fun commitBody(commit: CommitParams): String = SdkJson.pretty(
        SdkJson.obj("SessionId" to commit.sessionId, "MasterpassPaymentId" to commit.masterpassPaymentId),
    )

    const val STEP_LOOP = """
suspend fun <T> runAccountStep(first: AccountStep<T>): AccountStep<T> {
    var step = first
    while (step is AccountStep.OtpRequired) {
        val input = askCode(step)
        step = if (input.resend) step.resend() else step.submit(input.code)
    }
    return step
}"""
}
