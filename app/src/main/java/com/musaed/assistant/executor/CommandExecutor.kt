package com.musaed.assistant.executor

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantCommand
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.BrainDecision
import com.musaed.assistant.model.ExecutionResult
import com.musaed.assistant.model.SearchTarget

class CommandExecutor(
    private val context: Context,
    private val appLauncher: AppLauncherExecutor,
    private val musicPlayer: MusicPlayerManager
) {

    fun execute(
        decision: BrainDecision,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>,
        customAliases: Map<String, String>
    ): ExecutionResult {
        val cmd = decision.command
        val result = when (cmd) {
            is AssistantCommand.OpenApp -> {
                appLauncher.resolveAndLaunch(
                    appQuery = cmd.appQuery,
                    resolvedPackageName = cmd.resolvedPackageName,
                    resolvedAppName = cmd.resolvedAppName,
                    installedApps = installedApps,
                    customAliases = customAliases
                )
            }

            is AssistantCommand.PlayMusic -> {
                musicPlayer.playMusic(
                    query = cmd.query,
                    platform = cmd.platform,
                    cachedTracks = localTracks
                )
            }

            is AssistantCommand.ControlMusic -> {
                musicPlayer.control(cmd.action)
            }

            is AssistantCommand.SearchWeb -> {
                executeWebSearch(cmd.query, cmd.target)
            }

            is AssistantCommand.ListApps -> {
                if (installedApps.isEmpty()) {
                    ExecutionResult(false, "ملقتش تطبيقات متاحة للفتح على الجهاز.")
                } else {
                    ExecutionResult(
                        success = true,
                        replyMessage = "لقيت **${installedApps.size}** تطبيق على موبايلك. اضغط على أي واحد لفتحه:",
                        apps = installedApps.take(30)
                    )
                }
            }

            is AssistantCommand.ListMusic -> {
                if (!musicPlayer.hasAudioPermission()) {
                    ExecutionResult(
                        success = false,
                        replyMessage = "محتاج إذن الوصول للملفات الصوتية الأول عشان أشوف الأغاني المحفوظة على الموبايل."
                    )
                } else if (localTracks.isEmpty()) {
                    ExecutionResult(
                        success = false,
                        replyMessage = "ملقتش ملفات أغاني محفوظة على ذاكرة الموبايل حالياً، بس تقدر تقولي \"شغل [اسم الأغنية] على يوتيوب\"."
                    )
                } else {
                    ExecutionResult(
                        success = true,
                        replyMessage = "لقيت **${localTracks.size}** مقطع صوتي على الموبايل. اضغط على أي أغنية لتشغيلها:",
                        tracks = localTracks.take(25)
                    )
                }
            }

            is AssistantCommand.ShowHelp -> {
                ExecutionResult(
                    success = true,
                    replyMessage = buildString {
                        append("أقدر أساعدك في النسخة دي بدون أي تكلفة:\n")
                        append("• **فتح التطبيقات:** \"افتح الواتس\"، \"شغل يوتيوب\"، \"افتح الكاميرا\"\n")
                        append("• **تشغيل الأغاني:** \"شغل أغنية\"، \"اسمع عمرو دياب\"، \"شغل تامر حسني على يوتيوب\"\n")
                        append("• **التحكم في المشغّل:** \"وقف الأغنية\"، \"كمل\"، \"اللي بعدها\"، \"اللي قبلها\"\n")
                        append("• **البحث:** \"دور على أخبار الذكاء الاصطناعي\"، \"ابحث عن قرآن في يوتيوب\"\n")
                        append("• **استكشاف الجهاز:** \"إيه التطبيقات المتاحة؟\"، \"إيه الأغاني اللي عندي؟\"\n\n")
                        append("💡 تقدر تكتب أو تضغط على زرار المايك وتتكلم بالعامية المصرية.")
                    }
                )
            }

            is AssistantCommand.ReplyOnly -> {
                ExecutionResult(
                    success = true,
                    replyMessage = cmd.message
                )
            }
        }

        return result.copy(
            commandChip = decision.debugCall,
            replyMessage = if (result.success && !decision.suggestedReply.isNullOrBlank() && cmd !is AssistantCommand.ReplyOnly) {
                decision.suggestedReply
            } else {
                result.replyMessage
            }
        )
    }

    private fun executeWebSearch(query: String, target: SearchTarget): ExecutionResult {
        if (query.isBlank()) {
            return ExecutionResult(false, "قولي تحب أدور على إيه بالظبط.")
        }

        return if (target == SearchTarget.YOUTUBE) {
            val ytUrl = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ytUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(intent)
                ExecutionResult(true, "فتحتلك البحث عن \"$query\" على يوتيوب.")
            }.getOrElse {
                ExecutionResult(false, "مقدرتش أفتح يوتيوب للبحث.")
            }
        } else {
            val webIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackBrowser = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                if (webIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(webIntent)
                } else {
                    context.startActivity(fallbackBrowser)
                }
                ExecutionResult(true, "عملتلك بحث عن \"$query\".")
            }.getOrElse {
                ExecutionResult(false, "مقدرتش أفتح المتصفح للبحث.")
            }
        }
    }
}
