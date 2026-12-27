package com.musaed.assistant.executor

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class SpeechUiState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val errorMessage: String? = null
)

class SpeechManager(private val context: Context) {

    private val _speechState = MutableStateFlow(SpeechUiState())
    val speechState: StateFlow<SpeechUiState> = _speechState.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    fun initTts() {
        if (textToSpeech != null) return
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val arRes = textToSpeech?.setLanguage(Locale("ar", "EG"))
                if (arRes == TextToSpeech.LANG_MISSING_DATA || arRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech?.setLanguage(Locale("ar"))
                }
                ttsReady = true
            }
        }
    }

    fun speak(text: String) {
        if (!ttsReady) initTts()
        val clean = text.replace("**", "").replace("•", "")
        textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "musaed_tts_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        textToSpeech?.stop()
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        localeTag: String,
        onFinalResult: (String) -> Unit
    ) {
        if (!isSpeechRecognitionAvailable()) {
            _speechState.value = SpeechUiState(
                isListening = false,
                errorMessage = "خدمة التعرف على الصوت مش متوفرة على الجهاز (تأكد من وجود Google Speech Services)."
            )
            return
        }

        stopSpeaking()
        destroyRecognizer()

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _speechState.value = SpeechUiState(isListening = true, partialText = "", errorMessage = null)
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                _speechState.value = _speechState.value.copy(isListening = false)
            }

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "مشكلة في تسجيل الصوت من المايك."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "محتاج إذن المايكروفون الأول."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "التعرف الصوتي محتاج إنترنت أو حزمة لغة أوفلاين من إعدادات جوجل."
                    SpeechRecognizer.ERROR_NO_MATCH -> "مسمعتش كلام واضح، جرب تقول الأمر تاني."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "المايك خلص وقت الانتظار ومفيش صوت."
                    else -> "حصل خطأ بسيط في المايك، جرب تاني."
                }
                _speechState.value = SpeechUiState(isListening = false, errorMessage = msg)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val finalText = matches?.firstOrNull()?.trim().orEmpty()
                _speechState.value = SpeechUiState(isListening = false, partialText = "", errorMessage = null)
                if (finalText.isNotEmpty()) {
                    onFinalResult(finalText)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _speechState.value = _speechState.value.copy(partialText = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        _speechState.value = SpeechUiState(isListening = true, partialText = "", errorMessage = null)
        recognizer.startListening(intent)
    }

    fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
        _speechState.value = _speechState.value.copy(isListening = false)
    }

    fun clearError() {
        _speechState.value = _speechState.value.copy(errorMessage = null)
    }

    private fun destroyRecognizer() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    fun release() {
        destroyRecognizer()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
    }
}
