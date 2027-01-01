package dev.rushi.apkdownloadhelper.ui.screen.helper

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource

import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import dev.chrisbanes.haze.HazeState
import dev.rushi.apkdownloadhelper.BuildConfig
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.download.collectArchiveAbis
import dev.rushi.apkdownloadhelper.download.isSplitApkContainer
import dev.rushi.apkdownloadhelper.download.readDownloadedApkMetadata
import dev.rushi.apkdownloadhelper.formatHistoryTimestamp
import dev.rushi.apkdownloadhelper.isHistoryUriUsable
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryStore
import dev.rushi.apkdownloadhelper.storage.ScanVerdict
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.UpdateMode
import dev.rushi.apkdownloadhelper.storage.downloadsCopyRelativePath
import dev.rushi.apkdownloadhelper.storage.externalDownloadsDir
import dev.rushi.apkdownloadhelper.storage.DownloadLocation
import dev.rushi.apkdownloadhelper.storage.customFolderName
import dev.rushi.apkdownloadhelper.storage.storageLocation
import dev.rushi.apkdownloadhelper.storage.temporaryDownloadsDir
import dev.rushi.apkdownloadhelper.storage.untrackCustomDownload
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryEntry
import dev.rushi.apkdownloadhelper.storage.downloadsCopyDirs
import dev.rushi.apkdownloadhelper.storage.downloadsCopyRelativePathArgs
import dev.rushi.apkdownloadhelper.storage.downloadsCopyRelativePathSelection
import dev.rushi.apkdownloadhelper.storage.trackedCustomDownloadUris
import dev.rushi.apkdownloadhelper.sources.namedAbis
import dev.rushi.apkdownloadhelper.ui.shared.appcard.AppListCard
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton
import dev.rushi.apkdownloadhelper.ui.shared.button.GlassHeaderButton
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppAlertDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.ChangelogBottomSheet
import dev.rushi.apkdownloadhelper.ui.shared.dialog.UpdatePromptDialog
import dev.rushi.apkdownloadhelper.ui.shared.layout.AppWordmark
import dev.rushi.apkdownloadhelper.ui.shared.state.EmptyLaunchState
import dev.rushi.apkdownloadhelper.ui.theme.AppColors
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.animatedListItem
import dev.rushi.apkdownloadhelper.ui.theme.glassFill
import dev.rushi.apkdownloadhelper.ui.theme.hazeSourceIfEnabled
import dev.rushi.apkdownloadhelper.ui.theme.pressScale
import dev.rushi.apkdownloadhelper.ui.theme.rememberMorphePillShape
import dev.rushi.apkdownloadhelper.ui.util.formatBytes
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import dev.rushi.apkdownloadhelper.updater.MorpheArchive
import dev.rushi.apkdownloadhelper.updater.UpdateInfo
import dev.rushi.apkdownloadhelper.updater.UpdateManager
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SUPPORTED_ARCHIVE_EXTENSIONS = setOf("apk", "apks", "apkm", "xapk")

internal data class StoredApkCardItem(
    val id: String,
    val uri: Uri,
    val fileName: String,
    val fileKind: String,
    val versionName: String?,
    val versionCode: Long?,
    val sourceName: String,
    val locationLabel: String,
    val sizeBytes: Long,
    val timestamp: Long,
    val app: ArchiveApp,
    val installed: Boolean,
    val subtitleText: String,
    val abis: List<String> = emptyList(),
    val minSdkVersion: Int? = null,
    val obbSummary: String? = null,
    val scanVerdict: ScanVerdict? = null,
    /** True when the file lives in the app's cache or app-specific storage. */
    val isPrivate: Boolean = false
)

private fun String.hasSupportedArchiveExtension(): Boolean =
    substringAfterLast('.', "").lowercase(Locale.US) in SUPPORTED_ARCHIVE_EXTENSIONS

internal data class ResolvedArchiveDetails(
    val packageName: String? = null,
    val appName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val minSdkVersion: Int? = null,
    val abis: List<String> = emptyList()
)

internal fun inspectArchiveFile(context: Context, file: File): ResolvedArchiveDetails =
    inspectArchiveUri(context, Uri.fromFile(file), file.name, file)

