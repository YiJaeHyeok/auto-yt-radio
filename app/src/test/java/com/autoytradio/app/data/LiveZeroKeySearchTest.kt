package com.autoytradio.app.data

import com.autoytradio.app.domain.SearchMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LiveZeroKeySearchTest {

    @Test
    fun `live search for exact user query finds playable non-short video`() = runTest {
        assumeTrue(
            "Skipping live network test unless -DliveTest=true is set",
            System.getProperty("liveTest") == "true"
        )

        val repo = YouTubeSearchRepository()
        val result = repo.searchAndSelect(
            rawQuery = "유투브에서 안될과학에서 심해소설 관련 영상 틀어줘",
            favoriteChannels = listOf("안될과학", "슈카월드", "침착맨", "지식한입"),
            preferLongForm = true,
            geminiApiKey = "",
            youtubeApiKey = ""
        )

        assertTrue("Expected live search to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        val outcome = result.getOrThrow()
        println("LIVE_MATCH_1: id=${outcome.selected.videoId} | ch=${outcome.selected.channelName} | dur=${outcome.selected.durationLabel} | title=${outcome.selected.title}")
        assertEquals(SearchMode.ZERO_KEY_FREE, outcome.modeUsed)
        assertEquals(11, outcome.selected.videoId.length)
        assertFalse("Should not pick a YouTube Short for radio listening", outcome.selected.isShort)
    }

    @Test
    fun `live channel latest query finds playable video for favorite channel`() = runTest {
        assumeTrue(
            "Skipping live network test unless -DliveTest=true is set",
            System.getProperty("liveTest") == "true"
        )

        val repo = YouTubeSearchRepository()
        val result = repo.searchChannelLatest(
            channelName = "안될과학",
            preferLongForm = true,
            geminiApiKey = "",
            youtubeApiKey = ""
        )

        assertTrue("Expected live channel search to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        val outcome = result.getOrThrow()
        println("LIVE_MATCH_2: id=${outcome.selected.videoId} | ch=${outcome.selected.channelName} | dur=${outcome.selected.durationLabel} | title=${outcome.selected.title}")
        assertEquals(11, outcome.selected.videoId.length)
    }
}
