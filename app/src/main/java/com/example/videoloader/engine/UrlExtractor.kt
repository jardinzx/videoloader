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

    fun extractAllCleanUrls(rawText: String?): List<String> {
        if (rawText.isNullOrBlank()) return emptyList()
        val seen = linkedSetOf<String>()
        urlRegex.findAll(rawText).forEach { match ->
            val cleaned = match.value.trimEnd('.', ',', '!', '?', ';', ')', ']', '»', '”', '’', '…', ':')
            if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
                seen.add(cleaned)
            }
        }
        return seen.toList()
    }

    fun extractCleanUrl(rawText: String?): String? = extractAllCleanUrls(rawText).firstOrNull()

    fun isSupportedVideoHost(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return supportedHosts.any { host == it || host.endsWith(".$it") }
    }

    fun detectPlatformLabel(url: String): String {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return when {
            "youtube.com" in host || "youtu.be" in host -> "YouTube"
            "tiktok.com" in host || "tiktokv.com" in host -> "TikTok"
            "instagram.com" in host || "instagr.am" in host -> "Instagram"
            "facebook.com" in host || "fb.watch" in host || "fb.com" in host -> "Facebook"
            else -> host.removePrefix("www.").ifBlank { "Сайт" }
        }
    }
}