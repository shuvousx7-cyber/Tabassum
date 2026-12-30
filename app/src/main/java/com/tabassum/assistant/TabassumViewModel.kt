// (লাইভ ভয়েস ইনপুট + TTS + চ্যাট + ছবি এডিট)
// ==========================================
package com.tabassum.assistant

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(val sender: String, val text: String)

class TabassumViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SessionStore(app)
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    var userName by mutableStateOf(store.nameBlocking())
        private set
    var dialect by mutableStateOf(Dialect.CHATTI)
        private set
    var systemPrompt by mutableStateOf(dialect.systemPrompt(userName))
        private set
    var isLiveListening by mutableStateOf(false)
        private set
    var liveVoiceEnabled by mutableStateOf(true)
        private set
    var lastIdentityPrompt by mutableStateOf("")
        private set
    var editedBitmap by mutableStateOf<Bitmap?>(null)
        private set

    val messages = mutableStateListOf<ChatMessage>()

    init {
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyTtsSettings(dialect)
            }
        }
        setupSpeechRecognizer(app)
        viewModelScope.launch {
            dialect = store.dialect()
            systemPrompt = dialect.systemPrompt(userName)
            messages.add(ChatMessage("তাবাসসুম", dialect.greeting))
        }
    }

    private fun setupSpeechRecognizer(app: Application) {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(app).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { isLiveListening = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { isLiveListening = false }
                override fun onError(error: Int) { isLiveListening = false }
                override fun onResults(results: Bundle?) {
                    isLiveListening = false
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!spoken.isNullOrBlank()) sendMessage(spoken)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    fun startLiveVoice() {
        val rec = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
        }
        isLiveListening = true
        rec.startListening(intent)
    }

    fun stopLiveVoice() {
        recognizer?.stopListening()
        isLiveListening = false
    }

    fun toggleLiveVoice(enabled: Boolean) {
        liveVoiceEnabled = enabled
        if (!enabled) {
            stopLiveVoice()
            tts?.stop()
        }
    }

    fun updateName(name: String) {
        userName = name.trim()
        systemPrompt = dialect.systemPrompt(userName)
        viewModelScope.launch { store.setName(userName) }
    }

    fun onDialectChanged(d: Dialect) {
        dialect = d
        systemPrompt = dialect.systemPrompt(userName)
        applyTtsSettings(d)
        viewModelScope.launch { store.setDialect(d) }
    }

    private fun applyTtsSettings(d: Dialect) {
        tts?.language = Locale("bn", "BD")
        tts?.setSpeechRate(d.ttsRate)
        tts?.setPitch(d.ttsPitch)
    }

    fun sendMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        messages.add(ChatMessage(userName.ifBlank { "আপনি" }, clean))

        val reply = "বুঝেছি! '$clean' নিয়ে কথা বলছি—লাইভ ভয়েস আর ছবির কালার এডিট দুটোই রেডি আছে।"
        messages.add(ChatMessage("তাবাসসুম", reply))
        if (liveVoiceEnabled) {
            tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "tabassum_live")
        }
    }

    fun applyPhotoInstruction(source: Bitmap, instruction: String, preserveFace: Boolean = true) {
        val req = PhotoEditRequest(
            instruction = instruction,
            preserveFaceIdentity = preserveFace,
            saturation = if (instruction.contains("ভাইব্রেন্ট") || instruction.contains("কালার")) 1.35f else 1.15f,
            warmth = if (instruction.contains("গোল্ডেন") || instruction.contains("ওয়ার্ম")) 1.18f else 1.04f
        )
        editedBitmap = PhotoColorEngine.applyLocalColorGrade(source, req)
        lastIdentityPrompt = req.toIdentitySafePrompt()
    }

    override fun onCleared() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }
}
