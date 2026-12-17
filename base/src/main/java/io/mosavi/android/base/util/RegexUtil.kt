package io.mosavi.android.base.util

import androidx.core.net.toUri
import io.mosavi.android.sdk.model.res.RegexConfig
import io.mosavi.android.sdk.util.RemoteConfigUtils
import java.util.regex.Pattern

object RegexUtil {

    const val url =
        "(https?://|www.)(?:[a-zA-Z]|[0-9]|[$-_@.&+]|[!*'(),]|%[0-9a-fA-F][0-9a-fA-F])+(?:#[a-zA-Z0-9_-]*)?(?<![.,;'<>()\\[\\]])"
    const val nostr = """nostr:[^\s"']+"""

    fun matchUrls(content: String): List<String> {
        val pattern = Pattern.compile(url)
        val matcher = pattern.matcher(content)
        val httpsUrls = mutableListOf<String>()
        while (matcher.find()) {
            val url = matcher.group()
            httpsUrls.add(url)
        }
        return httpsUrls
    }


    fun matchNostrs(content: String): List<String> {
        val pattern = Pattern.compile(nostr)
        val matcher = pattern.matcher(content)
        val httpsUrls = mutableListOf<String>()
        while (matcher.find()) {
            val url = matcher.group()
            httpsUrls.add(url)
        }
        return httpsUrls
    }

    fun containsImageUrl(text: String): Boolean {
        val imageRegex =
            Regex("""https?:\/\/\S+\.(jpg|jpeg|png|gif|webp)""", RegexOption.IGNORE_CASE)
        return imageRegex.containsMatchIn(text)
    }

    fun splitTextByImageUrl(input: String): List<String> {
        val imageExtensions = listOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
        val extensionsPattern = imageExtensions.joinToString("|") { it }
        val regex = Regex(
            """https?://[^\s]+?\.(?:$extensionsPattern)(\?[^\s]*)?""",
            RegexOption.IGNORE_CASE
        )
        val results = mutableListOf<String>()
        var lastIndex = 0
        regex.findAll(input).forEach { match ->
            // Take the text before the link
            var oldLast: String? = null
            if (results.isNotEmpty())
                oldLast = results.last()
            if (match.range.first > lastIndex) {
                if (oldLast == null) {
                    oldLast = input.substring(lastIndex, match.range.first)
                    results.add(oldLast)
                } else {
                    results.add(input.substring(lastIndex, match.range.first))
                }
            }
            // Take the link, stripping a single newline before and after it
            var link = match.value
            // Rule: if text precedes the link, remove a single newline before it
            if (results.isNotEmpty() && (oldLast != null && !isImageUrl(oldLast))) {
                if (results.last().endsWith("\n")) {
                    results[results.lastIndex] = results.last().dropLast(1)
                }
            }
            // Rule: a single newline after the link is always removed
            val afterIndex = match.range.last + 1
            if (afterIndex < input.length && input[afterIndex] == '\n') {
                link = link.trimEnd('\n')
                lastIndex = afterIndex + 1
            } else {
                lastIndex = afterIndex
            }
            results.add(link)
        }
        // Append the final text segment
        if (lastIndex < input.length) {
            results.add(input.substring(lastIndex))
        }

        return results.filter { it.isNotEmpty() }
    }

    fun isImageUrl(str: String): Boolean {
        val imageExtensions = listOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
        val regex = Regex(
            """https?://[^\s]+?\.(?:${imageExtensions.joinToString("|")})(\?[^\s]*)?""",
            RegexOption.IGNORE_CASE
        )
        return regex.matches(str)
    }

    /**
     * Checks whether a name contains forbidden words (the brand name and its variants by default).
     * Matching strategy:
     * - Preprocessing: first strip zero-width / invisible characters (these can't be edited intuitively in remote config)
     * - Regex: covers case, leet characters and Unicode homoglyphs, allowing [ ._-] separators between letters
     * - Flags: IGNORE_CASE
     */
    fun containsForbiddenNameVariant(input: String): Boolean {
        // Preprocessing: fullwidth ASCII (U+FF01-U+FF5E)
        // Then strip zero-width / invisible characters (hard to express in the remote config regex)
        val cleaned = input
            .map { if (it in '\uFF01'..'\uFF5E') (it.code - 0xFEE0).toChar() else it }
            .joinToString("")
            .replace(Regex("[\u200B\u200C\u200D\uFEFF\u00AD]"), "")
        val patterns = RemoteConfigUtils.getRegexConfig().forbiddenNamePattern
        return try {
            patterns.any { pattern ->
                Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(cleaned)
            }
        } catch (_: Exception) {
            val fallbackPatterns = RegexConfig().forbiddenNamePattern
            fallbackPatterns.any { pattern ->
                Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(cleaned)
            }
        }
    }

    /**
     * Checks whether the host of [url] matches a share domain from remote config (share_link_domains); returns true if any matches.
     * Returns false if the URL is invalid or has no host.
     */
    fun matchShareUrl(url: String): Boolean {
        try {
            val host = url.toUri().host ?: return false
            return RemoteConfigUtils.getChatConfig().shareLinkDomains.any { domain ->
                domain.isNotEmpty() && host.equals(domain.toUri().host, ignoreCase = true)
            }
        } catch (_: Exception) {
            return false
        }
    }
}