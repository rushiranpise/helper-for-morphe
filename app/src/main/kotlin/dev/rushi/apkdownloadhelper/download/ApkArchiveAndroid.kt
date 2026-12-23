package dev.rushi.apkdownloadhelper.download

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import dev.rushi.apkdownloadhelper.DownloadJobManager
import dev.rushi.apkdownloadhelper.PendingDownloadResult
import dev.rushi.apkdownloadhelper.download.*
import dev.rushi.apkdownloadhelper.ui.model.DownloadHelperContract
import dev.rushi.apkdownloadhelper.ui.model.DownloadedApkMetadata
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.pendingFormFactor
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

internal fun Context.openPlayStoreListing(packageName: String, fallbackUrl: String) {
    val marketIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("market://details?id=${Uri.encode(packageName)}")
    ).apply {
        setPackage("com.android.vending")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    runCatching { startActivity(marketIntent) }
        .onFailure { startActivity(webIntent) }
}

internal fun Context.isPackageInstalled(packageName: String): Boolean =
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
    }.isSuccess

internal fun Context.readDownloadedApkMetadata(
    file: File,
    expectedPackage: String? = null,
    expectedVersionNames: List<String> = emptyList(),
    expectedVersionCodes: List<Long> = emptyList()
): DownloadedApkMetadata? {
    if (file.extension.equals("apk", ignoreCase = true)) {
        // A container can arrive named .apk (a source served the bundle under an APK
        // name, or a candidate's kind was a guess), so fall back to reading it as one.
        return readApkMetadata(file)
            ?: readStandaloneManifest(file)
            ?: readContainerMetadata(file, expectedPackage, expectedVersionNames, expectedVersionCodes)
    }

    // Only the extension says "container" - the bytes decide. A page that serves a
    // single APK from a bundle-looking page would otherwise fail validation outright.
    return readContainerMetadata(file, expectedPackage, expectedVersionNames, expectedVersionCodes)
        ?: readApkMetadata(file)
}

/** The base APK's metadata from inside a split container, or null when it is not one. */
internal fun Context.readContainerMetadata(
    file: File,
    expectedPackage: String?,
    expectedVersionNames: List<String>,
    expectedVersionCodes: List<Long>
): DownloadedApkMetadata? {
    return runCatching {
        val validationDir = File(cacheDir, "validation").apply { mkdirs() }
        ZipFile(file).use { zip ->
            val manifest = readXapkManifest(zip)
            // The base APK inside split containers is not always named "base.apk":
            // some sources (e.g. APKPure XAPKs) name it after the package or give
            // every split a random name. Prefer the real base, but take the first
            // entry whose package/version matches the request.
            val packageHint = (expectedPackage ?: file.nameWithoutExtension.substringBefore('-'))
                .lowercase(Locale.US)
            val apkEntries = zip.entries()
                .asSequence()
                .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                .sortedWith(
                    compareBy<ZipEntry> { entry ->
                        val name = entry.name.substringAfterLast('/').lowercase(Locale.US)
                        when {
                            name == "base.apk" -> 0
                            packageHint.isNotEmpty() && name.contains(packageHint) -> 1
                            name.contains("base") -> 2
                            else -> 3
                        }
                    }
                        .thenByDescending { it.size }
                        .thenBy { it.name }
                )
                .toList()
            if (apkEntries.isEmpty()) return@use null

            var firstParsed: DownloadedApkMetadata? = null
            for (entry in apkEntries) {
                val metadata = readEntryMetadata(
                    context = this@readContainerMetadata,
                    zip = zip,
                    entry = entry,
                    validationDir = validationDir,
                    stem = file.nameWithoutExtension
                ) ?: continue
                if (firstParsed == null) firstParsed = metadata
                if (
                    matchesExpectedMetadata(
                        metadata,
                        expectedPackage,
                        expectedVersionNames,
                        expectedVersionCodes
                    )
                ) {
                    return@use metadata.withManifestMinSdk(manifest)
                }
            }

            // A readable APK always wins over manifest.json. Only fall back to the
            // manifest when no APK metadata could be parsed at all.
            firstParsed?.withManifestMinSdk(manifest) ?: manifest
        }
    }.getOrNull()
}

