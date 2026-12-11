package paywall.testtool

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** "Rehber" tab: the flow, the steps and the error codes, as in the README. */
@Composable
fun GuideScreen() {
    FlowSection()
    StepsSection()
    ErrorCodesSection()
}

@Composable
private fun FlowSection() {
    Section("Akış") {
        listOf(
            "1. Sunucu: POST /api/paywall/temptoken/sdk (IncludeMasterpassSession: true) → Body.Token uygulamaya.",
            "2. Uygulama: PaywallSdk.create(environment, token, language), sonra sdk.masterpass.getAccount().",
            "3. Sunucu: ödeyici \"Öde\"ye basınca POST /api/paywall/masterpass/v2/intent → MasterpassIntentId, dönüş " +
                "adresleri ve ürünler uygulamaya.",
            "4. Uygulama: sdk.masterpass.pay(PayParams(intentId, source, successUrl, failUrl, products)); kod adımlarını " +
                "submit / resend ile yürütür. Bir intent ile bir deneme yapılır.",
            "5. Sunucu: ready_to_commit (ya da 3D dönüşü) sonrası adımın commit değerleriyle POST " +
                "/api/paywall/masterpass/payment/commit (SessionId, MasterpassPaymentId). Para yalnızca burada çekilir.",
            "6. Sunucu: commit Result: true dönünce ödemeyi private/query/v2 ile siparişe karşı (sipariş kodu, tutar) " +
                "doğrulayıp siparişi onaylar.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            "Hiçbir SDK fonksiyonu tutar, taksit, sipariş kodu, telefon ya da kullanıcı kimliği almaz. Dönüş adreslerini ve " +
                "ürünleri yalnızca pay alır.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun StepsSection() {
    Section(
        "Adımlar",
        "Akış fonksiyonları her zaman bir adım döner, exception fırlatmaz. create ve getAccount veri döner ve " +
            "PaywallSdkException fırlatır.",
    ) {
        listOf(
            "otp_required (success = true): kind, canResend, remainingResends, lastError · submit(code), resend()",
            "redirect_3d (success = true): url, commit · redirect(activity). commit'i önce sunucuya kaydedin; akışı " +
                "dönüş adresinde sunucu sürdürür.",
            "ready_to_commit (success = true): commit (sessionId, masterpassPaymentId, paymentId, uniqueCode, " +
                "merchantUniqueCode). Doğrulama bitti, para çekilmedi. " +
                "Sunucu bu değerlerle commit eder.",
            "completed (success = true): result. Para hareketi olmayan işlem bitti.",
            "failed (success = false): code, message, origin, retryable.",
        ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        listOf(
            "Bir adım tek bir sonraki adıma götürür: aynı adımda yalnızca ilk submit / resend çalışır, sonraki çağrılar aynı adımı döner.",
            "Yeniden gönderme hakkı doğrulama başına 3. lastError: INVALID_CODE, CODE_LOCKED, TOO_SOON, LIMIT_REACHED.",
            "retryable yalnızca INTENT_PAID, PAYMENT_IN_PROGRESS, INTENT_USER_MISMATCH, INTEGRATION_ERROR ve " +
                "SESSION_EXPIRED'da false. Ödemeyi yeniden denemek her zaman yeni intent ile yapılır.",
            "success = true paranın çekildiği anlamına gelmez.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        Expandable("Hesap adımlarını yürüten döngü") { Mono(CodeSamples.STEP_LOOP.trimIndent()) }
    }
}

@Composable
private fun ErrorCodesSection() {
    var query by rememberSaveable { mutableStateOf("") }
    Section("Hata kodları", "failed adımının ve PaywallSdkException'ın code değeri; anlamı ve ekranın yapacağı.") {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Ara (kod veya açıklama)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        GuideData.errorGroups.forEach { group ->
            val filtered = group.codes.filter {
                query.isBlank() || it.code.contains(query, true) || it.meaning.contains(query, true)
            }
            var expanded by remember { mutableStateOf(false) }
            val open = expanded || query.isNotBlank()
            Text(
                "${if (open) "▼" else "▶"} ${group.title} (${filtered.size})",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp),
            )
            if (open) {
                filtered.forEach { item ->
                    Column(modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)) {
                        Text(item.code, style = MaterialTheme.typography.labelLarge)
                        Text(item.meaning, style = MaterialTheme.typography.bodySmall)
                        item.action?.let { Text("→ $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            HorizontalDivider()
        }
    }
}