/** Random-access read of APKM / APKS / XAPK: no full-bundle streaming. */
private fun inspectBundleFast(context: Context, file: File): ResolvedArchiveDetails? = runCatching {
    java.util.zip.ZipFile(file).use { zip ->
        var pkg: String? = null
        var label: String? = null
        var verName: String? = null
        var verCode: Long? = null
        var minSdk: Int? = null
        val abis = LinkedHashSet<String>()
        val names = zip.entries().asSequence().map { it.name }.toList()

        // A bad metadata file must not hide the ABIs found in the archive.
        zip.getEntry("info.json")?.let { e ->
            runCatching {
                val json = JSONObject(zip.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8))
                pkg = json.optString("pname").takeIf { it.isNotBlank() } ?: pkg
                label = json.optString("app_name").takeIf { it.isNotBlank() } ?: label
                verName = json.optString("release_version").takeIf { it.isNotBlank() }
                    ?: json.optString("version").takeIf { it.isNotBlank() }
                val vc = json.optLong("version_code", -1L)
                if (vc > 0L) verCode = vc
                json.optString("min_api").toIntOrNull()?.takeIf { it > 0 }?.let { minSdk = it }
                json.optJSONArray("arches")?.let { arr ->
                    for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(abis::add)
                }
            }
        }
        zip.getEntry("manifest.json")?.let { e ->
            runCatching {
                val json = JSONObject(zip.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8))
                pkg = json.optString("package_name").takeIf { it.isNotBlank() } ?: pkg
                label = json.optString("name").takeIf { it.isNotBlank() } ?: label
                verName = json.optString("version_name").takeIf { it.isNotBlank() } ?: verName
                val vc = json.optLong("version_code", -1L)
                if (vc > 0L) verCode = vc
                json.optString("min_sdk_version").toIntOrNull()?.takeIf { it > 0 }?.let { minSdk = it }
            }
        }
        // lib/ folders, split APK names, and native libraries inside nested APKs.
        abis.addAll(zip.collectArchiveAbis())
        // APKS (bundletool) has no metadata file, so read the base split.
        if (verName == null || pkg == null) {
            val base = names.firstOrNull {
                val l = it.lowercase(Locale.US)
                l.endsWith("base-master.apk") || l.endsWith("/base.apk") || l == "base.apk"
            } ?: names.firstOrNull {
                val l = it.lowercase(Locale.US)
                l.endsWith(".apk") && "config." !in l && "split_" !in l
            }
            val entry = base?.let { zip.getEntry(it) }
            if (entry != null) {
                val tmp = File.createTempFile("inspect_", ".apk", context.cacheDir)
                try {
                    zip.getInputStream(entry).use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    val meta = context.readDownloadedApkMetadata(tmp)
                    pkg = meta?.packageName ?: pkg
                    verName = meta?.versionName ?: verName
                    verCode = meta?.versionCode ?: verCode
                    minSdk = meta?.minSdkVersion ?: minSdk
                } finally {
                    tmp.delete()
                }
            }
        }
        ResolvedArchiveDetails(pkg, label, verName, verCode, minSdk, abis.toList())
    }
}.getOrNull()

