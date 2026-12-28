package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.LanguagePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Telugu + English + Mixed continuous speech recognition and TextToSpeech playback engine.
 * Works on Standard mode and Offline fallback mode with instant interruption support.
 */
class SpeechConversationEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var continuousActive = false
    private var preferOffline = false
    private var currentLanguage = LanguagePreference.AUTO_MIXED

    private var onFinalUtterance: ((String) -> Unit)? = null
    private var onPartialUtterance: ((String) -> Unit)? = null
    private var onBargeInDetected: (() -> Unit)? = null
    private var onErrorText: ((String) -> Unit)? = null

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    init {
        mainHandler.post {
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            if (continuousActive) {
                                scheduleRestart(180L)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            if (continuousActive) {
                                scheduleRestart(250L)
                            }
                        }
                    })
                }
            }
        }
    }

    fun startContinuousListening(
        language: LanguagePreference,
        preferOfflineEngine: Boolean,
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onBargeIn: () -> Unit,
        onError: (String) -> Unit
    ) {
        currentLanguage = language
        preferOffline = preferOfflineEngine
        onPartialUtterance = onPartial
        onFinalUtterance = onResult
        onBargeInDetected = onBargeIn
        onErrorText = onError
        continuousActive = true
        mainHandler.post { beginListenCycle() }
    }

    private fun beginListenCycle() {
        if (!continuousActive) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _isListening.value = false
            onErrorText?.invoke("Speech recognition service unavailable on this device.")
            return
        }
        runCatching {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }

                    override fun onBeginningOfSpeech() {
                        if (_isSpeaking.value) {
                            stopSpeaking()
                            onBargeInDetected?.invoke()
                        }
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _rmsLevel.value = norm
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                if (continuousActive) scheduleRestart(260L)
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                                if (continuousActive) scheduleRestart(500L)
                            }
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                continuousActive = false
                                onErrorText?.invoke("Microphone permission required.")
                            }
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                                if (preferOffline) {
                                    onErrorText?.invoke("Offline Telugu/English language pack not installed on device.")
                                    preferOffline = false
                                }
                                if (continuousActive) scheduleRestart(400L)
                            }
                            else -> {
                                if (continuousActive) scheduleRestart(450L)
                            }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().trim()
                        _partialText.value = ""
                        if (text.isNotBlank()) {
                            onFinalUtterance?.invoke(text)
                        } else if (continuousActive) {
                            scheduleRestart(250L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().trim()
                        if (p.isNotBlank()) {
                            _partialText.value = p
                            onPartialUtterance?.invoke(p)
                            if (OfflineCommandRouter.isStopCommand(p)) {
                                onFinalUtterance?.invoke(p)
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguage.localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, currentLanguage.localeTag)
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            speechRecognizer?.startListening(intent)
        }.onFailure {
            _isListening.value = false
            onErrorText?.invoke("Could not start microphone listener.")
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (continuousActive && !_isSpeaking.value) {
                beginListenCycle()
            }
        }, delayMs)
    }

    fun resumeListeningIfActive(delayMs: Long = 220L) {
        if (continuousActive && !_isSpeaking.value && !_isListening.value) {
            scheduleRestart(delayMs)
        }
    }

    fun speak(text: String, languagePreference: LanguagePreference = currentLanguage) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            resumeListeningIfActive(160L)
            return
        }
        mainHandler.post {
            if (!ttsReady || tts == null) {
                _isSpeaking.value = false
                if (continuousActive) scheduleRestart(200L)
                return@post
            }
            val localeTag = when {
                languagePreference == LanguagePreference.TELUGU -> "te-IN"
                languagePreference == LanguagePreference.ENGLISH -> "en-IN"
                else -> OfflineCommandRouter.detectLocaleTag(clean)
            }
            tts?.language = Locale.forLanguageTag(localeTag)
            tts?.setSpeechRate(1.06f)
            mainHandler.removeCallbacksAndMessages(null)
            _isSpeaking.value = true
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            _isSpeaking.value = false
        }
    }

    fun stopListening() {
        continuousActive = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            runCatching {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
        }
    }

    fun release() {
        stopListening()
        stopSpeaking()
        mainHandler.post {
            runCatching { tts?.shutdown() }
            tts = null
        }
    }
}
