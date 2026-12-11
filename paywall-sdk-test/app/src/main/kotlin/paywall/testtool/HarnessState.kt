package paywall.testtool

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.math.BigDecimal
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import paywall.sdk.AccountState
import paywall.sdk.AddCardParams
import paywall.sdk.CardSave
import paywall.sdk.CommitParams
import paywall.sdk.CompletedStep
import paywall.sdk.Customer
import paywall.sdk.MasterpassCard
import paywall.sdk.NewCard
import paywall.sdk.OtpKind
import paywall.sdk.OtpRequiredStep
import paywall.sdk.PayParams
import paywall.sdk.PaymentSource
import paywall.sdk.PaywallEnvironment
import paywall.sdk.PaywallLanguage
import paywall.sdk.PaywallSdk
import paywall.sdk.PaywallSdkInstance
import paywall.sdk.Product
import paywall.sdk.ReadyToCommitStep
import paywall.sdk.Redirect3dStep
import paywall.sdk.RemoveCardParams
import paywall.sdk.Step

/** Loading state, last result and merchant code of one action button. */
class ActionState {
    var loading by mutableStateOf(false)
    var outcome by mutableStateOf<Outcome?>(null)

    /** A check of the test tool itself, before the SDK is called. */
    var error by mutableStateOf<String?>(null)
    var expanded by mutableStateOf(false)
    var code by mutableStateOf<String?>(null)
    var showCode by mutableStateOf(false)

    fun start() {
        loading = true
        outcome = null
        error = null
    }

    fun reset() {
        start()
        loading = false
        expanded = false
    }
}

/** What `pay` is called with. */
enum class PaySource(val title: String) {
    SAVED("Kayıtlı kart"),
    NEW("Yeni kart"),
    SAVE("Yeni kart, kaydederek"),
}

/** One product of the order details, as typed; the amount is checked when `pay` is called. */
data class ProductInput(val productId: String, val productName: String, val productAmount: String)

/**
 * One SDK call in the "Akış" tab: merchant code, parameters and result. The HTTP requests it caused are the
 * network events between [startedAt] and [endedAt].
 */
class FlowStep(
    val startedAt: Long,
    val endedAt: Long,
    val actionName: String,
    val code: String? = null,
    val request: JsonObject? = null,
    val outcome: Outcome? = null,
    val note: String? = null,
) {
    val time: Date get() = Date(startedAt)
}

/** A code step waiting for the payer, the button that started its flow, and what to do when the flow ends. */
class OtpPrompt(
    val step: OtpRequiredStep<*>,
    val action: ActionState,
    val onEnd: suspend (Step) -> Unit,
)

/**
 * State and actions behind the "Test" tab. Things to know:
 * - card number, CVV and codes come from the Paywall secure fields (the SDK accepts nothing else);
 * - the tool does not check card fields itself, so the SDK's own checks (INVALID_CARD_NUMBER...) can be tried;
 * - a code step opens the code dialog; the dialog calls submit / resend on that step and follows the step it returns.
 */
class HarnessState(private val inputs: SecureInputs, private val saved: PersistedFields) {

