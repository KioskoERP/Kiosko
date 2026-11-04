package com.naxa.core.sms

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.naxa.core.accounting.KioskoBalances
import com.naxa.core.offline.KioskoOfflineDatabaseFactory
import com.naxa.core.offline.KioskoSmsAccountingRepository
import com.naxa.core.security.KioskoAuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Consent-first setup for the Kiosko-only OrangeMoney reader and accounting opening. */
@Composable
fun KioskoSmsAccountingSetupSection(session: KioskoAuthSession) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var repository by remember(session.organizationId, session.outletId) {
        mutableStateOf<KioskoSmsAccountingRepository?>(null)
    }
    var commercialPhone by remember(session.outletId) { mutableStateOf("") }
    var accountName by remember(session.outletId) { mutableStateOf("") }
    var consentAccepted by remember(session.outletId) { mutableStateOf(false) }
    var historyImported by remember(session.outletId) { mutableStateOf(false) }
    var openingOm by remember(session.outletId) { mutableStateOf("0") }
    var openingCash by remember(session.outletId) { mutableStateOf("0") }
    var openingCommission by remember(session.outletId) { mutableStateOf("0") }
    var balances by remember(session.outletId) { mutableStateOf<KioskoBalances?>(null) }
    var importSummary by remember(session.outletId) { mutableStateOf<String?>(null) }
    var status by remember(session.outletId) { mutableStateOf<String?>(null) }
    var busy by remember(session.outletId) { mutableStateOf(false) }

    LaunchedEffect(session.organizationId, session.outletId) {
        busy = true
        runCatching {
            val store = withContext(Dispatchers.IO) {
                KioskoSmsAccountingRepository(
                    context,
                    KioskoOfflineDatabaseFactory.open(context),
                )
            }
            repository = store
            val settings = withContext(Dispatchers.IO) { store.outletSettings(session) }
            commercialPhone = settings?.commercialPhone.orEmpty()
            accountName = settings?.commercialAccountName.orEmpty()
            consentAccepted = settings?.smsConsentAtEpochMs != null && settings.smsConsentAtEpochMs > 0L
            historyImported = settings?.historyImportCompletedAtEpochMs != null
            balances = withContext(Dispatchers.IO) { store.currentBalances(session) }
        }.onFailure {
            status = "La base locale sécurisée n'est pas accessible. Aucun stockage en clair n'est utilisé."
        }
        busy = false
    }

    fun importWithGrantedPermissions() {
        val store = repository ?: return
        scope.launch {
            busy = true
            status = "Enregistrement du consentement et import des messages OrangeMoney…"
            runCatching {
                val summary = withContext(Dispatchers.IO) {
                    store.configureOutlet(
                        session = session,
                        commercialPhone = commercialPhone,
                        commercialAccountName = accountName,
                    )
                    store.importExistingMessages(session)
                }
                val updatedSettings = withContext(Dispatchers.IO) { store.outletSettings(session) }
                importSummary = "Messages lus : ${summary.scanned} ; OrangeMoney reconnus : ${summary.acceptedSender} ; doublons : ${summary.duplicates} ; à vérifier : ${summary.needsReview}."
                historyImported = updatedSettings?.historyImportCompletedAtEpochMs != null
                consentAccepted = true
                status = "Import terminé. Les messages antérieurs à la coupure resteront historiques."
            }.onFailure { failure ->
                status = failure.message ?: "L'import SMS a échoué. Les données déjà enregistrées sont conservées."
            }
            busy = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val readGranted = grants[Manifest.permission.READ_SMS] == true
        val receiveGranted = grants[Manifest.permission.RECEIVE_SMS] == true
        if (readGranted && receiveGranted) {
            importWithGrantedPermissions()
        } else {
            status = "L'accès SMS n'a pas été accordé. Kiosko ne lit aucun message ; vérifiez les autorisations Android de l'application."
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Orange Money — configuration comptable", style = MaterialTheme.typography.titleMedium)
            Text(
                "Kiosko traite uniquement les SMS dont l'expéditeur est exactement « OrangeMoney ». Le numéro et le nom du compte configurés doivent correspondre ensemble au message.",
                style = MaterialTheme.typography.bodySmall,
            )

            OutlinedTextField(
                value = commercialPhone,
                onValueChange = { commercialPhone = it },
                label = { Text("Numéro commercial Orange Money") },
                placeholder = { Text("+237 6XX XXX XXX") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                enabled = !busy && balances == null,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = accountName,
                onValueChange = { accountName = it },
                label = { Text("Nom exact du compte Orange Money") },
                singleLine = true,
                enabled = !busy && balances == null,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = consentAccepted,
                    onCheckedChange = { consentAccepted = it },
                    enabled = !busy && balances == null,
                )
                Text(
                    "J'autorise Kiosko à lire les SMS pour importer l'historique et détecter les nouveaux messages OrangeMoney.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = {
                    if (!consentAccepted) {
                        status = "Cochez le consentement avant la demande d'autorisation Android."
                    } else if (commercialPhone.filter(Char::isDigit).length < 9 || accountName.isBlank()) {
                        status = "Renseignez le numéro commercial et le nom exact du compte."
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.RECEIVE_SMS,
                            ),
                        )
                    }
                },
                enabled = !busy && repository != null && balances == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (historyImported) "Réimporter / compléter l'historique" else "Autoriser et importer l'historique")
            }

            importSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            if (historyImported && balances == null) {
                Text(
                    "Historique importé. Les trois soldes d'ouverture doivent maintenant être confirmés. L'historique ne sera jamais rejoué dans ces soldes.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = openingOm,
                    onValueChange = { if (it.isEmpty() || it.all(Char::isDigit)) openingOm = it },
                    label = { Text("Solde OM d'ouverture (XAF)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = openingCash,
                    onValueChange = { if (it.isEmpty() || it.all(Char::isDigit)) openingCash = it },
                    label = { Text("Stock cash d'ouverture (XAF)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = openingCommission,
                    onValueChange = { if (it.isEmpty() || it.all(Char::isDigit)) openingCommission = it },
                    label = { Text("Compte commission d'ouverture (XAF)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val om = openingOm.toLongOrNull()
                        val cash = openingCash.toLongOrNull()
                        val commission = openingCommission.toLongOrNull()
                        if (om == null || cash == null || commission == null) {
                            status = "Saisissez les trois soldes d'ouverture en XAF entiers."
                        } else {
                            scope.launch {
                                busy = true
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        repository?.activateAccounting(
                                            session = session,
                                            startedAtEpochMs = System.currentTimeMillis(),
                                            openingOmXaf = om,
                                            openingCashXaf = cash,
                                            openingCommissionXaf = commission,
                                        )
                                    }
                                    balances = withContext(Dispatchers.IO) {
                                        repository?.currentBalances(session)
                                    }
                                    status = "Comptabilité activée. Les nouveaux messages confirmés peuvent maintenant produire des écritures."
                                }.onFailure {
                                    status = it.message ?: "L'ouverture comptable a échoué."
                                }
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && openingOm.isNotBlank() && openingCash.isNotBlank() && openingCommission.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Confirmer les soldes et démarrer la comptabilité")
                }
            }

            balances?.let { current ->
                Text("Comptabilité active", style = MaterialTheme.typography.titleSmall)
                Text("Solde OM : ${current.omXaf} XAF")
                Text("Stock cash : ${current.cashXaf} XAF")
                Text("Compte commission : ${current.commissionXaf} XAF")
            }

            if (busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Les autorisations READ_SMS et RECEIVE_SMS peuvent être bloquées par Android si l'installateur n'a pas autorisé ces permissions restreintes. Aucun SMS brut n'est envoyé au serveur.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
