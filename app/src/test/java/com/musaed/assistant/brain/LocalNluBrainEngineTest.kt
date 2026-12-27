package com.musaed.assistant.brain

import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantCommand
import com.musaed.assistant.model.AudioTrack
import com.musaed.assistant.model.MusicControlAction
import com.musaed.assistant.model.MusicPlatform
import com.musaed.assistant.model.SearchTarget
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNluBrainEngineTest {

    private val engine = LocalNluBrainEngine()

    private val sampleApps = listOf(
        AppInfo("WhatsApp", "com.whatsapp"),
        AppInfo("YouTube", "com.google.android.youtube"),
        AppInfo("Instagram", "com.instagram.android"),
        AppInfo("Spotify", "com.spotify.music"),
        AppInfo("Camera", "com.android.camera"),
        AppInfo("Chrome", "com.android.chrome"),
        AppInfo("Slack", "com.Slack")
    )

    private val sampleTracks = listOf(
        AudioTrack(1L, "تملي معاك", "عمرو دياب", "تملي معاك", 240_000L, "content://media/1"),
        AudioTrack(2L, "نور العين", "عمرو دياب", "حبيبي", 210_000L, "content://media/2")
    )

    @Test
    fun `opens whatsapp from egyptian colloquial command`() = runBlocking {
        val decision = engine.process("ممكن تفتحلي الواتس لو سمحت", sampleApps, sampleTracks, emptyMap())
        val cmd = decision.command as AssistantCommand.OpenApp
        assertEquals("com.whatsapp", cmd.resolvedPackageName)
        assertEquals("WhatsApp", cmd.resolvedAppName)
    }

    @Test
    fun `disambiguates shaghal youtube as open app rather than music`() = runBlocking {
        val decision = engine.process("شغل اليوتيوب", sampleApps, sampleTracks, emptyMap())
        val cmd = decision.command as AssistantCommand.OpenApp
        assertEquals("com.google.android.youtube", cmd.resolvedPackageName)
    }

    @Test
    fun `disambiguates shaghal amr diab as play music`() = runBlocking {
        val decision = engine.process("شغل عمرو دياب", sampleApps, sampleTracks, emptyMap())
        val cmd = decision.command as AssistantCommand.PlayMusic
        assertEquals("عمرو دياب", cmd.query)
        assertEquals(MusicPlatform.LOCAL, cmd.platform)
    }

    @Test
    fun `parses generic play music without specific query`() = runBlocking {
        val decision = engine.process("عايز اسمع اغاني", sampleApps, sampleTracks, emptyMap())
        val cmd = decision.command as AssistantCommand.PlayMusic
        assertNull(cmd.query)
        assertEquals(MusicPlatform.AUTO, cmd.platform)
    }

    @Test
    fun `parses play song on youtube platform`() = runBlocking {
        val decision = engine.process("شغل أغنية تملي معاك على يوتيوب", sampleApps, sampleTracks, emptyMap())
        val cmd = decision.command as AssistantCommand.PlayMusic
        assertEquals("تملي معاك", cmd.query)
        assertEquals(MusicPlatform.YOUTUBE, cmd.platform)
    }

    @Test
    fun `parses music playback controls`() = runBlocking {
        assertEquals(
            AssistantCommand.ControlMusic(MusicControlAction.PAUSE),
            engine.process("وقف الأغنية", sampleApps, sampleTracks, emptyMap()).command
        )
        assertEquals(
            AssistantCommand.ControlMusic(MusicControlAction.RESUME),
            engine.process("كمل الأغنية", sampleApps, sampleTracks, emptyMap()).command
        )
        assertEquals(
            AssistantCommand.ControlMusic(MusicControlAction.NEXT),
            engine.process("الأغنية اللي بعدها", sampleApps, sampleTracks, emptyMap()).command
        )
        assertEquals(
            AssistantCommand.ControlMusic(MusicControlAction.PREVIOUS),
            engine.process("الأغنية اللي قبلها", sampleApps, sampleTracks, emptyMap()).command
        )
    }

    @Test
    fun `parses web and youtube search`() = runBlocking {
        val google = engine.process("دور على أخبار التكنولوجيا", sampleApps, sampleTracks, emptyMap()).command
        assertTrue(google is AssistantCommand.SearchWeb)
        assertEquals(SearchTarget.GOOGLE, (google as AssistantCommand.SearchWeb).target)
        assertEquals("اخبار التكنولوجيا", google.query)

        val yt = engine.process("ابحث عن تعلم كوتلن في يوتيوب", sampleApps, sampleTracks, emptyMap()).command
        assertTrue(yt is AssistantCommand.SearchWeb)
        assertEquals(SearchTarget.YOUTUBE, (yt as AssistantCommand.SearchWeb).target)
        assertEquals("تعلم كوتلن", yt.query)
    }

    @Test
    fun `resolves custom user alias`() = runBlocking {
        val aliases = mapOf("شغلي" to "com.Slack")
        val decision = engine.process("افتح شغلي", sampleApps, sampleTracks, aliases)
        val cmd = decision.command as AssistantCommand.OpenApp
        assertEquals("com.Slack", cmd.resolvedPackageName)
    }

    @Test
    fun `maps gemini tool call cleanly`() {
        val decision = GeminiBrainEngine.mapToolCall(
            toolName = "open_app",
            args = JSONObject().put("app_name", "انستا"),
            installedApps = sampleApps,
            customAliases = emptyMap(),
            engineLabel = "Gemini"
        )
        val cmd = decision.command as AssistantCommand.OpenApp
        assertEquals("com.instagram.android", cmd.resolvedPackageName)
    }
}
