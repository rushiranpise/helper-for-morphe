package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.SplitSearchPass
import dev.rushi.apkdownloadhelper.sources.SplitSearchPlan
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests for the split-then-plain source passes. */
class SplitSearchPlanTest {

    @Test
    fun splitTypesSearchForASplitBeforeAPlainApk() {
        for (type in listOf("xapk", "XAPK", "apks", "apkm")) {
            val request = testRequest(requestedFileType = type, allowSplitArchive = true)
            assertEquals(
                listOf(SplitSearchPass.SPLIT, SplitSearchPass.PLAIN),
                SplitSearchPlan.passes(request)
            )
            assertFalse(SplitSearchPlan.acceptPlain(request, SplitSearchPass.SPLIT))
            assertTrue(SplitSearchPlan.acceptPlain(request, SplitSearchPass.PLAIN))
        }
    }

    @Test
    fun plainRequestsStayOnOnePass() {
        val apk = testRequest(requestedFileType = "APK", allowSplitArchive = true)
        assertEquals(listOf(SplitSearchPass.PLAIN), SplitSearchPlan.passes(apk))
        assertEquals(listOf(SplitSearchPass.PLAIN), SplitSearchPlan.passes(testRequest(requestedFileType = null)))
        assertTrue(SplitSearchPlan.acceptPlain(apk, SplitSearchPass.SPLIT))
        assertEquals(SplitSearchPass.PLAIN, SplitSearchPlan.openingPass(apk))
    }

    @Test
    fun aFormatPickerLeftOnSplitKindsStillSearchesTwice() {
        val narrowed = testRequest(requestedFileType = "APK", allowSplitArchive = true)
            .copy(requestedFileKindsOverride = setOf("xapk", "apkm"))
        assertEquals(
            listOf(SplitSearchPass.SPLIT, SplitSearchPass.PLAIN),
            SplitSearchPlan.passes(narrowed)
        )
    }

    @Test
    fun plainApkUrlsAreNotSplitArchives() {
        assertTrue(SplitSearchPlan.isPlainApkUrl("https://example.test/app-1.0.0.apk"))
        assertTrue(SplitSearchPlan.isPlainApkUrl("https://example.test/app.apk?token=1"))
        assertFalse(SplitSearchPlan.isPlainApkUrl("https://example.test/app-1.0.0.xapk"))
        assertFalse(SplitSearchPlan.isPlainApkUrl("https://example.test/app.apks"))
        assertFalse(SplitSearchPlan.isPlainApkUrl("https://example.test/app.apkm"))
        assertTrue(SplitSearchPlan.isSplitUrl("https://example.test/app-1.0.0.xapk"))
    }

    @Test
    fun splitPassSkipsAPlainApkAndThePlainPassTakesIt() {
        val request = testRequest(requestedFileType = "XAPK", allowSplitArchive = true)
        val plain = candidate(fileKind = "apk", url = "https://example.test/app.apk")

        assertFalse(SplitSearchPlan.acceptsCandidate(request, plain, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, plain, SplitSearchPass.PLAIN))
    }

    @Test
    fun splitPassStopsForACaptchaAndStillSkipsAWebSearch() {
        val request = testRequest(requestedFileType = "APKM", allowSplitArchive = true)
        val captcha = candidate(
            fileKind = "web",
            url = "https://example.test/app-1.0.0-release/app-1.0.0-2-android-apk-download/",
            directDownload = false,
            captchaUrl = "https://example.test/app-1.0.0-release/app-1.0.0-2-android-apk-download/"
        )
        val search = candidate(
            fileKind = "web",
            url = "https://google.com/search?q=com.example.app",
            directDownload = false,
            captchaUrl = "https://google.com/search?q=com.example.app"
        )

        assertTrue(SplitSearchPlan.acceptsCandidate(request, captcha, SplitSearchPass.SPLIT))
        assertFalse(SplitSearchPlan.acceptsCandidate(request, search, SplitSearchPass.SPLIT))
    }

