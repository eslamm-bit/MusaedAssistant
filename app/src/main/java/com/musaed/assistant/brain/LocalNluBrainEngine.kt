package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantCommand
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.BrainDecision
import com.musaed.assistant.model.MusicControlAction
import com.musaed.assistant.model.MusicPlatform
import com.musaed.assistant.model.SearchTarget

interface BrainEngine {
    suspend fun process(
        userText: String,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>,
        customAliases: Map<String, String>
    ): BrainDecision
}

class LocalNluBrainEngine : BrainEngine {

    private val engineLabel = "محلي مجاني"

    private val fillerPrefixes = listOf(
        "لو سمحت", "من فضلك", "بعد اذنك", "ممكن", "تقدر", "عايزك", "عايز",
        "عاوزك", "عاوز", "نفسي", "بقولك", "يا مساعد", "يا صاحبي", "يا باشا",
        "please", "can you", "could you", "hey assistant", "hey", "ok", "okay"
    )

    private val musicKeywords = setOf(
        "اغنيه", "اغاني", "موسيقي", "مزيكا", "موزيكا", "مهرجان", "مهرجانات",
        "تراك", "تراكات", "نشيد", "انشوده", "قران", "سوره", "تلاوه",
        "song", "songs", "music", "track", "audio", "mp3"
    )

    private val genericMusicWords = setOf(
        "اغنيه", "اغاني", "موسيقي", "مزيكا", "موزيكا", "اي اغنيه", "اي حاجه",
        "حاجه", "اي موسيقي", "اي مزيكا", "song", "music", "anything", "random"
    )

    private val appKeywords = setOf(
        "تطبيق", "برنامج", "ابلكيشن", "ابليكيشن", "اب", "app", "application"
    )

