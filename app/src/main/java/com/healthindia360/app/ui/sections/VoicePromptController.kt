package com.healthindia360.app.ui.sections

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.healthindia360.app.R
import java.util.Locale

@Stable
internal class VoicePromptState(
    private val context: Context,
    private val onRequestPermission: () -> Unit,
    private val onTextCaptured: (String) -> Unit
) {
    var isListening by mutableStateOf(false)
        private set
    var livePartialText by mutableStateOf("")
        private set
    var showRationaleDialog by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set

    private var recognizer: SpeechRecognizer? = null
    private var latestTextCallback: (String) -> Unit = onTextCaptured

    fun updateTextCallback(callback: (String) -> Unit) {
        latestTextCallback = callback
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun beginHoldToSpeak(): Boolean {
        statusMessage = null
        if (!hasMicPermission()) {
            showRationaleDialog = true
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusMessage = context.getString(R.string.insights_voice_unavailable)
            return false
        }
        val activeRecognizer = ensureRecognizer()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        livePartialText = ""
        isListening = true
        return runCatching {
            activeRecognizer.startListening(intent)
            true
        }.getOrElse {
            isListening = false
            statusMessage = context.getString(R.string.insights_voice_unavailable)
            false
        }
    }

    fun finishHoldToSpeak() {
        if (!isListening) return
        val fallbackPartial = livePartialText.trim()
        runCatching { recognizer?.stopListening() }
        if (fallbackPartial.isNotEmpty()) {
            latestTextCallback(fallbackPartial)
        }
        isListening = false
    }

    fun toggleTapToSpeak(): Boolean {
        return if (isListening) {
            finishHoldToSpeak()
            false
        } else {
            beginHoldToSpeak()
        }
    }

    fun dismissRationale() {
        showRationaleDialog = false
    }

    fun confirmRationaleAndRequest() {
        showRationaleDialog = false
        onRequestPermission()
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            statusMessage = null
        } else {
            statusMessage = context.getString(R.string.insights_voice_permission_denied)
        }
    }

    fun clearStatusMessage() {
        statusMessage = null
    }

    fun release() {
        isListening = false
        livePartialText = ""
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(context).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onError(error: Int) {
                    val captured = livePartialText.trim()
                    isListening = false
                    livePartialText = ""
                    if (captured.isNotEmpty()) {
                        latestTextCallback(captured)
                    } else if (
                        error != SpeechRecognizer.ERROR_NO_MATCH &&
                        error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                        error != SpeechRecognizer.ERROR_CLIENT
                    ) {
                        statusMessage = context.getString(R.string.insights_voice_unavailable)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (text.isNotEmpty()) {
                        livePartialText = text
                    }
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    val resolved = text.ifEmpty { livePartialText.trim() }
                    isListening = false
                    livePartialText = ""
                    if (resolved.isNotEmpty()) {
                        latestTextCallback(resolved)
                    }
                }
            })
            recognizer = sr
        }
    }
}

@Composable
internal fun rememberVoicePromptState(
    onTextCaptured: (String) -> Unit
): VoicePromptState {
    val context = LocalContext.current
    val currentCallback by rememberUpdatedState(onTextCaptured)
    var stateRef: VoicePromptState? = null
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        stateRef?.onPermissionResult(granted)
    }
    val state = remember(context) {
        VoicePromptState(
            context = context,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onTextCaptured = { currentCallback(it) }
        )
    }
    stateRef = state
    state.updateTextCallback(currentCallback)

    DisposableEffect(state) {
        onDispose { state.release() }
    }
    return state
}
