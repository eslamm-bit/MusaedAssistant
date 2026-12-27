package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantCommand
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.BrainDecision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class OllamaBrainEngine(
    private val baseUrl: String,
    private val model: String = "qwen2.5:3b",
    private val fallback: LocalNluBrainEngine = LocalNluBrainEngine()
) : BrainEngine {

    private val engineLabel = "Ollama محلي"

    override suspend fun process(
        userText: String,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>,
        customAliases: Map<String, String>
    ): BrainDecision = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext fallback.process(userText, installedApps, localTracks, customAliases)
        }

        try {
            val endpoint = "$cleanBase/api/chat"
            val systemPrompt = """
                You are Musaed (مساعد), an Android assistant. Respond ONLY with valid JSON.
                Schema:
                {"tool": "open_app|play_music|control_music|search_web|list_apps|list_music|reply", "args": {...}, "reply": "short Egyptian Arabic text"}
                Tools:
                - open_app: {"app_name": "..."}
                - play_music: {"query": "...", "platform": "auto|local|youtube|youtube_music|spotify"}
                - control_music: {"action": "pause|resume|next|previous|stop"}
                - search_web: {"query": "...", "target": "google|youtube"}
                - list_apps: {}
                - list_music: {}
                - reply: {}
            """.trimIndent()

            val payload = JSONObject().apply {
                put("model", model.trim().ifBlank { "qwen2.5:3b" })
                put("stream", false)
                put("format", "json")
                put("messages", JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userText))
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bodyText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                val fb = fallback.process(userText, installedApps, localTracks, customAliases)
                return@withContext fb.copy(engineLabel = "${fb.engineLabel} (بديل Ollama)")
            }

            val root = JSONObject(bodyText)
            val content = root.optJSONObject("message")?.optString("content").orEmpty().trim()
            if (content.isBlank()) {
                return@withContext fallback.process(userText, installedApps, localTracks, customAliases)
            }

            val jsonStart = content.indexOf('{')
            val jsonEnd = content.lastIndexOf('}')
            if (jsonStart == -1 || jsonEnd <= jsonStart) {
                return@withContext BrainDecision(
                    command = AssistantCommand.ReplyOnly(content),
                    debugCall = "reply()",
                    engineLabel = engineLabel
                )
            }

            val parsed = JSONObject(content.substring(jsonStart, jsonEnd + 1))
            val tool = parsed.optString("tool", "reply")
            val args = parsed.optJSONObject("args") ?: JSONObject()
            val reply = parsed.optString("reply").takeIf { it.isNotBlank() }

            GeminiBrainEngine.mapToolCall(
                toolName = tool,
                args = args,
                installedApps = installedApps,
                customAliases = customAliases,
                engineLabel = engineLabel,
                suggestedReply = reply
            )
        } catch (_: Exception) {
            val fb = fallback.process(userText, installedApps, localTracks, customAliases)
            fb.copy(engineLabel = "${fb.engineLabel} (أوفلاين)")
        }
    }

    suspend fun testConnection(): Boolean = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return@withContext false
        return@withContext try {
            val conn = (URL("$cleanBase/api/tags").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 4_000
            }
            val ok = conn.responseCode in 200..299
            conn.disconnect()
            ok
        } catch (_: Exception) {
            false
        }
    }
}
