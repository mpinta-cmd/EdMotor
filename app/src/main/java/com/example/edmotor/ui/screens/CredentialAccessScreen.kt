package com.example.edmotor.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.edmotor.session.DemoOwnerProfile
import com.example.edmotor.session.LocalCredentialValidation
import com.example.edmotor.ui.components.EdMotorMark
import com.example.edmotor.ui.components.isEdMotorWideWindow

private enum class CredentialMode {
    SIGN_IN,
    REGISTER_CLIENT,
    SETUP_OWNER,
    // Older Android saved-state bundles can still contain this enum value.
    REGISTER_ONLINE_OWNER
}

@Composable
fun CredentialAccessScreen(
    isSubmitting: Boolean,
    message: String?,
    isError: Boolean,
    canRetry: Boolean,
    ownerConfigured: Boolean?,
    isPrivateMode: Boolean,
    onSignIn: (username: String, password: String) -> Unit,
    onRegisterClient: (username: String, displayName: String, password: String) -> Unit,
    onSetupOwner: (username: String, password: String) -> Unit,
    onClearMessage: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isOnlineMode: Boolean = false,
    initiallyRegisterClient: Boolean = false,
    accessReason: String? = null,
    handleSystemBack: Boolean = true,
    onDismiss: (() -> Unit)? = null
) {
    var requestedMode by rememberSaveable(initiallyRegisterClient) {
        mutableStateOf(if (initiallyRegisterClient) CredentialMode.REGISTER_CLIENT else CredentialMode.SIGN_IN)
    }
    var displayName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val canSetupOwner = ownerConfigured == false
    val mode = if (requestedMode == CredentialMode.REGISTER_ONLINE_OWNER ||
        (requestedMode == CredentialMode.SETUP_OWNER && !canSetupOwner)
    ) {
        CredentialMode.SIGN_IN
    } else requestedMode
    val usesFixedOwnerUsername = mode == CredentialMode.SETUP_OWNER && !isPrivateMode
    val cleanUsername = if (usesFixedOwnerUsername) DemoOwnerProfile.USERNAME else username.trim()
    val cleanName = displayName.trim()
    val canEdit = ownerConfigured != null && !isSubmitting
    val canSubmit = canEdit && cleanUsername.isNotEmpty() && passwordInput.isNotEmpty() &&
        (mode != CredentialMode.REGISTER_CLIENT || cleanName.isNotEmpty())

    LaunchedEffect(mode) { scrollState.scrollTo(0) }

    fun clearFeedback() {
        validationMessage = null
        if (!canRetry) onClearMessage()
    }

    fun selectMode(nextMode: CredentialMode) {
        focusManager.clearFocus()
        clearFeedback()
        passwordInput = ""
        requestedMode = nextMode
    }

    fun submit() {
        if (!canSubmit) return
        validationMessage = when (mode) {
            CredentialMode.SIGN_IN, CredentialMode.REGISTER_ONLINE_OWNER ->
                LocalCredentialValidation.loginError(cleanUsername, passwordInput)
            CredentialMode.REGISTER_CLIENT ->
                LocalCredentialValidation.registrationError(cleanUsername, cleanName, passwordInput)
            CredentialMode.SETUP_OWNER -> LocalCredentialValidation.ownerError(cleanUsername, passwordInput)
        }
        if (validationMessage != null) return

        focusManager.clearFocus()
        val submittedPassword = passwordInput
        passwordInput = ""
        when (mode) {
            CredentialMode.SIGN_IN, CredentialMode.REGISTER_ONLINE_OWNER -> onSignIn(cleanUsername, submittedPassword)
            CredentialMode.REGISTER_CLIENT -> onRegisterClient(cleanUsername, cleanName, submittedPassword)
            CredentialMode.SETUP_OWNER -> onSetupOwner(cleanUsername, submittedPassword)
        }
    }

    BackHandler(enabled = handleSystemBack && (mode != CredentialMode.SIGN_IN || onDismiss != null)) {
        if (mode == CredentialMode.SIGN_IN) {
            if (!isSubmitting) onDismiss?.invoke()
        } else if (canEdit) {
            selectMode(CredentialMode.SIGN_IN)
        }
    }

    CredentialAccessLayout(modifier, scrollState, isOnlineMode) {
        Surface(
            modifier = Modifier.widthIn(max = 448.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    when (mode) {
                        CredentialMode.SIGN_IN, CredentialMode.REGISTER_ONLINE_OWNER -> "Accede a tu cuenta"
                        CredentialMode.REGISTER_CLIENT -> "Crear cuenta de cliente"
                        CredentialMode.SETUP_OWNER -> "Configura la cuenta del dueño"
                    },
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall
                )
                val explanation = when {
                    !accessReason.isNullOrBlank() -> accessReason
                    isOnlineMode -> null
                    mode == CredentialMode.SETUP_OWNER ->
                        "La cuenta de EdMotor permite administrar el inventario, los pedidos y el mantenimiento."
                    !isPrivateMode && mode == CredentialMode.REGISTER_CLIENT ->
                        "Tus datos de acceso se guardan en este dispositivo. Las citas en línea usan un identificador generado."
                    else -> "Las cuentas se guardan en este dispositivo."
                }
                if (explanation != null) {
                    Text(
                        explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val status = validationMessage ?: message
                if (!status.isNullOrBlank()) {
                    val colors = MaterialTheme.colorScheme
                    val failed = isError || validationMessage != null
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = if (failed) colors.errorContainer else colors.surfaceContainer,
                        contentColor = if (failed) colors.onErrorContainer else colors.onSurface
                    ) {
                        Text(
                            status,
                            modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                if (canRetry) {
                    TextButton(onClick = onRetry, enabled = !isSubmitting) { Text("Reintentar") }
                }
                if (mode == CredentialMode.REGISTER_CLIENT) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = {
                            displayName = it
                            clearFeedback()
                        },
                        label = { Text("Nombre para mostrar") },
                        supportingText = { Text("Entre 2 y 50 caracteres.") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = canEdit,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                    )
                }
                OutlinedTextField(
                    value = if (usesFixedOwnerUsername) DemoOwnerProfile.DISPLAY_NAME else username,
                    onValueChange = {
                        username = it
                        clearFeedback()
                    },
                    label = { Text("Nombre de usuario") },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    supportingText = if (mode != CredentialMode.SIGN_IN && !usesFixedOwnerUsername) {
                        { Text("Usa de 3 a 20 minúsculas, números o guiones bajos.") }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canEdit,
                    shape = MaterialTheme.shapes.medium,
                    readOnly = usesFixedOwnerUsername,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                )
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        clearFeedback()
                    },
                    label = { Text("Contraseña") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    supportingText = if (mode != CredentialMode.SIGN_IN) {
                        { Text("Usa al menos 8 caracteres.") }
                    } else null,
                    modifier = Modifier.fillMaxWidth().semantics { password() },
                    enabled = canEdit,
                    shape = MaterialTheme.shapes.medium,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                Button(
                    onClick = ::submit,
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 10.dp).size(18.dp),
                            strokeWidth = 2.dp
                        )
                    }
                    Text(
                        when (mode) {
                            CredentialMode.SIGN_IN, CredentialMode.REGISTER_ONLINE_OWNER ->
                                if (isSubmitting) "Iniciando sesión…" else "Iniciar sesión"
                            CredentialMode.REGISTER_CLIENT -> if (isSubmitting) "Creando cuenta…" else "Crear cuenta"
                            CredentialMode.SETUP_OWNER -> if (isSubmitting) "Guardando cuenta…" else "Crear cuenta del dueño"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
                if (mode == CredentialMode.SIGN_IN) {
                    TextButton(
                        onClick = { selectMode(CredentialMode.REGISTER_CLIENT) },
                        enabled = canEdit,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Crear cuenta de cliente") }
                    if (canSetupOwner) {
                        TextButton(
                            onClick = { selectMode(CredentialMode.SETUP_OWNER) },
                            enabled = canEdit,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Configurar cuenta del dueño") }
                    }
                } else {
                    TextButton(
                        onClick = { selectMode(CredentialMode.SIGN_IN) },
                        enabled = canEdit,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (isOnlineMode) "Ya tengo cuenta" else "Volver al inicio de sesión") }
                }
                if (onDismiss != null) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Volver a EdMotor") }
                }
            }
        }
    }
}

@Composable
private fun CredentialAccessLayout(
    modifier: Modifier,
    scrollState: ScrollState,
    isOnlineMode: Boolean,
    form: @Composable () -> Unit
) {
    val wide = isEdMotorWideWindow()
    val brandName = if (isOnlineMode) "EdMotor Automotriz" else "EdMotor Tecnológica"
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center
        ) {
            if (wide) {
                Row(
                    modifier = Modifier.widthIn(max = 820.dp).fillMaxSize()
                        .verticalScroll(scrollState).padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(0.34f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EdMotorMark(size = 52.dp)
                        Text(brandName, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                    }
                    Box(Modifier.weight(0.66f)) { form() }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    Row(
                        Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EdMotorMark(size = 44.dp)
                        Text(
                            brandName,
                            modifier = Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    form()
                }
            }
        }
    }
}
