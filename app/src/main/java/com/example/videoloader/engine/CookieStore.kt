package com.example.videoloader.engine

import android.content.Context
import android.webkit.CookieManager
import java.io.File

enum class SocialPlatform(
    val title: String,
    val fileName: String,
    val loginUrl: String,
    val cookieUrls: List<String>,
    val cookieDomain: String,
    val requiredCookies: List<String>
) {
    FACEBOOK(
        title = "Facebook",
        fileName = "fb_cookies.txt",
        loginUrl = "https://m.facebook.com/login/",
        cookieUrls = listOf("https://www.facebook.com", "https://m.facebook.com", "https://facebook.com"),
        cookieDomain = ".facebook.com",
        requiredCookies = listOf("c_user", "xs")
    ),
    INSTAGRAM(
        title = "Instagram",
        fileName = "ig_cookies.txt",
        loginUrl = "https://www.instagram.com/accounts/login/",
        cookieUrls = listOf("https://www.instagram.com", "https://instagram.com"),
        cookieDomain = ".instagram.com",
        requiredCookies = listOf("sessionid")
    )
}

object CookieStore {
    private const val PREFS_NAME = "cookie_prefs"

    fun cookiesFile(context: Context, platform: SocialPlatform): File {
        val dir = File(context.noBackupFilesDir, "cookies").apply { mkdirs() }
        return File(dir, platform.fileName)
    }

    fun hasCookies(context: Context, platform: SocialPlatform): Boolean {
        val f = cookiesFile(context, platform)
        return f.exists() && f.length() > 40
    }

    fun getUserAgent(context: Context, platform: SocialPlatform): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("ua_${platform.name}", null)
    }

    fun saveCookiesFromWebView(context: Context, platform: SocialPlatform, userAgent: String): Boolean {
        val cm = CookieManager.getInstance()
        cm.flush()

        val cookieMap = linkedMapOf<String, String>()
        for (u in platform.cookieUrls) {
            val raw = cm.getCookie(u) ?: continue
            raw.split(";").forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val name = part.substring(0, idx).trim()
                    val value = part.substring(idx + 1).trim()
                    if (name.isNotEmpty() && '\n' !in value && '\r' !in value) {
                        cookieMap[name] = value
                    }
                }
            }
        }

        if (platform.requiredCookies.any { !cookieMap.containsKey(it) }) {
            return false
        }

        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        val expiry = "2147483647"
        for ((name, value) in cookieMap) {
            sb.append(platform.cookieDomain).append("\tTRUE\t/\tTRUE\t").append(expiry)
                .append('\t').append(name).append('\t').append(value).append('\n')
        }

        cookiesFile(context, platform).writeText(sb.toString(), Charsets.UTF_8)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("ua_${platform.name}", userAgent).apply()
        return true
    }

    fun clearCookies(context: Context, platform: SocialPlatform) {
        cookiesFile(context, platform).delete()
        val cm = CookieManager.getInstance()
        for (u in platform.cookieUrls) {
            val raw = cm.getCookie(u) ?: continue
            raw.split(";").forEach { part ->
                val name = part.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie(u, "$name=; Max-Age=0; Path=/")
                }
            }
        }
        cm.flush()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove("ua_${platform.name}").apply()
    }
}