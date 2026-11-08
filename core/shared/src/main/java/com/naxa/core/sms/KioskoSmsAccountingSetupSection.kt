package com.naxa.core.sms

import android.content.Context
import android.content.Intent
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
import com.naxa.core.accounting.KioskoSmsTransactionEntity
import com.naxa.core.exports.AndroidPdfExportWriter
import com.naxa.core.exports.ExportStamp
import com.naxa.core.offline.KioskoOfflineDatabaseFactory
import com.naxa.core.offline.KioskoSmsAccountingRepository
import com.naxa.core.security.KioskoAuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Consent-first SMS intake setup and initial OrangeMoney accounting opening. */
@Composable
fun KioskoSmsAccountingSetupSection(session: KioskoAuthSession) {
    val uiContext = LocalContext.current
    val context = uiContext.applicationContext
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
    var openingMtnFloat by remember(session.outletId) { mutableStateOf("0") }
    var accountBalances by remember(session.outletId) { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var balances by remember(session.outletId) { mutableStateOf<KioskoBalances?>(null) }
    var importSummary by remember(session.outletId) { mutableStateOf<String?>(null) }
    var clientPhoneSearch by remember(session.outletId) { mutableStateOf("") }
    var searchResults by remember(session.outletId) { mutableStateOf<List<KioskoSmsTransactionEntity>>(emptyList()) }
    var reviewQueue by remember(session.outletId) { mutableStateOf<List<KioskoSmsTransactionEntity>>(emptyList()) }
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
            accountBalances = withContext(Dispatchers.IO) { store.currentAccountBalances(session) }
            reviewQueue = withContext(Dispatchers.IO) { store.reviewQueue(session) }
        }.onFailure {
            status = "La base locale sécurisée n'est pas accessible. Aucun stockage en clair n'est utilisé."
        }
        busy = false
    }

    fun importWithGrantedPermissions() {
        val store = repository ?: return
        scope.launch {
            busy = true
            status = "Enregistrement du consentement et import des SMS candidats des services…"
            runCatching {
                val summary = withContext(Dispatchers.IO) {
                    store.configureOutlet(
                        session = session,
                        commercialPhone = commercialPhone,
                        commercialAccountName = accountName,
                        consentedAtEpochMs = System.currentTimeMillis(),
                    )
                    store.importExistingMessages(session)
                }
                val updatedSettings = withContext(Dispatchers.IO) { store.outletSettings(session) }
                reviewQueue = withContext(Dispatchers.IO) { store.reviewQueue(session) }
                importSummary = "Messages lus : ${summary.scanned} ; Candidats de services : ${summary.acceptedCandidates} ; doublons : ${summary.duplicates} ; à vérifier : ${summary.needsReview}."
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
            if (balances != null) {
                scope.launch {
                    busy = true
                    runCatching {
                        val summary = withContext(Dispatchers.IO) {
                            val store = requireNotNull(repository)
                            store.regrantSmsConsent(session)
                            if (session.roleCode.trim().lowercase(Locale.ROOT) in setOf(
                                    "owner", "mother_account", "org_admin", "manager",
                                )
                            ) store.importExistingMessages(session) else null
                        }
                        reviewQueue = withContext(Dispatchers.IO) {
                            repository?.reviewQueue(session).orEmpty()
                        }
                        consentAccepted = true
                        importSummary = summary?.let {
                            "Rattrapage après réactivation : ${it.scanned} lus, ${it.stored} enregistrés, ${it.duplicates} doublons."
                        }
                        status = if (summary != null) {
                            "Consentement réactivé et import complémentaire terminé."
                        } else {
                            "Consentement réactivé. Les nouveaux SMS seront reçus ; un responsable devra importer les messages manqués."
                        }
                    }.onFailure {
                        status = it.message ?: "Le consentement n'a pas pu être réactivé."
                    }
                    busy = false
                }
            } else {
                importWithGrantedPermissions()
            }
        } else {
            consentAccepted = false
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        repository?.revokeSmsConsent(session)
                    }
                }
            }
            status = "L'accès SMS n'a pas été accordé. La réception est désactivée jusqu'à une nouvelle autorisation."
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
            Text("Point de vente — configuration SMS et comptabilité initiale", style = MaterialTheme.typography.titleMedium)
            Text(
                "Kiosko filtre les SMS candidats à partir du catalogue de services. Les expéditeurs officiellement confirmés sont exactement « OrangeMoney » et « MobileMoney ». Les autres formats détectés restent à vérifier et ne modifient aucun solde automatiquement. Les champs ci-dessous configurent l'identité OrangeMoney; les identités propres aux autres services restent à configurer avant leur comptabilisation.",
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
                    onCheckedChange = { accepted ->
                        consentAccepted = accepted
                        if (!accepted) {
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        repository?.revokeSmsConsent(session)
                                    }
                                }.onSuccess {
                                    status = "Consentement SMS révoqué. La réception en arrière-plan est désactivée."
                                }.onFailure {
                                    status = it.message ?: "La révocation du consentement n'a pas pu être enregistrée."
                                }
                            }
                        } else {
                            status = "Le consentement sera réactivé après confirmation des permissions Android."
                        }
                    },
                    enabled = !busy && repository != null,
                )
                Text(
                    "J'autorise Kiosko à lire les SMS pour importer l'historique et détecter les messages candidats des services pris en charge. Cette autorisation ne permet pas d'envoyer le contenu à une IA ou à un fournisseur externe.",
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
                enabled = !busy && repository != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        balances != null && consentAccepted -> "Importer les SMS manquants"
                        balances != null -> "Réactiver les SMS et importer les messages manquants"
                        session.smsImportSinceEpochMs > 0L && consentAccepted -> "Importer les SMS manquants depuis la dernière synchronisation"
                        session.smsImportSinceEpochMs > 0L -> "Autoriser et importer les SMS manquants"
                        historyImported -> "Importer les SMS manquants / compléter l'historique"
                        else -> "Autoriser et importer l'historique"
                    },
                )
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
                OutlinedTextField(
                    value = openingMtnFloat,
                    onValueChange = { if (it.isEmpty() || it.all(Char::isDigit)) openingMtnFloat = it },
                    label = { Text("Float MTN Mobile Money d'ouverture (XAF)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Ce solde doit être celui du compte marchand du Point de vente. Le nouveau solde d'un client dans un SMS MTN n'est jamais utilisé comme float du Point de vente.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = {
                        val om = openingOm.toLongOrNull()
                        val cash = openingCash.toLongOrNull()
                        val commission = openingCommission.toLongOrNull()
                        val mtnFloat = openingMtnFloat.toLongOrNull()
                        if (om == null || cash == null || commission == null || mtnFloat == null) {
                            status = "Saisissez les soldes d'ouverture en XAF entiers."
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
                                    reviewQueue = withContext(Dispatchers.IO) {
                                        repository?.reviewQueue(session).orEmpty()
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
                Text("Float MTN MoMo : " + (accountBalances["FLOAT_MTN_MOBILE_MONEY"]?.let { "$it XAF" } ?: "Non initialisé"))
                Text("Rechercher une transaction par numéro client", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = clientPhoneSearch,
                    onValueChange = { clientPhoneSearch = it },
                    label = { Text("Numéro du client") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            runCatching {
                                searchResults = withContext(Dispatchers.IO) {
                                    repository?.searchByClientPhone(session, clientPhoneSearch).orEmpty()
                                }
                                status = if (searchResults.isEmpty()) {
                                    "Aucune transaction ne correspond à ce numéro."
                                } else {
                                    "${searchResults.size} transaction(s) trouvée(s)."
                                }
                            }.onFailure {
                                status = it.message ?: "La recherche de transaction a échoué."
                            }
                            busy = false
                        }
                    },
                    enabled = !busy && clientPhoneSearch.filter(Char::isDigit).length >= 8,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Rechercher")
                }
                searchResults.forEach { transaction ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "${transaction.operationLabel ?: "Transaction"} — ${transaction.amountXaf ?: 0L} XAF",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "${transaction.emitterPhone.orEmpty()} → ${transaction.beneficiaryPhone.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text("ID : ${transaction.transactionId.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                            Text("Statut : ${transaction.recordStatus}", style = MaterialTheme.typography.bodySmall)
                            if (transaction.isHistorical) {
                                Text("Historique — hors période comptable", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(
                                onClick = {
                                    runCatching {
                                        shareKioskoTransactionReceipt(uiContext, session, transaction)
                                    }.onFailure {
                                        status = it.message ?: "Le reçu ne peut pas être préparé."
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Imprimer / partager le reçu")
                            }
                        }
                    }
                }
            }

            Text("File de revue — opérations non comptabilisées", style = MaterialTheme.typography.titleSmall)
            Text(
                if (reviewQueue.isEmpty()) {
                    "Aucune opération en attente de vérification."
                } else {
                    "${reviewQueue.size} élément(s) dans les 100 derniers éléments à vérifier. Aucun de ces éléments ne modifie les soldes tant qu'il n'est pas confirmé et classifié."
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (reviewQueue.isNotEmpty()) {
                val reviewDateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE)
                    .withZone(ZoneId.of("Africa/Douala"))
                reviewQueue.forEach { transaction ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "${transaction.operationLabel ?: "Opération à identifier"} — ${transaction.amountXaf?.let { "$it XAF" } ?: "montant à vérifier"}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Date : ${reviewDateFormatter.format(Instant.ofEpochMilli(transaction.transactionAtEpochMs))} · Service : ${transaction.providerCode}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Émetteur : ${transaction.emitterPhone.orEmpty()} · Bénéficiaire : ${transaction.beneficiaryPhone.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "ID transaction : ${transaction.transactionId ?: "absent"} · Statut : ${transaction.recordStatus}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            transaction.issueCode?.let { Text("Motif : $it", style = MaterialTheme.typography.bodySmall) }
                            if (transaction.isDuplicate) {
                                Text("DOUBLON — fraude potentielle, exclu des soldes", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        runCatching {
                            reviewQueue = withContext(Dispatchers.IO) {
                                repository?.reviewQueue(session).orEmpty()
                            }
                            status = "File de revue actualisée."
                        }.onFailure {
                            status = it.message ?: "Impossible d'actualiser la file de revue."
                        }
                        busy = false
                    }
                },
                enabled = !busy && repository != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Actualiser la file de revue")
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

private fun shareKioskoTransactionReceipt(
    context: Context,
    session: KioskoAuthSession,
    transaction: KioskoSmsTransactionEntity,
) {
    val dateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE)
        .withZone(ZoneId.of("Africa/Douala"))
    val lines = buildList {
        add("Point de vente : ${session.outletName}")
        add("Date : ${dateFormatter.format(Instant.ofEpochMilli(transaction.transactionAtEpochMs))}")
        add("Type : ${transaction.operationLabel ?: "À vérifier"}")
        add("Émetteur : ${transaction.emitterPhone.orEmpty()} ${transaction.emitterName.orEmpty()}")
        add("Récepteur : ${transaction.beneficiaryPhone.orEmpty()} ${transaction.beneficiaryName.orEmpty()}")
        add("Montant : ${transaction.amountXaf ?: 0L} XAF")
        transaction.balanceAfterXaf?.let { add("Nouveau solde après opération : $it XAF") }
        add("Identifiant : ${transaction.transactionId.orEmpty()}")
        add("Statut : ${transaction.recordStatus}")
        transaction.clientFeeXaf?.let { add("Frais client (information seulement, hors comptabilité) : $it XAF") }
        transaction.commissionXaf?.let { add("Commission explicitement fournie : $it XAF") }
        if (transaction.isHistorical) add("Historique - hors période comptable")
        if (transaction.isDuplicate) add("DOUBLON - FRAUDE À EXAMINER - EXCLU DES SOLDES")
        add("Ce reçu restitue les informations locales de la transaction. Il ne modifie aucun solde.")
    }
    val uri = AndroidPdfExportWriter.create(
        context = context,
        fileName = "kiosko-receipt-${transaction.id.take(8)}.pdf",
        title = "Reçu Orange Money",
        lines = lines,
        stamp = ExportStamp(session.outletName, Instant.now(), ZoneId.of("Africa/Douala")),
    )
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Reçu Orange Money - ${transaction.transactionId.orEmpty()}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Imprimer ou partager le reçu"))
}
