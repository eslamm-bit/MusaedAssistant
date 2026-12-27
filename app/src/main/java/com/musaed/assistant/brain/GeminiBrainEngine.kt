package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantCommand
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.BrainDecision
import com.musaed.assistant.model.MusicControlAction
import com.musaed.assistant.model.MusicPlatform
import com.musaed.assistant.model.SearchTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiBrainEngine(
    private val apiKey: String,
    private val model: String = "gemini-2.5-flash",
    private val fallback: LocalNluBrainEngine = LocalNluBrainEngine()
) : BrainEngine {

    private val engineLabel = "Gemini مجاني"

    override suspend fun process(
        userText: String,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>,
        customAliases: Map<String, String>
    ): BrainDecision = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext fallback.process(userText, installedApps, localTracks, customAliases)
        }

        try {
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent?key=${apiKey.trim()}"

            val appSample = installedApps.take(40).joinToString(", ") { it.label }
            val trackSample = localTracks.take(20).joinToString(", ") { "${it.title} - ${it.artist}" }

            val systemPrompt = buildString {
                append("You are Musaed (مساعد), a helpful Android personal assistant speaking friendly Egyptian Arabic. ")
                append("Understand the user's natural request (Arabic, Egyptian Arabic, or English) and call the appropriate tool. ")
                append("If no action tool fits, answer briefly in Egyptian Arabic.\n")
                if (appSample.isNotBlank()) append("Sample installed apps: $appSample\n")
                if (trackSample.isNotBlank()) append("Sample local songs: $trackSample\n")
            }

            val payload = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userText)))
                }))
                put("tools", JSONArray().put(JSONObject().apply {
                    put("functionDeclarations", buildToolDeclarations())
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 256)
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bodyText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                val fb = fallback.process(userText, installedApps, localTracks, customAliases)
                return@withContext fb.copy(engineLabel = "${fb.engineLabel} (بديل Gemini $code)")
            }

            parseGeminiResponse(bodyText, installedApps, customAliases)
                ?: fallback.process(userText, installedApps, localTracks, customAliases)
        } catch (_: Exception) {
            val fb = fallback.process(userText, installedApps, localTracks, customAliases)
            fb.copy(engineLabel = "${fb.engineLabel} (أوفلاين)")
        }
    }

    private fun parseGeminiResponse(
        bodyText: String,
        installedApps: List<AppInfo>,
        customAliases: Map<String, String>
    ): BrainDecision? {
        val root = JSONObject(bodyText)
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null

        var textReply: String? = null
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            val fnCall = part.optJSONObject("functionCall")
            if (fnCall != null) {
                val name = fnCall.optString("name")
                val args = fnCall.optJSONObject("args") ?: JSONObject()
                return mapToolCall(name, args, installedApps, customAliases, engineLabel)
            }
            if (part.has("text")) {
                textReply = part.optString("text").trim()
            }
        }

        if (!textReply.isNullOrBlank()) {
            return BrainDecision(
                command = AssistantCommand.ReplyOnly(textReply),
                debugCall = "reply()",
                engineLabel = engineLabel
            )
        }
        return null
    }

    private fun buildToolDeclarations(): JSONArray = JSONArray().apply {
        put(JSONObject().apply {
            put("name", "open_app")
            put("description", "Open an installed Android app by name or nickname (Arabic or English).")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("app_name", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "The app name or nickname requested by the user, e.g. whatsapp, youtube, كاميرا.")
                    })
                })
                put("required", JSONArray().put("app_name"))
            })
        })
        put(JSONObject().apply {
            put("name", "play_music")
            put("description", "Play music or a specific song/artist locally or on YouTube/Spotify.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("query", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "Song title, artist name, or empty string for any local music.")
                    })
                    put("platform", JSONObject().apply {
                        put("type", "STRING")
                        put("enum", JSONArray(listOf("auto", "local", "youtube", "youtube_music", "spotify")))
                    })
                })
            })
        })
        put(JSONObject().apply {
            put("name", "control_music")
            put("description", "Control currently playing music.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("action", JSONObject().apply {
                        put("type", "STRING")
                        put("enum", JSONArray(listOf("pause", "resume", "next", "previous", "stop")))
                    })
                })
                put("required", JSONArray().put("action"))
            })
        })
        put(JSONObject().apply {
            put("name", "search_web")
            put("description", "Search Google or YouTube for a query.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("query", JSONObject().apply { put("type", "STRING") })
                    put("target", JSONObject().apply {
                        put("type", "STRING")
                        put("enum", JSONArray(listOf("google", "youtube")))
                    })
                })
                put("required", JSONArray().put("query"))
            })
        })
        put(JSONObject().apply {
            put("name", "list_apps")
            put("description", "List installed apps on the user's phone.")
            put("parameters", JSONObject().apply { put("type", "OBJECT") })
        })
        put(JSONObject().apply {
            put("name", "list_music")
            put("description", "List local audio tracks stored on the user's phone.")
            put("parameters", JSONObject().apply { put("type", "OBJECT") })
        })
    }

    companion object {
        internal fun mapToolCall(
            toolName: String,
            args: JSONObject,
            installedApps: List<AppInfo>,
            customAliases: Map<String, String>,
            engineLabel: String,
            suggestedReply: String? = null
        ): BrainDecision {
            return when (toolName.lowercase()) {
                "open_app" -> {
                    val query = args.optString("app_name").ifBlank { args.optString("app") }
                    val best = AppMatcher.findBestMatches(query, installedApps, customAliases, limit = 1).firstOrNull()
                    BrainDecision(
                        command = AssistantCommand.OpenApp(
                            appQuery = query,
                            resolvedPackageName = best?.takeIf { it.score >= 0.55 }?.app?.packageName,
                            resolvedAppName = best?.takeIf { it.score >= 0.55 }?.app?.label
                        ),
                        debugCall = "open_app(\"${best?.takeIf { it.score >= 0.55 }?.app?.label ?: query}\")",
                        engineLabel = engineLabel,
                        suggestedReply = suggestedReply
                    )
                }

                "play_music" -> {
                    val q = args.optString("query").trim().takeIf { it.isNotEmpty() }
                    val platform = when (args.optString("platform").lowercase()) {
                        "local" -> MusicPlatform.LOCAL
                        "youtube" -> MusicPlatform.YOUTUBE
                        "youtube_music" -> MusicPlatform.YOUTUBE_MUSIC
                        "spotify" -> MusicPlatform.SPOTIFY
                        else -> MusicPlatform.AUTO
                    }
                    BrainDecision(
                        command = AssistantCommand.PlayMusic(query = q, platform = platform),
                        debugCall = "play_music(${q?.let { "\"$it\"" } ?: ""})",
                        engineLabel = engineLabel,
                        suggestedReply = suggestedReply
                    )
                }

                "control_music" -> {
                    val action = when (args.optString("action").lowercase()) {
                        "pause" -> MusicControlAction.PAUSE
                        "resume" -> MusicControlAction.RESUME
                        "next" -> MusicControlAction.NEXT
                        "previous" -> MusicControlAction.PREVIOUS
                        else -> MusicControlAction.STOP
                    }
                    BrainDecision(
                        command = AssistantCommand.ControlMusic(action),
                        debugCall = "control_music(\"${action.name.lowercase()}\")",
                        engineLabel = engineLabel,
                        suggestedReply = suggestedReply
                    )
                }

                "search_web" -> {
                    val q = args.optString("query").trim()
                    val target = if (args.optString("target").equals("youtube", ignoreCase = true)) {
                        SearchTarget.YOUTUBE
                    } else {
                        SearchTarget.GOOGLE
                    }
                    BrainDecision(
                        command = AssistantCommand.SearchWeb(query = q, target = target),
                        debugCall = "search_web(\"$q\", target=\"${target.name.lowercase()}\")",
                        engineLabel = engineLabel,
                        suggestedReply = suggestedReply
                    )
                }

                "list_apps" -> BrainDecision(
                    command = AssistantCommand.ListApps(),
                    debugCall = "list_apps()",
                    engineLabel = engineLabel
                )

                "list_music" -> BrainDecision(
                    command = AssistantCommand.ListMusic(),
                    debugCall = "list_music()",
                    engineLabel = engineLabel
                )

                else -> BrainDecision(
                    command = AssistantCommand.ReplyOnly(
                        suggestedReply?.takeIf { it.isNotBlank() } ?: "أهلاً بيك! تحب أساعدك في إيه؟"
                    ),
                    debugCall = "reply()",
                    engineLabel = engineLabel
                )
            }
        }
    }
}
