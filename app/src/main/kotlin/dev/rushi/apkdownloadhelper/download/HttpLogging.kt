package dev.rushi.apkdownloadhelper.download

import dev.rushi.apkdownloadhelper.storage.AppLog
import dev.rushi.apkdownloadhelper.storage.LogLevel
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.util.Locale

/**
 * OkHttp interceptor that records each HTTP exchange into the in-app [AppLog]
 * (mirrored to Logcat per the user's setting): the outgoing method + URL,
 * every redirect hop with its status and Location header, and the final
 * response status with elapsed time.
 *
 * Each line is prefixed with the source name inferred from the URL host
 * (e.g. [APKMirror], [APKPure]); [fallbackLabel] is used for hosts that do
 * not map to a known source, like opaque CDN domains. This runs on every
 * OkHttp client in the app (source resolution, downloads, Play), so any
 * failing request is visible in the Logs tab without adb.
 *
 * Works with `followRedirects(true)`: the application interceptor sees one
 * final response whose [Response.priorResponse] chain records each redirect,
 * so no network interceptor is needed to observe the hops.
 */
internal fun httpLoggingInterceptor(fallbackLabel: String = "HTTP"): Interceptor =
    Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        logHttpExchange(request, response, fallbackLabel)
        response
    }

private fun logHttpExchange(request: Request, response: Response, fallbackLabel: String) {
    val cookies = request.header("Cookie")
    val cookieInfo = if (!cookies.isNullOrBlank()) {
        " (Cookies: ${cookies.split(';').map { it.trim().substringBefore('=') }.joinToString()})"
    } else {
        ""
    }
    val apkPureHeader = request.header("ual-access-projecta")
        ?.takeIf(String::isNotBlank)
        ?.let { " (APKPure header: $it)" }
        .orEmpty()
    AppLog.record(
        LogLevel.Info,
        "HTTP > [${sourceLabel(request.url, fallbackLabel)}] ${request.method} ${request.url}$cookieInfo$apkPureHeader"
    )
    val hops = buildList {
        var prior = response.priorResponse
        while (prior != null) {
            add(prior)
            prior = prior.priorResponse
        }
    }.asReversed()
    hops.forEach { hop ->
        val location = hop.header("Location")
        val target = if (location != null) " -> $location" else ""
        AppLog.record(
            LogLevel.Info,
            "HTTP < [${sourceLabel(hop.request.url, fallbackLabel)}] ${hop.code} " +
                "${hop.request.url}$target${responseDetails(hop)}"
        )
    }
    val elapsedMs = response.receivedResponseAtMillis - response.sentRequestAtMillis
    val finalTarget = if (response.code in 300..399) {
        response.header("Location")?.let { " -> $it" }.orEmpty()
    } else {
        ""
    }
    val isHtml = response.header("Content-Type")
        ?.contains("text/html", ignoreCase = true) == true
    val errorSnippet = if (response.code >= 400 && !isHtml) {
        runCatching { response.peekBody(512).string().replace('\n', ' ').trim() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
            ?.take(200)
            ?.let { " body=$it" }
            .orEmpty()
    } else {
        ""
    }
    AppLog.record(
        LogLevel.Info,
        "HTTP < [${sourceLabel(response.request.url, fallbackLabel)}] ${response.code} " +
            "${response.request.url}$finalTarget (${elapsedMs}ms)${responseDetails(response)}$errorSnippet"
    )
}

private fun responseDetails(response: Response): String {
    val parts = mutableListOf<String>()
    response.header("Content-Type")
        ?.takeIf(String::isNotBlank)
        ?.let(parts::add)
    val length = response.body?.contentLength() ?: -1L
    if (length > 0L) parts.add("$length bytes")
    return if (parts.isEmpty()) "" else parts.joinToString(", ", prefix = " (", postfix = ")")
}

private fun sourceLabel(url: HttpUrl, fallback: String): String {
    val host = url.host.lowercase(Locale.US)
    return when {
        "apkmirror" in host -> "APKMirror"
        "uptodown" in host -> "Uptodown"
        "pureapk" in host || "apkpure" in host -> "APKPure"
        "aptoide" in host -> "Aptoide"
        "auroraoss" in host -> "Aurora"
        "android.clients.google.com" in host -> "Play"
        "googleapis" in host || host == "play.google.com" || host.endsWith(".google.com") -> "Google"
        else -> fallback
    }
}

