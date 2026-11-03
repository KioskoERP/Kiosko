package com.naxa.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.naxa.core.R
import com.naxa.core.subscription.PaymentReferenceGenerator
import com.naxa.core.ui.localization.AppLocaleRepository
import com.naxa.core.ui.localization.LocalizedFormatters
import kotlinx.coroutines.launch

/** Payment claim UI. The caller supplies price and merchant code loaded from trusted app configuration. */
@Composable
fun SubscriptionPaymentScreen(
    appKey: String,
    termMonths: Int,
    amountXaf: Long,
    claimKind: String = "renewal",
    targetPlanId: String? = null,
    daysRemaining: Int? = null,
    merchantCode: String,
    submitting: Boolean = false,
    canSubmit: Boolean = true,
    onSubmitClaim: (provider: String, paymentReference: String, transactionReference: String, amountXaf: Long, termMonths: Int, claimKind: String, targetPlanId: String?, daysRemaining: Int?) -> Unit,
    onSubmitClaimWithOffer: ((provider: String, paymentReference: String, transactionReference: String, amountXaf: Long, termMonths: Int, claimKind: String, targetPlanId: String?, daysRemaining: Int?, offerPurpose: String, offerCode: String?) -> Unit)? = null,
) {
    require(termMonths in setOf(1, 3, 6, 12))
    require(amountXaf > 0)
    require(claimKind in setOf("renewal", "upgrade"))
    if (claimKind == "upgrade") require(!targetPlanId.isNullOrBlank() && daysRemaining != null && daysRemaining in 0..366 && termMonths == 1)
    else require(targetPlanId == null && daysRemaining == null)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val locale = AppLocaleRepository.locale(context)
    val paymentReference = remember(appKey, termMonths) { PaymentReferenceGenerator.newReference(appKey) }
    var provider by remember { mutableStateOf("om") }
    var transactionReference by remember { mutableStateOf("") }
    var offerPurpose by remember { mutableStateOf("none") }
    var offerCode by remember { mutableStateOf("") }
    val offerNeedsCode = offerPurpose == "referral" || offerPurpose == "promo"

    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.subscription_payment_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.subscription_amount_label, LocalizedFormatters.xaf(amountXaf, locale)), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.subscription_term_label, termMonths))
        Text(stringResource(R.string.subscription_merchant_code, merchantCode), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.subscription_payment_reference, paymentReference), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(paymentReference)) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.subscription_copy_reference))
        }
        Text(stringResource(R.string.subscription_provider_label), style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            RadioButton(selected = provider == "om", onClick = { provider = "om" })
            Text(stringResource(R.string.subscription_provider_om))
            RadioButton(selected = provider == "momo", onClick = { provider = "momo" })
            Text(stringResource(R.string.subscription_provider_momo))
        }
        LargeInputField(
            value = transactionReference,
            onValueChange = { transactionReference = it.trim().take(100) },
            label = stringResource(R.string.subscription_transaction_id),
        )
        Text(stringResource(R.string.subscription_offer_label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                "none" to R.string.subscription_offer_none,
                "welcome" to R.string.subscription_offer_welcome,
                "referral" to R.string.subscription_offer_referral,
                "promo" to R.string.subscription_offer_promo,
            ).forEach { (purpose, labelId) ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(selected = offerPurpose == purpose, onClick = { offerPurpose = purpose; offerCode = "" })
                    Text(stringResource(labelId))
                }
            }
        }
        if (offerNeedsCode) {
            LargeInputField(
                value = offerCode,
                onValueChange = { offerCode = it.trim().uppercase().take(32) },
                label = stringResource(R.string.subscription_offer_code),
            )
        }
        Text(stringResource(R.string.subscription_offer_server_validation), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.subscription_manual_review_notice), style = MaterialTheme.typography.bodyMedium)
        LargePrimaryButton(
            label = stringResource(R.string.subscription_i_paid),
            enabled = canSubmit && !submitting && transactionReference.isNotBlank()
                && (!offerNeedsCode || offerCode.isNotBlank())
                && (offerPurpose == "none" || onSubmitClaimWithOffer != null),
            onClick = {
                if (offerPurpose == "none") {
                    onSubmitClaim(provider, paymentReference, transactionReference, amountXaf, termMonths, claimKind, targetPlanId, daysRemaining)
                } else {
                    onSubmitClaimWithOffer?.invoke(provider, paymentReference, transactionReference, amountXaf, termMonths, claimKind, targetPlanId, daysRemaining, offerPurpose, offerCode.takeIf { offerNeedsCode })
                }
            },
        )
    }
}

@Composable
fun SubscriptionBlockedScreen(
    operationsDuringAbsence: Long,
    onOpenPayment: () -> Unit,
    onExportLocalData: () -> Unit,
) {
    require(operationsDuringAbsence >= 0)
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SemanticStatusLabel(stringResource(R.string.subscription_access_blocked), com.naxa.core.ui.theme.SemanticStatusKind.ALERT)
        Text(stringResource(R.string.subscription_account_still_available), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.subscription_absence_counter, operationsDuringAbsence), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.subscription_local_data_preserved), style = MaterialTheme.typography.bodyMedium)
        LargePrimaryButton(stringResource(R.string.subscription_open_payment), onOpenPayment)
        OutlinedButton(onClick = onExportLocalData, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.subscription_export_data))
        }
    }
}


/** Blocked-account variant with an actual local Room export and Android share sheet. */
@Composable
fun SubscriptionBlockedScreenWithLocalExport(
    operationsDuringAbsence: Long,
    database: com.naxa.core.offline.KioskoOfflineDatabase,
    onOpenPayment: () -> Unit,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var exportFailed by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SubscriptionBlockedScreen(
            operationsDuringAbsence = operationsDuringAbsence,
            onOpenPayment = onOpenPayment,
            onExportLocalData = {
                exportFailed = false
                scope.launch {
                    try {
                        val archive = com.naxa.core.offline.LocalDatabaseExport.createArchive(context, database)
                        com.naxa.core.offline.LocalDatabaseExport.share(context, archive)
                    } catch (_: Exception) {
                        exportFailed = true
                    }
                }
            },
        )
        if (exportFailed) Text(stringResource(R.string.local_export_failed), color = MaterialTheme.colorScheme.error)
    }
}
