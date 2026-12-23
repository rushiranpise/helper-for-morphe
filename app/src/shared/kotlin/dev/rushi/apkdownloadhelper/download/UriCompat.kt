package dev.rushi.apkdownloadhelper.download

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** Path part of [url], or null when it cannot be parsed. */
internal fun uriPathOrNull(url: String): String? {
    url.toHttpUrlOrNull()?.let { return it.encodedPath }
    return runCatching { URI(url).path }.getOrNull()
}

/** Decoded value of the [name] query parameter in [url], or null when it is absent. */
internal fun uriQueryParameter(url: String, name: String): String? {
    url.toHttpUrlOrNull()?.let { return it.queryParameter(name) }
    return runCatching {
        val query = URI(url).rawQuery ?: return null
        query.split('&').firstNotNullOfOrNull { pair ->
            val key = URLDecoder.decode(pair.substringBefore('='), StandardCharsets.UTF_8.name())
            if (key == name) {
                URLDecoder.decode(pair.substringAfter('=', ""), StandardCharsets.UTF_8.name())
            } else {
                null
            }
        }
    }.getOrNull()
}

/** Percent-encodes [value] for a URL path segment, like `Uri.encode` did. */
internal fun uriEncode(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
