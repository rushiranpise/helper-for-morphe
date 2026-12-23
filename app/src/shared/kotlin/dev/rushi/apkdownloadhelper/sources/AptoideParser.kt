package dev.rushi.apkdownloadhelper.sources

import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.normalizedHttpUrlOrNull
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.slugForUrl
import dev.rushi.apkdownloadhelper.HelperPlatform
import dev.rushi.apkdownloadhelper.gson
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.FormFactor
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.targetsOtherDevice
import java.net.URLEncoder

/**
 * Aptoide's `q` device filter for a TV build, or null for every other request, which
 * then calls Aptoide exactly as before.
 *
 * Aptoide answers a filtered call only with builds the described device can run, so
 * `leanback=1` keeps out phone-only builds (like Play, it still returns apps that run on
 * phones and TVs alike). It needs `maxSdk` and `myCPU` as well, and answers an `armeabi`
 * entry in `myCPU` with an error, so that one is left out. The value is plain base64 of
 * `maxSdk=34&myCPU=armeabi-v7a,arm64-v8a&leanback=1`.
 */
internal fun aptoideDeviceFilter(request: HelperRequest, deviceSdk: Int): String? {
    if (request.formFactor != FormFactor.TV) return null
    val maxSdk = if (request.targetsOtherDevice) maxOf(OTHER_TV_MAX_SDK, request.minSdk ?: 0) else deviceSdk
    val cpus = request.availableAbis.filter { it in APTOIDE_FILTER_CPUS }.ifEmpty { listOf("armeabi-v7a") }
    val filter = "maxSdk=$maxSdk&myCPU=${cpus.joinToString(",")}&leanback=1"
    return java.util.Base64.getEncoder().encodeToString(filter.toByteArray(Charsets.UTF_8))
}

/** ABI names Aptoide's filter accepts; it rejects plain `armeabi`. */
private val APTOIDE_FILTER_CPUS = setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")

/** Android version a TV for another device is assumed to run (the shipped TV profile's). */
private const val OTHER_TV_MAX_SDK = 34

internal class AptoideParser(private val ctx: SourceParserContext) : ApkSourceParser {
    override val source: DownloadSource = DownloadSource.APTOIDE

    private val aptoideApi: AptoideApi
        get() = ctx.aptoideApi

    override suspend fun findCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate> = when (option) {
        CandidateOption.REQUESTED -> listOfNotNull(aptoideRequestedCandidate(request))
        CandidateOption.LATEST -> listOfNotNull(aptoideLatestCandidate(request))
        CandidateOption.MANUAL -> emptyList()
    }

    override fun searchUrl(packageName: String): String? = aptoideSearchUrl(packageName)

    override suspend fun resolveHistory(request: HelperRequest): List<DownloadCandidate> {
        val appPageUrl = runCatching { resolveAptoideAppPageUrl(request) }.getOrNull()
            ?: return emptyList()
        val versionsUrl = appPageUrl.trimEnd('/').removeSuffix("/app") + "/versions"
        val versions = aptoideVersionsFromPage(versionsUrl, request.packageName)

        return versions
            .distinctBy(AptoideVersionItem::id)
            .mapNotNull { item ->
                val versionName = item.vername.ifBlank { item.name }.ifBlank { return@mapNotNull null }
                DownloadCandidate(
                    source = DownloadSource.APTOIDE,
                    name = request.appName,
                    packageName = request.packageName,
                    versionName = versionName,
                    versionCode = item.vercode.takeIf { it > 0L },
                    // Synthetic per-version URL; resolveHistoryCandidate re-reads the id.
                    url = "$versionsUrl/${item.id}",
                    fileKind = "apk",
                    option = CandidateOption.LATEST,
                    directDownload = false,
                    versionStatus = request.versionStatus(versionName, item.vercode.takeIf { it > 0L }),
                    formatMatches = request.acceptsFormat("apk"),
                    note = null
                )
            }
            .sortedWith { left, right -> compareVersionNames(right.versionName, left.versionName) }
    }

    override suspend fun resolveHistoryCandidate(
        request: HelperRequest,
        candidate: DownloadCandidate
    ): DownloadCandidate? {
        val versionId = candidate.url.substringAfterLast('/').toLongOrNull() ?: return null
        val app = runCatching { aptoideApi.getAppById(versionId).nodes.meta.data }
            .getOrNull()
            ?.takeIf { it.packageName == request.packageName }
            ?: return null
        val resolved = aptoideCandidateFromApp(request, app, CandidateOption.LATEST) ?: return null

        return if (resolved.versionName == null && candidate.versionName != null) {
            resolved.copy(
                versionName = candidate.versionName,
                versionStatus = request.versionStatus(candidate.versionName, candidate.versionCode)
            )
        } else {
            resolved
        }
    }

    private fun deviceFilter(request: HelperRequest): String? =
        aptoideDeviceFilter(request, HelperPlatform.androidSdkInt())

