package com.capstone.smartsubscriptiontracker.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.capstone.smartsubscriptiontracker.AppIcons
import kotlinx.coroutines.launch
import android.os.Build

private enum class VoicePhase { LISTENING, PROCESSING, MIC_ERROR, PARSE_ERROR }

/**
 * Full-screen "Speak now" overlay: dimmed background, animated frequency bars and the
 * live transcript. Speech is captured by Android's SpeechRecognizer; [parse] (the Gemini
 * call) turns the final transcript into VoiceItems and [onParsed] receives them.
 */
@Composable
fun VoiceCaptureOverlay(
    title: String,
    hint: String,
    parse: suspend (String) -> List<VoiceItem>,
    onParsed: (List<VoiceItem>) -> Unit,
    onDismiss: () -> Unit,
    fallbackLabel: String,
    onFallback: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(VoicePhase.LISTENING) }
    var heard by remember { mutableStateOf("") }
    var deviceUnsupported by remember { mutableStateOf(false) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }

    val parseCall = rememberUpdatedState(parse)
    val parsedCallback = rememberUpdatedState(onParsed)

    val recognizer = remember {
        runCatching {
            // On-device recognizer is Android 12+; older devices use the standard one.
            if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()
    }
    fun runParse(text: String) {
        heard = text
        phase = VoicePhase.PROCESSING
        scope.launch {
            try {
                val items = parseCall.value(text)
                if (items.isEmpty()) phase = VoicePhase.MIC_ERROR else parsedCallback.value(items)
            } catch (e: Exception) {
                Log.e("VoiceCapture", "Parsing failed", e)
                phase = VoicePhase.PARSE_ERROR
            }
        }
    }

    fun startListening() {
        val r = recognizer
        if (r == null) {
            deviceUnsupported = true
            phase = VoicePhase.MIC_ERROR
            return
        }
        heard = ""
        phase = VoicePhase.LISTENING
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { r.startListening(intent) }
            .onFailure { deviceUnsupported = true; phase = VoicePhase.MIC_ERROR }
    }

    val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.lastOrNull()?.let { if (it.isNotBlank()) heard = it }
        }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.lastOrNull().orEmpty()
            when {
                text.isNotBlank() -> runParse(text)
                heard.isNotBlank() -> runParse(heard)   // partial is better than nothing
                phase == VoicePhase.LISTENING -> phase = VoicePhase.MIC_ERROR
            }
        }
        override fun onError(error: Int) {
            when {
                heard.isNotBlank() -> runParse(heard)
                phase == VoicePhase.LISTENING -> phase = VoicePhase.MIC_ERROR
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
    LaunchedEffect(recognizer) { recognizer?.setRecognitionListener(listener) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
        if (granted) startListening() else phase = VoicePhase.MIC_ERROR
    }

    LaunchedEffect(Unit) {
        when {
            recognizer == null -> {
                deviceUnsupported = true
                phase = VoicePhase.MIC_ERROR
            }
            !hasMicPermission -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
            else -> startListening()
        }
    }

    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }

    BackHandler { onDismiss() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .background(MaterialTheme.colorScheme.background, RoundedCornerShape(28.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {} // swallow taps so the scrim doesn't dismiss the dialog
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))

                when (phase) {
                    VoicePhase.LISTENING -> {
                        VoiceBars()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = heard.ifBlank { "Listening\u2026 speak now" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (heard.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 3
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                    VoicePhase.PROCESSING -> {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Understanding\u2026",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                    VoicePhase.MIC_ERROR -> ErrorBlock(
                        message = if (deviceUnsupported) "Voice input isn't available on this device."
                        else "Didn't catch that. Try speaking again, or $fallbackLabel.",
                        retryEnabled = !deviceUnsupported,
                        onRetry = { startListening() },
                        onFallback = onFallback
                    )
                    VoicePhase.PARSE_ERROR -> ErrorBlock(
                        message = "Something went wrong while understanding that. Try again, or $fallbackLabel.",
                        retryEnabled = true,
                        onRetry = { startListening() },
                        onFallback = onFallback
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBlock(
    message: String,
    retryEnabled: Boolean,
    onRetry: () -> Unit,
    onFallback: () -> Unit
) {
    Icon(
        AppIcons.Mic, null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(36.dp)
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface
    )
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = onFallback,
            shape = RoundedCornerShape(25.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) { Text("Close") }
        Button(
            onClick = onRetry,
            enabled = retryEnabled,
            shape = RoundedCornerShape(25.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) { Text("Try again", fontWeight = FontWeight.SemiBold) }
    }
    Spacer(Modifier.height(8.dp))
}

/** Five bars pulsing at staggered speeds — the "app is listening" animation. */
@Composable
private fun VoiceBars() {
    val color = MaterialTheme.colorScheme.primary
    val durations = remember { listOf(620, 760, 540, 880, 700) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        durations.forEachIndexed { index, duration ->
            val transition = rememberInfiniteTransition(label = "bar$index")
            val scale by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(duration, delayMillis = index * 110, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "barScale$index"
            )
            Box(
                Modifier
                    .width(6.dp)
                    .height(10.dp + 26.dp * scale)
                    .background(color, RoundedCornerShape(3.dp))
            )
        }
    }
}