package dev.rushi.apkdownloadhelper.storage

import android.content.Context
import android.net.Uri
import dev.rushi.apkdownloadhelper.BuildConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner
import dev.rushi.apkdownloadhelper.download.readSupportedFormFactors
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadHelperContract
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.screen.helper.inspectArchiveFile
import java.io.File
import java.lang.reflect.Type

/** Outcome of the VirusTotal scan that ran before a hand-off, if any. */
internal data class ScanVerdict(
    val label: String,
    val malicious: Boolean = false,
    val failed: Boolean = false,
    val sha256: String? = null,
    val scannedFiles: Int? = null,
    /** The full result, so the scan card can be reopened from history. */
    val result: VirusTotalScanner.ScanResult? = null
)

internal data class DownloadHistoryEntry(
    val timestamp: Long,
    val appName: String,
    val packageName: String,
    val versionName: String?,
    val sourceName: String,
    val fileName: String,
    val fileKind: String,
    val uri: String,
    val scanVerdict: ScanVerdict? = null,
    /** Expansion data found inside the handed-off container, when it carried any. */
    val obbContents: ObbContents? = null,
    /** Everything the details page needs, saved once at download time. */
    val details: StoredDetails? = null,
    /**
     * Morphe's form factor for the request this file was downloaded for ("tv", ...).
     * Null for phone builds and for every entry recorded before form factors existed.
     */
    val formFactor: String? = null,
    /**
     * True when the file's manifest showed it is not for [formFactor]'s device type (a
     * manual download delivered with a warning). Such a file is never offered again.
     */
    val formFactorMismatch: Boolean = false,
    /** [DownloadLocation] name the file was saved to; null on older entries. */
    val storage: String? = null,
    /** True when saved only as a temporary cache file in "After hand-off" mode. */
    val isCached: Boolean = false
)

/**
 * Whether a stored download can be offered again for [request]: a TV, wearable or car
 * request only reuses a file downloaded for that same device type, and any other request
 * only reuses phone files (entries without a form factor). Before form factors existed
 * every entry was a phone entry, so for those requests nothing changes.
 */
internal fun DownloadHistoryEntry.fitsFormFactorOf(request: HelperRequest): Boolean {
    if (formFactorMismatch) return false
    val wanted = request.formFactor?.takeIf { it.isNonMobile }?.extraValue
    val stored = formFactor?.takeIf { it != DownloadHelperContract.FORM_FACTOR_MOBILE }
    return wanted == stored
}

internal fun DownloadHistoryEntry.storageLocation(): DownloadLocation =
    storage?.let { name -> DownloadLocation.entries.firstOrNull { it.name == name } }
        ?: when {
            uri.contains("media/external/downloads") -> DownloadLocation.EXTERNAL
            uri.isLegacyPublicDownloadsUri() -> DownloadLocation.EXTERNAL
            uri.startsWith("content://com.android.externalstorage") ||
                uri.contains("/tree/") -> DownloadLocation.CUSTOM
            else -> DownloadLocation.INTERNAL
        }

/**
 * Older builds handed out Downloads copies through this app's FileProvider, using the
 * `public_downloads` root (external-path ".") from file_paths.xml. Only that root, under
 * the Helper's own Downloads folder, is public; other FileProvider roots (cache, files,
 * external files, updates) stay INTERNAL.
 */
private fun String.isLegacyPublicDownloadsUri(): Boolean = runCatching {
    val parsed = Uri.parse(this)
    parsed.scheme == "content" &&
        parsed.authority == "${BuildConfig.APPLICATION_ID}.files" &&
        downloadsCopyRelativePaths().any { relativePath ->
            parsed.path?.startsWith("/public_downloads/$relativePath/") == true
        }
}.getOrDefault(false)

internal data class StoredDetails(
    val packageName: String? = null,
    val appName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val minSdkVersion: Int? = null,
    val abis: List<String>? = null,
    val sizeBytes: Long = 0L
)

internal object DownloadHistoryStore {
    private const val PREFS_HISTORY = "download_history"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 50
    private val gson = GsonBuilder()
        .registerTypeAdapter(
            VirusTotalScanner.ScanResult::class.java,
            VirusTotalScanner.ScanResultTypeAdapter()
        )
        .create()
    private val entriesType: Type = object : TypeToken<List<DownloadHistoryEntry>>() {}.type
    private val mutationLock = Any()

