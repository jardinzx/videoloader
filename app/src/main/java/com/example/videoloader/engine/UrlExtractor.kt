package com.example.videoloader.engine

import java.net.URI

object UrlExtractor {
    private val urlRegex = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)
    private val supportedHosts = setOf(
        "youtube.com", "youtu.be",
        "tiktok.com", "tiktokv.com",
        "instagram.com", "instagr.am",
        "facebook.com", "fb.watch", "fb.com"
    )

    fun extractCleanUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val candidates = urlRegex.findAll(rawText)
            .map { it.value.trimEnd('.', ',', '!', '?', ';', ')') }
            .toList()

        return candidates.firstOrNull { url ->
            val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
            supportedHosts.any { host == it || host.endsWith(".$it") }
        } ?: candidates.firstOrNull()
    }
}