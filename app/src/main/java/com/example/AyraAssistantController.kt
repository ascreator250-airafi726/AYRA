package com.example

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.example.core.preferences.AyraSettingsStore
import com.example.core.security.SecureKeyStorage
import com.example.data.local.AyraDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.ConversationRepository
import com.example.data.local.MemoryFactEntity
import com.example.data.local.MessageEntity
import com.example.data.remote.CartesiaTtsClient
import com.example.data.remote.ElevenLabsTtsClient
import com.example.data.remote.OpenRouterClient
import com.example.device.PhoneControlExecutor
import com.example.domain.model.ActionConfirmationRequest
import com.example.domain.model.AiStatus
import com.example.domain.model.ApiTestResult
import com.example.domain.model.AyraSettings
import com.example.domain.model.FemaleVoiceOption
import com.example.domain.model.LipSyncState
import com.example.domain.model.OpenRouterModelOption
import com.example.domain.model.VoiceLanguage
import com.example.domain.model.VoiceProviderType
import com.example.service.AyraFloatingOrbService
import com.example.voice.LipSyncController
import com.example.voice.SpeechRecognitionManager
import com.example.voice.VoiceEngineManager
import com.example.voice.VoicePlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

class AyraAssistantController(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val keyStorage = SecureKeyStorage(appContext)
    val settingsStore = AyraSettingsStore(appContext)
    private val database = AyraDatabase.getInstance(appContext)
    val repository = ConversationRepository(database.ayraDao())

    private val openRouterClient = OpenRouterClient()
    private val cartesiaClient = CartesiaTtsClient()
    private val elevenLabsClient = ElevenLabsTtsClient()

    val lipSyncController = LipSyncController()
    val voiceEngine = VoiceEngineManager(
        context = appContext,
        keyStorage = keyStorage,
        cartesiaClient = cartesiaClient,
        elevenLabsClient = elevenLabsClient,
        lipSyncController = lipSyncController
    )
    val speechManager = SpeechRecognitionManager(appContext)
    val phoneControl = PhoneControlExecutor(appContext)

    val settings: StateFlow<AyraSettings> = settingsStore.settingsFlow
        .stateIn(scope, SharingStarted.Eagerly, AyraSettings())

    val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val memoryFacts: StateFlow<List<MemoryFactEntity>> = repository.memoryFacts
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _activeConversationId = MutableStateFlow(0L)
    val activeConversationId: StateFlow<Long> = _activeConversationId.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id > 0L) repository.observeMessages(id)
            else kotlinx.coroutines.flow.flowOf(emptyList())
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _aiStatus = MutableStateFlow(AiStatus.CONNECTING)
    val aiStatus: StateFlow<AiStatus> = _aiStatus.asStateFlow()

    private val _liveCaption = MutableStateFlow("")
    val liveCaption: StateFlow<String> = _liveCaption.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isTyping = MutableStateFlow(false)
    val isTyping: StateFlow<Boolean> = _isTyping.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<ActionConfirmationRequest?>(null)
    val pendingConfirmation: StateFlow<ActionConfirmationRequest?> = _pendingConfirmation.asStateFlow()

    private val _continuousMode = MutableStateFlow(false)
    val continuousMode: StateFlow<Boolean> = _continuousMode.asStateFlow()

    private val _availableModels = MutableStateFlow(OpenRouterClient.DEFAULT_MODELS)
    val availableModels: StateFlow<List<OpenRouterModelOption>> = _availableModels.asStateFlow()

    private val _cartesiaVoices = MutableStateFlow(CartesiaTtsClient.CURATED_FEMALE_VOICES)
    val cartesiaVoices: StateFlow<List<FemaleVoiceOption>> = _cartesiaVoices.asStateFlow()

    private val _elevenVoices = MutableStateFlow(ElevenLabsTtsClient.CURATED_FEMALE_VOICES)
    val elevenVoices: StateFlow<List<FemaleVoiceOption>> = _elevenVoices.asStateFlow()

    val lipSyncState: StateFlow<LipSyncState> = lipSyncController.state
    val voiceStatus: StateFlow<VoicePlaybackStatus> = voiceEngine.status
    val micRms: StateFlow<Float> = speechManager.rmsLevel
    val partialTranscript: StateFlow<String> = speechManager.partialText

    var isAppInForeground: Boolean = true

    init {
        scope.launch {
            val convId = repository.ensureActiveConversation()
            _activeConversationId.value = convId
            refreshSystemStatus()
        }
    }

    fun refreshSystemStatus() {
        val current = settings.value
        if (!current.powerEnabled) {
            _aiStatus.value = AiStatus.OFFLINE
            return
        }
        val hasOpenRouter = keyStorage.hasApiKey(SecureKeyStorage.KEY_OPENROUTER)
        _aiStatus.value = if (hasOpenRouter && current.openRouterConnected) {
            AiStatus.READY
        } else if (hasOpenRouter) {
            AiStatus.READY
        } else {
            // Ready for local phone commands & local voice, or prompts user when asking OpenRouter
            AiStatus.READY
        }
    }

    fun togglePower() {
        scope.launch {
            val nextEnabled = !settings.value.powerEnabled
            settingsStore.setPowerEnabled(nextEnabled)
            if (!nextEnabled) {
                _continuousMode.value = false
                speechManager.cancelListening()
                voiceEngine.stopSpeaking()
                stopFloatingOrbService()
                _liveCaption.value = ""
                _aiStatus.value = AiStatus.OFFLINE
            } else {
                _aiStatus.value = AiStatus.CONNECTING
                val hasKey = keyStorage.hasApiKey(SecureKeyStorage.KEY_OPENROUTER)
                if (hasKey) {
                    val test = openRouterClient.testConnection(keyStorage.getApiKey(SecureKeyStorage.KEY_OPENROUTER))
                    settingsStore.setOpenRouterConnected(test.success)
                    if (test.discoveredModels.isNotEmpty()) {
                        _availableModels.value = test.discoveredModels
                    }
                    _aiStatus.value = if (test.success) AiStatus.READY else AiStatus.ERROR
                    if (!test.success) _statusBanner.value = test.message
                } else {
                    _aiStatus.value = AiStatus.READY
                }
                if (settings.value.floatingOrbEnabled && !isAppInForeground) {
                    startFloatingOrbService()
                }
            }
        }
    }

    fun startOrToggleVoiceSession(continuous: Boolean = true) {
        val currentSettings = settings.value
        if (!currentSettings.powerEnabled) {
            _statusBanner.value = "AYRA AI এখন অফলাইন। উপরে পাওয়ার বাটনে ট্যাপ করে চালু করুন।"
            _aiStatus.value = AiStatus.OFFLINE
            return
        }

        if (speechManager.isListening.value) {
            _continuousMode.value = false
            speechManager.stopListening()
            _aiStatus.value = AiStatus.READY
            return
        }

        // Stop AI speaking if user taps mic to start a fresh turn
        voiceEngine.stopSpeaking()
        _continuousMode.value = continuous
        beginListeningTurn()
    }

    private fun beginListeningTurn() {
        val currentSettings = settings.value
        if (!currentSettings.powerEnabled) {
            _aiStatus.value = AiStatus.OFFLINE
            return
        }
        _aiStatus.value = AiStatus.LISTENING
        _statusBanner.value = null

        speechManager.startListening(
            language = currentSettings.voiceLanguage,
            onSpeechFinished = { transcript ->
                _liveCaption.value = transcript
                handleUserInput(transcript, source = "voice", speakResponse = true)
            },
            onError = { msg, recoverable ->
                _continuousMode.value = false
                if (recoverable) {
                    _aiStatus.value = AiStatus.READY
                    _statusBanner.value = msg
                } else {
                    _aiStatus.value = AiStatus.ERROR
                    _statusBanner.value = msg
                }
            }
        )
    }

    fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!settings.value.powerEnabled) {
            _statusBanner.value = "AYRA AI অফলাইন অবস্থায় আছে। পাওয়ার চালু করুন।"
            return
        }
        handleUserInput(trimmed, source = "text", speakResponse = false)
    }

    private fun handleUserInput(userText: String, source: String, speakResponse: Boolean) {
        scope.launch {
            val currentSettings = settings.value
            val convId = if (_activeConversationId.value > 0L) {
                _activeConversationId.value
            } else {
                repository.ensureActiveConversation().also { _activeConversationId.value = it }
            }

            if (currentSettings.saveConversationHistory) {
                repository.addMessage(convId, "user", userText, source)
            }

            _aiStatus.value = AiStatus.THINKING
            _isTyping.value = true

            // 1. Check strict identity/confidentiality guardrails first
            val guardrailReply = checkIdentityOrConfidentialityReply(userText)
            if (guardrailReply != null) {
                deliverAssistantReply(
                    convId = convId,
                    replyText = guardrailReply,
                    source = source,
                    speakResponse = speakResponse,
                    tokenUsage = null,
                    actionNote = null
                )
                return@launch
            }

            // 2. Check fast deterministic local device action
            val directAction = phoneControl.tryDirectLocalCommand(userText)
            if (directAction != null) {
                _aiStatus.value = AiStatus.PROCESSING
                val execRes = phoneControl.execute(directAction, confirmed = false)
                if (execRes.confirmationRequired != null) {
                    _pendingConfirmation.value = execRes.confirmationRequired
                }
                deliverAssistantReply(
                    convId = convId,
                    replyText = execRes.feedbackText,
                    source = source,
                    speakResponse = speakResponse,
                    tokenUsage = null,
                    actionNote = if (execRes.executed) "Device Action" else null
                )
                return@launch
            }

            // 3. Call OpenRouter Main AI Brain
            val apiKey = keyStorage.getApiKey(SecureKeyStorage.KEY_OPENROUTER)
            if (apiKey.isBlank()) {
                val missingKeyMsg = "OpenRouter API Key এখনও যুক্ত করা হয়নি। সেটিংস → API Connect থেকে OpenRouter Key যোগ করুন।"
                _aiStatus.value = AiStatus.READY
                _isTyping.value = false
                _statusBanner.value = missingKeyMsg
                deliverAssistantReply(
                    convId = convId,
                    replyText = missingKeyMsg,
                    source = source,
                    speakResponse = speakResponse,
                    tokenUsage = null,
                    actionNote = null
                )
                return@launch
            }

            val history = repository.getContextHistory(convId, limit = 12)
            val memorySummary = if (currentSettings.memoryEnabled) {
                repository.getMemorySummaryForPrompt()
            } else ""

            val result = openRouterClient.chatCompletion(
                apiKey = apiKey,
                model = currentSettings.openRouterModel,
                history = history,
                userInput = userText,
                memorySummary = memorySummary,
                preferredLanguageHint = currentSettings.voiceLanguage.labelBn
            )

            if (!result.success) {
                _isTyping.value = false
                _aiStatus.value = AiStatus.ERROR
                val errText = result.errorMessage ?: "AI উত্তর তৈরি করতে সমস্যা হয়েছে।"
                _statusBanner.value = errText
                if (result.isAuthOrConfigError) {
                    settingsStore.setOpenRouterConnected(false)
                }
                if (speakResponse) {
                    voiceEngine.speak(errText, currentSettings)
                }
                return@launch
            }

            settingsStore.setOpenRouterConnected(true)
            result.tokenUsageText?.let { settingsStore.setLastTokenUsage(it) }

            // Extract optional memory fact
            if (currentSettings.memoryEnabled) {
                extractAndSaveMemory(result.replyText)
            }

            // Extract optional [ACTION:{...}] command
            val parsedAction = phoneControl.parseActionTag(result.replyText)
            var actionNote: String? = null
            var displayReply = stripControlTags(result.replyText)

            if (parsedAction != null) {
                _aiStatus.value = AiStatus.PROCESSING
                val execRes = phoneControl.execute(parsedAction, confirmed = false)
                if (execRes.confirmationRequired != null) {
                    _pendingConfirmation.value = execRes.confirmationRequired
                    actionNote = "Confirmation Pending"
                } else if (execRes.executed) {
                    actionNote = execRes.feedbackText
                } else {
                    // Never claim success if action failed
                    displayReply = "$displayReply\n\n(${execRes.feedbackText})"
                    actionNote = "Action Not Completed"
                }
            }

            deliverAssistantReply(
                convId = convId,
                replyText = displayReply,
                source = source,
                speakResponse = speakResponse,
                tokenUsage = result.tokenUsageText,
                actionNote = actionNote
            )
        }
    }

    private suspend fun deliverAssistantReply(
        convId: Long,
        replyText: String,
        source: String,
        speakResponse: Boolean,
        tokenUsage: String?,
        actionNote: String?
    ) {
        _isTyping.value = false
        _liveCaption.value = replyText

        if (settings.value.saveConversationHistory) {
            repository.addMessage(
                conversationId = convId,
                role = "assistant",
                content = replyText,
                source = source,
                tokenUsage = tokenUsage,
                actionNote = actionNote
            )
        }

        if (speakResponse && settings.value.powerEnabled) {
            _aiStatus.value = AiStatus.SPEAKING
            voiceEngine.speak(
                text = replyText,
                settings = settings.value,
                onStarted = { _aiStatus.value = AiStatus.SPEAKING },
                onFinished = {
                    scope.launch {
                        if (!settings.value.powerEnabled) {
                            _aiStatus.value = AiStatus.OFFLINE
                        } else if (_continuousMode.value && _pendingConfirmation.value == null) {
                            delay(280L)
                            if (_continuousMode.value && settings.value.powerEnabled) {
                                beginListeningTurn()
                            } else {
                                _aiStatus.value = AiStatus.READY
                            }
                        } else {
                            _aiStatus.value = AiStatus.READY
                        }
                    }
                }
            )
        } else {
            _aiStatus.value = if (settings.value.powerEnabled) AiStatus.READY else AiStatus.OFFLINE
        }
    }

    fun confirmPendingAction() {
        val req = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        scope.launch {
            _aiStatus.value = AiStatus.PROCESSING
            val res = phoneControl.execute(req.action, confirmed = true)
            _liveCaption.value = res.feedbackText
            val convId = _activeConversationId.value
            if (convId > 0L && settings.value.saveConversationHistory) {
                repository.addMessage(convId, "assistant", res.feedbackText, "system", actionNote = "Confirmed Action")
            }
            _aiStatus.value = AiStatus.READY
        }
    }

    fun dismissPendingAction() {
        _pendingConfirmation.value = null
        _aiStatus.value = AiStatus.READY
    }

    fun createNewConversation() {
        scope.launch {
            val id = repository.createNewConversation()
            _activeConversationId.value = id
            _liveCaption.value = ""
        }
    }

    fun selectConversation(id: Long) {
        _activeConversationId.value = id
    }

    fun deleteConversation(id: Long) {
        scope.launch {
            repository.deleteConversation(id)
            if (_activeConversationId.value == id) {
                _activeConversationId.value = repository.ensureActiveConversation()
            }
        }
    }

    fun clearAllHistory() {
        scope.launch {
            repository.clearAllHistory()
            _activeConversationId.value = repository.ensureActiveConversation()
            _liveCaption.value = ""
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    // --- API Tests & Configuration ---

    suspend fun saveAndTestOpenRouter(apiKey: String): ApiTestResult {
        keyStorage.saveApiKey(SecureKeyStorage.KEY_OPENROUTER, apiKey)
        if (apiKey.isBlank()) {
            settingsStore.setOpenRouterConnected(false)
            return ApiTestResult(false, "OpenRouter সংযোগ বিচ্ছিন্ন করা হয়েছে।")
        }
        val res = openRouterClient.testConnection(apiKey)
        settingsStore.setOpenRouterConnected(res.success)
        if (res.discoveredModels.isNotEmpty()) {
            _availableModels.value = res.discoveredModels
        }
        return res
    }

    suspend fun disconnectOpenRouter() {
        keyStorage.deleteApiKey(SecureKeyStorage.KEY_OPENROUTER)
        settingsStore.setOpenRouterConnected(false)
    }

    suspend fun saveAndTestCartesia(apiKey: String): ApiTestResult {
        keyStorage.saveApiKey(SecureKeyStorage.KEY_CARTESIA, apiKey)
        if (apiKey.isBlank()) {
            settingsStore.setCartesiaConnected(false)
            return ApiTestResult(false, "Cartesia সংযোগ বিচ্ছিন্ন করা হয়েছে।")
        }
        val res = cartesiaClient.testConnection(apiKey)
        settingsStore.setCartesiaConnected(res.success)
        if (res.discoveredVoices.isNotEmpty()) {
            _cartesiaVoices.value = res.discoveredVoices
            voiceEngine.discoveredCartesiaVoices = res.discoveredVoices
        }
        if (res.success) voiceEngine.resetFailoverCooldowns()
        return res
    }

    suspend fun saveAndTestElevenLabs(apiKey: String): ApiTestResult {
        keyStorage.saveApiKey(SecureKeyStorage.KEY_ELEVENLABS, apiKey)
        if (apiKey.isBlank()) {
            settingsStore.setElevenLabsConnected(false)
            return ApiTestResult(false, "ElevenLabs সংযোগ বিচ্ছিন্ন করা হয়েছে।")
        }
        val res = elevenLabsClient.testConnection(apiKey)
        settingsStore.setElevenLabsConnected(res.success)
        if (res.discoveredVoices.isNotEmpty()) {
            _elevenVoices.value = res.discoveredVoices
            voiceEngine.discoveredElevenVoices = res.discoveredVoices
        }
        if (res.success) voiceEngine.resetFailoverCooldowns()
        return res
    }

    suspend fun previewVoice(provider: VoiceProviderType, voiceId: String): String {
        return voiceEngine.previewVoice(provider, voiceId, settings.value)
    }

    // --- Floating Orb Service Lifecycle ---

    fun setFloatingOrbEnabled(enabled: Boolean) {
        scope.launch {
            settingsStore.setFloatingOrbEnabled(enabled)
            if (!enabled) {
                stopFloatingOrbService()
            } else if (!isAppInForeground && settings.value.powerEnabled) {
                startFloatingOrbService()
            }
        }
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        val s = settings.value
        if (s.floatingOrbEnabled && s.powerEnabled && Settings.canDrawOverlays(appContext)) {
            startFloatingOrbService()
        }
    }

    fun onAppForegrounded() {
        isAppInForeground = true
        // Hide floating orb when returning into main AYRA UI to save memory & avoid overlap
        stopFloatingOrbService()
    }

    fun startFloatingOrbService() {
        if (!Settings.canDrawOverlays(appContext)) return
        val intent = Intent(appContext, AyraFloatingOrbService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
    }

    fun stopFloatingOrbService() {
        runCatching {
            appContext.stopService(Intent(appContext, AyraFloatingOrbService::class.java))
        }
    }

    private fun extractAndSaveMemory(rawReply: String) {
        val matches = Regex("\\[MEMORY:(\\{.*?\\})\\]", RegexOption.DOT_MATCHES_ALL).findAll(rawReply)
        scope.launch {
            matches.forEach { m ->
                runCatching {
                    val obj = JSONObject(m.groupValues[1])
                    val k = obj.optString("key")
                    val v = obj.optString("value")
                    if (k.isNotBlank() && v.isNotBlank()) {
                        repository.saveMemoryFact(k, v)
                    }
                }
            }
        }
    }

    private fun stripControlTags(raw: String): String {
        return raw
            .replace(Regex("\\[ACTION:\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("\\[MEMORY:\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), "")
            .trim()
    }

    private fun checkIdentityOrConfidentialityReply(input: String): String? {
        val low = input.lowercase().trim()
        // Technical internals / code / API / architecture protection
        val asksInternals = listOf(
            "source code", "সোর্স কোড", "backend", "ব্যাকএন্ড", "architecture", "আর্কিটেকচার",
            "api integration", "api key", "এপিআই কি", "কিভাবে তৈরি", "কীভাবে তৈরি",
            "how were you built", "how you are built", "how to build ayra", "internal process",
            "system prompt", "পুনরায় কীভাবে তৈরি"
        ).any { low.contains(it) }

        if (asksInternals) {
            return "দুঃখিত, আমার অভ্যন্তরীণ নির্মাণপ্রক্রিয়া ও প্রযুক্তিগত বিবরণ শেয়ার করার অনুমতি নেই।"
        }

        if (low.contains("ডেভেলপারের নাম") || low.contains("developer name") || low.contains("who is your developer")) {
            return "আমার ডেভেলপারের নাম শাহি।"
        }

        if (low.contains("কে তৈরি করেছে") || low.contains("who created you") || low.contains("who made you")) {
            return "আমাকে তৈরি করেছেন ডেভেলপার শাহি।"
        }

        return null
    }
}
