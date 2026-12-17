package com.autoytradio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRankerTest {

    @Test
    fun `filters out shorts and prefers matching channel long-form video`() {
        val intent = ParsedSearchIntent(
            channelHint = "안될과학",
            topicQuery = "심해소설",
            preferLatest = false,
            preferLongForm = true,
            rawQuery = "안될과학 심해소설"
        )

        val candidates = listOf(
            VideoCandidate("short000001", "심해소설 요약 #shorts", "안될과학 Unrealscience", 45, "0:45", isShort = true),
            VideoCandidate("other000002", "심해소설 리뷰", "랜덤채널", 900, "15:00", isShort = false),
            VideoCandidate("best0000003", "[안될과학] 심해소설 과학으로 뜯어보기 풀버전", "안될과학 Unrealscience", 1850, "30:50", isShort = false)
        )

        val ranked = VideoRanker.rank(candidates, intent)
        assertEquals(2, ranked.size)
        assertEquals("best0000003", ranked.first().videoId)
    }

    @Test
    fun `falls back gracefully when all candidates are shorts`() {
        val intent = ParsedSearchIntent(
            channelHint = null,
            topicQuery = "짧은뉴스",
            preferLatest = false,
            preferLongForm = true,
            rawQuery = "짧은뉴스"
        )

        val onlyShorts = listOf(
            VideoCandidate("short000001", "짧은뉴스 #shorts", "뉴스채널", 40, "0:40", isShort = true)
        )

        val ranked = VideoRanker.rank(onlyShorts, intent)
        assertEquals(1, ranked.size)
        assertEquals("short000001", ranked.first().videoId)
    }

    @Test
    fun `matches Korean compound query without spaces against spaced YouTube titles`() {
        val intent = ParsedSearchIntent(
            channelHint = "안될과학",
            topicQuery = "심해소설",
            preferLatest = false,
            preferLongForm = true,
            rawQuery = "안될과학 심해소설"
        )

        val candidates = listOf(
            VideoCandidate("generic0001", "바다 과학 이야기", "안될과학 Unrealscience", 1080, "18:00"),
            VideoCandidate("match000002", "심해 공포 소설과 마리아나 해구", "안될과학 Unrealscience", 1935, "32:15")
        )

        val ranked = VideoRanker.rank(candidates, intent)
        assertEquals("match000002", ranked.first().videoId)
    }

    @Test
    fun `keeps short duration tracks when music mode disables long-form preference`() {
        val intent = ParsedSearchIntent(
            channelHint = null,
            topicQuery = "아이유 좋은날",
            preferLatest = false,
            preferLongForm = false,
            rawQuery = "아이유 좋은날 노래 틀어줘"
        )

        val candidates = listOf(
            VideoCandidate("song0000001", "아이유 좋은날 MV", "1theK", 235, "3:55", isShort = false),
            VideoCandidate("short000002", "아이유 좋은날 1분 컷", "팬채널", 58, "0:58", isShort = false)
        )

        val ranked = VideoRanker.rank(candidates, intent)
        assertTrue(ranked.size == 2)
        assertEquals("song0000001", ranked.first().videoId)
    }
}