internal fun readEntryMetadata(
    context: Context,
    zip: ZipFile,
    entry: ZipEntry,
    validationDir: File,
    stem: String
): DownloadedApkMetadata? {
    // Android's package parser refuses split APKs that are not a standalone
    // base, and some XAPKs name every split randomly. Reading the nested
    // AndroidManifest.xml directly gives us the package and version anyway,
    // without writing the APK to the cache. If the direct read is incomplete
    // (for example versionName is a resource reference), extract the APK and
    // let PackageManager resolve it before falling back to the direct result.
    val direct = readNestedManifest(zip, entry)
    if (
        direct != null &&
        direct.versionName != null &&
        direct.versionCode != null &&
        direct.minSdkVersion != null
    ) {
        return direct
    }

    val extracted = File(
        validationDir,
        "$stem-${entry.name.hashCode()}.apk".sanitizeFileName()
    )
    return try {
        zip.getInputStream(entry).use { input ->
            extracted.outputStream().use { output -> input.copyTo(output) }
        }
        context.readApkMetadata(extracted)
            ?: direct
            ?: readStandaloneManifest(extracted)
    } catch (error: Exception) {
        null
    } finally {
        extracted.delete()
    }
}

@Suppress("DEPRECATION")
internal fun Context.readApkMetadata(file: File): DownloadedApkMetadata? {
    val info = packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_META_DATA)
        ?: return null
    val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.longVersionCode
    } else {
        info.versionCode.toLong()
    }.takeIf { it > 0L }

    val minSdkVersion = info.applicationInfo?.minSdkVersion?.takeIf { it > 0 }
        ?: readStandaloneManifest(file)?.minSdkVersion

    return DownloadedApkMetadata(
        packageName = info.packageName,
        versionName = info.versionName,
        versionCode = versionCode,
        minSdkVersion = minSdkVersion
    )
}

/**
 * A downloaded result belongs to a request only when the package matches and
 * the file's version satisfies the request (or the request didn't pin one).
 * Used to stop a stale result  from a previous session's pending file or a
 * replayed [DownloadJobManager.Event.Completed]  from being handed to a
 * different request.
 */
internal fun PendingDownloadResult.belongsTo(request: HelperRequest?): Boolean {
    if (request == null) return false
    if (requestPackage != request.packageName) return false
    if (!matchesFormFactorOf(request)) return false
    // A file already known to be the wrong device's build went to its own request only.
    if (formFactorMismatch) return false
    val requestedName = request.requestedVersionName
        ?: return request.requestedVersionCodes.isEmpty()
    val candidateName = versionName ?: return true
    return candidateName.versionNameEquals(requestedName)
}

/**
 * A live completion event belongs to the current session when the package
 * matches the request on screen and the event was produced by the session
 * currently in flight (see [DownloadJobManager.currentEpoch]). Unlike
 * [belongsTo], the version is deliberately not compared: within the same
 * session the user may have chosen a different version (Latest/History tab)
 * and that file must still be returned to the caller instead of being
 * silently discarded, which previously left the app frozen at 100%.
 */
internal fun PendingDownloadResult.belongsToCurrentSession(
    request: HelperRequest?,
    epoch: Long
): Boolean =
    request != null &&
        requestPackage == request.packageName &&
        // A newer request for another device type can replace the one this file was
        // downloaded for without starting a new download (the epoch stays the same).
        matchesFormFactorOf(request) &&
        epoch == DownloadJobManager.currentEpoch

/**
 * A phone file never answers a TV / Wear OS / car request, nor the reverse. Phone requests
 * (no form factor or "mobile") and older results (none stored) match as before.
 */
internal fun PendingDownloadResult.matchesFormFactorOf(request: HelperRequest): Boolean =
    formFactor?.takeIf { it != DownloadHelperContract.FORM_FACTOR_MOBILE } == request.pendingFormFactor