    /** SDK calls outlive screens: switching tabs must not cancel a running payment. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Form fields are saved on the device, so they survive restarts and "Yenile".
    // The environment is intentionally not saved: every launch starts on DEV.
    var environment by mutableStateOf(PaywallEnvironment.DEV)
    var language by saved.enum("language", PaywallLanguage.TR)
    var tempToken by saved.text("tempToken", "")

    var sdk by mutableStateOf<PaywallSdkInstance?>(null)
        private set
    val create = ActionState()

    val getAccount = ActionState()
    val link = ActionState()
    val addCard = ActionState()
    val removeCard = ActionState()
    var accountState by mutableStateOf<AccountState?>(null)
    val cards = mutableStateListOf<MasterpassCard>()
    var selectedAlias by saved.text("selectedAlias", "")
    var cardToRemove by mutableStateOf<MasterpassCard?>(null)

    var holderName by saved.text("holderName", "")
    var expMonth by saved.text("expMonth", "12")
    var expYear by saved.text("expYear", "2030")
    var cardAlias by saved.text("cardAlias", "")

    val pay = ActionState()
    var intentId by saved.text("intentId", "")
    var paySource by saved.enum("paySource", PaySource.SAVED)
    var successUrl by saved.text("successUrl", RETURN_URL + "success")
    var failUrl by saved.text("failUrl", RETURN_URL + "fail")
    private var productsText by saved.text("products", DEFAULT_PRODUCTS)
    var customerName by saved.text("customerName", "")
    var customerEmail by saved.text("customerEmail", "")
    var customerPhone by saved.text("customerPhone", "")
    var threeD by mutableStateOf<Redirect3dStep?>(null)

    /** The commit values of the last `ready_to_commit`; the server commits with them. */
    var readyToCommit by mutableStateOf<CommitParams?>(null)

    var otpPrompt by mutableStateOf<OtpPrompt?>(null)
        private set

    val logs = mutableStateListOf<FlowStep>()

    val currentState: JsonObject
        get() = SdkJson.obj(
            "sdkReady" to (sdk != null),
            "environment" to environment.wireValue,
            "language" to language.wireValue,
            "tempToken" to SdkJson.maskToken(tempToken.ifBlank { null }),
            "accountState" to accountState?.wireValue,
            "cardCount" to cards.size,
            "selectedAlias" to selectedAlias.ifBlank { null },
            "intentId" to intentId.ifBlank { null },
            "pendingCode" to otpPrompt?.step?.kind?.wireValue,
            "redirect3dUrl" to threeD?.url,
            "commit" to (readyToCommit ?: threeD?.commit)?.let(SdkJson::commit),
        )

    fun close() = scope.cancel()

    /**
     * "Yenile": starts over. Running calls are stopped; the SDK instance, account, cards, steps, logs and the secure
     * fields are cleared. Saved form fields stay unless [clearSavedFields] is set. Card number and CVV are never
     * saved (they live only in the secure fields).
     */
    fun refresh(clearSavedFields: Boolean) {
        scope.coroutineContext[Job]?.cancelChildren()
        allActions().forEach(ActionState::reset)
        sdk = null
        accountState = null
        cards.clear()
        cardToRemove = null
        threeD = null
        readyToCommit = null
        otpPrompt = null
        logs.clear()
        inputs.cardNumber.clear()
        inputs.cvv.clear()
        inputs.otp.clear()
        inputs.rta.clear()
        if (clearSavedFields) {
            saved.clearAll()
            environment = PaywallEnvironment.DEV
        }
    }

    private fun allActions() = listOf(create, getAccount, link, addCard, removeCard, pay)

    // ---------------------------------------------------------------------------------------------
    // create

