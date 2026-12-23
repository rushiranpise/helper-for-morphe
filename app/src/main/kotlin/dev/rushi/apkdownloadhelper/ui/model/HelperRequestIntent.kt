package dev.rushi.apkdownloadhelper.ui.model

import android.content.Intent

/** Builds a request from the intent Morphe Manager sends. */
internal fun HelperRequest.Companion.from(intent: Intent): HelperRequest? {
    if (intent.action != DownloadHelperContract.ACTION_DOWNLOAD_ORIGINAL_APK) return null
    val packageName = intent.getStringExtra(DownloadHelperContract.EXTRA_PACKAGE_NAME)
        ?.takeIf { it.isNotBlank() }
        ?: return null

    return HelperRequest(
        callerPackage = intent.getStringExtra(DownloadHelperContract.EXTRA_CALLER_PACKAGE)
            ?: "app.morphe.manager",
        packageName = packageName,
        appName = intent.getStringExtra(DownloadHelperContract.EXTRA_APP_NAME) ?: packageName,
        versionName = intent.getStringExtra(DownloadHelperContract.EXTRA_VERSION_NAME),
        versionCode = if (intent.hasExtra(DownloadHelperContract.EXTRA_VERSION_CODE)) {
            // Callers send the version code as either an Int (am --ei, some
            // app stores) or a Long. getLongExtra silently returns the
            // default for Int extras, so try Long first and fall back to Int.
            intent.getLongExtra(DownloadHelperContract.EXTRA_VERSION_CODE, 0L)
                .takeIf { it > 0L }
                ?: intent.getIntExtra(DownloadHelperContract.EXTRA_VERSION_CODE, 0)
                    .toLong()
                    .takeIf { it > 0L }
        } else {
            null
        },
        versionCodes = intent
            .getLongArrayExtra(DownloadHelperContract.EXTRA_VERSION_CODES)
            ?.filter { it > 0L }
            ?.toSet()
            .orEmpty(),
        compatibleVersionNames = intent
            .getStringArrayListExtra(DownloadHelperContract.EXTRA_COMPATIBLE_VERSION_NAMES)
            ?.toSet()
            .orEmpty(),
        compatibleVersionCodes = intent
            .getLongArrayExtra(DownloadHelperContract.EXTRA_COMPATIBLE_VERSION_CODES)
            ?.filter { it > 0L }
            ?.toSet()
            .orEmpty(),
        supportedAbis = intent
            .getStringArrayExtra(DownloadHelperContract.EXTRA_SUPPORTED_ABIS)
            ?.toList()
            .orEmpty(),
        requestedFileType = intent.getStringExtra(DownloadHelperContract.EXTRA_FILE_TYPE)
            ?: intent.getStringExtra(DownloadHelperContract.EXTRA_REQUESTED_FILE_TYPE),
        allowSplitArchive = intent.getBooleanExtra(DownloadHelperContract.EXTRA_ALLOW_SPLIT_ARCHIVE, false),
        stockInstallRequired = intent.getBooleanExtra(
            DownloadHelperContract.EXTRA_STOCK_INSTALL_REQUIRED,
            intent.getBooleanExtra(DownloadHelperContract.EXTRA_INSTALL_STOCK_AFTER_DOWNLOAD, false)
        ),
        fallbackWebUrl = intent.getStringExtra(DownloadHelperContract.EXTRA_FALLBACK_WEB_URL)
            ?: "https://www.apkmirror.com/?post_type=app_release&searchtype=app&s=$packageName",
        sourceHintUrls = intent
            .getStringArrayListExtra(DownloadHelperContract.EXTRA_SOURCE_HINT_URLS)
            .orEmpty(),
        formFactor = FormFactor.fromExtra(
            intent.getStringExtra(DownloadHelperContract.EXTRA_FORM_FACTOR)
        ),
        deviceVersionCode = intent.positiveLongExtra(DownloadHelperContract.EXTRA_DEVICE_VERSION_CODE),
        minSdk = intent.positiveIntExtra(DownloadHelperContract.EXTRA_MIN_SDK),
        appColor = if (intent.hasExtra(DownloadHelperContract.EXTRA_APP_COLOR)) {
            intent.getIntExtra(DownloadHelperContract.EXTRA_APP_COLOR, 0)
        } else {
            null
        },
        webSearchUrl = webSearchUrlOrNull(
            intent.getStringExtra(DownloadHelperContract.EXTRA_WEB_SEARCH_URL)
        )
    )
}

/** A positive long extra sent as either a long or an int, or null when absent. */
private fun Intent.positiveLongExtra(name: String): Long? {
    if (!hasExtra(name)) return null
    return getLongExtra(name, 0L).takeIf { it > 0L }
        ?: getIntExtra(name, 0).toLong().takeIf { it > 0L }
}

/** A positive int extra sent as either an int or a long, or null when absent. */
private fun Intent.positiveIntExtra(name: String): Int? {
    if (!hasExtra(name)) return null
    return getIntExtra(name, 0).takeIf { it > 0 }
        ?: getLongExtra(name, 0L).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
}