    private suspend fun aptoideLatestCandidate(request: HelperRequest): DownloadCandidate? {
        val historyLatest = runCatching { aptoideLatestVersionHistoryCandidate(request) }.getOrNull()
        // Aptoide's web pages cannot be filtered by device, so a TV request only takes
        // the filtered API answer rather than letting a newer phone build win.
        if (deviceFilter(request) != null) return historyLatest
        val appPageUrl = resolveAptoideAppPageUrl(request) ?: return null
        val webLatest = aptoideCandidateFromWebAppPage(request, appPageUrl, CandidateOption.LATEST)

        val versionsUrl = appPageUrl.trimEnd('/').removeSuffix("/app") + "/versions"
        val version = aptoideVersionsFromPage(versionsUrl, request.packageName).firstOrNull()
        val versionsLatest = version?.let {
            val app = aptoideApi.getAppById(it.id).nodes.meta.data
                .takeIf { app -> app.packageName == request.packageName }
                ?: return@let null
            aptoideCandidateFromApp(request, app, CandidateOption.LATEST)
        }

        return listOfNotNull(historyLatest, webLatest, versionsLatest)
            .maxWithOrNull { left, right -> compareVersionNames(left.versionName, right.versionName) }
    }

    private suspend fun aptoideLatestVersionHistoryCandidate(request: HelperRequest): DownloadCandidate? {
        val app = aptoideApi.listAppVersionsByPackage(request.packageName, deviceFilter = deviceFilter(request)).list
            .filter { it.packageName == request.packageName }
            .maxWithOrNull { left, right ->
                compareVersionNames(left.file.vername, right.file.vername)
            }
            ?.let { version -> aptoideApi.getAppById(version.id).nodes.meta.data }
            ?.takeIf { it.packageName == request.packageName }
            ?: return null
        return aptoideCandidateFromApp(request, app, CandidateOption.LATEST)
    }

    private suspend fun aptoideRequestedCandidate(request: HelperRequest): DownloadCandidate? {
        val requestedTerm = request.versionName ?: request.versionCodeSummary ?: return null
        val queries = listOf(
            "${request.packageName} $requestedTerm",
            "${request.appName} $requestedTerm",
            request.packageName
        ).distinct()

        return queries.firstNotNullOfOrNull { query ->
            val response = aptoideApi.searchApps(
                AptoideSearchRequest(
                    query = query,
                    limit = "25",
                    q = deviceFilter(request)
                )
            )
            response.datalist.list
                .asSequence()
                .filter { it.packageName == request.packageName }
                .filter { app ->
                    request.matchesRequestedVersion(app.file.vername, app.file.vercode.toLongOrNull())
                }
                .mapNotNull { app ->
                    aptoideCandidateFromApp(
                        request = request,
                        app = app,
                        option = CandidateOption.REQUESTED
                    )
                }
                .firstOrNull()
        } ?: aptoideVersionHistoryCandidate(request)
    }

    private suspend fun aptoideVersionHistoryCandidate(request: HelperRequest): DownloadCandidate? {
        val filter = deviceFilter(request)
        val appPageUrl = runCatching { resolveAptoideAppPageUrl(request) }.getOrNull()
        val appId = appPageUrl?.let { url ->
            runCatching { aptoideAppFromPage(url)?.id }.getOrNull()
        }

        val versions = buildList {
            addAll(runCatching { aptoideApi.listAppVersionsByPackage(request.packageName, deviceFilter = filter).list }
                .getOrDefault(emptyList()))
            appId?.let { id ->
                addAll(runCatching { aptoideApi.listAppVersionsById(id, deviceFilter = filter).list }
                    .getOrDefault(emptyList()))
            }
        }

        val requestedVersions = versions
            .filter { it.packageName == request.packageName }
            .filter { app -> request.matchesRequestedVersion(app.file.vername, app.file.vercode.toLongOrNull()) }
            .distinctBy(AptoideApp::id)

        for (version in requestedVersions) {
            val app = runCatching { aptoideApi.getAppById(version.id).nodes.meta.data }
                .getOrNull()
                ?.takeIf { it.packageName == request.packageName }
                ?.takeIf { request.matchesRequestedVersion(it.file.vername, it.file.vercode.toLongOrNull()) }
                ?: continue

            aptoideCandidateFromApp(
                    request = request,
                    app = app,
                    option = CandidateOption.REQUESTED
            )?.let { return it }
        }

        // The web version list cannot be filtered by device; a TV request skips it.
        val requestedWebVersions = appPageUrl
            ?.takeIf { filter == null }
            ?.let { url ->
                val versionsUrl = url.trimEnd('/').removeSuffix("/app") + "/versions"
                runCatching { aptoideVersionsFromPage(versionsUrl, request.packageName) }
                    .getOrDefault(emptyList())
            }
            .orEmpty()
            .filter { version ->
                request.matchesRequestedVersion(version.vername, version.vercode.takeIf { it > 0L })
            }
            .distinctBy(AptoideVersionItem::id)

        for (version in requestedWebVersions) {
            val app = runCatching { aptoideApi.getAppById(version.id).nodes.meta.data }
                .getOrNull()
                ?.takeIf { it.packageName == request.packageName }
                ?.takeIf { request.matchesRequestedVersion(it.file.vername, it.file.vercode.toLongOrNull()) }
                ?: continue

            aptoideCandidateFromApp(
                request = request,
                app = app,
                option = CandidateOption.REQUESTED
            )?.let { return it }
        }

        return null
    }

