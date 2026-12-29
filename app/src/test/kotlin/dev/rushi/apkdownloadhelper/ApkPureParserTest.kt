package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.*

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.Locale

class ApkPureParserTest {

    private val packageName = "com.example.app"

    private fun signedDirectUrl(pkg: String, code: Long, version: String, kind: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("${pkg}_${code}_hash".toByteArray(Charsets.UTF_8))
        return "https://data.winudf.com/${kind.uppercase(Locale.US)}/$encoded" +
            "?filename=Example_${version}_APKPure.$kind&package_name=$pkg"
    }

    @Test
    fun findCandidates_latest_mapsApiResponseToCandidate() = runBlocking {
        val api = FakeApkPureApi(
            response = ApkPureUpdateResponse(
                app_update_response = listOf(
                    ApkPureAppUpdate(
                        package_name = packageName,
                        version_code = 1234L,
                        version_name = "1.2.3",
                        label = "Example App",
                        asset = ApkPureAsset(
                            url = "http://download.apkpure.com/b/APK/$packageName?version=latest"
                        )
                    )
                )
            )
        )
        val parser = ApkPureParser(testParserContext(pages = emptyMap(), apkPureApi = api))

        val candidates = parser.findCandidates(
            request = testRequest(packageName = packageName),
            option = CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        val candidate = candidates[0]
        assertTrue(candidate.directDownload)
        assertEquals("1.2.3", candidate.versionName)
        assertEquals(1234L, candidate.versionCode)
        assertEquals("apk", candidate.fileKind)
        assertEquals(DownloadSource.APK_PURE, candidate.source)
        assertTrue(candidate.url.startsWith("https://download.apkpure.com/"))
        assertEquals(1, candidate.files.size)
    }

    @Test
    fun findCandidates_requested_fallsBackToApiWhenWebVersionsPageBlocked() = runBlocking {
        val api = FakeApkPureApi(
            response = ApkPureUpdateResponse(
                app_update_response = listOf(
                    ApkPureAppUpdate(
                        package_name = packageName,
                        version_code = 593L,
                        version_name = "8.72.0",
                        label = "Example App",
                        asset = ApkPureAsset(
                            url = "http://download.apkpure.com/b/XAPK/$packageName?version=8.72.0"
                        )
                    )
                )
            )
        )
        // Web versions page is blocked (410), but the API serves the exact
        // requested version  the parser must fall back to the API.
        val parser = ApkPureParser(
            testParserContext(
                pages = mapOf(
                    "https://apkpure.com/apk-info/$packageName" to """<html><head><link rel="canonical" href="https://apkpure.com/$packageName"></head><body></body></html>"""
                ),
                apkPureApi = api
            )
        )

        val candidates = parser.findCandidates(
            request = testRequest(
                packageName = packageName,
                versionName = "8.72.0",
                versionCode = 593L
            ),
            option = CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        val candidate = candidates[0]
        assertTrue(candidate.directDownload)
        assertEquals("8.72.0", candidate.versionName)
        assertEquals(593L, candidate.versionCode)
        assertEquals("xapk", candidate.fileKind)
        assertTrue(candidate.url.startsWith("https://download.apkpure.com/"))
    }

    @Test
    fun findCandidates_requested_skipsApiWhenVersionMismatches() = runBlocking {
        val api = FakeApkPureApi(
            response = ApkPureUpdateResponse(
                app_update_response = listOf(
                    ApkPureAppUpdate(
                        package_name = packageName,
                        version_code = 999L,
                        version_name = "9.9.9",
                        label = "Example App",
                        asset = ApkPureAsset(url = "http://download.apkpure.com/b/APK/$packageName?version=9.9.9")
                    )
                )
            )
        )
        val parser = ApkPureParser(
            testParserContext(
                pages = mapOf(
                    "https://apkpure.com/apk-info/$packageName" to """<html><head><link rel="canonical" href="https://apkpure.com/$packageName"></head><body></body></html>""",
                    "https://apkpure.com/$packageName/versions" to "<html></html>"
                ),
                apkPureApi = api
            )
        )

        // API returns 9.9.9 but we asked for 8.72.0  must not return it.
        val candidates = parser.findCandidates(
            request = testRequest(
                packageName = packageName,
                versionName = "8.72.0",
                versionCode = 593L
            ),
            option = CandidateOption.REQUESTED
        )

        assertTrue(candidates.isEmpty())
    }

    @Test
    fun findCandidates_requested_usesHistoryApiForExactVersion() = runBlocking {
        val api = FakeApkPureApi(
            historyResponse = ApkPureHistoryResponse(
                versionList = listOf(
                    ApkPureHistoryVersion(
                        versionName = "8.72.0",
                        versionCode = "593",
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://download.apkpure.com/b/XAPK/$packageName?version=8.72.0",
                            size = 987654L
                        )
                    )
                )
            )
        )
        val parser = ApkPureParser(testParserContext(pages = emptyMap(), apkPureApi = api))

        val candidates = parser.findCandidates(
            request = testRequest(
                packageName = packageName,
                versionName = "8.72.0",
                versionCode = 593L,
                requestedFileType = "XAPK",
                allowSplitArchive = true
            ),
            option = CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        val candidate = candidates[0]
        assertTrue(candidate.directDownload)
        assertEquals("8.72.0", candidate.versionName)
        assertEquals(593L, candidate.versionCode)
        assertEquals("xapk", candidate.fileKind)
        assertEquals(987654L, candidate.files.single().size)
    }

    @Test
    fun findCandidates_latest_fallsBackToWebWhenApiEmpty() = runBlocking {
        val api = FakeApkPureApi(response = ApkPureUpdateResponse())
        val infoUrl = "https://apkpure.com/apk-info/$packageName"
        val canonicalUrl = "https://apkpure.com/$packageName"
        val parser = ApkPureParser(
            testParserContext(
                pages = mapOf(
                    infoUrl to
                        """<html><head><link rel="canonical" href="$canonicalUrl"></head>
                           <body>Example App</body></html>""",
                    "$canonicalUrl/downloading/" to
                        """<html><body>
                           <a id="download_link" href="http://download.apkpure.com/b/APK/$packageName?version=1234"></a>
                         </body></html>"""
                ),
                apkPureApi = api
            )
        )

        val candidates = parser.findCandidates(
            request = testRequest(packageName = packageName),
            option = CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        val candidate = candidates[0]
        assertTrue(candidate.directDownload)
        assertEquals("apk", candidate.fileKind)
        assertTrue(candidate.url.startsWith("https://download.apkpure.com/"))
    }

    @Test
    fun findCandidates_requested_sendsAvailableAbisInHeader() = runBlocking {
        var capturedHeader: String? = null
        val recordingApi = object : ApkPureApi {
            override suspend fun getAppUpdate(header: String, request: ApkPureUpdateRequest) =
                ApkPureUpdateResponse()

            override suspend fun getAppHistoryVersions(
                packageName: String,
                header: String,
                hl: String
            ): ApkPureHistoryResponse {
                capturedHeader = header
                return ApkPureHistoryResponse(
                    versionList = listOf(
                        ApkPureHistoryVersion(
                            versionName = "8.72.0",
                            versionCode = "593",
                            asset = ApkPureAsset(
                                type = "APK",
                                url = "https://download.apkpure.com/b/APK/$packageName?version=8.72.0"
                            )
                        )
                    )
                )
            }
        }
        val parser = ApkPureParser(testParserContext(pages = emptyMap(), apkPureApi = recordingApi))

        val candidates = parser.findCandidates(
            request = testRequest(packageName = packageName, versionName = "8.72.0")
                .copy(supportedAbis = listOf("arm64-v8a")),
            option = CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        assertTrue(capturedHeader?.contains("\"arm64-v8a\"") == true)
    }

    @Test
    fun findCandidates_latest_prefersApiWithAbisOverAbiLessDirectShortcut() = runBlocking {
        var capturedHeader: String? = null
        var redirectCalled = false
        val recordingApi = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse {
                capturedHeader = header
                return ApkPureUpdateResponse(
                    app_update_response = listOf(
                        ApkPureAppUpdate(
                            package_name = packageName,
                            version_code = 2000L,
                            version_name = "2.0.0",
                            label = "Example App",
                            asset = ApkPureAsset(
                                type = "APK",
                                url = "https://download.apkpure.com/b/APK/$packageName?version=2.0.0"
                            )
                        )
                    )
                )
            }

            override suspend fun getAppHistoryVersions(packageName: String, header: String, hl: String) =
                ApkPureHistoryResponse()
        }
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = recordingApi,
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = {
                redirectCalled = true
                null
            }
        )

        val candidates = ApkPureParser(context).findCandidates(
            request = testRequest(packageName = packageName).copy(supportedAbis = listOf("arm64-v8a")),
            option = CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        assertEquals(2000L, candidates[0].versionCode)
        assertTrue(capturedHeader?.contains("\"arm64-v8a\"") == true)
        assertTrue(!redirectCalled)
    }

    @Test
    fun findCandidates_requested_ordersArm64BeforeV7aInHistoryNativeCode() = runBlocking {
        val api = FakeApkPureApi(
            historyResponse = ApkPureHistoryResponse(
                versionList = listOf(
                    ApkPureHistoryVersion(
                        versionName = "4.11",
                        versionCode = "100",
                        nativeCode = listOf("armeabi-v7a"),
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://data.winudf.com/XAPK/v7a-hash"
                        )
                    ),
                    ApkPureHistoryVersion(
                        versionName = "4.11",
                        versionCode = "100",
                        nativeCode = listOf("arm64-v8a"),
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://data.winudf.com/XAPK/arm64-hash"
                        )
                    )
                )
            )
        )
        val parser = ApkPureParser(testParserContext(pages = emptyMap(), apkPureApi = api))

        val candidates = parser.findCandidates(
            request = testRequest(
                packageName = packageName,
                versionName = "4.11",
                requestedFileType = "XAPK",
                allowSplitArchive = true
            ).copy(supportedAbis = listOf("arm64-v8a", "armeabi-v7a")),
            option = CandidateOption.REQUESTED
        )

        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), candidates.map { it.variantLabel })
        assertEquals("https://data.winudf.com/XAPK/arm64-hash", candidates.first().url)
    }

    @Test
    fun findCandidates_latest_dropsApiFormatsTheRequestDoesNotAccept() = runBlocking {
        val pkg = "com.instagram.android"
        val apkUrl = signedDirectUrl(pkg, 385914557L, "453.0.0.57.79", "apk")
        val api = FakeApkPureApi(
            response = ApkPureUpdateResponse(
                app_update_response = listOf(
                    ApkPureAppUpdate(
                        package_name = pkg,
                        version_code = 999L,
                        version_name = "9.9.9",
                        label = "Instagram",
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://download.apkpure.com/b/XAPK/$pkg?version=9.9.9"
                        )
                    )
                )
            )
        )
        val parser = ApkPureParser(
            testParserContext(
                pages = emptyMap(),
                apkPureApi = api,
                redirects = mapOf("https://d.apkpure.com/b/APK/$pkg?version=latest" to apkUrl)
            )
        )

        val candidates = parser.findCandidates(
            request = testRequest(packageName = pkg, requestedFileType = "APK"),
            option = CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        assertEquals("apk", candidates.single().fileKind)
        assertEquals(apkUrl, candidates.single().files.single().url)
    }

    @Test
    fun findCandidates_latest_asksApiOnceWhenAbisAreKnown() = runBlocking {
        var apiCalls = 0
        val api = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse {
                apiCalls++
                return ApkPureUpdateResponse()
            }

            override suspend fun getAppHistoryVersions(packageName: String, header: String, hl: String) =
                ApkPureHistoryResponse()
        }
        val parser = ApkPureParser(
            testParserContext(pages = emptyMap(), apkPureApi = api, redirects = emptyMap())
        )

        val candidates = parser.findCandidates(
            request = testRequest(packageName = packageName).copy(supportedAbis = listOf("arm64-v8a")),
            option = CandidateOption.LATEST
        )

        assertTrue(candidates.isEmpty())
        assertEquals(1, apiCalls)
    }

    @Test
    fun findCandidates_latest_asksApiOnceAfterDirectWithoutAbis() = runBlocking {
        var apiCalls = 0
        val api = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse {
                apiCalls++
                return ApkPureUpdateResponse()
            }

            override suspend fun getAppHistoryVersions(packageName: String, header: String, hl: String) =
                ApkPureHistoryResponse()
        }
        val parser = ApkPureParser(
            testParserContext(pages = emptyMap(), apkPureApi = api, redirects = emptyMap())
        )

        val candidates = parser.findCandidates(
            request = testRequest(packageName = packageName).copy(supportedAbis = emptyList()),
            option = CandidateOption.LATEST
        )

        assertTrue(candidates.isEmpty())
        assertEquals(1, apiCalls)
    }

    @Test
    fun findCandidates_latest_rethrowsCancellationFromApi() = runBlocking {
        val cancellingApi = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse = throw CancellationException("cancelled")

            override suspend fun getAppHistoryVersions(packageName: String, header: String, hl: String) =
                ApkPureHistoryResponse()
        }
        val parser = ApkPureParser(
            testParserContext(pages = emptyMap(), apkPureApi = cancellingApi, redirects = emptyMap())
        )

        var thrown: Throwable? = null
        try {
            parser.findCandidates(
                request = testRequest(packageName = packageName).copy(supportedAbis = listOf("arm64-v8a")),
                option = CandidateOption.LATEST
            )
        } catch (error: Throwable) {
            thrown = error
        }

        assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
    }

    @Test
    fun findCandidates_latest_rethrowsCancellationFromFallbackApi() = runBlocking {
        val cancellingApi = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse = throw CancellationException("cancelled")

            override suspend fun getAppHistoryVersions(packageName: String, header: String, hl: String) =
                ApkPureHistoryResponse()
        }
        val parser = ApkPureParser(
            testParserContext(pages = emptyMap(), apkPureApi = cancellingApi, redirects = emptyMap())
        )

        var thrown: Throwable? = null
        try {
            parser.findCandidates(
                request = testRequest(packageName = packageName).copy(supportedAbis = emptyList()),
                option = CandidateOption.LATEST
            )
        } catch (error: Throwable) {
            thrown = error
        }

        assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
    }

    @Test
    fun findCandidates_requested_prefersAbiAwareHistoryOverOtherBuildCodes() = runBlocking {
        val asked = mutableListOf<String>()
        val v7aUrl = signedDirectUrl(packageName, 100L, "4.11", "xapk")
        val api = FakeApkPureApi(
            historyResponse = ApkPureHistoryResponse(
                versionList = listOf(
                    ApkPureHistoryVersion(
                        versionName = "4.11",
                        versionCode = "100",
                        nativeCode = listOf("arm64-v8a"),
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://data.winudf.com/XAPK/arm64-history"
                        )
                    )
                )
            )
        )
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = api,
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { url ->
                asked += url
                if (url.contains("versionCode=100")) v7aUrl else null
            }
        )

        val candidates = ApkPureParser(context).findCandidates(
            request = testRequest(
                packageName = packageName,
                versionName = "4.11",
                versionCode = 200L,
                requestedFileType = "XAPK",
                allowSplitArchive = true
            ).copy(versionCodes = setOf(100L), supportedAbis = listOf("arm64-v8a")),
            option = CandidateOption.REQUESTED
        )

        assertEquals(listOf("https://d.apkpure.com/b/XAPK/$packageName?versionCode=200"), asked)
        assertEquals("arm64-v8a", candidates.single().variantLabel)
        assertEquals("https://data.winudf.com/XAPK/arm64-history", candidates.single().url)
    }

    @Test
    fun findCandidates_requested_rethrowsCancellationFromHistoryApi() = runBlocking {
        val asked = mutableListOf<String>()
        val api = object : ApkPureApi {
            override suspend fun getAppUpdate(
                header: String,
                request: ApkPureUpdateRequest
            ): ApkPureUpdateResponse = ApkPureUpdateResponse()

            override suspend fun getAppHistoryVersions(
                packageName: String,
                header: String,
                hl: String
            ): ApkPureHistoryResponse = throw CancellationException("cancelled")
        }
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = api,
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { url ->
                asked += url
                null
            }
        )

        var thrown: Throwable? = null
        try {
            ApkPureParser(context).findCandidates(
                request = testRequest(
                    packageName = packageName,
                    versionName = "4.11",
                    versionCode = 200L,
                    requestedFileType = "XAPK",
                    allowSplitArchive = true
                ).copy(versionCodes = setOf(100L), supportedAbis = listOf("arm64-v8a")),
                option = CandidateOption.REQUESTED
            )
        } catch (error: Throwable) {
            thrown = error
        }

        assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
        assertEquals(listOf("https://d.apkpure.com/b/XAPK/$packageName?versionCode=200"), asked)
    }

    @Test
    fun findCandidates_latest_rethrowsCancellationFromWebFallback() = runBlocking {
        val context = SourceParserContext(
            fetcher = SourceTextFetcher { _, _ -> throw CancellationException("cancelled") },
            apkPureApi = FakeApkPureApi(),
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { null }
        )

        var thrown: Throwable? = null
        try {
            ApkPureParser(context).findCandidates(
                request = testRequest(packageName = packageName).copy(supportedAbis = emptyList()),
                option = CandidateOption.LATEST
            )
        } catch (error: Throwable) {
            thrown = error
        }

        assertTrue("Expected CancellationException, got $thrown", thrown is CancellationException)
    }
}
