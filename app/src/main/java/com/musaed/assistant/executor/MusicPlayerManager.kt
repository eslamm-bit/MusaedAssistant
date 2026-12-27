package com.musaed.assistant.executor

import android.Manifest
import android.app.SearchManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.musaed.assistant.brain.AppMatcher
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.ExecutionResult
import com.musaed.assistant.model.MusicControlAction
import com.musaed.assistant.model.MusicPlatform
import com.musaed.assistant.model.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MusicPlayerManager(private val context: Context) {

    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var queue: List<AudioTrack> = emptyList()
    private var currentIndex: Int = -1

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun scanLocalTracks(): List<AudioTrack> {
        if (!hasAudioPermission()) return emptyList()

        val tracks = mutableListOf<AudioTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.IS_MUSIC
        )
        val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf("10000")
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)

                while (cursor.moveToNext()) {
                    val isMusic = if (isMusicCol >= 0) cursor.getInt(isMusicCol) != 0 else true
                    if (!isMusic) continue

                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.trim().orEmpty().ifBlank { "ملف صوتي" }
                    val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "فنان غير معروف" else rawArtist
                    val album = cursor.getString(albumCol)?.trim().orEmpty()
                    val duration = cursor.getLong(durationCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

                    tracks.add(
                        AudioTrack(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = duration,
                            contentUriString = uri.toString()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Return whatever was collected safely
        }
        return tracks
    }

    fun playMusic(query: String?, platform: MusicPlatform, cachedTracks: List<AudioTrack>): ExecutionResult {
        val cleanQuery = query?.trim()?.takeIf { it.isNotEmpty() }

        // Explicit external platform requested
        when (platform) {
            MusicPlatform.YOUTUBE -> return openYouTubeMusicOrVideo(cleanQuery, preferMusicApp = false)
            MusicPlatform.YOUTUBE_MUSIC -> return openYouTubeMusicOrVideo(cleanQuery, preferMusicApp = true)
            MusicPlatform.SPOTIFY -> return openSpotifySearch(cleanQuery)
            MusicPlatform.LOCAL, MusicPlatform.AUTO -> Unit
        }

        val tracks = if (cachedTracks.isNotEmpty()) cachedTracks else scanLocalTracks()

        if (tracks.isNotEmpty()) {
            if (cleanQuery == null) {
                // Play first/shuffled queue
                val shuffled = tracks.shuffled()
                return if (playQueueAt(shuffled, 0)) {
                    val track = shuffled.first()
                    ExecutionResult(
                        success = true,
                        replyMessage = "شغّلتلك من الموبايل: **${track.title}** (${track.artist})."
                    )
                } else {
                    ExecutionResult(success = false, replyMessage = "مقدرتش أشغّل الملف الصوتي من الجهاز.")
                }
            }

            val matches = AppMatcher.findBestTracks(cleanQuery, tracks, limit = 5)
            val best = matches.firstOrNull()
            if (best != null && best.score >= 0.50) {
                val startIdx = tracks.indexOfFirst { it.id == best.track.id }.coerceAtLeast(0)
                return if (playQueueAt(tracks, startIdx)) {
                    ExecutionResult(
                        success = true,
                        replyMessage = "شغّلتلك **${best.track.title}** (${best.track.artist}) من مكتبة الموبايل."
                    )
                } else {
                    ExecutionResult(success = false, replyMessage = "حصل خطأ أثناء تشغيل الأغنية.")
                }
            }
        }

        // If LOCAL explicitly requested and nothing found
        if (platform == MusicPlatform.LOCAL) {
            val permHint = if (!hasAudioPermission()) {
                " محتاج الأول إذن الوصول للملفات الصوتية من الزرار أو الإعدادات."
            } else {
                " ملقتش أغنية مطابقة على الموبايل."
            }
            return ExecutionResult(
                success = false,
                replyMessage = "مش لاقي \"$cleanQuery\" على الموبايل.$permHint"
            )
        }

        // AUTO fallback to YouTube / generic music player when not found locally
        return if (cleanQuery != null) {
            openSmartExternalMusic(cleanQuery)
        } else {
            val permNote = if (!hasAudioPermission()) {
                "مفيش إذن لقراءة أغاني الموبايل حالياً، فتحتلك البحث أو تطبيق موسيقى خارجي."
            } else {
                "مفيش أغاني محفوظة على الموبايل، جرب تفتح تطبيق موسيقى أو تقولي اسم أغنية أشغلهالك من يوتيوب."
            }
            openGenericMusicApp() ?: ExecutionResult(success = false, replyMessage = permNote)
        }
    }

    fun playSpecificTrack(track: AudioTrack, allTracks: List<AudioTrack>): ExecutionResult {
        val list = if (allTracks.isNotEmpty()) allTracks else listOf(track)
        val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        return if (playQueueAt(list, idx)) {
            ExecutionResult(
                success = true,
                replyMessage = "شغّلتلك **${track.title}** (${track.artist})."
            )
        } else {
            ExecutionResult(success = false, replyMessage = "مقدرتش أشغّل ${track.title}.")
        }
    }

    fun control(action: MusicControlAction): ExecutionResult {
        val current = _playerState.value.currentTrack
        return when (action) {
            MusicControlAction.PAUSE -> {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    mp.pause()
                    _playerState.value = _playerState.value.copy(isPlaying = false)
                    ExecutionResult(true, "وقّفت الأغنية مؤقتاً.")
                } else {
                    ExecutionResult(false, "مفيش أغنية شغالة جوه التطبيق حالياً.")
                }
            }

            MusicControlAction.RESUME -> {
                val mp = mediaPlayer
                if (mp != null && current != null) {
                    if (!mp.isPlaying) {
                        requestFocus()
                        mp.start()
                        _playerState.value = _playerState.value.copy(isPlaying = true)
                    }
                    ExecutionResult(true, "كمّلت تشغيل **${current.title}**.")
                } else {
                    ExecutionResult(false, "مفيش أغنية متوقفة عشان أكملها.")
                }
            }

            MusicControlAction.NEXT -> {
                if (queue.isEmpty()) {
                    ExecutionResult(false, "مفيش قائمة أغاني شغالة حالياً.")
                } else {
                    val nextIdx = (currentIndex + 1) % queue.size
                    if (playQueueAt(queue, nextIdx)) {
                        val t = queue[nextIdx]
                        ExecutionResult(true, "شغّلت الأغنية اللي بعدها: **${t.title}**.")
                    } else {
                        ExecutionResult(false, "مقدرتش أشغّل الأغنية اللي بعدها.")
                    }
                }
            }

            MusicControlAction.PREVIOUS -> {
                if (queue.isEmpty()) {
                    ExecutionResult(false, "مفيش قائمة أغاني شغالة حالياً.")
                } else {
                    val prevIdx = if (currentIndex - 1 < 0) queue.size - 1 else currentIndex - 1
                    if (playQueueAt(queue, prevIdx)) {
                        val t = queue[prevIdx]
                        ExecutionResult(true, "رجعتلك للأغنية اللي قبلها: **${t.title}**.")
                    } else {
                        ExecutionResult(false, "مقدرتش أشغّل الأغنية اللي قبلها.")
                    }
                }
            }

            MusicControlAction.STOP -> {
                stopPlayback()
                ExecutionResult(true, "قفلت مشغّل الأغاني.")
            }
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            _playerState.value = _playerState.value.copy(isPlaying = false)
        } else {
            requestFocus()
            mp.start()
            _playerState.value = _playerState.value.copy(isPlaying = true)
        }
    }

    fun stopPlayback() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        abandonFocus()
        queue = emptyList()
        currentIndex = -1
        _playerState.value = PlayerState()
    }

    private fun playQueueAt(tracks: List<AudioTrack>, index: Int): Boolean {
        if (index !in tracks.indices) return false
        val track = tracks[index]
        return try {
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null

            requestFocus()

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, Uri.parse(track.contentUriString))
                setOnCompletionListener {
                    if (queue.size > 1) {
                        val nextIdx = (currentIndex + 1) % queue.size
                        playQueueAt(queue, nextIdx)
                    } else {
                        _playerState.value = _playerState.value.copy(isPlaying = false)
                    }
                }
                prepare()
                start()
            }

            mediaPlayer = mp
            queue = tracks
            currentIndex = index
            _playerState.value = PlayerState(
                currentTrack = track,
                isPlaying = true,
                queueSize = tracks.size,
                currentIndex = index
            )
            true
        } catch (_: Exception) {
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
            false
        }
    }

    private fun openSmartExternalMusic(query: String): ExecutionResult {
        // 1. Try system MEDIA_PLAY_FROM_SEARCH if user has Spotify/YT Music installed
        val mediaIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pm = context.packageManager
        if (isPackageInstalled("com.spotify.music")) {
            val spotifyIntent = Intent(mediaIntent).apply { setPackage("com.spotify.music") }
            if (spotifyIntent.resolveActivity(pm) != null) {
                return runCatching {
                    context.startActivity(spotifyIntent)
                    ExecutionResult(true, "ملقتش \"$query\" على الموبايل، فبشغلها ليك على **Spotify**.")
                }.getOrElse { openYouTubeMusicOrVideo(query, preferMusicApp = false) }
            }
        }
        return openYouTubeMusicOrVideo(query, preferMusicApp = true)
    }

    private fun openSpotifySearch(query: String?): ExecutionResult {
        val uri = if (query.isNullOrBlank()) {
            Uri.parse("spotify:")
        } else {
            Uri.parse("spotify:search:${Uri.encode(query)}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val label = if (query.isNullOrBlank()) "فتحتلك **Spotify**." else "فتحتلك بحث \"$query\" على **Spotify**."
            ExecutionResult(true, label)
        }.getOrElse {
            openYouTubeMusicOrVideo(query, preferMusicApp = false)
        }
    }

    private fun openYouTubeMusicOrVideo(query: String?, preferMusicApp: Boolean): ExecutionResult {
        val url = if (query.isNullOrBlank()) {
            if (preferMusicApp) "https://music.youtube.com" else "https://www.youtube.com"
        } else {
            if (preferMusicApp && isPackageInstalled("com.google.android.apps.youtube.music")) {
                "https://music.youtube.com/search?q=${Uri.encode(query)}"
            } else {
                "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
            }
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (preferMusicApp && isPackageInstalled("com.google.android.apps.youtube.music")) {
                setPackage("com.google.android.apps.youtube.music")
            } else if (!preferMusicApp && isPackageInstalled("com.google.android.youtube")) {
                setPackage("com.google.android.youtube")
            }
        }
        return runCatching {
            context.startActivity(intent)
            val text = if (query.isNullOrBlank()) {
                "فتحتلك يوتيوب عشان تختار الأغنية."
            } else {
                "ملقتش \"$query\" محفوظة على الموبايل، ففتحتلك البحث عنها في يوتيوب."
            }
            ExecutionResult(true, text)
        }.getOrElse {
            ExecutionResult(false, "مقدرتش أفتح يوتيوب أو المتصفح على الجهاز.")
        }
    }

    private fun openGenericMusicApp(): ExecutionResult? {
        val candidates = listOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.anghami",
            "com.soundcloud.android",
            "com.google.android.youtube"
        )
        val pm = context.packageManager
        for (pkg in candidates) {
            val launch = pm.getLaunchIntentForPackage(pkg) ?: continue
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launch)
                ExecutionResult(true, "مفيش أغاني محفوظة على الموبايل، ففتحتلك تطبيق الموسيقى.")
            }.getOrNull()
        }
        return null
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
}