    /** Incremented whenever entries are added, removed, or cleared so UIs stay in sync. */
    var revision by mutableIntStateOf(0)
        private set

    fun notifyChanged() {
        revision++
    }

    fun entries(context: Context): List<DownloadHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
            ?: return emptyList()
        return runCatching {
            gson.fromJson<List<DownloadHistoryEntry>>(raw, entriesType).orEmpty()
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, entry: DownloadHistoryEntry) {
        synchronized(mutationLock) {
            // A reused location can hand out new bytes under the same URI: the temp
            // cache reuses one FileProvider URI per file name, and an internal file
            // can reuse the name of an earlier one after retention cleanup. Keep only
            // the newest record for a URI. Distinct saved versions now get unique
            // names in Downloads and the custom folder, so their URIs differ and they
            // are kept side by side.
            val updated = (listOf(entry) + entries(context).filterNot { it.uri == entry.uri })
                .take(MAX_ENTRIES)
            context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES, gson.toJson(updated))
                .apply()
        }
        revision++
    }

    fun removeByUris(context: Context, uris: Set<String>, fileNames: Set<String> = emptySet()) {
        if (uris.isEmpty() && fileNames.isEmpty()) return
        synchronized(mutationLock) {
            val updated = entries(context).filterNot {
                it.uri in uris || (fileNames.isNotEmpty() && it.fileName in fileNames)
            }
            context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES, gson.toJson(updated))
                .apply()
        }
        revision++
    }

    fun clear(context: Context) {
        synchronized(mutationLock) {
            context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE).edit().clear().apply()
        }
        revision++
    }
}

/**
 * True when [file]'s manifest shows it does not run on the TV / Wear OS / car device
 * [request] asked for (a manual download delivered with a warning). Phone requests and a
 * manifest that cannot be read are not judged, as in validation.
 */
internal fun fileMissesFormFactorOf(request: HelperRequest, file: File): Boolean {
    val wanted = request.formFactor?.takeIf { it.isNonMobile } ?: return false
    return readSupportedFormFactors(file)?.let { wanted !in it } == true
}

internal fun Context.recordHandOff(
    request: HelperRequest,
    candidate: DownloadCandidate,
    file: File,
    uri: Uri,
    scanVerdict: ScanVerdict? = null,
    storage: DownloadLocation? = null,
    isCached: Boolean = false
) {
    val obb = obbContentsIn(file)
    val wantedFormFactor = request.formFactor?.takeIf { it.isNonMobile }
    val formFactorMismatch = fileMissesFormFactorOf(request, file)
    val details = runCatching {
        val d = inspectArchiveFile(this, file)
        if (d.packageName.isNullOrBlank() && d.appName.isNullOrBlank() &&
            d.versionName.isNullOrBlank() && d.versionCode == null &&
            d.minSdkVersion == null && d.abis.isEmpty()
        ) {
            null
        } else {
            StoredDetails(
                packageName = d.packageName,
                appName = d.appName,
                versionName = d.versionName,
                versionCode = d.versionCode,
                minSdkVersion = d.minSdkVersion,
                abis = d.abis,
                sizeBytes = file.length()
            )
        }
    }.getOrNull()
    if (obb != null) {
        // Worth a log line of its own: a game that will not start is otherwise
        // indistinguishable from a bad patch, when the usual cause is this data
        // never reaching Android/obb.
        AppLog.record(
            LogLevel.Info,
            "${file.name} includes game data (${obb.summary}). Android loads it from " +
                "Android/obb/${candidate.packageName}, which this app cannot write."
        )
    }
    val actualFileName = runCatching {
        androidx.documentfile.provider.DocumentFile.fromSingleUri(this, uri)?.name
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: file.name

    DownloadHistoryStore.add(
        this,
        DownloadHistoryEntry(
            timestamp = System.currentTimeMillis(),
            appName = candidate.name.ifBlank { request.appName },
            packageName = candidate.packageName,
            versionName = candidate.versionName,
            sourceName = if (candidate.isManualDirectLink) MANUAL_SOURCE_LABEL else candidate.source.label,
            fileName = actualFileName,
            fileKind = candidate.fileKind,
            uri = uri.toString(),
            scanVerdict = scanVerdict,
            obbContents = obb,
            details = details,
            formFactor = wantedFormFactor?.extraValue,
            formFactorMismatch = formFactorMismatch,
            storage = storage?.name,
            isCached = isCached
        )
    )
}