    private suspend fun resolveAptoideAppPageUrl(request: HelperRequest): String? {
        runCatching {
            aptoideApi.getAppByPackage(request.packageName, deviceFilter(request)).nodes.meta.data
                .takeIf { it.packageName == request.packageName }
                ?.let(::aptoideAppPageUrl)
        }.getOrNull()?.let { return it }

        val response = aptoideApi.searchApps(
            AptoideSearchRequest(query = request.packageName, q = deviceFilter(request))
        )
        response.datalist.list
            .firstOrNull { it.packageName == request.packageName }
            ?.let(::aptoideAppPageUrl)
            ?.let { return it }

        // The Aptoide API does not index every listed app (getAppByPackage can 404
        // even though the web page exists, e.g. SCRL at scrl.en.aptoide.com). Fall
        // back to the slug-based web page so the __NEXT_DATA__ parsing can take over.
        return runCatching {
            val slugUrl = "https://${request.appName.slugForUrl()}.en.aptoide.com/app"
            aptoideAppFromPage(slugUrl)
                ?.takeIf { it.packageName == request.packageName }
                ?.let { slugUrl }
        }.getOrNull()
    }

    private fun aptoideAppPageUrl(app: AptoideApp): String? =
        listOf(app.urls.w, app.urls.m)
            .firstNotNullOfOrNull(String::normalizedHttpUrlOrNull)
            ?.let { url ->
                runCatching { java.net.URI(url) }.getOrNull()
                    ?.let { uri -> "${uri.scheme}://${uri.host}/app" }
            }

    private fun aptoideCandidateFromWebAppPage(
        request: HelperRequest,
        appPageUrl: String,
        option: CandidateOption
    ): DownloadCandidate? {
        val app = aptoideAppFromPage(appPageUrl)
            ?.takeIf { it.packageName == request.packageName }
            ?: return null
        return aptoideCandidateFromApp(request, app, option)
    }

    private fun aptoideAppFromPage(appPageUrl: String): AptoideApp? {
        val json = fetchDocument(appPageUrl)
            .selectFirst("script#__NEXT_DATA__")
            ?.data()
            ?.takeIf(String::isNotBlank)
            ?: return null
        return runCatching {
            gson.fromJson(json, AptoideNextData::class.java).props.pageProps.app
        }.getOrNull()
    }

    private fun aptoideVersionsFromPage(versionsUrl: String, packageName: String): List<AptoideVersionItem> {
        val json = fetchDocument(versionsUrl)
            .selectFirst("script#__NEXT_DATA__")
            ?.data()
            ?.takeIf(String::isNotBlank)
            ?: return emptyList()
        return runCatching {
            val page = gson.fromJson(json, AptoideNextData::class.java).props.pageProps
            if (page.packageName.isNotBlank() && page.packageName != packageName) {
                emptyList()
            } else {
                page.versions
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Aptoide's own malware verdict, applied as a hard gate the way their client does:
     * only a build explicitly marked TRUSTED is offered. A missing rank is treated as
     * untrusted, matching the stricter upstream behavior.
     */
    private fun AptoideFile.isTrustedBuild(): Boolean =
        malware?.rank?.trim().equals("TRUSTED", ignoreCase = true)

    private fun aptoideCandidateFromApp(
        request: HelperRequest,
        app: AptoideApp,
        option: CandidateOption
    ): DownloadCandidate? {
        if (!app.file.isTrustedBuild()) return null
        val url = listOf(app.file.path, app.file.pathAlt, app.urls.w, app.urls.m)
            .firstNotNullOfOrNull(String::normalizedHttpUrlOrNull)
            ?: return null
        val directDownload = listOf(app.file.path, app.file.pathAlt)
            .any { it.normalizedHttpUrlOrNull() == url }
        val fileKind = "apk"
        val versionCode = app.file.vercode.toLongOrNull()

        return DownloadCandidate(
            source = DownloadSource.APTOIDE,
            name = app.name.ifBlank { request.appName },
            packageName = app.packageName,
            versionName = app.file.vername,
            versionCode = versionCode,
            url = url,
            fileKind = fileKind,
            option = option,
            directDownload = directDownload,
            versionStatus = request.versionStatus(app.file.vername, versionCode),
            formatMatches = request.acceptsFormat(fileKind),
            files = if (directDownload) {
                listOf(
                    CandidateDownloadFile(
                        url = url,
                        fileName = "${app.packageName}-${app.file.vername}-aptoide.apk"
                            .sanitizeFileName()
                    )
                )
            } else {
                emptyList()
            }
        )
    }

    private fun aptoideSearchUrl(packageName: String): String =
        "https://en.aptoide.com/search?query=${URLEncoder.encode(packageName, "UTF-8")}"

    private fun fetchDocument(url: String, referer: String? = null): org.jsoup.nodes.Document =
        ctx.document(url, referer)
}

