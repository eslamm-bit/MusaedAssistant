package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantSettings
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.BrainDecision
import com.musaed.assistant.model.BrainMode

class BrainCoordinator(
    private val localNlu: LocalNluBrainEngine = LocalNluBrainEngine()
) {
    suspend fun decide(
        userText: String,
        settings: AssistantSettings,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>
    ): BrainDecision {
        val engine: BrainEngine = when (settings.brainMode) {
            BrainMode.LOCAL_NLU -> localNlu
            BrainMode.GEMINI_FREE -> {
                if (settings.geminiApiKey.isNotBlank()) {
                    GeminiBrainEngine(
                        apiKey = settings.geminiApiKey,
                        model = settings.geminiModel,
                        fallback = localNlu
                    )
                } else {
                    localNlu
                }
            }
            BrainMode.OLLAMA_LOCAL -> {
                if (settings.ollamaBaseUrl.isNotBlank()) {
                    OllamaBrainEngine(
                        baseUrl = settings.ollamaBaseUrl,
                        model = settings.ollamaModel,
                        fallback = localNlu
                    )
                } else {
                    localNlu
                }
            }
        }

        return engine.process(
            userText = userText,
            installedApps = installedApps,
            localTracks = localTracks,
            customAliases = settings.customAliases
        )
    }
}