private fun inspectArchiveUri(
    context: Context,
    uri: Uri,
    fileName: String,
    localFile: File?
): ResolvedArchiveDetails {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)

    // A local file is read by its contents, not its name: a split container can be
    // served as .apk, and a standalone APK can carry a bundle extension.
    if (localFile != null && localFile.isFile) {
        if (localFile.isSplitApkContainer()) {
            inspectBundleFast(context, localFile)?.let { return it }
        } else {
            val meta = runCatching { context.readDownloadedApkMetadata(localFile) }.getOrNull()
            return ResolvedArchiveDetails(
                packageName = meta?.packageName,
                versionName = meta?.versionName,
                versionCode = meta?.versionCode,
                minSdkVersion = meta?.minSdkVersion,
                abis = extractAbisFromApkFile(localFile)
            )
        }
    }

    // 1. Single APK behind a content URI: copy it out so the normal APK reader
    // can parse its package and version, then delete the temporary copy.
    if (ext == "apk" && localFile == null) {
        return runCatching {
            val tmp = File.createTempFile("inspect_", ".apk", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Could not open the APK")
                if (tmp.isSplitApkContainer()) {
                    inspectBundleFast(context, tmp) ?: ResolvedArchiveDetails()
                } else {
                    val meta = context.readDownloadedApkMetadata(tmp)
                    ResolvedArchiveDetails(
                        packageName = meta?.packageName,
                        versionName = meta?.versionName,
                        versionCode = meta?.versionCode,
                        minSdkVersion = meta?.minSdkVersion,
                        abis = extractAbisFromApkFile(tmp)
                    )
                }
            } finally {
                tmp.delete()
            }
        }.getOrDefault(ResolvedArchiveDetails())
    }

    // 2. Split archive (.apkm, .apks, .xapk) via stream
    return runCatching {
        val input = if (localFile != null && localFile.isFile) {
            localFile.inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        } ?: return ResolvedArchiveDetails()

        var pkg: String? = null
        var label: String? = null
        var verName: String? = null
        var verCode: Long? = null
        var minSdk: Int? = null
        val abis = LinkedHashSet<String>()

        ZipInputStream(input.buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name
                val lower = entryName.lowercase(Locale.US)
                when {
                    // APKMirror .apkm metadata
                    lower == "info.json" -> {
                        val json = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                        pkg = json.optString("pname").takeIf { it.isNotBlank() } ?: pkg
                        label = json.optString("app_name").takeIf { it.isNotBlank() } ?: label
                        verName = json.optString("release_version").takeIf { it.isNotBlank() }
                            ?: json.optString("version").takeIf { it.isNotBlank() }
                            ?: verName
                        val vc = json.optLong("version_code", -1L)
                        if (vc > 0L) verCode = vc
                        val minApi = json.optString("min_api").toIntOrNull()
                        if (minApi != null && minApi > 0) minSdk = minApi
                        val arches = json.optJSONArray("arches")
                        if (arches != null) {
                            for (i in 0 until arches.length()) {
                                arches.optString(i).takeIf { it.isNotBlank() }?.let(abis::add)
                            }
                        }
                    }
                    // XAPK manifest.json
                    lower == "manifest.json" -> {
                        val json = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                        pkg = json.optString("package_name").takeIf { it.isNotBlank() } ?: pkg
                        label = json.optString("name").takeIf { it.isNotBlank() } ?: label
                        verName = json.optString("version_name").takeIf { it.isNotBlank() } ?: verName
                        val vc = json.optLong("version_code", -1L)
                        if (vc > 0L) verCode = vc
                        val minApi = json.optString("min_sdk_version").toIntOrNull()
                        if (minApi != null && minApi > 0) minSdk = minApi
                    }
                    // Native libs inside a single APK
                    lower.startsWith("lib/") -> {
                        val parts = entryName.split('/')
                        if (parts.size >= 3 && parts[1].isNotBlank()) {
                            abis.add(parts[1])
                        }
                    }
                    // Split APK filenames like split_config.arm64_v8a.apk
                    lower.endsWith(".apk") -> {
                        abis.addAll(entryName.namedAbis())
                        if (verName == null && (
                                lower == "base.apk" ||
                                    lower == "$pkg.apk" ||
                                    lower.endsWith("base-master.apk")
                                )
                        ) {
                            val tmp = File.createTempFile("inspect_", ".apk", context.cacheDir)
                            try {
                                tmp.outputStream().use { out -> zis.copyTo(out) }
                                val meta = context.readDownloadedApkMetadata(tmp)
                                pkg = meta?.packageName ?: pkg
                                verName = meta?.versionName ?: verName
                                verCode = meta?.versionCode ?: verCode
                                minSdk = meta?.minSdkVersion ?: minSdk
                            } finally {
                                tmp.delete()
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        ResolvedArchiveDetails(
            packageName = pkg,
            appName = label,
            versionName = verName,
            versionCode = verCode,
            minSdkVersion = minSdk,
            abis = abis.toList()
        )
    }.getOrDefault(ResolvedArchiveDetails())
}

private fun extractAbisFromApkFile(file: File): List<String> = runCatching {
    val abis = LinkedHashSet<String>()
    java.util.zip.ZipFile(file).use { zip ->
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val name = entries.nextElement().name
            if (name.startsWith("lib/")) {
                val parts = name.split('/')
                if (parts.size >= 3 && parts[1].isNotBlank()) {
                    abis.add(parts[1])
                }
            }
        }
    }
    abis.toList()
}.getOrDefault(emptyList())

private fun loadCachedHistoryItems(context: Context): List<StoredApkCardItem> {
    val archiveAppsByPkg = MorpheArchive.inMemoryIndex?.apps?.associateBy { it.packageName }.orEmpty()
    val cachedIconColors = MorpheArchive.cachedIconColors(context)
    val seenUris = HashSet<String>()
    val results = mutableListOf<StoredApkCardItem>()
    for (entry in DownloadHistoryStore.entries(context)) {
        if (!entry.fileName.hasSupportedArchiveExtension()) continue
        if (!seenUris.add(entry.uri)) continue
        val uri = Uri.parse(entry.uri)
        val location = entry.storageLocation()
        val size = entry.details?.sizeBytes?.takeIf { it > 0L } ?: 0L
        val fullLabel = when {
            entry.isCached -> context.getString(R.string.helper_location_cached_temp)
            location == DownloadLocation.INTERNAL -> context.getString(R.string.helper_location_internal)
            location == DownloadLocation.EXTERNAL -> context.getString(R.string.helper_location_downloads_path)
            else -> context.getString(R.string.helper_location_custom)
        }
        val shortLabel = when {
            entry.isCached -> context.getString(R.string.helper_location_cached)
            location == DownloadLocation.INTERNAL -> context.getString(R.string.helper_location_internal_short)
            location == DownloadLocation.EXTERNAL -> context.getString(R.string.helper_location_downloads)
            else -> context.getString(R.string.helper_location_custom)
        }
        val saved = entry.details
        val pkg = entry.packageName.takeIf { it.isNotBlank() }
            ?: saved?.packageName?.takeIf { it.isNotBlank() }
            ?: entry.fileName.substringBefore('-').substringBefore('_').substringBeforeLast('.')
        val baseArchive = archiveAppsByPkg[pkg]
        val resolvedIconColor = baseArchive?.iconColor?.takeIf { it.isNotBlank() }
            ?: cachedIconColors[pkg]
        val resolvedName = entry.appName.takeIf { it.isNotBlank() }
            ?: saved?.appName?.takeIf { it.isNotBlank() }
            ?: baseArchive?.name?.takeIf { it.isNotBlank() }
            ?: pkg
        val version = entry.versionName?.takeIf { it.isNotBlank() }
            ?: saved?.versionName?.takeIf { it.isNotBlank() }
        val extKind = entry.fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val kind = extKind.takeIf { it in SUPPORTED_ARCHIVE_EXTENSIONS }
            ?: entry.fileKind.takeIf { it.isNotBlank() && !it.equals("web", ignoreCase = true) }
            ?: "apk"
        val app = baseArchive?.copy(name = resolvedName, iconColor = resolvedIconColor) ?: ArchiveApp(
            packageName = pkg,
            name = resolvedName,
            versions = listOfNotNull(version),
            iconColor = resolvedIconColor
        )
        val subtitleParts = buildList {
            add(formatHistoryTimestamp(entry.timestamp))
            add(shortLabel)
            if (size > 0L) add(size.formatBytes())
        }
        results.add(
            StoredApkCardItem(
                id = entry.uri,
                uri = uri,
                fileName = entry.fileName,
                fileKind = kind,
                versionName = version,
                versionCode = saved?.versionCode,
                sourceName = entry.sourceName,
                locationLabel = fullLabel,
                sizeBytes = size,
                timestamp = entry.timestamp,
                app = app,
                installed = false,
                subtitleText = subtitleParts.joinToString(" \u00b7 "),
                abis = saved?.abis.orEmpty(),
                minSdkVersion = saved?.minSdkVersion,
                obbSummary = entry.obbContents?.summary,
                scanVerdict = entry.scanVerdict,
                isPrivate = location == DownloadLocation.INTERNAL
            )
        )
    }
    return results.sortedByDescending { it.timestamp }
}

private fun loadAllStoredApkItems(context: Context, settings: HelperSettings): List<StoredApkCardItem> {
    // Runs asynchronously on Dispatchers.IO after the initial cached history cards
    // are already displayed, so restoring iconColor/iconUrl from the cached index
    // keeps card colors matching Find apps without blocking the first frame.
    val archiveAppsByPkg = runCatching {
        MorpheArchive.loadCachedIndex(context)?.apps?.associateBy { it.packageName }
    }.getOrNull().orEmpty()
    val seenUris = HashSet<String>()
    val results = mutableListOf<StoredApkCardItem>()

    val historyEntries = DownloadHistoryStore.entries(context)
    // Files without a history row (history is capped and can be cleared) stay listed
    // and manageable: they are found on disk and shown like any other entry.
    val entries = historyEntries +
        untrackedStorageEntries(context, historyEntries.mapTo(HashSet()) { it.uri })
    for (entry in entries) {
        if (!entry.fileName.hasSupportedArchiveExtension()) continue
        if (!seenUris.add(entry.uri)) continue
        if (!context.isHistoryUriUsable(entry.uri)) continue
        val uri = Uri.parse(entry.uri)
        val size = contentLength(context, uri).takeIf { it > 0L }
            ?: entry.details?.sizeBytes?.takeIf { it > 0L }
            ?: continue

        val location = entry.storageLocation()
        val fullLabel = when {
            entry.isCached -> context.getString(R.string.helper_location_cached_temp)
            location == DownloadLocation.INTERNAL -> context.getString(R.string.helper_location_internal)
            location == DownloadLocation.EXTERNAL -> context.getString(R.string.helper_location_downloads_path)
            else -> dev.rushi.apkdownloadhelper.storage.customFolderRelativePath(
                context,
                uri,
                settings.downloadCustomTreeUri
            ) ?: context.getString(R.string.helper_location_custom)
        }
        val shortLabel = when {
            entry.isCached -> context.getString(R.string.helper_location_cached)
            location == DownloadLocation.INTERNAL -> context.getString(R.string.helper_location_internal_short)
            location == DownloadLocation.EXTERNAL -> context.getString(R.string.helper_location_downloads)
            else -> context.getString(R.string.helper_location_custom)
        }

        val saved = entry.details
        val parsedMeta = if (saved != null) {
            ResolvedArchiveDetails(
                packageName = saved.packageName,
                appName = saved.appName,
                versionName = saved.versionName,
                versionCode = saved.versionCode,
                minSdkVersion = saved.minSdkVersion,
                abis = saved.abis.orEmpty()
            )
        } else {
            inspectArchiveUri(context, uri, entry.fileName, null)
        }
        val pkg = entry.packageName.takeIf { it.isNotBlank() }
            ?: parsedMeta.packageName?.takeIf { it.isNotBlank() }
            ?: entry.fileName.substringBefore('-').substringBefore('_').substringBeforeLast('.')
        val baseArchive = archiveAppsByPkg[pkg]
        val resolvedName = entry.appName.takeIf { it.isNotBlank() }
            ?: parsedMeta.appName?.takeIf { it.isNotBlank() }
            ?: baseArchive?.name?.takeIf { it.isNotBlank() }
            ?: pkg
        val installedPkgInfo = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        val version = entry.versionName?.takeIf { it.isNotBlank() }
            ?: parsedMeta.versionName?.takeIf { it.isNotBlank() }
            ?: installedPkgInfo?.versionName?.takeIf { it.isNotBlank() }
        val extKind = entry.fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val kind = extKind.takeIf { it in SUPPORTED_ARCHIVE_EXTENSIONS }
            ?: entry.fileKind.takeIf { it.isNotBlank() && !it.equals("web", ignoreCase = true) }
            ?: "apk"
        val app = baseArchive?.copy(name = resolvedName) ?: ArchiveApp(
            packageName = pkg,
            name = resolvedName,
            versions = listOfNotNull(version)
        )

        results.add(
            StoredApkCardItem(
                id = entry.uri,
                uri = uri,
                fileName = entry.fileName,
                fileKind = kind,
                versionName = version,
                versionCode = parsedMeta.versionCode,
                sourceName = entry.sourceName,
                locationLabel = fullLabel,
                sizeBytes = size,
                timestamp = entry.timestamp,
                app = app,
                installed = installedPkgInfo != null,
                subtitleText = listOf(
                    formatHistoryTimestamp(entry.timestamp),
                    shortLabel,
                    size.formatBytes()
                ).joinToString(" \u00b7 "),
                abis = parsedMeta.abis,
                minSdkVersion = parsedMeta.minSdkVersion,
                obbSummary = entry.obbContents?.summary,
                scanVerdict = entry.scanVerdict,
                isPrivate = location == DownloadLocation.INTERNAL
            )
        )
    }
    return results.sortedByDescending { it.timestamp }
}

internal fun deleteStoredApkFromEverywhere(context: Context, item: StoredApkCardItem): Boolean {
    // Delete only the exact selected URI so identical files in other storage
    // locations (or duplicate downloads in the same location) remain untouched.
    var reportedDeleted = false
    runCatching {
        reportedDeleted = if (item.uri.scheme == "content") {
            context.contentResolver.delete(item.uri, null, null) > 0
        } else {
            item.uri.path?.let { File(it).delete() } == true
        }
    }
    var presence = uriPresence(context, item.uri)
    if (presence == UriPresence.PRESENT) {
        runCatching {
            if (DocumentFile.fromSingleUri(context, item.uri)?.delete() == true) {
                reportedDeleted = true
            }
        }
        presence = uriPresence(context, item.uri)
    }

    // Success only when the provider confirmed the delete, or an authoritative check
    // shows the file is gone. A read that failed because access was lost stays
    // unverifiable: the tracked URI and the history row are kept so it can be retried.
    val gone = presence == UriPresence.ABSENT ||
        (reportedDeleted && presence != UriPresence.PRESENT)
    if (gone) runCatching { context.untrackCustomDownload(item.uri) }
    return gone
}

private fun contentLength(context: Context, uri: Uri): Long = runCatching {
    when {
        uri.scheme == "file" -> uri.path?.let { File(it).length() } ?: 0L
        else -> context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    }
}.getOrDefault(0L)

private enum class UriPresence { PRESENT, ABSENT, UNKNOWN }

private fun uriPresence(context: Context, uri: Uri): UriPresence {
    if (uri.scheme == "file") {
        return if (uri.path?.let { File(it).exists() } == true) UriPresence.PRESENT else UriPresence.ABSENT
    }
    // FileProvider answers metadata queries for deleted files, so DocumentFile.exists()
    // reported "still there". Opening the stream fails for a missing file. Only a
    // FileNotFoundException proves absence; lost access or a provider error does not.
    return try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { UriPresence.PRESENT }
            ?: UriPresence.UNKNOWN
    } catch (error: java.io.FileNotFoundException) {
        UriPresence.ABSENT
    } catch (error: Exception) {
        UriPresence.UNKNOWN
    }
}

/** Saved APK files that have no history row, found on disk so they stay manageable. */
private fun untrackedStorageEntries(
    context: Context,
    knownUris: Set<String>
): List<DownloadHistoryEntry> {
    val found = mutableListOf<DownloadHistoryEntry>()
    fun add(uri: Uri, name: String, modified: Long, location: DownloadLocation) {
        val key = uri.toString()
        if (key in knownUris || !name.hasSupportedArchiveExtension()) return
        found += DownloadHistoryEntry(
            timestamp = modified.takeIf { it > 0L } ?: System.currentTimeMillis(),
            appName = "",
            packageName = "",
            versionName = null,
            sourceName = context.getString(R.string.helper_saved_file_source),
            fileName = name,
            fileKind = name.substringAfterLast('.', "").lowercase(Locale.US),
            uri = key,
            storage = location.name
        )
    }

    // Visible copies in Downloads (current and legacy folders)
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.DATE_MODIFIED
                ),
                downloadsCopyRelativePathSelection(),
                downloadsCopyRelativePathArgs(),
                null
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    add(
                        ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            cursor.getLong(idIndex)
                        ),
                        cursor.getString(nameIndex).orEmpty(),
                        cursor.getLong(modifiedIndex) * 1000L,
                        DownloadLocation.EXTERNAL
                    )
                }
            }
        } else {
            downloadsCopyDirs()
                .flatMap { dir -> dir.listFiles()?.filter { it.isFile }.orEmpty() }
                .forEach { file ->
                    add(
                        FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file),
                        file.name,
                        file.lastModified(),
                        DownloadLocation.EXTERNAL
                    )
                }
        }
    }

    // Copies in the custom folder
    runCatching { context.trackedCustomDownloadUris() }.getOrDefault(emptySet()).forEach { raw ->
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@forEach
        val document = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
            ?: return@forEach
        val name = runCatching { document.name }.getOrNull() ?: return@forEach
        add(
            uri,
            name,
            runCatching { document.lastModified() }.getOrDefault(0L),
            DownloadLocation.CUSTOM
        )
    }

    // App-private files
    runCatching {
        listOfNotNull(context.temporaryDownloadsDir(), context.externalDownloadsDir())
            .flatMap { dir ->
                dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }.orEmpty()
            }
            .forEach { file ->
                add(
                    FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file),
                    file.name,
                    file.lastModified(),
                    DownloadLocation.INTERNAL
                )
            }
    }
    return found
}

