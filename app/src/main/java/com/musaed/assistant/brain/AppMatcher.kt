package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AudioTrack
import kotlin.math.max

data class AppMatch(
    val app: AppInfo,
    val score: Double
)

data class TrackMatch(
    val track: AudioTrack,
    val score: Double
)

object AppMatcher {

    /**
     * Built-in Egyptian Arabic / Standard Arabic / English dictionary mapping common
     * app nicknames to target English label keywords and package hints.
     */
    private val aliasEntries: List<AliasEntry> = listOf(
        AliasEntry(
            aliases = listOf("واتس", "واتساب", "وتس", "وتساب", "whatsapp", "whats", "wa"),
            labelKeywords = listOf("whatsapp"),
            packageHints = listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        AliasEntry(
            aliases = listOf("واتس اب للاعمال", "واتساب بزنس", "whatsapp business"),
            labelKeywords = listOf("whatsapp business"),
            packageHints = listOf("com.whatsapp.w4b")
        ),
        AliasEntry(
            aliases = listOf("فيس", "فيسبوك", "فيس بوك", "facebook", "fb"),
            labelKeywords = listOf("facebook"),
            packageHints = listOf("com.facebook.katana", "com.facebook.lite")
        ),
        AliasEntry(
            aliases = listOf("ماسنجر", "مسنجر", "الماسنجر", "messenger"),
            labelKeywords = listOf("messenger"),
            packageHints = listOf("com.facebook.orca", "com.facebook.mlite")
        ),
        AliasEntry(
            aliases = listOf("انستا", "انستجرام", "انستقرام", "instagram", "insta", "ig"),
            labelKeywords = listOf("instagram"),
            packageHints = listOf("com.instagram.android", "com.instagram.lite")
        ),
        AliasEntry(
            aliases = listOf("تليجرام", "تلجرام", "تيليجرام", "telegram", "tg"),
            labelKeywords = listOf("telegram"),
            packageHints = listOf("org.telegram.messenger", "org.telegram.plus")
        ),
        AliasEntry(
            aliases = listOf("تيك توك", "تيكتوك", "تكتوك", "tiktok", "tik tok"),
            labelKeywords = listOf("tiktok"),
            packageHints = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        ),
        AliasEntry(
            aliases = listOf("يوتيوب", "يوتوب", "youtube", "yt"),
            labelKeywords = listOf("youtube"),
            packageHints = listOf("com.google.android.youtube")
        ),
        AliasEntry(
            aliases = listOf("يوتيوب ميوزك", "يوتيوب موسيقي", "يوتيوب اغاني", "youtube music", "yt music"),
            labelKeywords = listOf("yt music", "youtube music"),
            packageHints = listOf("com.google.android.apps.youtube.music")
        ),
        AliasEntry(
            aliases = listOf("سبوتيفاي", "سبوتفاي", "spotify"),
            labelKeywords = listOf("spotify"),
            packageHints = listOf("com.spotify.music")
        ),
        AliasEntry(
            aliases = listOf("انغامي", "anghami"),
            labelKeywords = listOf("anghami"),
            packageHints = listOf("com.anghami")
        ),
        AliasEntry(
            aliases = listOf("ساوند كلاود", "ساوندكلاود", "soundcloud"),
            labelKeywords = listOf("soundcloud"),
            packageHints = listOf("com.soundcloud.android")
        ),
        AliasEntry(
            aliases = listOf("كروم", "جوجل كروم", "متصفح", "chrome", "browser"),
            labelKeywords = listOf("chrome", "browser"),
            packageHints = listOf("com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser")
        ),
        AliasEntry(
            aliases = listOf("جوجل", "غوغل", "google"),
            labelKeywords = listOf("google"),
            packageHints = listOf("com.google.android.googlequicksearchbox")
        ),
        AliasEntry(
            aliases = listOf("خرايط", "خرائط", "مابس", "جي بي اس", "maps", "google maps", "gps"),
            labelKeywords = listOf("maps"),
            packageHints = listOf("com.google.android.apps.maps")
        ),
        AliasEntry(
            aliases = listOf("جيميل", "ايميل", "بريد", "gmail", "email", "mail"),
            labelKeywords = listOf("gmail", "mail"),
            packageHints = listOf("com.google.android.gm")
        ),
        AliasEntry(
            aliases = listOf("كاميرا", "تصوير", "camera", "cam"),
            labelKeywords = listOf("camera", "كاميرا"),
            packageHints = listOf("camera", "com.android.camera", "com.sec.android.app.camera", "com.google.android.GoogleCamera")
        ),
        AliasEntry(
            aliases = listOf("معرض", "استوديو", "ستوديو", "صور", "جاليري", "gallery", "photos"),
            labelKeywords = listOf("photos", "gallery", "صور", "معرض", "الاستوديو"),
            packageHints = listOf("com.google.android.apps.photos", "gallery")
        ),
        AliasEntry(
            aliases = listOf("اعدادات", "ضبط", "settings", "config"),
            labelKeywords = listOf("settings", "الاعدادات", "الضبط"),
            packageHints = listOf("com.android.settings")
        ),
        AliasEntry(
            aliases = listOf("اله حاسبه", "حاسبه", "calculator", "calc"),
            labelKeywords = listOf("calculator", "حاسبه", "الاله الحاسبه"),
            packageHints = listOf("calculator", "com.google.android.calculator", "com.sec.android.app.popupcalculator")
        ),
        AliasEntry(
            aliases = listOf("ساعه", "منبه", "مؤقت", "clock", "alarm", "timer"),
            labelKeywords = listOf("clock", "ساعه", "الساعه"),
            packageHints = listOf("deskclock", "clock", "com.google.android.deskclock")
        ),
        AliasEntry(
            aliases = listOf("تقويم", "نتيجه", "calendar"),
            labelKeywords = listOf("calendar", "تقويم"),
            packageHints = listOf("com.google.android.calendar", "calendar")
        ),
        AliasEntry(
            aliases = listOf("جهات الاتصال", "اسماء", "ارقام", "contacts"),
            labelKeywords = listOf("contacts", "جهات الاتصال", "الاسماء"),
            packageHints = listOf("contacts", "com.google.android.contacts")
        ),
        AliasEntry(
            aliases = listOf("تليفون", "هاتف", "اتصال", "مكالمات", "phone", "dialer"),
            labelKeywords = listOf("phone", "هاتف", "الهاتف", "الاتصال"),
            packageHints = listOf("dialer", "com.google.android.dialer", "com.samsung.android.dialer")
        ),
        AliasEntry(
            aliases = listOf("رسايل", "رسائل", "مسجات", "messages", "sms"),
            labelKeywords = listOf("messages", "الرسائل"),
            packageHints = listOf("messaging", "com.google.android.apps.messaging", "mms")
        ),
        AliasEntry(
            aliases = listOf("ملفات", "مدير الملفات", "files", "file manager"),
            labelKeywords = listOf("files", "ملفات", "ملفاتي", "مدير الملفات"),
            packageHints = listOf("documentsui", "files", "com.google.android.apps.nbu.files", "myfiles")
        ),
        AliasEntry(
            aliases = listOf("متجر", "بلاي ستور", "جوجل بلاي", "play store", "store"),
            labelKeywords = listOf("play store", "متجر play"),
            packageHints = listOf("com.android.vending")
        ),
        AliasEntry(
            aliases = listOf("تويتر", "اكس", "twitter", "x"),
            labelKeywords = listOf("x", "twitter"),
            packageHints = listOf("com.twitter.android")
        ),
        AliasEntry(
            aliases = listOf("سناب", "سناب شات", "سنابشات", "snapchat", "snap"),
            labelKeywords = listOf("snapchat"),
            packageHints = listOf("com.snapchat.android")
        ),
        AliasEntry(
            aliases = listOf("لينكدان", "لينكد ان", "linkedin"),
            labelKeywords = listOf("linkedin"),
            packageHints = listOf("com.linkedin.android")
        ),
        AliasEntry(
            aliases = listOf("اوبر", "uber"),
            labelKeywords = listOf("uber"),
            packageHints = listOf("com.ubercab")
        ),
        AliasEntry(
            aliases = listOf("اندرايف", "ان درايف", "indrive"),
            labelKeywords = listOf("indrive"),
            packageHints = listOf("sinet.startup.inDriver")
        ),
        AliasEntry(
            aliases = listOf("كريم", "careem"),
            labelKeywords = listOf("careem"),
            packageHints = listOf("com.careem.acma")
        ),
        AliasEntry(
            aliases = listOf("طلبات", "talabat"),
            labelKeywords = listOf("talabat"),
            packageHints = listOf("com.talabat")
        ),
        AliasEntry(
            aliases = listOf("انستاباي", "انستا باي", "instapay"),
            labelKeywords = listOf("instapay"),
            packageHints = listOf("com.egyptianbanks.instapay")
        ),
        AliasEntry(
            aliases = listOf("ملاحظات", "نوتس", "كيب", "notes", "keep"),
            labelKeywords = listOf("keep", "notes", "ملاحظات", "الملاحظات"),
            packageHints = listOf("com.google.android.keep", "notes")
        ),
        AliasEntry(
            aliases = listOf("ديسكورد", "discord"),
            labelKeywords = listOf("discord"),
            packageHints = listOf("com.discord")
        ),
        AliasEntry(
            aliases = listOf("نتفلكس", "نتفليكس", "netflix"),
            labelKeywords = listOf("netflix"),
            packageHints = listOf("com.netflix.mediaclient")
        ),
        AliasEntry(
            aliases = listOf("شاهد", "shahid"),
            labelKeywords = listOf("shahid", "شاهد"),
            packageHints = listOf("net.mbc.shahid")
        )
    )

    fun findBestMatches(
        rawQuery: String,
        installedApps: List<AppInfo>,
        customAliases: Map<String, String> = emptyMap(),
        limit: Int = 5
    ): List<AppMatch> {
        val normQuery = normalizeAppQuery(rawQuery)
        if (normQuery.isEmpty() || installedApps.isEmpty()) return emptyList()

        // 1. Check user custom aliases first (alias -> packageName or app label)
        customAliases.entries.firstOrNull { (alias, _) ->
            normalizeAppQuery(alias) == normQuery
        }?.let { (_, target) ->
            installedApps.firstOrNull {
                it.packageName.equals(target, ignoreCase = true) ||
                    ArabicTextUtils.normalize(it.label) == ArabicTextUtils.normalize(target)
            }?.let { matched ->
                return listOf(AppMatch(matched, 1.0))
            }
        }

        // 2. Collect expanded alias hints if query matches any dictionary entry
        val matchedAliasEntries = aliasEntries.filter { entry ->
            entry.aliases.any { alias ->
                val normAlias = ArabicTextUtils.normalize(alias)
                normAlias == normQuery ||
                    (normQuery.length >= 3 && (normAlias.contains(normQuery) || normQuery.contains(normAlias))) ||
                    ArabicTextUtils.levenshteinSimilarity(normAlias, normQuery) >= 0.82
            }
        }

        val scored = installedApps.map { app ->
            val score = scoreApp(normQuery, app, matchedAliasEntries)
            AppMatch(app, score)
        }.filter { it.score >= 0.45 }
            .sortedByDescending { it.score }

        return scored.take(limit)
    }

    private fun scoreApp(
        normQuery: String,
        app: AppInfo,
        matchedAliasEntries: List<AliasEntry>
    ): Double {
        val normLabel = ArabicTextUtils.normalize(app.label)
        val normLabelNoAl = ArabicTextUtils.stripArabicDefiniteArticle(normLabel)
        val pkgLower = app.packageName.lowercase()

        var best = 0.0

        // Direct label exact or prefix/contains match
        if (normLabel == normQuery || normLabelNoAl == normQuery) {
            best = max(best, 1.0)
        } else if (normLabel.startsWith(normQuery) || normLabelNoAl.startsWith(normQuery)) {
            best = max(best, 0.90)
        } else if (normQuery.length >= 3 && normLabel.contains(normQuery)) {
            best = max(best, 0.84)
        } else {
            // Token and fuzzy similarity on label
            val sim = max(
                ArabicTextUtils.levenshteinSimilarity(normQuery, normLabel),
                ArabicTextUtils.levenshteinSimilarity(normQuery, normLabelNoAl)
            )
            if (sim >= 0.65) {
                best = max(best, sim * 0.9)
            }
            val labelTokens = normLabel.split(' ').filter { it.isNotBlank() }
            val queryTokens = normQuery.split(' ').filter { it.isNotBlank() }
            for (qt in queryTokens) {
                for (lt in labelTokens) {
                    if (qt == lt) best = max(best, 0.85)
                    else {
                        val tokenSim = ArabicTextUtils.levenshteinSimilarity(qt, lt)
                        if (tokenSim >= 0.78) best = max(best, tokenSim * 0.82)
                    }
                }
            }
        }

        // Package name segment match (e.g., query "whatsapp" matches "com.whatsapp")
        val pkgTokens = pkgLower.split('.').filter { it !in setOf("com", "org", "net", "app", "android", "google", "sec") }
        for (pt in pkgTokens) {
            if (pt == normQuery) best = max(best, 0.92)
            else if (normQuery.length >= 4 && pt.contains(normQuery)) best = max(best, 0.78)
        }

        // Built-in bilingual alias match
        for (entry in matchedAliasEntries) {
            if (entry.packageHints.any { hint -> pkgLower == hint || pkgLower.contains(hint) }) {
                best = max(best, 0.96)
            }
            if (entry.labelKeywords.any { kw ->
                    val nkw = ArabicTextUtils.normalize(kw)
                    normLabel == nkw || normLabel.contains(nkw)
                }
            ) {
                best = max(best, 0.91)
            }
        }

        return best
    }

    fun normalizeAppQuery(rawQuery: String): String {
        val norm = ArabicTextUtils.normalize(rawQuery)
        val tokens = norm.split(' ').filter { it.isNotBlank() }
            .map { ArabicTextUtils.stripArabicDefiniteArticle(it) }
        return tokens.joinToString(" ").trim()
    }

    fun findBestTracks(
        rawQuery: String,
        tracks: List<AudioTrack>,
        limit: Int = 5
    ): List<TrackMatch> {
        val normQuery = ArabicTextUtils.normalize(rawQuery)
        if (normQuery.isEmpty() || tracks.isEmpty()) return emptyList()

        val queryTokens = normQuery.split(' ').filter { it.isNotBlank() }
            .map { ArabicTextUtils.stripArabicDefiniteArticle(it) }

        return tracks.map { track ->
            val normTitle = ArabicTextUtils.normalize(track.title)
            val normArtist = ArabicTextUtils.normalize(track.artist)
            val combined = "$normTitle $normArtist".trim()

            var score = 0.0
            if (normTitle == normQuery || combined == normQuery) {
                score = 1.0
            } else if (normTitle.contains(normQuery) || normArtist.contains(normQuery)) {
                score = 0.88
            } else {
                val targetTokens = combined.split(' ').filter { it.isNotBlank() }
                    .map { ArabicTextUtils.stripArabicDefiniteArticle(it) }
                var matchedTokens = 0.0
                for (qt in queryTokens) {
                    val bestTokenSim = targetTokens.maxOfOrNull { tt ->
                        if (tt == qt || tt.contains(qt)) 1.0
                        else ArabicTextUtils.levenshteinSimilarity(qt, tt)
                    } ?: 0.0
                    if (bestTokenSim >= 0.72) {
                        matchedTokens += bestTokenSim
                    }
                }
                if (queryTokens.isNotEmpty()) {
                    score = (matchedTokens / queryTokens.size.toDouble()) * 0.85
                }
                score = max(score, ArabicTextUtils.levenshteinSimilarity(normQuery, normTitle) * 0.85)
            }
            TrackMatch(track, score)
        }.filter { it.score >= 0.42 }
            .sortedByDescending { it.score }
            .take(limit)
    }

    private data class AliasEntry(
        val aliases: List<String>,
        val labelKeywords: List<String>,
        val packageHints: List<String>
    )
}
