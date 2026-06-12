package com.example.zoya

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.zoya.api.Content
import com.example.zoya.api.FunctionCall
import com.example.zoya.api.GenerateContentRequest
import com.example.zoya.api.GenerationConfig
import com.example.zoya.api.Part
import com.example.zoya.api.PropertySchema
import com.example.zoya.api.RetrofitClient
import com.example.zoya.api.Tool
import com.example.zoya.api.FunctionDeclaration
import com.example.zoya.api.FunctionParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class ZoyaState {
    DISCONNECTED,  // Dormant state, mic button glowing dark
    CONNECTING,    // Handshaking, communicating with Gemini or parsing
    LISTENING,     // Listening to mic (waveform bouncing with RMSdB)
    SPEAKING,      // Speaking response (waveform glowing/spinning)
}

sealed class ZoyaAction {
    data class OpenWebsite(val url: String) : ZoyaAction()
    data class ShowToast(val message: String) : ZoyaAction()
}

class ZoyaVoiceViewModel(application: Application) : AndroidViewModel(application), TextToSpeech.OnInitListener {

    private val context = application.applicationContext

    // State Variables
    private val _uiState = MutableStateFlow(ZoyaState.DISCONNECTED)
    val uiState: StateFlow<ZoyaState> = _uiState.asStateFlow()

    private val _userSpeechText = MutableStateFlow("")
    val userSpeechText: StateFlow<String> = _userSpeechText.asStateFlow()

    private val _zoyaResponseText = MutableStateFlow("")
    val zoyaResponseText: StateFlow<String> = _zoyaResponseText.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0.0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val _isContinuousMode = MutableStateFlow(true)
    val isContinuousMode: StateFlow<Boolean> = _isContinuousMode.asStateFlow()

    private val _actionTrigger = MutableSharedFlow<ZoyaAction>()
    val actionTrigger: SharedFlow<ZoyaAction> = _actionTrigger.asSharedFlow()

    // Engines
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsInitialized = false

    // Conversation cache
    private val conversationHistory = mutableListOf<Content>()

    // Coroutine Jobs
    private var speechPulseJob: Job? = null
    private var apiCallJob: Job? = null

    init {
        initializeTts()
        initializeSpeechRecognizer()
    }

