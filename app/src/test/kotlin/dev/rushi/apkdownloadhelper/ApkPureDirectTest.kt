package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.*

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APKPure's direct endpoint: one hop names the file, where the web flow needs three
 * pages. These cover both halves - the request we build and the redirect we read - plus
 * the parser using it, including that a failed shortcut still leaves the web flow working.
 */
class ApkPureDirectTest {

    private val packageName = "com.instagram.android"
    private val signedUrl =
        "https://data.winudf.com/APK/Y29tLmluc3RhZ3JhbS5hbmRyb2lkXzM4NTkxNDU1N19lYWI5ZjEwNA" +
            "?_p=Y29tLmluc3RhZ3JhbS5hbmRyb2lk&filename=Instagram_453.0.0.57.79_APKPure.apk" +
            "&full_size=145026516&is_hot=true&k=abc&package_name=com.instagram.android&source=web"

    @Test
    fun `the latest request asks for the latest build`() {
        assertEquals(
            "https://d.apkpure.com/b/APK/com.example.app?version=latest",
            apkPureDirectUrl("com.example.app", "APK", null)
        )
    }

    @Test
    fun `direct url includes native code when provided`() {
        assertEquals(
            "https://d.apkpure.com/b/XAPK/com.example.app?version=4.12&nc=arm64-v8a",
            apkPureDirectUrl("com.example.app", "XAPK", null, "4.12", "arm64-v8a")
        )
    }

    @Test
    fun `apkPureWithNativeCode rewrites v7a download_link to requested ABI`() {
        assertEquals(
            "https://d.apkpure.com/b/XAPK/com.example.app?versionCode=101&nc=arm64-v8a&sv=24",
            apkPureWithNativeCode(
                "https://d.apkpure.com/b/XAPK/com.example.app?versionCode=101&nc=armeabi-v7a&sv=24",
                "arm64-v8a"
            )
        )
    }

    @Test
    fun `a pinned build is asked for by version code`() {
        assertEquals(
            "https://d.apkpure.com/b/XAPK/com.example.app?versionCode=385914557",
            apkPureDirectUrl("com.example.app", "XAPK", 385914557L)
        )
    }

    @Test
    fun `a version name without a build code is still used directly`() {
        assertEquals(
            "https://d.apkpure.com/b/APK/com.example.app?version=8.72.0",
            apkPureDirectUrl("com.example.app", "APK", null, "8.72.0")
        )
    }

    @Test
    fun `the redirect names the file, its version, its build and its size`() {
        val file = apkPureDirectFile(signedUrl, packageName)

        assertNotNull(file)
        assertEquals(signedUrl, file!!.url)
        assertEquals("453.0.0.57.79", file.versionName)
        assertEquals(385914557L, file.versionCode)
        assertEquals("apk", file.fileKind)
        assertEquals(145026516L, file.sizeBytes)
    }

    @Test
    fun `an xapk redirect is recognised as a split archive`() {
        val file = apkPureDirectFile(
            "https://data.winudf.com/XAPK/Y29tLmdvb2dsZS5hbmRyb2lkLnlvdXR1YmVfMTU2MTMxMDE4NV8yNzMwNDNhNQ" +
                "?filename=YouTube_21.44.528-SECONDARY_APKPure.xapk&package_name=com.google.android.youtube",
            "com.google.android.youtube"
        )

        assertEquals("xapk", file?.fileKind)
        // A variant build marker survives, so ranking can still tell builds apart.
        assertEquals("21.44.528-SECONDARY", file?.versionName)
        assertEquals(1561310185L, file?.versionCode)
    }

    @Test
    fun `an unknown package bounces to apkpure and is not a shortcut`() {
        assertNull(apkPureDirectFile("https://apkpure.com", "com.example.app"))
        assertNull(apkPureDirectFile("https://apkpure.com/", "com.example.app"))
        assertNull(apkPureDirectFile(null, "com.example.app"))
        assertNull(apkPureDirectFile("", "com.example.app"))
    }

    @Test
    fun `a redirect for another app is rejected`() {
        // The URL says its own package; a mismatched request must not accept it.
        assertNull(apkPureDirectFile(signedUrl, "com.example.other"))
    }

