package com.autoytradio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIntentParserTest {

    private val defaultFavorites = listOf("안될과학", "슈카월드", "침착맨", "지식한입")

    @Test
    fun `parses exact user example with youtube prefix and channel particle`() {
        val intent = VoiceIntentParser.parse(
            rawInput = "유투브에서 안될과학에서 심해소설 관련 영상 틀어줘",
            favoriteChannels = defaultFavorites,
            defaultPreferLongForm = true
        )

        assertEquals("안될과학", intent.channelHint)
        assertEquals("심해소설", intent.topicQuery)
        assertTrue(intent.preferLongForm)
        assertFalse(intent.preferLatest)
        assertEquals("안될과학 심해소설", intent.buildYouTubeQuery())
    }

    @Test
    fun `matches favorite channel even without Korean particle`() {
        val intent = VoiceIntentParser.parse(
            rawInput = "안될과학 심해소설 틀어줘",
            favoriteChannels = defaultFavorites
        )

        assertEquals("안될과학", intent.channelHint)
        assertEquals("심해소설", intent.topicQuery)
        assertTrue(intent.preferLongForm)
    }

    @Test
    fun `detects latest video request for favorite channel`() {
        val intent = VoiceIntentParser.parse(
            rawInput = "유튜브에서 슈카월드 최신 영상 들려줘",
            favoriteChannels = defaultFavorites
        )

        assertEquals("슈카월드", intent.channelHint)
        assertEquals("", intent.topicQuery)
        assertTrue(intent.preferLatest)
        assertTrue(intent.preferLongForm)
        assertEquals("슈카월드", intent.buildYouTubeQuery())
    }

    @Test
    fun `disables long-form filter for song requests`() {
        val intent = VoiceIntentParser.parse(
            rawInput = "아이유 좋은날 노래 틀어줘",
            favoriteChannels = defaultFavorites,
            defaultPreferLongForm = true
        )

        assertNull(intent.channelHint)
        assertEquals("아이유 좋은날", intent.topicQuery)
        assertFalse(intent.preferLongForm)
    }

    @Test
    fun `parses English mixed voice command`() {
        val intent = VoiceIntentParser.parse(
            rawInput = "Play deep sea mystery by Kurzgesagt",
            favoriteChannels = defaultFavorites,
            defaultPreferLongForm = true
        )

        assertEquals("Kurzgesagt", intent.channelHint)
        assertEquals("deep sea mystery", intent.topicQuery)
        assertTrue(intent.preferLongForm)
    }

    @Test
    fun `handles blank input safely`() {
        val intent = VoiceIntentParser.parse("   ")
        assertNull(intent.channelHint)
        assertEquals("", intent.topicQuery)
        assertEquals("", intent.buildYouTubeQuery())
    }
}