    @Test
    fun splitPassStillSkipsAPlainApkBehindACaptcha() {
        val request = testRequest(requestedFileType = "APKM", allowSplitArchive = true)
        val plainBehindCaptcha = candidate(
            fileKind = "apk",
            url = "https://example.test/app-1.0.0-release/app-1.0.0-android-apk-download/",
            directDownload = false,
            captchaUrl = "https://example.test/app-1.0.0-release/app-1.0.0-android-apk-download/"
        )

        assertFalse(SplitSearchPlan.acceptsCandidate(request, plainBehindCaptcha, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, plainBehindCaptcha, SplitSearchPass.PLAIN))
    }

    @Test
    fun splitPassKeepsABundleAndAnXapk() {
        val request = testRequest(requestedFileType = "APKS", allowSplitArchive = true)
        val bundle = candidate(fileKind = "apkm", url = "https://example.test/download.php?id=1")
        val xapk = candidate(
            source = DownloadSource.APK_PURE,
            fileKind = "xapk",
            url = "https://d.apkpure.com/b/XAPK/com.example.app"
        )

        assertTrue(SplitSearchPlan.acceptsCandidate(request, bundle, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.acceptsCandidate(request, xapk, SplitSearchPass.SPLIT))
    }

    @Test
    fun apkPureStandaloneApkStaysOutOfBothPasses() {
        val request = testRequest(requestedFileType = "XAPK", allowSplitArchive = true)
        val standalone = candidate(
            source = DownloadSource.APK_PURE,
            fileKind = "apk",
            url = "https://d.apkpure.com/b/APK/com.example.app"
        )
        val viaLink = candidate(
            source = DownloadSource.MORPHE_LINK,
            fileKind = "apk",
            url = "https://example.test/base.apk",
            via = DownloadSource.APK_PURE
        )

        for (pass in SplitSearchPlan.passes(request)) {
            assertFalse(SplitSearchPlan.acceptsCandidate(request, standalone, pass))
            assertFalse(SplitSearchPlan.acceptsCandidate(request, viaLink, pass))
        }
    }

    @Test
    fun aptoideAndApkCubeWaitForThePlainPass() {
        assertTrue(SplitSearchPlan.deferSource(DownloadSource.APTOIDE, SplitSearchPass.SPLIT))
        assertTrue(SplitSearchPlan.deferSource(DownloadSource.APK_CUBE, SplitSearchPass.SPLIT))
        assertFalse(SplitSearchPlan.deferSource(DownloadSource.APK_MIRROR, SplitSearchPass.SPLIT))
        assertFalse(SplitSearchPlan.deferSource(DownloadSource.APK_PURE, SplitSearchPass.SPLIT))
        assertFalse(SplitSearchPlan.deferSource(DownloadSource.UPTODOWN, SplitSearchPass.SPLIT))
        assertFalse(SplitSearchPlan.deferSource(DownloadSource.APTOIDE, SplitSearchPass.PLAIN))
        assertFalse(SplitSearchPlan.deferSource(DownloadSource.APK_CUBE, SplitSearchPass.PLAIN))
    }

    private fun candidate(
        source: DownloadSource = DownloadSource.APK_MIRROR,
        fileKind: String,
        url: String,
        via: DownloadSource? = null,
        directDownload: Boolean = true,
        captchaUrl: String? = null
    ): DownloadCandidate = DownloadCandidate(
        source = source,
        name = "Example",
        packageName = "com.example.app",
        versionName = "1.0.0",
        versionCode = 1L,
        url = url,
        fileKind = fileKind,
        option = CandidateOption.REQUESTED,
        directDownload = directDownload,
        versionStatus = VersionStatus.REQUESTED,
        formatMatches = true,
        captchaUrl = captchaUrl,
        viaSource = via
    )
}
