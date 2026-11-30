package dev.rushi.apkdownloadhelper.ui.model



internal object DownloadHelperContract {
    const val ACTION_DOWNLOAD_ORIGINAL_APK = "app.morphe.manager.action.DOWNLOAD_ORIGINAL_APK"
    const val EXTRA_PROTOCOL_VERSION = "app.morphe.manager.extra.PROTOCOL_VERSION"
    const val EXTRA_CALLER_PACKAGE = "app.morphe.manager.extra.CALLER_PACKAGE"
    const val EXTRA_PACKAGE_NAME = "app.morphe.manager.extra.PACKAGE_NAME"
    const val EXTRA_APP_NAME = "app.morphe.manager.extra.APP_NAME"
    const val EXTRA_VERSION_NAME = "app.morphe.manager.extra.VERSION_NAME"
    const val EXTRA_VERSION_CODE = "app.morphe.manager.extra.VERSION_CODE"
    const val EXTRA_VERSION_CODES = "app.morphe.manager.extra.VERSION_CODES"
    const val EXTRA_COMPATIBLE_VERSION_NAMES = "app.morphe.manager.extra.COMPATIBLE_VERSION_NAMES"
    const val EXTRA_COMPATIBLE_VERSION_CODES = "app.morphe.manager.extra.COMPATIBLE_VERSION_CODES"
    const val EXTRA_SUPPORTED_ABIS = "app.morphe.manager.extra.SUPPORTED_ABIS"
    const val EXTRA_FILE_TYPE = "app.morphe.manager.extra.FILE_TYPE"
    const val EXTRA_REQUESTED_FILE_TYPE = "app.morphe.manager.extra.REQUESTED_FILE_TYPE"
    const val EXTRA_ALLOW_SPLIT_ARCHIVE = "app.morphe.manager.extra.ALLOW_SPLIT_ARCHIVE"
    const val EXTRA_STOCK_INSTALL_REQUIRED = "app.morphe.manager.extra.STOCK_INSTALL_REQUIRED"
    const val EXTRA_INSTALL_STOCK_AFTER_DOWNLOAD = "app.morphe.manager.extra.INSTALL_STOCK_AFTER_DOWNLOAD"
    const val EXTRA_FALLBACK_WEB_URL = "app.morphe.manager.extra.FALLBACK_WEB_URL"
    const val EXTRA_SOURCE_HINT_URLS = "app.morphe.manager.extra.SOURCE_HINT_URLS"

    // Added in protocol version 3. Older Morphe versions send none of these, and the
    // helper must then behave exactly as it did before they existed.
    const val EXTRA_APP_COLOR = "app.morphe.manager.extra.APP_COLOR"
    const val EXTRA_DEVICE_VERSION_CODE = "app.morphe.manager.extra.DEVICE_VERSION_CODE"
    const val EXTRA_MIN_SDK = "app.morphe.manager.extra.MIN_SDK"
    const val EXTRA_FORM_FACTOR = "app.morphe.manager.extra.FORM_FACTOR"
    const val EXTRA_WEB_SEARCH_URL = "app.morphe.manager.extra.WEB_SEARCH_URL"

    // Values of EXTRA_FORM_FACTOR, spelled exactly as Morphe sends them.
    const val FORM_FACTOR_MOBILE = "mobile"
    const val FORM_FACTOR_TV = "tv"
    const val FORM_FACTOR_WEARABLE = "wearable"
    const val FORM_FACTOR_AUTOMOTIVE = "automotive"

    const val EXTRA_RESULT_USE_INSTALLED_APP = "app.morphe.manager.extra.RESULT_USE_INSTALLED_APP"
    const val EXTRA_RESULT_PACKAGE_NAME = "app.morphe.manager.extra.RESULT_PACKAGE_NAME"
    const val EXTRA_RESULT_VERSION_NAME = "app.morphe.manager.extra.RESULT_VERSION_NAME"
    const val EXTRA_RESULT_SOURCE_NAME = "app.morphe.manager.extra.RESULT_SOURCE_NAME"
    const val EXTRA_RESULT_FILE_NAME = "app.morphe.manager.extra.RESULT_FILE_NAME"
}
/**
 * APKMirror's own app-exists endpoint. It returns the latest stable release and its
 * variant pages as JSON, so the latest flow does not have to walk the search, app and
 * uploads pages. The endpoint is private and authenticated with APKUpdater's public
 * client credential; every caller treats a failure as "scrape as before".
 */
