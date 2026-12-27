package com.musaed.assistant.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musaed.assistant.brain.BrainCoordinator
import com.musaed.assistant.brain.OllamaBrainEngine
import com.musaed.assistant.data.SettingsRepository
import com.musaed.assistant.executor.AppLauncherExecutor
import com.musaed.assistant.executor.CommandExecutor
import com.musaed.assistant.executor.MusicPlayerManager
import com.musaed.assistant.executor.SpeechManager
import com.musaed.assistant.executor.SpeechUiState
import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantSettings
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.ChatMessage
import com.musaed.assistant.model.PlayerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val isThinking: Boolean = false,
    val settings: AssistantSettings = AssistantSettings(),
    val installedApps: List<AppInfo> = emptyList(),
    val localTracks: List<AudioTrack> = emptyList(),
    val hasMicPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val ollamaTestStatus: String? = null
)

class AssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    private val appLauncher = AppLauncherExecutor(application)
    val musicPlayer = MusicPlayerManager(application)
    val speechManager = SpeechManager(application)
    private val brainCoordinator = BrainCoordinator()
    private val commandExecutor = CommandExecutor(application, appLauncher, musicPlayer)

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            messages = listOf(createWelcomeMessage()),
            settings = settingsRepo.load()
        )
    )
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()
    val playerState: StateFlow<PlayerState> = musicPlayer.playerState
    val speechState: StateFlow<SpeechUiState> = speechManager.speechState

    init {
        refreshPermissionsAndInventory()
    }

    fun refreshPermissionsAndInventory() {
        val ctx = getApplication<Application>()
        val micGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val audioGranted = musicPlayer.hasAudioPermission()

        _uiState.update {
            it.copy(
                hasMicPermission = micGranted,
                hasAudioPermission = audioGranted
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val apps = appLauncher.getInstalledApps()
            val tracks = if (audioGranted) musicPlayer.scanLocalTracks() else emptyList()
            _uiState.update {
                it.copy(
                    installedApps = apps,
                    localTracks = tracks
                )
            }
        }
    }

    fun onInputChanged(newText: String) {
        _uiState.update { it.copy(inputText = newText) }
    }

    fun sendCurrentInput() {
        val text = _uiState.value.inputText.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(inputText = "") }
        submitQuery(text)
    }

    fun submitQuery(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || _uiState.value.isThinking) return

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            text = trimmed,
            isFromUser = true
        )
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isThinking = true
            )
        }

        viewModelScope.launch {
            val snapshot = _uiState.value
            val decision = brainCoordinator.decide(
                userText = trimmed,
                settings = snapshot.settings,
                installedApps = snapshot.installedApps,
                localTracks = snapshot.localTracks
            )

            val execution = withContext(Dispatchers.Main) {
                commandExecutor.execute(
                    decision = decision,
                    installedApps = snapshot.installedApps,
                    localTracks = snapshot.localTracks,
                    customAliases = snapshot.settings.customAliases
                )
            }

            val assistantMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                text = execution.replyMessage,
                isFromUser = false,
                commandChip = execution.commandChip,
                engineLabel = decision.engineLabel,
                statusSuccess = execution.success,
                actionApps = execution.apps,
                actionTracks = execution.tracks
            )

            _uiState.update {
                it.copy(
                    messages = it.messages + assistantMsg,
                    isThinking = false
                )
            }

            if (snapshot.settings.speakRepliesAloud) {
                speechManager.speak(execution.replyMessage)
            }
        }
    }

    fun onAppChipClicked(app: AppInfo) {
        val result = appLauncher.launchPackage(app.packageName, app.label)
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            text = result.replyMessage,
            isFromUser = false,
            commandChip = "open_app(\"${app.label}\")",
            engineLabel = "تنفيذ مباشر",
            statusSuccess = result.success
        )
        _uiState.update { it.copy(messages = it.messages + msg) }
    }

    fun onTrackChipClicked(track: AudioTrack) {
        val result = musicPlayer.playSpecificTrack(track, _uiState.value.localTracks)
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            text = result.replyMessage,
            isFromUser = false,
            commandChip = "play_music(\"${track.title}\")",
            engineLabel = "تنفيذ مباشر",
            statusSuccess = result.success
        )
        _uiState.update { it.copy(messages = it.messages + msg) }
    }

    fun startVoiceInput() {
        speechManager.clearError()
        speechManager.startListening(
            localeTag = _uiState.value.settings.speechLocale,
            onFinalResult = { spokenText ->
                submitQuery(spokenText)
            }
        )
    }

    fun stopVoiceInput() {
        speechManager.stopListening()
    }

    fun clearVoiceError() {
        speechManager.clearError()
    }

    fun updateSettings(newSettings: AssistantSettings) {
        settingsRepo.save(newSettings)
        _uiState.update { it.copy(settings = newSettings) }
        if (newSettings.speakRepliesAloud) {
            speechManager.initTts()
        }
    }

    fun addCustomAlias(alias: String, target: String) {
        val cleanAlias = alias.trim()
        val cleanTarget = target.trim()
        if (cleanAlias.isEmpty() || cleanTarget.isEmpty()) return
        val updated = _uiState.value.settings.customAliases.toMutableMap().apply {
            put(cleanAlias, cleanTarget)
        }
        updateSettings(_uiState.value.settings.copy(customAliases = updated))
    }

    fun removeCustomAlias(alias: String) {
        val updated = _uiState.value.settings.customAliases.toMutableMap().apply {
            remove(alias)
        }
        updateSettings(_uiState.value.settings.copy(customAliases = updated))
    }

    fun testOllamaConnection(baseUrl: String, model: String) {
        _uiState.update { it.copy(ollamaTestStatus = "جاري اختبار الاتصال بـ $baseUrl ...") }
        viewModelScope.launch {
            val ok = OllamaBrainEngine(baseUrl, model).testConnection()
            _uiState.update {
                it.copy(
                    ollamaTestStatus = if (ok) {
                        "✅ متصل بـ Ollama بنجاح!"
                    } else {
                        "❌ تعذر الاتصال. تأكد من تشغيل Ollama وفتح المنفذ 11434 على نفس الشبكة."
                    }
                )
            }
        }
    }

    fun clearOllamaTestStatus() {
        _uiState.update { it.copy(ollamaTestStatus = null) }
    }

    fun clearChat() {
        _uiState.update {
            it.copy(messages = listOf(createWelcomeMessage()))
        }
    }

    fun requiredAudioPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    override fun onCleared() {
        super.onCleared()
        musicPlayer.stopPlayback()
        speechManager.release()
    }

    private fun createWelcomeMessage(): ChatMessage {
        return ChatMessage(
            id = "welcome",
            text = "أهلاً بيك في **مساعد** 👋\n" +
                "أنا شغال حالياً **بمحرك محلي مجاني 100% وبدون إنترنت** (وتقدر تربطني بـ Gemini المجاني أو Ollama من الإعدادات).\n\n" +
                "جرب تكتبلي أو تضغط على المايك وتقول:\n" +
                "• \"افتح الواتساب\"\n" +
                "• \"شغل أغنية\" أو \"شغل عمرو دياب\"\n" +
                "• \"دور على أخبار الذكاء الاصطناعي\"",
            isFromUser = false,
            engineLabel = "جاهز للعمل"
        )
    }
}
