package paywall.testtool

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import paywall.sdk.CommitParams
import paywall.sdk.PaywallEnvironment
import paywall.sdk.PaywallLanguage
import paywall.sdk.ui.compose.PaywallCardNumberField
import paywall.sdk.ui.compose.PaywallCvvField
import paywall.sdk.ui.compose.PaywallTermsCheckBox

/** "Test" tab: create, account and cards, new card, payment. */
@Composable
fun HarnessScreen(state: HarnessState, inputs: SecureInputs) {
    IntroSection()
    CreateSection(state)
    AccountSection(state)
    NewCardSection(state, inputs)
    PaymentSection(state)
}

@Composable
private fun IntroSection() {
    Section("Nasıl kullanılır") {
        listOf(
            "1. Sunucunuz Paywall'dan temp token alır (temptoken/sdk, IncludeMasterpassSession: true). Token'ı A bölümüne yapıştırın.",
            "2. PaywallSdk.create: SDK hazırlanır, hesap durumu (getAccount) kendiliğinden okunur.",
            "3. Hesap: NOT_LINKED ise link(); kart ekleme ve silme.",
            "4. Ödeme: sunucunuzun açtığı intent ID, dönüş adresleri ve ürünlerle pay. Kod istenirse kod penceresi açılır; " +
                "3D istenirse adres gösterilir. Her deneme için yeni intent gerekir.",
            "5. ready_to_commit gelince sunucunuz adımın commit değerleriyle (SessionId, MasterpassPaymentId) commit eder. " +
                "SDK'da commit yoktur.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Hint(
            "Her butonun altında sonucun anlamı ve sıradaki adım (\"Ne yapılmalı?\"), merchant'ın yazacağı kod ve SDK'nın " +
                "döndüğü sonuç görünür. Tüm çağrılar Akış, ham HTTP trafiği Ağ, adımlar ve hata kodları Rehber sekmesinde.",
        )
        Text("✔ success = true · ⚠ kod / 3D adımı · ✖ failed ya da PaywallSdkException", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun CreateSection(state: HarnessState) {
    Section("A) PaywallSdk.create") {
        Choice("Ortam (environment)", PaywallEnvironment.entries, state.environment, { it.name }) { state.environment = it }
        Choice("Dil (language)", PaywallLanguage.entries, state.language, { it.name }) { state.language = it }
        Field(
            "Temp token",
            state.tempToken,
            { state.tempToken = it.trim() },
            supportingText = "Sunucunuzun temptoken/sdk ile aldığı Body.Token",
        )
        ActionRow("PaywallSdk.create", state.create, enabled = state.tempToken.isNotBlank(), onClick = state::createSdk)
        Hint("Yeni bir temp token için create yeniden çağrılır; eski örnek ve okunan hesap bırakılır.")
    }
}

@Composable
private fun AccountSection(state: HarnessState) {
    val ready = state.sdk != null
    Section("B) Hesap ve kartlar") {
        ActionRow("sdk.masterpass.getAccount()", state.getAccount, enabled = ready, onClick = state::refreshAccount)
        state.accountState?.let { Text("Hesap durumu: ${it.wireValue}", fontWeight = FontWeight.Bold) }

        if (state.cards.isNotEmpty()) {
            Text("Kartlar (${state.cards.size}) · seçili kart kayıtlı kartla ödemede kullanılır", style = MaterialTheme.typography.titleSmall)
            state.cards.forEach { card ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    RadioButton(selected = state.selectedAlias == card.alias, onClick = { state.selectedAlias = card.alias })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.alias, fontWeight = FontWeight.Bold)
                        Text(
                            "${card.maskedNumber} · ${card.type}${if (card.isDefault) " · varsayılan" else ""}" +
                                if (card.isExpired) " · süresi dolmuş" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { state.confirmRemove(card) }, enabled = !state.removeCard.loading) {
                        Text("removeCard", color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
        }
        if (state.removeCard.outcome != null || state.removeCard.loading) ResultView(state.removeCard, title = "removeCard")

        ActionRow("sdk.masterpass.link()", state.link, enabled = ready, onClick = state::linkAccount)
        Hint(
            "link() Masterpass kodu ister. Hesap zaten bu kullanıcıya bağlıysa completed, " +
                "başka bir üyeliğe bağlıysa ACCOUNT_LINKED_TO_OTHER_USER döner.",
        )
    }
}

@Composable
private fun NewCardSection(state: HarnessState, inputs: SecureInputs) {
    Section(
        "Yeni kart",
        "addCard ve pay(PaymentSource.New) için ortak. Test aracı alanları kontrol etmez; geçersiz değerde SDK'nın " +
            "kendi kontrolü (INVALID_CARD_NUMBER, INVALID_EXPIRY_DATE...) görünür.",
    ) {
        SecureFieldFrame(
            label = "Kart numarası (PaywallCardNumberField)",
            info = "BIN: ${inputs.cardNumber.bin ?: "-"} · ${inputs.cardNumber.digitCount} hane · geçerli: ${inputs.cardNumber.isValid}",
        ) { style, cursor, decoration ->
            PaywallCardNumberField(state = inputs.cardNumber, textStyle = style, cursorBrush = cursor, decorationBox = decoration)
        }
        Field("Kart üzerindeki isim (holderName)", state.holderName, { state.holderName = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallField("Ay (expMonth)", state.expMonth, Modifier.weight(1f), KeyboardType.Number) { state.expMonth = it.take(2) }
            SmallField("Yıl (expYear)", state.expYear, Modifier.weight(1f), KeyboardType.Number) { state.expYear = it.take(4) }
        }
        SecureFieldFrame(label = "CVV (PaywallCvvField)", info = "${inputs.cvv.digitCount} hane") { style, cursor, decoration ->
            PaywallCvvField(state = inputs.cvv, textStyle = style, cursorBrush = cursor, decorationBox = decoration)
        }
        Field("Kart adı (alias)", state.cardAlias, { state.cardAlias = it }, supportingText = "addCard ve kartı kaydederek ödeme için")
        PaywallTermsCheckBox(state = inputs.terms) {
            Text("Masterpass kullanım koşullarını kabul ediyorum (kart kaydı için zorunlu)", style = MaterialTheme.typography.bodySmall)
        }
        ActionRow("sdk.masterpass.addCard", state.addCard, enabled = state.sdk != null, onClick = state::addNewCard)
        Hint("addCard banka kodu (BANK) ister. Bitince kart listesi yenilenir.")
    }
}

@Composable
private fun PaymentSection(state: HarnessState) {
    val context = LocalContext.current
    Section("C) Ödeme: sdk.masterpass.pay") {
        BackendNote()
        Field(
            "Intent ID (MasterpassIntentId)",
            state.intentId,
            { state.intentId = it.trim() },
            supportingText = "Sunucunuzun masterpass/v2/intent ile açtığı intent. Tutar, taksit ve sipariş kodu buradan gelir. " +
                "Bir intent ile bir ödeme denemesi yapılır.",
        )
        Choice("Ödeme kaynağı (source)", PaySource.entries, state.paySource, { it.title }) { state.paySource = it }
        Hint(
            when (state.paySource) {
                PaySource.SAVED -> "PaymentSource.Saved(\"${state.selectedAlias}\"): B bölümünde seçili kart. BIN ve maskeli " +
                    "numarayı SDK kart listesinden alır."
                PaySource.NEW -> "PaymentSource.New(card): Yeni kart bölümündeki kart, kaydedilmez."
                PaySource.SAVE -> "PaymentSource.New(card, CardSave(alias, terms)): Masterpass kartı ödemeyle kaydeder " +
                    "(registerAndPurchase); banka kodu istenir. Kart adı ve koşul onayı gerekir."
            },
        )
        OrderDetails(state)
        ActionRow("sdk.masterpass.pay", state.pay, enabled = state.sdk != null, onClick = state::startPayment)

        state.threeD?.let { step ->
            SubSection("redirect_3d") {
                Mono(step.url)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { state.openThreeD(context) }) { Text("step.redirect(activity)") }
                    CopyButton("Adresi kopyala", step.url)
                }
                Hint(
                    "Sonuç uygulamaya gelmez: banka ödeyiciyi dönüş adresine gönderir. Bankaya gitmeden önce aşağıdaki " +
                        "commit değerlerini sunucunuza kaydedin; sunucunuz dönüş adresinde bu değerlerle commit eder.",
                )
                CommitBox(step.commit)
            }
        }
        state.readyToCommit?.let { commit ->
            SubSection("ready_to_commit: sunucu commit etmeli") {
                Hint("Para çekilmedi. Sunucunuz bu çağrıyı yapınca çekilir:")
                CommitBox(commit)
            }
        }
    }
}

/** Order details `pay` sends to Paywall; in a real app the merchant server hands them over with the intent ID. */
@Composable
private fun OrderDetails(state: HarnessState) {
    SubSection("Sipariş bilgileri (PayParams)") {
        Hint("Gerçek uygulamada bunları sunucunuz intent ID ile birlikte verir; uygulama kendisi oluşturmaz.")
        Field("Dönüş adresi, başarılı (successUrl)", state.successUrl, { state.successUrl = it.trim() })
        Field("Dönüş adresi, başarısız (failUrl)", state.failUrl, { state.failUrl = it.trim() })
        Text("Ürünler (products)", style = MaterialTheme.typography.labelLarge)
        Hint("Her satır bir Product: productId, productName, productAmount (0'dan büyük).")
        state.products.forEachIndexed { index, product ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallField("ID", product.productId, Modifier.weight(1f)) {
                    state.updateProduct(index, product.copy(productId = it))
                }
                SmallField("Ad", product.productName, Modifier.weight(1.4f)) {
                    state.updateProduct(index, product.copy(productName = it))
                }
                SmallField("Tutar", product.productAmount, Modifier.weight(1f), KeyboardType.Decimal) {
                    state.updateProduct(index, product.copy(productAmount = it))
                }
                TextButton(onClick = { state.removeProduct(index) }, enabled = state.products.size > 1) {
                    Text("Sil", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = state::addProduct) { Text("Ürün ekle") }
            Text(
                "Toplam: ${state.productTotal.toPlainString()} · intent tutarına eşit olmalı",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text("Müşteri (customer, isteğe bağlı)", style = MaterialTheme.typography.labelLarge)
        Field("fullName", state.customerName, { state.customerName = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallField("email", state.customerEmail, Modifier.weight(1f), KeyboardType.Email) { state.customerEmail = it }
            SmallField("phone", state.customerPhone, Modifier.weight(1f), KeyboardType.Phone) { state.customerPhone = it }
        }
    }
}

/** The commit body the merchant server sends, with a copy button. */
@Composable
private fun CommitBox(commit: CommitParams) {
    SelectionContainer { Mono(CodeSamples.commit(commit)) }
    CopyButton("Commit gövdesini kopyala", CodeSamples.commitBody(commit))
}

@Composable
private fun BackendNote() {
    Text(
        "Paywall v2 servisleri (intent, ödeme başlatma ve bildirimi) yayına alınana kadar bu çağrılar Paywall " +
            "hatası (PAYWALL_ERROR, INVALID_RESPONSE...) dönebilir.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

/** Button with status badge, tool check message and the call's result. */
@Composable
private fun ActionRow(label: String, action: ActionState, enabled: Boolean, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onClick, enabled = enabled && !action.loading, modifier = Modifier.weight(1f)) {
                Text(if (action.loading) "⏳ Bekleniyor..." else label)
            }
            Badge(action)
        }
        ResultView(action, title = null)
    }
}

@Composable
private fun Badge(action: ActionState) {
    val tone = action.outcome?.tone
    val (text, color) = when {
        action.loading -> "⏳" to MaterialTheme.colorScheme.outline
        tone == Tone.SUCCESS -> "✔ success" to MaterialTheme.colorScheme.primary
        tone == Tone.ACTION -> "⚠ adım" to MaterialTheme.colorScheme.tertiary
        tone == Tone.ERROR || action.error != null -> "✖ hata" to MaterialTheme.colorScheme.error
        else -> "○" to MaterialTheme.colorScheme.outline
    }
    Text(text, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.width(96.dp))
}

@Composable
private fun ResultView(action: ActionState, title: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        title?.let { Text(if (action.loading) "$it · ⏳" else it, style = MaterialTheme.typography.titleSmall) }
        action.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        val outcome = action.outcome
        outcome?.let { GuidanceBox(it.guidance) }
        if (outcome != null || action.code != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                action.code?.let {
                    TextButton(onClick = { action.showCode = !action.showCode }) {
                        Text("${if (action.showCode) "▼" else "▶"} Merchant kodu")
                    }
                }
                outcome?.let {
                    TextButton(onClick = { action.expanded = !action.expanded }) {
                        Text("${if (action.expanded) "▼" else "▶"} Sonuç JSON")
                    }
                }
            }
            if (action.showCode) action.code?.let { SelectionContainer { Mono(it) } }
            if (action.expanded) outcome?.let { SelectionContainer { Mono(SdkJson.pretty(it.json)) } }
        }
    }
}

@Composable
private fun CopyButton(label: String, text: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = {
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
    }) { Text(label) }
}

@Composable
private fun SubSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun SmallField(
    label: String,
    value: String,
    modifier: Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
