package dev.rushi.apkdownloadhelper.sources

import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import java.util.Locale

/**
 * A split request (xapk, apks, or apkm) asks every open source for a split
 * archive before a plain APK is accepted.
 *
 * An earlier source that only has a plain APK must not end the walk. APK-only
 * apps still resolve on the plain pass. APKPure's standalone APK is the base
 * split, so it stays out of both passes.
 */
internal enum class SplitSearchPass {
    SPLIT,
    PLAIN
}

internal object SplitSearchPlan {

    private val splitKinds = setOf("xapk", "apks", "apkm")

    fun isSplitType(fileType: String?): Boolean {
        val kind = fileType?.trim()?.lowercase(Locale.US) ?: return false
        return kind in splitKinds
    }

    /**
     * True when this request should search for a split first.
     *
     * The caller's file type wins. A format picker that leaves only split kinds
     * selected is the same search.
     */
    fun isSplitRequest(request: HelperRequest): Boolean {
        if (isSplitType(request.requestedFileType)) return true
        val kinds = request.requestedFileKinds
        return kinds.isNotEmpty() && kinds.all(::isSplitType)
    }

    fun openingPass(request: HelperRequest): SplitSearchPass = passes(request).first()

    fun passes(request: HelperRequest): List<SplitSearchPass> =
        if (isSplitRequest(request)) {
            listOf(SplitSearchPass.SPLIT, SplitSearchPass.PLAIN)
        } else {
            listOf(SplitSearchPass.PLAIN)
        }

    /** True when a plain APK may be downloaded for this request on this pass. */
    fun acceptPlain(request: HelperRequest, pass: SplitSearchPass): Boolean =
        pass != SplitSearchPass.SPLIT || !isSplitRequest(request)

    fun isSplitUrl(url: String?): Boolean {
        val path = pathWithoutQuery(url)
        return splitKinds.any { path.endsWith(".$it") }
    }

    /**
     * True when the URL path is a plain `.apk`. Split extensions are excluded
     * even though `.xapk` ends with `apk`.
     */
    fun isPlainApkUrl(url: String?): Boolean {
        val path = pathWithoutQuery(url)
        return path.endsWith(".apk") && !isSplitUrl(path)
    }

    /**
     * Sources that only publish a plain APK, or whose download page does not
     * say which file it will serve, wait for the plain pass.
     */
    fun deferSource(source: DownloadSource, pass: SplitSearchPass): Boolean =
        pass == SplitSearchPass.SPLIT &&
            (source == DownloadSource.APTOIDE || source == DownloadSource.APK_CUBE)

    fun acceptsCandidate(
        request: HelperRequest,
        candidate: DownloadCandidate,
        pass: SplitSearchPass
    ): Boolean {
        if (!isSplitRequest(request)) return true
        if (isApkPureStandaloneApk(candidate)) return false
        if (acceptPlain(request, pass)) return true
        if (isUnsolvedCaptcha(candidate)) return true
        return isSplitArchive(candidate)
    }

    private fun isUnsolvedCaptcha(candidate: DownloadCandidate): Boolean =
        !candidate.directDownload &&
            !candidate.captchaUrl.isNullOrBlank() &&
            !candidate.opensOnlyWebSearch &&
            !candidate.fileKind.equals("apk", ignoreCase = true)

    fun isSplitArchive(candidate: DownloadCandidate): Boolean {
        if (isSplitType(candidate.fileKind)) return true
        if (isSplitUrl(candidate.url)) return true
        return candidate.files.any { isSplitUrl(it.url) }
    }

    private fun isApkPureStandaloneApk(candidate: DownloadCandidate): Boolean {
        val fromApkPure = candidate.source == DownloadSource.APK_PURE ||
            candidate.viaSource == DownloadSource.APK_PURE
        if (!fromApkPure || isSplitArchive(candidate)) return false
        return candidate.fileKind.equals("apk", ignoreCase = true) ||
            isPlainApkUrl(candidate.url) ||
            candidate.files.any { isPlainApkUrl(it.url) }
    }

    private fun pathWithoutQuery(url: String?): String {
        if (url.isNullOrEmpty()) return ""
        val lower = url.lowercase(Locale.US)
        val query = lower.indexOf('?')
        return if (query >= 0) lower.substring(0, query) else lower
    }
}
