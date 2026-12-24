package com.rushikesh.eva.assistant

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.rushikesh.eva.audio.TtsAudioPlayer
import com.rushikesh.eva.config.DefaultPersona
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.data.ChatDbHelper
import com.rushikesh.eva.data.ChatMessage
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EvaApiClient
import com.rushikesh.eva.ui.EvaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun AssistantOverlayUi(
    screenshot: Bitmap?,
    screenshotB64: String?,
    screenText: String,
    screenUrl: String,
    onDismiss: () -> Unit,
    onOpenFullApp: (Persona) -> Unit,
    onStartLiveCallWithScreen: (Persona, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { SettingsStore(context) }
    val db = remember { ChatDbHelper(context) }
    val playingId by TtsAudioPlayer.playingId.collectAsState()

    var persona by remember { mutableStateOf(DefaultPersona) }
    var attachScreen by remember(screenshotB64, screenText) { mutableStateOf(true) }
    var autoSpeak by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("") }
    var replyImageUrl by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }

    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    LaunchedEffect(Unit) {
        autoSpeak = settingsStore.current().autoSpeakOverlay
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer?.destroy() }
        }
    }

    fun speakReply(textToSpeak: String, activePersona: Persona) {
        if (textToSpeak.isBlank()) return
        scope.launch {
            val s = settingsStore.current()
            val res = EvaApiClient.fetchTts(s.cleanWorkerUrl(), textToSpeak, activePersona, s.voiceFor(activePersona))
            res.onSuccess { bytes -> TtsAudioPlayer.play(context, "overlay_reply", bytes) }
        }
    }

    fun submitQuery(customPrompt: String? = null) {
        val q = (customPrompt ?: prompt).trim()
        if (q.isEmpty() || loading) return
        prompt = ""
        errorText = null
        loading = true
        TtsAudioPlayer.stop()

        val activePersona = persona
        val includeImg = attachScreen && !screenshotB64.isNullOrBlank()
        val combinedScreenInfo = buildString {
            if (attachScreen) {
                if (screenUrl.isNotBlank()) append("Active URL: $screenUrl\n")
                if (screenText.isNotBlank()) append("Screen text:\n${screenText.take(2800)}")
            }
        }.trim()

        val fullPrompt = if (combinedScreenInfo.isNotBlank()) {
            "$q\n\n[Active Phone Screen Context]\n$combinedScreenInfo"
        } else q

        scope.launch {
            val s = settingsStore.current()
            val hist = withContext(Dispatchers.IO) { db.getMessages(activePersona, 12) }
            val resp = EvaApiClient.sendChat(
                baseUrl = s.cleanWorkerUrl(),
                persona = activePersona,
                message = fullPrompt,
                history = hist,
                imageB64 = if (includeImg) screenshotB64 else null,
                mime = "image/jpeg",
                mode = "chat"
            )
            loading = false
            if (resp.ok) {
                replyText = resp.reply
                replyImageUrl = resp.imageUrl
                withContext(Dispatchers.IO) {
                    db.insertMessage(ChatMessage(persona = activePersona.id, role = "user", text = q))
                    db.insertMessage(
                        ChatMessage(
                            persona = activePersona.id,
                            role = "assistant",
                            text = resp.reply,
                            imageUrl = resp.imageUrl
                        )
                    )
                }
                if (autoSpeak) speakReply(resp.reply, activePersona)
            } else {
                errorText = resp.error ?: "Unable to reach Eva server"
            }
        }
    }

    fun startDictation() {
        val sr = recognizer ?: return
        if (listening) {
            runCatching { sr.stopListening() }
            listening = false
            return
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) { listening = false }
            override fun onResults(results: Bundle?) {
                listening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    prompt = spoken
                    submitQuery(spoken)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!part.isNullOrBlank()) prompt = part
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { sr.startListening(intent) }.onFailure { listening = false }
    }

    EvaTheme(persona = persona) {
        val accentBrush = Brush.horizontalGradient(
            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x77000000))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.68f)
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(accentBrush))

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Persona.entries.forEach { p ->
                                FilterChip(
                                    selected = persona == p,
                                    onClick = { persona = p },
                                    label = { Text(p.displayName, fontWeight = FontWeight.SemiBold) },
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                onStartLiveCallWithScreen(persona, screenshotB64.takeIf { attachScreen })
                            }) {
                                Icon(Icons.Rounded.Call, "Live Call", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onOpenFullApp(persona) }) {
                                Icon(Icons.Rounded.OpenInNew, "Open App")
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Rounded.Close, "Close")
                            }
                        }

                        if (screenshot != null || screenText.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { attachScreen = !attachScreen }
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (screenshot != null) {
                                        Image(
                                            bitmap = screenshot.asImageBitmap(),
                                            contentDescription = "Captured screen",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = if (attachScreen) "Screen attached (tap to detach)" else "Screen detached (tap to attach)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (attachScreen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (screenUrl.isNotBlank()) {
                                            Text(
                                                text = screenUrl.take(50),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    FilterChip(
                                        selected = autoSpeak,
                                        onClick = { autoSpeak = !autoSpeak },
                                        label = { Text("Speak") }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Summarize screen", "Explain this", "Draft a reply").forEach { chip ->
                                AssistChip(
                                    onClick = { submitQuery(chip) },
                                    label = { Text(chip) }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            when {
                                loading -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text("${persona.displayName} is analyzing...")
                                }
                                !errorText.isNullOrBlank() -> Text(
                                    text = errorText!!,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(8.dp)
                                )
                                replyText.isNotBlank() || replyImageUrl != null -> Column {
                                    if (replyImageUrl != null) {
                                        AsyncImage(
                                            model = replyImageUrl,
                                            contentDescription = "Generated image",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp)
                                                .clip(RoundedCornerShape(14.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    Text(replyText, style = MaterialTheme.typography.bodyLarge)
                                    Row(Modifier.padding(top = 6.dp)) {
                                        val isPlaying = playingId == "overlay_reply"
                                        AssistChip(
                                            onClick = {
                                                if (isPlaying) TtsAudioPlayer.stop() else speakReply(replyText, persona)
                                            },
                                            label = { Text(if (isPlaying) "Stop" else "Listen") },
                                            leadingIcon = {
                                                Icon(
                                                    if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                                    null,
                                                    Modifier.size(16.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                                else -> Text(
                                    text = "Ask ${persona.displayName} anything about your screen or tap the Call icon for Live Voice.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = prompt,
                                onValueChange = { prompt = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Ask ${persona.displayName}...") },
                                maxLines = 3,
                                shape = RoundedCornerShape(22.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            if (recognizer != null) {
                                IconButton(
                                    onClick = { startDictation() },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Icon(Icons.Rounded.Mic, "Dictate", tint = Color.White)
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            IconButton(
                                onClick = { submitQuery() },
                                enabled = !loading && prompt.isNotBlank(),
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = Color.Black)
                            }
                        }
                    }
                }
            }
        }
    }
}
