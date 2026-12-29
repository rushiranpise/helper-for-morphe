package dev.rushi.apkdownloadhelper.sources

import dev.rushi.apkdownloadhelper.HelperLog as Log
import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_ORDER
import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_SET
import dev.rushi.apkdownloadhelper.TAG
import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.normalizedHttpUrlOrNull
import dev.rushi.apkdownloadhelper.download.normalizedVersionName
import dev.rushi.apkdownloadhelper.download.parseInfoTableValue
import dev.rushi.apkdownloadhelper.download.uriQueryParameter
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.slugForUrl
import dev.rushi.apkdownloadhelper.download.variantFileSuffix
import dev.rushi.apkdownloadhelper.gson
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.UptodownVariantFile
import dev.rushi.apkdownloadhelper.ui.model.UptodownVariantResponse
import dev.rushi.apkdownloadhelper.ui.model.UptodownVersionEntry
import dev.rushi.apkdownloadhelper.ui.model.UptodownVersionResponse
import dev.rushi.apkdownloadhelper.ui.model.identityKey
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.util.Locale

/** Shown when Uptodown reveals its file only after a captcha the app can solve for you. */
private const val UPTODOWN_CAPTCHA_NOTE =
    "Uptodown needs a captcha solved before it reveals the file. Use Solve captcha to download it in the app."

internal class UptodownParser(private val ctx: SourceParserContext) : ApkSourceParser {
    override val source: DownloadSource = DownloadSource.UPTODOWN

    override suspend fun findCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate> {
        uptodownApiCandidates(request, option)?.let { return it }
        uptodownFastPath(request, option)?.let { return it }

        return uptodownDetailUrls(request)
            .firstNotNullOfOrNull { detailUrl ->
                runCatching {
                    when (option) {
                        CandidateOption.REQUESTED -> uptodownRequestedCandidatesFromDetailUrl(request, detailUrl)
                        CandidateOption.LATEST -> uptodownCandidatesFromDetailUrl(request, detailUrl)
                        CandidateOption.MANUAL -> emptyList()
                    }
                }
                    .onFailure { Log.w(TAG, "Uptodown ${option.name.lowercase(Locale.US)} resolve failed", it) }
                    .getOrNull()
                    ?.takeIf(List<DownloadCandidate>::isNotEmpty)
            }
            .orEmpty()
    }

    override fun searchUrl(packageName: String): String? = uptodownSearchUrl(packageName)

    override suspend fun resolveHistory(request: HelperRequest): List<DownloadCandidate> {
        val detailUrl = uptodownDetailUrls(request).firstOrNull() ?: return emptyList()
        val normalizedDetailUrl = detailUrl.trimEnd('/')
        val downloadPageUrl = "$normalizedDetailUrl/download"
        val pageDoc = fetchDocument(downloadPageUrl)
        if (uptodownPackageName(pageDoc) != request.packageName) return emptyList()
        val dataCode = uptodownDataCode(pageDoc) ?: return emptyList()

        val candidates = buildList {
            for (page in 1..20) {
                val entries = runCatching {
                    gson.fromJson(
                        fetchText(
                            "$normalizedDetailUrl/apps/$dataCode/versions/$page",
                            referer = "$normalizedDetailUrl/versions"
                        ),
                        UptodownVersionResponse::class.java
                    ).data
                }.getOrDefault(emptyList())
                if (entries.isEmpty()) break

                entries.forEach { entry ->
                    val versionName = entry.version?.trim()?.takeIf(String::isNotBlank) ?: return@forEach
                    val versionPageUrl = uptodownVersionPageUrl(entry) ?: return@forEach
                    val fileKind = (entry.kindFile ?: entry.titleKindFile ?: "apk").lowercase(Locale.US)
                    add(
                        DownloadCandidate(
                            source = DownloadSource.UPTODOWN,
                            name = request.appName,
                            packageName = request.packageName,
                            versionName = versionName,
                            versionCode = null,
                            url = versionPageUrl,
                            fileKind = fileKind,
                            option = CandidateOption.LATEST,
                            directDownload = false,
                            versionStatus = request.versionStatus(versionName, null),
                            formatMatches = request.acceptsFormat(fileKind),
                            note = null
                        )
                    )
                }
            }
        }

        return candidates
            .distinctBy { it.versionName?.normalizedVersionName() }
            .sortedWith { left, right -> compareVersionNames(right.versionName, left.versionName) }
    }