    override suspend fun process(
        userText: String,
        installedApps: List<AppInfo>,
        localTracks: List<AudioTrack>,
        customAliases: Map<String, String>
    ): BrainDecision {
        val rawTrimmed = userText.trim()
        val norm = stripFillers(ArabicTextUtils.normalize(rawTrimmed))

        if (norm.isEmpty()) {
            return BrainDecision(
                command = AssistantCommand.ReplyOnly("اكتبلي أو قولي بالمايك تحب أعمل إيه؟ مثلاً: \"افتح الواتس\" أو \"شغل أغنية\"."),
                debugCall = "reply()",
                engineLabel = engineLabel
            )
        }

        // 1. Greetings & courtesy
        if (isGreeting(norm)) {
            return BrainDecision(
                command = AssistantCommand.ReplyOnly(
                    "أهلاً بيك! أنا جاهز أساعدك. قولي افتح تطبيق معين، شغّل أغنية، أو ابحث عن حاجة."
                ),
                debugCall = "reply(\"greeting\")",
                engineLabel = engineLabel
            )
        }
        if (isThanks(norm)) {
            return BrainDecision(
                command = AssistantCommand.ReplyOnly("العفو! لو احتجت حاجة تانية قولي فوراً."),
                debugCall = "reply(\"thanks\")",
                engineLabel = engineLabel
            )
        }

        // 2. Help
        if (isHelpRequest(norm)) {
            return BrainDecision(
                command = AssistantCommand.ShowHelp,
                debugCall = "show_help()",
                engineLabel = engineLabel
            )
        }

        // 3. List installed apps or local music
        if (isListAppsRequest(norm)) {
            return BrainDecision(
                command = AssistantCommand.ListApps(),
                debugCall = "list_apps()",
                engineLabel = engineLabel
            )
        }
        if (isListMusicRequest(norm)) {
            return BrainDecision(
                command = AssistantCommand.ListMusic(),
                debugCall = "list_music()",
                engineLabel = engineLabel
            )
        }

        // 4. Music playback control (pause, resume, next, previous, stop)
        detectMusicControl(norm)?.let { action ->
            return BrainDecision(
                command = AssistantCommand.ControlMusic(action),
                debugCall = "control_music(\"${action.name.lowercase()}\")",
                engineLabel = engineLabel
            )
        }

        // 5. Web / YouTube search
        detectSearch(norm)?.let { (query, target) ->
            return BrainDecision(
                command = AssistantCommand.SearchWeb(query = query, target = target),
                debugCall = "search_web(\"$query\", target=\"${target.name.lowercase()}\")",
                engineLabel = engineLabel
            )
        }

        // 6. Explicit Play Music verbs ("اسمع ...", "سمعني ...", "حط اغنية ...")
        extractAfterPrefixes(
            norm,
            listOf("سمعني", "اسمع", "شغلنا", "شغلي", "حط", "هات اغنيه", "listen to", "play")
        )?.let { tail ->
            val (cleanTail, platform) = extractPlatformHint(tail)
            // Note: "play" / "شغلي" might still be followed by an app name if user said "شغلي واتساب"
            val looksMusic = containsAnyWord(cleanTail, musicKeywords) || platform != MusicPlatform.AUTO
            if (!looksMusic && (norm.startsWith("شغل") || norm.startsWith("play"))) {
                val appTarget = stripKeywordTokens(cleanTail, appKeywords)
                val appMatches = AppMatcher.findBestMatches(appTarget, installedApps, customAliases, limit = 1)
                if (appMatches.isNotEmpty() && appMatches.first().score >= 0.72) {
                    val best = appMatches.first().app
                    return BrainDecision(
                        command = AssistantCommand.OpenApp(
                            appQuery = appTarget,
                            resolvedPackageName = best.packageName,
                            resolvedAppName = best.label
                        ),
                        debugCall = "open_app(\"${best.label}\")",
                        engineLabel = engineLabel
                    )
                }
            }

            val musicQuery = cleanMusicQuery(cleanTail)
            return BrainDecision(
                command = AssistantCommand.PlayMusic(query = musicQuery, platform = platform),
                debugCall = if (musicQuery == null) {
                    "play_music(platform=\"${platform.name.lowercase()}\")"
                } else {
                    "play_music(\"$musicQuery\", platform=\"${platform.name.lowercase()}\")"
                },
                engineLabel = engineLabel
            )
        }

        // 7. Explicit Open App verbs ("افتح ...", "ادخل علي ...", "open ...", "launch ...")
        extractAfterPrefixes(
            norm,
            listOf(
                "افتحلي", "افتح لي", "افتح", "شغل تطبيق", "شغل برنامج", "شغل ابلكيشن",
                "ادخل علي", "ادخل في", "خش علي", "روح علي", "هات تطبيق", "هات برنامج",
                "open", "launch", "start"
            )
        )?.let { tail ->
            val (tailNoPlatform, platform) = extractPlatformHint(tail)
            if (containsAnyWord(tailNoPlatform, musicKeywords) && !containsAnyWord(tailNoPlatform, appKeywords)) {
                val musicQuery = cleanMusicQuery(tailNoPlatform)
                return BrainDecision(
                    command = AssistantCommand.PlayMusic(query = musicQuery, platform = platform),
                    debugCall = "play_music(${musicQuery?.let { "\"$it\"" } ?: ""})",
                    engineLabel = engineLabel
                )
            }
            val appQuery = stripKeywordTokens(tail, appKeywords)
            val best = AppMatcher.findBestMatches(appQuery, installedApps, customAliases, limit = 1).firstOrNull()
            return BrainDecision(
                command = AssistantCommand.OpenApp(
                    appQuery = appQuery,
                    resolvedPackageName = best?.takeIf { it.score >= 0.55 }?.app?.packageName,
                    resolvedAppName = best?.takeIf { it.score >= 0.55 }?.app?.label
                ),
                debugCall = "open_app(\"${best?.takeIf { it.score >= 0.55 }?.app?.label ?: appQuery}\")",
                engineLabel = engineLabel
            )
        }

        // 8. Generic "شغل ..." when not caught above (e.g., "شغل عمرو دياب" vs "شغل الواتس")
        extractAfterPrefixes(norm, listOf("شغل"))?.let { tail ->
            val (cleanTail, platform) = extractPlatformHint(tail)
            val cleanForApp = stripKeywordTokens(cleanTail, appKeywords)

            if (containsAnyWord(cleanTail, musicKeywords) || platform != MusicPlatform.AUTO) {
                val musicQuery = cleanMusicQuery(cleanTail)
                return BrainDecision(
                    command = AssistantCommand.PlayMusic(query = musicQuery, platform = platform),
                    debugCall = "play_music(${musicQuery?.let { "\"$it\"" } ?: ""})",
                    engineLabel = engineLabel
                )
            }

            val appMatch = AppMatcher.findBestMatches(cleanForApp, installedApps, customAliases, limit = 1).firstOrNull()
            if (appMatch != null && appMatch.score >= 0.70) {
                return BrainDecision(
                    command = AssistantCommand.OpenApp(
                        appQuery = cleanForApp,
                        resolvedPackageName = appMatch.app.packageName,
                        resolvedAppName = appMatch.app.label
                    ),
                    debugCall = "open_app(\"${appMatch.app.label}\")",
                    engineLabel = engineLabel
                )
            }

            val trackMatch = AppMatcher.findBestTracks(cleanTail, localTracks, limit = 1).firstOrNull()
            if (trackMatch != null && trackMatch.score >= 0.55) {
                return BrainDecision(
                    command = AssistantCommand.PlayMusic(query = cleanTail, platform = MusicPlatform.LOCAL),
                    debugCall = "play_music(\"$cleanTail\")",
                    engineLabel = engineLabel
                )
            }

            val musicQuery = cleanMusicQuery(cleanTail)
            return BrainDecision(
                command = AssistantCommand.PlayMusic(query = musicQuery, platform = platform),
                debugCall = "play_music(${musicQuery?.let { "\"$it\"" } ?: ""})",
                engineLabel = engineLabel
            )
        }

        // 9. Direct mention of an app name or song name without a verb (e.g., "واتساب" or "الكاميرا")
        val directAppQuery = stripKeywordTokens(norm, appKeywords)
        val directApp = AppMatcher.findBestMatches(directAppQuery, installedApps, customAliases, limit = 1).firstOrNull()
        if (directApp != null && directApp.score >= 0.78) {
            return BrainDecision(
                command = AssistantCommand.OpenApp(
                    appQuery = directAppQuery,
                    resolvedPackageName = directApp.app.packageName,
                    resolvedAppName = directApp.app.label
                ),
                debugCall = "open_app(\"${directApp.app.label}\")",
                engineLabel = engineLabel
            )
        }

        if (containsAnyWord(norm, musicKeywords)) {
            val (cleanTail, platform) = extractPlatformHint(norm)
            val musicQuery = cleanMusicQuery(cleanTail)
            return BrainDecision(
                command = AssistantCommand.PlayMusic(query = musicQuery, platform = platform),
                debugCall = "play_music(${musicQuery?.let { "\"$it\"" } ?: ""})",
                engineLabel = engineLabel
            )
        }

        val directTrack = AppMatcher.findBestTracks(norm, localTracks, limit = 1).firstOrNull()
        if (directTrack != null && directTrack.score >= 0.78) {
            return BrainDecision(
                command = AssistantCommand.PlayMusic(query = norm, platform = MusicPlatform.LOCAL),
                debugCall = "play_music(\"$norm\")",
                engineLabel = engineLabel
            )
        }

        // 10. Friendly fallback with concrete examples
        return BrainDecision(
            command = AssistantCommand.ReplyOnly(
                "مش متأكد قصدك إيه بالظبط من \"$rawTrimmed\".\n" +
                    "جرب مثلاً تقولي:\n" +
                    "• افتح الواتساب\n" +
                    "• شغل أغنية / شغل تملي معاك\n" +
                    "• دور على حالة الطقس\n" +
                    "• إيه التطبيقات المتاحة؟"
            ),
            debugCall = "reply(\"clarify\")",
            engineLabel = engineLabel
        )
    }

    private fun stripFillers(norm: String): String {
        var current = norm
        var changed = true
        while (changed) {
            changed = false
            for (filler in fillerPrefixes) {
                if (current == filler) return ""
                if (current.startsWith("$filler ")) {
                    current = current.removePrefix("$filler").trim()
                    changed = true
                }
            }
            // Also strip conversational trailing fillers like "لو سمحت"
            for (filler in listOf("لو سمحت", "من فضلك", "بعد اذنك", "please")) {
                if (current.endsWith(" $filler")) {
                    current = current.removeSuffix(filler).trim()
                    changed = true
                }
            }
        }
        return current
    }

    private fun isGreeting(norm: String): Boolean {
        val greetings = setOf(
            "اهلا", "اهلا وسهلا", "السلام عليكم", "سلام عليكم", "ازيك", "ازيك يا مساعد",
            "عامل ايه", "اخبارك", "صباح الخير", "مساء الخير", "هاي", "هلو", "مرحبا",
            "hi", "hello", "hey", "good morning", "good evening"
        )
        return norm in greetings
    }

    private fun isThanks(norm: String): Boolean {
        val thanks = setOf("شكرا", "شكرا جدا", "متشكر", "تسلم", "يعطيك العافيه", "thanks", "thank you")
        return norm in thanks
    }

    private fun isHelpRequest(norm: String): Boolean {
        val patterns = listOf(
            "تقدر تعمل ايه", "بتعمل ايه", "ايه اللي تقدر تعمله", "ساعدني", "مساعده",
            "اوامر", "الاوامر", "ازاي استخدمك", "what can you do", "help", "commands"
        )
        return patterns.any { norm == it || norm.contains(it) }
    }

    private fun isListAppsRequest(norm: String): Boolean {
        val patterns = listOf(
            "ايه التطبيقات", "التطبيقات المتاحه", "التطبيقات اللي عندي", "عرض التطبيقات",
            "وريني التطبيقات", "كل التطبيقات", "ايه البرامج", "list apps", "show apps", "my apps"
        )
        return patterns.any { norm.contains(it) }
    }

    private fun isListMusicRequest(norm: String): Boolean {
        val patterns = listOf(
            "ايه الاغاني", "الاغاني اللي عندي", "الاغاني المتاحه", "عرض الاغاني",
            "وريني الاغاني", "قائمه الاغاني", "الموسيقي اللي عندي", "list music", "show songs", "my songs"
        )
        return patterns.any { norm.contains(it) }
    }

    private fun detectMusicControl(norm: String): MusicControlAction? {
        val pausePhrases = listOf(
            "وقف الاغنيه", "وقف الموسيقي", "وقف المزيكا", "ايقاف الاغنيه", "ايقاف مؤقت",
            "pause", "pause music", "وقف الصوت"
        )
        if (pausePhrases.any { norm == it || norm.startsWith(it) } || norm == "وقف" || norm == "اسكت") {
            return MusicControlAction.PAUSE
        }

        val stopPhrases = listOf(
            "اقفل الاغنيه", "اقفل الموسيقي", "اقفل المزيكا", "اطفي الاغنيه", "كفايه اغاني",
            "stop music", "stop playing", "stop song"
        )
        if (stopPhrases.any { norm == it || norm.startsWith(it) } || norm == "كفايه") {
            return MusicControlAction.STOP
        }

        val resumePhrases = listOf(
            "كمل الاغنيه", "كمل المزيكا", "كمل الموسيقي", "شغل الاغنيه تاني", "استئناف",
            "كمل", "resume", "continue playing", "unpause"
        )
        if (resumePhrases.any { norm == it }) {
            return MusicControlAction.RESUME
        }

        val nextPhrases = listOf(
            "الاغنيه اللي بعدها", "اللي بعده", "اللي بعدها", "التالي", "تخطي", "غير الاغنيه",
            "هات اللي بعده", "next", "next song", "skip", "next track"
        )
        if (nextPhrases.any { norm == it || norm.contains(it) }) {
            return MusicControlAction.NEXT
        }

        val prevPhrases = listOf(
            "الاغنيه اللي قبلها", "اللي قبله", "اللي قبلها", "السابق", "رجع الاغنيه",
            "previous", "prev", "previous song", "back track"
        )
        if (prevPhrases.any { norm == it || norm.contains(it) }) {
            return MusicControlAction.PREVIOUS
        }

        return null
    }

    private fun detectSearch(norm: String): Pair<String, SearchTarget>? {
        val searchPrefixes = listOf(
            "دورلي علي", "دور علي", "ابحث عن", "ابحثلي عن", "سيرش علي", "سيرش عن",
            "اعمل بحث عن", "search for", "search about", "search", "google"
        )
        val tail = extractAfterPrefixes(norm, searchPrefixes) ?: return null
        if (tail.isBlank()) return null

        val youtubeHints = listOf("علي يوتيوب", "في يوتيوب", "باليوتيوب", "on youtube", "in youtube", "youtube")
        for (hint in youtubeHints) {
            if (tail.endsWith(" $hint") || tail.contains(" $hint ")) {
                val clean = tail.replace(hint, "").trim()
                if (clean.isNotBlank()) return clean to SearchTarget.YOUTUBE
            }
        }
        val googleHints = listOf("علي جوجل", "في جوجل", "on google", "in google")
        var clean = tail
        for (hint in googleHints) {
            clean = clean.replace(hint, "").trim()
        }
        return if (clean.isNotBlank()) clean to SearchTarget.GOOGLE else null
    }

    private fun extractAfterPrefixes(norm: String, prefixes: List<String>): String? {
        for (prefix in prefixes.sortedByDescending { it.length }) {
            if (norm == prefix) return ""
            if (norm.startsWith("$prefix ")) {
                return norm.removePrefix(prefix).trim()
            }
        }
        return null
    }

    private fun extractPlatformHint(tail: String): Pair<String, MusicPlatform> {
        val ytMusicHints = listOf("علي يوتيوب ميوزك", "في يوتيوب ميوزك", "on youtube music", "youtube music")
        for (h in ytMusicHints) {
            if (tail.contains(h)) return tail.replace(h, "").trim() to MusicPlatform.YOUTUBE_MUSIC
        }
        val ytHints = listOf("علي يوتيوب", "في يوتيوب", "من يوتيوب", "on youtube", "youtube")
        for (h in ytHints) {
            if (tail.contains(h)) return tail.replace(h, "").trim() to MusicPlatform.YOUTUBE
        }
        val spotifyHints = listOf("علي سبوتيفاي", "في سبوتيفاي", "علي سبوتفاي", "on spotify", "spotify")
        for (h in spotifyHints) {
            if (tail.contains(h)) return tail.replace(h, "").trim() to MusicPlatform.SPOTIFY
        }
        val localHints = listOf("من الموبايل", "علي الموبايل", "من الجهاز", "علي الجهاز", "اوفلاين", "محلي", "offline", "local")
        for (h in localHints) {
            if (tail.contains(h)) return tail.replace(h, "").trim() to MusicPlatform.LOCAL
        }
        return tail to MusicPlatform.AUTO
    }

    private fun cleanMusicQuery(raw: String): String? {
        if (raw.isBlank()) return null
        val cleanedTokens = raw.split(' ')
            .filter { it.isNotBlank() }
            .filterNot { it in setOf("اغنيه", "اغاني", "موسيقي", "مزيكا", "موزيكا", "تراك", "song", "songs", "music", "track", "a", "some", "any", "لي", "ليا") }
        val joined = cleanedTokens.joinToString(" ").trim()
        if (joined.isBlank() || joined in genericMusicWords || joined in setOf("اي حاجه", "حاجه", "حاجة", "random", "anything")) {
            return null
        }
        return joined
    }

    private fun stripKeywordTokens(text: String, keywords: Set<String>): String {
        val tokens = text.split(' ').filter { it.isNotBlank() }
        val filtered = tokens.filterNot { tok ->
            tok in keywords || ArabicTextUtils.stripArabicDefiniteArticle(tok) in keywords
        }
        return if (filtered.isNotEmpty()) filtered.joinToString(" ") else text
    }

    private fun containsAnyWord(text: String, words: Set<String>): Boolean {
        val tokens = text.split(' ').filter { it.isNotBlank() }
        return tokens.any { it in words || ArabicTextUtils.stripArabicDefiniteArticle(it) in words }
    }
}
