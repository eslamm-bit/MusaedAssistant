package com.musaed.assistant.model

data class AppInfo(
    val label: String,
    val packageName: String
)

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val contentUriString: String
)

enum class MusicPlatform {
    AUTO,
    LOCAL,
    YOUTUBE,
    YOUTUBE_MUSIC,
    SPOTIFY
}

enum class MusicControlAction {
    PAUSE,
    RESUME,
    NEXT,
    PREVIOUS,
    STOP
}

enum class SearchTarget {
    GOOGLE,
    YOUTUBE
}

enum class BrainMode(val displayNameAr: String) {
    LOCAL_NLU("محلي مجاني (أوفلاين)"),
    GEMINI_FREE("Gemini API (مجاني)"),
    OLLAMA_LOCAL("Ollama محلي (مجاني)")
}

sealed class AssistantCommand {
    data class OpenApp(
        val appQuery: String,
        val resolvedPackageName: String? = null,
        val resolvedAppName: String? = null
    ) : AssistantCommand()

    data class PlayMusic(
        val query: String? = null,
        val platform: MusicPlatform = MusicPlatform.AUTO
    ) : AssistantCommand()

    data class ControlMusic(
        val action: MusicControlAction
    ) : AssistantCommand()

    data class SearchWeb(
        val query: String,
        val target: SearchTarget = SearchTarget.GOOGLE
    ) : AssistantCommand()

    data class ListApps(
        val filter: String? = null
    ) : AssistantCommand()

    data class ListMusic(
        val filter: String? = null
    ) : AssistantCommand()

    data object ShowHelp : AssistantCommand()

    data class ReplyOnly(
        val message: String
    ) : AssistantCommand()
}

data class BrainDecision(
    val command: AssistantCommand,
    val debugCall: String,
    val engineLabel: String,
    val suggestedReply: String? = null
)

data class ExecutionResult(
    val success: Boolean,
    val replyMessage: String,
    val commandChip: String? = null,
    val apps: List<AppInfo> = emptyList(),
    val tracks: List<AudioTrack> = emptyList()
)

data class ChatMessage(
    val id: String,
    val text: String,
    val isFromUser: Boolean,
    val timestampMillis: Long = System.currentTimeMillis(),
    val commandChip: String? = null,
    val engineLabel: String? = null,
    val statusSuccess: Boolean? = null,
    val actionApps: List<AppInfo> = emptyList(),
    val actionTracks: List<AudioTrack> = emptyList()
)

data class PlayerState(
    val currentTrack: AudioTrack? = null,
    val isPlaying: Boolean = false,
    val queueSize: Int = 0,
    val currentIndex: Int = -1
)

data class AssistantSettings(
    val brainMode: BrainMode = BrainMode.LOCAL_NLU,
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val ollamaBaseUrl: String = "http://192.168.1.10:11434",
    val ollamaModel: String = "qwen2.5:3b",
    val speechLocale: String = "ar-EG",
    val speakRepliesAloud: Boolean = false,
    val customAliases: Map<String, String> = emptyMap()
)
