package paywall.testtool

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import paywall.sdk.Account
import paywall.sdk.AddedCard
import paywall.sdk.CommitParams
import paywall.sdk.CompletedStep
import paywall.sdk.Customer
import paywall.sdk.ErrorCause
import paywall.sdk.FailedStep
import paywall.sdk.MasterpassCard
import paywall.sdk.OtpRequiredStep
import paywall.sdk.PaywallSdkException
import paywall.sdk.Product
import paywall.sdk.ReadyToCommitStep
import paywall.sdk.Redirect3dStep
import paywall.sdk.Step

/**
 * SDK results as JSON, with the field names and values the web SDK prints (`status: "otp_required"`, `kind: "BANK"`).
 * Built by hand rather than by reflection, so the release build (R8) shows the same names.
 */
object SdkJson {

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create()

    fun step(step: Step): JsonObject = JsonObject().apply {
        addProperty("status", step.status.wireValue)
        addProperty("success", step.success)
        when (step) {
            is OtpRequiredStep<*> -> {
                addProperty("kind", step.kind.wireValue)
                addProperty("canResend", step.canResend)
                addProperty("remainingResends", step.remainingResends)
                addProperty("lastError", step.lastError?.wireValue)
            }
            is Redirect3dStep -> {
                addProperty("url", step.url)
                add("commit", commit(step.commit))
            }
            is ReadyToCommitStep -> add("commit", commit(step.commit))
            is CompletedStep<*> -> add("result", result(step.result))
            is FailedStep -> {
                addProperty("code", step.code)
                addProperty("message", step.message)
                addProperty("origin", step.origin.wireValue)
                addProperty("retryable", step.retryable)
                step.cause?.let { add(CAUSE_KEY, cause(it)) }
            }
        }
    }

    fun exception(e: PaywallSdkException): JsonObject = JsonObject().apply {
        addProperty("name", "PaywallSdkException")
        addProperty("code", e.code)
        addProperty("message", e.message)
        addProperty("origin", e.origin.wireValue)
        addProperty("retryable", e.retryable)
        e.cause?.let { add(CAUSE_KEY, cause(it)) }
    }

    fun account(account: Account): JsonObject = JsonObject().apply {
        addProperty("state", account.state.wireValue)
        add("cards", JsonArray().apply { account.cards.forEach { add(card(it)) } })
    }

    fun commit(commit: CommitParams): JsonObject = obj(
        "sessionId" to commit.sessionId,
        "masterpassPaymentId" to commit.masterpassPaymentId,
        "paymentId" to commit.paymentId,
        "uniqueCode" to commit.uniqueCode,
        "merchantUniqueCode" to commit.merchantUniqueCode,
    )

    fun product(product: Product): JsonObject = obj(
        "productId" to product.productId,
        "productName" to product.productName,
        "productAmount" to product.productAmount,
    )

    fun customer(customer: Customer): JsonObject = JsonObject().apply {
        customer.fullName?.let { addProperty("fullName", it) }
        customer.phone?.let { addProperty("phone", it) }
        customer.email?.let { addProperty("email", it) }
    }

    private fun card(card: MasterpassCard): JsonObject = obj(
        "alias" to card.alias,
        "maskedNumber" to card.maskedNumber,
        "bin" to card.bin,
        "type" to card.type,
        "isDefault" to card.isDefault,
        "isExpired" to card.isExpired,
    )

    private fun result(result: Any?): JsonElement = when (result) {
        null, Unit -> JsonNull.INSTANCE
        is AddedCard -> obj("alias" to result.alias, "maskedNumber" to result.maskedNumber)
        else -> obj("value" to result.toString())
    }

    /** What Masterpass or Paywall answered underneath the error. Debug only: never shown to payers. */
    private fun cause(cause: Throwable): JsonObject = when (cause) {
        is ErrorCause -> obj("code" to cause.code, "description" to cause.description, "httpStatus" to cause.httpStatus)
        else -> obj("type" to cause.javaClass.name, "message" to cause.message)
    }

    fun obj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject().apply {
        pairs.forEach { (key, value) -> add(key, if (value is JsonElement) value else gson.toJsonTree(value)) }
    }

    fun pretty(element: JsonElement?): String = if (element == null) "null" else gson.toJson(element)

    fun pretty(text: String?): String =
        runCatching { gson.toJson(JsonParser.parseString(text)) }.getOrDefault(text ?: "null")

    /** Keeps the first 6 and last 4 characters (the temp token in request logs). */
    fun maskToken(token: String?): String? =
        token?.let { if (it.length < 8) "***" else it.take(6) + "..." + it.takeLast(4) }

    private const val CAUSE_KEY = "cause (yalnızca hata ayıklama)"
}
