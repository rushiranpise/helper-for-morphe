package dev.rushi.apkdownloadhelper.sources

import dev.rushi.apkdownloadhelper.HelperLog as Log
import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_SET
import dev.rushi.apkdownloadhelper.TAG
import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.fileKindFromTags
import dev.rushi.apkdownloadhelper.download.fileKindFromUrl
import dev.rushi.apkdownloadhelper.download.normalizedHttpUrlOrNull
import dev.rushi.apkdownloadhelper.download.normalizedVersionName
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.sourceVersionFromText
import dev.rushi.apkdownloadhelper.download.trailingVersionCode
import dev.rushi.apkdownloadhelper.download.uriEncode
import dev.rushi.apkdownloadhelper.download.withoutTrailingVersionCode
import dev.rushi.apkdownloadhelper.gson
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import org.jsoup.nodes.Document
import java.net.URLEncoder
import java.util.Locale

private const val APKPURE_BROWSER_NOTE =
    "APKPure did not return a direct file. Use the in-app browser to download it."

internal class ApkPureParser(private val ctx: SourceParserContext) : ApkSourceParser {
    override val source: DownloadSource = DownloadSource.APK_PURE

    private val apkPureApi: ApkPureApi
        get() = ctx.apkPureApi

    override suspend fun findCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate> = when (option) {
        CandidateOption.REQUESTED -> apkPureRequestedCandidates(request)

        CandidateOption.LATEST -> {
            // With ABIs known, ask the ABI-aware update API before the ABI-less direct
            // shortcut. Remember whether that lookup ran, so an empty answer is not
            // requested a second time in the fallback chain below.
            val apiLatest = if (request.availableAbis.isNotEmpty()) {
                runSourceLookup { apkPureApiLatestCandidates(request) }
                    .onFailure { Log.w(TAG, "APKPure latest API resolve failed", it) }
                    .getOrDefault(emptyList())
            } else {
                null
            }
            apiLatest.orEmpty().ifEmpty {
                apkPureDirectCandidates(
                    request = request,
                    option = CandidateOption.LATEST,
                    versionCode = null
                ) ?: apkPureLatestCandidates(request, apiLatest)
            }
        }

        CandidateOption.MANUAL -> emptyList()
    }

    override fun searchUrl(packageName: String): String? = apkPureInfoUrl(packageName)

    override fun requestedFallbackCandidate(request: HelperRequest): DownloadCandidate? =
        apkPureBrowserCandidate(request, CandidateOption.REQUESTED)
            ?.copy(syntheticFallback = true)

    override fun latestFallbackCandidate(request: HelperRequest): DownloadCandidate? =
        apkPureBrowserCandidate(request, CandidateOption.LATEST)
            ?.copy(syntheticFallback = true)

    /**
     * Continue from the APKPure page the resolver named. The page usually names the
     * exact build, so the normal APKPure download-page reader can turn it into a file
     * link without walking the search and versions pages again.
     */
    override suspend fun findCandidatesFromResolvedUrl(
        request: HelperRequest,
        url: String,
        option: CandidateOption
    ): List<DownloadCandidate>? {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host != "apkpure.com" && !host.endsWith(".apkpure.com")) return null

        val segments = uri.path.orEmpty().trim('/').split('/').filter(String::isNotBlank)
        val appPageUrl = segments.take(2)
            .takeIf { it.size == 2 }
            ?.joinToString("/")
            ?.let { "https://$host/$it" }
        val downloadPageUrl = when {
            segments.size >= 3 &&
                (segments[2].equals("downloading", ignoreCase = true) ||
                    segments[2].equals("download", ignoreCase = true)) -> url
            appPageUrl != null -> apkPureDownloadingUrl(appPageUrl, request.requestedVersionName)
            else -> null
        }

        if (downloadPageUrl != null) {
            val versionName = request.requestedVersionNames.firstOrNull()
                .takeIf { option == CandidateOption.REQUESTED }
            val versionCode = (request.versionCode ?: request.versionCodes.singleOrNull())
                .takeIf { option == CandidateOption.REQUESTED }
            val direct = runCatching {
                apkPureCandidateFromDownloadPage(
                    request = request,
                    appPageUrl = appPageUrl ?: url,
                    downloadPageUrl = downloadPageUrl,
                    versionName = versionName,
                    versionCode = versionCode,
                    option = option
                )
            }
                .onFailure { Log.w(TAG, "APKPure resolver page failed: $url", it) }
                .getOrNull()
            if (direct != null &&
                (option != CandidateOption.REQUESTED ||
                    request.matchesRequestedVersionStrict(direct.versionName, direct.versionCode))
            ) {
                return listOf(direct)
            }
        }

