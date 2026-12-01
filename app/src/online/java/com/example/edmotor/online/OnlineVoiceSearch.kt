package com.example.edmotor.online

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.edmotor.ui.components.EdMotorBottomSheet

private const val NO_VOICE_RESULT = "No se reconoció una búsqueda. Puedes volver a dictarla o escribirla."
private const val NO_MIC_PERMISSION = "Permite usar el micrófono para dictar una búsqueda. También puedes escribir el repuesto."
private const val VOICE_UNAVAILABLE =
    "La búsqueda por voz no está disponible en este dispositivo. Puedes escribir el repuesto."
private const val VOICE_INTERRUPTED = "El dictado se interrumpió. Inténtalo de nuevo o escribe el repuesto."

@Stable
internal class OnlineVoiceSearchState(
    queryState: MutableState<String>,
    errorState: MutableState<String?>,
    pendingResultState: MutableState<String?>,
    waitingPermissionState: MutableState<Boolean>,
    waitingSystemState: MutableState<Boolean>,
    private val nativeRecognizer: OnlineVoiceRecognizer
) {
    var query by queryState
        private set
    var error by errorState
        private set
    private var pendingResult by pendingResultState
    private var waitingPermission by waitingPermissionState
    private var waitingSystem by waitingSystemState
    var isListening by mutableStateOf(false)
        private set
    var isStopping by mutableStateOf(false)
        private set
    private val level = mutableFloatStateOf(0f)
    val inputLevel: State<Float> = level
    val isDictating: Boolean
        get() = isListening || waitingPermission || waitingSystem || pendingResult != null

    private var catalogAvailable = false
    private var attempt = 0
    private var askPermission: () -> Unit = {}
    private var openSystemRecognizer: () -> Unit = {}

    fun connectLaunchers(requestPermission: () -> Unit, launchSystemRecognition: () -> Unit) {
        askPermission = requestPermission
        openSystemRecognizer = launchSystemRecognition
    }

    fun setCatalogAvailable(available: Boolean) {
        catalogAvailable = available
        if (!available) {
            cancelInlineRecognition()
        } else {
            pendingResult?.let {
                query = it
                pendingResult = null
            }
        }
    }

    fun editQuery(value: String) {
        cancelInlineRecognition()
        query = value
    }

    fun dismissError() {
        error = null
    }

    fun toggleRecognition() {
        if (isListening) {
            if (!isStopping) {
                isStopping = true
                level.floatValue = 0f
                nativeRecognizer.stop()
            }
            return
        }
        if (!catalogAvailable || isDictating) return
        error = null
        when {
            !nativeRecognizer.isAvailable -> launchSystemRecognizer()
            nativeRecognizer.hasPermission -> startInlineRecognition()
            else -> {
                waitingPermission = true
                try {
                    askPermission()
                } catch (_: SecurityException) {
                    waitingPermission = false
                    error = NO_MIC_PERMISSION
                }
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (!waitingPermission) return
        waitingPermission = false
        if (!catalogAvailable) return
        if (granted) startInlineRecognition()
        else error = NO_MIC_PERMISSION
    }

    fun onSystemResult(resultCode: Int, words: List<String>?) {
        if (!waitingSystem) return
        waitingSystem = false
        when (resultCode) {
            Activity.RESULT_OK -> {
                val text = words.firstVoiceQuery()
                when {
                    text == null -> error = NO_VOICE_RESULT
                    catalogAvailable -> query = text
                    else -> pendingResult = text
                }
            }
            Activity.RESULT_CANCELED -> Unit
            RecognizerIntent.RESULT_NO_MATCH -> error = NO_VOICE_RESULT
            else -> error = VOICE_INTERRUPTED
        }
    }

    fun cancelInlineRecognition() {
        if (!isListening) return
        attempt++
        clearInlineFeedback()
        nativeRecognizer.cancel()
    }

    private fun clearInlineFeedback() {
        isListening = false
        isStopping = false
        level.floatValue = 0f
    }

    private fun launchSystemRecognizer() {
        if (!catalogAvailable) return
        waitingSystem = true
        try {
            openSystemRecognizer()
        } catch (_: ActivityNotFoundException) {
            waitingSystem = false
            error = VOICE_UNAVAILABLE
        } catch (_: SecurityException) {
            waitingSystem = false
            error = NO_MIC_PERMISSION
        }
    }

    private fun startInlineRecognition() {
        val current = ++attempt
        var receivedPartial = false
        isStopping = false
        level.floatValue = 0f
        isListening = true

        val started = nativeRecognizer.start(
            onPartial = { text ->
                if (attempt == current && isListening && catalogAvailable && text.isNotBlank()) {
                    receivedPartial = true
                    query = text.trim()
                }
            },
            onResult = { text ->
                if (attempt == current && isListening) {
                    clearInlineFeedback()
                    if (catalogAvailable) {
                        if (!text.isNullOrBlank()) query = text.trim()
                        else if (!receivedPartial) error = NO_VOICE_RESULT
                    }
                }
            },
            onError = { code ->
                if (attempt == current && isListening) {
                    clearInlineFeedback()
                    if (catalogAvailable && !receivedPartial) handleRecognitionError(code)
                }
            },
            onLevel = { value ->
                if (attempt == current && isListening && !isStopping && catalogAvailable && value.isFinite()) {
                    level.floatValue = value.coerceIn(0f, 1f)
                }
            }
        )
        if (!started && attempt == current && isListening) {
            clearInlineFeedback()
            launchSystemRecognizer()
        }
    }

    private fun handleRecognitionError(code: Int) {
        when (code) {
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> launchSystemRecognizer()
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> error = NO_VOICE_RESULT
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> error = NO_MIC_PERMISSION
            else -> error = VOICE_INTERRUPTED
        }
    }
}

@Composable
internal fun rememberOnlineVoiceSearch(
    catalogAvailable: Boolean = true,
    nativeRecognizer: OnlineVoiceRecognizer? = null
): OnlineVoiceSearchState {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val transport = nativeRecognizer ?: remember(context) { AndroidOnlineVoiceRecognizer(context) }
    val scope = rememberCoroutineScope()
    val recognizer = remember(transport, scope) { ContinuingOnlineVoiceRecognizer(transport, scope) }
    val query = rememberSaveable { mutableStateOf("") }
    val error = rememberSaveable { mutableStateOf<String?>(null) }
    val pendingResult = rememberSaveable { mutableStateOf<String?>(null) }
    val waitingPermission = rememberSaveable { mutableStateOf(false) }
    val waitingSystem = rememberSaveable { mutableStateOf(false) }
    val state = remember(recognizer, query, error, pendingResult, waitingPermission, waitingSystem) {
        OnlineVoiceSearchState(query, error, pendingResult, waitingPermission, waitingSystem, recognizer)
    }
    val systemLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        state.onSystemResult(it.resultCode, it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS))
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        state.onPermissionResult(it)
    }
    SideEffect {
        state.connectLaunchers(
            requestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            launchSystemRecognition = { systemLauncher.launch(voiceRecognitionIntent(partialResults = false)) }
        )
        state.setCatalogAvailable(catalogAvailable)
    }
    DisposableEffect(state, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) state.cancelInlineRecognition()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.cancelInlineRecognition()
        }
    }
    return state
}

@Composable
internal fun OnlineVoiceSearchField(voiceSearch: OnlineVoiceSearchState) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = voiceSearch.query,
        onValueChange = voiceSearch::editQuery,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Buscar repuestos") },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            val listening = voiceSearch.isListening && !voiceSearch.isStopping
            IconButton(
                onClick = {
                    focus.clearFocus()
                    voiceSearch.toggleRecognition()
                },
                enabled = !voiceSearch.isStopping
            ) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    if (listening) {
                        OnlineVoiceMicWaves(voiceSearch.inputLevel, Modifier.matchParentSize())
                    }
                    Icon(
                        Icons.Outlined.Mic,
                        contentDescription = when {
                            voiceSearch.isStopping -> "Finalizando dictado"
                            listening -> "Detener dictado"
                            else -> "Buscar por voz"
                        },
                        tint = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        singleLine = true
    )
}

@Composable
internal fun OnlineVoiceSearchDialogs(voiceSearch: OnlineVoiceSearchState) {
    voiceSearch.error?.let { message ->
        EdMotorBottomSheet(
            onDismissRequest = voiceSearch::dismissError,
            title = { Text("Búsqueda por voz") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = voiceSearch::dismissError) { Text("Entendido") } }
        )
    }
}