    override suspend fun resolveHistoryCandidate(
        request: HelperRequest,
        candidate: DownloadCandidate
    ): DownloadCandidate? {
        val pageDoc = fetchDocument(candidate.url)
        val directUrl = uptodownDownloadUrlFromPage(pageDoc, request.packageName)
        if (directUrl == null) {
            return null
        }
        return candidate.copy(
            url = directUrl,
            directDownload = true,
            files = listOf(
                CandidateDownloadFile(
                    url = directUrl,
                    fileName = "${candidate.packageName}-${candidate.versionName ?: "latest"}-uptodown.${candidate.fileKind}"
                        .sanitizeFileName(),
                    referer = candidate.url
                )
            )
        )
    }

    /**
     * Uptodown's mobile API names the exact file and signed CDN URL, avoiding the
     * Turnstile page entirely. Any failure returns null so the existing HTML flow
     * runs unchanged.
     */
    private fun uptodownApiCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate>? {
        if (option == CandidateOption.MANUAL) return null
        val api = ctx.uptodownApi ?: return null
        val requestedVersion = when (option) {
            CandidateOption.REQUESTED -> request.requestedVersionNames.firstOrNull()
                ?: return null
            else -> null
        }
        val wantedKind = DOWNLOAD_FILE_KIND_ORDER.firstOrNull { it in request.requestedFileKinds }
            ?: "apk"
        val prepared = ctx.prefetch?.takeUptodown(request)
            ?: runCatching {
                api.prepare(request.packageName, requestedVersion, wantedKind)
            }
                .onFailure { Log.i(TAG, "Uptodown API failed, using HTML flow", it) }
                .getOrNull()
            ?: return null

        if (prepared.app.packageName.isNotBlank() &&
            prepared.app.packageName != request.packageName
        ) {
            Log.w(TAG, "Uptodown API returned ${prepared.app.packageName}, expected ${request.packageName}")
            return null
        }
        val versionName = prepared.release.version.trim().takeIf(String::isNotBlank) ?: return null
        if (option == CandidateOption.REQUESTED &&
            !request.matchesRequestedVersion(versionName, null)
        ) {
            return null
        }
        val fileKind = prepared.release.kindFile.trim().lowercase(Locale.US)
            .takeIf { it in DOWNLOAD_FILE_KIND_SET }
            ?: "apk"
        if (!request.acceptsCandidateFormat(fileKind)) return null
        val downloadUrl = prepared.download.url.trim().normalizedHttpUrlOrNull() ?: return null
        val expectedSha256 = prepared.download.sha256.trim().takeIf(String::isNotBlank)

        return listOf(
            DownloadCandidate(
                source = DownloadSource.UPTODOWN,
                name = prepared.app.name.ifBlank { request.appName },
                packageName = request.packageName,
                versionName = versionName,
                versionCode = null,
                url = downloadUrl,
                fileKind = fileKind,
                option = option,
                directDownload = true,
                versionStatus = request.versionStatus(versionName, null),
                formatMatches = true,
                files = listOf(
                    CandidateDownloadFile(
                        url = downloadUrl,
                        fileName = "${request.packageName}-$versionName-uptodown.$fileKind"
                            .sanitizeFileName(),
                        expectedSha256 = expectedSha256
                    )
                )
            )
        )
    }

