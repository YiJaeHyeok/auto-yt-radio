package com.autoytradio.app.data

import com.autoytradio.app.domain.VideoCandidate
import org.json.JSONArray
import org.json.JSONObject

object YouTubeHtmlParser {

    private val initialDataPatterns = listOf(
        Regex("""var\s+ytInitialData\s*=\s*(\{.*?\});</script>""", RegexOption.DOT_MATCHES_ALL),
        Regex("""window\["ytInitialData"\]\s*=\s*(\{.*?\});</script>""", RegexOption.DOT_MATCHES_ALL),
        Regex("""ytInitialData\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL)
    )

    fun extractCandidatesFromHtml(html: String, maxResults: Int = 12): List<VideoCandidate> {
        val jsonStr = extractInitialDataJson(html) ?: return emptyList()
        return runCatching {
            val root = JSONObject(jsonStr)
            val results = mutableListOf<VideoCandidate>()
            val seenIds = mutableSetOf<String>()
            collectVideoRenderers(root, results, seenIds, maxResults)
            results
        }.getOrDefault(emptyList())
    }

    internal fun extractInitialDataJson(html: String): String? {
        for (pattern in initialDataPatterns) {
            val match = pattern.find(html)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return null
    }

    private fun collectVideoRenderers(
        node: Any?,
        out: MutableList<VideoCandidate>,
        seenIds: MutableSet<String>,
        maxResults: Int
    ) {
        if (out.size >= maxResults || node == null) return

        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    parseVideoRenderer(node.optJSONObject("videoRenderer"))?.let { candidate ->
                        if (seenIds.add(candidate.videoId)) {
                            out.add(candidate)
                        }
                    }
                    if (out.size >= maxResults) return
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < maxResults) {
                    val key = keys.next()
                    if (key == "reelShelfRenderer" || key == "shortsLockupViewModel") continue
                    collectVideoRenderers(node.opt(key), out, seenIds, maxResults)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= maxResults) break
                    collectVideoRenderers(node.opt(i), out, seenIds, maxResults)
                }
            }
        }
    }

    private fun parseVideoRenderer(renderer: JSONObject?): VideoCandidate? {
        if (renderer == null) return null
        val videoId = renderer.optString("videoId").trim()
        if (videoId.length != 11) return null

        val title = extractText(renderer.optJSONObject("title")).trim()
        if (title.isBlank()) return null

        val channelName = extractText(renderer.optJSONObject("ownerText"))
            .ifBlank { extractText(renderer.optJSONObject("longBylineText")) }
            .ifBlank { extractText(renderer.optJSONObject("shortBylineText")) }
            .trim()

        val lengthText = extractText(renderer.optJSONObject("lengthText")).trim()
        val durationSeconds = parseDurationLabel(lengthText)

        val navEndpoint = renderer.optJSONObject("navigationEndpoint")
        val isReel = navEndpoint?.has("reelWatchEndpoint") == true
        val webUrl = navEndpoint?.optJSONObject("commandMetadata")
            ?.optJSONObject("webCommandMetadata")
            ?.optString("url")
            .orEmpty()
        val isShort = isReel || webUrl.contains("/shorts/")

        return VideoCandidate(
            videoId = videoId,
            title = title,
            channelName = channelName,
            durationSeconds = durationSeconds,
            durationLabel = lengthText.ifBlank { null },
            isShort = isShort
        )
    }

    private fun extractText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString()
    }

    fun parseDurationLabel(label: String?): Int? {
        if (label.isNullOrBlank()) return null
        val parts = label.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    fun parseIso8601Duration(iso: String?): Int? {
        if (iso.isNullOrBlank()) return null
        val match = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").matchEntire(iso.trim()) ?: return null
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val minutes = match.groupValues[2].toIntOrNull() ?: 0
        val seconds = match.groupValues[3].toIntOrNull() ?: 0
        val total = hours * 3600 + minutes * 60 + seconds
        return total.takeIf { it > 0 }
    }

    fun formatDurationSeconds(totalSeconds: Int?): String? {
        if (totalSeconds == null || totalSeconds <= 0) return null
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