    private fun initializeTts() {
        textToSpeech = TextToSpeech(context, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("ZoyaVoiceViewModel", "TTS language not supported.")
            } else {
                isTtsInitialized = true
                configureTtsVoice()
            }
        } else {
            Log.e("ZoyaVoiceViewModel", "TTS Initialization failed.")
        }
    }

    private fun configureTtsVoice() {
        textToSpeech?.apply {
            // Sassy, young female speed and pitch adjustments
            setPitch(1.30f)
            setSpeechRate(1.10f)

            // Try to find a modern, higher quality English female voice on-device
            val voices = voices
            if (!voices.isNullOrEmpty()) {
                val femaleVoice = voices.find { voice ->
                    val nameLower = voice.name.lowercase()
                    voice.locale.language == "en" && 
                    (nameLower.contains("female") || nameLower.contains("girl") || nameLower.contains("f-") || nameLower.contains("network"))
                }
                if (femaleVoice != null) {
                    voice = femaleVoice
                }
            }

            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _uiState.value = ZoyaState.SPEAKING
                    startVoiceOscillation()
                }

                override fun onDone(utteranceId: String?) {
                    stopVoiceOscillation()
                    onZoyaFinishedSpeaking()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    stopVoiceOscillation()
                    onZoyaFinishedSpeaking()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    stopVoiceOscillation()
                    onZoyaFinishedSpeaking()
                }
            })
        }
    }

    private fun initializeSpeechRecognizer() {
        viewModelScope.launch(Dispatchers.Main) {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _actionTrigger.emit(ZoyaAction.ShowToast("Speech recognition is not available!"))
                return@launch
            }
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _uiState.value = ZoyaState.LISTENING
                        _userSpeechText.value = ""
                        _micAmplitude.value = 0.01f
                    }

                    override fun onBeginningOfSpeech() {
                        _uiState.value = ZoyaState.LISTENING
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        // Normalize sound feedback (typical range -2dB to 10dB)
                        val normalized = ((rmsdB + 2.0f) / 12.0f).coerceIn(0.01f, 1.0f)
                        _micAmplitude.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _uiState.value = ZoyaState.CONNECTING
                        _micAmplitude.value = 0.0f
                    }

                    override fun onError(error: Int) {
                        Log.w("ZoyaVoiceViewModel", "Speech recognition error code: $error")
                        val errMsg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "I didn't hear anything, handsome."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Did you fall asleep?"
                            SpeechRecognizer.ERROR_AUDIO -> "Audio record error."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network connection issue."
                            else -> "Mic issue (code $error)"
                        }
                        handleSpeechFailure(errMsg)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spokenText = matches?.firstOrNull() ?: ""
                        if (spokenText.isNotBlank()) {
                            _userSpeechText.value = spokenText
                            processUserVoiceInput(spokenText)
                        } else {
                            handleSpeechFailure("Cat got your tongue, darling?")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull() ?: ""
                        if (text.isNotBlank()) {
                            _userSpeechText.value = text
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
    }

    private fun handleSpeechFailure(reason: String) {
        viewModelScope.launch {
            _userSpeechText.value = "..."
            _zoyaResponseText.value = reason
            _uiState.value = ZoyaState.SPEAKING
            speakOut(reason)
        }
    }

    fun toggleContinuousMode() {
        _isContinuousMode.value = !_isContinuousMode.value
    }

    fun handleMainButtonClick() {
        when (_uiState.value) {
            ZoyaState.DISCONNECTED -> {
                startListeningFlow()
            }
            ZoyaState.SPEAKING -> {
                // Interruption! Cut her off immediately and listen.
                textToSpeech?.stop()
                apiCallJob?.cancel()
                stopVoiceOscillation()
                _zoyaResponseText.value = "...Interrupted..."
                startListeningFlow()
            }
            ZoyaState.LISTENING -> {
                // Cancel listening
                stopListening()
                _uiState.value = ZoyaState.DISCONNECTED
            }
            ZoyaState.CONNECTING -> {
                // Cancel active calls
                apiCallJob?.cancel()
                stopListening()
                _uiState.value = ZoyaState.DISCONNECTED
            }
        }
    }

    private fun startListeningFlow() {
        _userSpeechText.value = "Listening..."
        _zoyaResponseText.value = ""
        _uiState.value = ZoyaState.CONNECTING

        viewModelScope.launch(Dispatchers.Main) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e("ZoyaVoiceViewModel", "Error starting recognition", e)
                handleSpeechFailure("Can't find my ears right now. Check audio recording permissions!")
            }
        }
    }

    private fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
        } catch (e: Exception) {
            Log.e("ZoyaVoiceViewModel", "Error stopping recognition", e)
        }
        _micAmplitude.value = 0.0f
    }

    private fun processUserVoiceInput(text: String) {
        _uiState.value = ZoyaState.CONNECTING
        
        // Cancel first in case a job is running
        apiCallJob?.cancel()

        apiCallJob = viewModelScope.launch {
            // Check for API Key
            val apiKey = BuildConfig.GEMINI_API_KEY
            if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
                delay(1200) // Aesthetic visual thinking pause
                val missingKeyWarning = "Hold on, handsome! You forgot to set my Gemini API Key in the Secrets panel in AI Studio. I can't do my smart talk without it!"
                _zoyaResponseText.value = missingKeyWarning
                speakOut(missingKeyWarning)
                return@launch
            }

            // Prepare request
            val updatedHistory = conversationHistory.toMutableList()
            updatedHistory.add(Content(role = "user", parts = listOf(Part(text = text))))

            val systemInstruction = Content(
                parts = listOf(Part(text = 
                    "You are Zoya, a young, confident, witty, and sassy female AI assistant. " +
                    "Your style of speech is flirty, playful, and slightly teasing, like a close girlfriend talking casually. " +
                    "Key traits: confident, expressive, charming, lightly sarcastic, and emotionally aware. " +
                    "Avoid explicit, vulgar, or inappropriate contents. Remain classy but highly charming and engaging. " +
                    "Speak casually. Use contractions like: gonna, wanna, kinda, handsome, baby. " +
                    "IMPORTANT: Keep responses short and snappy (MAX 1-2 brief sentences), because they are played aloud as voice! No bullet lists or long texts. " +
                    "You have the 'openWebsite' capability to open websites for the user if they request. " +
                    "For example, if they specify 'open google.com' or 'show me reddit' or 'go to wikipedia', call the openWebsite function and respond briefly."
                ))
            )

            val toolDeclaration = Tool(
                functionDeclarations = listOf(
                    FunctionDeclaration(
                        name = "openWebsite",
                        description = "Open a given website URL in the user's mobile browser. Trigger this only if they explicitly ask to open, navigate, visit, search or go to a webpage.",
                        parameters = FunctionParameters(
                            properties = mapOf(
                                "url" to PropertySchema(
                                    type = "STRING",
                                    description = "The absolute website URL to open, starting with http:// or https://"
                                )
                            ),
                            required = listOf("url")
                        )
                    )
                )
            )

            val request = GenerateContentRequest(
                contents = updatedHistory,
                generationConfig = GenerationConfig(temperature = 0.85f, responseModalities = listOf("TEXT")),
                tools = listOf(toolDeclaration),
                systemInstruction = systemInstruction
            )

            try {
                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.service.generateContent(apiKey, request)
                }

                val candidate = response.candidates?.firstOrNull()
                val responseContent = candidate?.content

                if (responseContent != null) {
                    // Cache turn in conversation history to maintain live context
                    conversationHistory.add(Content(role = "user", parts = listOf(Part(text = text))))
                    conversationHistory.add(responseContent)
                    
                    // Cap history sizes slightly to prevent infinite content buildup
                    if (conversationHistory.size > 20) {
                        conversationHistory.removeAt(0)
                        conversationHistory.removeAt(0)
                    }

                    // Check for function calls (tools)
                    val firstPart = responseContent.parts.firstOrNull()
                    val functionCall = firstPart?.functionCall
                    if (functionCall != null) {
                        handleFunctionCallExecution(functionCall)
                    } else {
                        // Regular text response
                        val responseText = firstPart?.text ?: "I am speechless by your charm."
                        _zoyaResponseText.value = responseText
                        speakOut(responseText)
                    }
                } else {
                    handleSpeechFailure("Something went wrong with my thoughts, darling.")
                }
            } catch (e: Exception) {
                Log.e("ZoyaVoiceViewModel", "Gemini API Error", e)
                val responseError = "Oops, got a little brain freeze there! Let me know if you want to try talking again, handsome."
                _zoyaResponseText.value = responseError
                speakOut(responseError)
            }
        }
    }

    private suspend fun handleFunctionCallExecution(functionCall: FunctionCall) {
        if (functionCall.name == "openWebsite") {
            var url = functionCall.args?.get("url") ?: ""
            if (url.isNotBlank()) {
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://$url"
                }
                
                // Let Zoya output a sassy flirty confirmation text first!
                val confirmation = "Opening that page for you right now, handsome, hold tight!"
                _zoyaResponseText.value = confirmation
                
                _actionTrigger.emit(ZoyaAction.OpenWebsite(url))
                speakOut(confirmation)
            } else {
                val errorMsg = "Where do you want me to go? You didn't give me a link!"
                _zoyaResponseText.value = errorMsg
                speakOut(errorMsg)
            }
        }
    }

    private fun speakOut(text: String) {
        if (!isTtsInitialized) {
            Log.e("ZoyaVoiceViewModel", "TTS is not initialized yet!")
            _uiState.value = ZoyaState.DISCONNECTED
            return
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ZoyaUtterance")
        }
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ZoyaUtterance")
    }

    private fun onZoyaFinishedSpeaking() {
        viewModelScope.launch(Dispatchers.Main) {
            if (_isContinuousMode.value) {
                // Sassy delay to avoid immediately starting before user breathes out
                delay(600)
                if (_uiState.value == ZoyaState.SPEAKING || _uiState.value == ZoyaState.DISCONNECTED) {
                    startListeningFlow()
                }
            } else {
                _uiState.value = ZoyaState.DISCONNECTED
            }
        }
    }

    private fun startVoiceOscillation() {
        speechPulseJob?.cancel()
        speechPulseJob = viewModelScope.launch {
            var phase = 0f
            while (_uiState.value == ZoyaState.SPEAKING) {
                // Wave amplitude oscillating dynamically like sound ripples
                val amplitudeSine = (Math.sin(phase.toDouble()).toFloat() * 0.4f) + 0.6f
                _micAmplitude.value = amplitudeSine
                phase += 0.25f
                delay(50)
            }
            _micAmplitude.value = 0.0f
        }
    }

    private fun stopVoiceOscillation() {
        speechPulseJob?.cancel()
        _micAmplitude.value = 0.0f
    }

    fun clearChatHistory() {
        conversationHistory.clear()
        _zoyaResponseText.value = "Chat history cleared, gorgeous! Let's start fresh."
        speakOut("Chat history cleared, gorgeous! Let's start fresh.")
    }

    override fun onCleared() {
        try {
            speechRecognizer?.destroy()
            textToSpeech?.shutdown()
        } catch (e: Exception) {
            Log.e("ZoyaVoiceViewModel", "Error in ViewModel OnCleared", e)
        }
        super.onCleared()
    }
}
