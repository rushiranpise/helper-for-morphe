package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.download.*
import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.*

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkMirrorParserTest {

    private val packageName = "com.example.app"
    private val searchUrl =
        "https://www.apkmirror.com/?post_type=app_release&searchtype=app&s=$packageName"
    private val appPageUrl = "https://www.apkmirror.com/apk/example-org/example-app/"
    private val uploadsUrl = "https://www.apkmirror.com/uploads/?appcategory=example-app"
    private val uploadsUrl2 = "https://www.apkmirror.com/uploads/page/2/?appcategory=example-app"
    private val uploadsUrl3 = "https://www.apkmirror.com/uploads/page/3/?appcategory=example-app"
    private val uploadsUrl4 = "https://www.apkmirror.com/uploads/page/4/?appcategory=example-app"

    private fun parserContext(fetcher: SourceTextFetcher): SourceParserContext =
        SourceParserContext(
            fetcher = fetcher,
            apkPureApi = FakeApkPureApi(),
            aptoideApi = FakeAptoideApi()
        )

    @Test
    fun requestedFallbackCandidate_ignoresSearchAndLookalikeHosts() {
        val request = testRequest(packageName = packageName, versionName = "2.8.1").copy(
            fallbackWebUrl = "https://google.com/search?q=%22com.example.app%22+%222.8.1%22+nodpi+%28site%3Aapkmirror.com+OR+site%3Auptodown.com%29&udm=14",
            sourceHintUrls = listOf(
                "https://www.apkmirror.com.evil.example/apk/example-org/example-app/"
            )
        )

        val candidate = ApkMirrorParser(testParserContext(emptyMap()))
            .requestedFallbackCandidate(request)

        assertEquals(searchUrl, candidate.url)
        assertNull(candidate.captchaUrl)
        assertTrue(candidate.syntheticFallback)
    }

    @Test
    fun requestedFallbackCandidate_keepsRealApkMirrorPageAsCaptchaPage() {
        val request = testRequest(packageName = packageName, versionName = "2.8.1").copy(
            fallbackWebUrl = "https://google.com/search?q=%22com.example.app%22+site%3Aapkmirror.com",
            sourceHintUrls = listOf(appPageUrl)
        )

        val candidate = ApkMirrorParser(testParserContext(emptyMap()))
            .requestedFallbackCandidate(request)

        assertEquals(appPageUrl, candidate.url)
        assertEquals(appPageUrl, candidate.captchaUrl)
        assertTrue(candidate.syntheticFallback)
    }

    private fun apkMirrorPages(
        extraPages: Map<String, String> = emptyMap()
    ): Map<String, String> = mapOf(
        searchUrl to
            """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
        appPageUrl to
            """<html><body><span id="$packageName">Example App</span></body></html>"""
    ) + extraPages

    @Test
    fun resolveHistory_extractsReleaseUrlsNewestFirst() = runBlocking {
        val parser = ApkMirrorParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to
                        """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                    appPageUrl to
                        """<html><body><span id="$packageName">Example App</span></body></html>""",
                    uploadsUrl to
                        """<html><body>
                           <a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a>
                           <a href="/apk/example-org/example-app/1-0-0-release/">1.0.0</a>
                           <a href="/apk/other-dev/other-app/9-9-9-release/">Sidebar Trending</a>
                         </body></html>""",
                    uploadsUrl2 to
                        """<html><body>
                           <a href="/apk/example-org/example-app/0-9-0-release/">0.9.0</a>
                         </body></html>"""
                )
            )
        )

        val candidates = parser.resolveHistory(testRequest(packageName = packageName))

        // The trending sidebar link for another app must not leak into history.
        assertEquals(3, candidates.size)
        assertEquals(listOf("2.0.0", "1.0.0", "0.9.0"), candidates.map { it.versionName })
        assertEquals("https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/", candidates[0].url)
        assertEquals("web", candidates[0].fileKind)
        assertTrue(!candidates[0].directDownload)
    }

    @Test
    fun resolveHistory_prefersCanonicalListingOverEditionListing() = runBlocking {
        val packageName = "com.zhiliaoapp.musically"
        val searchUrl =
            "https://www.apkmirror.com/?post_type=app_release&searchtype=app&s=$packageName"
        val canonicalPage =
            "https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/"
        val amazonPage =
            "https://www.apkmirror.com/apk/tiktok-pte-ltd/tiktok-amazon-appstore-fire-tablet-version/"
        val canonicalUploads =
            "https://www.apkmirror.com/uploads/?appcategory=tik-tok-including-musical-ly"

        val parser = ApkMirrorParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to
                        """<html><body>
                           <a href="/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/">TikTok</a>
                           <a href="/apk/tiktok-pte-ltd/tiktok-amazon-appstore-fire-tablet-version/">TikTok Amazon Appstore</a>
                         </body></html>""",
                    canonicalPage to
                        """<html><body><span id="$packageName">TikTok</span></body></html>""",
                    amazonPage to
                        """<html><body><span id="$packageName">TikTok Amazon</span></body></html>""",
                    canonicalUploads to
                        """<html><body>
                           <a href="/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/46-2-3-release/">46.2.3</a>
                         </body></html>"""
                )
            )
        )

        // The canonical listing and its Amazon Appstore edition share the same
        // package and developer; the canonical one must win so its version
        // stream (which carries the requested releases) is used.
        val candidates = parser.resolveHistory(
            testRequest(packageName = packageName, appName = "TikTok")
        )

        assertEquals(listOf("46.2.3"), candidates.map { it.versionName })
        assertEquals(
            "https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/46-2-3-release/",
            candidates.single().url
        )
    }

    @Test
    fun resolveHistory_fallsBackToSearchUrlWhenNoAppPage() = runBlocking {
        val parser = ApkMirrorParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to """<html><body>No results</body></html>"""
                )
            )
        )

        val candidates = parser.resolveHistory(testRequest(packageName = packageName))

        assertTrue(candidates.isEmpty())
    }

    @Test
    fun findCandidates_requested_throwsWhenAppNotListed() = runBlocking {
        val otherAppUrl = "https://www.apkmirror.com/apk/other-dev/other-app/"
        val parser = ApkMirrorParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to
                        """<html><body><a href="/apk/other-dev/other-app/">Other App</a></body></html>""",
                    otherAppUrl to
                        """<html><body><span id="com.other.app">Other App</span></body></html>"""
                )
            )
        )
        val request = testRequest(
            packageName = packageName,
            versionName = "1.0.4",
            versionCode = 303
        )

        val result = runCatching { parser.findCandidates(request, CandidateOption.REQUESTED) }

        assertTrue(result.exceptionOrNull() is SourceAppNotFoundException)
    }

    @Test
    fun findCandidates_latest_throwsWhenAppNotListed() = runBlocking {
        val otherAppUrl = "https://www.apkmirror.com/apk/other-dev/other-app/"
        val parser = ApkMirrorParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to
                        """<html><body><a href="/apk/other-dev/other-app/">Other App</a></body></html>""",
                    otherAppUrl to
                        """<html><body><span id="com.other.app">Other App</span></body></html>"""
                )
            )
        )

        val result = runCatching { parser.findCandidates(testRequest(packageName = packageName), CandidateOption.LATEST) }

        assertTrue(result.exceptionOrNull() is SourceAppNotFoundException)
    }

    @Test
    fun findCandidates_latest_usesTheApiVariantBeforeScraping() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val variantUrl = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val downloadPageUrl = "$variantUrl/download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                variantUrl to
                    """<html><body>
                         <table><tr><th>Version</th><td>2.0.0 (200)</td></tr></table>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val api = FakeApkMirrorApi(
            ApkMirrorAppExistsResponse(
                data = listOf(
                    ApkMirrorAppExistsData(
                        pname = packageName,
                        exists = true,
                        release = ApkMirrorAppExistsRelease("2.0.0", releaseUrl),
                        apks = listOf(
                            ApkMirrorAppExistsApk(
                                versionCode = "200",
                                link = variantUrl,
                                arches = listOf("universal"),
                                dpis = listOf("nodpi"),
                                downloadTypes = listOf("apk")
                            )
                        )
                    )
                )
            )
        )
        val parser = ApkMirrorParser(
            SourceParserContext(
                fetcher = fetcher,
                apkPureApi = FakeApkPureApi(),
                aptoideApi = FakeAptoideApi(),
                apkMirrorApi = api
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName),
            CandidateOption.LATEST
        )

        val candidate = candidates.single()
        assertEquals("2.0.0", candidate.versionName)
        assertEquals(200L, candidate.versionCode)
        assertEquals("$finalUrl&forcebaseapk=true", candidate.url)
        assertTrue(candidate.directDownload)
        assertTrue(fetcher.requestedUrls().none { it.contains("?post_type") })
    }

    @Test
    fun findCandidates_requestedUsesApkMirrorApiWhenVersionMatches() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val variantUrl = "${releaseUrl}example-app-2-0-0-android-apk-download/"
        val downloadPageUrl = "${variantUrl}download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                variantUrl to
                    """<html><body>
                         <table><tr><th>Version</th><td>2.0.0 (200)</td></tr></table>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val api = FakeApkMirrorApi(
            ApkMirrorAppExistsResponse(
                data = listOf(
                    ApkMirrorAppExistsData(
                        pname = packageName,
                        exists = true,
                        release = ApkMirrorAppExistsRelease("2.0.0", releaseUrl),
                        apks = listOf(
                            ApkMirrorAppExistsApk(
                                versionCode = "200",
                                link = variantUrl,
                                arches = listOf("universal"),
                                dpis = listOf("nodpi"),
                                downloadTypes = listOf("apk")
                            )
                        )
                    )
                )
            )
        )
        val parser = ApkMirrorParser(
            SourceParserContext(
                fetcher = fetcher,
                apkPureApi = FakeApkPureApi(),
                aptoideApi = FakeAptoideApi(),
                apkMirrorApi = api
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0"),
            CandidateOption.REQUESTED
        )

        val candidate = candidates.single()
        assertEquals("2.0.0", candidate.versionName)
        assertEquals(200L, candidate.versionCode)
        assertEquals(CandidateOption.REQUESTED, candidate.option)
        assertEquals("$finalUrl&forcebaseapk=true", candidate.url)
        assertTrue(candidate.directDownload)
        assertTrue(fetcher.requestedUrls().none { it.contains("?post_type") })
    }

    @Test
    fun resolveHistory_capsAtThreePages() = runBlocking {
        val fetcher = FakeSourceTextFetcher(
            apkMirrorPages(
                mapOf(
                    uploadsUrl to
                        """<html><body><a href="/apk/example-org/example-app/4-0-0-release/">4.0.0</a></body></html>""",
                    uploadsUrl2 to
                        """<html><body><a href="/apk/example-org/example-app/3-0-0-release/">3.0.0</a></body></html>""",
                    uploadsUrl3 to
                        """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                    uploadsUrl4 to
                        """<html><body><a href="/apk/example-org/example-app/1-0-0-release/">1.0.0</a></body></html>"""
                )
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.resolveHistory(testRequest(packageName = packageName))

        assertEquals(listOf("4.0.0", "3.0.0", "2.0.0"), candidates.map { it.versionName })
        assertTrue(fetcher.requestedUrls().none { it.contains("uploads/page/4") })
    }

    @Test
    fun resolveHistory_cachesPerPackage() = runBlocking {
        val fetcher = FakeSourceTextFetcher(
            apkMirrorPages(
                mapOf(
                    uploadsUrl to
                        """<html><body><a href="/apk/example-org/example-app/4-0-0-release/">4.0.0</a></body></html>"""
                )
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        parser.resolveHistory(testRequest(packageName = packageName))
        val requestCountAfterFirst = fetcher.requestedUrls().size
        val cached = parser.resolveHistory(testRequest(packageName = packageName))

        assertEquals(listOf("4.0.0"), cached.map { it.versionName })
        assertEquals(requestCountAfterFirst, fetcher.requestedUrls().size)
    }

    @Test
    fun resolveHistory_abortsOnRateLimit() = runBlocking {
        val fetcher = FakeSourceTextFetcher(
            apkMirrorPages(
                mapOf(
                    uploadsUrl to
                        """<html><body><a href="/apk/example-org/example-app/4-0-0-release/">4.0.0</a></body></html>""",
                    uploadsUrl2 to
                        """<html><body><a href="/apk/example-org/example-app/3-0-0-release/">3.0.0</a></body></html>"""
                )
            ),
            rateLimitedUrls = setOf(uploadsUrl2)
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.resolveHistory(testRequest(packageName = packageName))

        assertEquals(listOf("4.0.0"), candidates.map { it.versionName })
        assertTrue(fetcher.requestedUrls().none { it.contains("uploads/page/3") })
    }

    @Test
    fun findCandidates_requested_noResultsMarkerSkipsCandidateFetches() = runBlocking {
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><p>No results found matching your query</p></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = packageName,
            versionName = "1.0.4",
            versionCode = 303
        )

        val result = runCatching { parser.findCandidates(request, CandidateOption.REQUESTED) }

        assertTrue(result.exceptionOrNull() is SourceAppNotFoundException)
        assertEquals(listOf(searchUrl), fetcher.requestedUrls())
    }

    /**
     * The variant table as APKMirror really writes it: a header row that shares the
     * `table-row headerFont` class with the data rows, then one row per variant.
     */
    private fun apkMirrorVariantRow(
        badge: String,
        arch: String,
        minimumAndroid: String,
        dpi: String,
        variantUrl: String,
        versionCode: String = "",
        versionName: String = "2.0.0"
    ) = """
        <div class="table-row headerFont">
          <div class="table-cell rowheight addseparator expand pad dowrap-break-all">
            <a class="accent_color" href="$variantUrl">$versionName</a>
            <span class="apkm-badge success" data-apkm-tooltip="APK bundle with base APK and 34 splits">$badge</span>
            ${versionCode.takeIf(String::isNotBlank)?.let { "<br><span class=\"colorLightBlack\">$it</span>" }.orEmpty()}
            <br><span class="colorLightBlack wrapText"><span class="dateyear_utc">October 11, 2026</span></span>
          </div>
          <div class="table-cell rowheight addseparator expand pad">$arch</div>
          <div class="table-cell rowheight addseparator expand pad">$minimumAndroid</div>
          <div class="table-cell rowheight addseparator expand pad">$dpi</div>
        </div>
    """.trimIndent()

    private fun playOnlyReleaseFetcher(secondVariantHosted: Boolean): Pair<FakeSourceTextFetcher, String> {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val playOnly = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val second = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val playButton = """<html><body><a class="downloadButton" href="/wp-content/themes/APKMirror/download.php?id=1&amp;key=k">Play Store Download</a></body></html>"""
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell">Variant</div>
                           <div class="table-cell">Architecture</div>
                           <div class="table-cell">Minimum Version</div>
                           <div class="table-cell">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", playOnly)}
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", second)}
                       </div></body></html>""",
                playOnly to playButton,
                second to if (secondVariantHosted) {
                    """<html><body><a class="downloadButton" href="$second/download/">Download APK</a></body></html>"""
                } else {
                    playButton
                },
                "$second/download/" to """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        return fetcher to finalUrl
    }

    @Test
    fun findCandidates_requested_keepsHostedVariantBesideAPlayOnlyOne() = runBlocking {
        val (fetcher, finalUrl) = playOnlyReleaseFetcher(secondVariantHosted = true)

        val candidates = ApkMirrorParser(parserContext(fetcher)).findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0"),
            CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        assertTrue(candidates.single().directDownload)
        assertTrue(candidates.single().url.startsWith(finalUrl))
    }

    @Test
    fun findCandidates_requested_isNotHostedOnlyWhenEveryVariantIsPlayOnly() {
        val (fetcher, _) = playOnlyReleaseFetcher(secondVariantHosted = false)

        val result = runBlocking {
            runCatching {
                ApkMirrorParser(parserContext(fetcher)).findCandidates(
                    testRequest(packageName = packageName, versionName = "2.0.0"),
                    CandidateOption.REQUESTED
                )
            }
        }

        assertTrue(result.exceptionOrNull() is SourceNotHostedException)
    }

    @Test
    fun findCandidates_requested_matchesVariantBuildCodeExactly() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val wrongVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val exactVariant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val wrongFinal = "https://www.apkmirror.com/download.php?id=100&key=a"
        val exactFinal = "https://www.apkmirror.com/download.php?id=200&key=b"

        fun variantPage(url: String) =
            """<html><body><a class="downloadButton" href="$url/download/">Download</a></body></html>"""

        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell">Variant</div>
                           <div class="table-cell">Architecture</div>
                           <div class="table-cell">Minimum Version</div>
                           <div class="table-cell">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", wrongVariant, "100")}
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", exactVariant, "200")}
                       </div></body></html>""",
                wrongVariant to variantPage(wrongVariant),
                exactVariant to variantPage(exactVariant),
                "$wrongVariant/download/" to
                    """<html><body><a id="download-link" href="$wrongFinal"></a></body></html>""",
                "$exactVariant/download/" to
                    """<html><body><a id="download-link" href="$exactFinal"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 200L),
            CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        assertEquals(200L, candidates.single().versionCode)
        assertEquals("$exactFinal&forcebaseapk=true", candidates.single().url)
    }

    @Test
    fun findCandidates_requested_doesNotOfferAVariantWithAnotherBuildCode() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val firstVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val secondVariant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell">Variant</div>
                           <div class="table-cell">Architecture</div>
                           <div class="table-cell">Minimum Version</div>
                           <div class="table-cell">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", firstVariant, "100")}
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", secondVariant, "200")}
                       </div></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 300L),
            CandidateOption.REQUESTED
        )

        assertTrue(candidates.none { it.directDownload })
    }

    @Test
    fun findCandidates_requested_rejectsWhenKnownRowsAllMismatch() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val wrongVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val unknownVariant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val downloadPageUrl = "$unknownVariant/download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell">Variant</div>
                           <div class="table-cell">Architecture</div>
                           <div class="table-cell">Minimum Version</div>
                           <div class="table-cell">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", wrongVariant, "100")}
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", unknownVariant)}
                       </div></body></html>""",
                unknownVariant to
                    """<html><body>
                         <table><tr><th>Version</th><td>2.0.0 (200)</td></tr></table>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 300L),
            CandidateOption.REQUESTED
        )

        assertTrue(candidates.none { it.directDownload })
        assertTrue(unknownVariant !in fetcher.requestedUrls())
    }

    @Test
    fun findCandidates_requested_checksTheBuildCodeOnAVariantPageWithoutATable() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val downloadPageUrl = "$releaseUrl/download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body>
                         <table><tr><th>Version</th><td>2.0.0 (200)</td></tr></table>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val matching = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 200L),
            CandidateOption.REQUESTED
        )
        val mismatched = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 300L),
            CandidateOption.REQUESTED
        )

        assertEquals(200L, matching.single { it.directDownload }.versionCode)
        assertTrue(mismatched.none { it.directDownload })
    }

    @Test
    fun findCandidates_requested_ignoresAVariantBuiltForAnotherAbi() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        // The 32-bit build is listed first, which is what used to win.
        val v7aVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val arm64Variant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=9&key=z"
        val downloadPage = "<html><body><a id=\"download-link\" href=\"$finalUrl\"\u003e\u003c/a\u003e\u003c/body\u003e\u003c/html\u003e"

        fun variantPage(url: String) =
            "<html><body><a class=\"downloadButton\" href=\"$url/download/\"\u003eDownload\u003c/a\u003e\u003c/body\u003e\u003c/html\u003e"

        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    "<html><body><a href=\"/apk/example-org/example-app/\"\u003eExample App\u003c/a\u003e\u003c/body\u003e\u003c/html\u003e",
                appPageUrl to
                    "<html><body><span id=\"$packageName\"\u003eExample App\u003c/span\u003e\u003c/body\u003e</html>",
                uploadsUrl to
                    "<html><body><a href=\"/apk/example-org/example-app/2-0-0-release/\"\u003e2.0.0\u003c/a\u003e\u003c/body\u003e</html>",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell rowheight addseparator expand variant-min-width pad">Variant</div>
                           <div class="table-cell rowheight addseparator expand pad">Architecture</div>
                           <div class="table-cell rowheight addseparator expand pad">Minimum Version</div>
                           <div class="table-cell rowheight addseparator expand pad">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("APK", "armeabi-v7a", "Android 10+", "nodpi", v7aVariant)}
                         ${apkMirrorVariantRow("APK", "arm64-v8a", "Android 10+", "nodpi", arm64Variant)}
                       </div></body></html>""",
                v7aVariant to variantPage(v7aVariant),
                arm64Variant to variantPage(arm64Variant),
                "$v7aVariant/download/" to downloadPage,
                "$arm64Variant/download/" to downloadPage
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(packageName = packageName, versionName = "2.0.0")

        val candidates = parser.findCandidates(request, CandidateOption.REQUESTED)

        // testRequest runs with supportedAbis = arm64-v8a, so the v7a row must not
        // be offered at all while a runnable build is on the page.
        assertEquals(listOf("arm64-v8a / nodpi"), candidates.map { it.variantTag })
    }

    @Test
    fun findCandidates_requested_numbersTheVariantsTheReleasePageLists() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val bundleVariant1 = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val bundleVariant2 = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val apkVariant = "$releaseUrl/example-app-2-0-0-3-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=123&key=abc"

        fun variantPage(url: String) =
            """<html><body><a class="downloadButton" href="$url/download/">Download</a></body></html>"""

        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body>
                         <a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a>
                       </body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell rowheight addseparator expand variant-min-width pad">Variant</div>
                           <div class="table-cell rowheight addseparator expand pad">Architecture</div>
                           <div class="table-cell rowheight addseparator expand pad">Minimum Version</div>
                           <div class="table-cell rowheight addseparator expand pad">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("BUNDLE", "universal", "Android 12L+", "120-480dpi", bundleVariant1)}
                         ${apkMirrorVariantRow("BUNDLE", "arm64-v8a", "Android 10+", "480-640dpi", bundleVariant2)}
                         ${apkMirrorVariantRow("APK", "universal", "Android 10+", "nodpi", apkVariant)}
                       </div></body></html>""",
                bundleVariant1 to variantPage(bundleVariant1),
                bundleVariant2 to variantPage(bundleVariant2),
                apkVariant to variantPage(apkVariant),
                "$bundleVariant1/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>""",
                "$bundleVariant2/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>""",
                "$apkVariant/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = packageName,
            versionName = "2.0.0",
            requestedFileType = "APKM"
        )

        val candidates = parser.findCandidates(request, CandidateOption.REQUESTED)

        // Numbered and tagged by the page's own variant rows, so two cards for one
        // release can be told apart and matched against the site's table - while the
        // order offers the build this arm64 device runs first, though the page lists
        // it second.
        assertEquals(listOf(2, 1), candidates.map { it.variantNumber })
        assertEquals(
            listOf("arm64-v8a / 480-640dpi", "Universal / 120-480dpi"),
            candidates.map { it.variantTag }
        )
        assertTrue(candidates.all { it.fileKind == "apkm" })
        assertTrue(candidates.all { "forcebaseapk" !in it.url })

        // The same release asked for as APK offers only the one variant, so there is
        // nothing to tell apart and no badge to show - and `nodpi` is now named
        // rather than dropped, because that is how the site labels it.
        val apkOnly = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", requestedFileType = "APK"),
            CandidateOption.REQUESTED
        )

        assertEquals(listOf(null), apkOnly.map { it.variantNumber })
        assertEquals(listOf("Universal / nodpi"), apkOnly.map { it.variantTag })
    }

    @Test
    fun findCandidates_requested_constructsAMissingReleaseUrl() = runBlocking {
        val constructedUrl = "${appPageUrl}example-app-1-5-0-release/"
        val downloadPageUrl = "$constructedUrl/download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=150&key=a"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body>
                         <span id="$packageName">Example App</span>
                         <a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a>
                       </body></html>""",
                constructedUrl to
                    """<html><body>
                         <table><tr><th>Version</th><td>1.5.0 (150)</td></tr></table>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "1.5.0", versionCode = 150L),
            CandidateOption.REQUESTED
        )

        val candidate = candidates.single { it.directDownload }
        assertEquals("1.5.0", candidate.versionName)
        assertEquals(150L, candidate.versionCode)
        assertEquals("$finalUrl&forcebaseapk=true", candidate.url)
        assertTrue(constructedUrl in fetcher.requestedUrls())
        assertTrue(fetcher.requestedUrls().none { it.contains("/uploads") })
    }

    @Test
    fun findCandidates_requested_forcesBaseApkFromAnExactBundleVariant() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val bundleVariant = "$releaseUrl/example-app-2-0-0-arm64-android-apk-download/"
        val bundleKey = "$bundleVariant/download/?key=bundle"
        val baseKey = "$bundleVariant/download/?key=base&forcebaseapk=true"
        val baseFinal = "https://www.apkmirror.com/download.php?id=200&key=base"
        val bundleFinal = "https://www.apkmirror.com/download.php?id=200&key=bundle"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         <div class="table-row headerFont">
                           <div class="table-cell">Variant</div>
                           <div class="table-cell">Architecture</div>
                           <div class="table-cell">Minimum Version</div>
                           <div class="table-cell">Screen DPI</div>
                         </div>
                         ${apkMirrorVariantRow("BUNDLE", "arm64-v8a", "Android 10+", "nodpi", bundleVariant, "200")}
                       </div></body></html>""",
                bundleVariant to
                    """<html><body>
                         <a class="downloadButton" href="$bundleKey">Bundle</a>
                         <a class="downloadButton" href="$baseKey">Base APK</a>
                       </body></html>""",
                baseKey to
                    """<html><body><a id="download-link" href="$baseFinal"></a></body></html>""",
                bundleKey to
                    """<html><body><a id="download-link" href="$bundleFinal"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 200L),
            CandidateOption.REQUESTED
        )

        val candidate = candidates.single()
        assertEquals("apk", candidate.fileKind)
        assertTrue(candidate.formatMatches)
        assertEquals(200L, candidate.versionCode)
        assertEquals("$baseFinal&forcebaseapk=true", candidate.url)
        assertTrue(baseKey in fetcher.requestedUrls())
        assertTrue(bundleKey !in fetcher.requestedUrls())
    }

    @Test
    fun resolveHistoryCandidate_resolvesDirectDownloadFromReleasePage() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val variantUrl = "$releaseUrl"
        val downloadPageUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=123&key=abc"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                releaseUrl to
                    """<html><body>
                       <a class="downloadButton" href="$downloadPageUrl">Download</a>
                     </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val historyCandidate = DownloadCandidate(
            source = DownloadSource.APK_MIRROR,
            name = "Example App",
            packageName = packageName,
            versionName = "2.0.0",
            versionCode = null,
            url = releaseUrl,
            fileKind = "web",
            option = CandidateOption.LATEST,
            directDownload = false,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true
        )

        val resolved = parser.resolveHistoryCandidate(
            request = testRequest(packageName = packageName),
            candidate = historyCandidate
        )

        assertTrue(resolved != null)
        assertTrue(resolved!!.directDownload)
        assertEquals("$finalUrl&forcebaseapk=true", resolved.url)
        assertEquals("2.0.0", resolved.versionName)
        assertEquals(1, resolved.files.size)
    }

    @Test
    fun resolveHistoryCandidate_returnsNullWhenNoDirectDownload() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                releaseUrl to """<html><body>No download buttons here.</body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val historyCandidate = DownloadCandidate(
            source = DownloadSource.APK_MIRROR,
            name = "Example App",
            packageName = packageName,
            versionName = "2.0.0",
            versionCode = null,
            url = releaseUrl,
            fileKind = "web",
            option = CandidateOption.LATEST,
            directDownload = false,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true
        )

        val resolved = parser.resolveHistoryCandidate(
            request = testRequest(packageName = packageName),
            candidate = historyCandidate
        )

        // No direct download: the UI flips this row to "Open link".
        assertTrue(resolved == null)
    }

    private fun versionParser() = ApkMirrorParser(testParserContext(pages = emptyMap()))

    @Test
    fun apkMirrorVersionFromReleaseUrl_stripsDigitSuffixedAppSlug() {
        // App slug "file-manager-7" ends in a digit: without the app-page
        // context, the "7" leaks into the version and 3.5.4 reads as 7.3.5.4
        // (which would pass Fast Mode's "newer than requested" gate for a
        // 3.8.2 request and download an older APK).
        val releaseUrl =
            "https://www.apkmirror.com/apk/file-manager-plus/file-manager-7/file-manager-7-3-5-4-release/"
        val appPage = "https://www.apkmirror.com/apk/file-manager-plus/file-manager-7/"
        assertEquals("7.3.5.4", versionParser().apkMirrorVersionFromReleaseUrl(releaseUrl))
        assertEquals("3.5.4", versionParser().apkMirrorVersionFromReleaseUrl(releaseUrl, appPage))
    }

    @Test
    fun apkMirrorVersionFromReleaseUrl_plainSlugUnchangedWithContext() {
        val releaseUrl =
            "https://www.apkmirror.com/apk/example-org/example-app/example-app-2-0-0-release/"
        assertEquals("2.0.0", versionParser().apkMirrorVersionFromReleaseUrl(releaseUrl, appPageUrl))
    }

    @Test
    fun requestedReleaseUrl_prefersNormalBuildOverSecondary() {
        val secondary =
            "https://www.apkmirror.com/apk/whatsapp/whatsapp/whatsapp-21-36-45-secondary-release/"
        val plain =
            "https://www.apkmirror.com/apk/whatsapp/whatsapp/whatsapp-21-36-45-release/"
        // Both slug variants parse to 21.36.45; the normal build must win even
        // when the secondary one is listed first.
        assertEquals(
            plain,
            versionParser().apkMirrorPreferredReleaseUrl(listOf(secondary, plain), listOf("21.36.45"))
        )
        // A request that explicitly asks for the variant still resolves it.
        assertEquals(
            secondary,
            versionParser()
                .apkMirrorPreferredReleaseUrl(listOf(secondary), listOf("21.36.45-SECONDARY"))
        )
    }

    @Test
    fun latestReleaseUrl_ignoresSecondaryBuilds() {
        val older =
            "https://www.apkmirror.com/apk/whatsapp/whatsapp/whatsapp-21-36-44-release/"
        val secondary =
            "https://www.apkmirror.com/apk/whatsapp/whatsapp/whatsapp-21-36-45-secondary-release/"

        // The secondary build ties 21.36.45 and would otherwise win "latest".
        assertEquals(older, versionParser().apkMirrorLatestReleaseUrl(listOf(secondary, older)))
        assertEquals(null, versionParser().apkMirrorLatestReleaseUrl(listOf(secondary)))
    }

    @Test
    fun compareVersionNames_ordersCorrectly() {
        assertTrue(compareVersionNames("10.0.0", "9.9.9") > 0)
        assertTrue(compareVersionNames("2.0.1", "2.0.0") > 0)
        assertEquals(0, compareVersionNames("2.0.0", "2.0.0"))
        // Note: the suffix number is included in the comparison, so "1.0.0-rc1" > "1.0.0".
        assertTrue(compareVersionNames("1.0.0-rc1", "1.0.0") > 0)
        assertTrue(compareVersionNames(null, "1.0.0") < 0)
        assertTrue(compareVersionNames("1.0.0", null) > 0)
    }

    @Test
    fun findCandidatesFromResolvedUrl_readsTheVariantPageTheResolverNamed() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val variantUrl = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                variantUrl to
                    """<html><body>
                         <table>
                           <tr><th>Version</th><td>2.0.0 (200)</td></tr>
                         </table>
                         <a class="downloadButton" href="$variantUrl/download/">Download</a>
                       </body></html>""",
                "$variantUrl/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidate = parser.findCandidatesFromResolvedUrl(
            request = testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 200L),
            url = variantUrl,
            option = CandidateOption.REQUESTED
        )?.single()

        assertEquals("$finalUrl&forcebaseapk=true", candidate?.url)
        assertEquals(200L, candidate?.versionCode)
        assertEquals(DownloadSource.APK_MIRROR, candidate?.source)
    }

    // APKMirror lists some builds without hosting them (BBC iPlayer for Android TV 1.0.1):
    // the only button reads "Play Store Download" and download.php redirects to Play.
    private val playOnlyVariantUrl =
        "https://www.apkmirror.com/apk/example-org/example-app-android-tv/2-0-0-release/example-app-2-0-0-android-apk-download/"

    private fun playOnlyVariantPage(buttonLabel: String) =
        """<html><body>
             <table><tr><th>Version</th><td>2.0.0 (200)</td></tr></table>
             <a class="accent_color tab-button" href="https://play.google.com/store/apps/details?id=$packageName"></a>
             <a class="accent_bg btn btn-flat downloadButton gRv"
                href="/wp-content/themes/APKMirror/download.php?id=1&amp;key=k">$buttonLabel</a>
           </body></html>"""

    /** The lookup's outcome: its candidates, or the exception that ended it. */
    private fun playOnlyLookup(fetcher: FakeSourceTextFetcher): Result<List<DownloadCandidate>?> = runBlocking {
        runCatching {
            ApkMirrorParser(parserContext(fetcher)).findCandidatesFromResolvedUrl(
                request = testRequest(packageName = packageName, versionName = "2.0.0", versionCode = 200L),
                url = playOnlyVariantUrl,
                option = CandidateOption.REQUESTED
            )
        }
    }

    @Test
    fun findCandidatesFromResolvedUrl_releaseWithOnlyPlayOnlyVariantsIsNotHosted() {
        val (fetcher, _) = playOnlyReleaseFetcher(secondVariantHosted = false)

        val result = runBlocking {
            runCatching {
                ApkMirrorParser(parserContext(fetcher)).findCandidatesFromResolvedUrl(
                    request = testRequest(packageName = packageName, versionName = "2.0.0"),
                    url = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/",
                    option = CandidateOption.REQUESTED
                )
            }
        }

        // Not a browser card for the release: APKMirror does not have the build.
        assertTrue(result.exceptionOrNull() is SourceNotHostedException)
    }

    @Test
    fun findCandidatesFromResolvedUrl_playStoreOnlyButtonMeansNotHosted() {
        val fetcher = FakeSourceTextFetcher(pages = mapOf(playOnlyVariantUrl to playOnlyVariantPage("Play Store Download")))

        val error = playOnlyLookup(fetcher).exceptionOrNull()

        // Not a captcha card: APKMirror does not have the build at all.
        assertTrue(error is SourceNotHostedException)
        assertTrue(error is SourceAppNotFoundException)
        assertEquals(APKMIRROR_PLAY_STORE_ONLY_MESSAGE, error?.message)
        // The Play-only button is recognised from the page; download.php is never fetched.
        assertEquals(listOf(playOnlyVariantUrl), fetcher.requestedUrls())
    }

    @Test
    fun findCandidatesFromResolvedUrl_downloadThatLandsOnPlayMeansNotHosted() {
        val downloadUrl = "https://www.apkmirror.com/wp-content/themes/APKMirror/download.php?id=1&key=k"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                playOnlyVariantUrl to playOnlyVariantPage("Download APK"),
                downloadUrl to """<html><head>
                    <link rel="canonical" href="https://play.google.com/store/apps/details?id=$packageName">
                    </head><body>Apps on Google Play</body></html>"""
            )
        )

        assertTrue(playOnlyLookup(fetcher).exceptionOrNull() is SourceNotHostedException)
    }

    @Test
    fun findCandidatesFromResolvedUrl_normalDownloadButtonIsUnchanged() {
        val downloadUrl = "https://www.apkmirror.com/wp-content/themes/APKMirror/download.php?id=1&key=k"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=b"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                playOnlyVariantUrl to playOnlyVariantPage("Download APK"),
                downloadUrl to """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )

        val candidate = playOnlyLookup(fetcher).getOrThrow()?.single()
        assertTrue(candidate!!.directDownload)
        assertTrue(candidate.url.startsWith(finalUrl))
    }

    @Test
    fun playStoreButtonLabelsAreRecognised() {
        assertTrue("Play Store Download".isApkMirrorPlayStoreButtonLabel())
        assertTrue("Download on Google Play".isApkMirrorPlayStoreButtonLabel())
        assertFalse("Download APK".isApkMirrorPlayStoreButtonLabel())
        assertFalse("Download APK Bundle".isApkMirrorPlayStoreButtonLabel())
    }

    @Test
    fun findCandidatesFromResolvedUrl_labelsForceBaseApkFromBundlePageAsApk() = runBlocking {
        val tiktokPackage = "com.zhiliaoapp.musically"
        val variantUrl =
            "https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/" +
                "tiktok-47-7-3-2-android-apk-download/"
        val downloadPageUrl = "$variantUrl/download/?key=abc&forcebaseapk=true"
        val finalUrl =
            "https://cdn.example.com/" +
                "com.zhiliaoapp.musically_47.7.3-2024707030_apkmirror.com.apk?token=abc"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                variantUrl to
                    """<html><body>
                         <span class="apkm-badge success">BUNDLE</span>
                         <a class="downloadButton" href="$downloadPageUrl">Download</a>
                       </body></html>""",
                downloadPageUrl to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = tiktokPackage,
            appName = "TikTok",
            versionName = "47.7.3",
            versionCode = 2024707030L,
            requestedFileType = "APK/APKM/APKS/XAPK",
            allowSplitArchive = true
        )

        val candidate = parser.findCandidatesFromResolvedUrl(
            request = request,
            url = variantUrl,
            option = CandidateOption.REQUESTED
        )?.single()

        assertEquals("apk", candidate?.fileKind)
        assertTrue(candidate?.formatMatches == true)
        assertTrue(candidate?.directDownload == true)
        assertEquals(finalUrl, candidate?.url)
        assertEquals(
            "$tiktokPackage-47.7.3-apkmirror.apk",
            candidate?.files?.single()?.fileName
        )
    }

    @Test
    fun findCandidates_xapkRequest_keepsTheBundleAheadOfThePlainApk() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val bundleVariant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val apkVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=123&key=abc"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         ${apkMirrorVariantRow("APK", "universal", "Android 5.0+", "nodpi", apkVariant)}
                         ${apkMirrorVariantRow("BUNDLE", "arm64-v8a", "Android 5.0+", "nodpi", bundleVariant)}
                       </div></body></html>""",
                bundleVariant to
                    """<html><body><a class="downloadButton" href="$bundleVariant/download/">Download</a></body></html>""",
                apkVariant to
                    """<html><body><a class="downloadButton" href="$apkVariant/download/">Download</a></body></html>""",
                "$bundleVariant/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>""",
                "$apkVariant/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))

        val candidates = parser.findCandidates(
            testRequest(
                packageName = packageName,
                versionName = "2.0.0",
                requestedFileType = "XAPK",
                allowSplitArchive = true
            ),
            CandidateOption.REQUESTED
        )

        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.fileKind == "apkm" })
        assertTrue(apkVariant !in fetcher.requestedUrls())
    }

    @Test
    fun findCandidates_xapkRequest_stillReturnsTheOnlyPlainApk() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val apkVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=123&key=plain"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         ${apkMirrorVariantRow("APK", "universal", "Android 5.0+", "nodpi", apkVariant)}
                       </div></body></html>""",
                apkVariant to
                    """<html><body><a class="downloadButton" href="$apkVariant/download/">Download</a></body></html>""",
                "$apkVariant/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = packageName,
            versionName = "2.0.0",
            requestedFileType = "XAPK",
            allowSplitArchive = true
        )

        val candidate = parser.findCandidates(request, CandidateOption.REQUESTED).single()

        assertEquals("apk", candidate.fileKind)
        assertFalse(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.PLAIN))
    }

    @Test
    fun findCandidates_xapkRequest_keepsThePlainApkWhenTheBundleIsPlayOnly() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val bundleVariant = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val apkVariant = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=123&key=plain"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         ${apkMirrorVariantRow("APK", "universal", "Android 5.0+", "nodpi", apkVariant)}
                         ${apkMirrorVariantRow("BUNDLE", "arm64-v8a", "Android 5.0+", "nodpi", bundleVariant)}
                       </div></body></html>""",
                bundleVariant to
                    """<html><body><a class="downloadButton" href="/wp-content/themes/APKMirror/download.php?id=1&amp;key=k">Play Store Download</a></body></html>""",
                apkVariant to
                    """<html><body><a class="downloadButton" href="$apkVariant/download/">Download</a></body></html>""",
                "$apkVariant/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = packageName,
            versionName = "2.0.0",
            requestedFileType = "XAPK",
            allowSplitArchive = true
        )

        val candidate = parser.findCandidates(request, CandidateOption.REQUESTED).single()

        assertEquals("apk", candidate.fileKind)
        assertTrue(bundleVariant in fetcher.requestedUrls())
        assertFalse(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.PLAIN))
    }

    @Test
    fun findCandidates_xapkRequest_keepsTheRequestedBuildWhenTheBundleIsPlayOnly() = runBlocking {
        val releaseUrl = "https://www.apkmirror.com/apk/example-org/example-app/2-0-0-release/"
        val bundleVariant = "$releaseUrl/example-app-2-0-0-bundle-android-apk-download/"
        val matchingApk = "$releaseUrl/example-app-2-0-0-android-apk-download/"
        val otherBuildApk = "$releaseUrl/example-app-2-0-0-2-android-apk-download/"
        val finalUrl = "https://www.apkmirror.com/download.php?id=200&key=plain"
        val fetcher = FakeSourceTextFetcher(
            pages = mapOf(
                searchUrl to
                    """<html><body><a href="/apk/example-org/example-app/">Example App</a></body></html>""",
                appPageUrl to
                    """<html><body><span id="$packageName">Example App</span></body></html>""",
                uploadsUrl to
                    """<html><body><a href="/apk/example-org/example-app/2-0-0-release/">2.0.0</a></body></html>""",
                releaseUrl to
                    """<html><body><div class="table topmargin variants-table">
                         ${apkMirrorVariantRow("BUNDLE", "arm64-v8a", "Android 5.0+", "480dpi", bundleVariant, "200")}
                         ${apkMirrorVariantRow("APK", "arm64-v8a", "Android 5.0+", "480dpi", matchingApk, "200")}
                         ${apkMirrorVariantRow("APK", "arm64-v8a", "Android 5.0+", "nodpi", otherBuildApk, "100")}
                       </div></body></html>""",
                bundleVariant to
                    """<html><body><a class="downloadButton" href="/wp-content/themes/APKMirror/download.php?id=1&amp;key=k">Play Store Download</a></body></html>""",
                matchingApk to
                    """<html><body><a class="downloadButton" href="$matchingApk/download/">Download</a></body></html>""",
                "$matchingApk/download/" to
                    """<html><body><a id="download-link" href="$finalUrl"></a></body></html>"""
            )
        )
        val parser = ApkMirrorParser(parserContext(fetcher))
        val request = testRequest(
            packageName = packageName,
            versionName = "2.0.0",
            versionCode = 200L,
            requestedFileType = "XAPK",
            allowSplitArchive = true
        )

        val candidate = parser.findCandidates(request, CandidateOption.REQUESTED).single()

        assertEquals("apk", candidate.fileKind)
        assertEquals(200L, candidate.versionCode)
        assertTrue(candidate.url.startsWith(finalUrl))
        assertTrue(bundleVariant in fetcher.requestedUrls())
        assertTrue(matchingApk in fetcher.requestedUrls())
        assertFalse(otherBuildApk in fetcher.requestedUrls())
        assertFalse(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.PLAIN))
    }
}