        return listOf(apkPureResolvedBrowserCandidate(request, url, option))
    }

    private fun apkPureResolvedBrowserCandidate(
        request: HelperRequest,
        pageUrl: String,
        option: CandidateOption
    ): DownloadCandidate {
        val versionName = request.requestedVersionNames.firstOrNull()
            .takeIf { option == CandidateOption.REQUESTED }
        val versionCode = (request.versionCode ?: request.versionCodes.singleOrNull())
            .takeIf { option == CandidateOption.REQUESTED }
        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = versionCode,
            url = pageUrl,
            fileKind = "web",
            option = option,
            directDownload = false,
            versionStatus = request.versionStatus(versionName, versionCode),
            formatMatches = true,
            note = APKPURE_BROWSER_NOTE,
            captchaUrl = pageUrl
        )
    }

    override suspend fun resolveHistory(request: HelperRequest): List<DownloadCandidate> {
        val appPageUrl = runCatching { apkPureAppPageUrl(request) }
            .onFailure { Log.w(TAG, "APKPure app page resolve failed", it) }
            .getOrNull()
            ?: return emptyList()
        val versionsDoc = runCatching { fetchDocument("$appPageUrl/versions", referer = appPageUrl) }
            .onFailure { Log.w(TAG, "APKPure versions page resolve failed", it) }
            .getOrNull()
            ?: return emptyList()
        val entries = apkPureVersionEntries(versionsDoc, request)

        return entries
            .distinctBy { it.versionName?.normalizedVersionName() }
            .mapNotNull { entry ->
                val versionName = entry.versionName ?: return@mapNotNull null
                DownloadCandidate(
                    source = DownloadSource.APK_PURE,
                    name = request.appName,
                    packageName = request.packageName,
                    versionName = versionName,
                    versionCode = entry.versionCode,
                    url = entry.downloadPageUrl,
                    fileKind = entry.fileKind,
                    option = CandidateOption.LATEST,
                    directDownload = false,
                    versionStatus = request.versionStatus(versionName, entry.versionCode),
                    formatMatches = request.acceptsCandidateFormat(entry.fileKind),
                    note = null
                )
            }
            .sortedWith { left, right -> compareVersionNames(right.versionName, left.versionName) }
    }

    override suspend fun resolveHistoryCandidate(
        request: HelperRequest,
        candidate: DownloadCandidate
    ): DownloadCandidate? {
        val appPageUrl = candidate.url.substringBefore("/download").ifBlank { candidate.url }
        return runCatching {
            apkPureCandidateFromDownloadPage(
                request = request,
                appPageUrl = appPageUrl,
                downloadPageUrl = candidate.url,
                versionName = candidate.versionName,
                versionCode = candidate.versionCode,
                option = CandidateOption.LATEST
            )
        }
            .onFailure { Log.w(TAG, "APKPure history version resolve failed: ${candidate.url}", it) }
            .getOrNull()
    }

    /**
     * APKPure's own one-request path: ask `d.apkpure.com` for the file and read the
     * redirect, instead of walking `/apk-info` -> `/versions` -> `/downloading/<v>`.
     *
     * Returns null when the endpoint is unavailable, answers with another app, or (for a
     * pinned build) answers with a build the request did not ask for - so every caller
     * falls back to the web flow rather than losing the source.
     */
    private suspend fun apkPureRequestedCandidates(request: HelperRequest): List<DownloadCandidate> {
        val versionName = request.requestedVersionNames.firstOrNull()
        // A build code is the cheapest exact lookup, and the first one (the device's
        // own build code on a phone request) goes first. The direct URL cannot say
        // which ABI it serves, so any other requested code waits until the ABI-aware
        // history lookup has had its turn.
        val versionCodes = request.requestedVersionCodes
        versionCodes.firstOrNull()?.let { versionCode ->
            apkPureDirectCandidates(request, CandidateOption.REQUESTED, versionCode, versionName)
                ?.let { return it }
        }
        apkPureHistoryCandidates(request)?.let { return it }
        for (versionCode in versionCodes.drop(1)) {
            apkPureDirectCandidates(request, CandidateOption.REQUESTED, versionCode, versionName)
                ?.let { return it }
        }
        apkPureDirectCandidates(request, CandidateOption.REQUESTED, null, versionName)
            ?.let { return it }
        return listOfNotNull(apkPureRequestedCandidate(request))
    }

    private fun apkPureDirectCandidates(
        request: HelperRequest,
        option: CandidateOption,
        versionCode: Long?,
        versionName: String? = null
    ): List<DownloadCandidate>? {
        val resolveRedirect = ctx.resolveRedirect ?: return null

        for (kind in apkPureDirectKinds(request)) {
            val location = runCatching {
                resolveRedirect(apkPureDirectUrl(request.packageName, kind, versionCode, versionName))
            }
                .onFailure { Log.w(TAG, "APKPure direct $kind lookup failed", it) }
                .getOrNull()
            val file = apkPureDirectFile(location, request.packageName) ?: continue
            if (!request.acceptsCandidateFormat(file.fileKind)) continue

            // A pinned request must be the build that came back: the endpoint
            // answers with the newest file when it does not know the requested
            // code or name.
            if (option == CandidateOption.REQUESTED) {
                val returnedCode = file.versionCode
                if (versionCode != null && returnedCode != null && returnedCode != versionCode) continue
                if (!request.matchesRequestedVersion(file.versionName, returnedCode ?: versionCode)) continue
            }

            return listOf(apkPureDirectCandidate(request, file, option, versionCode))
        }

        return null
    }

    /** Which file kinds to ask for, cheapest match first. */
    private fun apkPureDirectKinds(request: HelperRequest): List<String> =
        request.apkPurePreferredKinds().map { it.uppercase(Locale.US) }

    /** APKPure serves split archives as XAPK, their stand-in for APKS and APKM. */
    private fun HelperRequest.apkPurePreferredKinds(): List<String> =
        buildList {
            if (acceptsCandidateFormat("apk")) add("apk")
            if (acceptsCandidateFormat("xapk")) add("xapk")
        }.distinct()

    private fun HelperRequest.apkPureKindRank(fileKind: String): Int {
        val preferred = apkPurePreferredKinds()
        val index = preferred.indexOf(fileKind)
        return if (index >= 0) index else preferred.size
    }

    private fun apkPureDirectCandidate(
        request: HelperRequest,
        file: ApkPureDirectFile,
        option: CandidateOption,
        requestedVersionCode: Long?
    ): DownloadCandidate {
        val versionCode = file.versionCode ?: requestedVersionCode
        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = file.versionName,
            versionCode = versionCode,
            url = file.url,
            fileKind = file.fileKind,
            option = option,
            directDownload = true,
            versionStatus = request.versionStatus(file.versionName, versionCode),
            formatMatches = request.acceptsCandidateFormat(file.fileKind),
            files = listOf(
                CandidateDownloadFile(
                    url = file.url,
                    fileName = "${request.packageName}-${file.versionName ?: option.name.lowercase(Locale.US)}-apkpure.${file.fileKind}"
                        .sanitizeFileName(),
                    size = file.sizeBytes
                )
            )
        )
    }

    /**
     * APKPure's complete version list. Unlike the update API, this still names a
     * build that is no longer the latest one, so a requested version can be
     * downloaded without walking the HTML version pages.
     */
    private suspend fun apkPureHistoryCandidates(request: HelperRequest): List<DownloadCandidate>? {
        if (!request.hasRequestedVersionRequest) return null
        val response = ctx.prefetch?.takeApkPureHistory(request)
            ?: runSourceLookup {
                apkPureApi.getAppHistoryVersions(
                    packageName = request.packageName,
                    header = gson.toJson(apkPureDeviceHeader(request.availableAbis))
                )
            }
                .onFailure { Log.w(TAG, "APKPure history API failed", it) }
                .getOrNull()
            ?: return null

        val candidates = response.versionList
            .filter { item ->
                request.matchesRequestedVersion(
                    item.versionName,
                    item.versionCode.toLongOrNull()
                )
            }
            .mapNotNull { item -> apkPureHistoryCandidate(item, request) }
        return candidates
            .filter { archMatchRank(it.variantLabel, request.availableAbis) < ARCH_RANK_MISMATCH }
            .ifEmpty { candidates }
            .sortedWith(
                compareBy(
                    { request.apkPureKindRank(it.fileKind) },
                    { archMatchRank(it.variantLabel, request.availableAbis) }
                )
            )
            .takeIf { it.isNotEmpty() }
    }

    private fun apkPureHistoryCandidate(
        item: ApkPureHistoryVersion,
        request: HelperRequest
    ): DownloadCandidate? {
        val url = item.asset.url.replace("http://", "https://").normalizedHttpUrlOrNull()
            ?: return null
        val fileKind = item.asset.type.trim().lowercase(Locale.US)
            .takeIf { it in DOWNLOAD_FILE_KIND_SET }
            ?: if (url.contains("/XAPK", ignoreCase = true)) "xapk" else "apk"
        val versionCode = item.versionCode.toLongOrNull()
        val variantLabel = item.nativeCode.apkPureVariantLabel()

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = item.versionName,
            versionCode = versionCode,
            url = url,
            fileKind = fileKind,
            option = CandidateOption.REQUESTED,
            directDownload = true,
            versionStatus = request.versionStatus(item.versionName, versionCode),
            formatMatches = request.acceptsCandidateFormat(fileKind),
            variantLabel = variantLabel,
            files = listOf(
                CandidateDownloadFile(
                    url = url,
                    fileName = "${request.packageName}-${item.versionName}-apkpure.$fileKind"
                        .sanitizeFileName(),
                    size = item.asset.size.takeIf { it > 0L }
                )
            )
        )
    }

    private suspend fun apkPureApiLatestCandidates(request: HelperRequest): List<DownloadCandidate> {
        val response = apkPureApi.getAppUpdate(
            header = gson.toJson(apkPureDeviceHeader(request.availableAbis)),
            request = ApkPureUpdateRequest(
                app_info_for_update = listOf(
                    ApkPureAppInfo(package_name = request.packageName, version_code = 0L)
                )
            )
        )

        val candidates = response.app_update_response
            .filter { it.package_name == request.packageName }
            .mapNotNull { item -> apkPureApiCandidate(item, request, CandidateOption.LATEST) }
            .filter { request.acceptsCandidateFormat(it.fileKind) }
        return candidates
            .filter { archMatchRank(it.variantLabel, request.availableAbis) < ARCH_RANK_MISMATCH }
            .ifEmpty { candidates }
            .sortedWith(
                compareBy(
                    { request.apkPureKindRank(it.fileKind) },
                    { archMatchRank(it.variantLabel, request.availableAbis) }
                )
            )
    }

    private suspend fun apkPureLatestCandidates(
        request: HelperRequest,
        apiLatest: List<DownloadCandidate>? = null
    ): List<DownloadCandidate> {
        val apiLatestCandidates = apiLatest ?: runSourceLookup { apkPureApiLatestCandidates(request) }
            .onFailure { Log.w(TAG, "APKPure latest API resolve failed", it) }
            .getOrDefault(emptyList())

        val appPageUrl = runSourceLookup { apkPureAppPageUrl(request) }
            .onFailure { Log.w(TAG, "APKPure app page resolve failed", it) }
            .getOrNull()
        val webLatestCandidate = if (apiLatestCandidates.isEmpty()) {
            appPageUrl?.let { url ->
                runSourceLookup {
                    apkPureCandidateFromDownloadPage(
                        request = request,
                        appPageUrl = url,
                        downloadPageUrl = "$url/downloading/",
                        versionName = null,
                        versionCode = null,
                        option = CandidateOption.LATEST
                    )
                }
                    .onFailure { Log.w(TAG, "APKPure latest web resolve failed", it) }
                    .getOrNull()
            }
        } else {
            null
        }

        return apiLatestCandidates + listOfNotNull(webLatestCandidate)
    }

    private fun apkPureApiCandidate(
        item: ApkPureAppUpdate,
        request: HelperRequest,
        option: CandidateOption
    ): DownloadCandidate? {
        val url = item.asset.url.replace("http://", "https://").normalizedHttpUrlOrNull()
            ?: return null
        val fileKind = item.asset.type.trim().lowercase(Locale.US)
            .takeIf { it in DOWNLOAD_FILE_KIND_SET }
            ?: if (url.contains("/XAPK", ignoreCase = true)) "xapk" else "apk"

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = item.label.ifBlank { request.appName },
            packageName = item.package_name,
            versionName = item.version_name,
            versionCode = item.version_code,
            url = url,
            fileKind = fileKind,
            option = option,
            directDownload = true,
            versionStatus = request.versionStatus(item.version_name, item.version_code),
            formatMatches = request.acceptsCandidateFormat(fileKind),
            variantLabel = item.nativeCode.apkPureVariantLabel(),
            files = listOf(
                CandidateDownloadFile(
                    url = url,
                    fileName = "${item.package_name}-${item.version_name}-apkpure.$fileKind"
                        .sanitizeFileName()
                )
            )
        )
    }

    private suspend fun apkPureRequestedCandidate(request: HelperRequest): DownloadCandidate? {
        val appPageUrl = runCatching { apkPureAppPageUrl(request) }
            .onFailure { Log.w(TAG, "APKPure app page resolve failed", it) }
            .getOrNull()
        val webCandidate = appPageUrl?.let { url ->
            runCatching { apkPureRequestedCandidate(request, url) }
                .onFailure { Log.w(TAG, "APKPure requested version resolve failed", it) }
                .getOrNull()
        }
        if (webCandidate != null) return webCandidate

        // The web versions page can be blocked (HTTP 410) for apps whose listing
        // APKPure removed. The update API still serves the exact requested
        // version in that case  fall back to it before giving up.
        return runCatching { apkPureApiRequestedCandidate(request) }
            .onFailure { Log.w(TAG, "APKPure requested version API resolve failed", it) }
            .getOrNull()
    }

    private suspend fun apkPureApiRequestedCandidate(request: HelperRequest): DownloadCandidate? {
        if (!request.hasRequestedVersionRequest) return null
        val response = apkPureApi.getAppUpdate(
            header = gson.toJson(apkPureDeviceHeader(request.availableAbis)),
            request = ApkPureUpdateRequest(
                app_info_for_update = listOf(
                    ApkPureAppInfo(package_name = request.packageName, version_code = 0L)
                )
            )
        )
        val candidates = response.app_update_response
            .filter { item ->
                item.package_name == request.packageName &&
                    request.matchesRequestedVersion(item.version_name, item.version_code)
            }
            .mapNotNull { item -> apkPureApiCandidate(item, request, CandidateOption.REQUESTED) }
        return candidates
            .filter { archMatchRank(it.variantLabel, request.availableAbis) < ARCH_RANK_MISMATCH }
            .ifEmpty { candidates }
            .minWithOrNull(
                compareBy(
                    { request.apkPureKindRank(it.fileKind) },
                    { archMatchRank(it.variantLabel, request.availableAbis) }
                )
            )
    }

    private fun List<String>.apkPureVariantLabel(): String? =
        mapNotNull { it.trim().takeIf(String::isNotBlank) }
            .distinct()
            .joinToString(" + ")
            .takeIf(String::isNotBlank)

    private fun apkPureInfoUrl(packageName: String): String =
        "https://apkpure.com/apk-info/$packageName"

    /**
     * The last resort after APKPure's direct endpoint, update API, and web pages
     * all fail: open APKPure in the in-app browser and let its own download
     * button produce the file.
     */
    private fun apkPureBrowserCandidate(
        request: HelperRequest,
        option: CandidateOption
    ): DownloadCandidate? {
        // APKPure's browser download is an APK or its XAPK bundle. A request
        // for split archives can still use the same page when split archives
        // are allowed, as in the reference WebView flow.
        if (!request.acceptsFormat("apk") &&
            !request.acceptsFormat("xapk") &&
            !request.allowSplitArchive
        ) {
            return null
        }

        val browserUrl = request.sourceHintUrlsFor(DownloadSource.APK_PURE)
            .firstOrNull { it.contains("apkpure.com", ignoreCase = true) }
            ?.normalizedHttpUrlOrNull()
            ?: apkPureSearchUrl(request.packageName)
        val versionName = request.requestedVersionNames.firstOrNull()
            .takeIf { option == CandidateOption.REQUESTED }
        val versionCode = (request.versionCode ?: request.versionCodes.singleOrNull())
            .takeIf { option == CandidateOption.REQUESTED }

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = versionCode,
            url = browserUrl,
            fileKind = "web",
            option = option,
            directDownload = false,
            versionStatus = if (option == CandidateOption.REQUESTED) {
                VersionStatus.REQUESTED
            } else {
                VersionStatus.LATEST
            },
            formatMatches = true,
            note = APKPURE_BROWSER_NOTE,
            captchaUrl = browserUrl
        )
    }

    private fun apkPureSearchUrl(packageName: String): String =
        "https://apkpure.com/search?q=${URLEncoder.encode(packageName, "UTF-8")}"

    private fun apkPureAppPageUrl(request: HelperRequest): String? {
        val doc = fetchDocument(apkPureInfoUrl(request.packageName))
        return doc.selectFirst("link[rel=canonical]")
            ?.absUrl("href")
            ?.takeIf { url -> apkPureUrlMatchesPackage(url, request.packageName) }
            ?.trimEnd('/')
    }

    private fun apkPureUrlMatchesPackage(url: String, packageName: String): Boolean =
        runCatching {
            java.net.URI(url).path.trim('/').split('/').lastOrNull() == packageName
        }.getOrDefault(false)

    private fun apkPureRequestedCandidate(request: HelperRequest, appPageUrl: String): DownloadCandidate? {
        if (!request.hasRequestedVersionRequest) return null

        val doc = fetchDocument(apkPureInfoUrl(request.packageName))
        val item = doc.select(".version-item")
            .firstOrNull { element ->
                val versionName = element.attr("data-dt-version").takeIf(String::isNotBlank)
                    ?: sourceVersionFromText(element.text())
                val versionCode = element.attr("data-dt-version_code").toLongOrNull()
                element.attr("data-dt-package_name").equals(request.packageName, ignoreCase = true) &&
                    request.matchesRequestedVersion(versionName, versionCode)
            }
        if (item == null) {
            return apkPureRequestedCandidateFromVersionsPage(request, appPageUrl)
        }

        val versionName = item.attr("data-dt-version").takeIf(String::isNotBlank)
            ?.withoutTrailingVersionCode()
            ?: request.requestedVersionName
        val versionCode = item.attr("data-dt-version_code").toLongOrNull()
            ?: item.attr("data-dt-versioncode").toLongOrNull()
            ?: item.attr("data-dt-version").trailingVersionCode()
        val versionPageUrl = item.selectFirst("a.go-version-btn[href], a.dt-version-name-link[href]")
            ?.absUrl("href")
            ?.normalizedHttpUrlOrNull()
            ?: "$appPageUrl/download/${URLEncoder.encode(versionName.orEmpty(), "UTF-8")}"
        val fileKind = fileKindFromTags(
            tags = item.select(".tag").map { it.text() },
            request = request
        )

        apkPureCandidateFromDownloadPage(
            request = request,
            appPageUrl = appPageUrl,
            downloadPageUrl = apkPureDownloadingUrl(appPageUrl, versionName),
            versionName = versionName,
            versionCode = versionCode,
            option = CandidateOption.REQUESTED
        )?.let { return it }

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = versionCode,
            url = versionPageUrl,
            fileKind = fileKind,
            option = CandidateOption.REQUESTED,
            directDownload = false,
            versionStatus = request.versionStatus(versionName, versionCode),
            formatMatches = request.acceptsCandidateFormat(fileKind),
            note = APKPURE_BROWSER_NOTE,
            captchaUrl = versionPageUrl
        )
    }

    private fun apkPureRequestedCandidateFromVersionsPage(
        request: HelperRequest,
        appPageUrl: String
    ): DownloadCandidate? {
        val versionsDoc = fetchDocument("$appPageUrl/versions", referer = appPageUrl)
        val entry = apkPureVersionEntries(versionsDoc, request)
            .firstOrNull { request.matchesRequestedVersion(it.versionName, it.versionCode) }
            ?: return null

        apkPureCandidateFromDownloadPage(
            request = request,
            appPageUrl = appPageUrl,
            downloadPageUrl = entry.downloadPageUrl,
            versionName = entry.versionName,
            versionCode = entry.versionCode,
            option = CandidateOption.REQUESTED
        )?.let { return it }

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = entry.versionName,
            versionCode = entry.versionCode,
            url = entry.downloadPageUrl,
            fileKind = entry.fileKind,
            option = CandidateOption.REQUESTED,
            directDownload = false,
            versionStatus = request.versionStatus(entry.versionName, entry.versionCode),
            formatMatches = request.acceptsCandidateFormat(entry.fileKind),
            note = APKPURE_BROWSER_NOTE,
            captchaUrl = entry.downloadPageUrl
        )
    }

    private fun apkPureVersionEntries(doc: Document, request: HelperRequest): List<ApkPureVersionEntry> =
        doc.select(".ver_download_link[data-dt-version]")
            .mapNotNull { item ->
                val rawVersion = item.attr("data-dt-version").takeIf(String::isNotBlank)
                    ?: sourceVersionFromText(item.text())
                val versionName = rawVersion
                    ?.withoutTrailingVersionCode()
                    ?.takeIf(String::isNotBlank)
                val versionCode = item.attr("data-dt-versioncode").toLongOrNull()
                    ?: item.attr("data-dt-version_code").toLongOrNull()
                    ?: rawVersion?.trailingVersionCode()
                val downloadPageUrl = item
                    .selectFirst("a.dt-version-name-link[href], a[href*=/download/][href]")
                    ?.absUrl("href")
                    ?.normalizedHttpUrlOrNull()
                    ?: return@mapNotNull null
                val tags = buildList {
                    addAll(item.select("[data-tag]").map { it.attr("data-tag") })
                    addAll(item.select(".tag, .apk-type-tag-list *").map { it.text() })
                    apkPureFileKindFromApkId(item.attr("data-dt-apkid"))?.let(::add)
                }
                val fileKind = fileKindFromTags(tags, request).takeUnless { it == "web" }
                    ?: fileKindFromUrl(downloadPageUrl)

                ApkPureVersionEntry(
                    versionName = versionName,
                    versionCode = versionCode,
                    downloadPageUrl = downloadPageUrl,
                    fileKind = fileKind
                )
            }

    private fun apkPureFileKindFromApkId(apkId: String): String? =
        apkId.substringAfter("b/", "")
            .substringBefore("/")
            .lowercase(Locale.US)
            .takeIf { it in DOWNLOAD_FILE_KIND_SET }

    private fun apkPureDownloadingUrl(appPageUrl: String, versionName: String?): String =
        if (versionName.isNullOrBlank()) {
            "$appPageUrl/downloading/"
        } else {
            "$appPageUrl/downloading/${uriEncode(versionName)}"
        }

    private fun apkPureCandidateFromDownloadPage(
        request: HelperRequest,
        appPageUrl: String,
        downloadPageUrl: String,
        versionName: String?,
        versionCode: Long?,
        option: CandidateOption
    ): DownloadCandidate? {
        val doc = fetchDocument(downloadPageUrl, referer = appPageUrl)
        if (!apkPureDownloadPageIsValid(doc)) return null

        val rawDownloadUrl = doc.selectFirst("a#download_link[href]")
            ?.absUrl("href")
            ?.replace("http://", "https://")
            ?.normalizedHttpUrlOrNull()
            ?: return null
        val downloadUrl = apkPureWithNativeCode(rawDownloadUrl, request.availableAbis.firstOrNull())
        if (downloadUrl != rawDownloadUrl) {
            Log.i(TAG, "APKPure download_link rewritten for ABI ${request.availableAbis.firstOrNull()}: $rawDownloadUrl -> $downloadUrl")
        }
        val resolvedVersion = versionName
            ?: Regex("""["']softwareVersion["']\s*:\s*["']([^"']+)["']""")
                .find(doc.html())
                ?.groupValues
                ?.getOrNull(1)
            ?: sourceVersionFromText(doc.select("h1, h2").joinToString(" ") { it.text() })
        val resolvedCode = versionCode
            ?: Regex("""[?&]versionCode=(\d+)""").find(downloadUrl)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val fileKind = fileKindFromUrl(downloadUrl)

        return DownloadCandidate(
            source = DownloadSource.APK_PURE,
            name = request.appName,
            packageName = request.packageName,
            versionName = resolvedVersion,
            versionCode = resolvedCode,
            url = downloadUrl,
            fileKind = fileKind,
            option = option,
            directDownload = true,
            versionStatus = request.versionStatus(resolvedVersion, resolvedCode),
            formatMatches = request.acceptsCandidateFormat(fileKind),
            files = listOf(
                CandidateDownloadFile(
                    url = downloadUrl,
                    fileName = "${request.packageName}-${resolvedVersion ?: option.name.lowercase(Locale.US)}-apkpure.$fileKind"
                        .sanitizeFileName(),
                    referer = downloadPageUrl
                )
            )
        )
    }

    private fun apkPureDownloadPageIsValid(doc: Document): Boolean {
        if (doc.title().equals("Error", ignoreCase = true)) return false
        if (doc.text().contains("Oopps! The page can't be found", ignoreCase = true)) return false
        return true
    }

    private fun fetchDocument(url: String, referer: String? = null): Document =
        ctx.document(url, referer)
}

