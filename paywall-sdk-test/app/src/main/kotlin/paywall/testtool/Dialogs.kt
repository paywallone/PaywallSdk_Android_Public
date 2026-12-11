package paywall.testtool

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import paywall.sdk.MasterpassCard
import paywall.sdk.OtpError
import paywall.sdk.OtpKind
import paywall.sdk.ui.compose.PaywallOtpField
import paywall.sdk.ui.compose.PaywallRtaField

/** The code screen of an `OtpRequired` step. Shows the step's fields as they come from the SDK. */
@Composable
fun OtpDialog(state: HarnessState, prompt: OtpPrompt, inputs: SecureInputs) {
    val step = prompt.step
    val busy = prompt.action.loading
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Kod adımı · ${step.kind.wireValue}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when (step.kind) {
                        OtpKind.BANK -> "Bankanın telefonunuza gönderdiği kodu girin."
                        OtpKind.MASTERPASS -> "Masterpass'in telefonunuza gönderdiği kodu girin."
                        OtpKind.RTA -> "RTA doğrulama kodunu girin."
                        OtpKind.CVV -> "Kartın güvenlik kodu isteniyor (Android'de desteklenmez)."
                    },
                )
                step.lastError?.let { error ->
                    Text(
                        when (error) {
                            OtpError.INVALID_CODE -> "INVALID_CODE: Kod yanlış. Yeniden girin."
                            OtpError.CODE_LOCKED -> "CODE_LOCKED: Kod kapandı. Yeni kod isteyin."
                            OtpError.TOO_SOON -> "TOO_SOON: Yeni kod için biraz bekleyin; elinizdeki kod geçerli."
                            OtpError.LIMIT_REACHED -> "LIMIT_REACHED: Yeniden gönderme hakkı bitti; elinizdeki kod geçerli."
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    "canResend: ${step.canResend} · remainingResends: ${step.remainingResends}",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (step.kind == OtpKind.RTA) {
                    SecureFieldFrame("RTA kodu (PaywallRtaField)", "${inputs.rta.digitCount} hane") { style, cursor, decoration ->
                        PaywallRtaField(state = inputs.rta, textStyle = style, cursorBrush = cursor, decorationBox = decoration)
                    }
                } else {
                    SecureFieldFrame("Kod (PaywallOtpField)", "${inputs.otp.digitCount} hane") { style, cursor, decoration ->
                        PaywallOtpField(state = inputs.otp, textStyle = style, cursorBrush = cursor, decorationBox = decoration)
                    }
                }
                Text(
                    "Eksik kod da gönderilebilir: SDK onu Masterpass'e göndermeden INVALID_CODE ile döner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = state::submitCode, enabled = !busy) { Text(if (busy) "Gönderiliyor..." else "step.submit(code)") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = state::resendCode, enabled = !busy && step.canResend) { Text("step.resend()") }
                TextButton(onClick = state::cancelCode, enabled = !busy) { Text("Kapat") }
            }
        },
    )
}

/** "↻ Yenile": start over, keeping or clearing the saved fields. */
@Composable
fun RefreshDialog(onRefresh: (clearSavedFields: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Uygulamayı yenile") },
        text = {
            Text(
                "SDK örneği, hesap, kartlar, kod / 3D adımları, Akış ve Ağ kayıtları sıfırlanır. " +
                    "Girdiğin alanlar (temp token, intent ID, kart sahibi...) kalır.\n\n" +
                    "Kart numarası ve CVV güvenlik gereği hiç kaydedilmez. Koşul onay kutusu Masterpass tarafından " +
                    "programla kaldırılamaz.",
            )
        },
        confirmButton = {
            Button(onClick = { onRefresh(false) }) { Text("Yenile") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onRefresh(true) }) { Text("Alanları da sil") }
                TextButton(onClick = onDismiss) { Text("Vazgeç") }
            }
        },
    )
}

@Composable
fun RemoveCardDialog(state: HarnessState, card: MasterpassCard) {
    AlertDialog(
        onDismissRequest = { state.cardToRemove = null },
        title = { Text("Kart silinsin mi?") },
        text = { Text("${card.alias} (${card.maskedNumber}) Masterpass hesabından silinecek.") },
        confirmButton = {
            Button(onClick = state::removeSelectedCard) { Text("sdk.masterpass.removeCard") }
        },
        dismissButton = {
            TextButton(onClick = { state.cardToRemove = null }) { Text("Vazgeç") }
        },
    )
}
