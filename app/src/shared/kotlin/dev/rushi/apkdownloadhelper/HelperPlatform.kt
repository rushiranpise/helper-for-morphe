package dev.rushi.apkdownloadhelper

import com.google.gson.Gson
import okhttp3.Cookie

internal const val TAG = "ApkDownloadHelper"
internal val DOWNLOAD_FILE_KIND_ORDER = listOf("apk", "apkm", "apks", "xapk")
internal val DOWNLOAD_FILE_KIND_SET = DOWNLOAD_FILE_KIND_ORDER.toSet()
internal val SPLIT_ARCHIVE_FILE_KINDS = setOf("apkm", "apks", "xapk")
internal val DOWNLOAD_FILE_KIND_REGEX = Regex("""apkm|apks|xapk|apk""", RegexOption.IGNORE_CASE)
internal val gson = Gson()

/**
 * Hooks for facts only the platform knows. The Android app installs the real values
 * in MainActivity. The desktop helper keeps the defaults: no browser cookies, console
 * logging, and no phone ABIs or Android version to send to sources.
 */
internal object HelperPlatform {
    /** ABIs of the device the helper runs on, used when a request names none. */
    var deviceAbis: () -> List<String> = { emptyList() }

    /** Android SDK level of the helper device, or 0 when not running on Android. */
    var androidSdkInt: () -> Int = { 0 }

    /** Android release string of the helper device, or "" when not running on Android. */
    var androidRelease: () -> String = { "" }

    /** Mirrors a Set-Cookie response into the in-app browser's cookie store. */
    var onCookiesSaved: (url: String, cookies: List<Cookie>) -> Unit = { _, _ -> }

    /** Cookie request header the in-app browser holds for [url], or null. */
    var browserCookiesFor: (url: String) -> String? = { null }

    /** Where shared logging goes. The default writes to stderr for the desktop helper. */
    var logSink: (priority: Int, tag: String, message: String, error: Throwable?) -> Unit =
        { _, tag, message, error ->
            System.err.println("[$tag] $message")
            error?.printStackTrace()
        }
}

/** Logger for shared source and download code; the Android app forwards it to Logcat. */
internal object HelperLog {
    fun d(tag: String, message: String) = HelperPlatform.logSink(3, tag, message, null)
    fun i(tag: String, message: String) = HelperPlatform.logSink(4, tag, message, null)
    fun i(tag: String, message: String, error: Throwable) = HelperPlatform.logSink(4, tag, message, error)
    fun w(tag: String, message: String) = HelperPlatform.logSink(5, tag, message, null)
    fun w(tag: String, message: String, error: Throwable) = HelperPlatform.logSink(5, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = HelperPlatform.logSink(6, tag, message, error)
}
