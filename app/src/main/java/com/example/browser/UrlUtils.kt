package com.example.browser

import android.net.Uri
import android.util.Patterns
import androidx.compose.ui.graphics.Color
import com.example.data.SearchEngine
import java.net.URLEncoder

const val NEW_TAB_URL = "brisa://newtab"

object UrlUtils {
    fun resolveInputToUrl(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return NEW_TAB_URL
        if (trimmed == NEW_TAB_URL) return NEW_TAB_URL

        // Explicit scheme already provided
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("about:", ignoreCase = true)
        ) {
            return trimmed
        }

        // Localhost or IP / domain-like pattern without spaces
        val hasSpaces = trimmed.contains(' ')
        if (!hasSpaces) {
            if (trimmed.equals("localhost", ignoreCase = true) ||
                trimmed.startsWith("localhost:", ignoreCase = true)
            ) {
                return "http://$trimmed"
            }
            if (Patterns.WEB_URL.matcher(trimmed).matches() ||
                (trimmed.contains('.') && !trimmed.startsWith('.') && !trimmed.endsWith('.'))
            ) {
                return "https://$trimmed"
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return searchEngine.searchUrlPrefix + encoded
    }

    fun isLikelyUrl(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return false
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            Patterns.WEB_URL.matcher(trimmed).matches() ||
            (trimmed.contains('.') && !trimmed.startsWith('.') && !trimmed.endsWith('.'))
    }

    fun displayHost(url: String): String {
        if (url.isBlank() || url == NEW_TAB_URL) return ""
        return try {
            val host = Uri.parse(url).host.orEmpty()
            host.removePrefix("www.").ifBlank { url }
        } catch (_: Exception) {
            url
        }
    }

    fun isSecureUrl(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    fun isInsecureHttpUrl(url: String): Boolean = url.startsWith("http://", ignoreCase = true)

    fun badgeLetter(title: String, url: String): String {
        val host = displayHost(url)
        val source = when {
            host.isNotBlank() -> host
            title.isNotBlank() -> title
            else -> "B"
        }
        return source.first().uppercaseChar().toString()
    }

    private val palette = listOf(
        Color(0xFF0D6E7A),
        Color(0xFF1E5F74),
        Color(0xFF2B6CB0),
        Color(0xFF319795),
        Color(0xFF0F766E),
        Color(0xFFD97706),
        Color(0xFFB45309),
        Color(0xFF475569),
        Color(0xFF3730A3),
        Color(0xFF9D174D),
    )

    fun badgeColor(seed: String): Color {
        val hash = seed.lowercase().hashCode()
        val index = (hash and 0x7FFFFFFF) % palette.size
        return palette[index]
    }
}
