package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.*

import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UptodownParserTest {

    private val packageName = "com.example.app"
    private val searchUrl = "https://en.uptodown.com/android/search?query=${URLEncoder.encode(packageName, "UTF-8")}"
    // Subdomain must match the parser's [a-z0-9-]+ site regex (no dots).
    private val detailUrl = "https://example-app.en.uptodown.com/android"

    private val downloadPageHtml = """
        <html><body>
          <div id="detail-app-name" data-code="12345">Example App</div>
          <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
        </body></html>
    """.trimIndent()

    private val versionsJson = """
        {
          "data": [
            {
              "fileID": 111,
              "version": "1.0.0",
              "kindFile": "APK",
              "versionURL": {
                "url": "$detailUrl",
                "extraURL": "download",
                "versionID": 111
              }
            },
            {
              "fileID": 222,
              "version": "2.0.0",
              "kindFile": "APK",
              "versionURL": {
                "url": "$detailUrl",
                "extraURL": "download",
                "versionID": 222
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun resolveHistory_listsVersionsNewestFirst() = runBlocking {
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to
                        """<html><body><a href="$detailUrl">Example App</a></body></html>""",
                    "$detailUrl/download" to downloadPageHtml,
                    "$detailUrl/apps/12345/versions/1" to versionsJson
                )
            )
        )

        val candidates = parser.resolveHistory(testRequest(packageName = packageName))

        assertEquals(2, candidates.size)
        assertEquals("2.0.0", candidates[0].versionName)
        assertEquals("1.0.0", candidates[1].versionName)
        assertEquals("$detailUrl/download/222", candidates[0].url)
        assertEquals("apk", candidates[0].fileKind)
        assertEquals(DownloadSource.UPTODOWN, candidates[0].source)
        assertTrue(!candidates[0].directDownload)
    }

    @Test
    fun resolveLatest_ignoresPlayStoreDataUrlExt() = runBlocking {
        val playDownloadPage = """
            <html><body>
              <div id="detail-app-name" data-code="12345">Example App</div>
              <div class="detail"><div class="info"><div class="version">2.0.0</div></div></div>
              <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
              <button id="detail-download-button" class="button download external"
                data-url-ext="https://play.google.com/store/apps/details?id=$packageName"></button>
            </body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to """<html><body><a href="$detailUrl">Example App</a></body></html>""",
                    "$detailUrl/download" to playDownloadPage
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName),
            CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        // A Play Store listing is not a downloadable file  the row must fall
        // back to opening the Uptodown page instead of offering a download.
        assertTrue(!candidate.directDownload)
        assertEquals("$detailUrl/download", candidate.url)
        assertTrue(candidate.files.isEmpty())
        assertEquals("2.0.0", candidate.versionName)
    }

    @Test
    fun resolveLatest_keepsRealExternalApkDataUrlExt() = runBlocking {
        val externalApkUrl = "https://example.com/apps/example.apk"
        val externalDownloadPage = """
            <html><body>
              <div id="detail-app-name" data-code="12345">Example App</div>
              <div class="detail"><div class="info"><div class="version">2.0.0</div></div></div>
              <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
              <button id="detail-download-button" class="button download external"
                data-url-ext="$externalApkUrl"></button>
            </body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to """<html><body><a href="$detailUrl">Example App</a></body></html>""",
                    "$detailUrl/download" to externalDownloadPage
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName),
            CandidateOption.LATEST
        )

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        // A genuine externally-hosted APK is still a valid direct download.
        assertTrue(candidate.directDownload)
        assertEquals(externalApkUrl, candidate.url)
        assertEquals(externalApkUrl, candidate.files.single().url)
    }

    @Test
    fun resolveHistoryCandidate_extractsDirectDownloadUrl() = runBlocking {
        val versionPageUrl = "$detailUrl/download/222"
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    versionPageUrl to
                        """<html><body><a id="detail-download-button" data-url="xyz-abc"></a></body></html>"""
                )
            )
        )
        val candidate = DownloadCandidate(
            source = DownloadSource.UPTODOWN,
            name = "Example App",
            packageName = packageName,
            versionName = "2.0.0",
            versionCode = null,
            url = versionPageUrl,
            fileKind = "apk",
            option = CandidateOption.LATEST,
            directDownload = false,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true
        )

        val resolved = parser.resolveHistoryCandidate(testRequest(packageName = packageName), candidate)

        assertNotNull(resolved)
        assertEquals("https://dw.uptodown.com/dwn/xyz-abc", resolved!!.url)
        assertTrue(resolved.directDownload)
        assertEquals(1, resolved.files.size)
        assertEquals("https://dw.uptodown.com/dwn/xyz-abc", resolved.files[0].url)
        assertEquals(versionPageUrl, resolved.files[0].referer)
    }

    @Test
    fun findCandidates_usesMobileApiBeforeHtml() = runBlocking {
        val downloadUrl = "https://dw.uptodown.com/dwn/signed-token"
        val api = FakeUptodownApi(
            prepared = UptodownPrepared(
                app = UptodownApp(
                    appId = "12345",
                    slug = detailUrl,
                    name = "Example App",
                    icon = "",
                    packageName = packageName,
                    lastVersion = "2.0.0"
                ),
                release = UptodownRelease(
                    version = "2.0.0",
                    fileId = 222L,
                    kindFile = "apk"
                ),
                download = UptodownDownload(
                    url = downloadUrl,
                    sha256 = "a".repeat(64)
                )
            )
        )
        val parser = UptodownParser(
            testParserContext(pages = emptyMap(), uptodownApi = api)
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName, versionName = "2.0.0"),
            CandidateOption.REQUESTED
        )

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertTrue(candidate.directDownload)
        assertEquals(downloadUrl, candidate.url)
        assertEquals("2.0.0", candidate.versionName)
        assertEquals("a".repeat(64), candidate.files.single().expectedSha256)
    }

    @Test
    fun resolveHistoryCandidate_keepsStoreApkWhenStoreIsRequested() = runBlocking {
        val storePackage = "com.uptodown"
        val storePageUrl = "https://uptodown-android.en.uptodown.com/android/download"
        val storeDownloadPage = """
            <html><body>
              <button id="detail-download-button"
                data-url="https://dw.uptodown.com/dwn/uptodown-app-store-6.0.0"></button>
            </body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(pages = mapOf(storePageUrl to storeDownloadPage))
        )
        val candidate = DownloadCandidate(
            source = DownloadSource.UPTODOWN,
            name = "Uptodown App Store",
            packageName = storePackage,
            versionName = "6.0.0",
            versionCode = null,
            url = storePageUrl,
            fileKind = "apk",
            option = CandidateOption.LATEST,
            directDownload = false,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true
        )

        val resolved = parser.resolveHistoryCandidate(
            testRequest(packageName = storePackage),
            candidate
        )

        assertNotNull(resolved)
        assertEquals("https://dw.uptodown.com/dwn/uptodown-app-store-6.0.0", resolved!!.url)
        assertTrue(resolved.directDownload)
    }

    @Test
    fun resolveLatest_rejectsUptodownStoreDownloadButton() = runBlocking {
        val downloadPageWithStoreButton = """
            <html><body>
              <div id="detail-app-name" data-code="12345">Example App</div>
              <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
              <button id="detail-download-button" data-url="https://uptodown-android.en.uptodown.com/android/download">Download</button>
            </body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to "<html><body><a href=\"$detailUrl\">Example App</a></body></html>",
                    "$detailUrl/download" to downloadPageWithStoreButton
                )
            )
        )
        val candidates = parser.findCandidates(
            testRequest(packageName = packageName),
            CandidateOption.LATEST
        )
        assertTrue(candidates.isEmpty() || !candidates.any { it.url.contains("uptodown-android") })
    }

    @Test
    fun resolveLatest_ordersArm64VariantBeforeV7aWhenBothListed() = runBlocking {
        val downloadPage = """
            <html><body>
              <div id="detail-app-name" data-code="12345">Example App</div>
              <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
              <div class="version">2.0.0</div>
              <button class="button variants" data-version="999">Variants</button>
            </body></html>
        """.trimIndent()
        val variantsJson = """
            {"content":"<div class=\"content\"><div>armeabi-v7a</div><div class=\"variant\"><div class=\"v-file\"><span>APK</span></div><div class=\"v-report\" data-file-id=\"111\"></div></div><div>arm64-v8a</div><div class=\"variant\"><div class=\"v-file\"><span>APK</span></div><div class=\"v-report\" data-file-id=\"222\"></div></div></div>"}
        """.trimIndent()
        val v7aTokenPage = """
            <html><body><button id="detail-download-button" data-url="https://dw.uptodown.com/dwn/v7a"></button></body></html>
        """.trimIndent()
        val arm64TokenPage = """
            <html><body><button id="detail-download-button" data-url="https://dw.uptodown.com/dwn/arm64"></button></body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to "<html><body><a href=\"$detailUrl\">Example App</a></body></html>",
                    "$detailUrl/download" to downloadPage,
                    "https://example-app.en.uptodown.com/app/12345/version/999/files" to variantsJson,
                    "$detailUrl/download/111-x" to v7aTokenPage,
                    "$detailUrl/download/222-x" to arm64TokenPage
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName).copy(supportedAbis = listOf("arm64-v8a")),
            CandidateOption.LATEST
        )

        assertEquals(listOf("arm64-v8a"), candidates.map { it.variantLabel })
        assertEquals(listOf("https://dw.uptodown.com/dwn/arm64"), candidates.map { it.url })
    }

    @Test
    fun resolveLatest_keepsBothAbisAndOrdersArm64FirstOnMultiAbiDevice() = runBlocking {
        val downloadPage = """
            <html><body>
              <div id="detail-app-name" data-code="12345">Example App</div>
              <table><tr><th>Package Name</th><td>$packageName</td></tr></table>
              <div class="version">2.0.0</div>
              <button class="button variants" data-version="999">Variants</button>
            </body></html>
        """.trimIndent()
        val variantsJson = """
            {"content":"<div class=\"content\"><div>armeabi-v7a</div><div class=\"variant\"><div class=\"v-file\"><span>APK</span></div><div class=\"v-report\" data-file-id=\"111\"></div></div><div>arm64-v8a</div><div class=\"variant\"><div class=\"v-file\"><span>APK</span></div><div class=\"v-report\" data-file-id=\"222\"></div></div></div>"}
        """.trimIndent()
        val v7aTokenPage = """
            <html><body><button id="detail-download-button" data-url="https://dw.uptodown.com/dwn/v7a"></button></body></html>
        """.trimIndent()
        val arm64TokenPage = """
            <html><body><button id="detail-download-button" data-url="https://dw.uptodown.com/dwn/arm64"></button></body></html>
        """.trimIndent()
        val parser = UptodownParser(
            testParserContext(
                pages = mapOf(
                    searchUrl to "<html><body><a href=\"$detailUrl\">Example App</a></body></html>",
                    "$detailUrl/download" to downloadPage,
                    "https://example-app.en.uptodown.com/app/12345/version/999/files" to variantsJson,
                    "$detailUrl/download/111-x" to v7aTokenPage,
                    "$detailUrl/download/222-x" to arm64TokenPage
                )
            )
        )

        val candidates = parser.findCandidates(
            testRequest(packageName = packageName).copy(supportedAbis = listOf("arm64-v8a", "armeabi-v7a")),
            CandidateOption.LATEST
        )

        assertEquals(listOf("arm64-v8a", "armeabi-v7a"), candidates.map { it.variantLabel })
        assertEquals(
            listOf("https://dw.uptodown.com/dwn/arm64", "https://dw.uptodown.com/dwn/v7a"),
            candidates.map { it.url }
        )
    }
}
