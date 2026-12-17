package com.autoytradio.app.domain

/**
 * 100% offline, zero-cost Korean + English natural language parser for driving voice queries.
 * Example: "유투브에서 안될과학에서 심해소설 관련 영상 틀어줘"
 * -> channelHint = "안될과학", topicQuery = "심해소설", preferLongForm = true
 */
object VoiceIntentParser {

    private val leadingPlatformRegex = Regex(
        """^(?:헤이\s*구글|헤이\s*제미나이|오케이\s*구글|hey\s+google|hey\s+gemini)?\s*(?:유튜브|유투브|youtube|yt)(?:에서|에|로)?\s*""",
        RegexOption.IGNORE_CASE
    )

    private val trailingCommandRegex = Regex(
        """\s*(?:관련\s*)?(?:동영상|영상|비디오|라디오|방송|팟캐스트|노래|음악|곡|video|audio|podcast|song)?\s*(?:좀\s*)?(?:틀어\s*줘|틀어\s*주세요|틀어|재생해\s*줘|재생해\s*주세요|재생해|재생|들려\s*줘|들려\s*주세요|찾아\s*줘|찾아\s*주세요|보여\s*줘|켜\s*줘|play)$""",
        RegexOption.IGNORE_CASE
    )

    private val englishLeadingPlayRegex = Regex(
        """^(?:please\s+)?(?:play|search|find)\s+(?:youtube\s+)?""",
        RegexOption.IGNORE_CASE
    )

    private val musicIndicators = listOf("노래", "음악", "곡", "뮤비", "mv", "song", "music", "playlist", "플레이리스트", "bgm")
    private val latestIndicators = listOf("최신", "최근", "방금", "새로", "새로운", "latest", "newest", "recent")

    fun parse(
        rawInput: String,
        favoriteChannels: List<String> = emptyList(),
        defaultPreferLongForm: Boolean = true
    ): ParsedSearchIntent {
        val normalized = rawInput.trim().replace(Regex("\\s+"), " ")
        if (normalized.isBlank()) {
            return ParsedSearchIntent(
                channelHint = null,
                topicQuery = "",
                preferLatest = false,
                preferLongForm = defaultPreferLongForm,
                rawQuery = rawInput
            )
        }

        val lower = normalized.lowercase()
        val isMusicRequest = musicIndicators.any { lower.contains(it) }
        val preferLatest = latestIndicators.any { lower.contains(it) }
        val preferLongForm = if (isMusicRequest) false else defaultPreferLongForm

        var cleaned = normalized
        cleaned = leadingPlatformRegex.replace(cleaned, "").trim()
        cleaned = englishLeadingPlayRegex.replace(cleaned, "").trim()
        repeat(2) {
            cleaned = trailingCommandRegex.replace(cleaned, "").trim()
        }
        cleaned = cleaned.replace(Regex("""\s+(?:관련|에\s*대한|에\s*관한)$"""), "").trim()

        var channelHint: String? = null
        var topicQuery = cleaned

        val koreanFromMatch = Regex("""^([가-힣A-Za-z0-9_.\-]{2,24}?)(?:\s*채널)?(?:에서|의)\s+(.+)$""").find(cleaned)
        if (koreanFromMatch != null) {
            val candidateChannel = koreanFromMatch.groupValues[1].trim()
            val remainder = koreanFromMatch.groupValues[2].trim()
            if (candidateChannel.lowercase() !in setOf("유튜브", "유투브", "youtube", "오늘", "요즘", "여기")) {
                channelHint = candidateChannel
                topicQuery = remainder
            }
        }

        if (channelHint == null) {
            val englishByMatch = Regex("""^(.+?)\s+(?:by|from)\s+([A-Za-z0-9가-힣 _.\-]{2,30})$""", RegexOption.IGNORE_CASE).find(cleaned)
            if (englishByMatch != null) {
                topicQuery = englishByMatch.groupValues[1].trim()
                channelHint = englishByMatch.groupValues[2].trim()
            }
        }

        if (channelHint == null && favoriteChannels.isNotEmpty()) {
            val matchedFav = favoriteChannels
                .filter { it.isNotBlank() }
                .sortedByDescending { it.length }
                .firstOrNull { fav ->
                    cleaned.startsWith(fav, ignoreCase = true) ||
                        cleaned.contains(fav, ignoreCase = true)
                }
            if (matchedFav != null) {
                channelHint = matchedFav
                topicQuery = cleaned.replace(matchedFav, "", ignoreCase = true)
                    .replace(Regex("""^(?:에서|의|채널)\s*"""), "")
                    .trim()
            }
        }

        if (channelHint != null) {
            topicQuery = topicQuery
                .replace(Regex("""^(?:최신|최근|새로\s*올라온|새로운)\s*"""), "")
                .replace(Regex("""\s*(?:관련|이야기|얘기|편)$"""), "")
                .trim()
        } else {
            topicQuery = topicQuery
                .replace(Regex("""\s*(?:관련)$"""), "")
                .trim()
        }

        if (channelHint == null && favoriteChannels.any { it.equals(topicQuery, ignoreCase = true) }) {
            channelHint = favoriteChannels.first { it.equals(topicQuery, ignoreCase = true) }
            topicQuery = ""
        }

        return ParsedSearchIntent(
            channelHint = channelHint?.takeIf { it.isNotBlank() },
            topicQuery = topicQuery,
            preferLatest = preferLatest || (channelHint != null && topicQuery.isBlank()),
            preferLongForm = preferLongForm,
            rawQuery = normalized
        )
    }
}