//==================================================
// Normal App Open
//==================================================

@Composable
internal fun HelperStandaloneContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenMorphe: () -> Unit,
    onOpenTracking: () -> Unit = {},
    hideTracking: Boolean = false,
    onOpenStoredItem: (StoredApkCardItem) -> Unit = {},
    onStoredItemsLoaded: (List<StoredApkCardItem>) -> Unit = {},
    launchAvailableUpdate: UpdateInfo? = null,
    suppressUpdatePrompt: Boolean = false
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnStoredItemsLoaded by rememberUpdatedState(onStoredItemsLoaded)
    val listState = rememberLazyListState()
    val headerHaze = remember { HazeState() }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Seed with status bar + vertical padding (24.dp) + header row (52.dp) so the
    // first frame never renders cards or EmptyLaunchState behind the header.
    var headerHeightDp by remember(statusBarTop) { mutableStateOf(statusBarTop + 76.dp) }
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    val historyRevision = DownloadHistoryStore.revision
    var storedItems by remember {
        mutableStateOf(loadCachedHistoryItems(context))
    }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var showChangelogSheet by remember { mutableStateOf(false) }
    var downloadingVersion by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedUpdateFile by remember { mutableStateOf<File?>(null) }
    var readyToInstallVersion by remember { mutableStateOf<String?>(null) }
    var cancelRequested by remember { mutableStateOf(false) }
    var promptDismissed by remember { mutableStateOf(false) }

    // Reuse the single launch check performed by MainActivity instead of calling
    // UpdateManager.checkOnLaunch a second time from composition.
    LaunchedEffect(suppressUpdatePrompt, launchAvailableUpdate, settings.updatePopup, settings.updateMode) {
        if (suppressUpdatePrompt) {
            // Release navigation takes over: stop any active download without
            // recording a snooze, and drop the prompt.
            if (availableUpdate != null) promptDismissed = true
            cancelRequested = true
            downloadingVersion = null
            downloadProgress = 0f
            downloadedUpdateFile?.delete()
            downloadedUpdateFile = null
            readyToInstallVersion = null
            availableUpdate = null
            return@LaunchedEffect
        }
        if (promptDismissed) return@LaunchedEffect
        if (settings.updatePopup && settings.updateMode == UpdateMode.NOTIFY) {
            availableUpdate = launchAvailableUpdate
        }
    }

    val resources = LocalResources.current
    LaunchedEffect(downloadingVersion) {
        val info = availableUpdate ?: return@LaunchedEffect
        val targetVersion = downloadingVersion ?: return@LaunchedEffect
        if (info.version != targetVersion) return@LaunchedEffect

        downloadProgress = 0f
        try {
            val file = UpdateManager.download(context, info) { copied, total ->
                if (total > 0L) {
                    downloadProgress = (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                }
            }
            downloadProgress = 1f
            val verification = UpdateManager.verifyDownloadedApk(context, file, info)
            if (verification != null) {
                file.delete()
                Toast.makeText(context, verification, Toast.LENGTH_LONG).show()
            } else if (cancelRequested) {
                // Cancel already started sliding the sheet away: do not launch the installer.
                file.delete()
            } else {
                downloadedUpdateFile = file
                readyToInstallVersion = info.version
                if (!UpdateManager.openInstaller(context, file)) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.helper_install_permission_prompt),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Toast.makeText(
                context,
                resources.getString(
                    R.string.helper_update_download_failed,
                    error.message ?: resources.getString(R.string.helper_update_network_error)
                ),
                Toast.LENGTH_LONG
            ).show()
        } finally {
            if (downloadingVersion == targetVersion) downloadingVersion = null
            downloadProgress = 0f
        }
    }

    val selectionMode = selectedIds.isNotEmpty()

    BackHandler(enabled = selectionMode) {
        selectedIds = emptySet()
    }

    LaunchedEffect(
        historyRevision,
        settings.downloadCustomTreeUri,
        settings.downloadLocation
    ) {
        val loaded = withContext(Dispatchers.IO) {
            loadAllStoredApkItems(context, settings)
        }
        storedItems = loaded
        currentOnStoredItemsLoaded(loaded)
        val validIds = loaded.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(validIds)
    }

    fun toggleSelection(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun shareSelectedItems() {
        val items = storedItems.filter { it.id in selectedIds }
        if (items.isEmpty()) return
        if (items.size == 1) {
            val item = items.single()
            val mime = if (item.fileName.endsWith(".apk", ignoreCase = true)) {
                "application/vnd.android.package-archive"
            } else {
                "application/octet-stream"
            }
            val share = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, item.uri)
                clipData = ClipData.newUri(context.contentResolver, item.fileName, item.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(share, resources.getString(R.string.helper_share_file, item.fileName)))
            }
        } else {
            val uris = ArrayList(items.map { it.uri })
            val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "application/octet-stream"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(
                        share,
                        resources.getQuantityString(R.plurals.helper_share_files, items.size, items.size)
                    )
                )
            }
        }
        selectedIds = emptySet()
    }

    fun deleteSelectedItems() {
        val toDelete = storedItems.filter { it.id in selectedIds }
        if (toDelete.isEmpty()) return
        selectedIds = emptySet()
        scope.launch {
            val results = withContext(Dispatchers.IO) {
                toDelete.map { item -> item to deleteStoredApkFromEverywhere(context, item) }
            }
            val deleted = results.filter { it.second }.map { it.first }
            val failed = results.filterNot { it.second }.map { it.first }
            if (deleted.isNotEmpty()) {
                DownloadHistoryStore.removeByUris(
                    context = context,
                    uris = deleted.map { it.id }.toSet()
                )
            }
            storedItems = storedItems.filterNot { target -> deleted.any { it.id == target.id } }
            val message = when {
                failed.isEmpty() && deleted.size == 1 ->
                    resources.getString(R.string.settings_history_deleted_single, deleted.single().fileName)
                failed.isEmpty() ->
                    resources.getQuantityString(R.plurals.helper_deleted_files, deleted.size, deleted.size)
                deleted.isEmpty() && failed.size == 1 ->
                    resources.getString(R.string.settings_history_delete_failed_single, failed.single().fileName)
                deleted.isEmpty() ->
                    resources.getQuantityString(R.plurals.helper_could_not_delete_files, failed.size, failed.size)
                else ->
                    resources.getString(R.string.helper_delete_summary_partial, deleted.size, failed.size)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    if (showDeleteSelectedConfirm) {
        val count = selectedIds.size
        val singleName = storedItems.firstOrNull { it.id in selectedIds }?.fileName
        AppAlertDialog(
            onDismissRequest = { showDeleteSelectedConfirm = false },
            title = {
                Text(
                    text = pluralStringResource(R.plurals.helper_delete_files_title, count, count),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (count == 1 && singleName != null) {
                        stringResource(R.string.helper_delete_single_message, singleName)
                    } else {
                        pluralStringResource(R.plurals.helper_delete_files_message, count, count)
                    }
                )
            },
            confirmButton = {
                DialogButton(
                    text = stringResource(R.string.delete),
                    onClick = {
                        showDeleteSelectedConfirm = false
                        deleteSelectedItems()
                    },
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                DialogButton(
                    text = stringResource(R.string.cancel),
                    onClick = { showDeleteSelectedConfirm = false },
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val items = storedItems
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceIfEnabled(headerHaze),
            contentPadding = PaddingValues(
                top = headerHeightDp + 10.dp,
                start = AppDefaults.ContentPadding,
                end = AppDefaults.ContentPadding,
                bottom = 160.dp
            ),
            verticalArrangement = Arrangement.spacedBy(
                if (items.isNotEmpty()) 3.dp else AppDefaults.ItemSpacing
            )
        ) {
            if (items.isEmpty()) {
                item(key = "empty_launch") {
                    EmptyLaunchState(onOpenMorphe = onOpenMorphe)
                }
            } else {
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.id }
                ) { index, item ->
                    val isFirst = index == 0
                    val isLast = index == items.lastIndex
                    val outerRadius = 22.dp
                    val innerRadius = 10.dp
                    val cardShape = RoundedCornerShape(
                        topStart = if (isFirst) outerRadius else innerRadius,
                        topEnd = if (isFirst) outerRadius else innerRadius,
                        bottomStart = if (isLast) outerRadius else innerRadius,
                        bottomEnd = if (isLast) outerRadius else innerRadius
                    )
                    val isSelected = item.id in selectedIds

                    AppListCard(
                        app = item.app,
                        installed = item.installed,
                        favourite = false,
                        shape = cardShape,
                        useGradient = settings.useGradientCardColors,
                        customBottomText = item.subtitleText,
                        customSubtitleText = item.versionName?.let {
                            if (it.startsWith("v", ignoreCase = true)) it else "v$it"
                        },
                        selected = isSelected,
                        selectionMode = selectionMode,
                        onToggleFavourite = {},
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            toggleSelection(item.id)
                        },
                        onClick = {
                            if (selectionMode) {
                                toggleSelection(item.id)
                            } else {
                                onOpenStoredItem(item)
                            }
                        },
                        modifier = Modifier.animatedListItem(this)
                    )
                }
            }
        }

        HelperFloatingHeader(
            settings = settings,
            onSettingsChange = onSettingsChange,
            onOpenTracking = onOpenTracking,
            hideTracking = hideTracking,
            isScrolled = isScrolled,
            headerHaze = headerHaze,
            selectedCount = selectedIds.size,
            totalCount = items.size,
            onClearSelection = { selectedIds = emptySet() },
            onSelectAll = {
                val allIds = items.map { it.id }.toSet()
                selectedIds = if (selectedIds.size == allIds.size) emptySet() else allIds
            },
            onShareSelected = ::shareSelectedItems,
            onDeleteSelected = { showDeleteSelectedConfirm = true },
            onHeaderHeightChanged = { headerHeightDp = it },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        availableUpdate?.let { info ->
            if (settings.updateMode == UpdateMode.NOTIFY) {
                val isDownloadingThis = downloadingVersion == info.version
                val isReadyToInstallThis = readyToInstallVersion == info.version
                UpdatePromptDialog(
                    info = info,
                    currentVersion = BuildConfig.VERSION_NAME,
                    isDownloading = isDownloadingThis,
                    isReadyToInstall = isReadyToInstallThis,
                    downloadProgress = if (isDownloadingThis) downloadProgress else 0f,
                    onUpdate = {
                        cancelRequested = false
                        if (isReadyToInstallThis) {
                            val cachedFile = downloadedUpdateFile
                            if (cachedFile != null && cachedFile.exists()) {
                                if (!UpdateManager.openInstaller(context, cachedFile)) {
                                    Toast.makeText(
                                        context,
                                        resources.getString(R.string.helper_install_permission_prompt),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                downloadedUpdateFile = null
                                readyToInstallVersion = null
                                downloadingVersion = info.version
                            }
                        } else {
                            downloadingVersion = info.version
                        }
                    },
                    onChangelog = {
                        showChangelogSheet = true
                    },
                    onCancelStart = {
                        cancelRequested = true
                        promptDismissed = true
                    },
                    onSkip = {
                        UpdateManager.skipVersion(context, info.version)
                        promptDismissed = true
                        downloadingVersion = null
                        downloadProgress = 0f
                        downloadedUpdateFile = null
                        readyToInstallVersion = null
                        availableUpdate = null
                    },
                    onCancel = {
                        UpdateManager.snooze(context)
                        promptDismissed = true
                        cancelRequested = false
                        downloadingVersion = null
                        downloadProgress = 0f
                        downloadedUpdateFile = null
                        readyToInstallVersion = null
                        availableUpdate = null
                    }
                )
            }
        }

        if (showChangelogSheet) {
            ChangelogBottomSheet(
                fallbackInfo = availableUpdate,
                onDismiss = {
                    showChangelogSheet = false
                }
            )
        }
    }
}

@Composable
private fun HelperFloatingHeader(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenTracking: () -> Unit,
    hideTracking: Boolean,
    isScrolled: Boolean,
    headerHaze: HazeState,
    selectedCount: Int,
    totalCount: Int,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onShareSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onHeaderHeightChanged: (Dp) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val headerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
    val selectionMode = selectedCount > 0

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                onHeaderHeightChanged(with(density) { size.height.toDp() })
            }
            .then(
                if (isScrolled || selectionMode) {
                    Modifier.glassFill(
                        glass = AppColors.glassContainerColor(),
                        shape = headerShape,
                        hazeState = headerHaze
                    )
                } else {
                    Modifier
                }
            )
            .statusBarsPadding()
            .padding(
                horizontal = AppDefaults.ContentPadding,
                vertical = 12.dp
            )
    ) {
        AnimatedContent(
            targetState = selectionMode,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
            label = "helper_header_selection"
        ) { isSelecting ->
            if (isSelecting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassHeaderButton(
                        icon = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.helper_clear_selection_desc),
                        onClick = onClearSelection
                    )
                    Text(
                        text = stringResource(R.string.helper_selected_count, selectedCount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (totalCount > 1) {
                        GlassHeaderButton(
                            icon = Icons.Outlined.SelectAll,
                            contentDescription = stringResource(R.string.helper_select_all_desc),
                            active = selectedCount == totalCount,
                            onClick = onSelectAll
                        )
                    }
                    // The two requested header actions for selected cards: Share & Delete
                    GlassHeaderButton(
                        icon = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.helper_share_selected_desc),
                        onClick = onShareSelected
                    )
                    GlassHeaderButton(
                        icon = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.helper_delete_selected_desc),
                        onClick = onDeleteSelected
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        AppWordmark(
                            modifier = Modifier.height(26.dp),
                            textColor = MaterialTheme.colorScheme.onBackground
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.helper),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = stringResource(R.string.version_tag, BuildConfig.VERSION_NAME),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }

                    if (!hideTracking) {
                        GlassHeaderButton(
                            icon = Icons.Outlined.Notifications,
                            contentDescription = stringResource(R.string.helper_tracking_desc),
                            onClick = onOpenTracking
                        )
                    }

                    val resources = LocalResources.current
                    HelperGlassBoltButton(
                        fastMode = settings.fastMode,
                        onClick = {
                            val enabled = !settings.fastMode
                            onSettingsChange(settings.copy(fastMode = enabled))
                            Toast.makeText(
                                context,
                                resources.getString(if (enabled) R.string.fast_mode_on_desc else R.string.fast_mode_off_desc),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HelperGlassBoltButton(
    fastMode: Boolean,
    onClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val idleAlpha = if (isDark) 0.35f else 0.6f
    val activeAlpha = if (isDark) 0.55f else 0.72f
    val baseContainer = if (fastMode) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = activeAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = idleAlpha)
    }
    val containerColor by animateColorAsState(
        targetValue = if (pressed) {
            baseContainer.copy(alpha = (baseContainer.alpha * 0.75f).coerceAtLeast(0.18f))
        } else {
            baseContainer
        },
        animationSpec = tween(200),
        label = "helper_bolt_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (fastMode) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(200),
        label = "helper_bolt_content"
    )

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .pressScale(interactionSource, restCorner = 20.dp, pressedCorner = 10.dp, pressedScale = 0.90f),
        shape = rememberMorphePillShape(interactionSource),
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Bolt,
                contentDescription = stringResource(
                    if (fastMode) R.string.fast_mode_on_desc else R.string.fast_mode_off_desc
                ),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}