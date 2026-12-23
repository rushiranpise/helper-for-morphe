package dev.rushi.apkdownloadhelper.ui.screen.captcha

import android.webkit.CookieManager

/**
 * Cookies the browser holds for a captured file URL, combining cookies from both
 * the download URL and the referer page that produced it (which carries the Cloudflare clearance).
 */
internal fun browserCookieHeader(downloadUrl: String, referer: String?): String? {
    val manager = CookieManager.getInstance()
    val downloadCookies = manager.getCookie(downloadUrl)?.takeIf(String::isNotBlank)
    // A referer on another site has no business supplying cookies for the file.
    // Same-site page cookies stay useful for Cloudflare's clearance pair.
    val refererCookies = referer
        ?.takeIf { sameCookieSite(downloadUrl, it) }
        ?.let { manager.getCookie(it) }
        ?.takeIf(String::isNotBlank)
    return when {
        downloadCookies != null && refererCookies != null -> mergeCookieHeaders(downloadCookies, refererCookies)
        downloadCookies != null -> downloadCookies
        else -> refererCookies
    }
}
