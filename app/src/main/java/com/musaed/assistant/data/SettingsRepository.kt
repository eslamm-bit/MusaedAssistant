package com.musaed.assistant.data

import android.content.Context
import com.musaed.assistant.model.AssistantSettings
import com.musaed.assistant.model.BrainMode
import org.json.JSONObject

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("musaed_settings", Context.MODE_PRIVATE)

    fun load(): AssistantSettings {
        val modeName = prefs.getString(KEY_BRAIN_MODE, BrainMode.LOCAL_NLU.name) ?: BrainMode.LOCAL_NLU.name
        val brainMode = runCatching { BrainMode.valueOf(modeName) }.getOrDefault(BrainMode.LOCAL_NLU)

        val aliasesJson = prefs.getString(KEY_CUSTOM_ALIASES, "{}") ?: "{}"
        val customAliases = parseAliases(aliasesJson)

        return AssistantSettings(
            brainMode = brainMode,
            geminiApiKey = prefs.getString(KEY_GEMINI_KEY, "").orEmpty(),
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, "gemini-2.5-flash").orEmpty().ifBlank { "gemini-2.5-flash" },
            ollamaBaseUrl = prefs.getString(KEY_OLLAMA_URL, "http://192.168.1.10:11434").orEmpty(),
            ollamaModel = prefs.getString(KEY_OLLAMA_MODEL, "qwen2.5:3b").orEmpty().ifBlank { "qwen2.5:3b" },
            speechLocale = prefs.getString(KEY_SPEECH_LOCALE, "ar-EG").orEmpty().ifBlank { "ar-EG" },
            speakRepliesAloud = prefs.getBoolean(KEY_SPEAK_REPLIES, false),
            customAliases = customAliases
        )
    }

    fun save(settings: AssistantSettings) {
        val aliasesObj = JSONObject()
        settings.customAliases.forEach { (k, v) -> aliasesObj.put(k, v) }

        prefs.edit()
            .putString(KEY_BRAIN_MODE, settings.brainMode.name)
            .putString(KEY_GEMINI_KEY, settings.geminiApiKey.trim())
            .putString(KEY_GEMINI_MODEL, settings.geminiModel.trim())
            .putString(KEY_OLLAMA_URL, settings.ollamaBaseUrl.trim())
            .putString(KEY_OLLAMA_MODEL, settings.ollamaModel.trim())
            .putString(KEY_SPEECH_LOCALE, settings.speechLocale)
            .putBoolean(KEY_SPEAK_REPLIES, settings.speakRepliesAloud)
            .putString(KEY_CUSTOM_ALIASES, aliasesObj.toString())
            .apply()
    }

    private fun parseAliases(json: String): Map<String, String> {
        return try {
            val obj = JSONObject(json)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) {
                    map[k] = v
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    companion object {
        private const val KEY_BRAIN_MODE = "brain_mode"
        private const val KEY_GEMINI_KEY = "gemini_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_OLLAMA_URL = "ollama_url"
        private const val KEY_OLLAMA_MODEL = "ollama_model"
        private const val KEY_SPEECH_LOCALE = "speech_locale"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_CUSTOM_ALIASES = "custom_aliases"
    }
}