    @Test
    fun `a lookalike host is not a file URL`() {
        assertNull(
            apkPureDirectFile(
                "https://data.winudf.com.evil.example/APK/abc?filename=A_1.0_APKPure.apk",
                "com.example.app"
            )
        )
    }

    @Test
    fun `a file name whose version cannot be read yields no version`() {
        assertNull(apkPureVersionFromFileName("Instagram.apk"))
        assertNull(apkPureVersionFromFileName(null))
        assertEquals("1.2.3", apkPureVersionFromFileName("Some App_1.2.3_APKPure.apk"))
    }

    @Test
    fun `the parser names a latest file in one request`() = runBlocking {
        val parser = ApkPureParser(
            testParserContext(
                pages = emptyMap(),
                redirects = mapOf("https://d.apkpure.com/b/APK/$packageName?version=latest" to signedUrl)
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, appName = "Instagram"),
            CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertTrue(candidate.directDownload)
        assertEquals("453.0.0.57.79", candidate.versionName)
        assertEquals(385914557L, candidate.versionCode)
        assertEquals("apk", candidate.fileKind)
        assertEquals(signedUrl, candidate.files.single().url)
        assertEquals(145026516L, candidate.files.single().size)
    }

    @Test
    fun `a pinned request returns the asked-for build`() = runBlocking {
        val parser = ApkPureParser(
            testParserContext(
                pages = emptyMap(),
                redirects = mapOf(
                    "https://d.apkpure.com/b/APK/$packageName?versionCode=385914557" to signedUrl
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(
                packageName = packageName,
                versionName = "453.0.0.57.79",
                versionCode = 385914557L
            ),
            CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        assertEquals(385914557L, candidates.single().versionCode)
        assertTrue(candidates.single().directDownload)
    }

    @Test
    fun `a pinned request answered with another build falls back to the web flow`() = runBlocking {
        val infoUrl = "https://apkpure.com/apk-info/$packageName"
        val parser = ApkPureParser(
            testParserContext(
                pages = mapOf(infoUrl to "<html><body><h1>Nothing here</h1></body></html>"),
                redirects = mapOf(
                    "https://d.apkpure.com/b/APK/$packageName?versionCode=999" to signedUrl
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "1.0.0", versionCode = 999L),
            CandidateOption.REQUESTED
        )

        // The signed URL is a 385914557 build, so it is not the 999 build that was asked for.
        assertTrue(candidates.none { it.directDownload })
    }

    @Test
    fun `with no redirect resolver the parser never builds a shortcut`() = runBlocking {
        val infoUrl = "https://apkpure.com/apk-info/$packageName"
        val parser = ApkPureParser(
            testParserContext(pages = mapOf(infoUrl to "<html><body></body></html>"))
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName),
            CandidateOption.LATEST
        )

        assertTrue(candidates.all { !it.directDownload })
    }

    @Test
    fun `an xapk-only request asks the endpoint for the xapk`() = runBlocking {
        val asked = mutableListOf<String>()
        val xapkUrl = signedUrl.replace("/APK/", "/XAPK/").replace(".apk", ".xapk")
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = FakeApkPureApi(),
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { url ->
                asked += url
                if (url.contains("/XAPK/")) xapkUrl else null
            }
        )

        val candidates = ApkPureParser(context).findCandidates(
            testRequest(packageName = packageName, requestedFileType = "XAPK"),
            CandidateOption.LATEST
        )

        assertEquals(listOf("https://d.apkpure.com/b/XAPK/$packageName?version=latest"), asked)
        assertEquals("xapk", candidates.single().fileKind)
    }

    @Test
    fun `an apk-only request never asks for the xapk`() = runBlocking {
        val asked = mutableListOf<String>()
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = FakeApkPureApi(),
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { url ->
                asked += url
                signedUrl
            }
        )

        ApkPureParser(context).findCandidates(
            testRequest(packageName = packageName, requestedFileType = "APK"),
            CandidateOption.LATEST
        )

        assertTrue(asked.none { it.contains("/XAPK/") })
    }

    @Test
    fun `split requests ask for the xapk substitute`() = runBlocking {
        val xapkUrl = signedUrl.replace("/APK/", "/XAPK/").replace(".apk", ".xapk")

        for (kind in listOf("APKS", "APKM")) {
            val asked = mutableListOf<String>()
            val context = SourceParserContext(
                fetcher = FakeSourceTextFetcher(emptyMap()),
                apkPureApi = FakeApkPureApi(),
                aptoideApi = FakeAptoideApi(),
                resolveRedirect = { url ->
                    asked += url
                    if (url.contains("/XAPK/")) xapkUrl else null
                }
            )

            val candidates = ApkPureParser(context).findCandidates(
                testRequest(
                    packageName = packageName,
                    requestedFileType = kind,
                    allowSplitArchive = true
                ),
                CandidateOption.LATEST
            )

            assertEquals(listOf("https://d.apkpure.com/b/XAPK/$packageName?version=latest"), asked)
            val candidate = candidates.single()
            assertEquals("xapk", candidate.fileKind)
            assertTrue(candidate.formatMatches)
        }
    }

    @Test
    fun `a pinned split request asks for the xapk substitute by build code`() = runBlocking {
        val asked = mutableListOf<String>()
        val xapkUrl = signedUrl.replace("/APK/", "/XAPK/").replace(".apk", ".xapk")
        val context = SourceParserContext(
            fetcher = FakeSourceTextFetcher(emptyMap()),
            apkPureApi = FakeApkPureApi(),
            aptoideApi = FakeAptoideApi(),
            resolveRedirect = { url ->
                asked += url
                if (url.contains("/XAPK/")) xapkUrl else null
            }
        )

        val candidates = ApkPureParser(context).findCandidates(
            testRequest(
                packageName = packageName,
                versionName = "453.0.0.57.79",
                versionCode = 385914557L,
                requestedFileType = "APKS",
                allowSplitArchive = true
            ),
            CandidateOption.REQUESTED
        )

        assertEquals(
            listOf("https://d.apkpure.com/b/XAPK/$packageName?versionCode=385914557"),
            asked
        )
        val candidate = candidates.single()
        assertEquals("xapk", candidate.fileKind)
        assertEquals(385914557L, candidate.versionCode)
        assertTrue(candidate.formatMatches)
    }

    @Test
    fun `split requests prefer the xapk asset from the api`() = runBlocking {
        val infoUrl = "https://apkpure.com/apk-info/$packageName"
        val canonicalUrl = "https://apkpure.com/$packageName"
        val api = FakeApkPureApi(
            response = ApkPureUpdateResponse(
                app_update_response = listOf(
                    ApkPureAppUpdate(
                        package_name = packageName,
                        version_code = 593L,
                        version_name = "8.72.0",
                        label = "Instagram",
                        asset = ApkPureAsset(
                            type = "APK",
                            url = "https://download.apkpure.com/b/APK/$packageName?version=8.72.0"
                        )
                    ),
                    ApkPureAppUpdate(
                        package_name = packageName,
                        version_code = 593L,
                        version_name = "8.72.0",
                        label = "Instagram",
                        asset = ApkPureAsset(
                            type = "XAPK",
                            url = "https://download.apkpure.com/b/XAPK/$packageName?version=8.72.0"
                        )
                    )
                )
            )
        )
        val parser = ApkPureParser(
            testParserContext(
                pages = mapOf(
                    infoUrl to
                        """<html><head><link rel="canonical" href="$canonicalUrl"></head><body></body></html>""",
                    "$canonicalUrl/versions" to "<html></html>"
                ),
                apkPureApi = api
            )
        )

        val candidates = parser.findCandidates(
            testRequest(
                packageName = packageName,
                versionName = "8.72.0",
                versionCode = 593L,
                requestedFileType = "APKS",
                allowSplitArchive = true
            ),
            CandidateOption.REQUESTED
        )

        val candidate = candidates.single()
        assertEquals("xapk", candidate.fileKind)
        assertTrue(candidate.formatMatches)
        assertTrue(candidate.url.contains("/XAPK/"))
    }
}
