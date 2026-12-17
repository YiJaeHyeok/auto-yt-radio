package com.autoytradio.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeHtmlParserTest {

    @Test
    fun `extracts video candidates from ytInitialData and skips shorts shelf`() {
        val fixtureHtml = """
            <html><head></head><body><script>var ytInitialData = {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "reelShelfRenderer": {
                                  "items": [
                                    { "videoRenderer": { "videoId": "SKIPSHORTS1", "title": { "simpleText": "Should skip" } } }
                                  ]
                                }
                              },
                              {
                                "videoRenderer": {
                                  "videoId": "dQw4w9WgXcQ",
                                  "title": { "runs": [ { "text": "심해소설 완전 분석" } ] },
                                  "ownerText": { "runs": [ { "text": "안될과학 Unrealscience" } ] },
                                  "lengthText": { "simpleText": "28:14" },
                                  "navigationEndpoint": {
                                    "commandMetadata": { "webCommandMetadata": { "url": "/watch?v=dQw4w9WgXcQ" } }
                                  }
                                }
                              },
                              {
                                "videoRenderer": {
                                  "videoId": "abc12345678",
                                  "title": { "simpleText": "심해 쇼츠" },
                                  "longBylineText": { "runs": [ { "text": "안될과학" } ] },
                                  "lengthText": { "simpleText": "0:42" },
                                  "navigationEndpoint": {
                                    "reelWatchEndpoint": { "videoId": "abc12345678" }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            };</script></body></html>
        """.trimIndent()

        val results = YouTubeHtmlParser.extractCandidatesFromHtml(fixtureHtml)
        assertEquals(2, results.size)

        val first = results[0]
        assertEquals("dQw4w9WgXcQ", first.videoId)
        assertEquals("심해소설 완전 분석", first.title)
        assertEquals("안될과학 Unrealscience", first.channelName)
        assertEquals(1694, first.durationSeconds)
        assertFalse(first.isShort)

        val second = results[1]
        assertEquals("abc12345678", second.videoId)
        assertTrue(second.isShort)
        assertEquals(42, second.durationSeconds)
    }

    @Test
    fun `parses clock durations and ISO-8601 durations accurately`() {
        assertEquals(5055, YouTubeHtmlParser.parseDurationLabel("1:24:15"))
        assertEquals(1122, YouTubeHtmlParser.parseDurationLabel("18:42"))
        assertEquals(45, YouTubeHtmlParser.parseDurationLabel("0:45"))
        assertNull(YouTubeHtmlParser.parseDurationLabel("LIVE"))

        assertEquals(4350, YouTubeHtmlParser.parseIso8601Duration("PT1H12M30S"))
        assertEquals(904, YouTubeHtmlParser.parseIso8601Duration("PT15M4S"))
        assertEquals(45, YouTubeHtmlParser.parseIso8601Duration("PT45S"))
        assertEquals("1:12:30", YouTubeHtmlParser.formatDurationSeconds(4350))
        assertEquals("15:04", YouTubeHtmlParser.formatDurationSeconds(904))
    }
}
