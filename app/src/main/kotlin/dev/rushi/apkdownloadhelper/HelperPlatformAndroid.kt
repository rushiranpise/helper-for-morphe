package dev.rushi.apkdownloadhelper

import android.os.Build
import android.util.Log
import android.webkit.CookieManager

/**
 * Installs the Android side of [HelperPlatform]: real device ABIs and Android
 * version for source request headers, Logcat for the shared logger, and the
 * in-app browser's cookie store for the shared cookie jar.
 */
internal fun installAndroidHelperPlatform() {
    HelperPlatform.deviceAbis = { Build.SUPPORTED_ABIS.toList() }
    HelperPlatform.androidSdkInt = { Build.VERSION.SDK_INT }
    HelperPlatform.androidRelease = { Build.VERSION.RELEASE ?: "" }
    HelperPlatform.logSink = { priority, tag, message, error ->
        when {
            error != null -> when (priority) {
                6 -> Log.e(tag, message, error)
                5 -> Log.w(tag, message, error)
                else -> Log.d(tag, message, error)
            }
            priority >= 6 -> Log.e(tag, message)
            priority == 5 -> Log.w(tag, message)
            priority == 4 -> Log.i(tag, message)
            else -> Log.d(tag, message)
        }
    }
    HelperPlatform.onCookiesSaved = { url, cookies ->
        runCatching {
            val manager = CookieManager.getInstance() ?: return@runCatching
            cookies.forEach { cookie -> manager.setCookie(url, cookie.toString()) }
            manager.flush()
        }
    }
    HelperPlatform.browserCookiesFor = { url ->
        runCatching { CookieManager.getInstance()?.getCookie(url) }.getOrNull()
    }
}