    fun createSdk() {
        if (tempToken.isBlank()) {
            create.error = "Temp token gerekli"
            return
        }
        val environment = environment
        val language = language
        val token = tempToken.trim()
        launch(create) {
            // A new instance replaces the old one and everything read with it.
            sdk = null
            accountState = null
            cards.clear()
            val instance = record(
                create,
                "PaywallSdk.create",
                CodeSamples.create(environment, language),
                SdkJson.obj(
                    "environment" to environment.wireValue,
                    "token" to SdkJson.maskToken(token),
                    "language" to language.wireValue,
                ),
                { Outcomes.created() },
            ) { PaywallSdk.create(environment, token, language) }
            if (instance != null) {
                sdk = instance
                readAccount(instance)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Account and cards

    fun refreshAccount() {
        val sdk = sdk ?: return
        launch(getAccount) { readAccount(sdk) }
    }

    private suspend fun readAccount(sdk: PaywallSdkInstance) {
        getAccount.start()
        try {
            val account = record(getAccount, "sdk.masterpass.getAccount()", CodeSamples.getAccount(), SdkJson.obj(), Outcomes::account) {
                sdk.masterpass.getAccount()
            } ?: return
            accountState = account.state
            cards.clear()
            cards += account.cards
            if (cards.none { it.alias == selectedAlias }) selectedAlias = cards.firstOrNull()?.alias.orEmpty()
        } finally {
            getAccount.loading = false
        }
    }

    fun linkAccount() {
        val sdk = sdk ?: return
        launch(link) {
            val step = record(link, "sdk.masterpass.link()", CodeSamples.link(), SdkJson.obj(), Outcomes::step) {
                sdk.masterpass.link()
            } ?: return@launch
            follow(link, step) { end -> if (end is CompletedStep<*>) readAccount(sdk) }
        }
    }

    fun addNewCard() {
        val sdk = sdk ?: return
        val alias = cardAlias.trim()
        launch(addCard) {
            val step = record(
                addCard,
                "sdk.masterpass.addCard",
                CodeSamples.addCard(alias, holderName, expMonth, expYear),
                cardRequest("alias" to alias, "termsConsent" to inputs.terms.isChecked),
                Outcomes::step,
            ) { sdk.masterpass.addCard(AddCardParams(newCard(), alias, inputs.terms.input)) } ?: return@launch
            follow(addCard, step) { end -> if (end is CompletedStep<*>) readAccount(sdk) }
        }
    }

    fun confirmRemove(card: MasterpassCard) {
        cardToRemove = card
    }

    fun removeSelectedCard() {
        val card = cardToRemove ?: return
        cardToRemove = null
        val sdk = sdk ?: return
        launch(removeCard) {
            val step = record(
                removeCard,
                "sdk.masterpass.removeCard",
                CodeSamples.removeCard(card.alias),
                SdkJson.obj("alias" to card.alias),
                Outcomes::step,
            ) { sdk.masterpass.removeCard(RemoveCardParams(card.alias)) } ?: return@launch
            follow(removeCard, step) { end -> if (end is CompletedStep<*>) readAccount(sdk) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Payment

    // ---------------------------------------------------------------------------------------------
    // Order details (the merchant server's in a real app)

    val products: List<ProductInput>
        get() = runCatching {
            JsonParser.parseString(productsText).asJsonArray.map { item ->
                val product = item.asJsonObject
                ProductInput(
                    product.get("productId").asString,
                    product.get("productName").asString,
                    product.get("productAmount").asString,
                )
            }
        }.getOrDefault(emptyList())

    fun updateProduct(index: Int, product: ProductInput) {
        saveProducts(products.toMutableList().also { it[index] = product })
    }

    fun addProduct() {
        val list = products
        saveProducts(list + ProductInput("P${list.size + 1}", "", "0"))
    }

    fun removeProduct(index: Int) {
        saveProducts(products.toMutableList().also { it.removeAt(index) })
    }

    /** Sum of the amounts typed; Paywall refuses the payment unless it equals the intent's amount. */
    val productTotal: BigDecimal
        get() = products.fold(BigDecimal.ZERO) { sum, product -> sum + (product.productAmount.toAmount() ?: BigDecimal.ZERO) }

    private fun saveProducts(list: List<ProductInput>) {
        productsText = JsonArray().apply {
            list.forEach { add(SdkJson.obj("productId" to it.productId, "productName" to it.productName, "productAmount" to it.productAmount)) }
        }.toString()
    }

    // ---------------------------------------------------------------------------------------------
    // Payment

    fun startPayment() {
        val sdk = sdk ?: return
        val intent = intentId.trim()
        val alias = cardAlias.trim()
        val typed = products
        val amounts = typed.map { it.productAmount.toAmount() }
        if (amounts.any { it == null }) {
            pay.error = "Ürün tutarı sayı olmalı (örneğin 10 ya da 10.50)"
            return
        }
        val productList = typed.zip(amounts) { product, amount -> Product(product.productId, product.productName, amount!!) }
        val customer = Customer(
            fullName = customerName.trim().ifBlank { null },
            phone = customerPhone.trim().ifBlank { null },
            email = customerEmail.trim().ifBlank { null },
        ).takeIf { it.fullName != null || it.phone != null || it.email != null }
        val (source, sourceCode) = when (paySource) {
            PaySource.SAVED -> PaymentSource.Saved(selectedAlias) to CodeSamples.savedSource(selectedAlias)
            PaySource.NEW -> PaymentSource.New(newCard()) to CodeSamples.newSource(holderName, expMonth, expYear, save = null)
            PaySource.SAVE -> PaymentSource.New(newCard(), CardSave(alias, inputs.terms.input)) to
                CodeSamples.newSource(holderName, expMonth, expYear, CodeSamples.cardSave(alias))
        }
        val sourceJson = when (paySource) {
            PaySource.SAVED -> SdkJson.obj("saved" to selectedAlias)
            PaySource.NEW -> SdkJson.obj("new" to cardRequest())
            PaySource.SAVE -> SdkJson.obj(
                "new" to cardRequest(),
                "save" to SdkJson.obj("alias" to alias, "termsConsent" to inputs.terms.isChecked),
            )
        }
        val request = SdkJson.obj(
            "intentId" to intent,
            "source" to sourceJson,
            "successUrl" to successUrl.trim(),
            "failUrl" to failUrl.trim(),
            "products" to JsonArray().apply { productList.forEach { add(SdkJson.product(it)) } },
            "customer" to customer?.let(SdkJson::customer),
        )
        val params = PayParams(intent, source, successUrl.trim(), failUrl.trim(), productList, customer)
        launch(pay) {
            threeD = null
            readyToCommit = null
            val code = CodeSamples.pay(intent, sourceCode, successUrl.trim(), failUrl.trim(), productList, customer)
            val step = record(pay, "sdk.masterpass.pay", code, request, Outcomes::step) {
                sdk.masterpass.pay(params)
            } ?: return@launch
            follow(pay, step) { end -> if (end is ReadyToCommitStep) readyToCommit = end.commit }
        }
    }

    fun openThreeD(context: Context) {
        val step = threeD ?: return
        val started = System.currentTimeMillis()
        val note = runCatching { step.redirect(context) }.fold(
            onSuccess = { "Adres Custom Tab'de açıldı. Dönüş adresinde commit'i sunucu yapar." },
            onFailure = { "Açılamadı: $it" },
        )
        logs += FlowStep(started, started, "step.redirect(activity)", code = CodeSamples.redirect(), note = note)
    }

    // ---------------------------------------------------------------------------------------------
    // Code steps

    /** Follows [step]: a code step opens the code dialog, a 3D step is offered, any other step ends the flow. */
    private suspend fun follow(action: ActionState, step: Step, onEnd: suspend (Step) -> Unit) {
        when (step) {
            is OtpRequiredStep<*> -> {
                inputs.otp.clear()
                inputs.rta.clear()
                otpPrompt = OtpPrompt(step, action, onEnd)
            }
            is Redirect3dStep -> threeD = step
            else -> onEnd(step)
        }
    }

    fun submitCode() {
        val prompt = otpPrompt ?: return
        val field = if (prompt.step.kind == OtpKind.RTA) inputs.rta else inputs.otp
        val input = field.otpInput
        launch(prompt.action) {
            val next = record(
                prompt.action,
                "step.submit(code)",
                CodeSamples.submit(prompt.step.kind),
                SdkJson.obj("kind" to prompt.step.kind.wireValue, "code" to "${field.digitCount} hane (güvenli alan)"),
                Outcomes::step,
            ) { prompt.step.submit(input) }
            closePrompt(prompt)
            next?.let { follow(prompt.action, it, prompt.onEnd) }
        }
    }

    fun resendCode() {
        val prompt = otpPrompt ?: return
        launch(prompt.action) {
            val next = record(prompt.action, "step.resend()", CodeSamples.resend(), SdkJson.obj(), Outcomes::step) {
                prompt.step.resend()
            }
            closePrompt(prompt)
            next?.let { follow(prompt.action, it, prompt.onEnd) }
        }
    }

    /** The payer left the code screen: the step is dropped, nothing is sent. */
    fun cancelCode() {
        val prompt = otpPrompt ?: return
        otpPrompt = null
        val now = System.currentTimeMillis()
        logs += FlowStep(now, now, "Kod ekranı kapatıldı", note = "Adım (${prompt.step.kind.wireValue}) bırakıldı; Masterpass'e bir şey gönderilmedi.")
    }

    private fun closePrompt(prompt: OtpPrompt) {
        if (otpPrompt === prompt) otpPrompt = null
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers

    /** Expiry values are passed as typed; an empty or invalid one becomes 0 so the SDK's own check answers. */
    private fun newCard() = NewCard(
        number = inputs.cardNumber.input,
        expMonth = expMonth.trim().toIntOrNull() ?: 0,
        expYear = expYear.trim().toIntOrNull() ?: 0,
        cvv = inputs.cvv.cvvInput,
        holderName = holderName,
    )

    /** Card values for the log, masked: the secure fields never expose them to the app. */
    private fun cardRequest(vararg extra: Pair<String, Any?>): JsonObject = SdkJson.obj(
        "number" to "${inputs.cardNumber.bin ?: "******"}****** (${inputs.cardNumber.digitCount} hane, güvenli alan)",
        "expMonth" to expMonth,
        "expYear" to expYear,
        "cvv" to "*** (${inputs.cvv.digitCount} hane, güvenli alan)",
        "holderName" to holderName,
        *extra,
    )

    fun clearLogs() = logs.clear()

    private fun String.toAmount(): BigDecimal? = trim().replace(',', '.').toBigDecimalOrNull()

    fun logsAsJson(): String = SdkJson.pretty(
        JsonArray().apply {
            logs.forEachIndexed { index, step ->
                add(
                    SdkJson.obj(
                        "step" to index + 1,
                        "timestamp" to step.time.toString(),
                        "durationMs" to step.endedAt - step.startedAt,
                        "actionName" to step.actionName,
                    ).apply {
                        step.request?.let { add("request", it) }
                        step.outcome?.let { add("result", it.json) }
                        step.code?.let { addProperty("merchantKodu", it) }
                        step.note?.let { addProperty("not", it) }
                    },
                )
            }
        },
    )

    /** One SDK call: runs it, keeps the result on the button and adds one card to the "Akış" tab. */
    private suspend fun <T> record(
        action: ActionState,
        name: String,
        code: String,
        request: JsonObject,
        describe: (T) -> Outcome,
        call: suspend () -> T,
    ): T? {
        val startedAt = System.currentTimeMillis()
        val result = try {
            Result.success(call())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        val outcome = result.fold(describe, Outcomes::exception)
        action.outcome = outcome
        action.code = code
        logs += FlowStep(startedAt, System.currentTimeMillis(), name, code, request, outcome)
        return result.getOrNull()
    }

    private companion object {
        /** example.com is reserved for examples; after 3D the bank sends the payer there. */
        const val RETURN_URL = "https://example.com/odeme-sonuc?result="
        const val DEFAULT_PRODUCTS = """[{"productId":"P1","productName":"Test ürün","productAmount":"10"}]"""
    }

    /** Runs one button's work with loading state. */
    private fun launch(action: ActionState, block: suspend () -> Unit) {
        if (action.loading) return
        action.start()
        scope.launch {
            try {
                block()
            } finally {
                action.loading = false
            }
        }
    }
}
