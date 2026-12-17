package com.autoytradio.app.domain

/**
 * Deterministic scoring engine that filters out YouTube Shorts for driving radio listening
 * and prioritizes exact channel + topic matches.
 */
object VideoRanker {

    private const val MIN_LONG_FORM_SECONDS = 90
    private const val IDEAL_RADIO_SECONDS = 600 // 10+ minutes

    fun rank(
        candidates: List<VideoCandidate>,
        intent: ParsedSearchIntent
    ): List<VideoCandidate> {
        if (candidates.isEmpty()) return emptyList()

        val nonShorts = if (intent.preferLongForm) {
            candidates.filterNot { isShortCandidate(it) }
        } else {
            candidates
        }

        val pool = nonShorts.ifEmpty { candidates }

        val topicTokens = tokenize(intent.topicQuery)
        val channelNorm = intent.channelHint?.let(::normalize)

        return pool.mapIndexed { index, candidate ->
            val score = scoreCandidate(candidate, index, channelNorm, topicTokens, intent.preferLongForm)
            candidate to score
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    fun isShortCandidate(candidate: VideoCandidate): Boolean {
        if (candidate.isShort) return true
        val lowerTitle = candidate.title.lowercase()
        if (lowerTitle.contains("#shorts") || lowerTitle.contains("#short") || lowerTitle.contains("쇼츠")) {
            return true
        }
        val duration = candidate.durationSeconds
        return duration != null && duration in 1 until MIN_LONG_FORM_SECONDS
    }

    private fun scoreCandidate(
        candidate: VideoCandidate,
        originalIndex: Int,
        channelNorm: String?,
        topicTokens: List<String>,
        preferLongForm: Boolean
    ): Int {
        var score = maxOf(0, 30 - originalIndex * 3)
        val titleNorm = normalize(candidate.title)
        val authorNorm = normalize(candidate.channelName)

        if (!channelNorm.isNullOrBlank()) {
            when {
                authorNorm.contains(channelNorm) || channelNorm.contains(authorNorm) && authorNorm.length >= 2 -> score += 60
                titleNorm.contains(channelNorm) -> score += 25
                else -> score -= 15
            }
        }

        // Topic keyword matching (including 2-char Korean compound splitting, e.g. "심해소설" -> "심해", "소설")
        if (topicTokens.isNotEmpty()) {
            var matchedCount = 0
            for (token in topicTokens) {
                if (titleNorm.contains(token)) {
                    score += 18
                    matchedCount++
                } else {
                    val subTokens = splitKoreanCompound(token)
                    if (subTokens.isNotEmpty()) {
                        var subHits = 0
                        for (sub in subTokens) {
                            if (titleNorm.contains(sub)) {
                                score += 10
                                subHits++
                            }
                        }
                        if (subHits == subTokens.size) {
                            matchedCount++
                        }
                    }
                }
            }
            if (matchedCount == topicTokens.size) {
                score += 20
            }
        }

        if (preferLongForm) {
            val dur = candidate.durationSeconds
            if (isShortCandidate(candidate)) {
                score -= 80
            } else if (dur != null) {
                when {
                    dur >= IDEAL_RADIO_SECONDS -> score += 22
                    dur >= 240 -> score += 12
                    dur >= MIN_LONG_FORM_SECONDS -> score += 4
                }
            }
        }

        return score
    }

    private fun tokenize(text: String): List<String> {
        return text.trim()
            .split(Regex("""[\s,./?!·\-_()\[\]]+"""))
            .map(::normalize)
            .filter { it.length >= 2 }
            .distinct()
    }

    private fun splitKoreanCompound(token: String): List<String> {
        if (token.length < 4 || !token.all { it in '\uAC00'..'\uD7A3' }) return emptyList()
        return if (token.length % 2 == 0) {
            token.chunked(2)
        } else {
            listOf(token.substring(0, 2), token.substring(token.length - 2)).distinct()
        }
    }

    private fun normalize(text: String): String {
        return text.lowercase().replace(Regex("""\s+"""), "")
    }
}
