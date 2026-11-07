package com.naxa.core.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.naxa.core.R
import com.naxa.core.offline.KioskoOfflineBootstrap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class KioskoAuthStep {
    LOGIN,
    CHANGE_PASSWORD,
    SELECT_OUTLET,
    SET_LOCAL_PIN,
    UNLOCK,
    READY,
}

/** The shared Kiosko entry gate. It contains no "stay connected" option. */
@Composable
fun KioskoAuthenticationGate(
    appCode: String,
    appTitle: String,
    supabaseUrl: String,
    publishableKey: String,
    content: @Composable (KioskoAuthSession) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val client = remember(supabaseUrl, publishableKey, appCode) {
        KioskoManagedAuthClient(supabaseUrl, publishableKey, appCode)
    }
    val sessionVault = remember(context) { KioskoAuthSessionVault(context) }
    val lockPolicy = remember(context) { KioskoSessionLockPolicy(context) }

    var savedSession by remember { mutableStateOf(sessionVault.load()) }
    var activeSession by remember { mutableStateOf<KioskoAuthSession?>(null) }
    var pendingLogin by remember { mutableStateOf<KioskoManagedLoginResult?>(null) }
    var pendingPhone by remember { mutableStateOf("") }
    var selectedOutlet by remember { mutableStateOf<KioskoOutletOption?>(null) }
    var step by remember {
        mutableStateOf(
            if (savedSession != null && LocalUnlockPinVault(context, savedSession!!.userId).hasPin()) {
                KioskoAuthStep.UNLOCK
            } else {
                KioskoAuthStep.LOGIN
            },
        )
    }

    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var unlockPin by remember { mutableStateOf("") }
    var errorId by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var currentTime by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    val scope = rememberCoroutineScope()

    fun showError(id: Int) {
        errorId = id
    }

    fun makeSession(login: KioskoManagedLoginResult, outlet: KioskoOutletOption): KioskoAuthSession =
        KioskoAuthSession(
            userId = login.userId,
            phoneE164 = pendingPhone,
            accessToken = login.accessToken,
            refreshToken = login.refreshToken,
            expiresAtEpochSeconds = login.expiresAtEpochSeconds,
            appCode = appCode,
            organizationId = outlet.organizationId,
            organizationName = outlet.organizationName,
            outletId = outlet.outletId,
            outletCode = outlet.outletCode,
            outletName = outlet.outletName,
            roleCode = outlet.roleCode,
            smsImportSinceEpochMs = outlet.smsImportSinceEpochMs,
        )

    fun openAuthorizedSession(session: KioskoAuthSession) {
        scope.launch {
            busy = true
            errorId = null
            try {
                // A device may return after another phone has synchronized more SMS.
                // Refresh this outlet-level cursor on each foreground unlock; network
                // failures are non-fatal so the offline-first session remains available.
                val resumedSession = withContext(Dispatchers.IO) {
                    val currentWatermark = runCatching {
                        client.refreshSmsImportWatermark(
                            context = context,
                            accessToken = session.accessToken,
                            organizationId = session.organizationId,
                            outletId = session.outletId,
                        )
                    }.getOrNull()
                    if (currentWatermark == null) session else session.copy(
                        smsImportSinceEpochMs = maxOf(session.smsImportSinceEpochMs, currentWatermark),
                    )
                }
                sessionVault.save(resumedSession)
                val tokenProvider = KioskoRefreshingAccessTokenProvider(context, client)
                val database = withContext(Dispatchers.IO) {
                    KioskoOfflineBootstrap.install(
                        context = context,
                        supabaseUrl = supabaseUrl,
                        publishableKey = publishableKey,
                        tokenProvider = tokenProvider,
                    )
                }
                if (resumedSession.appCode == "kiosko") {
                    // Pull immutable outlet records already synchronized by the other phone.
                    // Failure is non-fatal: the user can still work offline and retry on the
                    // next foreground session.
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val repository = com.naxa.core.offline.KioskoSmsAccountingRepository(context, database)
                            val recovery = com.naxa.core.offline.KioskoSmsRecoveryClient(
                                supabaseUrl = supabaseUrl,
                                publishableKey = publishableKey,
                                deviceId = com.naxa.core.offline.DeviceIdentity.get(context),
                                tokenProvider = tokenProvider,
                            )
                            recovery.recoverAll(resumedSession, repository)
                        }
                    }
                }
                savedSession = resumedSession
                activeSession = resumedSession
                lockPolicy.recordUserActivity()
                step = KioskoAuthStep.READY
            } catch (_: Exception) {
                showError(R.string.kiosko_auth_local_data_unavailable)
                activeSession = null
                savedSession = sessionVault.load()
                step = KioskoAuthStep.UNLOCK
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(step, activeSession?.userId) {
        if (step == KioskoAuthStep.READY) {
            while (true) {
                delay(1_000L)
                currentTime = SystemClock.elapsedRealtime()
                val timeout = lockPolicy.timeoutMinutes()
                val lastActivity = lockPolicy.lastUserActivityAt()
                val clockValid = lockPolicy.hasValidActivityClock(currentTime)
                val shouldLock = timeout > 0 &&
                    (!clockValid || currentTime - lastActivity >= timeout * 60_000L)
                if (shouldLock) {
                    savedSession = sessionVault.load()
                    activeSession = null
                    unlockPin = ""
                    errorId = null
                    step = KioskoAuthStep.UNLOCK
                    break
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, step) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP &&
                step == KioskoAuthStep.READY &&
                lockPolicy.lockOnAppExit()
            ) {
                savedSession = sessionVault.load()
                activeSession = null
                unlockPin = ""
                step = KioskoAuthStep.UNLOCK
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(step) {
                if (step == KioskoAuthStep.READY) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed && !it.previousPressed }) {
                                lockPolicy.recordUserActivity()
                            }
                        }
                    }
                }
            },
    ) {
        when (step) {
            KioskoAuthStep.LOGIN -> AuthCard(
                title = stringResource(R.string.kiosko_auth_login_title),
                description = stringResource(R.string.kiosko_auth_login_description),
                errorId = errorId,
                busy = busy,
            ) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_phone)) },
                    placeholder = { Text("+2376XXXXXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && phone.isNotBlank() && password.length >= 6,
                    onClick = {
                        scope.launch {
                            busy = true
                            errorId = null
                            try {
                                val result = withContext(Dispatchers.IO) { client.login(phone, password) }
                                pendingLogin = result
                                pendingPhone = phone.trim()
                                password = ""
                                if (result.mustChangePassword) {
                                    step = KioskoAuthStep.CHANGE_PASSWORD
                                } else {
                                    step = KioskoAuthStep.SELECT_OUTLET
                                }
                            } catch (failure: KioskoAuthException) {
                                showError(
                                    if (failure.errorCode == "INVALID_CREDENTIALS") {
                                        R.string.kiosko_auth_invalid_credentials
                                    } else {
                                        R.string.kiosko_auth_login_failed
                                    },
                                )
                            } catch (_: Exception) {
                                showError(R.string.kiosko_auth_login_failed)
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.kiosko_auth_sign_in))
                }
            }

            KioskoAuthStep.CHANGE_PASSWORD -> AuthCard(
                title = stringResource(R.string.kiosko_auth_change_password_title),
                description = stringResource(R.string.kiosko_auth_change_password_description),
                errorId = errorId,
                busy = busy,
            ) {
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_new_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_confirm_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && newPassword.length >= 6 && confirmPassword.length >= 6,
                    onClick = {
                        if (newPassword != confirmPassword) {
                            showError(R.string.kiosko_auth_password_mismatch)
                        } else {
                            val current = pendingLogin
                            if (current == null) {
                                step = KioskoAuthStep.LOGIN
                                return@Button
                            }
                            scope.launch {
                                busy = true
                                errorId = null
                                try {
                                    withContext(Dispatchers.IO) {
                                        client.completeFirstPasswordChange(current.accessToken, newPassword)
                                    }
                                    // Re-authenticate with the newly selected password to get a fresh session
                                    // and the authorized outlet list after the server-side password gate opens.
                                    val result = withContext(Dispatchers.IO) { client.login(pendingPhone, newPassword) }
                                    if (result.mustChangePassword) {
                                        showError(R.string.kiosko_auth_password_gate_not_cleared)
                                    } else {
                                        pendingLogin = result
                                        newPassword = ""
                                        confirmPassword = ""
                                        step = KioskoAuthStep.SELECT_OUTLET
                                    }
                                } catch (_: Exception) {
                                    showError(R.string.kiosko_auth_password_change_failed)
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.kiosko_auth_change_password))
                }
            }

            KioskoAuthStep.SELECT_OUTLET -> {
                val login = pendingLogin
                AuthCard(
                    title = stringResource(R.string.kiosko_auth_select_outlet_title),
                    description = stringResource(R.string.kiosko_auth_select_outlet_description),
                    errorId = errorId,
                    busy = busy,
                ) {
                    if (login == null || login.outlets.isEmpty()) {
                        Text(stringResource(R.string.kiosko_auth_no_outlets))
                        TextButton(onClick = { step = KioskoAuthStep.LOGIN; pendingLogin = null }) {
                            Text(stringResource(R.string.kiosko_auth_back_to_login))
                        }
                    } else {
                        login.outlets.forEach { outlet ->
                            Card(
                                onClick = { selectedOutlet = outlet; errorId = null },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectedOutlet?.outletId == outlet.outletId) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Text(outlet.outletName, style = MaterialTheme.typography.titleMedium)
                                    Text(outlet.organizationName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        stringResource(R.string.kiosko_auth_role, outlet.roleCode),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        Button(
                            enabled = !busy && selectedOutlet != null,
                            onClick = {
                                val chosen = selectedOutlet ?: return@Button
                                scope.launch {
                                    busy = true
                                    errorId = null
                                    try {
                                        val resumeSmsSinceEpochMs = withContext(Dispatchers.IO) {
                                            client.registerCurrentDevice(context, login.accessToken, chosen)
                                        }
                                        val registeredOutlet = chosen.copy(
                                            smsImportSinceEpochMs = resumeSmsSinceEpochMs,
                                        )
                                        selectedOutlet = registeredOutlet
                                        if (LocalUnlockPinVault(context, login.userId).hasPin()) {
                                            openAuthorizedSession(makeSession(login, registeredOutlet))
                                        } else {
                                            step = KioskoAuthStep.SET_LOCAL_PIN
                                        }
                                    } catch (_: KioskoAuthException) {
                                        showError(R.string.kiosko_auth_device_registration_failed)
                                    } catch (_: Exception) {
                                        showError(R.string.kiosko_auth_device_registration_failed)
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.kiosko_auth_continue))
                        }
                    }
                }
            }

            KioskoAuthStep.SET_LOCAL_PIN -> AuthCard(
                title = stringResource(R.string.kiosko_auth_set_pin_title),
                description = stringResource(R.string.kiosko_auth_set_pin_description),
                errorId = errorId,
                busy = busy,
            ) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_pin)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) confirmPin = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_confirm_pin)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && pin.length == 4 && confirmPin.length == 4,
                    onClick = {
                        if (pin != confirmPin) {
                            showError(R.string.kiosko_auth_pin_mismatch)
                        } else {
                            val login = pendingLogin
                            val outlet = selectedOutlet
                            if (login == null || outlet == null) {
                                step = KioskoAuthStep.LOGIN
                                return@Button
                            }
                            try {
                                LocalUnlockPinVault(context, login.userId).setPin(pin.toCharArray())
                                val session = makeSession(login, outlet)
                                pin = ""
                                confirmPin = ""
                                openAuthorizedSession(session)
                            } catch (_: Exception) {
                                showError(R.string.kiosko_auth_pin_setup_failed)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.kiosko_auth_save_pin))
                }
            }

            KioskoAuthStep.UNLOCK -> AuthCard(
                title = stringResource(R.string.kiosko_auth_unlock_title),
                description = stringResource(
                    R.string.kiosko_auth_unlock_description,
                    savedSession?.outletName.orEmpty(),
                ),
                errorId = errorId,
                busy = busy,
            ) {
                OutlinedTextField(
                    value = unlockPin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) unlockPin = it; errorId = null },
                    label = { Text(stringResource(R.string.kiosko_auth_pin)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && unlockPin.length == 4 && savedSession != null,
                    onClick = {
                        val target = savedSession ?: sessionVault.load()
                        if (target == null) {
                            step = KioskoAuthStep.LOGIN
                            return@Button
                        }
                        val accepted = LocalUnlockPinVault(context, target.userId).verifyPin(unlockPin.toCharArray())
                        unlockPin = ""
                        if (accepted) {
                            openAuthorizedSession(target)
                        } else {
                            showError(R.string.kiosko_auth_pin_invalid)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.kiosko_auth_unlock))
                }
                TextButton(onClick = {
                    sessionVault.clear()
                    savedSession = null
                    activeSession = null
                    pendingLogin = null
                    selectedOutlet = null
                    step = KioskoAuthStep.LOGIN
                }) {
                    Text(stringResource(R.string.kiosko_auth_use_another_account))
                }
            }

            KioskoAuthStep.READY -> {
                val session = activeSession ?: savedSession
                if (session == null) {
                    step = KioskoAuthStep.LOGIN
                } else {
                    val timeoutMinutes = lockPolicy.timeoutMinutes()
                    val activityClockValid = lockPolicy.hasValidActivityClock(currentTime)
                    val remainingMillis = if (timeoutMinutes <= 0 || !activityClockValid) 0L else
                        (timeoutMinutes * 60_000L - (currentTime - lockPolicy.lastUserActivityAt())).coerceAtLeast(0L)
                    Column(Modifier.fillMaxSize()) {
                        if (timeoutMinutes > 0 && remainingMillis in 1..120_000L) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.kiosko_auth_lock_warning))
                                    TextButton(onClick = { lockPolicy.recordUserActivity() }) {
                                        Text(stringResource(R.string.kiosko_auth_continue))
                                    }
                                }
                            }
                        }
                        content(session)
                    }
                }
            }
        }

        if (busy) {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun AuthCard(
    title: String,
    description: String,
    errorId: Int?,
    busy: Boolean,
    form: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (errorId != null) {
                    Text(stringResource(errorId), color = MaterialTheme.colorScheme.error)
                }
                form()
            }
        }
        if (busy) {
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator()
        }
    }
}
