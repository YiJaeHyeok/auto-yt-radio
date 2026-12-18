package com.autoytradio.app.domain

data class ParsedSearchIntent(
    val channelHint: String?,
    val topicQuery: String,
    val preferLatest: Boolean,
    val preferLongForm: Boolean,
    val rawQuery: String
) {
    fun buildYouTubeQuery(): String {
        val parts = buildList {
            if (!channelHint.isNullOrBlank()) add(channelHint.trim())
            if (topicQuery.isNotBlank()) add(topicQuery.trim())
        }
        val joined = parts.joinToString(" ").trim()
        return joined.ifBlank { rawQuery.trim() }
    }
}

data class VideoCandidate(
    val videoId: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Int? = null,
    val durationLabel: String? = null,
    val isShort: Boolean = false
)

data class PlayHistoryItem(
    val videoId: String,
    val title: String,
    val channelName: String,
    val query: String,
    val playedAtMillis: Long
)

data class QuickPreset(
    val id: String,
    val label: String,
    val query: String
) {
    companion object {
        private val TRAILING_COMMAND_REGEX = Regex(
            "(관련\\s*)?(영상|동영상|비디오|라디오|방송)?\\s*(좀\\s*)?(틀어줘|틀어\\s*줘|재생해줘|재생해\\s*줘|켜줘|켜\\s*줘|찾아줘|찾아\\s*줘|보여줘|들려줘)\\s*$"
        )

        /**
         * Creates a clean QuickPreset from a user-typed phrase, auto-generating a compact label
         * suitable for large 1-tap driving buttons and CR-V Android Auto rows.
         */
        fun fromInput(rawQuery: String, customLabel: String? = null): QuickPreset? {
            val cleanedQuery = rawQuery.trim()
            if (cleanedQuery.isBlank()) return null

            val derivedLabel = customLabel?.trim().takeIf { !it.isNullOrBlank() }
                ?: cleanedQuery
                    .replace(Regex("^(유튜브|유투브|youtube)(에서)?\\s*", RegexOption.IGNORE_CASE), "")
                    .replace(TRAILING_COMMAND_REGEX, "")
                    .trim()
                    .ifBlank { cleanedQuery }
                    .take(18)

            val stableId = "preset_${cleanedQuery.lowercase().hashCode().toUInt().toString(16)}"
            return QuickPreset(
                id = stableId,
                label = derivedLabel,
                query = cleanedQuery
            )
        }
    }
}

enum class SearchMode(val displayLabel: String, val badgeText: String) {
    GEMINI_AND_YOUTUBE_API("Gemini AI + YouTube 공식 API", "AI 정밀 모드"),
    GEMINI_AND_ZERO_KEY("Gemini AI + 무료 YouTube 검색", "Gemini 무료 모드"),
    YOUTUBE_API_ONLY("로컬 스마트 파서 + YouTube 공식 API", "YouTube API 모드"),
    ZERO_KEY_FREE("API 키 없는 100% 무료 즉시 모드", "무료 즉시 실행")
}

data class SearchOutcome(
    val selected: VideoCandidate,
    val candidates: List<VideoCandidate>,
    val intent: ParsedSearchIntent,
    val modeUsed: SearchMode,
    val usedGemini: Boolean
)

sealed class RadioUiState {
    data object Idle : RadioUiState()
    data class Listening(val partialText: String = "") : RadioUiState()
    data class Searching(val spokenText: String) : RadioUiState()
    data class Playing(
        val video: VideoCandidate,
        val spokenText: String,
        val mode: SearchMode
    ) : RadioUiState()
    data class Error(val message: String, val lastQuery: String? = null) : RadioUiState()
}