    /**
     * Morphe's resolver shortcut: its answer is already one specific build's page, so the
     * search -> app -> versions -> files walk is skipped entirely.
     *
     * Returns null when the resolver is off, answers with another site, the page belongs
     * to another app, or (for a requested version) the page's version is not the one
     * asked for - the caller then walks the site as it always did.
     */
    private fun uptodownFastPath(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate>? {
        if (option == CandidateOption.MANUAL) return null
        val resolved = ctx.resolveViaMorphe?.invoke(request) ?: return null
        return uptodownCandidatesFromResolvedUrl(request, resolved, option)
    }

    override suspend fun findCandidatesFromResolvedUrl(
        request: HelperRequest,
        url: String,
        option: CandidateOption
    ): List<DownloadCandidate>? = uptodownCandidatesFromResolvedUrl(request, url, option)

    private fun uptodownCandidatesFromResolvedUrl(
        request: HelperRequest,
        resolved: String,
        option: CandidateOption
    ): List<DownloadCandidate>? {
        if (option == CandidateOption.MANUAL) return null
        val page = uptodownResolvedPageOf(resolved) ?: return null
        val doc = runCatching { fetchDocument(page.url) }
            .onFailure { Log.w(TAG, "Uptodown resolver page failed: $resolved", it) }
            .getOrNull()
            ?: return null
        // The resolver answers by package name but a same-named clone exists for some
        // apps; the Play id Uptodown prints on the page is the only reliable proof.
        if (uptodownPackageName(doc) != request.packageName) return null

        val versionName = uptodownVersionFromFilePage(doc)
            ?: return null
        if (option == CandidateOption.REQUESTED &&
            !request.matchesRequestedVersion(versionName, null)
        ) {
            return null
        }

        val fileKind = uptodownFileKindFromFilePage(doc)
        val directUrl = uptodownDownloadUrlFromPage(doc, request.packageName)
        return listOf(
            DownloadCandidate(
                source = DownloadSource.UPTODOWN,
                name = request.appName,
                packageName = request.packageName,
                versionName = versionName,
                versionCode = null,
                url = directUrl ?: page.url,
                fileKind = fileKind,
                option = option,
                directDownload = directUrl != null,
                versionStatus = request.versionStatus(versionName, null),
                formatMatches = request.acceptsFormat(fileKind),
                note = if (directUrl == null && uptodownPageUsesTurnstile(doc)) UPTODOWN_CAPTCHA_NOTE else null,
                // The in-app browser is the only way past Turnstile, so offer it on the
                // page the resolver named rather than leaving the user to a manual visit.
                captchaUrl = page.url.takeIf { directUrl == null && uptodownPageUsesTurnstile(doc) },
                files = directUrl
                    ?.let {
                        listOf(
                            CandidateDownloadFile(
                                url = it,
                                fileName = "${request.packageName}-$versionName-uptodown.$fileKind"
                                    .sanitizeFileName(),
                                referer = page.url,
                                expectedSha256 = uptodownSha256FromPage(doc)
                            )
                        )
                    }
                    .orEmpty()
            )
        )
    }

    /** The version a single-build file page states, from its structured data or title. */
    private fun uptodownVersionFromFilePage(doc: Document): String? =
        Regex("""["']softwareVersion["']\s*:\s*["']([^"']+)["']""")
            .find(doc.html())
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?: Regex("""Download\s+.+?\s+([\w.\-+ ]+?)\s+for Android""")
                .find(doc.title())
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.takeIf(String::isNotBlank)

    /**
     * The kind of file a single-build page offers, from its own file-info row.
     *
     * Deliberately not taken from the button's `data-only-xapk` flag: measured on Spotify
     * 9.1.94.1929 that flag was set on a page whose button served a plain
     * `...-9-1-94-1929.apk`, so trusting it labelled a single APK as a split archive and
     * reported a format mismatch against the request.
     */
    private fun uptodownFileKindFromFilePage(doc: Document): String =
        parseInfoTableValue(doc, "File type")
            ?.lowercase(Locale.US)
            ?.takeIf { it in DOWNLOAD_FILE_KIND_SET }
            ?: doc.takeIf { it.title().contains("XAPK", ignoreCase = true) }?.let { "xapk" }
            ?: "apk"

    private fun uptodownDetailUrls(request: HelperRequest): List<String> {
        val defaultUrl = "https://${request.appName.slugForUrl()}.en.uptodown.com/android"
        val hintedUrls = request.sourceHintUrlsFor(DownloadSource.UPTODOWN)
            .mapNotNull { hint ->
                val normalized = hint.substringBefore("?").substringBefore("#").trimEnd('/')
                when {
                    normalized.contains("/android/search", ignoreCase = true) -> null
                    normalized.endsWith("/download", ignoreCase = true) -> normalized.removeSuffix("/download")
                    normalized.contains("uptodown.com", ignoreCase = true) -> normalized
                    else -> null
                }
            }
        val searchResolvedUrls = runCatching {
            resolveUptodownSearchUrls(uptodownSearchUrl(request.packageName))
        }
            .onFailure { Log.w(TAG, "Uptodown search resolve failed", it) }
            .getOrDefault(emptyList())
        val siteSearchUrls = if (searchResolvedUrls.isEmpty()) {
            runCatching { resolveUptodownPackageSiteUrls(request.packageName) }
                .onFailure { Log.w(TAG, "Uptodown package search resolve failed", it) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return (hintedUrls + searchResolvedUrls + siteSearchUrls + defaultUrl).distinct()
    }

    private fun uptodownSearchUrl(packageName: String): String =
        "https://en.uptodown.com/android/search?query=${URLEncoder.encode(packageName, "UTF-8")}"

    private fun resolveUptodownSearchUrls(searchUrl: String): List<String> {
        val doc = fetchDocument(searchUrl)
        return doc.select("a[href]")
            .asSequence()
            .map { it.absUrl("href") }
            .filter { url ->
                url.matches(Regex("""https://[a-z0-9-]+\.en\.uptodown\.com/android/?"""))
            }
            .distinct()
            .take(20)
            .toList()
    }

    private fun resolveUptodownPackageSiteUrls(packageName: String): List<String> {
        val query = URLEncoder.encode("site:uptodown.com/android/download \"$packageName\"", "UTF-8")
        val doc = fetchDocument("https://www.bing.com/search?q=$query")
        return Regex("""https://[a-z0-9-]+\.en\.uptodown\.com/android/download""")
            .findAll(doc.html())
            .map { it.value.removeSuffix("/download") }
            .distinct()
            .take(10)
            .toList()
    }

    private fun uptodownCandidatesFromDetailUrl(
        request: HelperRequest,
        detailUrl: String
    ): List<DownloadCandidate> {
        val downloadPageUrl = "${detailUrl.trimEnd('/')}/download"
        val doc = fetchDocument(downloadPageUrl)
        val packageName = uptodownPackageName(doc)

        if (packageName != request.packageName) return emptyList()

        val versionsDoc = runCatching { fetchDocument("${detailUrl.trimEnd('/')}/versions", referer = downloadPageUrl) }
            .getOrNull()
        val versionName = versionsDoc?.selectFirst(".version")?.text()?.trim()?.takeIf(String::isNotBlank)
            ?: doc.selectFirst(".detail .info .version")?.text()?.trim()?.takeIf(String::isNotBlank)
            ?: Regex("""Information about .+? ([\w.-]+)""")
                .find(doc.text())
                ?.groupValues
                ?.getOrNull(1)
        val fileKind = parseInfoTableValue(doc, "File type")?.lowercase(Locale.US) ?: "apk"
        val externalUrl = doc.selectFirst("#detail-download-button[data-url-ext]")
            ?.attr("data-url-ext")
            ?.normalizedHttpUrlOrNull()
            // data-url-ext is the external target for apps Uptodown does not host
            // (e.g. an "external" Play Store listing like Discord). Pointing at a
            // store page is not a downloadable file, so don't treat it as a direct
            // download  the row should fall back to opening the page instead.
            ?.takeUnless { it.isPlayStoreListing() || (request.packageName != "com.uptodown" && it.isUptodownStoreListing()) }
            ?: uptodownDownloadUrlFromPage(doc, request.packageName)
        val normalizedDetailUrl = detailUrl.trimEnd('/')
        val dataCode = versionsDoc?.let(::uptodownDataCode) ?: uptodownDataCode(doc)
        dataCode
            ?.let { code ->
                uptodownSelectableVariants(
                    request = request,
                    detailUrl = normalizedDetailUrl,
                    dataCode = code,
                    pageDoc = doc,
                    versionPageUrl = downloadPageUrl
                )
            }
            .orEmpty()
            .mapNotNull { variant ->
                uptodownCandidateFromVersionVariant(
                    request = request,
                    detailUrl = normalizedDetailUrl,
                    versionPageUrl = downloadPageUrl,
                    versionName = versionName,
                    option = CandidateOption.LATEST,
                    variant = variant
                )
            }
            .distinctBy(DownloadCandidate::identityKey)
            .takeIf(List<DownloadCandidate>::isNotEmpty)
            ?.let { return it }

        return listOf(
            DownloadCandidate(
            source = DownloadSource.UPTODOWN,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = null,
            url = externalUrl?.takeIf(String::isNotBlank) ?: downloadPageUrl,
            fileKind = fileKind,
            option = CandidateOption.LATEST,
            directDownload = !externalUrl.isNullOrBlank(),
            versionStatus = request.versionStatus(versionName, null),
            formatMatches = request.acceptsFormat(fileKind),
            note = if (externalUrl.isNullOrBlank() && uptodownPageUsesTurnstile(doc)) UPTODOWN_CAPTCHA_NOTE else null,
            captchaUrl = downloadPageUrl.takeIf {
                externalUrl.isNullOrBlank() && uptodownPageUsesTurnstile(doc)
            },
            files = externalUrl
                ?.takeIf(String::isNotBlank)
                ?.let {
                    listOf(
                        CandidateDownloadFile(
                            url = it,
                            fileName = "${request.packageName}-${versionName ?: "latest"}-uptodown.$fileKind"
                                .sanitizeFileName(),
                            referer = downloadPageUrl
                        )
                    )
                }
                .orEmpty()
            )
        )
    }

    private fun uptodownRequestedCandidatesFromDetailUrl(
        request: HelperRequest,
        detailUrl: String
    ): List<DownloadCandidate> {
        if (request.versionName == null && request.compatibleVersionNames.isEmpty()) return emptyList()

        val normalizedDetailUrl = detailUrl.trimEnd('/')
        val downloadPageUrl = "$normalizedDetailUrl/download"
        val downloadDoc = fetchDocument(downloadPageUrl)
        if (uptodownPackageName(downloadDoc) != request.packageName) return emptyList()

        val versionsDoc = fetchDocument("$normalizedDetailUrl/versions", referer = downloadPageUrl)
        val dataCode = uptodownDataCode(versionsDoc)
            ?: uptodownDataCode(downloadDoc)
            ?: return emptyList()
        val entry = uptodownRequestedVersionEntry(
            request = request,
            detailUrl = normalizedDetailUrl,
            dataCode = dataCode
        ) ?: return emptyList()

        return uptodownCandidatesFromVersionEntry(
            request = request,
            detailUrl = normalizedDetailUrl,
            dataCode = dataCode,
            entry = entry
        )
    }

    private fun uptodownRequestedVersionEntry(
        request: HelperRequest,
        detailUrl: String,
        dataCode: String
    ): UptodownVersionEntry? {
        for (page in 1..20) {
            val entries = runCatching {
                gson.fromJson(
                    fetchText("$detailUrl/apps/$dataCode/versions/$page", referer = "$detailUrl/versions"),
                    UptodownVersionResponse::class.java
                ).data
            }.getOrDefault(emptyList())

            if (entries.isEmpty()) break

            entries
                .firstOrNull { entry ->
                    val versionName = entry.version?.trim()?.takeIf(String::isNotBlank)
                    versionName != null && request.matchesRequestedVersion(versionName, null)
                }
                ?.let { return it }
        }

        return null
    }

    private fun uptodownCandidatesFromVersionEntry(
        request: HelperRequest,
        detailUrl: String,
        dataCode: String,
        entry: UptodownVersionEntry
    ): List<DownloadCandidate> {
        val versionName = entry.version?.trim()?.takeIf(String::isNotBlank) ?: return emptyList()
        val versionPageUrl = uptodownVersionPageUrl(entry) ?: return emptyList()
        val pageDoc = fetchDocument(versionPageUrl, referer = "$detailUrl/versions")
        val variants = uptodownSelectableVariants(
            request = request,
            detailUrl = detailUrl,
            dataCode = dataCode,
            pageDoc = pageDoc,
            versionPageUrl = versionPageUrl
        )

        variants
            .mapNotNull { variant ->
                uptodownCandidateFromVersionVariant(
                    request = request,
                    detailUrl = detailUrl,
                    versionPageUrl = versionPageUrl,
                    versionName = versionName,
                    option = CandidateOption.REQUESTED,
                    variant = variant
                )
            }
            .distinctBy(DownloadCandidate::identityKey)
            .takeIf(List<DownloadCandidate>::isNotEmpty)
            ?.let { return it }

        val fileKind = (
            entry.kindFile
                ?: entry.titleKindFile
                ?: parseInfoTableValue(pageDoc, "File type")
                ?: "apk"
            )
            .lowercase(Locale.US)
        val directUrl = uptodownDownloadUrlFromPage(pageDoc, request.packageName)

        return listOf(
            DownloadCandidate(
            source = DownloadSource.UPTODOWN,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = null,
            url = directUrl ?: versionPageUrl,
            fileKind = fileKind,
            option = CandidateOption.REQUESTED,
            directDownload = directUrl != null,
            versionStatus = request.versionStatus(versionName, null),
            formatMatches = request.acceptsFormat(fileKind),
            note = if (directUrl == null && uptodownPageUsesTurnstile(pageDoc)) UPTODOWN_CAPTCHA_NOTE else null,
            captchaUrl = versionPageUrl.takeIf {
                directUrl == null && uptodownPageUsesTurnstile(pageDoc)
            },
            files = directUrl
                ?.let {
                    listOf(
                        CandidateDownloadFile(
                            url = it,
                            fileName = "${request.packageName}-$versionName-uptodown.$fileKind"
                                .sanitizeFileName(),
                            referer = versionPageUrl
                        )
                    )
                }
                .orEmpty()
            )
        )
    }

    private fun uptodownCandidateFromVersionVariant(
        request: HelperRequest,
        detailUrl: String,
        versionPageUrl: String,
        versionName: String?,
        option: CandidateOption,
        variant: UptodownVariantFile
    ): DownloadCandidate? {
        val tokenDoc = fetchDocument("$detailUrl/download/${variant.fileId}-x", referer = versionPageUrl)
        val fileKind = variant.fileKind.lowercase(Locale.US)
        val directUrl = uptodownDownloadUrlFromPage(tokenDoc, request.packageName) ?: return null
        val variantLabel = variant.displayLabel()
        val variantFileSuffix = variantLabel.variantFileSuffix()
        // Uptodown's download page publishes the file's SHA-256 in its info
        // table. When present it verifies the downloaded bytes before handoff.
        val expectedSha256 = uptodownSha256FromPage(tokenDoc)

        return DownloadCandidate(
            source = DownloadSource.UPTODOWN,
            name = request.appName,
            packageName = request.packageName,
            versionName = versionName,
            versionCode = null,
            url = directUrl,
            fileKind = fileKind,
            option = option,
            directDownload = true,
            versionStatus = request.versionStatus(versionName, null),
            formatMatches = request.acceptsFormat(fileKind),
            variantLabel = variantLabel,
            files = listOf(
                CandidateDownloadFile(
                    url = directUrl,
                    fileName = "${request.packageName}-${versionName ?: option.name.lowercase(Locale.US)}-uptodown$variantFileSuffix.$fileKind"
                        .sanitizeFileName(),
                    referer = versionPageUrl,
                    expectedSha256 = expectedSha256
                )
            )
        )
    }

    /** The SHA-256 row in Uptodown's file info table, if the page publishes one. */
    private fun uptodownSha256FromPage(doc: Document): String? {
        val hash = parseInfoTableValue(doc, "SHA256")
            ?.trim()
            ?.takeIf { it.length == 64 }
        Log.d(TAG, "Uptodown download-page SHA-256 extracted: ${hash ?: "none"}")
        return hash
    }

    private fun uptodownSelectableVariants(
        request: HelperRequest,
        detailUrl: String,
        dataCode: String,
        pageDoc: Document,
        versionPageUrl: String
    ): List<UptodownVariantFile> {
        val dataVersion = pageDoc.selectFirst(".button.variants[data-version]")
            ?.attr("data-version")
            ?.takeIf(String::isNotBlank)
            ?: return emptyList()
        val appHostUrl = detailUrl.substringBeforeLast("/")
        val content = runCatching {
            gson.fromJson(
                fetchText("$appHostUrl/app/$dataCode/version/$dataVersion/files", referer = versionPageUrl),
                UptodownVariantResponse::class.java
            ).content
        }.getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: return emptyList()
        val variants = uptodownVariantFiles(Jsoup.parse(content, detailUrl))
        val formatFiltered = variants.filter { request.acceptsFormat(it.fileKind) }
            .takeIf(List<UptodownVariantFile>::isNotEmpty)
            ?: variants
        val archFiltered = formatFiltered.filter {
            archMatchRank(it.displayLabel(), request.availableAbis) < ARCH_RANK_MISMATCH
        }.takeIf(List<UptodownVariantFile>::isNotEmpty) ?: formatFiltered

        return archFiltered.sortedBy { archMatchRank(it.displayLabel(), request.availableAbis) }
    }

    private fun uptodownVariantFiles(doc: Document): List<UptodownVariantFile> {
        val content = doc.selectFirst(".content") ?: return emptyList()
        var archLabel: String? = null
        return content.children().mapNotNull { child ->
            if (!child.hasClass("variant")) {
                archLabel = child.text().trim().takeIf(String::isNotBlank)
                null
            } else {
                uptodownVariantFile(child, archLabel)
            }
        }
    }

    private fun uptodownVariantFile(element: Element, archLabel: String?): UptodownVariantFile? {
        val fileId = element.selectFirst(".v-report[data-file-id]")
            ?.attr("data-file-id")
            ?.takeIf(String::isNotBlank)
            ?: return null
        val fileKind = element.selectFirst(".v-file span")
            ?.text()
            ?.lowercase(Locale.US)
            ?.takeIf(String::isNotBlank)
            ?: "apk"

        return UptodownVariantFile(
            fileId = fileId,
            fileKind = fileKind,
            archLabel = archLabel
        )
    }

    private fun UptodownVariantFile.displayLabel(): String? =
        archLabel?.archDisplayLabel()

    private fun uptodownPackageName(doc: Document): String? {
        val playUrl = doc.selectFirst("#gplay-url[data-url]")
            ?.attr("data-url")
            ?.takeIf(String::isNotBlank)
        val playPackage = playUrl
            ?.let { runCatching { uriQueryParameter(it, "id") }.getOrNull() }
            ?.takeIf(String::isNotBlank)
            ?: playUrl
                ?.substringAfter("id=", "")
                ?.substringBefore("&")
                ?.takeIf(String::isNotBlank)

        return playPackage ?: parseInfoTableValue(doc, "Package Name")
    }

    private fun uptodownDataCode(doc: Document): String? =
        doc.selectFirst("#detail-app-name[data-code]")
            ?.attr("data-code")
            ?.takeIf(String::isNotBlank)

    private fun uptodownVersionPageUrl(entry: UptodownVersionEntry): String? {
        val versionUrl = entry.versionUrl ?: return null
        val baseUrl = versionUrl.url?.trim()?.trimEnd('/')?.takeIf(String::isNotBlank) ?: return null
        val extraUrl = versionUrl.extraUrl?.trim('/')?.takeIf(String::isNotBlank) ?: "download"
        val versionId = versionUrl.versionId ?: entry.fileId ?: return null
        return "$baseUrl/$extraUrl/$versionId"
    }

    private fun uptodownPageUsesTurnstile(doc: Document): Boolean =
        doc.selectFirst("#download-turnstile-widget[data-sitekey]") != null

    private fun String.isPlayStoreListing(): Boolean =
        contains("play.google.com", ignoreCase = true) ||
            contains("market.android.com", ignoreCase = true) ||
            startsWith("market://", ignoreCase = true)

    private fun String.isUptodownStoreListing(): Boolean =
        contains("uptodown-android", ignoreCase = true) ||
            contains("com.uptodown", ignoreCase = true) ||
            contains("uptodown-app-store", ignoreCase = true)

    private fun uptodownDownloadUrlFromPage(doc: Document, requestedPackage: String?): String? {
        val dataUrl = doc.selectFirst("#detail-download-button[data-url]")
            ?.attr("data-url")
            ?.takeIf(String::isNotBlank)
            ?: return null
        val normalized = dataUrl.trim()
        // The store app is a genuine download when it is the app that was asked
        // for; for every other app this button is a cross-promotion.
        if (requestedPackage != "com.uptodown" && normalized.isUptodownStoreListing()) return null
        return if (normalized.startsWith("http", ignoreCase = true)) {
            normalized.normalizedHttpUrlOrNull()
        } else {
            "https://dw.uptodown.com/dwn/${normalized.trimStart('/')}".normalizedHttpUrlOrNull()
        }
    }

    private fun fetchDocument(url: String, referer: String? = null): Document =
        ctx.document(url, referer)

    private fun fetchText(url: String, referer: String? = null): String =
        ctx.text(url, referer)
}

